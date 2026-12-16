import { isObject, type Json, type JsonObject } from './json.ts'

export interface Rect {
  x: number
  y: number
  width: number
  height: number
}

/** What holds a node in place along one direction. */
export type Anchor = 'start' | 'end' | 'both' | 'center'
export type Axis = 'x' | 'y'

const KEYS = {
  x: { start: 'left', end: 'right', center: 'centerX', size: 'width', min: 'minWidth', max: 'maxWidth' },
  y: { start: 'top', end: 'bottom', center: 'centerY', size: 'height', min: 'minHeight', max: 'maxHeight' },
} as const

export function boxOf(node: JsonObject): JsonObject {
  const b = node['box']
  return isObject(b) ? b : {}
}

export function anchorOf(box: JsonObject, axis: Axis): Anchor {
  const k = KEYS[axis]
  if (k.center in box) return 'center'
  if (k.start in box && k.end in box) return 'both'
  return k.end in box ? 'end' : 'start'
}

/** Positions are whole units. A finer position would only be lost again on the way to whole pixels. */
export function round(v: number): number {
  const r = Math.round(v)
  return r === 0 ? 0 : r
}

/** Writes a length the way it was written before: a share of the parent stays a share. */
function length(old: Json | undefined, value: number, whole: number): Json {
  if (typeof old === 'string' && old.endsWith('%') && whole > 0) return Math.round((value / whole) * 1000) / 10 + '%'
  return round(value)
}

/**
 * The box that puts a node at [to] inside [inner], the parent's area, and keeps what it was held by: a node
 * pinned to the right stays pinned to the right. [from] is where it is now; directions that did not change are
 * left alone, so a node that hugs its content goes on doing so when it is only moved.
 */
export function placeBox(box: JsonObject, from: Rect, to: Rect, inner: Rect): JsonObject {
  let out = along(box, 'x', { at: from.x, size: from.width }, { at: to.x, size: to.width }, { at: inner.x, size: inner.width })
  out = along(out, 'y', { at: from.y, size: from.height }, { at: to.y, size: to.height }, { at: inner.y, size: inner.height })
  return out
}

interface Span {
  at: number
  size: number
}

function along(box: JsonObject, axis: Axis, from: Span, to: Span, inner: Span): JsonObject {
  const moved = Math.abs(to.at - from.at) > 0.01
  const resized = Math.abs(to.size - from.size) > 0.01
  if (!moved && !resized) return box
  const k = KEYS[axis]
  const out: JsonObject = { ...box }
  const start = to.at - inner.at
  const end = inner.at + inner.size - (to.at + to.size)
  switch (anchorOf(box, axis)) {
    case 'both':
      out[k.start] = length(box[k.start], start, inner.size)
      out[k.end] = length(box[k.end], end, inner.size)
      return out
    case 'center':
      out[k.center] = length(box[k.center], to.at + to.size / 2 - (inner.at + inner.size / 2), inner.size)
      break
    case 'end':
      out[k.end] = length(box[k.end], end, inner.size)
      break
    default:
      out[k.start] = length(box[k.start], start, inner.size)
  }
  if (resized) {
    out[k.size] = length(box[k.size], Math.max(1, to.size), inner.size)
    if ('aspect' in out) delete out['aspect']
  }
  return out
}

/** The size alone, for a node whose parent decides where it is. */
export function sizeBox(box: JsonObject, from: Rect, to: Rect): JsonObject {
  const out: JsonObject = { ...box }
  if (Math.abs(to.width - from.width) > 0.01) {
    out['width'] = round(Math.max(1, to.width))
    delete out['grow']
    delete out['aspect']
  }
  if (Math.abs(to.height - from.height) > 0.01) {
    out['height'] = round(Math.max(1, to.height))
    delete out['aspect']
  }
  return out
}

