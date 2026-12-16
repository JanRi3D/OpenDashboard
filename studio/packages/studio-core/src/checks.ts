import type { NodeInfo } from 'opendashboard-engine'
import { DEVICES, type Device } from './catalog.ts'
import type { NodeEntry, ThemeDocument } from './document.ts'
import { targetFiles, type Editor, type Target } from './editor.ts'
import { getIn, isObject, type Json } from './json.ts'
import { instancesOf, pageFiles, tokenColor, usages } from './operations.ts'
import type { Problem } from './packages.ts'
import { Preview, contains, type Frame, type PreviewSettings } from './preview.ts'
import { palettesOf } from './tokens.ts'

/** Millimetres a finger finds without looking for long. To be tuned on real head units (theme format 6.4). */
export const SMALLEST_TARGET = 9

/** Millimetres of type size; capitals are about seven tenths of that. */
export const SMALLEST_TEXT = 2.5

/** Contrast between a text and what lies behind it: 4.5 to 1 for small text, 3 to 1 for large text and icons. */
export const CONTRAST = 4.5
export const CONTRAST_LARGE = 3
const LARGE = 32

/** Above this a package takes long to copy and to open on an old head unit. */
export const LARGE_PACKAGE = 8 * 1024 * 1024

export const pixelsPerMillimetre = (d: Device) => Math.hypot(d.width, d.height) / (d.inches * 25.4)

/** Where a node of the engine is written: a page, the shell, or the component it is part of. */
export function origin(doc: ThemeDocument, target: Target, screen: string, engineId: string): NodeEntry | null {
  let files = targetFiles(doc, target, screen)
  const parts = engineId.split('/')
  for (let i = 0; i < parts.length; ) {
    let e: NodeEntry | null = null
    for (const f of files) e ??= doc.nodes(f).get(parts[i]!) ?? null
    if (!e || i === parts.length - 1) return e
    i++
    if (e.type === 'use') files = [doc.componentFile(String(e.node['component']))]
    else if (/^\d+$/.test(parts[i]!)) i++
    else return e
  }
  return null
}

interface Spot {
  code: string
  entry: NodeEntry
  /** How bad it is; only the worst case is described. */
  measure: number
  message: string
  /** The screens where it can be seen, the worst one first. */
  devices: Device[]
}

const SETTINGS: PreviewSettings = { width: 0, height: 0, screen: '', palette: null, night: true, choices: [], scenario: 'city', values: {}, language: 'en', clock24: true, miles: false, fahrenheit: false }
const NOON = Date.UTC(2026, 5, 15, 12, 30)

/**
 * Looks at every page on every screen and in every palette for what makes a theme hard to use. Nothing here keeps a
 * theme from working. It is a generator because it takes a while: the caller decides when to go on.
 */
