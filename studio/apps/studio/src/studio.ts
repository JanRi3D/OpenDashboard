import { CanvasPainter } from '@opendashboard/painter-canvas'
import {
  DEVICES,
  Editor,
  Preview,
  ThemeDocument,
  chosenApps,
  copyNodes,
  designChecks,
  exportPackage,
  importPackage,
  isObject,
  isPack,
  locate,
  modulePack,
  pasteNodes,
  readClipboard,
  withoutPersonal,
  type App,
  type Checked,
  type Device,
  type EditorState,
  type Frame,
  type History,
  type Json,
  type JsonObject,
  type Measured,
  type PreviewSettings,
  type Problem,
  type Target,
} from '@opendashboard/studio-core'
import { useSyncExternalStore } from 'react'
import { Pictures } from './pictures.ts'
import { deleteProject, listProjects, readProject, writeProject, type ProjectInfo } from './storage.ts'

export type LeftTab = 'modules' | 'elements' | 'layers' | 'pages' | 'assets'

/** Where the preview lies on the canvas: CSS pixels per device pixel, and its top left corner. */
export interface View {
  zoom: number
  x: number
  y: number
}

/** A device that was measured by the launcher: its screen, which data it offers, and its apps. */
export interface KnownDevice extends Device {
  data?: ReadonlySet<string>
  apps?: readonly App[]
}

/** A question or a form in front of everything else. */
export type Dialog =
  /** What has to be decided before the theme is written to a file. */
  | { kind: 'errors' }
  | { kind: 'apps' }
  | { kind: 'saveModule' }
  | { kind: 'newModule' }
  | { kind: 'exportModules' }
  | { kind: 'newPage' }
  /** Which modules of another file to take over. */
  | { kind: 'bring'; from: ThemeDocument; file: string }

export interface StudioState {
  project: { id: string; name: string } | null
  projects: readonly ProjectInfo[]
  editor: EditorState | null
  frame: Frame | null
  checked: Checked
  settings: PreviewSettings
  device: string
  devices: readonly KnownDevice[]
  mode: 'edit' | 'try' | 'compare'
  left: LeftTab
  view: View
  /** Goes up when fonts or images became available. */
  pictures: number
  saved: boolean
  problemsOpen: boolean
  /** What would make the theme hard to use in a car. Found a while after the last change; null while looking. */
  hints: readonly Problem[] | null
  dialog: Dialog | null
  message: { text: string; error: boolean; id: number } | null
  busy: boolean
}

const LAST_PROJECT = 'opendashboard-studio.last'
const LAST_DEVICE = 'opendashboard-studio.device'
const NOTHING: Checked = { problems: [], use: null }

/** Local wall-clock time, the way the engine wants it. */
export const localNow = (d = new Date()) => d.getTime() - d.getTimezoneOffset() * 60_000

/**
 * Everything the interface shows, and what can be done with it. The document itself is the [Editor]'s; this
 * adds the preview, the project in the browser's storage, and the state of the panels.
 */
export class Studio {
  editor: Editor | null = null
  readonly preview = new Preview()
  readonly pictures = new Pictures(() => this.set({ pictures: this.state.pictures + 1 }))
  private state: StudioState = {
    project: null,
    projects: [],
    editor: null,
    frame: null,
    checked: NOTHING,
    settings: {
      width: 1920,
      height: 720,
      screen: '',
      palette: null,
      night: true,
      choices: [],
      scenario: 'city',
      values: {},
      language: 'en',
      clock24: true,
      miles: false,
      fahrenheit: false,
    },
    device: '1920x720',
    devices: DEVICES,
    mode: 'edit',
    left: 'modules',
    view: { zoom: 0, x: 0, y: 0 },
    pictures: 0,
    saved: true,
    problemsOpen: false,
    hints: null,
    dialog: null,
    message: null,
    busy: true,
  }
  private readonly listeners = new Set<() => void>()
  private unsubscribe: (() => void) | null = null
  private checkTimer = 0
  private looking = 0
  private hintTimer = 0
  private saveTimer = 0
  private messageTimer = 0
  private savedRevision = 0
  private painterFor: { theme: Frame['theme']; painter: CanvasPainter } | null = null

