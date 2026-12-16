import type { ThemeDocument } from './document.ts'
import type { Draft, Editor } from './editor.ts'
import { getIn, isObject, type Json, type JsonObject, type Path } from './json.ts'
import { asName } from './modules.ts'
import { freshId } from './operations.ts'

export type TokenGroup = 'color' | 'type' | 'size' | 'space' | 'radius' | 'stroke' | 'shadow' | 'motion'

export const TOKEN_GROUPS: readonly { id: TokenGroup; label: string; about: string }[] = [
  { id: 'color', label: 'Colours', about: 'Palettes and options can replace them' },
  { id: 'type', label: 'Text styles', about: '' },
  { id: 'motion', label: 'Motion', about: 'How long a change takes, and how it starts and ends' },
  { id: 'size', label: 'Sizes', about: 'Such as the height of every button' },
  { id: 'space', label: 'Distances', about: 'Margins and gaps' },
  { id: 'radius', label: 'Corners', about: '' },
  { id: 'stroke', label: 'Lines', about: '' },
  { id: 'shadow', label: 'Shadows', about: '' },
]

export function tokensOf(doc: ThemeDocument, group: TokenGroup): [string, Json][] {
  const g = getIn(doc.theme, ['tokens', group])
  return isObject(g) ? Object.entries(g) : []
}

const START: Record<TokenGroup, Json> = {
  color: '#808080',
  type: { size: 24, lineHeight: 1.25 },
  size: 64,
  space: 24,
  radius: 16,
  stroke: 2,
  shadow: { x: 0, y: 8, blur: 24, color: '#00000080' },
  motion: { duration: 200, easing: 'ease-out' },
}

/** Adds a token under a free name, with the value of [from] if there is one. Returns its name. */
export function addToken(editor: Editor, group: TokenGroup, label: string, from?: string): string {
  const doc = editor.doc
  const name = freshId(asName(label, group), new Set(tokensOf(doc, group).map(([n]) => n)))
  let value = (from === undefined ? undefined : getIn(doc.theme, ['tokens', group, from])) ?? START[group]
  if (group === 'type' && isObject(value) && value['font'] === undefined) {
    const font = getIn(doc.theme, ['fonts', 0, 'family'])
    if (typeof font === 'string') value = { font, ...value }
  }
  editor.edit('Add to the theme', (d) => d.set('theme.json', ['tokens', group, name], value))
  return name
}

export function setToken(editor: Editor, group: TokenGroup, name: string, path: Path, value: Json | undefined) {
  editor.edit('Change the theme', (d) => d.set('theme.json', ['tokens', group, name, ...path], value), { merge: `token:${group}.${name}.${path.join('.')}` })
}

/** In how many places the theme uses a token. Palettes and options that only give it another value do not count. */
export function tokenUses(doc: ThemeDocument, group: string, name: string): number {
  const at = mention(group, name)
  let n = 0
  const look = (v: Json) => {
    if (typeof v === 'string') n += v.match(at)?.length ?? 0
    else if (Array.isArray(v)) v.forEach(look)
    else if (isObject(v)) Object.values(v).forEach(look)
  }
  for (const c of doc.files.values()) if (isObject(c)) look(c)
  return n
}

const mention = (group: string, name: string) => new RegExp(`\\$${group}\\.${name}(?![A-Za-z0-9_-])`, 'g')

/** Gives a token another name everywhere. Returns the name it got, or null if it stays as it was. */
export function renameToken(editor: Editor, group: TokenGroup, name: string, label: string): string | null {
  const doc = editor.doc
  const wanted = asName(label, name)
  if (wanted === name || getIn(doc.theme, ['tokens', group, name]) === undefined) return null
  const next = freshId(wanted, new Set(tokensOf(doc, group).map(([n]) => n)))
  editor.edit('Rename', (d) => {
    replaceMentions(d, group, name, `$${group}.${next}`)
    renameKey(d, ['tokens', group], name, next)
    if (group === 'color') for (const p of palettesOf(d.doc)) renameKey(d, ['palettes', p.id, 'color'], name, next)
    eachSet(d.doc, (path, set) => {
      if (`${group}.${name}` in set) renameKey(d, path, `${group}.${name}`, `${group}.${next}`)
    })
  })
  return next
}