/** Holds the node by [anchor] from now on, without moving it. */
export function reanchor(box: JsonObject, axis: Axis, anchor: Anchor, rect: Rect, inner: Rect): JsonObject {
  const k = KEYS[axis]
  const at = axis === 'x' ? rect.x : rect.y
  const size = axis === 'x' ? rect.width : rect.height
  const innerAt = axis === 'x' ? inner.x : inner.y
  const innerSize = axis === 'x' ? inner.width : inner.height
  const out: JsonObject = {}
  for (const key of Object.keys(box)) if (key !== k.start && key !== k.end && key !== k.center) out[key] = box[key]!
  const start = round(at - innerAt)
  const end = round(innerAt + innerSize - at - size)
  if (anchor === 'both') {
    out[k.start] = start
    out[k.end] = end
    delete out[k.size]
  } else {
    if (anchor === 'center') out[k.center] = round(at + size / 2 - innerAt - innerSize / 2)
    else if (anchor === 'end') out[k.end] = end
    else out[k.start] = start
    // A node that reached from edge to edge had no size of its own.
    if (anchorOf(box, axis) === 'both' && !(k.size in box)) out[k.size] = round(size)
  }
  return out
}

export function union(rects: readonly Rect[]): Rect {
  let l = Infinity
  let t = Infinity
  let r = -Infinity
  let b = -Infinity
  for (const i of rects) {
    l = Math.min(l, i.x)
    t = Math.min(t, i.y)
    r = Math.max(r, i.x + i.width)
    b = Math.max(b, i.y + i.height)
  }
  return rects.length === 0 ? { x: 0, y: 0, width: 0, height: 0 } : { x: l, y: t, width: r - l, height: b - t }
}

export function intersects(a: Rect, b: Rect): boolean {
  return a.x < b.x + b.width && b.x < a.x + a.width && a.y < b.y + b.height && b.y < a.y + a.height
}

// ------------------------------------------------------------------------------------------------ snapping

/** A line shown while something sits on it. */
export interface Guide {
  axis: Axis
  at: number
  from: number
  to: number
}

export interface SnapTargets {
  x: readonly number[]
  y: readonly number[]
}

/** A place at which the distances to the neighbours are the same, and the distances to show there. */
export interface EqualGap {
  axis: Axis
  /** Where the node has to start. */
  at: number
  gaps: readonly { from: number; to: number }[]
  /** Where across the direction the distances are drawn. */
  across: number
}

/**
 * Where [rect] would have the same distance to its neighbours as they have to each other: between two of them, or
 * after the last or before the first of a row. Only nodes that lie beside it count.
 */
export function equalGaps(rect: Rect, siblings: readonly Rect[]): EqualGap[] {
  return [...alongAxis('x', rect, siblings), ...alongAxis('y', rect, siblings)]
}

function alongAxis(axis: Axis, rect: Rect, siblings: readonly Rect[]): EqualGap[] {
  const start = (r: Rect) => (axis === 'x' ? r.x : r.y)
  const size = (r: Rect) => (axis === 'x' ? r.width : r.height)
  const otherStart = (r: Rect) => (axis === 'x' ? r.y : r.x)
  const otherSize = (r: Rect) => (axis === 'x' ? r.height : r.width)
  const beside = siblings
    .filter((r) => size(r) > 0 && otherStart(r) < otherStart(rect) + otherSize(rect) && otherStart(rect) < otherStart(r) + otherSize(r))
    .sort((a, b) => start(a) - start(b))
  const out: EqualGap[] = []
  const across = otherStart(rect) + otherSize(rect) / 2
  for (let i = 0; i + 1 < beside.length; i++) {
    const a = beside[i]!
    const b = beside[i + 1]!
    const end = start(a) + size(a)
    const gap = start(b) - end
    if (gap <= 0) continue
    const free = gap - size(rect)
    if (free >= 2) {
      const at = end + free / 2
      out.push({ axis, at, gaps: [{ from: end, to: at }, { from: at + size(rect), to: start(b) }], across })
    }
    const last = start(b) + size(b)
    out.push({ axis, at: last + gap, gaps: [{ from: end, to: start(b) }, { from: last, to: last + gap }], across })
    out.push({ axis, at: start(a) - gap - size(rect), gaps: [{ from: start(a) - gap, to: start(a) }, { from: end, to: start(b) }], across })
  }
  return out
}