  readonly subscribe = (f: () => void) => {
    this.listeners.add(f)
    return () => this.listeners.delete(f)
  }
  readonly getState = () => this.state

  set(part: Partial<StudioState>) {
    this.state = { ...this.state, ...part }
    for (const f of [...this.listeners]) f()
  }

  say(text: string, error = false) {
    clearTimeout(this.messageTimer)
    this.set({ message: { text, error, id: Date.now() } })
    this.messageTimer = window.setTimeout(() => this.set({ message: null }), error ? 9000 : 3500)
  }

  // ---------------------------------------------------------------- projects

  async begin() {
    try {
      const last = localStorage.getItem(LAST_PROJECT)
      const device = readDevice(localStorage.getItem(LAST_DEVICE) ?? '')
      if (device) this.set({ devices: [device, ...this.state.devices] })
      await this.refreshProjects()
      if (last) await this.openProject(last)
    } catch {
      this.say('This browser does not let the Studio store projects. Export your theme before you close the page.', true)
    }
    this.set({ busy: false })
    window.addEventListener('pagehide', () => void this.save())
    document.addEventListener('visibilitychange', () => document.hidden && void this.save())
  }

  async refreshProjects() {
    this.set({ projects: await listProjects() })
  }

  async openProject(id: string) {
    const p = await readProject(id)
    if (p) this.show(p.id, ThemeDocument.fromFiles(p.files), p.history)
  }

  private show(id: string, doc: ThemeDocument, history: History | null = null) {
    this.unsubscribe?.()
    const editor = new Editor(doc, undefined, history)
    this.editor = editor
    this.savedRevision = 0
    this.painterFor = null
    const palette = this.state.settings.palette
    const known = isObject(doc.theme['palettes']) && palette !== null && palette in doc.theme['palettes']
    localStorage.setItem(LAST_PROJECT, id)
    this.state = { ...this.state, project: { id, name: doc.name }, mode: 'edit', view: { zoom: 0, x: 0, y: 0 }, saved: true, settings: { ...this.state.settings, palette: known ? palette : null, choices: [], values: {} } }
    this.check()
    this.unsubscribe = editor.subscribe(() => this.documentChanged())
    this.documentChanged()
  }

  /** Starts a project. A copy of a template is a theme of its own, so it gets an id of its own. */
  async create(doc: ThemeDocument, name: string | null) {
    let d = doc
    if (name !== null) {
      const { files: _, description: __, authors: ___, ...rest } = doc.manifest
      const slug = name.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').replace(/^\d/, 'theme-$&') || 'theme'
      const manifest: JsonObject = { ...(rest as JsonObject), id: `studio.${slug}-${Math.random().toString(36).slice(2, 8)}`, name, version: '1.0.0' }
      d = doc.with(new Map([['manifest.json', manifest]]))
    }
    const id = crypto.randomUUID()
    this.show(id, d)
    await this.save(true)
  }

  async openFile(file: File) {
    const bytes = new Uint8Array(await file.arrayBuffer())
    if (/\.(oddevice|json)$/i.test(file.name)) return this.openDevice(new TextDecoder().decode(bytes))
    const { doc, problems } = importPackage(bytes)
    const reason = problems.find((p) => p.severity === 'error')?.message
    if (!doc) return this.say(`${file.name} cannot be opened: ${reason ?? 'it is not a theme'}`, true)
    if (isPack(doc)) {
      if (this.editor) this.set({ dialog: { kind: 'bring', from: doc, file: file.name } })
      else this.say(`${file.name} holds modules, not a whole theme. Open a theme first, then add them to it.`, true)
      return
    }
    await this.create(doc, null)
    if (reason) this.say(`${file.name} was opened, but not everything in it is in order: ${reason}`, true)
  }

  /** Offers the modules of another theme or of a file with modules. */
  async bringFrom(file: File) {
    const { doc, problems } = importPackage(new Uint8Array(await file.arrayBuffer()))
    if (doc) this.set({ dialog: { kind: 'bring', from: doc, file: file.name } })
    else this.say(`${file.name} cannot be opened: ${problems[0]?.message ?? 'it holds no modules'}`, true)
  }

