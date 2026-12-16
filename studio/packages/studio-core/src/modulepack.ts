import { ThemeDocument, type Content } from './document.ts'
import type { Draft, Editor } from './editor.ts'
import { getIn, isObject, sameJson, type Json, type JsonObject } from './json.ts'
import { asName } from './modules.ts'
import { freshId, shownBy } from './operations.ts'

/** What nodes or components need besides themselves. */
export interface Needs {
  components: Set<string>
  files: Set<string>
  /** Written as `color.ink`. */
  tokens: Set<string>
  states: Set<string>
}

const fontList = (doc: ThemeDocument): JsonObject[] => {
  const list = doc.theme['fonts']
  return Array.isArray(list) ? list.filter(isObject) : []
}

const documentsOf = (doc: ThemeDocument, components: readonly string[]) => components.map((c) => doc.json(doc.componentFile(c))).filter(isObject)

/** Everything [roots] use, directly or through other components. A root is a component's document or a node. */
export function needsOf(doc: ThemeDocument, roots: readonly JsonObject[]): Needs {
  const out: Needs = { components: new Set(), files: new Set(), tokens: new Set(), states: new Set() }
  const families = new Set<Json | undefined>()
  const open = [...roots]
  const look = (v: Json) => {
    if (typeof v === 'string') {
      for (const m of v.matchAll(/\$([a-z]+)\.([A-Za-z][A-Za-z0-9_-]*)/g)) token(`${m[1]}.${m[2]}`)
      for (const m of v.matchAll(/assets\/(?:icons|images)\/[^'"{}\s]+/g)) if (doc.files.has(m[0])) out.files.add(m[0])
      for (const m of v.matchAll(/\bstate\.([A-Za-z_][A-Za-z0-9_]*)/g)) out.states.add(m[1]!)
    } else if (Array.isArray(v)) v.forEach(look)
    else if (isObject(v)) {
      if (typeof v['do'] === 'string' && v['do'].startsWith('state.') && typeof v['name'] === 'string') out.states.add(v['name'])
      if (typeof v['font'] === 'string') families.add(v['font'])
      Object.values(v).forEach(look)
    }
  }
  const token = (name: string) => {
    if (out.tokens.has(name)) return
    const v = getIn(doc.theme, ['tokens', ...name.split('.')])
    if (v === undefined) return
    out.tokens.add(name)
    // A token can name others: a text style its font, a shadow its colour.
    look(v)
  }
  while (open.length > 0) {
    const node = open.pop()!
    look(node)
    for (const c of shownBy(isObject(node['root']) ? node['root'] : node)) {
      const def = doc.json(doc.componentFile(c))
      if (!def || out.components.has(c)) continue
      out.components.add(c)
      open.push(def)
    }
  }
  for (const f of fontList(doc)) if (families.has(f['family'])) out.files.add(String(f['src']))
  return out
}

/**
 * A file with modules and all they need: the same container as a theme, with `"kind": "module"`. Its `theme.json`
 * holds the tokens, fonts and states the modules use, and nothing else.
 */
export function modulePack(doc: ThemeDocument, components: readonly string[], name: string): ThemeDocument {
  const needs = needsOf(doc, documentsOf(doc, components))
  for (const c of components) needs.components.add(c)
  const files = new Map<string, Content>()
  const manifest: JsonObject = { format: 1, kind: 'module', id: `org.example.${asName(name, 'modules').toLowerCase().replace(/_/g, '-')}`, name, version: '1.0.0', modules: [...components] }
  for (const k of ['authors', 'license']) if (doc.manifest[k] !== undefined) manifest[k] = doc.manifest[k]!
  files.set('manifest.json', manifest)
  const theme: JsonObject = {}
  const tokens: Record<string, JsonObject> = {}
  for (const t of needs.tokens) {
    const [group, token] = t.split('.') as [string, string]
    ;(tokens[group] ??= {})[token] = getIn(doc.theme, ['tokens', group, token])!
  }
  if (Object.keys(tokens).length > 0) theme['tokens'] = tokens
  const fonts = fontList(doc).filter((f) => needs.files.has(String(f['src'])))
  if (fonts.length > 0) theme['fonts'] = fonts
  const states: JsonObject = {}
  for (const s of needs.states) {
    const v = getIn(doc.theme, ['state', s])
    if (v !== undefined) states[s] = v
  }
  if (Object.keys(states).length > 0) theme['state'] = states
  files.set('theme.json', theme)
  for (const c of needs.components) files.set(doc.componentFile(c), doc.json(doc.componentFile(c))!)
  for (const f of needs.files) files.set(f, doc.files.get(f)!)
  // A font may only be passed on together with its licence.
  if (fonts.length > 0) for (const [p, c] of doc.files) if (p.startsWith('licenses/')) files.set(p, c)
  return new ThemeDocument(files)
}

export const isPack = (doc: ThemeDocument): boolean => doc.manifest['kind'] === 'module'

/** The modules a file offers: those its manifest names, else all that can go into a place. */
export function offered(from: ThemeDocument): string[] {
  const named = from.manifest['modules']
  if (Array.isArray(named)) return named.filter((n): n is string => typeof n === 'string' && from.json(from.componentFile(n)) !== null)
  return from.componentNames.filter((n) => from.json(from.componentFile(n))?.['kind'] === 'module')
}

export interface Added {
  /** The modules under the names they have here. */
  modules: string[]
  /** How many colours, styles and sizes were added because this theme has none of that name. */
  tokens: number
  files: number
}

/**
 * Puts modules of another theme or of a module file into the theme. Colours, styles and sizes of the same name stay
 * as they are here: that is what makes a module fit in. Files and components of the same name but with other content
 * get a new name.
 */
export function addModules(editor: Editor, from: ThemeDocument, components: readonly string[]): Added {
  const added: Added = { modules: [], tokens: 0, files: 0 }
  editor.edit(components.length === 1 ? 'Add a module' : 'Add modules', (d) => void bringIn(d, from, components, [], added))
  return added
}

/** Brings what [components] and [roots] need into the draft; returns [roots] with the names things have here. */
export function bringIn(d: Draft, from: ThemeDocument, components: readonly string[], roots: readonly JsonObject[], added: Added = { modules: [], tokens: 0, files: 0 }): JsonObject[] {
  const needs = needsOf(from, [...documentsOf(from, components), ...roots])
  for (const c of components) needs.components.add(c)
  for (const t of needs.tokens) {
    const path = ['tokens', ...t.split('.')]
    if (getIn(d.doc.theme, path) !== undefined) continue
    d.set('theme.json', path, getIn(from.theme, path))
    added.tokens++
  }
  for (const s of needs.states) {
    const v = getIn(from.theme, ['state', s])
    if (v !== undefined && getIn(d.doc.theme, ['state', s]) === undefined) d.set('theme.json', ['state', s], v)
  }

  const files = new Map<string, string>()
  const here = fontList(d.doc)
  const fonts = fontList(from)
  const wanted = fonts.filter((f) => needs.files.has(String(f['src'])) && !here.some((g) => g['family'] === f['family'] && g['weight'] === f['weight']))
  for (const path of needs.files) {
    const isFont = fonts.some((f) => f['src'] === path)
    if (isFont && !wanted.some((f) => f['src'] === path)) continue
    const bytes = from.files.get(path)
    if (!(bytes instanceof Uint8Array)) continue
    let to = path
    for (let n = 2; d.doc.files.has(to) && !sameBytes(d.doc.files.get(to), bytes); n++) to = path.replace(/(\.\w+)$/, `-${n}$1`)
    if (!d.doc.files.has(to)) {
      d.put(to, bytes)
      added.files++
    }
    if (to !== path) files.set(path, to)
  }
  if (wanted.length > 0) {
    d.set('theme.json', ['fonts'], [...here, ...wanted.map((f) => ({ ...f, src: files.get(String(f['src'])) ?? f['src']! }))])
    for (const [p, c] of from.files) if (p.startsWith('licenses/') && !d.doc.files.has(p)) d.put(p, c)
  }

  const names = new Map<string, string>()
  const taken = new Set(d.doc.componentNames)
  for (const c of needs.components) {
    const mine = d.doc.json(d.doc.componentFile(c))
    if (mine && !sameJson(mine, from.json(from.componentFile(c))!)) names.set(c, freshId(c, taken))
  }
  // What shows a component under its new name is no longer the same as the one here, even if it was written the same.
  for (let grew = names.size > 0; grew; ) {
    grew = false
    for (const c of needs.components) {
      if (names.has(c) || !d.doc.json(d.doc.componentFile(c))) continue
      const root = from.json(from.componentFile(c))?.['root']
      if (!isObject(root) || ![...shownBy(root)].some((x) => names.has(x))) continue
      names.set(c, freshId(c, taken))
      grew = true
    }
  }
  const adapt = (v: Json): Json => {
    if (typeof v === 'string') {
      let text = files.get(v) ?? v
      for (const [a, b] of files) if (text.includes(`'${a}'`)) text = text.replaceAll(`'${a}'`, `'${b}'`)
      return text
    }
    if (Array.isArray(v)) return v.map(adapt)
    if (!isObject(v)) return v
    const out = Object.fromEntries(Object.entries(v).map(([k, x]) => [k, adapt(x)])) as JsonObject
    const component = out['component']
    if (out['type'] === 'use' && typeof component === 'string') out['component'] = names.get(component) ?? component
    // A button to a page this theme does not have would be an error.
    const page = out['page']
    if (out['do'] === 'nav.open' && typeof page === 'string' && !page.includes('{{') && !d.doc.pages.some((p) => p.id === page)) return { do: 'nav.home' }
    return out
  }
  for (const c of needs.components) {
    const def = from.json(from.componentFile(c))
    const name = names.get(c) ?? c
    if (def && !d.doc.json(d.doc.componentFile(name))) d.put(d.doc.componentFile(name), adapt(def) as JsonObject)
    if (components.includes(c)) added.modules.push(name)
  }
  return roots.map((r) => adapt(r) as JsonObject)
}

function sameBytes(a: Content | undefined, b: Uint8Array): boolean {
  return a instanceof Uint8Array && a.length === b.length && a.every((x, i) => x === b[i])
}
