import { CanvasPainter } from '@opendashboard/painter-canvas'
import { Preview, type Frame, type PreviewSettings, type Target, type ThemeDocument } from '@opendashboard/studio-core'
import { localNow, studio } from './studio.ts'

const queue: (() => void)[] = []
let working = false

/** One small picture after the other, so that the rest of the interface does not wait for them. */
export function later(work: () => void) {
  queue.push(work)
  if (working) return
  working = true
  const next = () => {
    const w = queue.shift()
    if (!w) {
      working = false
      return
    }
    w()
    setTimeout(next, 0)
  }
  setTimeout(next, 60)
}

// A second engine, so that the small pictures do not disturb what the canvas shows.
const previews = new Map<string, Preview>()

function preview(use: string | Preview): Preview {
  if (use instanceof Preview) return use
  let p = previews.get(use)
  if (!p) previews.set(use, (p = new Preview()))
  p.places = studio.preview.places
  return p
}

const NONE: ReadonlySet<string> = new Set()

/** Draws a whole frame at its own size. */
function full(f: Frame, doc: ThemeDocument, x: number, y: number, width: number, height: number): OffscreenCanvas {
  const c = new OffscreenCanvas(Math.max(1, Math.ceil(width)), Math.max(1, Math.ceil(height)))
  const to = c.getContext('2d')!
  to.translate(x, y)
  const painter = new CanvasPainter(studio.pictures.sources(f.theme, doc))
  for (let i = 0; i < f.scene.layerCount; i++) painter.draw(to, f.scene.layerOps(i), f.scene.layerSize(i), f.scale)
  return c
}

/**
 * Draws a picture much smaller than it is. In halves: in one step most of its lines would be skipped, and what is left
 * of thin ones looks broken.
 */
function shrunk(from: OffscreenCanvas, width: number, height: number): OffscreenCanvas {
  let c = from
  while (c.width > width * 2 && c.height > height * 2) {
    const half = new OffscreenCanvas(Math.ceil(c.width / 2), Math.ceil(c.height / 2))
    const to = half.getContext('2d')!
    to.imageSmoothingQuality = 'high'
    to.drawImage(c, 0, 0, half.width, half.height)
    c = half
  }
  return c
}

const ground = (f: Frame) => `#${(f.session.color('ground') & 0xffffff).toString(16).padStart(6, '0')}`

function ready(c: HTMLCanvasElement) {
  const ratio = window.devicePixelRatio || 1
  c.width = c.clientWidth * ratio
  c.height = c.clientHeight * ratio
  const to = c.getContext('2d')!
  to.imageSmoothingQuality = 'high'
  return { to, ratio }
}

/** A module as the engine draws it, made small. */
export function drawModule(c: HTMLCanvasElement, component: string, doc: ThemeDocument, settings: PreviewSettings, use: string | Preview = 'modules') {
  const f = preview(use).frame(doc, { kind: 'component', name: component }, NONE, { ...settings, screen: '' }, 3, localNow())
  const root = f ? [...f.placed.values()][0] : null
  const { to, ratio } = ready(c)
  if (!f || !root || root.width < 1 || root.height < 1) return
  const [w, h] = [root.width * f.scale, root.height * f.scale]
  const k = Math.min((c.width * 0.9) / w, (c.height * 0.82) / h, ratio * 0.6)
  to.fillStyle = ground(f)
  to.fillRect(0, 0, c.width, c.height)
  to.drawImage(shrunk(full(f, doc, -root.x * f.scale, -root.y * f.scale, w, h), w * k, h * k), (c.width - w * k) / 2, (c.height - h * k) / 2, w * k, h * k)
}

/** A page as a whole screen shows it, made small. Returns the frame, which says what the screen is like. */
export function drawPage(c: HTMLCanvasElement, target: Target, doc: ThemeDocument, settings: PreviewSettings, use: string | Preview): Frame | null {
  const f = preview(use).frame(doc, target, NONE, settings, 3, localNow())
  const { to } = ready(c)
  to.fillStyle = '#000'
  to.fillRect(0, 0, c.width, c.height)
  if (f) to.drawImage(shrunk(full(f, doc, f.originX, f.originY, settings.width, settings.height), c.width, c.height), 0, 0, c.width, c.height)
  return f
}