  /** A description of a real device, saved by the launcher under Diagnostics. It stays in this browser. */
  private openDevice(text: string) {
    const device = readDevice(text)
    if (!device) return this.say('This is not a device description from OpenDashboard', true)
    this.set({ devices: [device, ...this.state.devices.filter((d) => d.id !== device.id)] })
    this.setDevice(device.id)
    try {
      localStorage.setItem(LAST_DEVICE, text)
    } catch {
      // Not stored: the file has to be opened again next time.
    }
    this.say(`The preview now has the screen of ${device.label.replace(/,[^,]*$/, '')}${device.apps?.length ? ', and you can choose from its apps' : ''}`)
  }

  /** The apps of the device that is shown, or of another one that is known. */
  get apps(): readonly App[] {
    const { devices, device } = this.state
    return devices.find((d) => d.id === device && d.apps)?.apps ?? devices.find((d) => d.apps)?.apps ?? []
  }

  async remove(id: string) {
    await deleteProject(id)
    if (this.state.project?.id === id) this.close()
    if (localStorage.getItem(LAST_PROJECT) === id) localStorage.removeItem(LAST_PROJECT)
    await this.refreshProjects()
  }

  /** Back to the list of projects. */
  async leave() {
    await this.save()
    this.close()
    localStorage.removeItem(LAST_PROJECT)
    await this.refreshProjects()
  }

  private close() {
    this.unsubscribe?.()
    this.unsubscribe = null
    // What was still to be done for this project has nobody left to do it for.
    clearTimeout(this.checkTimer)
    clearTimeout(this.saveTimer)
    this.editor = null
    this.looking++
    this.set({ project: null, editor: null, frame: null, checked: NOTHING, hints: null, dialog: null, mode: 'edit', problemsOpen: false })
  }

  private async save(always = false) {
    clearTimeout(this.saveTimer)
    const { project, editor } = this.state
    if (!project || !editor || (!always && editor.revision === this.savedRevision)) return
    const revision = editor.revision
    const doc = this.editor!.doc
    try {
      await writeProject({ id: project.id, name: doc.name, changed: Date.now(), files: [...doc.files.keys()].map((p) => [p, doc.encoded(p)]), history: this.editor!.history })
      if (this.state.project?.id !== project.id) return
      this.savedRevision = revision
      this.set({ saved: this.state.editor?.revision === revision })
    } catch {
      this.say('The project could not be stored in this browser. Export the theme so that nothing is lost.', true)
    }
  }

  // ---------------------------------------------------------------- the preview

  private documentChanged() {
    const e = this.editor!.getState()
    const before = this.state.editor
    const changed = e.revision !== (before?.revision ?? 0)
    const saved = e.revision === this.savedRevision
    this.state = { ...this.state, editor: e, saved, project: { id: this.state.project!.id, name: e.doc.name } }
    if (!before || before.doc !== e.doc || before.target !== e.target || before.hidden !== e.hidden || before.screen !== e.screen) this.build()
    if (changed) {
      clearTimeout(this.checkTimer)
      this.checkTimer = window.setTimeout(() => {
        this.check()
        this.build()
        this.set({})
      }, 250)
      if (!saved) {
        clearTimeout(this.saveTimer)
        this.saveTimer = window.setTimeout(() => void this.save(), 800)
      }
    }
    this.set({})
  }

  private check() {
    this.state = { ...this.state, checked: this.preview.check(this.editor!.doc) }
    this.lookForHints()
  }

  /** Every page on every screen takes a while to look at, so it is done in small steps while nothing else is. */
  private lookForHints() {
    const run = ++this.looking
    clearTimeout(this.hintTimer)
    const { checked, devices } = this.state
    this.state = { ...this.state, hints: null }
    if (checked.problems.some((p) => p.severity === 'error')) return
    const steps = designChecks(this.editor!.doc, this.preview.places, devices)
    const go = () => {
      if (run !== this.looking) return
      const r = steps.next()
      if (r.done) this.set({ hints: r.value })
      else whenIdle(go)
    }
    this.hintTimer = window.setTimeout(() => whenIdle(go), 600)
  }