export function* designChecks(doc: ThemeDocument, places: readonly string[], devices: readonly Device[] = DEVICES): Generator<void, Problem[]> {
  const preview = new Preview()
  preview.places = places
  const worst = new Map<string, Spot>()
  const letterboxed: Device[] = []
  const palettes = palettesOf(doc)
  const hidden = new Set<string>()

  const look = (target: Target, device: Device): Frame | null => {
    const frame = preview.frame(doc, target, hidden, { ...SETTINGS, width: device.width, height: device.height }, 3, NOON)
    if (!frame) return null
    const scene = frame.scene
    const prefix = target.kind === 'component' ? 'odstage/' : ''
    const note = (code: string, n: NodeInfo, measure: number, message: string) => {
      const entry = origin(doc, target, scene.screen, n.id.slice(prefix.length))
      if (!entry) return
      const key = `${code} ${entry.file} ${entry.id}`
      const old = worst.get(key)
      const seen = old?.devices.filter((d) => d !== device) ?? []
      if (!old || measure < old.measure) worst.set(key, { code, entry, measure, message, devices: [device, ...seen] })
      else if (seen.length === old.devices.length) old.devices.push(device)
    }
    const perUnit = scene.scale / pixelsPerMillimetre(device)
    const where = `On ${device.width} × ${device.height} (${device.inches} inches)`
    const nodes = scene.nodes()
    const byId = new Map(nodes.map((n) => [n.id, n]))
    const rootId = rootOf(target, frame)
    for (const n of nodes) {
      if (!n.shown || !n.id.startsWith(prefix) || n.width <= 0 || n.height <= 0 || n.opacity === 0) continue
      const width = n.width * perUnit
      const height = n.height * perUnit
      if (n.interactive && Math.min(width, height) < SMALLEST_TARGET - 0.05) {
        note('design.touch', sizedBy(n, byId), Math.min(width, height), `${where} this is ${mm(width)} × ${mm(height)} mm. At least ${SMALLEST_TARGET} mm are easy to hit while driving.`)
      }
      if (n.type === 'text' && n.text && n.textSize * perUnit < SMALLEST_TEXT - 0.02) {
        note('design.text', n, n.textSize * perUnit, `${where} this text is ${mm(n.textSize * perUnit)} mm high. Below ${SMALLEST_TEXT} mm it is hard to read at arm’s length.`)
      }
      if (n.isCut && n.type === 'text') {
        const entry = origin(doc, target, scene.screen, n.id.slice(prefix.length))
        // Titles of songs and names of apps can be of any length. A text of the theme itself should fit.
        if (entry && typeof entry.node['text'] === 'string' && !entry.node['text'].includes('{{')) note('design.cut', n, n.width, `On ${device.width} × ${device.height} this text does not fit and is cut.`)
      }
      if (target.kind === 'page' && (n.interactive || ['text', 'icon', 'input'].includes(n.type)) && !inScroll(n, byId)) {
        // It is the place or container that has to move, if that reaches beyond the edge. Its content may still fit.
        let whole = n
        for (let p = byId.get(n.parent); p && p.id !== rootId && p.parent; p = byId.get(p.parent)) if (beyond(p, scene) < -1) whole = p
        const out = beyond(whole, scene)
        if (out < -1 && !(n.type === 'text' && !n.text)) note('design.outside', whole, out, `On ${device.width} × ${device.height} this reaches ${Math.round(-out)} units beyond the edge of the screen.`)
      }
    }
    if (target.kind === 'page') {
      for (const n of nodes) if (n.shown && n.type === 'slot' && n.width > 0) tooSmall(target, device, frame, n, note)
      overlaps(target, device, frame, note)
    }
    return frame
  }

  /** The node that holds everything on a page. */
  const rootOf = (target: Target, frame: Frame): string | null => {
    const page = doc.pages.find((p) => p.id === (target.kind === 'page' ? target.id : ''))
    const file = page && doc.pageFile(page.id, frame.scene.screen)
    const root = file ? getIn(doc.json(file), ['root', 'id']) : undefined
    return typeof root === 'string' ? root : null
  }

  /** A place with less room than the module in it needs according to its author. */
  const tooSmall = (target: Target, device: Device, frame: Frame, n: NodeInfo, note: (code: string, n: NodeInfo, measure: number, message: string) => void) => {
    const name = getIn(origin(doc, target, frame.scene.screen, n.id)?.node, ['default', 'component'])
    const def = typeof name === 'string' ? doc.json(doc.componentFile(name)) : null
    const min = getIn(def ?? undefined, ['size', 'min'])
    if (!def || !Array.isArray(min)) return
    const [w, h] = min
    if (typeof w !== 'number' || typeof h !== 'number') return
    const least = Math.min(n.width / w, n.height / h)
    if (least < 0.99) note('design.small', n, least, `On ${device.width} × ${device.height} this place is ${Math.round(n.width)} × ${Math.round(n.height)} units, but “${String(def['name'] ?? name)}” needs at least ${w} × ${h}.`)
  }

  /** Two parts of a page that lie on each other: usually a layout that was made for another screen. */
  const overlaps = (target: Target, device: Device, frame: Frame, note: (code: string, n: NodeInfo, measure: number, message: string) => void) => {
    const nodes = frame.scene.nodes()
    const byId = new Map(nodes.map((n) => [n.id, n]))
    const root = rootOf(target, frame)
    if (!root) return
    // What can be read or pressed, together with the part of the page it belongs to.
    const parts = new Map<string, NodeInfo[]>()
    for (const n of nodes) {
      if (!n.shown || n.opacity === 0 || n.width <= 0 || n.height <= 0) continue
      if (!(n.interactive || n.type === 'icon' || n.type === 'gauge' || (n.type === 'text' && n.text)) || inScroll(n, byId)) continue
      let part = n
      while (part.parent && part.parent !== root) {
        const up = byId.get(part.parent)
        if (!up) break
        part = up
      }
      if (part.parent !== root) continue
      const list = parts.get(part.id)
      if (list) list.push(n)
      else parts.set(part.id, [n])
    }
    const all = [...parts]
    all.forEach(([id, mine], i) => {
      for (const [other, theirs] of all.slice(0, i)) {
        const most = Math.max(0, ...mine.flatMap((a) => theirs.map((b) => common(a, b))))
        if (most < 8) continue
        const below = origin(doc, target, frame.scene.screen, other)
        const name = below && typeof below.node['name'] === 'string' ? `“${below.node['name']}”` : 'something else'
        note('design.overlap', byId.get(id)!, -most, `On ${device.width} × ${device.height} this lies on ${name}. Give one of them another place on such screens.`)
      }
    })
  }

  const contrast = (target: Target, frame: Frame) => {
    const prefix = target.kind === 'component' ? 'odstage/' : ''
    for (const palette of palettes.length > 0 ? palettes : [null]) {
      frame.session.select(palette?.id ?? null, true, [])
      frame.scene.invalidate()
      frame.scene.update(Number.NaN)
      const nodes = frame.scene.nodes()
      const byId = new Map(nodes.map((n) => [n.id, n]))
      nodes.forEach((n, i) => {
        if (!n.shown || !n.id.startsWith(prefix) || (n.type !== 'icon' && n.type !== 'text') || n.width <= 0 || (n.type === 'text' && !n.text)) return
        const x = n.x + n.width / 2
        const y = n.y + n.height / 2
        const behind = isInView(n, x, y, byId, frame) ? background(nodes, i, x, y) : null
        if (!behind) return
        const ratio = contrastOf(blend(behind, n.color, n.opacity), behind)
        const wanted = n.type === 'icon' || n.textSize >= LARGE ? CONTRAST_LARGE : CONTRAST
        // What is meant to be barely visible, such as a pressed state, is not what this is about.
        if (ratio >= wanted - 0.05) return
        const entry = origin(doc, target, frame.scene.screen, n.id.slice(prefix.length))
        if (!entry) return
        const key = `design.contrast ${entry.file} ${entry.id}`
        const old = worst.get(key)
        const message = `The contrast to what is behind it is ${ratio.toFixed(1)} to 1${palette ? ` in the palette ${palette.label}` : ''}. ${wanted} to 1 can be read in sunlight, too.`
        if (!old || ratio < old.measure) worst.set(key, { code: 'design.contrast', entry, measure: ratio, message, devices: [] })
      })
    }
  }

  const seen = new Set<string>()
  for (const page of doc.pages) {
    for (const device of devices) {
      const target: Target = { kind: 'page', id: page.id }
      const frame = look(target, device)
      if (!frame) continue
      if (frame.scene.letterboxed && !letterboxed.includes(device)) letterboxed.push(device)
      // Colours do not depend on the size of the screen, only on its layout.
      if (!seen.has(`${page.id} ${frame.scene.screen}`)) {
        seen.add(`${page.id} ${frame.scene.screen}`)
        contrast(target, frame)
      }
      yield
    }
  }
  // Modules that wait in the list for somebody to put them into a place.
  const main = devices[0]
  for (const name of main ? doc.componentNames : []) {
    if (instancesOf(doc, name) > 0 || doc.json(doc.componentFile(name))?.['kind'] !== 'module') continue
    const target: Target = { kind: 'component', name }
    const frame = look(target, main!)
    if (frame) contrast(target, frame)
    yield
  }

  const out: Problem[] = []
  const menu = menuColors(doc, palettes)
  if (menu) out.push(hint('design.menu', menu))
  if (letterboxed.length > 0) {
    out.push(hint('design.coverage', `On ${letterboxed.map((d) => `${d.width} × ${d.height}`).join(', ')} the theme has black edges, because it has no layout for such a screen.`))
  }
  const order = ['design.outside', 'design.overlap', 'design.cut', 'design.small', 'design.touch', 'design.contrast', 'design.text']
  for (const s of [...worst.values()].sort((a, b) => order.indexOf(a.code) - order.indexOf(b.code) || a.measure - b.measure)) {
    const more = s.devices.length - 1
    const message = more > 0 ? `${s.message} It is similar on ${more === 1 ? 'one other screen' : `${more} other screens`}.` : s.message
    out.push({ severity: 'hint', code: s.code, message, file: s.entry.file, line: 0, offset: -1, node: s.entry.id, ...(s.devices[0] ? { device: s.devices[0].id } : {}) })
  }
  const unused = unusedFiles(doc)
  if (unused.length > 0) {
    const names = unused.slice(0, 4).map((f) => f.slice(f.lastIndexOf('/') + 1))
    out.push(hint('design.unused', `${unused.length === 1 ? 'A file is' : `${unused.length} files are`} not used anywhere (${kilobytes(doc, unused)} kB): ${names.join(', ')}${unused.length > 4 ? ' and others' : ''}.`))
  }
  const size = kilobytes(doc, [...doc.files.keys()])
  if (size * 1024 > LARGE_PACKAGE) out.push(hint('design.size', `The theme is ${(size / 1024).toFixed(1)} MB large. Smaller pictures make it open faster on the head unit.`))
  return out
}

