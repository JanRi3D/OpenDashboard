import { ThemeDocument, type Content, type NodeEntry } from './document.ts'
import { getIn, isObject, sameJson, setIn, type Json, type JsonObject, type Path } from './json.ts'

/** What is open on the canvas: a page together with the shell around it, or the inside of one component. */
export type Target = { kind: 'page'; id: string } | { kind: 'component'; name: string }

export interface EditorState {
  /** The theme, including a change that is still being dragged. */
  doc: ThemeDocument
  target: Target
  /** The screen class the preview shows. */
  screen: string
  /** Changes to how something looks and where it is apply to this screen class only. */
  only: boolean
  selection: readonly string[]
  /** The container that was entered with a double click; clicks select what is directly in it. */
  scope: string | null
  /** Nodes left out of the canvas while editing. Not part of the theme. */
  hidden: ReadonlySet<string>
  undoLabel: string | null
  redoLabel: string | null
  /** Goes up with every finished change; autosave looks at it. */
  revision: number
}

export interface Change {
  file: string
  before: Content | undefined
  after: Content | undefined
}

/** One step of the history. A change is kept as the files before and after it, which share everything untouched. */
export interface Entry {
  label: string
  changes: Change[]
  before: { target: Target; selection: readonly string[]; scope: string | null }
  after: { target: Target; selection: readonly string[]; scope: string | null }
  merge: string | null
  at: number
}

export interface History {
  past: readonly Entry[]
  future: readonly Entry[]
}

/** Properties that are the same on every screen class; the format lets no variant change them. */
const FOR_ALL = new Set(['id', 'type', 'name', 'locked', 'variants', 'children', 'default', 'template', 'component', 'rules', 'on'])

/** What takes a property's place on one screen when it is taken away only there. */
const NOTHING: JsonObject = { opacity: 1, rotate: 0, scale: 1, translate: [0, 0], fill: '#00000000', stroke: { color: '#00000000', width: 0 }, radius: 0, padding: 0, visibleWhen: 'true' }

/** Collects the changes of one edit. */
export class Draft {
  private readonly changes = new Map<string, Content | undefined>()
  private current: ThemeDocument

  constructor(
    private readonly base: ThemeDocument,
    readonly target: Target,
    readonly screen: string,
    readonly only = false,
  ) {
    this.current = base
  }

  get doc(): ThemeDocument {
    return this.current
  }

  put(file: string, content: Content | undefined) {
    this.changes.set(file, content)
    this.current = this.base.with(this.changes)
  }

  /** Sets the value at [path] in a JSON file; undefined removes it. */
  set(file: string, path: Path, value: Json | undefined) {
    const old = this.current.json(file)
    const next = setIn(old ?? {}, path, value)
    if (next !== old && isObject(next)) this.put(file, next)
  }

  entry(id: string): NodeEntry | null {
    return findEntry(this.current, this.target, this.screen, id)
  }

  /**
   * Sets a property of a node: for the active screen class if that has its own value for it or if changes are meant
   * for this screen only, else for all.
   */
  setNode(id: string, path: Path, value: Json | undefined) {
    const e = this.entry(id)
    const key = path[0]
    if (!e || key === undefined) return
    if (!this.onlyHere(e.file) || FOR_ALL.has(String(key))) {
      this.set(e.file, [...e.path, ...ownPath(e.node, this.screen, path)], value)
      return
    }
    const general = e.node[key]
    const here: Path = [...e.path, 'variants', this.screen, key]
    // A variant replaces a property as a whole, so it starts as a copy of the general one.
    const old = getIn(e.node, ['variants', this.screen, key]) ?? general
    let next = path.length === 1 ? value : setIn(old ?? (typeof path[1] === 'number' ? [] : {}), path.slice(1), value)
    if (next === undefined && general !== undefined) next = NOTHING[String(key)]
    this.set(e.file, here, sameJson(next, general) ? undefined : next)
  }

  /** Whether a change in [file] needs a variant to be for this screen only. A file of the screen's own does not. */
  onlyHere(file: string): boolean {
    return this.only && !belongsTo(this.current, file, this.screen)
  }

  /** Puts a node's whole box, in the variant if the node has a box of its own there. */
  setBox(id: string, box: JsonObject) {
    this.setNode(id, ['box'], Object.keys(box).length > 0 ? box : undefined)
  }

