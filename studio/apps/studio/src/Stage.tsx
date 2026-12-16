import {
  anchorOf,
  belongsTo,
  boxOf,
  chainAt,
  containerAt,
  effectiveNode,
  insertionIndex,
  insertionLine,
  intersects,
  moduleOf,
  moveInTree,
  outermost,
  pick,
  placeNodes,
  snap,
  snapTargets,
  snapToGaps,
  union,
  type EqualGap,
  type Frame,
  type Guide,
  type Measured,
  type Rect,
  type SnapTargets,
} from '@opendashboard/studio-core'
import { useEffect, useLayoutEffect, useRef, useState, type DragEvent, type PointerEvent as ReactPointerEvent } from 'react'
import { dropAt, dropTarget, type DropTarget } from './library.ts'
import { studio, useStudio, type View } from './studio.ts'

type Handle = 'n' | 's' | 'e' | 'w' | 'ne' | 'nw' | 'se' | 'sw'

type Gesture =
  | { kind: 'pan'; x: number; y: number; view: View }
  | { kind: 'press'; x: number; y: number; id: string; only: boolean }
  | { kind: 'move'; x: number; y: number; rects: Map<string, Rect>; all: Rect; frame: Frame; targets: SnapTargets; beside: Rect[]; parent: string; file: string; moves: Map<string, Rect>; into: Into | null }
  | { kind: 'order'; id: string; parent: string; layout: string; siblings: Rect[]; frame: Frame; index: number | null; file: string; x: number; y: number; into: Into | null }
  | { kind: 'resize'; x: number; y: number; id: string; handle: Handle; rect: Rect; frame: Frame; targets: SnapTargets }
  | { kind: 'mark'; x: number; y: number; keep: readonly string[] }

/** Another container what is dragged would go into. */
interface Into {
  id: string
  index: number
  rect: Rect
  line: Rect | null
}

const HANDLES: readonly Handle[] = ['nw', 'n', 'ne', 'e', 'se', 's', 'sw', 'w']
const CURSORS: Record<Handle, string> = { n: 'ns-resize', s: 'ns-resize', e: 'ew-resize', w: 'ew-resize', ne: 'nesw-resize', sw: 'nesw-resize', nw: 'nwse-resize', se: 'nwse-resize' }
const START = 4
const REACH = 7
/** So far beyond its edge something has to be dragged to leave a row, in pixels of the window. */
const LEAVE = 24

let spaceHeld = false
window.addEventListener('keydown', (e) => e.code === 'Space' && (spaceHeld = true))
window.addEventListener('keyup', (e) => e.code === 'Space' && (spaceHeld = false))

export function fitView(hostWidth: number, hostHeight: number, width: number, height: number): View {
  const zoom = Math.min((hostWidth - 64) / width, (hostHeight - 88) / height, 1)
  return { zoom, x: (hostWidth - width * zoom) / 2, y: (hostHeight - height * zoom) / 2 }
}

/** Zooms so that the point at [x], [y] of the canvas area stays where it is. */
export function zoomView(v: View, factor: number, x: number, y: number): View {
  const zoom = Math.min(8, Math.max(0.05, v.zoom * factor))
  const k = zoom / v.zoom
  return { zoom, x: x - (x - v.x) * k, y: y - (y - v.y) * k }
}

/** Draws a frame the way the head unit would: at its resolution, one layer after the other. */
export function drawFrame(canvas: HTMLCanvasElement, frame: Frame, width: number, height: number) {
  if (canvas.width !== width) canvas.width = width
  if (canvas.height !== height) canvas.height = height
  const x = canvas.getContext('2d')!
  x.setTransform(1, 0, 0, 1, 0, 0)
  x.fillStyle = '#000'
  x.fillRect(0, 0, width, height)
  x.translate(frame.originX, frame.originY)
  const painter = studio.painter(frame)
  for (let i = 0; i < frame.scene.layerCount; i++) painter.draw(x, frame.scene.layerOps(i), frame.scene.layerSize(i), frame.scale)
}

