/**
 * Carries out a display list on a Canvas 2D (spec/format/display-list.md). It decides nothing about a theme's
 * look; the launcher's painter (app/…/render/Painter.kt) has the same rules.
 */

/** The operations of a display list. */
export const Ops = {
  RECT: 1,
  ROUND_RECT: 2,
  ELLIPSE: 3,
  STROKE_RECT: 4,
  STROKE_ELLIPSE: 5,
  LINE: 6,
  GLYPHS: 7,
  CLIP: 8,
  CLIP_END: 9,
  PUSH: 10,
  POP: 11,
  ARC: 12,
  PATH: 13,
  STROKE_PATH: 14,
  IMAGE: 15,
  SHADOW: 16,
  GRADIENT: 17,
} as const

const LENGTHS: Record<number, number> = { 1: 5, 2: 9, 3: 5, 4: 10, 5: 6, 6: 6, 8: 8, 9: 0, 10: 6, 11: 0, 12: 9, 13: 7, 14: 9, 15: 15, 16: 10 }

/** Number of arguments of the operation that starts at [at]. */
export function argumentCount(ops: ArrayLike<number>, at: number): number {
  const op = ops[at]!
  if (op === Ops.GLYPHS) return 5 + 3 * ops[at + 5]!
  if (op === Ops.GRADIENT) return 6 + 2 * ops[at + 6]!
  const n = LENGTHS[op]
  if (n === undefined) throw new Error(`The display list holds the unknown operation ${op}`)
  return n
}

export type Picture = CanvasImageSource & { width: number; height: number }

/** Where a painter finds what a display list only names. */
export interface Sources {
  /** The steps of an outline of the theme. */
  path(index: number): ArrayLike<number>
  /** The CSS family under which a font of the theme was loaded. */
  font(index: number): string
  ofTheme(index: number): Picture | null
  ofHost(id: number): Picture | null
}

interface Box {
  l: number
  t: number
  w: number
  h: number
}

interface Gradient {
  radial: boolean
  x1: number
  y1: number
  x2: number
  y2: number
  stops: [number, string][]
}

type Ctx = CanvasRenderingContext2D | OffscreenCanvasRenderingContext2D

const CAPS = ['butt', 'round', 'square'] as const
const JOINS = ['miter', 'round', 'bevel'] as const
const PATH_UNITS = 1024
const FAR = 20000

export class CanvasPainter {
  private readonly paths = new Map<string, Path2D>()
  private readonly colors = new Map<number, string>()
  private gradient: Gradient | null = null

  constructor(private readonly sources: Sources) {}

