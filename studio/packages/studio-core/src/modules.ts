import { eachNode, renameNodes, type NodeEntry, type ThemeDocument } from './document.ts'
import type { Draft, Editor } from './editor.ts'
import { boxOf, round, union } from './geometry.ts'
import { getIn, isObject, type Json, type JsonObject, type Path } from './json.ts'
import { beside, freshId, instancesOf, putInPlace, takenIds, takesFromContent, wrapped, type Measure } from './operations.ts'

/** The kinds of settings a module can have, as the format names them. */
export type ParamType = 'text' | 'number' | 'color' | 'icon' | 'choice' | 'action' | 'expression' | 'condition'

export interface Param {
  name: string
  type: ParamType
  label: string
  default: Json | undefined
  optional: boolean
  values: readonly string[]
}

export const CATEGORIES: readonly (readonly [string, string])[] = [
  ['time', 'Time'],
  ['media', 'Music'],
  ['vehicle', 'Car'],
  ['apps', 'Apps'],
  ['weather', 'Weather'],
  ['navigation', 'Navigation'],
  ['', 'Other'],
]

export function paramsOf(doc: ThemeDocument, component: string): Param[] {
  const params = doc.json(doc.componentFile(component))?.['params']
  if (!isObject(params)) return []
  return Object.entries(params).flatMap(([name, p]) =>
    isObject(p)
      ? [
          {
            name,
            type: (typeof p['type'] === 'string' ? p['type'] : 'text') as ParamType,
            label: typeof p['label'] === 'string' ? p['label'] : name,
            default: p['default'],
            optional: p['optional'] === true,
            values: Array.isArray(p['values']) ? p['values'].map(String) : [],
          },
        ]
      : [],
  )
}

/** A name for a file or a setting, made from what a person typed. */
export function asName(label: string, otherwise: string): string {
  const name = label
    .normalize('NFKD')
    .replace(/[^A-Za-z0-9_ -]/g, '')
    .trim()
    .replace(/[\s-]+/g, '-')
    .replace(/^[^A-Za-z]+/, '')
  return name ? name.charAt(0).toLowerCase() + name.slice(1) : otherwise
}

function freeComponent(doc: ThemeDocument, label: string): string {
  return freshId(asName(label, 'module').toLowerCase(), new Set(doc.componentNames))
}

const freeSetting = (doc: ThemeDocument, component: string, label: string, type: ParamType) =>
  freshId(asName(label, type).replace(/-/g, '_'), new Set(paramsOf(doc, component).map((p) => p.name))).replace(/-/g, '_')

// ------------------------------------------------------------------------------------------------ how a setting is used

const NAME = /[A-Za-z0-9_]/

/** Replaces `props.name` in an expression, but not inside quotes and not `props.name2`. */
function inExpression(text: string, replace: (name: string) => string | null): string {
  let out = ''
  for (let i = 0; i < text.length; ) {
    const c = text[i]!
    if (c === "'" || c === '"') {
      const from = i
      for (i++; i < text.length && text[i] !== c; i++) if (text[i] === '\\') i++
      out += text.slice(from, ++i)
    } else if (text.startsWith('props.', i) && (i === 0 || !/[A-Za-z0-9_.]/.test(text[i - 1]!))) {
      let end = i + 6
      while (end < text.length && NAME.test(text[end]!)) end++
      out += replace(text.slice(i + 6, end)) ?? text.slice(i, end)
      i = end
    } else {
      out += c
      i++
    }
  }
  return out
}

/** Properties that hold an expression without braces around it. */
const isExpressionKey = (key: string | number | undefined) => key === 'visibleWhen' || key === 'if' || key === 'where' || key === 'source'
const ALONE = /^\{\{\s*props\.([A-Za-z0-9_]+)\s*\}\}$/
const BOUND = /^\{\{((?:(?!\{\{|\}\})[\s\S])*)\}\}$/

/** A key nobody provides: the language has no word for "no value". */
const NOTHING = 'none.given'

