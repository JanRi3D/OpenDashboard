import type { ThemeDocument } from './document.ts'
import { getIn, isObject, type JsonObject } from './json.ts'
import { paramsOf } from './modules.ts'
import { statesOf } from './tokens.ts'

/** A property that can change while the theme runs: by a rule, and some of them gradually. */
export interface Changeable {
  key: string
  label: string
  kind: 'color' | 'stroke' | 'number' | 'level' | 'text' | 'icon' | 'offset'
  /** Whether a change can take time. */
  gradual: boolean
}

const FILL: Changeable = { key: 'fill', label: 'Fill', kind: 'color', gradual: true }
const STROKE: Changeable = { key: 'stroke', label: 'Border', kind: 'stroke', gradual: true }
const COLOR: Changeable = { key: 'color', label: 'Colour', kind: 'color', gradual: true }
// As the panel calls them for a level and a gauge.
const FILLED: Changeable = { ...FILL, label: 'Filled part' }
const TRACK: Changeable = { key: 'track', label: 'Background', kind: 'color', gradual: true }
const VALUE: Changeable = { key: 'value', label: 'Value', kind: 'level', gradual: true }
const TEXT: Changeable = { key: 'text', label: 'Text', kind: 'text', gradual: false }
const ICON: Changeable = { key: 'icon', label: 'Drawing', kind: 'icon', gradual: false }
const PICTURE: Changeable = { key: 'src', label: 'Picture', kind: 'icon', gradual: false }
const ALWAYS: readonly Changeable[] = [
  { key: 'opacity', label: 'Opacity', kind: 'number', gradual: true },
  { key: 'scale', label: 'Size', kind: 'number', gradual: true },
  { key: 'rotate', label: 'Turn', kind: 'number', gradual: true },
  { key: 'translate', label: 'Shift', kind: 'offset', gradual: true },
]

const BY_TYPE: Readonly<Record<string, readonly Changeable[]>> = {
  frame: [FILL, STROKE],
  repeat: [FILL, STROKE],
  scroll: [FILL, STROKE],
  shape: [FILL, STROKE],
  text: [COLOR, TEXT],
  icon: [COLOR, ICON],
  image: [COLOR, PICTURE],
  input: [COLOR],
  progress: [FILLED, TRACK, VALUE],
  gauge: [FILLED, TRACK, VALUE],
}

export const changeable = (type: string): readonly Changeable[] => [...(BY_TYPE[type] ?? []), ...ALWAYS]

/** What fills a level from one end to the other, in the units data comes in: 240 km/h, 7,000 turns, 800 km, 4 bar. */
const FULL: Readonly<Record<string, readonly [number, number]>> = {
  speed: [0, 66.67],
  rotation: [0, 7000],
  distance: [0, 800000],
  pressure: [0, 400],
  temperature: [-20, 50],
}

/** A level goes from 0 to 1. What is measured otherwise is carried over to that range, which the author can change. */
export function levelBinding(key: string, quantity: string): string {
  const range = /temperature\.(coolant|oil)$/.test(key) ? ([40, 130] as const) : key.endsWith('battery.voltage') ? ([10, 16] as const) : FULL[quantity]
  return range ? `{{ mapRange(${key}, ${range[0]}, ${range[1]}, 0, 1) }}` : `{{ ${key} }}`
}

/** What a rule first gives a property: something that can be seen. */
export function ruleStart(doc: ThemeDocument, c: Changeable): JsonObject[string] {
  const colors = getIn(doc.theme, ['tokens', 'color'])
  const color = isObject(colors) ? `$color.${['accent', 'warn', 'ink'].find((n) => n in colors) ?? Object.keys(colors)[0]}` : '#FFB224'
  switch (c.kind) {
    case 'color':
      return color
    case 'stroke':
      return { color }
    case 'level':
      return 0
    case 'text':
      return 'Text'
    case 'icon':
      return [...doc.files.keys()].find((f) => f.startsWith('assets/icons/')) ?? ''
    case 'offset':
      return [0, 8]
    default:
      return c.key === 'rotate' ? 45 : c.key === 'scale' ? 0.96 : 0.6
  }
}

/** Common conditions, in words. */
export const CONDITIONS: readonly { label: string; text: string }[] = [
  { label: 'While it is pressed', text: 'pressed' },
  { label: 'Faster than 130 km/h', text: 'vehicle.speed > 36.1111' },
  { label: 'Fuel below 12 %', text: 'vehicle.fuel.level < 0.12' },
  { label: 'While music plays', text: "media.state == 'playing'" },
  { label: 'A door is open', text: 'vehicle.doors.open' },
  { label: 'Between 22 and 6 o’clock', text: 'hour(system.time) >= 22 || hour(system.time) < 6' },
]

