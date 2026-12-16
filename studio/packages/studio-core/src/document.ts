import { formatJson, getIn, isObject, type Json, type JsonObject, type Path } from './json.ts'

/** A file of the theme: a JSON document, or the bytes of anything else (and of JSON that cannot be read). */
export type Content = JsonObject | Uint8Array

/** The bytes a document was read from. An untouched document is written back exactly as it came. */
const written = new WeakMap<JsonObject, Uint8Array>()

export type HolderKind = 'root' | 'children' | 'default' | 'template'

/** Where a node is written. */
export interface NodeEntry {
  id: string
  type: string
  node: JsonObject
  file: string
  path: Path
  parent: string | null
  holder: HolderKind
  index: number
  depth: number
}

export interface PageInfo {
  id: string
  name: string
  src: string
  /** Its place in theme.json. */
  index: number
}

/**
 * A theme as it is being edited: its files. It never changes; every edit gives a new document that shares the
 * untouched files with the old one, which is what makes undo cheap.
 */
export class ThemeDocument {
  private readonly indexes = new Map<string, Map<string, NodeEntry>>()

  constructor(readonly files: ReadonlyMap<string, Content>) {}

  static fromFiles(files: Iterable<readonly [string, Uint8Array]>): ThemeDocument {
    const map = new Map<string, Content>()
    for (const [path, bytes] of files) {
      const json = path.endsWith('.json') ? parse(bytes) : null
      if (json) written.set(json, bytes)
      map.set(path, json ?? bytes)
    }
    return new ThemeDocument(map)
  }

  json(path: string): JsonObject | undefined {
    const c = this.files.get(path)
    return isObject(c) ? c : undefined
  }

  /** The same files with [changes]; undefined removes a file. */
  with(changes: ReadonlyMap<string, Content | undefined>): ThemeDocument {
    const files = new Map(this.files)
    for (const [path, c] of changes) {
      if (c === undefined) files.delete(path)
      else files.set(path, c)
    }
    const out = new ThemeDocument(files)
    for (const [path, index] of this.indexes) if (!changes.has(path)) out.indexes.set(path, index)
    return out
  }

  get manifest(): JsonObject {
    return this.json('manifest.json') ?? {}
  }

  get theme(): JsonObject {
    return this.json('theme.json') ?? {}
  }

  get name(): string {
    const n = this.manifest['name']
    return typeof n === 'string' && n ? n : 'Untitled'
  }

  get pages(): PageInfo[] {
    const list = this.theme['pages']
    if (!Array.isArray(list)) return []
    const out: PageInfo[] = []
    list.forEach((p, index) => {
      if (!isObject(p) || typeof p['id'] !== 'string' || typeof p['src'] !== 'string') return
      const name = p['name'] ?? this.json(p['src'])?.['name']
      out.push({ id: p['id'], src: p['src'], name: typeof name === 'string' ? name : p['id'], index })
    })
    return out
  }

  get start(): string {
    const s = this.theme['start']
    return typeof s === 'string' ? s : (this.pages[0]?.id ?? '')
  }

  /** The pages a swipe goes through. Those with a condition are in it only while that holds. */
  get pager(): { page: string; when: string | null }[] {
    const list = this.theme['pager']
    if (!Array.isArray(list)) return []
    return list.flatMap((p) => {
      if (typeof p === 'string') return [{ page: p, when: null }]
      return isObject(p) && typeof p['page'] === 'string' ? [{ page: p['page'], when: typeof p['when'] === 'string' ? p['when'] : null }] : []
    })
  }

  /** The file of a page for a screen class. */
  pageFile(id: string, screen: string): string | null {
    const i = this.pages.find((p) => p.id === id)
    if (!i) return null
    const own = getIn(this.theme, ['pages', i.index, 'variants', screen])
    return typeof own === 'string' ? own : i.src
  }

  get shellFile(): string | null {
    const s = this.theme['shell']
    return typeof s === 'string' ? s : null
  }

  get componentNames(): string[] {
    const out: string[] = []
    for (const p of this.files.keys()) {
      const m = /^components\/([^/]+)\.json$/.exec(p)
      if (m) out.push(m[1]!)
    }
    return out.sort()
  }

  componentFile(name: string): string {
    return `components/${name}.json`
  }

  get screens(): { id: string; width: number; height: number }[] {
    const list = this.theme['screens']
    if (!Array.isArray(list)) return []
    return list.flatMap((s) => {
      const r = isObject(s) ? s['reference'] : null
      return isObject(s) && typeof s['id'] === 'string' && Array.isArray(r) ? [{ id: s['id'], width: Number(r[0]), height: Number(r[1]) }] : []
    })
  }

  /** Every node written in [file], by id, a node before its children. */
  nodes(file: string): ReadonlyMap<string, NodeEntry> {
    let index = this.indexes.get(file)
    if (!index) {
      index = new Map()
      const doc = this.json(file)
      if (doc) {
        const path = rootPath(file, this.shellFile)
        const root = getIn(doc, path)
        if (isObject(root)) collect(root, file, path, null, 'root', 0, 0, index)
      }
      this.indexes.set(file, index)
    }
    return index
  }

  /** The text or bytes of a file as they go into a package. */
  encoded(path: string): Uint8Array {
    const c = this.files.get(path)
    if (c === undefined) return new Uint8Array()
    return isObject(c) ? (written.get(c) ?? new TextEncoder().encode(formatJson(c) + '\n')) : c
  }
}

/** Where the outermost node of a document is: the shell is a node itself, pages and components hold one. */
export function rootPath(file: string, shell: string | null): Path {
  return file === shell ? [] : ['root']
}

function collect(
  node: JsonObject,
  file: string,
  path: Path,
  parent: string | null,
  holder: HolderKind,
  index: number,
  depth: number,
  out: Map<string, NodeEntry>,
) {
  const id = node['id']
  const type = node['type']
  if (typeof id !== 'string' || typeof type !== 'string') return
  if (!out.has(id)) out.set(id, { id, type, node, file, path, parent, holder, index, depth })
  const children = node['children']
  if (Array.isArray(children)) children.forEach((c, i) => isObject(c) && collect(c, file, [...path, 'children', i], id, 'children', i, depth + 1, out))
  for (const kind of ['default', 'template'] as const) {
    const c = node[kind]
    if (isObject(c)) collect(c, file, [...path, kind], id, kind, 0, depth + 1, out)
  }
}

function parse(bytes: Uint8Array): JsonObject | null {
  try {
    const v = JSON.parse(new TextDecoder().decode(bytes)) as Json
    return isObject(v) ? v : null
  } catch {
    return null
  }
}

/** Calls [visit] for [node] and everything inside it. */
export function eachNode(node: JsonObject, visit: (n: JsonObject) => void) {
  visit(node)
  const children = node['children']
  if (Array.isArray(children)) for (const c of children) if (isObject(c)) eachNode(c, visit)
  for (const kind of ['default', 'template']) {
    const c = node[kind]
    if (isObject(c)) eachNode(c, visit)
  }
}

/** Returns a copy of [node] in which every node got the id that [rename] gives. */
export function renameNodes(node: JsonObject, rename: (id: string) => string): JsonObject {
  const out: JsonObject = { ...node }
  if (typeof out['id'] === 'string') out['id'] = rename(out['id'])
  const children = out['children']
  if (Array.isArray(children)) out['children'] = children.map((c) => (isObject(c) ? renameNodes(c, rename) : c))
  for (const kind of ['default', 'template']) {
    const c = out[kind]
    if (isObject(c)) out[kind] = renameNodes(c, rename)
  }
  return out
}