/** What the launcher asks of a theme's colours before its own pages take them over: the same pairs as in `Contrast.kt`. */
const MENU: readonly (readonly [string, string, number])[] = [
  ['ink', 'ground', 4],
  ['dim', 'ground', 2.5],
  ['ink', 'surface', 4],
  ['dim', 'surface', 2.5],
  ['onAccent', 'accent', 3],
]

/** Why the launcher's settings stay black and white with this theme, or null if they take over its colours. */
function menuColors(doc: ThemeDocument, palettes: readonly { id: string; label: string }[]): string | null {
  const names = [...new Set(MENU.flatMap(([a, b]) => [b, a]))]
  const missing = names.filter((n) => getIn(doc.theme, ['tokens', 'color', n]) === undefined)
  const list = (of: readonly string[]) => of.map((n) => `“${n}”`).join(', ').replace(/, ([^,]*)$/, ' and $1')
  const what = 'The menu and the settings of the launcher take over the colours of a theme'
  if (missing.length > 0) return `${what} if it has ones called ${list(names)}. Here ${list(missing)} ${missing.length === 1 ? 'is' : 'are'} missing, so they stay black and white.`
  for (const p of palettes.length > 0 ? palettes : [null]) {
    for (const [front, back, least] of MENU) {
      const [f, b] = [tokenColor(doc, front, p?.id ?? null).value, tokenColor(doc, back, p?.id ?? null).value]
      const where = p ? ` in the palette ${p.label}` : ''
      if ([f, b].some((c) => c.length > 7 && c.slice(7).toUpperCase() !== 'FF')) return `${what} if “${front}” and “${back}” are not transparent${where}. Now they stay black and white.`
      const ratio = contrastOfHex(f, b)
      if (ratio < least) return `${what} if they can be read: “${front}” on “${back}” has a contrast of ${ratio.toFixed(1)} to 1${where}, and ${least} to 1 is needed. Now they stay black and white.`
    }
  }
  return null
}

