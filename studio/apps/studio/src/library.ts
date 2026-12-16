import {
  ELEMENTS,
  boxOf,
  holdsChildren,
  insertNode,
  insertionIndex,
  insertionLine,
  newInstance,
  replaceModule,
  round,
  type Frame,
  type JsonObject,
  type Rect,
} from '@opendashboard/studio-core'
import { studio } from './studio.ts'

/** Something from the library: a component of the theme, or a basic building block. */
export type LibraryItem = { kind: 'component'; name: string; isModule: boolean } | { kind: 'element'; id: string }

/** Where something dragged from the library would go. */
export type DropTarget =
  | { kind: 'place'; id: string; rect: Rect }
  | { kind: 'into'; parent: string; index: number; layout: string; x: number; y: number; rect: Rect }

// The browser does not tell what is being dragged until it is dropped, so it is remembered here.
let dragged: LibraryItem | null = null

export function startDragging(item: LibraryItem | null) {
  dragged = item
}

function make(item: LibraryItem): JsonObject {
  const doc = studio.editor!.doc
  return item.kind === 'component' ? newInstance(doc, item.name) : ELEMENTS.find((e) => e.id === item.id)!.make(doc)
}

export function dropTarget(frame: Frame, chain: readonly string[], x: number, y: number): DropTarget | null {
  const e = studio.editor
  if (!e || !dragged) return null
  if (dragged.kind === 'component' && dragged.isModule) {
    const place = [...chain].reverse().find((id) => e.entry(id)?.type === 'slot')
    const rect = place ? frame.measure(place) : null
    if (place && rect) return { kind: 'place', id: place, rect }
  }
  const parent = [...chain].reverse().find((id) => {
    const n = e.entry(id)
    return n && holdsChildren(n)
  }) ?? studio.rootId()
  const m = parent ? frame.measure(parent) : null
  if (!parent || !m) return null
  if (m.layout === 'free') return { kind: 'into', parent, index: Infinity, layout: 'free', x, y, rect: m }
  const siblings = siblingsIn(frame, parent)
  const index = insertionIndex(m.layout, siblings, x, y)
  return { kind: 'into', parent, index, layout: m.layout, x, y, rect: siblings.length > 0 ? insertionLine(m.layout, siblings, index, 3) : m }
}

function siblingsIn(frame: Frame, parent: string): Rect[] {
  const e = studio.editor!
  const file = e.entry(parent)!.file
  return [...e.doc.nodes(file).values()].filter((n) => n.parent === parent && n.holder === 'children').map((n) => frame.measure(n.id) ?? { x: 0, y: 0, width: 0, height: 0 })
}

export function dropAt(t: DropTarget) {
  const item = dragged
  const e = studio.editor
  const frame = studio.getState().frame
  dragged = null
  if (!item || !e || !frame) return
  if (t.kind === 'place') {
    if (item.kind === 'component') replaceModule(e, t.id, item.name)
    e.select([t.id])
    return
  }
  const inner = frame.measure(t.parent)!.inner
  insertNode(e, t.parent, t.layout === 'free' ? placed(make(item), t.x - inner.x, t.y - inner.y, inner) : make(item), t.index)
}

/**
 * The node with its middle at a point, as far as its size is known. It holds on to the nearest edge, or to the middle:
 * that is where it should be on other screens as well.
 */
function placed(node: JsonObject, x: number, y: number, inner: { width: number; height: number }): JsonObject {
  const box = boxOf(node)
  const size = (v: unknown) => (typeof v === 'number' ? v : 0)
  const hold = (at: number, own: number, all: number, [start, centre, end]: readonly [string, string, string]): JsonObject => {
    const from = Math.max(0, round(at - own / 2))
    // Something whose size only its content knows cannot be measured from its far side.
    if (own === 0 || at < all / 3) return { [start]: from }
    return at > (all * 2) / 3 ? { [end]: Math.max(0, round(all - from - own)) } : { [centre]: round(from + own / 2 - all / 2) }
  }
  return { ...node, box: { ...hold(x, size(box['width']), inner.width, ['left', 'centerX', 'right']), ...hold(y, size(box['height']), inner.height, ['top', 'centerY', 'bottom']), ...box } }
}

/** A click in the library: into the selected place, or into the middle of what is being edited. */
export function addFromLibrary(item: LibraryItem) {
  const e = studio.editor
  const frame = studio.getState().frame
  if (!e || !frame) return
  const s = e.getState()
  const only = s.selection.length === 1 ? e.entry(s.selection[0]!) : null
  if (item.kind === 'component' && item.isModule && only?.type === 'slot') {
    replaceModule(e, only.id, item.name)
    return
  }
  const parent = only && holdsChildren(only) ? only.id : studio.insertionParent()
  const m = parent ? frame.measure(parent) : null
  if (!parent || !m) return
  const node = make(item)
  // The middle is the middle on every screen; a distance from an edge could lead off a smaller one.
  insertNode(e, parent, m.layout === 'free' ? { ...node, box: { centerX: 0, centerY: 0, ...boxOf(node) } } : node)
}