  private build() {
    const e = this.editor!.getState()
    const frame = this.preview.frame(e.doc, e.target, e.hidden, this.state.settings, 3, localNow())
    this.state = { ...this.state, editor: e, frame }
    // A page can look different for each screen class; edits go to the one that is shown.
    if (frame && frame.scene.screen !== e.screen) this.editor!.setScreen(frame.scene.screen)
  }

  setSettings(part: Partial<PreviewSettings>) {
    this.state = { ...this.state, settings: { ...this.state.settings, ...part } }
    if (this.editor) this.build()
    this.set({})
  }

  setDevice(id: string) {
    const d = this.state.devices.find((x) => x.id === id)
    if (!d) return
    this.state = { ...this.state, device: id, view: { zoom: 0, x: 0, y: 0 } }
    this.setSettings({ width: d.width, height: d.height })
  }

  addDevice(width: number, height: number, inches: number) {
    const id = `${width}x${height}`
    if (!this.state.devices.some((d) => d.id === id)) this.set({ devices: [...this.state.devices, { id, label: `${width} × ${height}`, width, height, inches }] })
    this.setDevice(id)
    if (this.editor) this.lookForHints()
  }

  painter(frame: Frame): CanvasPainter {
    if (this.painterFor?.theme !== frame.theme) this.painterFor = { theme: frame.theme, painter: new CanvasPainter(this.pictures.sources(frame.theme, this.editor!.doc)) }
    return this.painterFor.painter
  }

  readonly measure = (id: string): Measured | null => this.state.frame?.measure(id) ?? null

  // ---------------------------------------------------------------- what the interface asks for

  /** What was selected on the page a module was opened from. */
  private cameFrom: { target: Target; selection: readonly string[]; scope: string | null } | null = null

  open(target: Target) {
    const s = this.editor?.getState()
    if (target.kind === 'component' && s?.target.kind === 'page') this.cameFrom = { target: s.target, selection: s.selection, scope: s.scope }
    this.editor?.open(target)
  }

  /** From a module back to the page it was opened from, with the same thing selected. */
  back() {
    const e = this.editor
    if (!e) return
    const from = this.cameFrom
    const there = from?.target.kind === 'page' && e.doc.pages.some((p) => p.id === (from.target as { id: string }).id) ? from : null
    e.open(there?.target ?? { kind: 'page', id: e.doc.start })
    const ids = there?.selection.filter((id) => e.entry(id)) ?? []
    if (ids.length > 0) e.select(ids, there!.scope)
  }

  showProblem(p: Problem) {
    const e = this.editor
    const at = e ? locate(e.doc, p) : null
    if (!e || !at) return
    e.open(at.target)
    if (at.screen && this.state.frame?.scene.screen !== at.screen) {
      const d = this.state.devices.find((x) => this.state.frame?.theme.screenFor(x.width, x.height) === at.screen)
      if (d) this.setDevice(d.id)
    }
    if (p.device) this.setDevice(p.device)
    if (at.node) e.select([at.node])
    this.set({ mode: 'edit' })
  }

  /**
   * Writes the theme to a file. Asks before it writes one the launcher would refuse, and whether the author's own
   * choice of apps goes along.
   */
  export({ anyway = false, apps }: { anyway?: boolean; apps?: boolean } = {}) {
    if (!this.editor) return
    this.check()
    if (!anyway && this.state.checked.problems.some((p) => p.severity === 'error')) return this.set({ dialog: { kind: 'errors' } })
    if (apps === undefined && chosenApps(this.editor.doc).size > 0) return this.set({ dialog: { kind: 'apps' } })
    const doc = apps ? this.editor.doc : withoutPersonal(this.editor.doc)
    const { bytes, refused } = exportPackage(doc)
    if (refused.length > 0) return this.say(`The theme cannot be exported: ${refused[0]}`, true)
    const name = download(bytes, doc.name || 'theme', '.odtheme')
    this.set({ dialog: null })
    this.say(`${name} was saved. Copy it to the head unit and open it there with OpenDashboard.`)
  }