/** How far two stretches of a line lie on each other. */
const shared = (a: number, as: number, b: number, bs: number) => Math.min(a + as, b + bs) - Math.max(a, b)

const mm = (v: number) => (v < 10 ? v.toFixed(1) : String(Math.round(v)))
const hint = (code: string, message: string): Problem => ({ severity: 'hint', code, message, file: '', line: 0, offset: -1 })
const kilobytes = (doc: ThemeDocument, files: readonly string[]) => Math.ceil(files.reduce((n, f) => n + doc.encoded(f).length, 0) / 1024)

/** How far a node stays away from the edge of the screen; below zero it reaches beyond it. */
const beyond = (n: NodeInfo, s: { width: number; height: number }) => Math.min(n.x, n.y, s.width - n.x - n.width, s.height - n.y - n.height)

/** The node that decides how large [n] is: the whole of a module or part gets its size where it is used. */
function sizedBy(n: NodeInfo, all: ReadonlyMap<string, NodeInfo>): NodeInfo {
  let out = n
  for (let p = all.get(n.parent); p?.type === 'use' && p.width === n.width && p.height === n.height; p = all.get(p.parent)) out = p
  return out
}

/** How far two parts lie on each other. A round gauge is round: its corners are empty. */
function common(a: NodeInfo, b: NodeInfo): number {
  const flat = Math.min(shared(a.x, a.width, b.x, b.width), shared(a.y, a.height, b.y, b.height))
  if (flat <= 0 || (a.type !== 'gauge' && b.type !== 'gauge')) return flat
  if (a.type === 'gauge' && b.type === 'gauge') return Math.min(flat, (radius(a) + radius(b)) - Math.hypot(a.x + a.width / 2 - b.x - b.width / 2, a.y + a.height / 2 - b.y - b.height / 2))
  const [g, o] = a.type === 'gauge' ? [a, b] : [b, a]
  const [cx, cy] = [g.x + g.width / 2, g.y + g.height / 2]
  const near = Math.hypot(cx - Math.min(Math.max(cx, o.x), o.x + o.width), cy - Math.min(Math.max(cy, o.y), o.y + o.height))
  return Math.min(flat, radius(g) - near)
}

const radius = (n: NodeInfo) => Math.min(n.width, n.height) / 2

