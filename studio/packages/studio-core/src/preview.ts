import { EngineSession, sampleApps, loadTheme, type EngineScene, type EngineTheme, type NodeInfo, type UseInfo } from 'opendashboard-engine'
import type { Content, NodeEntry, ThemeDocument } from './document.ts'
import { targetFiles, type Target } from './editor.ts'
import type { Rect } from './geometry.ts'
import { formatJson, getIn, isObject, setIn, type Json, type JsonObject } from './json.ts'
import { holdsChildren, neededProps, usualBox, type Measured } from './operations.ts'
import { EngineFiles, problems, type Problem } from './packages.ts'
import { chosenApps, type App } from './personal.ts'
import { nodeAtOffset } from './source.ts'

/** What the preview imitates: a screen, a look, and invented data. */
export interface PreviewSettings {
  width: number
  height: number
  /** The screen class to show; empty for the one that matches the size. */
  screen: string
  /** Null follows the theme's setting for day and night. */
  palette: string | null
  night: boolean
  /** Option id and choice id in turn. */
  choices: readonly string[]
  /** A scenario of the engine, or empty: a device that offers nothing. */
  scenario: string
  /** Values the author set by hand; null is a value the device does not offer. They win over the scenario. */
  values: Readonly<Record<string, number | string | boolean | null>>
  language: string
  clock24: boolean
  miles: boolean
  fahrenheit: boolean
}

/** A node of the document and where the engine put it, in design units. */
export interface PlacedNode extends Measured {
  id: string
  engineId: string
  type: string
  interactive: boolean
}

/** One state of the theme, ready to be drawn. */
export interface Frame {
  theme: EngineTheme
  session: EngineSession
  scene: EngineScene
  /** Nodes the open document holds, by id. */
  placed: ReadonlyMap<string, PlacedNode>
  /** Device pixels per design unit, and where the scene starts on the screen. */
  scale: number
  originX: number
  originY: number
  measure(id: string): Measured | null
}

export interface Checked {
  problems: Problem[]
  use: UseInfo | null
}

/** Pictures the host brings along: covers and app icons of the preview. */
export const HOST_COVER = 1
export const HOST_APPS = 100
export const HOST_PICTURE_SIZE = 192

/**
 * Icons of apps the Studio knows by name only are drawn from their first letter and one of eight colours. Both
 * are in the picture's number, so no table of them is needed.
 */
export const HOST_LETTERS = 10_000
export const LETTER_COLORS = 8

const letterIcon = (a: App): number => {
  let sum = 0
  for (const c of a.package) sum = (sum * 31 + c.codePointAt(0)!) % 9973
  return HOST_LETTERS + (a.label.toUpperCase().codePointAt(0) ?? 63) * LETTER_COLORS + (sum % LETTER_COLORS)
}

const STAGE = 'odstage'

/** The apps of the preview; picture `HOST_APPS + i` is the icon of the one at i. */
export const SAMPLE_APPS: readonly App[] = sampleApps().reduce<App[]>((out, x, i, all) => {
  if (i % 2 === 0) out.push({ label: x, package: all[i + 1]! })
  return out
}, [])

/**
 * The engine's side of the editor: turns the document into something to draw and to measure. It decides nothing
 * about how a theme looks; sizes and places come from the engine that also runs in the launcher.
 */
export class Preview {
  private readonly shown = new EngineFiles()
  private readonly whole = new EngineFiles()
  private contents = new Map<string, Content>()
  private hiddenCache = new WeakMap<JsonObject, { hidden: ReadonlySet<string>; out: JsonObject }>()
  private stage: { doc: ThemeDocument; name: string; contents: Map<string, Content> } | null = null
  /** App places of the theme. Known after [check]; a second preview takes them from the first. */
  places: readonly string[] = []
  /** Apps the author chose for places; all others show an invented one. */
  private chosen: ReadonlyMap<string, App> = new Map()
  private theme: EngineTheme | null = null
  private session: EngineSession | null = null
  private valueKeys = ''
  private drawn: { doc: ThemeDocument; target: Target; hidden: ReadonlySet<string> } | null = null