interface Given {
  type: ParamType
  /** Null if nobody filled it in. */
  value: Json | null
}

/**
 * Replaces the settings of a module wherever [node] uses them. [give] returns what a setting stands for; undefined
 * leaves it as it is.
 */
function fillIn(doc: ThemeDocument, node: JsonObject, give: (name: string) => Given | undefined): JsonObject {
  const expression = (name: string): string | null => {
    const g = give(name)
    if (!g) return null
    const { type, value } = g
    if (value === null || typeof value === 'object') return NOTHING
    if (typeof value !== 'string') return String(value)
    if (type === 'expression' || type === 'condition') return isSimple(value) ? value.trim() : `(${value})`
    const bound = BOUND.exec(value)
    if (bound) return `(${bound[1]!.trim()})`
    return `'${value.replace(/\\/g, '\\\\').replace(/'/g, "\\'")}'`
  }
  const GONE = Symbol('gone')
  const look = (v: Json, key: string | number | undefined, component: string | null): Json | typeof GONE => {
    if (typeof v === 'string') {
      if (!v.includes('props.')) return v
      const type = component !== null && typeof key === 'string' ? paramType(doc, component, key) : undefined
      if (isExpressionKey(key) || type === 'expression' || type === 'condition') return inExpression(v, expression)
      const alone = ALONE.exec(v)
      if (alone) {
        const g = give(alone[1]!)
        if (!g) return v
        if (g.value === null) return GONE
        return (g.type === 'expression' || g.type === 'condition') && typeof g.value === 'string' ? `{{ ${g.value} }}` : g.value
      }
      return v.replace(/\{\{([\s\S]*?)\}\}/g, (whole, inside: string) => {
        const one = /^\s*props\.([A-Za-z0-9_]+)\s*$/.exec(inside)
        const g = one ? give(one[1]!) : undefined
        if (g && g.type === 'text' && typeof g.value === 'string') return g.value
        const done = inExpression(inside, expression)
        return done === inside ? whole : `{{${done}}}`
      })
    }
    if (Array.isArray(v)) {
      const out = v.map((x, i) => look(x, i, component))
      return out.every((x, i) => x === v[i]) ? v : (out.filter((x) => x !== GONE) as Json[])
    }
    if (!isObject(v)) return v
    const own = v['type'] === 'use' && typeof v['component'] === 'string' ? v['component'] : null
    let out: JsonObject | null = null
    for (const [k, x] of Object.entries(v)) {
      const y = look(x, k, (k === 'props' && own) || (key === 'props' ? component : null))
      if (y === x) continue
      out ??= { ...v }
      if (y === GONE) delete out[k]
      else out[k] = y as Json
    }
    return out ?? v
  }
  return look(node, undefined, null) as JsonObject
}

const isSimple = (e: string) => /^[\w.]+$/.test(e.trim()) || /^\w+\([^()]*\)$/.test(e.trim())

function paramType(doc: ThemeDocument, component: string, param: string): ParamType | undefined {
  return paramsOf(doc, component).find((p) => p.name === param)?.type
}

/** Names of the settings [node] uses. */
export function usedSettings(doc: ThemeDocument, node: JsonObject): Set<string> {
  const out = new Set<string>()
  fillIn(doc, node, (name) => void out.add(name))
  return out
}

// ------------------------------------------------------------------------------------------------ properties that can become settings

/** Conditions and expression parameters are written without braces. */
function isBare(doc: ThemeDocument, node: JsonObject, path: Path): boolean {
  if (isExpressionKey(path.at(-1))) return true
  if (path[0] !== 'props') return false
  const t = paramType(doc, String(node['component']), String(path[1]))
  return t === 'expression' || t === 'condition'
}

const NUMBERS = ['opacity', 'rotate', 'scale', 'size', 'thickness', 'startAngle', 'endAngle', 'limit', 'maxLines']