  result(): Change[] {
    const out: Change[] = []
    for (const [file, after] of this.changes) {
      const before = this.base.files.get(file)
      if (before !== after) out.push({ file, before, after })
    }
    return out
  }
}

/** Whether a page file is used by one screen class alone. */
export function belongsTo(doc: ThemeDocument, file: string, screen: string): boolean {
  const list = doc.theme['pages']
  if (!Array.isArray(list)) return false
  let own = false
  for (const p of list) {
    if (!isObject(p)) continue
    if (p['src'] === file) return false
    for (const [s, f] of Object.entries(isObject(p['variants']) ? p['variants'] : {})) {
      if (f !== file) continue
      if (s !== screen) return false
      own = true
    }
  }
  return own
}

/** The files whose nodes are on the canvas, the one being edited first. */
export function targetFiles(doc: ThemeDocument, target: Target, screen: string): string[] {
  if (target.kind === 'component') return [doc.componentFile(target.name)]
  const out: string[] = []
  const page = doc.pageFile(target.id, screen)
  if (page) out.push(page)
  if (doc.shellFile) out.push(doc.shellFile)
  return out
}

export function findEntry(doc: ThemeDocument, target: Target, screen: string, id: string): NodeEntry | null {
  for (const f of targetFiles(doc, target, screen)) {
    const e = doc.nodes(f).get(id)
    if (e) return e
  }
  return null
}

/** Where a property is written: in the variant for the screen class if that names it, else in the node. */
export function ownPath(node: JsonObject, screen: string, path: Path): Path {
  const key = path[0]
  if (key === undefined) return path
  const inVariant = getIn(node, ['variants', screen, key])
  return inVariant === undefined ? path : ['variants', screen, ...path]
}

/** The node as the active screen class sees it. */
export function effectiveNode(node: JsonObject, screen: string): JsonObject {
  const v = getIn(node, ['variants', screen])
  return isObject(v) ? { ...node, ...v } : node
}

const MERGE_MILLIS = 1500
const MAX_HISTORY = 300
/** So many steps are kept with a project, so that they can still be undone after it was closed. */
const KEPT_HISTORY = 60

/**
 * The document being edited, the selection, and the history. It knows nothing about React or the canvas: the
 * interface shows [state] and calls methods, and whoever wants to hear of changes subscribes.
 */
export class Editor {
  private committed: ThemeDocument
  private past: Entry[] = []
  private future: Entry[] = []
  private drag: Draft | null = null
  private readonly listeners = new Set<() => void>()
  private now: EditorState

  constructor(
    doc: ThemeDocument,
    private readonly clock: () => number = () => Date.now(),
    history: History | null = null,
  ) {
    this.committed = doc
    if (history) {
      this.past = [...history.past]
      this.future = [...history.future]
    }
    this.now = {
      doc,
      target: { kind: 'page', id: doc.start },
      screen: doc.screens[0]?.id ?? '',
      only: false,
      selection: [],
      scope: null,
      hidden: new Set(),
      undoLabel: this.past.at(-1)?.label ?? null,
      redoLabel: this.future.at(-1)?.label ?? null,
      revision: 0,
    }
  }