export const EASINGS: readonly { id: string; label: string; curve: readonly [number, number, number, number] }[] = [
  { id: 'ease-out', label: 'Quick start, soft end', curve: [0, 0, 0.58, 1] },
  { id: 'ease-in-out', label: 'Soft start and end', curve: [0.42, 0, 0.58, 1] },
  { id: 'ease', label: 'Soft', curve: [0.25, 0.1, 0.25, 1] },
  { id: 'ease-in', label: 'Soft start, quick end', curve: [0.42, 0, 1, 1] },
  { id: 'linear', label: 'Even', curve: [0, 0, 1, 1] },
]

export const PAGE_TRANSITIONS: readonly (readonly [string, string])[] = [
  ['none', 'At once'],
  ['fade', 'Fade'],
  ['slide', 'Slide'],
  ['rise', 'Rise'],
]

// ------------------------------------------------------------------------------------------------ help for formulas

export interface FunctionHelp {
  name: string
  /** How it is written, with the words for its arguments. */
  form: string
  about: string
  example: string
}

export const FUNCTIONS: readonly FunctionHelp[] = [
  { name: 'format', form: "format(value, 'style')", about: 'The value as text, in the units the user reads', example: "format(vehicle.speed, 'speed')" },
  { name: 'unit', form: 'unit(name)', about: 'The unit the user reads a value in, such as km/h', example: 'unit(vehicle.speed)' },
  { name: 'available', form: 'available(name)', about: 'Whether there is a value right now', example: 'available(vehicle.speed)' },
  { name: 'status', form: 'status(name)', about: 'Why there is no value, or stale if it is old', example: "status(vehicle.speed) == 'stale'" },
  { name: 'mapRange', form: 'mapRange(x, from low, from high, to low, to high)', about: 'Carries a number from one range to another, such as a speed to an angle', example: 'mapRange(vehicle.speed, 0, 66.7, -130, 130)' },
  { name: 'clamp', form: 'clamp(x, low, high)', about: 'Keeps a number between two limits', example: 'clamp(vehicle.rpm, 0, 7000)' },
  { name: 'min', form: 'min(a, b, …)', about: 'The smallest of several numbers', example: 'min(vehicle.speed, 50)' },
  { name: 'max', form: 'max(a, b, …)', about: 'The largest of several numbers', example: 'max(vehicle.rpm, 800)' },
  { name: 'round', form: 'round(x)', about: 'The nearest whole number', example: 'round(vehicle.rpm / 100)' },
  { name: 'floor', form: 'floor(x)', about: 'The next whole number down', example: 'floor(vehicle.rpm / 1000)' },
  { name: 'ceil', form: 'ceil(x)', about: 'The next whole number up', example: 'ceil(vehicle.range / 1000)' },
  { name: 'hour', form: 'hour(time)', about: 'The hour from 0 to 23', example: 'hour(system.time)' },
  { name: 'minute', form: 'minute(time)', about: 'The minute from 0 to 59', example: 'minute(system.time)' },
  { name: 'upper', form: 'upper(text)', about: 'In capital letters', example: 'upper(media.title)' },
  { name: 'lower', form: 'lower(text)', about: 'In small letters', example: 'lower(media.title)' },
  { name: 'contains', form: 'contains(text, part)', about: 'Whether a text contains another one', example: "contains(media.title, 'live')" },
  { name: 'count', form: 'count(list)', about: 'How many entries a list has', example: 'count(vehicle.warnings)' },
  { name: 'first', form: 'first(list)', about: 'The first entry of a list', example: 'first(vehicle.warnings).text' },
  { name: 'app', form: "app('place')", about: 'The app the user put into a place', example: "app('home.1').label" },
]

export interface Suggestion {
  /** What is put in the place of the word being written. */
  text: string
  label: string
  about: string
  /** How many characters the caret goes back afterwards, into the brackets of a function. */
  back: number
}

export interface FormulaNames {
  keys: readonly { key: string; kind: string; label: string }[]
  styles: readonly string[]
  /** The entry of the list around the node, such as `app`. */
  items: readonly string[]
  /** The module being edited; its settings can be used. */
  component: string | null
}

/** The word of a formula the caret stands in or behind: where it starts, and whether it is a text in quotes. */
export function wordAt(text: string, caret: number): { start: number; word: string; quoted: boolean } {
  const open = text.lastIndexOf('{{', caret - 1)
  const from = open >= 0 && text.indexOf('}}', open) >= caret - 1 ? open + 2 : 0
  let quote = ''
  let quoteAt = 0
  for (let i = from; i < caret; i++) {
    const c = text[i]!
    if (quote) {
      if (c === '\\') i++
      else if (c === quote) quote = ''
    } else if (c === "'" || c === '"') {
      quote = c
      quoteAt = i + 1
    }
  }
  if (quote) return { start: quoteAt, word: text.slice(quoteAt, caret), quoted: true }
  let start = caret
  while (start > from && /[A-Za-z0-9_.]/.test(text[start - 1]!)) start--
  return { start, word: text.slice(start, caret), quoted: false }
}