/**
 * Takes a token out of the theme. What used it uses [instead] from now on; without one, a colour or a number is
 * written out where it was used. Returns false if it is needed and nothing can take its place.
 */
export function removeToken(editor: Editor, group: TokenGroup, name: string, instead: string | null = null): boolean {
  const doc = editor.doc
  const value = getIn(doc.theme, ['tokens', group, name])
  if (value === undefined) return false
  const literal = typeof value === 'string' || typeof value === 'number' ? value : null
  if (instead === null && literal === null && tokenUses(doc, group, name) > 0) return false
  return editor.edit('Delete from the theme', (d) => {
    replaceMentions(d, group, name, instead === null ? literal : `$${group}.${instead}`)
    d.set('theme.json', ['tokens', group, name], undefined)
    if (group === 'color') for (const p of palettesOf(d.doc)) dropKey(d, ['palettes', p.id, 'color'], name)
    eachSet(d.doc, (path, set) => {
      if (`${group}.${name}` in set) dropKey(d, path, `${group}.${name}`)
    })
  })
}

function replaceMentions(d: Draft, group: string, name: string, by: Json | null) {
  const at = mention(group, name)
  const whole = `$${group}.${name}`
  const look = (v: Json): Json => {
    if (typeof v === 'string') return v === whole && by !== null ? by : v.includes(whole) ? v.replace(at, () => String(by)) : v
    if (Array.isArray(v)) {
      const out = v.map(look)
      return out.every((x, i) => x === v[i]) ? v : out
    }
    if (!isObject(v)) return v
    let out: JsonObject | null = null
    for (const [k, x] of Object.entries(v)) {
      const y = look(x)
      if (y !== x) (out ??= { ...v })[k] = y
    }
    return out ?? v
  }
  for (const [file, c] of d.doc.files) {
    if (!isObject(c)) continue
    const next = look(c)
    if (next !== c) d.put(file, next as JsonObject)
  }
}

function renameKey(d: Draft, path: Path, from: string, to: string) {
  const o = getIn(d.doc.theme, path)
  if (isObject(o) && from in o) d.set('theme.json', path, Object.fromEntries(Object.entries(o).map(([k, v]) => [k === from ? to : k, v])) as JsonObject)
}

function dropKey(d: Draft, path: Path, key: string) {
  const o = getIn(d.doc.theme, path)
  if (!isObject(o) || !(key in o)) return
  const { [key]: _, ...rest } = o
  // A palette without colours is still a palette, and so is a choice that changes nothing.
  d.set('theme.json', path, Object.keys(rest).length > 0 ? (rest as JsonObject) : undefined)
}

/** Every place where a choice of an option replaces tokens. */
function eachSet(doc: ThemeDocument, visit: (path: Path, set: JsonObject) => void) {
  optionsOf(doc).forEach((o, i) =>
    o.choices.forEach((c, k) => {
      const path = ['options', i, 'choices', k, 'set']
      if (!c.set) return
      if (isObject(c.set['dark']) || isObject(c.set['light'])) {
        for (const s of ['dark', 'light']) if (isObject(c.set[s])) visit([...path, s], c.set[s])
      } else visit(path, c.set)
    }),
  )
}

// ------------------------------------------------------------------------------------------------ palettes

export interface Palette {
  id: string
  label: string
  scheme: 'dark' | 'light'
}

export function palettesOf(doc: ThemeDocument): Palette[] {
  const all = doc.theme['palettes']
  if (!isObject(all)) return []
  return Object.entries(all).flatMap(([id, p]) => (isObject(p) ? [{ id, label: typeof p['label'] === 'string' ? p['label'] : id, scheme: p['scheme'] === 'light' ? ('light' as const) : ('dark' as const) }] : []))
}

/** A new palette that starts with the colours of [from], or with the theme's own. */
export function addPalette(editor: Editor, label: string, from: string | null): string {
  const doc = editor.doc
  const id = freshId(asName(label, 'palette').toLowerCase(), new Set(palettesOf(doc).map((p) => p.id)))
  const old = from === null ? undefined : getIn(doc.theme, ['palettes', from])
  const first = palettesOf(doc).length === 0
  editor.edit('Add a palette', (d) => {
    // Without palettes the theme's colours were the only ones. They stay a choice of their own.
    if (first) d.set('theme.json', ['palettes', 'standard'], { label: 'Standard', scheme: 'dark' })
    d.set('theme.json', ['palettes', id], { ...(isObject(old) ? old : { scheme: 'dark' }), label })
  })
  return id
}

