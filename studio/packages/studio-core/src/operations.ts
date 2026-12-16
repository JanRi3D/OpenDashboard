import { eachNode, renameNodes, type NodeEntry, type ThemeDocument } from './document.ts'
import { effectiveNode, type Draft, type Editor, type Target } from './editor.ts'
import { anchorOf, boxOf, placeBox, reanchor, round, sizeBox, union, type Anchor, type Axis, type Rect } from './geometry.ts'
import { getIn, isObject, type Json, type JsonObject, type Path } from './json.ts'

/** What the engine says about a node on the canvas. */
export interface Measured extends Rect {
  /** The area its children's boxes refer to. */
  inner: Rect
  layout: string
  shown: boolean
}
export type Measure = (id: string) => Measured | null

// ------------------------------------------------------------------------------------------------ ids

/** Ids already in use where a new node would go. Ids are unique across all pages and the shell. */
export function takenIds(doc: ThemeDocument, target: { kind: 'page' } | Target): Set<string> {
  const out = new Set<string>()
  const files =
    target.kind === 'component'
      ? [doc.componentFile(target.name)]
      : [...doc.files.keys()].filter((f) => f === doc.shellFile || (f.endsWith('.json') && isPageFile(doc, f)))
  for (const f of files) for (const id of doc.nodes(f).keys()) out.add(id)
  return out
}

function isPageFile(doc: ThemeDocument, file: string): boolean {
  const pages = doc.theme['pages']
  if (!Array.isArray(pages)) return false
  return pages.some((p) => isObject(p) && (p['src'] === file || (isObject(p['variants']) && Object.values(p['variants']).includes(file))))
}

/** [base], or the first of base-2, base-3 … that is free. Takes it. */
export function freshId(base: string, taken: Set<string>): string {
  const clean = base.replace(/[^A-Za-z0-9._-]/g, '-').replace(/^[^A-Za-z]+/, '') || 'node'
  const stem = clean.replace(/-\d+$/, '')
  let id = clean
  for (let n = 2; taken.has(id); n++) id = `${stem}-${n}`
  taken.add(id)
  return id
}

/** New ids for a node and everything in it. */
export function withFreshIds(node: JsonObject, taken: Set<string>): JsonObject {
  return renameNodes(node, (id) => freshId(id, taken))
}

// ------------------------------------------------------------------------------------------------ tree

/** Leaves out nodes that are inside another one of the list, or in it twice. */
export function outermost(entries: readonly NodeEntry[], doc: ThemeDocument): NodeEntry[] {
  const ids = new Set(entries.map((e) => e.id))
  return entries.filter((e, i) => {
    if (entries.findIndex((x) => x.id === e.id) !== i) return false
    let p = e.parent
    while (p) {
      if (ids.has(p)) return false
      p = doc.nodes(e.file).get(p)?.parent ?? null
    }
    return true
  })
}

/** Whether the node can be taken away. The outermost node of a document and the template of a list cannot. */
export function canRemove(e: NodeEntry): boolean {
  return e.holder === 'children' || e.holder === 'default'
}

function removeFrom(draft: Draft, id: string) {
  const e = draft.entry(id)
  if (e && canRemove(e)) draft.set(e.file, e.path, undefined)
}

export function childrenOf(node: JsonObject): JsonObject[] {
  const c = node['children']
  return Array.isArray(c) ? c.filter(isObject) : []
}

/** Whether new nodes can be put into it. */
export function holdsChildren(e: NodeEntry): boolean {
  return e.type === 'frame' || e.type === 'scroll'
}

function insertInto(draft: Draft, parentId: string, index: number, nodes: readonly JsonObject[]) {
  const p = draft.entry(parentId)
  if (!p) return
  const list = childrenOf(p.node).slice()
  list.splice(Math.max(0, Math.min(index, list.length)), 0, ...nodes)
  draft.set(p.file, [...p.path, 'children'], list)
}

/** The components that [node] shows, itself and everything in it. */
export function shownBy(node: JsonObject): Set<string> {
  const out = new Set<string>()
  eachNode(node, (n) => {
    if (n['type'] === 'use' && typeof n['component'] === 'string') out.add(n['component'])
  })
  return out
}