  /** Builds the frame for [target]. Null if the theme cannot be read or has no such page. */
  frame(doc: ThemeDocument, target: Target, hidden: ReadonlySet<string>, settings: PreviewSettings, seconds: number, time: number): Frame | null {
    const t = this.load(doc, target, hidden)
    if (!t) return null
    // A value that is no longer set by hand has to go back to what it was before.
    const keys = Object.keys(settings.values).sort().join()
    if (keys !== this.valueKeys) this.session = null
    this.valueKeys = keys
    const s = (this.session ??= new EngineSession(t))
    this.chosen = chosenApps(doc)
    this.setUp(s, settings)
    this.tick(s, settings, seconds, time)
    const page = target.kind === 'page' ? target.id : STAGE
    const scene = s.scene(page, settings.screen, settings.width, settings.height, []) ?? null
    if (!scene) return null
    scene.update(Number.NaN)
    return place(doc, target, t, s, scene, settings)
  }

  /** Writes what a device would offer besides the car: the launcher fills the same keys. */
  setUp(s: EngineSession, settings: PreviewSettings) {
    s.setFormats(settings.clock24, settings.miles, settings.fahrenheit, settings.language)
    s.select(settings.palette, settings.night, settings.choices.slice())
    if (settings.scenario) s.setImage('media.albumArt', HOST_COVER, HOST_PICTURE_SIZE, HOST_PICTURE_SIZE)
    else s.setMissing('media.albumArt')
    s.setNumber('system.battery.level', 0.8, 0)
    s.setNumber('system.volume', 0.5, 0)
    s.setBoolean('system.wifi.connected', true)
    s.setNumber('system.wifi.level', 0.75, 0)
    s.setText('system.wifi.name', 'Garage')
    s.setBoolean('system.mobile.connected', true)
    s.setBoolean('system.bluetooth.enabled', true)
    s.setBoolean('system.bluetooth.connected', true)
    s.setBoolean('nav.canGoBack', false)
    const labels = SAMPLE_APPS.map((a) => a.label)
    const packages = SAMPLE_APPS.map((a) => a.package)
    s.setApps('apps.all', labels, packages, HOST_APPS, HOST_PICTURE_SIZE)
    s.setApps('apps.favorites', labels.slice(0, 6), packages.slice(0, 6), HOST_APPS, HOST_PICTURE_SIZE)
    this.places.forEach((name, i) => {
      const n = i % labels.length
      const own = this.chosen.get(name)
      if (own) s.setPlace(name, own.label, own.package, letterIcon(own), HOST_PICTURE_SIZE)
      else s.setPlace(name, labels[n]!, packages[n]!, HOST_APPS + n, HOST_PICTURE_SIZE)
    })
  }

  /** Writes the invented values of one moment. */
  tick(s: EngineSession, settings: PreviewSettings, seconds: number, time: number) {
    s.sample(settings.scenario, seconds)
    s.setTime(time)
    for (const [key, v] of Object.entries(settings.values)) {
      if (v === null) s.setMissing(key)
      else if (typeof v === 'number') s.setValue(key, v)
      else if (typeof v === 'boolean') s.setBoolean(key, v)
      else s.setText(key, v)
    }
  }

  /** Builds every page for every screen and reports what is wrong with the theme. */
  check(doc: ThemeDocument): Checked {
    this.whole.sync(doc.files, (path) => doc.encoded(path))
    const r = loadTheme(this.whole.files, true)
    const use = r.use ?? null
    if (use && use.appSlots.join() !== this.places.join()) {
      this.places = use.appSlots.slice()
      this.session = null
    }
    const found = problems(r.findings)
    if (use && !use.reachesApps) found.push(general('theme.apps', 'From its start page the list of apps cannot be reached. The launcher does not accept the theme like this.'))
    if (use && !use.reachesSettings) found.push(general('theme.settings', 'From its start page the launcher’s settings cannot be reached. The launcher does not accept the theme like this.'))
    return { problems: found, use }
  }

  private load(doc: ThemeDocument, target: Target, hidden: ReadonlySet<string>): EngineTheme | null {
    const d = this.drawn
    const sameTarget = d && (target.kind === 'page' ? d.target.kind === 'page' : d.target.kind === 'component' && d.target.name === target.name)
    if (d && d.doc === doc && sameTarget && d.hidden === hidden) return this.theme
    const contents = new Map<string, Content>()
    const base = target.kind === 'component' ? this.staged(doc, target.name) : doc.files
    for (const [path, c] of base) contents.set(path, isObject(c) ? this.withoutHidden(c, path, doc, hidden) : c)
    this.shown.sync(contents, (path, c) => (doc.files.get(path) === c ? doc.encoded(path) : encode(c)))
    this.contents = contents
    this.theme = loadTheme(this.shown.files, false).theme ?? null
    this.session = null
    this.drawn = { doc, target, hidden }
    return this.theme
  }

