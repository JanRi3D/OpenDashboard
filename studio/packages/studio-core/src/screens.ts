import type { ThemeDocument } from './document.ts'
import { effectiveNode, targetFiles, type Draft, type Editor, type Target } from './editor.ts'
import { getIn, isObject, type JsonObject } from './json.ts'
import { pageFiles } from './operations.ts'

/** The screen classes a theme usually has. The first one whose condition holds for a screen is used. */
export const SCREENS: readonly { id: string; label: string; about: string; when: string; reference: [number, number] }[] = [
  { id: 'ultrawide', label: 'Ultrawide', about: 'More than twice as wide as high, such as 1920 × 720', when: 'aspect >= 2.2', reference: [1920, 720] },
  { id: 'wide', label: 'Wide', about: 'Such as 1280 × 720 or 1024 × 600', when: 'aspect >= 1.2', reference: [1280, 720] },
  { id: 'tall', label: 'Upright', about: 'Higher than wide, or nearly square', when: 'aspect < 1.2', reference: [720, 1280] },
]

export const screenLabel = (id: string) => SCREENS.find((s) => s.id === id)?.label ?? id

/** Something that is different on one screen class. */
export interface Difference {
  id: string
  keys: string[]
}

/** The nodes of what is open that look different or lie somewhere else on [screen]. */
export function differences(doc: ThemeDocument, target: Target, screen: string): Difference[] {
  const out: Difference[] = []
  for (const f of targetFiles(doc, target, screen)) {
    for (const e of doc.nodes(f).values()) {
      const v = getIn(e.node, ['variants', screen])
      if (isObject(v) && Object.keys(v).length > 0) out.push({ id: e.id, keys: Object.keys(v) })
    }
  }
  return out
}

/** Makes nodes the same as on the other screens again: one property, or all of them. */
export function sameAsOthers(editor: Editor, ids: readonly string[], key: string | null = null) {
  editor.edit('Same as on the other screens', (d) => {
    for (const id of ids) {
      const e = d.entry(id)
      if (e) d.set(e.file, [...e.path, 'variants', d.screen, ...(key === null ? [] : [key])], undefined)
    }
  })
}

/** The file a page has for one screen class alone, if it has one. */
export function ownLayout(doc: ThemeDocument, page: string, screen: string): string | null {
  const p = doc.pages.find((x) => x.id === page)
  const own = p && getIn(doc.theme, ['pages', p.index, 'variants', screen])
  return typeof own === 'string' ? own : null
}

/**
 * Gives a page a layout of its own for a screen class, starting from what the screen shows now, or takes it away.
 * In a layout of its own, things can also be added, left out and put into other containers.
 */
export function setOwnLayout(editor: Editor, page: string, screen: string, own: boolean) {
  const doc = editor.doc
  const p = doc.pages.find((x) => x.id === page)
  const old = ownLayout(doc, page, screen)
  if (!p || own === (old !== null)) return
  if (!own) {
    editor.edit('Use the general layout', (d) => {
      d.set('theme.json', ['pages', p.index, 'variants', screen], undefined)
      if (old && !d.doc.pages.some((x) => pageFiles(d.doc, x.id).includes(old))) d.put(old, undefined)
    }, { select: [] })
    return
  }
  const source = doc.json(p.src)
  if (!source || !isObject(source['root'])) return
  let file = `pages/${page}-${screen}.json`
  for (let n = 2; doc.files.has(file); n++) file = `pages/${page}-${screen}-${n}.json`
  const root = flat(source['root'], screen)
  editor.edit('Own layout for this screen', (d) => {
    d.put(file, { ...source, root })
    d.set('theme.json', ['pages', p.index, 'variants', screen], file)
  })
}

/** [node] as [screen] sees it, with nothing left that depends on the screen. */
function flat(node: JsonObject, screen: string): JsonObject {
  const { variants: _, ...rest } = effectiveNode(node, screen)
  const out = rest as JsonObject
  // What the screen never shows does not become part of its layout.
  if (Array.isArray(out['children'])) out['children'] = out['children'].filter(isObject).filter((c) => effectiveNode(c, screen)['visibleWhen'] !== 'false').map((c) => flat(c, screen))
  for (const k of ['default', 'template']) if (isObject(out[k])) out[k] = flat(out[k], screen)
  return out
}

/** Lets the theme support a screen class it had no layout for, or takes one away with everything written for it. */
export function setScreenClass(editor: Editor, id: string, on: boolean) {
  const doc = editor.doc
  const list = Array.isArray(doc.theme['screens']) ? doc.theme['screens'] : []
  const has = list.some((s) => isObject(s) && s['id'] === id)
  if (has === on || (!on && list.length < 2)) return
  if (on) {
    const s = SCREENS.find((x) => x.id === id)
    if (!s) return
    const rank = (x: unknown) => SCREENS.findIndex((y) => isObject(x) && y.id === x['id'])
    const next = [...list, { id, when: s.when, reference: [...s.reference] }]
    // The narrower condition has to come first, or it would never be asked.
    if (next.every((x) => rank(x) >= 0)) next.sort((a, b) => rank(a) - rank(b))
    editor.edit('Support a screen', (d) => {
      d.set('theme.json', ['screens'], next)
      tell(d)
    })
    return
  }
  editor.edit('Do not support a screen', (d) => {
    d.set('theme.json', ['screens'], list.filter((s) => !isObject(s) || s['id'] !== id))
    for (const p of doc.pages) {
      const file = ownLayout(d.doc, p.id, id)
      if (!file) continue
      d.set('theme.json', ['pages', p.index, 'variants', id], undefined)
      if (!d.doc.pages.some((x) => pageFiles(d.doc, x.id).includes(file))) d.put(file, undefined)
    }
    forget(d, id)
    tell(d)
  })
}

/** The manifest says which screens the theme is made for, so that this is known before the theme is opened. */
function tell(d: Draft) {
  if (Array.isArray(d.doc.manifest['screens'])) d.set('manifest.json', ['screens'], d.doc.screens.map((s) => s.id))
}

function forget(d: Draft, screen: string) {
  for (const [file, content] of d.doc.files) {
    if (!isObject(content) || !(file === d.doc.shellFile || /^(pages|components)\//.test(file))) continue
    for (const e of d.doc.nodes(file).values()) if (getIn(e.node, ['variants', screen]) !== undefined) d.set(file, [...e.path, 'variants', screen], undefined)
  }
}