/** Which kind of setting a property of a node can become; null if it cannot. */
export function settingType(doc: ThemeDocument, node: JsonObject, path: Path): ParamType | null {
  const key = String(path[0])
  const last = String(path.at(-1))
  const value = getIn(node, path)
  // What already uses a setting cannot be the starting value of another one.
  if (value !== undefined && JSON.stringify(value).includes('props.')) return null
  if (key === 'props') return path.length === 2 && node['type'] === 'use' ? (paramType(doc, String(node['component']), last) ?? null) : null
  if (key === 'on') return path.length === 2 ? 'action' : null
  if (key === 'visibleWhen') return 'condition'
  if (key === 'text') return 'text'
  if (key === 'icon' || key === 'src') return 'icon'
  if (key === 'value') return 'expression'
  if (key === 'style' && path.length === 1) return typeof value === 'object' ? null : 'choice'
  if (['color', 'track', 'fill'].includes(key) || (key === 'stroke' && last === 'color')) return typeof value === 'object' ? null : 'color'
  if (NUMBERS.includes(key) && path.length === 1) return 'number'
  if ((key === 'radius' || key === 'padding') && path.length === 1) return typeof value === 'object' ? null : 'number'
  if (key === 'stroke' && last === 'width') return 'number'
  if (key === 'layout' && ['gap', 'columnGap', 'rowGap', 'columns'].includes(last)) return 'number'
  if (key === 'box' && path.length === 2) return typeof value === 'string' && !value.startsWith('$') ? null : 'number'
  return null
}

/** The setting a property is taken from, if it is nothing but that. */
export function settingOf(doc: ThemeDocument, node: JsonObject, path: Path): string | null {
  const v = getIn(node, path)
  if (typeof v !== 'string') return null
  return (isBare(doc, node, path) ? /^\s*props\.([A-Za-z0-9_]+)\s*$/ : ALONE).exec(v)?.[1] ?? null
}

const EMPTY: Record<ParamType, Json> = { text: '', number: 0, color: '#FFFFFF', icon: '', choice: '', action: [], expression: '0', condition: true }

/** The value of a property as the default of a setting of [type]. */
function asDefault(type: ParamType, v: Json | undefined): Json {
  if (v === undefined) return EMPTY[type]
  if (type !== 'expression') return v
  return typeof v === 'string' ? (BOUND.exec(v)?.[1]?.trim() ?? v) : String(v)
}

const entriesOf = (doc: ThemeDocument, file: string): [string, Json][] => Object.entries((getIn(doc.json(file), ['params']) ?? {}) as JsonObject)

/** Settings stand before the content, which is how the files are written by hand. */
function putParams(d: Draft, file: string, params: readonly (readonly [string, Json])[]) {
  const { root, params: _, ...rest } = d.doc.json(file) ?? {}
  const next = { ...rest } as JsonObject
  if (params.length > 0) next['params'] = Object.fromEntries(params) as JsonObject
  if (root !== undefined) next['root'] = root
  d.put(file, next)
}

/**
 * Makes a property of a node inside a module one of the module's settings. The value it has now is the value every
 * instance starts with, so nothing looks different. Returns the setting's name.
 */
export function makeSetting(editor: Editor, id: string, path: Path, label: string): string | null {
  const { target, doc } = editor.getState()
  const e = editor.entry(id)
  if (target.kind !== 'component' || !e) return null
  const type = settingType(doc, e.node, path)
  if (!type) return null
  const file = doc.componentFile(target.name)
  const name = freeSetting(doc, target.name, label, type)
  const inner = path[0] === 'props' ? paramsOf(doc, String(e.node['component'])).find((p) => p.name === path[1]) : undefined
  const param: JsonObject = { type, label, default: asDefault(type, getIn(e.node, path) ?? inner?.default) }
  if (type === 'choice') param['values'] = inner ? [...inner.values] : styleNames(doc)
  editor.edit('Make a setting', (d) => {
    putParams(d, file, [...entriesOf(d.doc, file), [name, param]])
    d.set(e.file, [...e.path, ...path], isBare(doc, e.node, path) ? `props.${name}` : `{{ props.${name} }}`)
  })
  return name
}