  /** Writes modules to a file of their own, with everything they need, for other themes. */
  exportModules(components: readonly string[], name: string) {
    if (!this.editor) return
    const { bytes, refused } = exportPackage(modulePack(this.editor.doc, components, name))
    if (refused.length > 0) return this.say(`The modules cannot be exported: ${refused[0]}`, true)
    const file = download(bytes, name, '.odmodule')
    this.set({ dialog: null })
    this.say(`${file} was saved. Another theme takes it over in its list of modules.`)
  }

  copy(): string | null {
    const e = this.editor
    return e ? copyNodes(e, e.getState().selection) : null
  }

  paste(text: string): boolean {
    const e = this.editor
    const nodes = e ? readClipboard(text) : null
    if (!e || !nodes) return false
    const parent = this.insertionParent()
    if (!parent) return false
    const root = new Set([...(this.state.frame?.placed.keys() ?? [])])
    if (!pasteNodes(e, nodes, parent, nodes.some((n) => root.has(String(n['id']))) ? 16 : 0)) this.say('A module cannot contain itself.', true)
    return true
  }

  /** The container new things go into: the selected one, the one that was entered, or the page. */
  insertionParent(): string | null {
    const e = this.editor
    if (!e) return null
    const s = e.getState()
    const holds = (id: string | null | undefined) => {
      const x = id ? e.entry(id) : null
      return x && (x.type === 'frame' || x.type === 'scroll') ? x.id : null
    }
    const selected = s.selection.length === 1 ? e.entry(s.selection[0]!) : null
    if (selected && selected.holder !== 'root') {
      const parent = holds(selected.parent)
      if (parent) return parent
    }
    return holds(s.scope) ?? this.rootId()
  }

  rootId(): string | null {
    const e = this.editor
    if (!e) return null
    const s = e.getState()
    const file = s.target.kind === 'component' ? e.doc.componentFile(s.target.name) : e.doc.pageFile(s.target.id, s.screen)
    return file ? ([...e.doc.nodes(file).keys()][0] ?? null) : null
  }
}

/** Gives a file to the browser to save. Returns the name it has. */
function download(bytes: Uint8Array, name: string, end: string): string {
  const a = document.createElement('a')
  a.href = URL.createObjectURL(new Blob([bytes.slice()], { type: 'application/octet-stream' }))
  a.download = `${name.replace(/[\\/:*?"<>|]+/g, '-').trim() || 'theme'}${end}`
  a.click()
  setTimeout(() => URL.revokeObjectURL(a.href), 10_000)
  return a.download
}

const whenIdle = (f: () => void) => {
  if ('requestIdleCallback' in window) window.requestIdleCallback(f, { timeout: 400 })
  else setTimeout(f, 16)
}

function readDevice(text: string): KnownDevice | null {
  let v: Json
  try {
    v = JSON.parse(text) as Json
  } catch {
    return null
  }
  const screen = isObject(v) ? v['screen'] : null
  if (!isObject(v) || v['kind'] !== 'device' || !isObject(screen)) return null
  const width = Number(screen['width'])
  const height = Number(screen['height'])
  if (!(width >= 200 && width <= 8000 && height >= 200 && height <= 8000)) return null
  const name = typeof v['name'] === 'string' && v['name'] ? v['name'] : 'My device'
  const apps = Array.isArray(v['apps']) ? v['apps'].flatMap((a) => (isObject(a) && typeof a['package'] === 'string' && typeof a['label'] === 'string' ? [{ label: a['label'], package: a['package'] }] : [])) : []
  return {
    id: `device:${name}`,
    label: `${name}, ${width} × ${height}`,
    width,
    height,
    inches: inchesOf(width, height, Number(screen['dpi'])),
    data: new Set(isObject(v['data']) ? Object.keys(v['data']) : []),
    ...(apps.length > 0 ? { apps } : {}),
  }
}

/** What a device says about its density is rounded, and sometimes invented. Outside of what head units have it is not believed. */
function inchesOf(width: number, height: number, dpi: number): number {
  const inches = Math.hypot(width, height) / dpi
  return inches >= 5 && inches <= 18 ? inches : 10
}

export const studio = new Studio()

export function useStudio(): StudioState {
  return useSyncExternalStore(studio.subscribe, studio.getState)
}