/** Whether [component] can be shown in what is being edited. A module cannot contain itself, not even through another one. */
export function fitsIn(doc: ThemeDocument, target: Target, component: string): boolean {
  if (target.kind === 'page') return true
  const seen = new Set<string>()
  const open = [component]
  while (open.length > 0) {
    const name = open.pop()!
    if (name === target.name) return false
    if (seen.has(name)) continue
    seen.add(name)
    const root = doc.json(doc.componentFile(name))?.['root']
    if (isObject(root)) open.push(...shownBy(root))
  }
  return true
}

function allFit(editor: Editor, nodes: readonly JsonObject[]): boolean {
  const { doc, target } = editor.getState()
  return nodes.every((n) => [...shownBy(n)].every((c) => fitsIn(doc, target, c)))
}

/** Puts [node] into [parentId]. Its ids are made unique. Returns null if it would contain itself there. */
export function insertNode(editor: Editor, parentId: string, node: JsonObject, index = Infinity, label = 'Insert'): string | null {
  if (!allFit(editor, [node])) return null
  let id = ''
  const taken = takenIds(editor.doc, editor.getState().target)
  const fresh = withFreshIds(node, taken)
  id = String(fresh['id'])
  editor.edit(label, (d) => insertInto(d, parentId, index, [shownHere(d, parentId, fresh)]), { select: [id] })
  return id
}

/** While changes are for one screen only, a new node is shown on that screen and hidden on the others. */
function shownHere(d: Draft, parentId: string, node: JsonObject): JsonObject {
  const file = d.entry(parentId)?.file
  if (!file || !d.onlyHere(file)) return node
  return { ...node, visibleWhen: 'false', variants: { [d.screen]: { visibleWhen: typeof node['visibleWhen'] === 'string' ? node['visibleWhen'] : 'true' } } }
}

export function removeNodes(editor: Editor, ids: readonly string[]) {
  const entries = outermost(ids.flatMap((id) => editor.entry(id) ?? []), editor.doc).filter(canRemove)
  if (entries.length === 0) return
  const { only, screen } = editor.getState()
  editor.edit(
    only ? 'Hide on this screen' : entries.length === 1 ? 'Delete' : `Delete ${entries.length}`,
    (d) => {
      for (const e of entries) {
        if (!d.onlyHere(e.file)) removeFrom(d, e.id)
        // What no other screen shows either is gone for good.
        else if (e.node['visibleWhen'] === 'false' && onlyShownOn(e.node, screen)) removeFrom(d, e.id)
        else d.setNode(e.id, ['visibleWhen'], 'false')
      }
    },
    { select: [] },
  )
}

const onlyShownOn = (node: JsonObject, screen: string) =>
  Object.entries(isObject(node['variants']) ? node['variants'] : {}).every(([s, v]) => s === screen || !isObject(v) || v['visibleWhen'] === undefined || v['visibleWhen'] === 'false')

/**
 * Moves nodes to another place in the tree. Their boxes are rewritten so that they stay where they are, as far as
 * the new parent lets its children decide that.
 */
export function moveInTree(draft: Draft, ids: readonly string[], parentId: string, index: number, measure: Measure) {
  const parent = draft.entry(parentId)
  if (!parent) return
  const moving = outermost(ids.flatMap((id) => draft.entry(id) ?? []), draft.doc).filter((e) => e.holder === 'children')
  let at = Math.min(index, childrenOf(parent.node).length)
  const nodes: JsonObject[] = []
  for (const e of moving) {
    if (e.file === parent.file && e.parent === parentId && e.index < index) at--
    nodes.push(e.parent === parentId ? e.node : rehome(e, parentId, draft.screen, measure))
  }
  for (const e of moving) removeFrom(draft, e.id)
  insertInto(draft, parentId, at, nodes)
}

/** The node with a box that fits its new parent. */
function rehome(e: NodeEntry, parentId: string, screen: string, measure: Measure): JsonObject {
  const rect = measure(e.id)
  const to = measure(parentId)
  if (!rect || !to) return e.node
  const out: JsonObject = { ...e.node }
  // What other screen classes said about the old place says nothing about the new one.
  const box = to.layout === 'free' ? placedIn(boxOf(effectiveNode(e.node, screen)), rect, to.inner) : withoutPosition(boxOf(effectiveNode(e.node, screen)))
  if (Object.keys(box).length > 0) out['box'] = box
  else delete out['box']
  const variants = out['variants']
  if (isObject(variants)) {
    const kept: JsonObject = {}
    for (const [k, v] of Object.entries(variants)) {
      if (!isObject(v)) continue
      const { box: _, ...rest } = v
      if (Object.keys(rest).length > 0) kept[k] = rest as JsonObject
    }
    if (Object.keys(kept).length > 0) out['variants'] = kept
    else delete out['variants']
  }
  return out
}