const styleNames = (doc: ThemeDocument): Json[] => Object.keys((getIn(doc.theme, ['tokens', 'type']) ?? {}) as JsonObject).map((n) => `$type.${n}`)

/** Lets a property follow a setting that is already there. */
export function linkSetting(editor: Editor, id: string, path: Path, name: string) {
  const e = editor.entry(id)
  if (e) editor.edit('Use a setting', (d) => d.set(e.file, [...e.path, ...path], isBare(editor.doc, e.node, path) ? `props.${name}` : `{{ props.${name} }}`))
}

/** Ends the link of a property to a setting. It keeps the value every instance starts with. */
export function unlinkSetting(editor: Editor, id: string, path: Path) {
  const { target, doc } = editor.getState()
  const e = editor.entry(id)
  if (!e || target.kind !== 'component') return
  const name = settingOf(doc, e.node, path)
  const p = paramsOf(doc, target.name).find((x) => x.name === name)
  const v = p?.default
  const value = p?.type === 'expression' && typeof v === 'string' && !isBare(doc, e.node, path) ? `{{ ${v} }}` : v
  editor.edit('Use a fixed value', (d) => d.set(e.file, [...e.path, ...path], value))
}

const NEW_DEFAULT: Record<ParamType, Json> = { text: 'Text', number: 1, color: '#FFFFFF', icon: '', choice: 'one', action: [], expression: '0.5', condition: false }

/** A setting nothing uses yet, for formulas and rules. */
export function addSetting(editor: Editor, component: string, label: string, type: ParamType): string {
  const doc = editor.doc
  const file = doc.componentFile(component)
  const name = freeSetting(doc, component, label, type)
  const param: JsonObject = { type, label, default: NEW_DEFAULT[type] }
  if (type === 'choice') param['values'] = ['one', 'two']
  if (type === 'icon') param['default'] = [...doc.files.keys()].find((f) => f.startsWith('assets/icons/')) ?? ''
  if (type === 'color' && getIn(doc.theme, ['tokens', 'color', 'ink']) !== undefined) param['default'] = '$color.ink'
  editor.edit('Add a setting', (d) => putParams(d, file, [...entriesOf(d.doc, file), [name, param]]))
  return name
}

export function changeSetting(editor: Editor, component: string, name: string, key: 'label' | 'default' | 'values' | 'optional', value: Json | undefined) {
  editor.edit('Change a setting', (d) => d.set(d.doc.componentFile(component), ['params', name, key], value), { merge: `param:${component}:${name}:${key}` })
}

export function moveSetting(editor: Editor, component: string, name: string, by: number) {
  const file = editor.doc.componentFile(component)
  const list = entriesOf(editor.doc, file)
  const from = list.findIndex(([n]) => n === name)
  const to = from + by
  if (from < 0 || to < 0 || to >= list.length) return
  const [item] = list.splice(from, 1)
  list.splice(to, 0, item!)
  editor.edit('Move a setting', (d) => putParams(d, file, list))
}

/** Takes a setting away. Where the module used it stands its default from now on, and the instances forget their values. */
export function removeSetting(editor: Editor, component: string, name: string) {
  const doc = editor.doc
  const file = doc.componentFile(component)
  const param = paramsOf(doc, component).find((p) => p.name === name)
  const root = doc.json(file)?.['root']
  if (!param || !isObject(root)) return
  const filled = fillIn(doc, root, (n) => (n === name ? given(param, undefined) : undefined))
  editor.edit('Remove a setting', (d) => {
    d.set(file, ['root'], filled)
    putParams(d, file, entriesOf(d.doc, file).filter(([n]) => n !== name))
    for (const [f, c] of doc.files) {
      if (!isObject(c)) continue
      for (const e of d.doc.nodes(f).values()) {
        if (e.type === 'use' && e.node['component'] === component && getIn(e.node, ['props', name]) !== undefined) d.set(f, [...e.path, 'props', name], undefined)
      }
    }
  })
}