  /** Files of a theme that shows nothing but one component in the middle of the screen. */
  private staged(doc: ThemeDocument, name: string): ReadonlyMap<string, Content> {
    if (this.stage && this.stage.doc === doc && this.stage.name === name) return this.stage.contents
    const def = doc.json(doc.componentFile(name)) ?? {}
    const props = neededProps(doc, name, this.places[0] ?? 'place')
    const box: JsonObject = { centerX: 0, centerY: 0, ...(def['kind'] === 'module' ? usualBox(doc, name) : {}) }
    const use: JsonObject = { type: 'use', id: STAGE, component: name, box }
    if (Object.keys(props).length > 0) use['props'] = props
    const ground = getIn(doc.theme, ['tokens', 'color', 'ground']) === undefined ? '#000000' : '$color.ground'
    const page: JsonObject = { id: STAGE, root: { type: 'frame', id: `${STAGE}.root`, fill: ground, children: [use] } }
    const theme: JsonObject = { ...doc.theme, pages: [{ id: STAGE, src: `pages/${STAGE}.json` }], start: STAGE }
    delete theme['shell']
    const contents = new Map(doc.files)
    // A module file is not a whole theme. To be drawn it needs what one has.
    theme['screens'] ??= [{ id: 'any', when: 'aspect > 0', reference: [1280, 720] }]
    if (doc.manifest['kind'] !== 'theme') contents.set('manifest.json', { ...doc.manifest, kind: 'theme' })
    for (const p of doc.files.keys()) if (p.startsWith('pages/') || p === doc.shellFile) contents.delete(p)
    contents.set('theme.json', theme)
    contents.set(`pages/${STAGE}.json`, page)
    this.stage = { doc, name, contents }
    return contents
  }

  private withoutHidden(c: JsonObject, path: string, doc: ThemeDocument, hidden: ReadonlySet<string>): JsonObject {
    if (hidden.size === 0 || doc.files.get(path) !== c) return c
    const index = doc.nodes(path)
    const here = [...hidden].flatMap((id) => index.get(id) ?? [])
    if (here.length === 0) return c
    const old = this.hiddenCache.get(c)
    if (old && old.hidden === hidden) return old.out
    let out: Json = c
    for (const e of here) out = setIn(out, [...e.path, 'visibleWhen'], 'false')
    this.hiddenCache.set(c, { hidden, out: out as JsonObject })
    return out as JsonObject
  }

  /** The text the engine was given, for places named in its findings. */
  text(path: string): string {
    const c = this.contents.get(path)
    return c ? new TextDecoder().decode(encode(c)) : ''
  }
}

const encode = (c: Content) => (isObject(c) ? new TextEncoder().encode(formatJson(c) + '\n') : c)

const general = (code: string, message: string): Problem => ({ severity: 'error', code, message, file: '', line: 0, offset: -1 })

// ------------------------------------------------------------------------------------------------ from engine nodes to the document

/**
 * The node of the open document an engine node belongs to: itself, the instance of a component it is part of,
 * or the template of a list it is a copy of.
 */
export function documentId(engineId: string, find: (id: string) => NodeEntry | null | undefined): string | null {
  let id = engineId
  for (;;) {
    if (find(id)) return id
    const cut = id.indexOf('/')
    if (cut < 0) return null
    const owner = find(id.slice(0, cut))
    if (!owner) return null
    const copy = /^\d+\/(.+)$/.exec(id.slice(cut + 1))
    if ((owner.type !== 'repeat' && owner.type !== 'scroll') || !copy) return owner.id
    id = copy[1]!
  }
}

function place(doc: ThemeDocument, target: Target, theme: EngineTheme, session: EngineSession, scene: EngineScene, settings: PreviewSettings): Frame {
  const files = targetFiles(doc, target, scene.screen)
  const find = (id: string) => {
    for (const f of files) {
      const e = doc.nodes(f).get(id)
      if (e) return e
    }
    return null
  }
  const prefix = target.kind === 'component' ? `${STAGE}/` : ''
  const placed = new Map<string, PlacedNode>()
  for (const n of scene.nodes()) {
    if (prefix && !n.id.startsWith(prefix)) continue
    const own = n.id.slice(prefix.length)
    const id = documentId(own, find)
    // Parts of an instance are not nodes of this document, and of a list's copies the first one stands for all.
    if (id === null || placed.has(id) || !(own === id || own.endsWith(`/${id}`))) continue
    placed.set(id, measured(n, id))
  }
  return {
    theme,
    session,
    scene,
    placed,
    scale: scene.scale,
    originX: (settings.width - scene.width * scene.scale) / 2,
    originY: (settings.height - scene.height * scene.scale) / 2,
    measure: (id) => placed.get(id) ?? null,
  }
}