  /** Draws the first [size] numbers of [ops]. [scale] is device pixels per design unit. */
  draw(ctx: Ctx, ops: ArrayLike<number>, size: number, scale: number) {
    const k = scale / 64
    this.gradient = null
    for (let i = 0; i < size; i += 1 + argumentCount(ops, i)) {
      const op = ops[i]!
      if (op === Ops.GRADIENT) {
        this.gradient = this.readGradient(ops, i, k)
        continue
      }
      const a = (n: number) => ops[i + n]!
      switch (op) {
        case Ops.RECT: {
          const b = snap(ops, i + 1, k)
          this.paint(ctx, a(5), (c) => c.fillRect(b.l, b.t, b.w, b.h))
          break
        }
        case Ops.ROUND_RECT: {
          const b = snap(ops, i + 1, k)
          this.paint(ctx, a(9), (c) => fillRound(c, b, ops, i + 5, k))
          break
        }
        case Ops.ELLIPSE:
          this.paint(ctx, a(5), (c) => {
            ellipse(c, ops, i + 1, k)
            c.fill()
          })
          break
        case Ops.STROKE_RECT:
          this.strokeRect(ctx, ops, i, k)
          break
        case Ops.STROKE_ELLIPSE:
          this.paint(ctx, a(6), (c) => {
            line(c, Math.max(1, a(5) * k))
            ellipse(c, ops, i + 1, k)
            c.stroke()
          })
          break
        case Ops.LINE:
          this.line(ctx, ops, i, k)
          break
        case Ops.GLYPHS:
          this.paint(ctx, a(3), (c) => this.glyphs(c, ops, i, k))
          break
        case Ops.CLIP: {
          const b = snap(ops, i + 1, k)
          ctx.save()
          ctx.beginPath()
          round(ctx, b, ops, i + 5, k)
          ctx.clip()
          break
        }
        case Ops.CLIP_END:
        case Ops.POP:
          ctx.restore()
          break
        case Ops.PUSH: {
          const px = a(5) * k
          const py = a(6) * k
          ctx.save()
          ctx.translate(a(1) * k + px, a(2) * k + py)
          ctx.rotate((a(4) / 64) * (Math.PI / 180))
          ctx.scale(a(3) / 65536, a(3) / 65536)
          ctx.translate(-px, -py)
          break
        }
        case Ops.ARC:
          this.paint(ctx, a(9), (c) => {
            line(c, Math.max(1, a(7) * k), a(8))
            const start = ((a(5) / 64 - 90) * Math.PI) / 180
            const sweep = ((a(6) / 64) * Math.PI) / 180
            c.beginPath()
            c.ellipse((a(1) + a(3) / 2) * k, (a(2) + a(4) / 2) * k, (a(3) / 2) * k, (a(4) / 2) * k, 0, start, start + sweep, sweep < 0)
            c.stroke()
          })
          break
        case Ops.PATH: {
          const p = this.placed(a(1), a(2) * k, a(3) * k, a(4), a(5), scale)
          this.paint(ctx, a(7), (c) => c.fill(p, a(6) !== 0 ? 'evenodd' : 'nonzero'))
          break
        }
        case Ops.STROKE_PATH: {
          const p = this.placed(a(1), a(2) * k, a(3) * k, a(4), a(5), scale)
          this.paint(ctx, a(9), (c) => {
            line(c, Math.max(1, a(6) * k), a(7), a(8))
            c.stroke(p)
          })
          break
        }
        case Ops.IMAGE:
          this.image(ctx, ops, i, k)
          break
        case Ops.SHADOW:
          this.shadow(ctx, ops, i, k)
          break
      }
      this.gradient = null
    }
  }

  /** Calls [draw] with the colour set, or with the gradient that came before. */
  private paint(ctx: Ctx, color: number, draw: (c: Ctx) => void) {
    const g = this.gradient
    if (!g) {
      ctx.fillStyle = ctx.strokeStyle = this.css(color)
      draw(ctx)
      return
    }
    if (!g.radial || Math.abs(g.x2 - g.y2) < 0.01) {
      const style = g.radial ? ctx.createRadialGradient(g.x1, g.y1, 0, g.x1, g.y1, Math.max(0.01, g.x2)) : ctx.createLinearGradient(g.x1, g.y1, g.x2, g.y2)
      for (const [at, c] of g.stops) style.addColorStop(at, c)
      ctx.fillStyle = ctx.strokeStyle = style
      draw(ctx)
      return
    }
    // Canvas knows no oval gradients. The shape is drawn on a surface of its own and the gradient put into it.
    const own = new OffscreenCanvas(ctx.canvas.width, ctx.canvas.height)
    const o = own.getContext('2d')!
    const there = ctx.getTransform()
    const rx = Math.max(0.01, g.x2)
    const ry = Math.max(0.01, g.y2)
    o.setTransform(there)
    o.fillStyle = o.strokeStyle = '#000'
    draw(o)
    o.globalCompositeOperation = 'source-in'
    o.setTransform(there.multiply(new DOMMatrix([rx, 0, 0, ry, g.x1, g.y1])))
    const style = o.createRadialGradient(0, 0, 0, 0, 0, 1)
    for (const [at, c] of g.stops) style.addColorStop(at, c)
    o.fillStyle = style
    const reach = (FAR * 2) / Math.min(rx, ry)
    o.fillRect(-reach, -reach, 2 * reach, 2 * reach)
    ctx.save()
    ctx.setTransform(1, 0, 0, 1, 0, 0)
    ctx.drawImage(own, 0, 0)
    ctx.restore()
  }

  private readGradient(ops: ArrayLike<number>, i: number, k: number): Gradient {
    const stops: [number, string][] = []
    for (let n = 0; n < ops[i + 6]!; n++) stops.push([Math.min(1, Math.max(0, ops[i + 7 + 2 * n]! / 65536)), this.css(ops[i + 8 + 2 * n]!)])
    return { radial: ops[i + 1] !== 0, x1: ops[i + 2]! * k, y1: ops[i + 3]! * k, x2: ops[i + 4]! * k, y2: ops[i + 5]! * k, stops }
  }