/** A text nobody filled in is an empty one: a text node cannot do without. */
const given = (p: Param, value: Json | undefined): Given => ({ type: p.type, value: value ?? p.default ?? (p.type === 'text' ? '' : null) })

// ------------------------------------------------------------------------------------------------ modules as a whole

export interface NewModule {
  label: string
  category: string
  /** A module is offered for places; a part is only used inside this theme. */
  isModule: boolean
}

const definition = (m: NewModule, size: readonly number[], params: JsonObject, root: JsonObject): JsonObject => ({
  ...(m.isModule ? { kind: 'module' } : {}),
  name: m.label,
  ...(m.isModule && m.category ? { category: m.category } : {}),
  ...(m.isModule ? { size: { default: [...size] } } : {}),
  ...(Object.keys(params).length > 0 ? { params } : {}),
  root,
})

/** Why the nodes cannot become a module, or null. */
export function whyNoModule(editor: Editor, ids: readonly string[]): string | null {
  const entries = beside(editor, ids)
  if (!entries || entries.length === 0) return 'Select one or more things that lie in the same container.'
  let hasPlace = false
  for (const e of entries) eachNode(e.node, (n) => void (hasPlace ||= n['type'] === 'slot' || n['type'] === 'pageHost'))
  if (hasPlace) return 'A place for modules cannot be part of a module. To change what it shows, choose “Edit the module itself”, or make a copy of that module under Modules.'
  for (let p: NodeEntry | null = entries[0]!; p; p = p.parent ? editor.entry(p.parent) : null) {
    if (p.holder === 'template') return 'This belongs to one entry of a list. Make the whole list a module instead.'
  }
  return null
}

const PLACE = ['box', 'visibleWhen']
const pickKeys = (v: JsonObject, keep: (key: string) => boolean) => Object.fromEntries(Object.entries(v).filter(([k]) => keep(k))) as JsonObject
const isEmpty = (v: JsonObject) => Object.keys(v).length === 0

/**
 * Saves nodes as a module and puts an instance of it in their place, so that nothing looks different. Several nodes
 * are wrapped in a container first. The instance keeps the place, the module gets the look. Returns the module's name.
 */
export function saveAsModule(editor: Editor, ids: readonly string[], m: NewModule, measure: Measure): string | null {
  if (whyNoModule(editor, ids)) return null
  const { doc, target } = editor.getState()
  const entries = beside(editor, ids)!
  const only = entries.length === 1 ? entries[0]! : null
  const node = only ? only.node : wrapped(editor, entries, measure)
  const rects = entries.flatMap((e) => measure(e.id) ?? [])
  if (!node || rects.length === 0) return null
  const all = union(rects)
  const size = [Math.max(1, round(all.width)), Math.max(1, round(all.height))]
  const box = boxOf(node)

  const root = pickKeys(node, (k) => !PLACE.includes(k) && k !== 'variants' && k !== 'locked' && k !== 'name')
  const own: JsonObject = {}
  for (const [i, axis] of (['width', 'height'] as const).entries()) if (!takesFromContent(node, axis)) own[axis] = size[i]!
  if (!isEmpty(own)) root['box'] = own
  const places: JsonObject = {}
  const looks: JsonObject = {}
  for (const [screen, v] of Object.entries(isObject(node['variants']) ? node['variants'] : {})) {
    if (!isObject(v)) continue
    const place = pickKeys(v, (k) => PLACE.includes(k))
    const look = pickKeys(v, (k) => !PLACE.includes(k))
    if (!isEmpty(place)) places[screen] = place
    if (!isEmpty(look)) looks[screen] = look
  }
  if (!isEmpty(looks)) root['variants'] = looks

  // Inside another module, the settings that are used go along and are handed through.
  const params: JsonObject = {}
  const props: JsonObject = {}
  if (target.kind === 'component') {
    const used = usedSettings(doc, root)
    for (const p of paramsOf(doc, target.name)) {
      if (!used.has(p.name)) continue
      params[p.name] = getIn(doc.json(doc.componentFile(target.name)), ['params', p.name])!
      props[p.name] = p.type === 'expression' || p.type === 'condition' ? `props.${p.name}` : `{{ props.${p.name} }}`
    }
  }
  const taken = new Set<string>()
  const first = String(root['id'])
  const content = renameNodes(root, (id) => freshId(id === first ? 'root' : id.slice(id.lastIndexOf('.') + 1), taken))
  const component = freeComponent(doc, m.label)
  const id = only ? only.id : freshId(`${entries[0]!.parent!.split('.')[0]}.${component}`, takenIds(doc, target))
  const instance: JsonObject = { type: 'use', id, component }
  if (!isEmpty(props)) instance['props'] = props
  if (!isEmpty(box)) instance['box'] = box
  for (const k of ['visibleWhen', 'locked']) if (node[k] !== undefined) instance[k] = node[k]!
  if (!isEmpty(places)) instance['variants'] = places
  editor.edit(
    'Save as module',
    (d) => {
      d.put(doc.componentFile(component), definition(m, size, params, content))
      if (only) d.set(only.file, only.path, instance)
      else putInPlace(d, entries, instance)
    },
    { select: [id] },
  )
  return component
}