/** The equal distance nearest to where [rect] is, for each direction, if one is within reach. */
export function snapToGaps(rect: Rect, siblings: readonly Rect[], reach: number): { x: EqualGap | null; y: EqualGap | null } {
  const best = (axis: Axis) => {
    const at = axis === 'x' ? rect.x : rect.y
    let found: EqualGap | null = null
    for (const g of equalGaps(rect, siblings)) if (g.axis === axis && Math.abs(g.at - at) <= reach && (!found || Math.abs(g.at - at) < Math.abs(found.at - at))) found = g
    return found
  }
  return { x: best('x'), y: best('y') }
}

/** The lines a node can sit on: edges and centre of the parent's area and of everything beside it. */
export function snapTargets(inner: Rect, siblings: readonly Rect[]): SnapTargets {
  const x: number[] = []
  const y: number[] = []
  for (const r of [inner, ...siblings]) {
    if (r.width <= 0 && r.height <= 0) continue
    x.push(r.x, r.x + r.width / 2, r.x + r.width)
    y.push(r.y, r.y + r.height / 2, r.y + r.height)
  }
  return { x, y }
}

/**
 * Shifts [rect] by at most [reach] so that one of its lines per direction lies on a target. [edges] says which
 * lines move: all three while moving, one while resizing.
 */
export function snap(
  rect: Rect,
  targets: SnapTargets,
  reach: number,
  edges: { x: readonly ('start' | 'center' | 'end')[]; y: readonly ('start' | 'center' | 'end')[] },
): { dx: number; dy: number; guides: Guide[] } {
  const x = nearest(rect.x, rect.width, targets.x, reach, edges.x)
  const y = nearest(rect.y, rect.height, targets.y, reach, edges.y)
  const guides: Guide[] = []
  if (x) guides.push({ axis: 'x', at: x.line, from: rect.y + (y?.by ?? 0), to: rect.y + rect.height + (y?.by ?? 0) })
  if (y) guides.push({ axis: 'y', at: y.line, from: rect.x + (x?.by ?? 0), to: rect.x + rect.width + (x?.by ?? 0) })
  return { dx: x?.by ?? 0, dy: y?.by ?? 0, guides }
}

function nearest(at: number, size: number, lines: readonly number[], reach: number, edges: readonly ('start' | 'center' | 'end')[]) {
  let best: { by: number; line: number } | null = null
  for (const e of edges) {
    const own = e === 'start' ? at : e === 'end' ? at + size : at + size / 2
    for (const line of lines) {
      const by = line - own
      if (Math.abs(by) <= reach && (!best || Math.abs(by) < Math.abs(best.by))) best = { by, line }
    }
  }
  return best
}

/** Where a dragged child would be put among its siblings in a row, column or grid. */
export function insertionIndex(layout: string, siblings: readonly Rect[], x: number, y: number): number {
  if (layout === 'row') return siblings.filter((r) => x > r.x + r.width / 2).length
  if (layout === 'column') return siblings.filter((r) => y > r.y + r.height / 2).length
  let n = 0
  for (const r of siblings) if (y > r.y + r.height || (y >= r.y && x > r.x + r.width / 2)) n++
  return n
}

/** A line between two siblings, where a dragged one would go. */
export function insertionLine(layout: string, siblings: readonly Rect[], index: number, thick: number): Rect {
  const all = union(siblings)
  const before = siblings[index - 1]
  const after = siblings[index]
  if (layout === 'column') {
    const y = before && after ? (before.y + before.height + after.y) / 2 : after ? after.y - thick : before ? before.y + before.height + thick : all.y
    return { x: all.x, y: y - thick / 2, width: all.width, height: thick }
  }
  const row = after ?? before ?? all
  const near = before && after && Math.abs(before.y - after.y) < 1
  const x = near ? (before.x + before.width + after.x) / 2 : after ? after.x - thick : before ? before.x + before.width + thick : all.x
  return { x: x - thick / 2, y: layout === 'row' ? all.y : row.y, width: thick, height: layout === 'row' ? all.height : row.height }
}