export function Stage() {
  const s = useStudio()
  const host = useRef<HTMLDivElement>(null)
  const canvas = useRef<HTMLCanvasElement>(null)
  const gesture = useRef<Gesture | null>(null)
  const pointer = useRef<{ x: number; y: number; shift: boolean; free: boolean } | null>(null)
  const tick = useRef(0)
  const [area, setArea] = useState({ width: 0, height: 0 })
  const [hover, setHover] = useState<string | null>(null)
  const [guides, setGuides] = useState<readonly Guide[]>([])
  const [mark, setMark] = useState<Rect | null>(null)
  const [line, setLine] = useState<Rect | null>(null)
  const [drop, setDrop] = useState<DropTarget | null>(null)
  const [into, setInto] = useState<Into | null>(null)
  const [gaps, setGaps] = useState<readonly EqualGap[]>([])
  const { frame, view, settings } = s
  const { width, height } = settings

  useLayoutEffect(() => {
    const h = host.current!
    const look = () => setArea({ width: h.clientWidth, height: h.clientHeight })
    look()
    const o = new ResizeObserver(look)
    o.observe(h)
    return () => o.disconnect()
  }, [])

  useLayoutEffect(() => {
    if (view.zoom === 0 && area.width > 0) studio.set({ view: fitView(area.width, area.height, width, height) })
  }, [view.zoom, area, width, height])

  useLayoutEffect(() => {
    if (frame && canvas.current) drawFrame(canvas.current, frame, width, height)
  }, [frame, s.pictures, width, height])

  // React listens to the wheel passively, but here the page must not scroll or zoom as well.
  useEffect(() => {
    const h = host.current!
    const wheel = (e: WheelEvent) => {
      e.preventDefault()
      const v = studio.getState().view
      const r = h.getBoundingClientRect()
      if (e.ctrlKey || e.metaKey) studio.set({ view: zoomView(v, Math.exp(-e.deltaY * (e.deltaMode ? 0.05 : 0.0022)), e.clientX - r.left, e.clientY - r.top) })
      else {
        const k = e.deltaMode ? 20 : 1
        const [dx, dy] = e.shiftKey && !e.deltaX ? [e.deltaY, 0] : [e.deltaX, e.deltaY]
        studio.set({ view: { ...v, x: v.x - dx * k, y: v.y - dy * k } })
      }
    }
    h.addEventListener('wheel', wheel, { passive: false })
    return () => h.removeEventListener('wheel', wheel)
  }, [])

  if (!s.editor) return null
  const { selection, doc, target } = s.editor
  const editor = studio.editor!

  const k = (frame?.scale ?? 1) * view.zoom
  const css = (r: Rect): Rect => ({
    x: view.x + (frame?.originX ?? 0) * view.zoom + r.x * k,
    y: view.y + (frame?.originY ?? 0) * view.zoom + r.y * k,
    width: r.width * k,
    height: r.height * k,
  })
  const design = (e: { clientX: number; clientY: number }) => {
    const r = host.current!.getBoundingClientRect()
    return { x: (e.clientX - r.left - view.x - (frame?.originX ?? 0) * view.zoom) / k, y: (e.clientY - r.top - view.y - (frame?.originY ?? 0) * view.zoom) / k }
  }
  const at = (e: { clientX: number; clientY: number }) => {
    const p = design(e)
    return frame ? chainAt(doc, target, frame, p.x, p.y) : []
  }

  function besideOf(f: Frame, parent: string | null, moving: ReadonlySet<string>): Measured[] {
    const beside: Measured[] = []
    for (const id of f.placed.keys()) {
      const e = editor.entry(id)
      const m = f.measure(id)
      if (parent && e?.parent === parent && m?.shown && !moving.has(id)) beside.push(m)
    }
    return beside
  }

  function targetsFor(f: Frame, parent: string | null, moving: ReadonlySet<string>): SnapTargets {
    const p = parent ? f.measure(parent) : null
    return p ? snapTargets(p.inner, besideOf(f, parent, moving)) : { x: [], y: [] }
  }

  /** The container under the pointer, if it is another one than now. What a node is part of is the same on every screen. */
  function otherContainer(f: Frame, file: string, parent: string, moving: ReadonlySet<string>, x: number, y: number): Into | null {
    const now = editor.getState()
    if (now.only && !belongsTo(now.doc, file, now.screen)) return null
    const id = containerAt(now.doc, file, f, x, y, moving)
    const m = id ? f.measure(id) : null
    if (!id || !m || id === parent) return null
    if (m.layout === 'free') return { id, index: Infinity, rect: m, line: null }
    const siblings = [...now.doc.nodes(file).values()].filter((e) => e.parent === id && e.holder === 'children').map((e) => f.measure(e.id) ?? { x: 0, y: 0, width: 0, height: 0 })
    const index = insertionIndex(m.layout, siblings, x, y)
    return { id, index, rect: m, line: siblings.length > 0 ? insertionLine(m.layout, siblings, index, 3 / k) : null }
  }

  function down(e: ReactPointerEvent) {
    if (!frame || e.button === 2) return
    ;(document.activeElement as HTMLElement | null)?.blur()
    host.current!.setPointerCapture(e.pointerId)
    if (e.button === 1 || spaceHeld) {
      gesture.current = { kind: 'pan', x: e.clientX, y: e.clientY, view }
      return
    }
    const p = design(e)
    const handle = (e.target as Element).getAttribute('data-handle') as Handle | null
    if (handle && selection.length === 1) {
      const id = selection[0]!
      const rect = frame.measure(id)
      const entry = editor.entry(id)
      if (rect && entry) gesture.current = { kind: 'resize', ...p, id, handle, rect, frame, targets: targetsFor(frame, entry.parent, new Set([id])) }
      return
    }
    const chain = at(e)
    const id = e.ctrlKey || e.metaKey ? (chain.at(-1) ?? null) : pick(chain, s.editor!.scope)
    if (!id) {
      if (!e.shiftKey) editor.select([], null)
      gesture.current = { kind: 'mark', ...p, keep: e.shiftKey ? selection : [] }
      return
    }
    if (e.shiftKey) {
      editor.toggleSelected(id)
      return
    }
    const scope = chain.includes(s.editor!.scope ?? '') ? s.editor!.scope : null
    // What is selected can be dragged by any part of it, also by something inside.
    const held = selection.find((x) => chain.includes(x))
    if (!held || e.ctrlKey || e.metaKey) editor.select([id], scope)
    gesture.current = { kind: 'press', ...p, id: held && !(e.ctrlKey || e.metaKey) ? held : id, only: !!held }
  }

  function startDrag(g: Extract<Gesture, { kind: 'press' }>, f: Frame) {
    const now = editor.getState()
    const entries = outermost(editor.selected, now.doc).filter((e) => e.holder === 'children' && e.node['locked'] !== true)
    const first = entries[0]
    if (!first?.parent) return null
    const parent = f.measure(first.parent)
    if (parent && parent.layout !== 'free') {
      if (entries.length > 1) return null
      const siblings = [...now.doc.nodes(first.file).values()].filter((e) => e.parent === first.parent && e.holder === 'children')
      return { kind: 'order', id: first.id, parent: first.parent, layout: parent.layout, siblings: siblings.map((e) => f.measure(e.id) ?? { x: 0, y: 0, width: 0, height: 0 }), frame: f, index: null, file: first.file, x: g.x, y: g.y, into: null } as Gesture
    }
    const rects = new Map<string, Rect>()
    for (const e of entries) {
      const m = f.measure(e.id)
      if (m && e.parent && f.measure(e.parent)?.layout === 'free') rects.set(e.id, m)
    }
    if (rects.size === 0) return null
    const moving = new Set(rects.keys())
    return { kind: 'move', x: g.x, y: g.y, rects, all: union([...rects.values()]), frame: f, targets: targetsFor(f, first.parent, moving), beside: besideOf(f, first.parent, moving), parent: first.parent, file: first.file, moves: rects, into: null } as Gesture
  }

  function move(e: ReactPointerEvent) {
    const g = gesture.current
    if (!g) {
      if ((e.target as Element).hasAttribute('data-handle')) setHover(null)
      else setHover(pick(at(e), s.editor!.scope))
      return
    }
    if (g.kind === 'pan') {
      studio.set({ view: { ...g.view, x: g.view.x + e.clientX - g.x, y: g.view.y + e.clientY - g.y } })
      return
    }
    const p = design(e)
    if (g.kind === 'press') {
      if (Math.hypot(p.x - g.x, p.y - g.y) * k < START || !frame) return
      const next = startDrag(g, frame)
      gesture.current = next
      setHover(null)
      if (!next) return
    }
    pointer.current = { ...p, shift: e.shiftKey, free: e.altKey }
    // At most one step for each picture on the screen, however often the mouse reports.
    if (!tick.current) tick.current = requestAnimationFrame(step)
  }

  function step() {
    tick.current = 0
    const g = gesture.current
    const p = pointer.current
    if (!g || !p) return
    const reach = p.free ? 0 : REACH / k
    if (g.kind === 'move') {
      let dx = p.x - g.x
      let dy = p.y - g.y
      if (p.shift) {
        if (Math.abs(dx) > Math.abs(dy)) dy = 0
        else dx = 0
      }
      const pulled = snap({ ...g.all, x: g.all.x + dx, y: g.all.y + dy }, g.targets, reach, { x: ['start', 'center', 'end'], y: ['start', 'center', 'end'] })
      dx = p.shift && dx === 0 ? 0 : dx + pulled.dx
      dy = p.shift && dy === 0 ? 0 : dy + pulled.dy
      g.into = p.free ? null : otherContainer(g.frame, g.file, g.parent, new Set(g.rects.keys()), p.x, p.y)
      setInto(g.into)
      // Lines count more than distances: those are only looked at in a direction without a line.
      const equal = snapToGaps({ ...g.all, x: g.all.x + dx, y: g.all.y + dy }, g.beside, p.shift ? 0 : reach)
      const lined = new Set(pulled.guides.map((x) => x.axis))
      const found = [lined.has('x') ? null : equal.x, lined.has('y') ? null : equal.y].filter((x) => x !== null)
      for (const e of found) {
        if (e.axis === 'x') dx = e.at - g.all.x
        else dy = e.at - g.all.y
      }
      setGuides(g.into ? [] : pulled.guides)
      setGaps(g.into ? [] : found)
      g.moves = new Map([...g.rects].map(([id, r]) => [id, { ...r, x: r.x + dx, y: r.y + dy }]))
      editor.dragTo((d) => placeNodes(d, g.moves, g.frame.measure))
    } else if (g.kind === 'resize') {
      const r = g.rect
      let [l, t, rr, b] = [r.x, r.y, r.x + r.width, r.y + r.height]
      const h = g.handle
      if (h.includes('w')) l = Math.min(l + p.x - g.x, rr - 1)
      if (h.includes('e')) rr = Math.max(rr + p.x - g.x, l + 1)
      if (h.includes('n')) t = Math.min(t + p.y - g.y, b - 1)
      if (h.includes('s')) b = Math.max(b + p.y - g.y, t + 1)
      if (p.shift && h.length === 2 && r.height > 0) {
        const wanted = ((rr - l) * r.height) / r.width
        if (h.includes('n')) t = b - wanted
        else b = t + wanted
      }
      const pulled = snap({ x: l, y: t, width: rr - l, height: b - t }, g.targets, p.shift ? 0 : reach, {
        x: h.includes('w') ? ['start'] : h.includes('e') ? ['end'] : [],
        y: h.includes('n') ? ['start'] : h.includes('s') ? ['end'] : [],
      })
      if (h.includes('w')) l += pulled.dx
      else if (h.includes('e')) rr += pulled.dx
      if (h.includes('n')) t += pulled.dy
      else if (h.includes('s')) b += pulled.dy
      setGuides(pulled.guides)
      const to = { x: l, y: t, width: Math.max(1, rr - l), height: Math.max(1, b - t) }
      editor.dragTo((d) => placeNodes(d, new Map([[g.id, to]]), g.frame.measure))
    } else if (g.kind === 'order') {
      const home = g.frame.measure(g.parent)
      const out = home && (p.x < home.x - LEAVE / k || p.y < home.y - LEAVE / k || p.x > home.x + home.width + LEAVE / k || p.y > home.y + home.height + LEAVE / k)
      const inside = home && p.x >= home.x && p.y >= home.y && p.x <= home.x + home.width && p.y <= home.y + home.height
      g.x = p.x
      g.y = p.y
      g.into = out || inside ? otherContainer(g.frame, g.file, g.parent, new Set([g.id]), p.x, p.y) : null
      g.index = insertionIndex(g.layout, g.siblings, p.x, p.y)
      setInto(g.into)
      setLine(g.into ? null : insertionLine(g.layout, g.siblings, g.index, 3 / k))
    } else if (g.kind === 'mark') {
      const r = { x: Math.min(g.x, p.x), y: Math.min(g.y, p.y), width: Math.abs(p.x - g.x), height: Math.abs(p.y - g.y) }
      setMark(r)
      const found: string[] = []
      const root = studio.rootId()
      const scope = editor.getState().scope ?? root
      for (const [id, m] of frame?.placed ?? []) {
        const e = editor.entry(id)
        if (e?.parent === scope && m.shown && e.node['locked'] !== true && intersects(m, r)) found.push(id)
      }
      editor.select([...g.keep, ...found])
    }
  }

  function up(e: ReactPointerEvent) {
    const g = gesture.current
    if (tick.current) {
      cancelAnimationFrame(tick.current)
      step()
    }
    gesture.current = null
    pointer.current = null
    still()
    if (!g) return
    if ((g.kind === 'move' || g.kind === 'order') && g.into) {
      const to = g.into
      const moves = new Map(g.kind === 'move' ? g.moves : [])
      if (g.kind === 'order') {
        const r = g.frame.measure(g.id)
        if (r) moves.set(g.id, { ...r, x: g.x - r.width / 2, y: g.y - r.height / 2 })
      }
      const measure = (id: string) => {
        const m = g.frame.measure(id)
        const r = moves.get(id)
        return m && r ? { ...m, ...r } : m
      }
      editor.cancelDrag()
      editor.edit('Move into another container', (d) => moveInTree(d, [...moves.keys()], to.id, to.index, measure))
      editor.select([...moves.keys()], to.id === studio.rootId() ? null : to.id)
    } else if (g.kind === 'move') editor.finishDrag('Move')
    else if (g.kind === 'resize') editor.finishDrag('Resize')
    else if (g.kind === 'order' && g.index !== null) {
      const index = g.index
      editor.edit('Change order', (d) => moveInTree(d, [g.id], g.parent, index, g.frame.measure))
    } else if (g.kind === 'press' && g.only) {
      // A click on something that was selected together with others, or inside of what was selected.
      const id = pick(at(e), editor.getState().scope)
      if (id) editor.select([id])
    }
  }

  function cancel() {
    gesture.current = null
    pointer.current = null
    editor.cancelDrag()
    still()
  }

  /** Nothing is being dragged any more. */
  function still() {
    setGuides([])
    setGaps([])
    setMark(null)
    setLine(null)
    setInto(null)
  }

  function enter(e: { clientX: number; clientY: number }) {
    const chain = at(e)
    const id = pick(chain, s.editor!.scope)
    const entry = id ? editor.entry(id) : null
    if (!entry) return
    const inner = moduleOf(entry)
    const component = inner?.['component']
    if (typeof component === 'string') {
      studio.open({ kind: 'component', name: component })
    } else if (entry.type === 'text') {
      document.getElementById('field-text')?.focus()
    } else if (chain.length > chain.indexOf(entry.id) + 1) {
      editor.select([chain[chain.indexOf(entry.id) + 1]!], entry.id)
    }
  }

  function over(e: DragEvent) {
    const p = design(e)
    const t = frame ? dropTarget(frame, at(e), p.x, p.y) : null
    if (!t) return
    e.preventDefault()
    e.dataTransfer.dropEffect = 'copy'
    setDrop(t)
  }

  // The size of an open module, which can be empty or without a colour of its own.
  const whole = s.editor!.target.kind === 'component' && studio.rootId() ? frame?.measure(studio.rootId()!) : null
  const picture = css({ x: 0, y: 0, width: frame?.scene.width ?? 0, height: frame?.scene.height ?? 0 })
  const chosen = selection.flatMap((id) => {
    const m = frame?.measure(id)
    return m && m.shown ? [{ id, m }] : []
  })
  const single = chosen.length === 1 ? chosen[0]! : null
  const singleEntry = single ? editor.entry(single.id) : null
  const parent = singleEntry?.parent ? (frame?.measure(singleEntry.parent) ?? null) : null
  const hovered = hover && !selection.includes(hover) ? frame?.measure(hover) : null

  return (
    <div
      ref={host}
      className="stage"
      data-testid="stage"
      onPointerDown={down}
      onPointerMove={move}
      onPointerUp={up}
      onPointerCancel={cancel}
      onPointerLeave={() => setHover(null)}
      onDoubleClick={enter}
      onDragOver={over}
      onDragLeave={() => setDrop(null)}
      onDrop={(e) => {
        e.preventDefault()
        if (drop) dropAt(drop)
        setDrop(null)
      }}
    >
      <canvas ref={canvas} data-testid="picture" style={{ left: view.x, top: view.y, width: width * view.zoom, height: height * view.zoom, visibility: frame && view.zoom ? 'visible' : 'hidden' }} />
      {!frame && <p className="stage-empty">This cannot be shown until the problems listed below are fixed.</p>}
      <svg className="overlay">
        {frame && <rect className="screen" x={view.x - 0.5} y={view.y - 0.5} width={width * view.zoom + 1} height={height * view.zoom + 1} />}
        {whole && <Outline r={css(whole)} kind="whole" />}
        {drop && <Outline r={css(drop.rect)} kind="drop" />}
        {into && <Outline r={css(into.rect)} kind="drop" />}
        {into?.line && <rect className="insertion" {...css(into.line)} />}
        {hovered && <Outline r={css(hovered)} kind="hover" />}
        {s.editor.scope && frame?.measure(s.editor.scope) && <Outline r={css(frame.measure(s.editor.scope)!)} kind="scope" />}
        {chosen.map((c) => (
          <Outline key={c.id} r={css(c.m)} kind="selected" />
        ))}
        {single && singleEntry && parent && parent.layout === 'free' && guides.length === 0 && singleEntry.holder === 'children' && <Pins node={css(single.m)} inner={css(parent.inner)} box={boxOf(effectiveNode(singleEntry.node, s.editor.screen))} />}
        {guides.map((g, i) => {
          const a = css(g.axis === 'x' ? { x: g.at, y: g.from, width: 0, height: g.to - g.from } : { x: g.from, y: g.at, width: g.to - g.from, height: 0 })
          return g.axis === 'x' ? (
            <line key={i} className="guide" x1={a.x} x2={a.x} y1={picture.y} y2={picture.y + picture.height} />
          ) : (
            <line key={i} className="guide" x1={picture.x} x2={picture.x + picture.width} y1={a.y} y2={a.y} />
          )
        })}
        {gaps.flatMap((g) => g.gaps.map((x, i) => <Gap key={`${g.axis}${i}`} axis={g.axis} size={x.to - x.from} r={css(g.axis === 'x' ? { x: x.from, y: g.across, width: x.to - x.from, height: 0 } : { x: g.across, y: x.from, width: 0, height: x.to - x.from })} />))}
        {line && <rect className="insertion" {...css(line)} />}
        {mark && <rect className="marquee" {...css(mark)} />}
        {single && singleEntry && singleEntry.holder !== 'root' && singleEntry.holder !== 'template' && (
          <Handles r={css(single.m)} free={parent?.layout === 'free' && singleEntry.holder === 'children'} />
        )}
        {single && <Label r={css(single.m)} text={`${Math.round(single.m.width)} × ${Math.round(single.m.height)}`} />}
      </svg>
    </div>
  )
}