function placedIn(box: JsonObject, rect: Rect, inner: Rect): JsonObject {
  const out: JsonObject = { left: round(rect.x - inner.x), top: round(rect.y - inner.y) }
  for (const [axis, key, size] of [['x', 'width', rect.width], ['y', 'height', rect.height]] as const) {
    if (box[key] === 'hug') out[key] = 'hug'
    else if (key in box || anchorOf(box, axis) === 'both' || 'grow' in box) out[key] = round(size)
  }
  for (const k of ['minWidth', 'maxWidth', 'minHeight', 'maxHeight', 'aspect']) if (k in box) out[k] = box[k]!
  return out
}

function withoutPosition(box: JsonObject): JsonObject {
  const out: JsonObject = {}
  for (const [k, v] of Object.entries(box)) if (!['left', 'right', 'top', 'bottom', 'centerX', 'centerY'].includes(k)) out[k] = v
  return out
}

/** One step towards the front or the back, or all the way. */
export function reorder(editor: Editor, id: string, to: 'front' | 'back' | 'forward' | 'backward') {
  const e = editor.entry(id)
  if (!e || e.holder !== 'children' || !e.parent) return
  const count = childrenOf(editor.entry(e.parent)!.node).length
  const index = { front: count, back: 0, forward: Math.min(count, e.index + 2), backward: Math.max(0, e.index - 1) }[to]
  editor.edit('Change order', (d) => moveInTree(d, [id], e.parent!, index, () => null))
}

// ------------------------------------------------------------------------------------------------ boxes

/**
 * Puts nodes at new places. A node whose parent arranges its children only takes over a new size. [moves] holds
 * the wanted rectangle for each id.
 */
export function placeNodes(draft: Draft, moves: ReadonlyMap<string, Rect>, measure: Measure) {
  for (const [id, to] of moves) {
    const e = draft.entry(id)
    const from = measure(id)
    if (!e || !from) continue
    const box = boxOf(effectiveNode(e.node, draft.screen))
    const parent = e.parent ? measure(e.parent) : null
    const resized = Math.abs(to.width - from.width) > 0.01 || Math.abs(to.height - from.height) > 0.01
    if (resized && e.type === 'icon' && !('width' in box) && !('height' in box)) {
      // An icon is square and has a size of its own.
      const size = round(Math.max(8, Math.abs(to.width - from.width) > Math.abs(to.height - from.height) ? to.width : to.height))
      draft.setNode(id, ['size'], size)
      if (parent?.layout === 'free') draft.setBox(id, placeBox(box, { ...from, width: size, height: size }, { x: to.x, y: to.y, width: size, height: size }, parent.inner))
      continue
    }
    if (!parent || parent.layout !== 'free') draft.setBox(id, sizeBox(box, from, to))
    else draft.setBox(id, placeBox(box, from, to, parent.inner))
  }
}

/** Gives three or more nodes the same distance to each other. The outermost two stay where they are. */
export function distribute(editor: Editor, ids: readonly string[], axis: Axis, measure: Measure): boolean {
  const start = (r: Rect) => (axis === 'x' ? r.x : r.y)
  const size = (r: Rect) => (axis === 'x' ? r.width : r.height)
  const list = ids.flatMap((id) => {
    const r = measure(id)
    return r ? [{ id, r }] : []
  }).sort((a, b) => start(a.r) - start(b.r))
  const first = list[0]
  const last = list.at(-1)
  if (!first || !last || list.length < 3) return false
  const gap = (start(last.r) + size(last.r) - start(first.r) - list.reduce((n, x) => n + size(x.r), 0)) / (list.length - 1)
  const moves = new Map<string, Rect>()
  let at = start(first.r)
  for (const { id, r } of list) {
    moves.set(id, axis === 'x' ? { ...r, x: at } : { ...r, y: at })
    at += size(r) + gap
  }
  return editor.edit('Same distances', (d) => placeNodes(d, moves, measure))
}

export function setAnchor(editor: Editor, id: string, axis: Axis, anchor: Anchor, measure: Measure) {
  const e = editor.entry(id)
  const rect = measure(id)
  const parent = e?.parent ? measure(e.parent) : null
  if (!e || !rect || !parent) return
  editor.edit('Change what holds it', (d) => d.setBox(id, reanchor(boxOf(effectiveNode(e.node, d.screen)), axis, anchor, rect, parent.inner)))
}