function measured(n: NodeInfo, id: string): PlacedNode {
  return {
    id,
    engineId: n.id,
    type: n.type,
    x: n.x,
    y: n.y,
    width: n.width,
    height: n.height,
    shown: n.shown,
    interactive: n.interactive,
    layout: n.layout,
    inner: { x: n.innerX, y: n.innerY, width: n.innerWidth, height: n.innerHeight },
  }
}

/** The nodes of the document at a point, from the outermost inwards, without the outermost of each file and without locked ones. */
export function chainAt(doc: ThemeDocument, target: Target, frame: Frame, x: number, y: number): string[] {
  const files = targetFiles(doc, target, frame.scene.screen)
  let best: string[] = []
  // The page lies on the shell: what is found in the page comes first.
  for (const f of files) {
    for (const e of doc.nodes(f).values()) {
      const p = frame.placed.get(e.id)
      if (!p || !p.shown || !contains(p, x, y) || e.holder === 'root' || e.type === 'pageHost') continue
      const chain = ancestors(doc, f, e)
      if (chain.some((id) => !frame.placed.get(id)?.shown || doc.nodes(f).get(id)?.node['locked'] === true)) continue
      if (!visibleAt(doc, f, e, frame, x, y)) continue
      best = chain
    }
    if (best.length > 0) return best
  }
  return best
}

/**
 * The container under a point that something dragged there would go into: the one on top, in the same file, and not
 * part of what is being dragged. Where there is none it is the page itself.
 */
export function containerAt(doc: ThemeDocument, file: string, frame: Frame, x: number, y: number, dragged: ReadonlySet<string>): string | null {
  let best: string | null = null
  for (const e of doc.nodes(file).values()) {
    if (e.holder === 'root') {
      best = holdsChildren(e) ? e.id : null
      continue
    }
    const p = frame.placed.get(e.id)
    if (!p?.shown || !contains(p, x, y) || !holdsChildren(e)) continue
    const chain = ancestors(doc, file, e)
    if (chain.some((id) => dragged.has(id) || doc.nodes(file).get(id)?.node['locked'] === true)) continue
    if (visibleAt(doc, file, e, frame, x, y)) best = e.id
  }
  return best
}

/** Whether nothing around the node cuts it off at this point. */
function visibleAt(doc: ThemeDocument, file: string, e: NodeEntry, frame: Frame, x: number, y: number): boolean {
  for (let p = e.parent; p; p = doc.nodes(file).get(p)?.parent ?? null) {
    const o = doc.nodes(file).get(p)!
    if ((o.node['clip'] === true || o.type === 'scroll') && !contains(frame.placed.get(p) ?? EMPTY, x, y)) return false
  }
  return true
}

const EMPTY: Rect = { x: 0, y: 0, width: 0, height: 0 }

export function contains(r: Rect, x: number, y: number): boolean {
  return x >= r.x && x < r.x + r.width && y >= r.y && y < r.y + r.height
}

function ancestors(doc: ThemeDocument, file: string, e: NodeEntry): string[] {
  const out = [e.id]
  let p = e.parent
  while (p) {
    const o = doc.nodes(file).get(p)
    if (!o || o.holder === 'root') break
    out.unshift(p)
    p = o.parent
  }
  return out
}

/** What a click selects: what lies directly in the entered container, or the outermost node. */
export function pick(chain: readonly string[], scope: string | null): string | null {
  if (scope) {
    const i = chain.indexOf(scope)
    if (i >= 0) return chain[i + 1] ?? scope
  }
  return chain[0] ?? null
}

/** The node a problem is about, and what to open to see it. */
export function locate(doc: ThemeDocument, p: Problem): { target: Target; node: string | null; screen?: string } | null {
  if (!p.file) return null
  const node = p.node ?? nodeAtOffset(new TextDecoder().decode(doc.encoded(p.file)), p.offset)
  const component = /^components\/([^/]+)\.json$/.exec(p.file)
  if (component) return { target: { kind: 'component', name: component[1]! }, node }
  const page = doc.pages.find((x) => x.src === p.file)
  if (page) return { target: { kind: 'page', id: page.id }, node }
  for (const x of doc.pages) {
    for (const s of doc.screens) if (doc.pageFile(x.id, s.id) === p.file) return { target: { kind: 'page', id: x.id }, node, screen: s.id }
  }
  if (p.file === doc.shellFile) return { target: { kind: 'page', id: doc.start }, node }
  return null
}