  private strokeRect(ctx: Ctx, ops: ArrayLike<number>, i: number, k: number) {
    // The outer edge lies on whole pixels and the line is a whole number of pixels wide.
    const a = (n: number) => ops[i + n]!
    const half = a(9) / 2
    const width = Math.max(1, whole(a(9) * k))
    const l = whole((a(1) - half) * k)
    const t = whole((a(2) - half) * k)
    const r = whole((a(1) + a(3) + half) * k)
    const b = whole((a(2) + a(4) + half) * k)
    if (r - l < width || b - t < width) return
    const box = { l: l + width / 2, t: t + width / 2, w: r - l - width, h: b - t - width }
    this.paint(ctx, a(10), (c) => {
      line(c, width)
      c.beginPath()
      round(c, box, ops, i + 5, k)
      c.stroke()
    })
  }

  private line(ctx: Ctx, ops: ArrayLike<number>, i: number, k: number) {
    const [x1, y1, x2, y2, width] = [ops[i + 1]! * k, ops[i + 2]! * k, ops[i + 3]! * k, ops[i + 4]! * k, ops[i + 5]! * k]
    const upright = ops[i + 1] === ops[i + 3]
    if (upright || ops[i + 2] === ops[i + 4]) {
      const w = Math.max(1, whole(width))
      this.paint(ctx, ops[i + 6]!, (c) => {
        if (upright) {
          const t = whole(Math.min(y1, y2))
          c.fillRect(whole(x1 - w / 2), t, w, whole(Math.max(y1, y2)) - t)
        } else {
          const l = whole(Math.min(x1, x2))
          c.fillRect(l, whole(y1 - w / 2), whole(Math.max(x1, x2)) - l, w)
        }
      })
    } else {
      this.paint(ctx, ops[i + 6]!, (c) => {
        line(c, Math.max(1, width))
        c.beginPath()
        c.moveTo(x1, y1)
        c.lineTo(x2, y2)
        c.stroke()
      })
    }
  }

  /** One character at a time at whole device pixels: the engine decides where it goes, the browser only draws it. */
  private glyphs(ctx: Ctx, ops: ArrayLike<number>, i: number, k: number) {
    ctx.font = `${ops[i + 2]! * k}px ${JSON.stringify(this.sources.font(ops[i + 1]!))}`
    ctx.fontKerning = 'none'
    ctx.textBaseline = 'alphabetic'
    ctx.textAlign = 'left'
    const y = whole(ops[i + 4]! * k)
    for (let n = 0; n < ops[i + 5]!; n++) ctx.fillText(String.fromCodePoint(ops[i + 7 + 3 * n]!), whole(ops[i + 8 + 3 * n]! * k), y)
  }

  /** An outline of the theme, its origin on a whole pixel. */
  private placed(index: number, x: number, y: number, factorX: number, factorY: number, scale: number): Path2D {
    const key = `${index} ${factorX} ${factorY} ${scale}`
    let p = this.paths.get(key)
    if (!p) {
      p = outline(this.sources.path(index), (scale * factorX) / 65536 / PATH_UNITS, (scale * factorY) / 65536 / PATH_UNITS)
      if (this.paths.size > 400) this.paths.clear()
      this.paths.set(key, p)
    }
    const out = new Path2D()
    out.addPath(p, new DOMMatrix([1, 0, 0, 1, whole(x), whole(y)]))
    return out
  }

  private image(ctx: Ctx, ops: ArrayLike<number>, i: number, k: number) {
    const a = (n: number) => ops[i + n]!
    const picture = a(1) === 0 ? this.sources.ofTheme(a(2)) : this.sources.ofHost(a(2))
    if (!picture || a(5) <= 0 || a(6) <= 0 || a(9) <= 0 || a(10) <= 0) return
    ctx.save()
    ctx.beginPath()
    round(ctx, snap(ops, i + 7, k), ops, i + 11, k)
    ctx.clip()
    ctx.globalAlpha = a(15) / 255
    ctx.imageSmoothingQuality = 'high'
    ctx.drawImage(picture, a(3) * k, a(4) * k, a(5) * k, a(6) * k)
    ctx.restore()
  }