export function hasOwnBox(node: JsonObject, screen: string): boolean {
  return getIn(node, ['variants', screen, 'box']) !== undefined
}

/** Gives a node a box of its own for one screen class, starting from the general one, or takes it away again. */
export function setOwnBox(editor: Editor, id: string, own: boolean) {
  editor.edit(own ? 'Own position for this screen' : 'Same position on every screen', (d) => {
    const e = d.entry(id)
    if (e) d.set(e.file, [...e.path, 'variants', d.screen, 'box'], own ? boxOf(e.node) : undefined)
  })
}

// ------------------------------------------------------------------------------------------------ groups

/** Nodes that lie beside each other in one container, in their order; null if they do not. */
export function beside(editor: Editor, ids: readonly string[]): NodeEntry[] | null {
  const entries = outermost(ids.flatMap((id) => editor.entry(id) ?? []), editor.doc).sort((a, b) => a.index - b.index)
  const parent = entries[0]?.parent
  return parent && entries.every((e) => e.parent === parent && e.holder === 'children') ? entries : null
}

/** A container with [entries] in it, at the place they have now. */
export function wrapped(editor: Editor, entries: readonly NodeEntry[], measure: Measure): JsonObject | null {
  const parentId = entries[0]!.parent!
  const parent = measure(parentId)
  const rects = entries.flatMap((e) => measure(e.id) ?? [])
  if (!parent || rects.length !== entries.length) return null
  const id = freshId(`${parentId.split('.')[0]}.group`, takenIds(editor.doc, editor.getState().target))
  const screen = editor.getState().screen
  const frame: JsonObject = { type: 'frame', id }
  if (parent.layout === 'free') {
    const all = union(rects)
    frame['box'] = { left: round(all.x - parent.inner.x), top: round(all.y - parent.inner.y), width: round(all.width), height: round(all.height) }
    frame['children'] = entries.map((e, i) => ({ ...dropBoxes(e.node), box: placedIn(boxOf(effectiveNode(e.node, screen)), rects[i]!, all) }))
  } else {
    const layout = effectiveNode(editor.entry(parentId)!.node, screen)['layout']
    if (layout) frame['layout'] = layout
    frame['children'] = entries.map((e) => e.node)
  }
  return frame
}

/** Puts [node] where [entries] are now. */
export function putInPlace(draft: Draft, entries: readonly NodeEntry[], node: JsonObject) {
  const at = entries[0]!.index
  for (const e of entries) removeFrom(draft, e.id)
  insertInto(draft, entries[0]!.parent!, at, [node])
}

/** Wraps nodes of one parent in a container without moving them. Returns its id, or null if that is not possible. */
export function group(editor: Editor, ids: readonly string[], measure: Measure): string | null {
  const entries = beside(editor, ids)
  const frame = entries && wrapped(editor, entries, measure)
  if (!frame) return null
  const id = String(frame['id'])
  editor.edit('Group', (d) => putInPlace(d, entries, frame), { select: [id] })
  return id
}

/** Without the places it has, on any screen. How it looks on each screen stays. */
function dropBoxes(node: JsonObject): JsonObject {
  const { box: _, variants, ...rest } = node
  const out = rest as JsonObject
  if (!isObject(variants)) return out
  const looks = Object.entries(variants).flatMap(([screen, v]) => {
    if (!isObject(v)) return []
    const { box: __, ...look } = v
    return Object.keys(look).length > 0 ? [[screen, look as JsonObject] as const] : []
  })
  return looks.length > 0 ? { ...out, variants: Object.fromEntries(looks) } : out
}

/** Puts the children of a container in its place. */
export function ungroup(editor: Editor, id: string, measure: Measure): boolean {
  const e = editor.entry(id)
  if (!e || e.type !== 'frame' || e.holder !== 'children' || !e.parent) return false
  const parent = e.parent
  const ids = childrenOf(e.node).map((c) => String(c['id']))
  if (ids.length === 0) return false
  return editor.edit('Ungroup', (d) => {
    moveInTree(d, ids, parent, e.index + 1, measure)
    removeFrom(d, id)
  }, { select: ids })
}

// ------------------------------------------------------------------------------------------------ copy and paste

const CLIPBOARD_MARK = 'opendashboard-nodes'