export function changePalette(editor: Editor, id: string, key: 'label' | 'scheme', value: string) {
  editor.edit('Change a palette', (d) => d.set('theme.json', ['palettes', id, key], value), { merge: `palette:${id}:${key}` })
}

export function removePalette(editor: Editor, id: string): boolean {
  const rest = palettesOf(editor.doc).filter((p) => p.id !== id)
  if (rest.length === 0) return false
  return editor.edit('Delete a palette', (d) => {
    d.set('theme.json', ['palettes', id], undefined)
    for (const mode of ['day', 'night']) {
      if (getIn(d.doc.theme, ['modes', mode]) !== id) continue
      const like = rest.find((p) => p.scheme === (mode === 'day' ? 'light' : 'dark')) ?? rest[0]!
      d.set('theme.json', ['modes', mode], like.id)
    }
  })
}

// ------------------------------------------------------------------------------------------------ choices for the user

export interface Choice {
  id: string
  label: string
  /** Tokens it replaces, either directly or separately under `dark` and `light`. */
  set: JsonObject | null
}

export interface Option {
  id: string
  label: string
  default: string
  choices: Choice[]
}

const textOf = (v: Json | undefined, otherwise = '') => (typeof v === 'string' ? v : otherwise)

export function optionsOf(doc: ThemeDocument): Option[] {
  const list = doc.theme['options']
  if (!Array.isArray(list)) return []
  return list.map((o) => {
    const v = isObject(o) ? o : {}
    const id = textOf(v['id'])
    const choices = Array.isArray(v['choices']) ? v['choices'].filter(isObject) : []
    return {
      id,
      label: textOf(v['label'], id),
      default: textOf(v['default']),
      choices: choices.map((c) => ({ id: textOf(c['id']), label: textOf(c['label'], textOf(c['id'])), set: isObject(c['set']) ? c['set'] : null })),
    }
  })
}

/** A new question for the user of the theme, with two answers. */
export function addOption(editor: Editor, label: string): string {
  const doc = editor.doc
  const id = freshId(asName(label, 'option').toLowerCase(), new Set(optionsOf(doc).map((o) => o.id)))
  const option: JsonObject = { id, label, default: 'normal', choices: [{ id: 'normal', label: 'Normal' }, { id: 'other', label: 'Other' }] }
  editor.edit('Add a choice for the user', (d) => d.set('theme.json', ['options'], [...((d.doc.theme['options'] as Json[] | undefined) ?? []), option]))
  return id
}

export function removeOption(editor: Editor, index: number) {
  editor.edit('Delete a choice for the user', (d) => d.set('theme.json', ['options', index], undefined))
}

export function changeOption(editor: Editor, index: number, path: Path, value: Json | undefined) {
  editor.edit('Change a choice for the user', (d) => d.set('theme.json', ['options', index, ...path], value), { merge: `option:${index}:${path.join('.')}` })
}

export function addChoice(editor: Editor, index: number, label: string) {
  const o = optionsOf(editor.doc)[index]
  if (!o) return
  const id = freshId(asName(label, 'choice').toLowerCase(), new Set(o.choices.map((c) => c.id)))
  editor.edit('Add an answer', (d) => d.set('theme.json', ['options', index, 'choices', o.choices.length], { id, label }))
}

export function removeChoice(editor: Editor, index: number, choice: number) {
  const o = optionsOf(editor.doc)[index]
  const gone = o?.choices[choice]
  if (!o || !gone || o.choices.length < 2) return
  editor.edit('Delete an answer', (d) => {
    d.set('theme.json', ['options', index, 'choices', choice], undefined)
    if (o.default === gone.id) d.set('theme.json', ['options', index, 'default'], o.choices.find((c) => c !== gone)!.id)
  })
}

/** What a choice replaces, for a dark palette or a light one. Without a difference both are the same. */
export function choiceSet(choice: Choice, scheme: 'dark' | 'light'): JsonObject {
  const s = choice.set
  if (!s) return {}
  if (!isObject(s['dark']) && !isObject(s['light'])) return s
  return isObject(s[scheme]) ? s[scheme] : {}
}