function inScroll(n: NodeInfo, all: ReadonlyMap<string, NodeInfo>): boolean {
  for (let p = all.get(n.parent); p; p = all.get(p.parent)) if (p.type === 'scroll') return true
  return false
}

/** Whether a point of a node is on the screen: not beyond its edge, and not scrolled away. */
function isInView(n: NodeInfo, x: number, y: number, all: ReadonlyMap<string, NodeInfo>, frame: Frame): boolean {
  if (!contains({ x: 0, y: 0, width: frame.scene.width, height: frame.scene.height }, x, y)) return false
  for (let p = all.get(n.parent); p; p = all.get(p.parent)) if (p.type === 'scroll' && !contains(p, x, y)) return false
  return true
}

/**
 * Pictures, fonts and pages that nothing in the theme refers to. Modules are there for people to choose, and parts for
 * the author to build with.
 */
export function unusedFiles(doc: ThemeDocument): string[] {
  const out: string[] = []
  const families = new Set<Json | undefined>()
  const look = (v: Json) => {
    if (Array.isArray(v)) v.forEach(look)
    else if (isObject(v)) {
      if (typeof v['font'] === 'string') families.add(v['font'])
      Object.values(v).forEach(look)
    }
  }
  for (const c of doc.files.values()) if (isObject(c)) look(c)
  const fonts = new Map<string, Json | undefined>()
  for (const f of (doc.theme['fonts'] as Json[] | undefined) ?? []) if (isObject(f)) fonts.set(String(f['src']), f['family'])
  const pages = new Set(doc.pages.flatMap((p) => pageFiles(doc, p.id)))
  for (const path of doc.files.keys()) {
    if (path.startsWith('assets/fonts/')) {
      if (!fonts.has(path) || !families.has(fonts.get(path))) out.push(path)
    } else if (path.startsWith('assets/')) {
      if (usages(doc, path) === 0) out.push(path)
    } else if (path.startsWith('pages/')) {
      if (!pages.has(path)) out.push(path)
    }
  }
  return out
}

/** Takes out everything nothing refers to, also what only such things referred to. Returns how many files went. */
export function removeUnused(editor: Editor): number {
  let count = 0
  editor.edit('Remove unused files', (d) => {
    for (let gone = unusedFiles(d.doc); gone.length > 0; gone = unusedFiles(d.doc)) {
      for (const f of gone) d.put(f, undefined)
      count += gone.length
      const fonts = d.doc.theme['fonts']
      if (Array.isArray(fonts)) {
        const left = fonts.filter((f) => !gone.includes(String(getIn(f, ['src']))))
        if (left.length < fonts.length) d.set('theme.json', ['fonts'], left)
      }
    }
  })
  return count
}

// ------------------------------------------------------------------------------------------------ colours

type Color = readonly [number, number, number]

const channels = (argb: number): Color => [(argb >>> 16) & 255, (argb >>> 8) & 255, argb & 255]

function blend(under: Color, argb: number, opacity: number): Color {
  const a = ((argb >>> 24) / 255) * opacity
  const c = channels(argb)
  return [0, 1, 2].map((i) => under[i]! * (1 - a) + c[i]! * a) as unknown as Color
}

/** The colour behind a point, or null if a picture or gradient lies there and it is not one colour. */
function background(nodes: readonly NodeInfo[], before: number, x: number, y: number): Color | null {
  let color: Color = [0, 0, 0]
  let known = true
  for (let i = 0; i < before; i++) {
    const n = nodes[i]!
    if (!n.shown || x < n.x || y < n.y || x >= n.x + n.width || y >= n.y + n.height) continue
    if (n.isMixed) known = false
    const alpha = (n.fill >>> 24) * n.opacity
    if (alpha === 0 || n.type === 'text' || n.type === 'icon') continue
    color = blend(color, n.fill, n.opacity)
    if (alpha > 250) known = true
  }
  return known ? color : null
}

function luminance(c: Color): number {
  const [r, g, b] = c.map((v) => {
    const s = v / 255
    return s <= 0.04045 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4
  }) as unknown as Color
  return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/** From 1, the same, to 21, black on white. */
export function contrastOf(a: Color, b: Color): number {
  const x = luminance(a)
  const y = luminance(b)
  return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05)
}

/** The contrast between two colours written as `#RRGGBB`. */
export function contrastOfHex(a: string, b: string): number {
  const read = (s: string): Color => [1, 3, 5].map((i) => Number.parseInt(s.slice(i, i + 2), 16)) as unknown as Color
  return contrastOf(read(a), read(b))
}