/** The selected nodes as text for the clipboard, with the places they had. */
export function copyNodes(editor: Editor, ids: readonly string[]): string | null {
  const entries = outermost(ids.flatMap((id) => editor.entry(id) ?? []), editor.doc).filter((e) => e.holder !== 'root')
  if (entries.length === 0) return null
  return JSON.stringify({ [CLIPBOARD_MARK]: 1, nodes: entries.map((e) => e.node) })
}

export function readClipboard(text: string): JsonObject[] | null {
  try {
    const v = JSON.parse(text) as Json
    if (!isObject(v) || v[CLIPBOARD_MARK] !== 1 || !Array.isArray(v['nodes'])) return null
    const nodes = v['nodes'].filter((n): n is JsonObject => isObject(n) && typeof n['type'] === 'string' && typeof n['id'] === 'string')
    return nodes.length > 0 ? nodes : null
  } catch {
    return null
  }
}

/** Returns false, and changes nothing, if one of the nodes would contain itself there. */
export function pasteNodes(editor: Editor, nodes: readonly JsonObject[], parentId: string, shift: number, label = 'Paste', index = Infinity): boolean {
  if (!allFit(editor, nodes)) return false
  const taken = takenIds(editor.doc, editor.getState().target)
  const fresh = nodes.map((n) => nudged(withFreshIds(n, taken), shift))
  editor.edit(label, (d) => insertInto(d, parentId, index, fresh), { select: fresh.map((n) => String(n['id'])) })
  return true
}

/** A little to the side, so that a copy does not hide what it was copied from. */
function nudged(node: JsonObject, by: number): JsonObject {
  if (by === 0 || !isObject(node['box'])) return node
  const box: JsonObject = { ...node['box'] }
  for (const [k, sign] of [['left', 1], ['top', 1], ['right', -1], ['bottom', -1], ['centerX', 1], ['centerY', 1]] as const) {
    const v = box[k]
    if (typeof v === 'number' && !(k === 'right' && 'left' in box) && !(k === 'bottom' && 'top' in box)) box[k] = v + sign * by
  }
  return { ...node, box }
}

export function duplicate(editor: Editor, ids: readonly string[]) {
  const entries = outermost(ids.flatMap((id) => editor.entry(id) ?? []), editor.doc).filter((e) => e.holder === 'children' && e.parent)
  const last = entries.at(-1)
  if (!last) return
  pasteNodes(editor, entries.map((e) => e.node), last.parent!, 16, 'Duplicate', last.index + 1)
}

// ------------------------------------------------------------------------------------------------ properties and modules

/** Sets one property on every node of [ids]. */
export function setProperty(editor: Editor, ids: readonly string[], path: Path, value: Json | undefined, label: string) {
  editor.edit(label, (d) => ids.forEach((id) => d.setNode(id, path, value)), { merge: `${ids.join()}:${path.join('.')}` })
}

/** The `use` node that shows the module of a slot, or the node itself. */
export function moduleOf(e: NodeEntry): JsonObject | null {
  if (e.type === 'use') return e.node
  const content = e.node['default']
  return e.type === 'slot' && isObject(content) && content['type'] === 'use' ? content : null
}

/** Values for the parameters a component cannot do without. [place] is an app place to use. */
export function neededProps(doc: ThemeDocument, component: string, place: string): JsonObject {
  const params = getIn(doc.json(doc.componentFile(component)), ['params'])
  const out: JsonObject = {}
  if (!isObject(params)) return out
  for (const [name, p] of Object.entries(params)) {
    if (!isObject(p) || p['default'] !== undefined || p['optional'] === true) continue
    const values = p['values']
    const icon = [...doc.files.keys()].find((f) => f.startsWith('assets/icons/'))
    const samples: Record<string, Json> = {
      number: 1,
      color: '#FFFFFF',
      condition: 'true',
      expression: '0.5',
      choice: Array.isArray(values) ? (values[0] ?? '') : '',
      icon: icon ?? '',
      action: [],
      text: /place|slot|app/i.test(name) ? place : 'Text',
    }
    out[name] = samples[String(p['type'])] ?? ''
  }
  return out
}

/** App places the theme's documents name outright, such as `home.1`. */
export function appPlaces(doc: ThemeDocument): string[] {
  const out = new Set<string>()
  const look = (v: Json) => {
    if (Array.isArray(v)) v.forEach(look)
    else if (isObject(v)) {
      for (const [k, x] of Object.entries(v)) {
        if ((k === 'place' || (k === 'slot' && v['do'] === 'app.launch') || (k === 'app' && v['do'] === 'edit.open')) && typeof x === 'string' && !x.includes('{{')) out.add(x)
        else look(x)
      }
    }
  }
  for (const c of doc.files.values()) if (isObject(c)) look(c)
  return [...out].sort()
}