export const isSplit = (choice: Choice) => isObject(choice.set?.['dark']) || isObject(choice.set?.['light'])

/** Lets a choice replace a token; undefined stops that. [scheme] null means for dark and light alike. */
export function setChoiceToken(editor: Editor, index: number, choice: number, scheme: 'dark' | 'light' | null, token: string, value: Json | undefined) {
  const path: Path = ['options', index, 'choices', choice, 'set', ...(scheme ? [scheme] : [])]
  editor.edit(
    'Change an answer',
    (d) => {
      if (value === undefined) dropKey(d, path, token)
      else d.set('theme.json', [...path, token], value)
    },
    { merge: `choice:${path.join('.')}:${token}` },
  )
}

/** Lets a choice give dark and light palettes different values, or the same ones again. */
export function splitChoice(editor: Editor, index: number, choice: number, split: boolean) {
  const c = optionsOf(editor.doc)[index]?.choices[choice]
  if (!c || isSplit(c) === split) return
  const value: JsonObject = split ? { dark: c.set ?? {}, light: c.set ?? {} } : { ...choiceSet(c, 'light'), ...choiceSet(c, 'dark') }
  editor.edit('Change an answer', (d) => d.set('theme.json', ['options', index, 'choices', choice, 'set'], value))
}

// ------------------------------------------------------------------------------------------------ states

export type StateType = 'boolean' | 'choice' | 'text' | 'number'

export interface State {
  name: string
  type: StateType
  default: Json | undefined
  values: string[]
}

export function statesOf(doc: ThemeDocument): State[] {
  const all = doc.theme['state']
  if (!isObject(all)) return []
  return Object.entries(all).flatMap(([name, s]) =>
    isObject(s) ? [{ name, type: textOf(s['type'], 'text') as StateType, default: s['default'], values: Array.isArray(s['values']) ? s['values'].map(String) : [] }] : [],
  )
}

const STATE_START: Record<StateType, JsonObject> = {
  boolean: { type: 'boolean', default: false },
  choice: { type: 'choice', values: ['one', 'two'], default: 'one' },
  text: { type: 'text', default: '' },
  number: { type: 'number', default: 0 },
}

export function addState(editor: Editor, label: string, type: StateType): string {
  const name = freshId(asName(label, 'state').replace(/-/g, '_'), new Set(statesOf(editor.doc).map((s) => s.name))).replace(/-/g, '_')
  editor.edit('Add a state', (d) => d.set('theme.json', ['state', name], STATE_START[type]))
  return name
}

export function changeState(editor: Editor, name: string, key: 'default' | 'values', value: Json) {
  editor.edit(
    'Change a state',
    (d) => {
      d.set('theme.json', ['state', name, key], value)
      const first = Array.isArray(value) ? value[0] : undefined
      if (key === 'values' && Array.isArray(value) && first !== undefined && !value.includes(getIn(d.doc.theme, ['state', name, 'default'])!)) d.set('theme.json', ['state', name, 'default'], first)
    },
    { merge: `state:${name}:${key}` },
  )
}

/** In how many places the theme reads or sets a state. */
export function stateUses(doc: ThemeDocument, name: string): number {
  const at = new RegExp(`\\bstate\\.${name}(?![A-Za-z0-9_])`, 'g')
  let n = 0
  const look = (v: Json) => {
    if (typeof v === 'string') n += v.match(at)?.length ?? 0
    else if (Array.isArray(v)) v.forEach(look)
    else if (isObject(v)) {
      if (typeof v['do'] === 'string' && v['do'].startsWith('state.') && v['name'] === name) n++
      Object.values(v).forEach(look)
    }
  }
  for (const [file, c] of doc.files) if (isObject(c) && /^(pages|components)\//.test(file)) look(c)
  if (doc.shellFile) look(doc.json(doc.shellFile) ?? {})
  return n
}

export function removeState(editor: Editor, name: string): boolean {
  if (stateUses(editor.doc, name) > 0) return false
  return editor.edit('Delete a state', (d) => d.set('theme.json', ['state', name], undefined))
}