/** What could be meant by the word at the caret, the best first. */
export function suggest(doc: ThemeDocument, names: FormulaNames, text: string, caret: number, most = 9): Suggestion[] {
  const { start, word, quoted } = wordAt(text, caret)
  const all: Suggestion[] = []
  const add = (t: string, label: string, about: string, back = 0) => all.push({ text: t, label, about, back })
  if (quoted) {
    const before = text.slice(0, start - 1)
    if (/format\([^()]*,\s*$/.test(before)) for (const s of names.styles) add(s, s, 'Style')
    else if (/app\(\s*$/.test(before)) return []
    else if (word.startsWith('$')) for (const n of Object.keys((getIn(doc.theme, ['tokens', 'color']) ?? {}) as JsonObject)) add(`$color.${n}`, `$color.${n}`, 'Colour')
  } else {
    if (names.component) for (const p of paramsOf(doc, names.component)) if (p.type !== 'color' && p.type !== 'action') add(`props.${p.name}`, `props.${p.name}`, `Setting: ${p.label}`)
    for (const s of statesOf(doc)) add(`state.${s.name}`, `state.${s.name}`, 'State')
    for (const item of names.items) for (const f of ['label', 'icon', 'package', 'text', 'value', 'severity']) add(`${item}.${f}`, `${item}.${f}`, 'Entry of the list')
    for (const f of FUNCTIONS) add(`${f.name}()`, f.form, f.about, 1)
    for (const k of names.keys) add(k.key, k.key, k.label)
    add('pressed', 'pressed', 'True while a finger is on it')
  }
  const w = word.toLowerCase()
  if (!w) return quoted || names.items.length > 0 ? all.slice(0, most) : []
  const rank = (s: Suggestion) => {
    const t = s.text.toLowerCase()
    if (t === w) return -1
    if (t.startsWith(w)) return 0
    if (t.split('.').some((p) => p.startsWith(w))) return 1
    if (t.includes(w)) return 2
    return s.about.toLowerCase().includes(w) ? 3 : -1
  }
  return all
    .map((s, i) => ({ s, i, r: rank(s) }))
    .filter((x) => x.r >= 0)
    .sort((a, b) => a.r - b.r || a.i - b.i)
    .slice(0, most)
    .map((x) => x.s)
}

/** The formula with a suggestion put in, and where the caret stands then. */
export function applySuggestion(text: string, caret: number, s: Suggestion): { text: string; caret: number } {
  const { start } = wordAt(text, caret)
  let end = caret
  while (end < text.length && /[A-Za-z0-9_.]/.test(text[end]!)) end++
  // Brackets that are already there are not written twice.
  const insert = s.back > 0 && text[end] === '(' ? s.text.slice(0, -2) : s.text
  return { text: text.slice(0, start) + insert + text.slice(end), caret: start + insert.length - (insert === s.text ? s.back : -1) }
}

/** Whether the caret stands where a formula is written. In a text that is only between double braces. */
export function inFormula(text: string, caret: number): boolean {
  const open = text.lastIndexOf('{{', caret - 1)
  return open >= 0 && open + 2 <= caret && !text.slice(open, caret).includes('}}')
}

/** Names in a formula that stand for nothing known. They are allowed, and simply never have a value. */
export function unknownNames(doc: ThemeDocument, names: FormulaNames, text: string): string[] {
  const parts = text.includes('{{') ? [...text.matchAll(/\{\{([\s\S]*?)\}\}/g)].map((m) => m[1]!) : [text]
  const keys = new Set(names.keys.map((k) => k.key))
  const states = new Set(statesOf(doc).map((s) => s.name))
  const params = new Set(names.component ? paramsOf(doc, names.component).map((p) => p.name) : [])
  const out = new Set<string>()
  for (const p of parts) {
    const bare = p.replace(/'(?:[^'\\]|\\.)*'|"(?:[^"\\]|\\.)*"/g, "''")
    for (const m of bare.matchAll(/(?<![\w.$])([A-Za-z_]\w*(?:\.\w+)*)(?!\s*\(|[\w.])/g)) {
      const [name, next] = [m[1]!, m[1]!.split('.')[1] ?? '']
      const first = name.split('.')[0]!
      if (/^(true|false|null|pressed|disabled)$/.test(name) || names.items.includes(first)) continue
      if (first === 'state' ? states.has(next) : first === 'props' ? params.has(next) : keys.has(name)) continue
      // A list's or an entry's own fields: `media.queue.0` and the like.
      if ([...keys].some((k) => name.startsWith(`${k}.`))) continue
      out.add(name)
    }
  }
  return [...out]
}