function freePlace(taken: ReadonlySet<string>): string {
  let n = 1
  while (taken.has(`extra.${n}`)) n++
  return `extra.${n}`
}

/** Whether a node's size along an axis comes from what is in it. */
export function takesFromContent(node: JsonObject, axis: 'width' | 'height'): boolean {
  const box = boxOf(node)
  if (box[axis] === 'hug') return true
  if (box[axis] !== undefined || ['shape', 'progress', 'gauge', 'image'].includes(String(node['type']))) return false
  const [a, b] = axis === 'width' ? ['left', 'right'] : ['top', 'bottom']
  return !(a! in box && b! in box)
}

/** Whether a module is as high as its content, whatever its usual height says. */
export function growsWithContent(doc: ThemeDocument, component: string): boolean {
  const root = doc.json(doc.componentFile(component))?.['root']
  return !isObject(root) || takesFromContent(root, 'height')
}

/** The size a module has where nobody gives it another one. */
export function usualBox(doc: ThemeDocument, component: string): JsonObject {
  const size = getIn(doc.json(doc.componentFile(component)), ['size', 'default'])
  if (!Array.isArray(size)) return {}
  const [width, height] = size
  return { ...(typeof width === 'number' ? { width } : {}), ...(typeof height === 'number' && !growsWithContent(doc, component) ? { height } : {}) }
}

/** A new instance of a component, ready to be put on the canvas. Shortcuts get a place of their own. */
export function newInstance(doc: ThemeDocument, component: string): JsonObject {
  const taken = new Set(appPlaces(doc))
  const props = neededProps(doc, component, freePlace(taken))
  const box = usualBox(doc, component)
  return { type: 'use', id: component, component, ...(Object.keys(props).length > 0 ? { props } : {}), ...(Object.keys(box).length > 0 ? { box } : {}) }
}

/**
 * Shows another module in the same place. The node keeps its id and its box, and parameters that exist in both
 * modules keep their values. An empty name empties a slot.
 */
export function replaceModule(editor: Editor, id: string, component: string) {
  const e = editor.entry(id)
  if (!e || (component && !fitsIn(editor.doc, editor.getState().target, component))) return
  const old = moduleOf(e)
  const params = getIn(editor.doc.json(editor.doc.componentFile(component)), ['params'])
  const props = component ? neededProps(editor.doc, component, freePlace(new Set(appPlaces(editor.doc)))) : {}
  if (old && isObject(old['props']) && isObject(params)) for (const [k, v] of Object.entries(old['props'])) if (k in params) props[k] = v
  const make = (from: JsonObject): JsonObject => {
    const { props: _, ...rest } = from
    return { ...rest, component, ...(Object.keys(props).length > 0 ? { props } : {}) } as JsonObject
  }
  editor.edit(component ? 'Replace module' : 'Empty the place', (d) => {
    if (e.type === 'use') {
      d.set(e.file, e.path, make(e.node))
    } else if (e.type === 'slot') {
      const taken = takenIds(d.doc, d.target)
      const base = old ?? { type: 'use', id: component ? freshId(`${e.id.split('.')[0]}.${component}`, taken) : '' }
      d.set(e.file, [...e.path, 'default'], component ? make(base) : undefined)
    }
  })
}

// ------------------------------------------------------------------------------------------------ pages