function Outline({ r, kind }: { r: Rect; kind: string }) {
  return <rect className={`outline ${kind}`} x={r.x - 0.5} y={r.y - 0.5} width={r.width + 1} height={r.height + 1} />
}

function Handles({ r, free }: { r: Rect; free: boolean }) {
  // A row decides where its children are, so only their size can be dragged.
  const shown = free ? HANDLES : (['e', 'se', 's'] as const)
  return (
    <>
      {shown.map((h) => {
        const x = r.x + (h.includes('w') ? 0 : h.includes('e') ? r.width : r.width / 2)
        const y = r.y + (h.includes('n') ? 0 : h.includes('s') ? r.height : r.height / 2)
        if (h.length === 1 && (h === 'n' || h === 's' ? r.width : r.height) < 28) return null
        return (
          <g key={h}>
            <rect className="handle" x={x - 3.5} y={y - 3.5} width={7} height={7} rx={1.5} />
            <rect data-handle={h} className="grip" style={{ cursor: CURSORS[h] }} x={x - 8} y={y - 8} width={16} height={16} />
          </g>
        )
      })}
    </>
  )
}

/** One of several equal distances, with its size. */
function Gap({ r, axis, size }: { r: Rect; axis: 'x' | 'y'; size: number }) {
  const ends = axis === 'x' ? `M${r.x} ${r.y - 4}v8M${r.x + r.width} ${r.y - 4}v8` : `M${r.x - 4} ${r.y}h8M${r.x - 4} ${r.y + r.height}h8`
  return (
    <g className="gap">
      <path d={`M${r.x} ${r.y}L${r.x + r.width} ${r.y + r.height}${ends}`} />
      <text x={r.x + r.width / 2 + (axis === 'y' ? 8 : 0)} y={r.y + r.height / 2 + (axis === 'x' ? -6 : 4)} textAnchor={axis === 'x' ? 'middle' : 'start'}>
        {Math.round(size)}
      </text>
    </g>
  )
}