/**
 * A formula of a module with the values its settings start with in the place of their names, to show what it gives.
 * Null if one of them has no such value.
 */
export function withDefaults(doc: ThemeDocument, component: string, text: string): string | null {
  const params = new Map(paramsOf(doc, component).map((p) => [p.name, p]))
  let known = true
  const out = text.replace(/\bprops\.([A-Za-z_][A-Za-z0-9_]*)/g, (_, name: string) => {
    const p = params.get(name)
    const v = p?.default
    if (typeof v === 'number' || typeof v === 'boolean') return String(v)
    if (typeof v === 'string' && (p!.type === 'expression' || p!.type === 'condition')) return `(${v})`
    if (typeof v === 'string' && p!.type !== 'color' && !v.includes('{{') && !v.includes("'")) return `'${v}'`
    known = false
    return ''
  })
  return known ? out : null
}

/** An empty module, ready to be filled. */
export function newModule(editor: Editor, m: NewModule): string {
  const name = freeComponent(editor.doc, m.label)
  const root: JsonObject = { type: 'frame', id: 'root', box: { width: 360, height: 200 }, children: [] }
  editor.edit('New module', (d) => d.put(d.doc.componentFile(name), definition(m, [360, 200], {}, root)), { open: { kind: 'component', name } })
  return name
}

export function duplicateModule(editor: Editor, component: string): string {
  const def = editor.doc.json(editor.doc.componentFile(component)) ?? {}
  const label = `${typeof def['name'] === 'string' ? def['name'] : component} 2`
  const name = freeComponent(editor.doc, label)
  editor.edit('Duplicate module', (d) => d.put(d.doc.componentFile(name), { ...def, name: label }), { open: { kind: 'component', name } })
  return name
}

/** Deletes a module nobody uses. */
export function removeModule(editor: Editor, component: string): boolean {
  const { doc, target } = editor.getState()
  if (instancesOf(doc, component) > 0) return false
  const isOpen = target.kind === 'component' && target.name === component
  return editor.edit('Delete module', (d) => d.put(doc.componentFile(component), undefined), isOpen ? { open: { kind: 'page', id: doc.start } } : {})
}

const CARRIED = ['type', 'id', 'component', 'props', 'box', 'visibleWhen', 'locked', 'name', 'label']

/**
 * Puts the content of a module in the place of an instance, with the instance's settings filled in. From then on it
 * can be changed on its own.
 */