export function addPage(editor: Editor, name: string, from?: string, layout?: (id: string) => JsonObject): string {
  const doc = editor.doc
  const ids = new Set(doc.pages.map((p) => p.id))
  const id = freshId(name.trim().toLowerCase().replace(/\s+/g, '-').replace(/\./g, '-') || 'page', ids)
  const path = (base: string) => {
    let p = `pages/${base}.json`
    for (let n = 2; doc.files.has(p); n++) p = `pages/${base}-${n}.json`
    return p
  }
  const taken = takenIds(doc, { kind: 'page' })
  // Ids usually start with the page's name; the copy's start with its own. A node keeps its new id in every layout.
  const renamed = new Map<string, string>()
  const copy = (file: string): JsonObject | null => {
    const source = doc.json(file)
    if (!source || !isObject(source['root'])) return null
    const root = renameNodes(source['root'], (old) => {
      if (!renamed.has(old)) renamed.set(old, freshId(old.startsWith(`${from}.`) ? `${id}.${old.slice(from!.length + 1)}` : old, taken))
      return renamed.get(old)!
    })
    return { ...source, id, name, root }
  }
  const page: JsonObject = { id, src: path(id) }
  const files = new Map<string, JsonObject>()
  const original = from ? doc.pages.find((p) => p.id === from) : undefined
  files.set(String(page['src']), (original && copy(original.src)) ?? { id, name, root: withFreshIds(layout?.(id) ?? { type: 'frame', id: `${id}.root`, padding: 48, children: [] }, taken) })
  const own = original && getIn(doc.theme, ['pages', original.index, 'variants'])
  for (const [screen, file] of Object.entries(isObject(own) ? own : {})) {
    const content = typeof file === 'string' ? copy(file) : null
    if (!content) continue
    const to = path(`${id}-${screen}`)
    files.set(to, content)
    page['variants'] = { ...(isObject(page['variants']) ? page['variants'] : {}), [screen]: to }
  }
  editor.edit(from ? 'Duplicate page' : 'Add page', (d) => {
    for (const [file, content] of files) d.put(file, content)
    const list = d.doc.theme['pages']
    d.set('theme.json', ['pages'], [...(Array.isArray(list) ? list : []), page])
  }, { open: { kind: 'page', id } })
  return id
}

/** All files of a page: the general one and those for single screen classes. */
export function pageFiles(doc: ThemeDocument, id: string): string[] {
  const page = doc.pages.find((p) => p.id === id)
  if (!page) return []
  const own = getIn(doc.theme, ['pages', page.index, 'variants'])
  return [...new Set([page.src, ...Object.values(isObject(own) ? own : {}).filter((f): f is string => typeof f === 'string')])]
}

export function removePage(editor: Editor, id: string) {
  const doc = editor.doc
  const page = doc.pages.find((p) => p.id === id)
  if (!page || doc.pages.length < 2) return
  const next = doc.pages.find((p) => p.id !== id)!.id
  const target = editor.getState().target
  const shown = target.kind === 'page' && target.id === id
  editor.edit('Delete page', (d) => {
    d.set('theme.json', ['pages', page.index], undefined)
    if (doc.start === id) d.set('theme.json', ['start'], next)
    writePager(d, doc.pager.filter((p) => p.page !== id))
    for (const f of pageFiles(doc, id)) if (!doc.pages.some((p) => p.id !== id && pageFiles(doc, p.id).includes(f))) d.put(f, undefined)
  }, shown ? { open: { kind: 'page', id: next } } : {})
}

export function renamePage(editor: Editor, id: string, name: string) {
  const page = editor.doc.pages.find((p) => p.id === id)
  if (!page || !name.trim()) return
  editor.edit('Rename page', (d) => {
    if (getIn(d.doc.theme, ['pages', page.index, 'name']) !== undefined) d.set('theme.json', ['pages', page.index, 'name'], name)
    else d.set(page.src, ['name'], name)
  }, { merge: `page:${id}:name` })
}

export function movePage(editor: Editor, id: string, by: number) {
  const list = editor.doc.theme['pages']
  const page = editor.doc.pages.find((p) => p.id === id)
  if (!Array.isArray(list) || !page) return
  const to = page.index + by
  if (to < 0 || to >= list.length) return
  const next = list.slice()
  const [item] = next.splice(page.index, 1)
  next.splice(to, 0, item!)
  editor.edit('Move page', (d) => {
    d.set('theme.json', ['pages'], next)
    writePager(d, inPageOrder(d.doc, d.doc.pager))
  })
}

type PagerStop = ThemeDocument['pager'][number]

/** A swipe goes through the pages in the order the list of pages has. */
function inPageOrder(doc: ThemeDocument, stops: PagerStop[]): PagerStop[] {
  return doc.pages.flatMap((p) => stops.filter((s) => s.page === p.id))
}

function writePager(d: Draft, stops: PagerStop[]) {
  // One page alone has no neighbour to swipe to.
  const list = stops.length < 2 ? undefined : stops.map((s) => (s.when === null ? s.page : { page: s.page, when: s.when }))
  if (list === undefined && d.doc.theme['pager'] === undefined) return
  d.set('theme.json', ['pager'], list)
}