  readonly subscribe = (listener: () => void): (() => void) => {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  readonly getState = (): EditorState => this.now

  get doc(): ThemeDocument {
    return this.now.doc
  }

  private update(part: Partial<EditorState>) {
    this.now = { ...this.now, ...part, undoLabel: this.past.at(-1)?.label ?? null, redoLabel: this.future.at(-1)?.label ?? null }
    for (const l of [...this.listeners]) l()
  }

  // ---------------------------------------------------------------- selection

  entry(id: string): NodeEntry | null {
    return findEntry(this.now.doc, this.now.target, this.now.screen, id)
  }

  get selected(): NodeEntry[] {
    return this.now.selection.flatMap((id) => this.entry(id) ?? [])
  }

  select(ids: readonly string[], scope: string | null = this.now.scope) {
    this.update({ selection: [...new Set(ids)], scope })
  }

  toggleSelected(id: string) {
    const s = this.now.selection
    this.select(s.includes(id) ? s.filter((x) => x !== id) : [...s, id])
  }

  open(target: Target) {
    this.cancelDrag()
    this.update({ target, selection: [], scope: null })
  }

  setScreen(screen: string) {
    if (screen !== this.now.screen) this.update({ screen })
  }

  /** Whether changes are meant for the shown screen class only. */
  setOnly(only: boolean) {
    if (only !== this.now.only) this.update({ only })
  }

  setHidden(ids: readonly string[], on: boolean) {
    const set = new Set(this.now.hidden)
    for (const id of ids) {
      if (on) set.add(id)
      else set.delete(id)
    }
    this.update({ hidden: set })
  }

  // ---------------------------------------------------------------- changes

  /**
   * Carries out one edit and puts it on the history. Edits that follow each other quickly with the same [merge]
   * key become one step, so typing a number is undone as a whole.
   */
  edit(label: string, change: (draft: Draft) => void, options: { merge?: string; select?: readonly string[]; open?: Target } = {}): boolean {
    this.cancelDrag()
    const draft = new Draft(this.committed, this.now.target, this.now.screen, this.now.only)
    change(draft)
    return this.commit(label, draft, options)
  }

  private commit(label: string, draft: Draft, options: { merge?: string; select?: readonly string[]; open?: Target }): boolean {
    const changes = draft.result()
    if (changes.length === 0) {
      if (this.now.doc !== this.committed) this.update({ doc: this.committed })
      return false
    }
    const before = this.view()
    const after = {
      target: options.open ?? this.now.target,
      selection: options.select ?? (options.open ? [] : this.now.selection),
      scope: options.open ? null : this.now.scope,
    }
    const last = this.past.at(-1)
    const at = this.clock()
    this.committed = draft.doc
    if (options.merge && last && last.merge === options.merge && at - last.at < MERGE_MILLIS && this.future.length === 0) {
      for (const c of changes) {
        const old = last.changes.find((x) => x.file === c.file)
        if (old) old.after = c.after
        else last.changes.push(c)
      }
      last.after = after
      last.at = at
    } else {
      this.past.push({ label, changes, before, after, merge: options.merge ?? null, at })
      if (this.past.length > MAX_HISTORY) this.past.shift()
    }
    this.future = []
    this.update({ doc: this.committed, ...after, revision: this.now.revision + 1 })
    return true
  }

  private view() {
    return { target: this.now.target, selection: this.now.selection, scope: this.now.scope }
  }

  /** Shows what [change] would do without putting it on the history. Each call starts from the last finished state. */
  dragTo(change: (draft: Draft) => void) {
    const draft = new Draft(this.committed, this.now.target, this.now.screen, this.now.only)
    change(draft)
    this.drag = draft
    this.update({ doc: draft.doc })
  }

  /** The drag ended: what is shown becomes one step of the history. */
  finishDrag(label: string, select?: readonly string[]): boolean {
    const draft = this.drag
    this.drag = null
    return draft ? this.commit(label, draft, select ? { select } : {}) : false
  }

  cancelDrag() {
    if (!this.drag) return
    this.drag = null
    this.update({ doc: this.committed })
  }

  /** The steps that can be undone, the oldest first, and those that can be done again, the next one first. */
  get steps(): { past: readonly string[]; future: readonly string[] } {
    return { past: this.past.map((e) => e.label), future: this.future.map((e) => e.label).reverse() }
  }

  /** The latest steps, to be stored with the project. */
  get history(): History {
    return { past: this.past.slice(-KEPT_HISTORY), future: this.future.slice(-KEPT_HISTORY) }
  }

  /** Goes to the state after the first [count] steps. */
  goTo(count: number) {
    while (this.past.length > count) this.undo()
    while (this.past.length < count && this.future.length > 0) this.redo()
  }

  undo() {
    this.cancelDrag()
    const e = this.past.pop()
    if (!e) return
    this.future.push(e)
    this.committed = this.committed.with(new Map(e.changes.map((c) => [c.file, c.before])))
    this.update({ doc: this.committed, ...e.before, revision: this.now.revision + 1 })
  }

  redo() {
    this.cancelDrag()
    const e = this.future.pop()
    if (!e) return
    this.past.push(e)
    this.committed = this.committed.with(new Map(e.changes.map((c) => [c.file, c.after])))
    this.update({ doc: this.committed, ...e.after, revision: this.now.revision + 1 })
  }
}