export function detach(editor: Editor, id: string): boolean {
  const e = editor.entry(id)
  const { doc, target } = editor.getState()
  if (!e || e.type !== 'use' || (e.holder === 'root' && target.kind === 'page')) return false
  const component = String(e.node['component'])
  const root = doc.json(doc.componentFile(component))?.['root']
  if (!isObject(root)) return false
  const params = new Map(paramsOf(doc, component).map((p) => [p.name, p]))
  const props = isObject(e.node['props']) ? e.node['props'] : {}
  const filled = fillIn(doc, root, (name) => {
    const p = params.get(name)
    return p && given(p, props[name])
  })
  const first = String(root['id'])
  const taken = new Set(takenIds(doc, target))
  taken.delete(id)
  const variants = isObject(e.node['variants']) ? e.node['variants'] : {}
  const onlyPlaced = Object.keys(e.node).every((k) => CARRIED.includes(k) || k === 'variants') && Object.values(variants).every((v) => isObject(v) && Object.keys(v).every((k) => PLACE.includes(k)))
  const named = (inner: string | null) => renameNodes(filled, (x) => freshId(x === first && inner === null ? id : `${id}.${x === first ? inner : x}`, taken))

  if (!onlyPlaced || (e.node['visibleWhen'] !== undefined && filled['visibleWhen'] !== undefined)) {
    // The instance does something of its own, such as turning or fading: a container takes that over.
    const { component: _, props: __, ...rest } = e.node
    taken.add(id)
    const inside = named('content')
    const box = boxOf(filled)
    const sized = (axis: 'width' | 'height') => !takesFromContent(e.node, axis)
    inside['box'] = { ...(sized('width') ? { left: 0, right: 0 } : axisSize(box, 'width')), ...(sized('height') ? { top: 0, bottom: 0 } : axisSize(box, 'height')) }
    return editor.edit('Turn into its parts', (d) => d.set(e.file, e.path, { ...rest, type: 'frame', children: [inside] } as JsonObject), { select: [id] })
  }
  const node = named(null)
  const screens = new Set([...Object.keys(variants), ...Object.keys(isObject(node['variants']) ? node['variants'] : {})])
  const base = placed(boxOf(e.node), boxOf(filled))
  const own: JsonObject = {}
  for (const s of screens) {
    const look = getIn(node, ['variants', s])
    const place = getIn(e.node, ['variants', s])
    const v: JsonObject = isObject(look) ? { ...look } : {}
    delete v['box']
    if (isObject(place)) Object.assign(v, pickKeys(place, (k) => k === 'visibleWhen'))
    const box = placed((getIn(place, ['box']) as JsonObject | undefined) ?? boxOf(e.node), (getIn(look, ['box']) as JsonObject | undefined) ?? boxOf(filled))
    if (JSON.stringify(box) !== JSON.stringify(base)) v['box'] = box
    if (!isEmpty(v)) own[s] = v
  }
  delete node['variants']
  delete node['box']
  for (const k of ['visibleWhen', 'locked', 'name']) if (e.node[k] !== undefined) node[k] = e.node[k]!
  if (!isEmpty(base)) node['box'] = base
  if (!isEmpty(own)) node['variants'] = own
  return editor.edit('Turn into its parts', (d) => d.set(e.file, e.path, node), { select: [id] })
}

const axisSize = (box: JsonObject, axis: 'width' | 'height'): JsonObject => (box[axis] === undefined ? {} : { [axis]: box[axis]! })

/** The place of an instance with the size of its module wherever the instance has none. */
function placed(instance: JsonObject, module: JsonObject): JsonObject {
  const box = { ...instance }
  for (const axis of ['width', 'height'] as const) {
    const [a, b, least, most] = axis === 'width' ? ['left', 'right', 'minWidth', 'maxWidth'] : ['top', 'bottom', 'minHeight', 'maxHeight']
    if ((box[axis] !== undefined && box[axis] !== 'hug') || (a! in box && b! in box)) continue
    delete box[axis]
    for (const k of [axis, least!, most!]) if (module[k] !== undefined && box[k] === undefined) box[k] = module[k]!
  }
  return box
}