/** Puts a page among those a swipe goes through, or takes it out. The first page put in brings the start page along. */
export function setSwipe(editor: Editor, id: string, on: boolean) {
  const doc = editor.doc
  const others = doc.pager.filter((s) => s.page !== id)
  if (on && others.length === 0) {
    const other = id === doc.start ? doc.pages.find((p) => p.id !== id)?.id : doc.start
    if (other === undefined) return
    others.push({ page: other, when: null })
  }
  if (on) others.push({ page: id, when: null })
  editor.edit(on ? 'Swipe to page' : 'Do not swipe to page', (d) => writePager(d, inPageOrder(doc, others)))
}

/** When a swipe leads to this page; null is always. */
export function setSwipeCondition(editor: Editor, id: string, when: string | null) {
  editor.edit('Change when to swipe', (d) => writePager(d, editor.doc.pager.map((s) => (s.page === id ? { page: id, when } : s))), { merge: `pager:${id}` })
}

export function setStartPage(editor: Editor, id: string) {
  editor.edit('Set start page', (d) => d.set('theme.json', ['start'], id))
}

// ------------------------------------------------------------------------------------------------ colours and text styles

/** The value of a colour token in a palette, and whether the palette itself says so. */
export function tokenColor(doc: ThemeDocument, name: string, palette: string | null): { value: string; own: boolean } {
  const own = palette ? getIn(doc.theme, ['palettes', palette, 'color', name]) : undefined
  const base = getIn(doc.theme, ['tokens', 'color', name])
  return { value: typeof own === 'string' ? own : typeof base === 'string' ? base : '#000000', own: own !== undefined }
}

export function setTokenColor(editor: Editor, name: string, palette: string | null, value: string | undefined) {
  editor.edit(
    'Change colour',
    (d) => {
      if (palette === null) d.set('theme.json', ['tokens', 'color', name], value)
      else {
        const old = getIn(d.doc.theme, ['palettes', palette])
        const colors = { ...(isObject(old) && isObject(old['color']) ? old['color'] : {}) }
        if (value === undefined) delete colors[name]
        else colors[name] = value
        const next: JsonObject = isObject(old) ? { ...old } : {}
        if (Object.keys(colors).length > 0) next['color'] = colors
        else delete next['color']
        d.set('theme.json', ['palettes', palette], next)
      }
    },
    { merge: `color:${palette}:${name}` },
  )
}

export function setStyleProperty(editor: Editor, style: string, key: string, value: Json | undefined) {
  editor.edit('Change text style', (d) => d.set('theme.json', ['tokens', 'type', style, key], value), { merge: `style:${style}:${key}` })
}

// ------------------------------------------------------------------------------------------------ files

export type AssetKind = 'icons' | 'images' | 'fonts' | 'licenses'

/** Licence texts belong to the whole theme and are no assets. */
export const folderOf = (kind: AssetKind): string => (kind === 'licenses' ? 'licenses' : `assets/${kind}`)

/** Puts a file into the theme under a free name. Returns its path. */
export function addAsset(draft: Draft, kind: AssetKind, name: string, bytes: Uint8Array): string {
  const dot = name.lastIndexOf('.')
  const stem = (dot > 0 ? name.slice(0, dot) : name).normalize('NFKD').replace(/[^A-Za-z0-9_-]+/g, '-').replace(/^-+|-+$/g, '') || 'file'
  const end = dot > 0 ? name.slice(dot).toLowerCase() : ''
  let path = `${folderOf(kind)}/${stem}${end}`
  for (let n = 2; draft.doc.files.has(path); n++) path = `${folderOf(kind)}/${stem}-${n}${end}`
  draft.put(path, bytes)
  return path
}

/** In how many places the theme's documents name a file. */
export function usages(doc: ThemeDocument, path: string): number {
  let n = 0
  const look = (v: Json) => {
    if (typeof v === 'string') {
      if (v.includes(path)) n++
    } else if (Array.isArray(v)) v.forEach(look)
    else if (isObject(v)) Object.values(v).forEach(look)
  }
  for (const c of doc.files.values()) if (isObject(c)) look(c)
  return n
}

/** Ids of every component a node tree uses, for a hint before something is changed for all of them. */
export function instancesOf(doc: ThemeDocument, component: string): number {
  let n = 0
  for (const [file, c] of doc.files) {
    if (!isObject(c) || !/^(pages|components)\/|^shell/.test(file)) continue
    const root = file === doc.shellFile ? c : c['root']
    if (isObject(root)) eachNode(root, (x) => void (x['type'] === 'use' && x['component'] === component && n++))
  }
  return n
}