  private shadow(ctx: Ctx, ops: ArrayLike<number>, i: number, k: number) {
    const a = (n: number) => ops[i + n]!
    const w = a(3) * k
    const h = a(4) * k
    const blur = a(9) * k
    if (w < 1 || h < 1) return
    if (blur < 1) {
      this.paint(ctx, a(10), (c) => fillRound(c, snap(ops, i + 1, k), ops, i + 5, k))
      return
    }
    // Only the shadow is wanted: the box itself is drawn far outside and its shadow moved back. A canvas does not
    // scale the softness of shadows with everything else, so that is done here.
    const m = ctx.getTransform()
    ctx.save()
    ctx.setTransform(m.a, m.b, m.c, m.d, m.e - FAR, m.f)
    ctx.shadowColor = this.css(a(10))
    ctx.shadowBlur = blur * Math.hypot(m.a, m.b)
    ctx.shadowOffsetX = FAR
    ctx.fillStyle = '#000'
    fillRound(ctx, { l: a(1) * k, t: a(2) * k, w, h }, ops, i + 5, k)
    ctx.restore()
  }

  private css(color: number): string {
    let s = this.colors.get(color)
    if (s === undefined) {
      s = cssColor(color)
      if (this.colors.size > 2000) this.colors.clear()
      this.colors.set(color, s)
    }
    return s
  }
}

export function cssColor(argb: number): string {
  return '#' + (((argb << 8) | (argb >>> 24)) >>> 0).toString(16).padStart(8, '0')
}

const whole = (v: number) => Math.floor(v + 0.5)

/** Boxes start and end at whole device pixels, so their edges are sharp. None gets thinner than one pixel. */
function snap(ops: ArrayLike<number>, at: number, k: number): Box {
  const l = whole(ops[at]! * k)
  const t = whole(ops[at + 1]! * k)
  const r = Math.max(l + 1, whole((ops[at]! + ops[at + 2]!) * k))
  const b = Math.max(t + 1, whole((ops[at + 1]! + ops[at + 3]!) * k))
  return { l, t, w: r - l, h: b - t }
}

/** Adds a box with the four radii that start at [at]. Equal radii are at most half of the smaller side. */
function round(ctx: Ctx, b: Box, ops: ArrayLike<number>, at: number, k: number) {
  const r = [0, 1, 2, 3].map((n) => Math.max(0, ops[at + n]! * k))
  if (r.every((x) => x === 0)) ctx.rect(b.l, b.t, b.w, b.h)
  else if (r.every((x) => x === r[0])) ctx.roundRect(b.l, b.t, b.w, b.h, Math.min(r[0]!, Math.min(b.w, b.h) / 2))
  else ctx.roundRect(b.l, b.t, b.w, b.h, r)
}

function fillRound(ctx: Ctx, b: Box, ops: ArrayLike<number>, at: number, k: number) {
  ctx.beginPath()
  round(ctx, b, ops, at, k)
  ctx.fill()
}

function ellipse(ctx: Ctx, ops: ArrayLike<number>, at: number, k: number) {
  const [x, y, w, h] = [ops[at]!, ops[at + 1]!, ops[at + 2]!, ops[at + 3]!]
  ctx.beginPath()
  ctx.ellipse((x + w / 2) * k, (y + h / 2) * k, (w / 2) * k, (h / 2) * k, 0, 0, 2 * Math.PI)
}

function line(ctx: Ctx, width: number, cap = 0, join = 0) {
  ctx.lineWidth = width
  ctx.lineCap = CAPS[cap] ?? 'butt'
  ctx.lineJoin = JOINS[join] ?? 'miter'
  // Android's limit for sharp corners.
  ctx.miterLimit = 4
}

function outline(s: ArrayLike<number>, sx: number, sy: number): Path2D {
  const p = new Path2D()
  let i = 0
  while (i < s.length) {
    const x = (n: number) => s[i + n]! * sx
    const y = (n: number) => s[i + n]! * sy
    switch (s[i]) {
      case 0:
        p.moveTo(x(1), y(2))
        i += 3
        break
      case 1:
        p.lineTo(x(1), y(2))
        i += 3
        break
      case 2:
        p.quadraticCurveTo(x(1), y(2), x(3), y(4))
        i += 5
        break
      case 3:
        p.bezierCurveTo(x(1), y(2), x(3), y(4), x(5), y(6))
        i += 7
        break
      default:
        p.closePath()
        i += 1
    }
  }
  return p
}