/** Lines from the node to what holds it. */
function Pins({ node, inner, box }: { node: Rect; inner: Rect; box: ReturnType<typeof boxOf> }) {
  const x = anchorOf(box, 'x')
  const y = anchorOf(box, 'y')
  const cx = node.x + node.width / 2
  const cy = node.y + node.height / 2
  return (
    <g className="pins">
      {(x === 'start' || x === 'both') && <line x1={inner.x} x2={node.x} y1={cy} y2={cy} />}
      {(x === 'end' || x === 'both') && <line x1={node.x + node.width} x2={inner.x + inner.width} y1={cy} y2={cy} />}
      {x === 'center' && <line x1={inner.x + inner.width / 2} x2={inner.x + inner.width / 2} y1={inner.y} y2={node.y} />}
      {(y === 'start' || y === 'both') && <line y1={inner.y} y2={node.y} x1={cx} x2={cx} />}
      {(y === 'end' || y === 'both') && <line y1={node.y + node.height} y2={inner.y + inner.height} x1={cx} x2={cx} />}
      {y === 'center' && <line y1={inner.y + inner.height / 2} y2={inner.y + inner.height / 2} x1={inner.x} x2={node.x} />}
    </g>
  )
}

function Label({ r, text }: { r: Rect; text: string }) {
  const width = text.length * 6.4 + 12
  return (
    <g className="size" transform={`translate(${r.x + r.width / 2 - width / 2} ${r.y + r.height + 9})`}>
      <rect width={width} height={18} rx={4} />
      <text x={width / 2} y={12.5} textAnchor="middle">
        {text}
      </text>
    </g>
  )
}
