import type { History } from '@opendashboard/studio-core'

/** Projects in the browser's own database. They stay on this computer; a theme leaves it only as an exported file. */

export interface ProjectInfo {
  id: string
  name: string
  /** Milliseconds since 1970. */
  changed: number
}

export interface Project extends ProjectInfo {
  files: [string, Uint8Array][]
  /** The latest steps, so that they can still be undone after the project was closed. */
  history?: History
}

const DATABASE = 'opendashboard-studio'
const STORE = 'projects'

let opened: Promise<IDBDatabase> | null = null

function database(): Promise<IDBDatabase> {
  opened ??= new Promise((resolve, reject) => {
    const r = indexedDB.open(DATABASE, 1)
    r.onupgradeneeded = () => r.result.createObjectStore(STORE, { keyPath: 'id' })
    r.onsuccess = () => resolve(r.result)
    r.onerror = () => {
      opened = null
      reject(r.error)
    }
  })
  return opened
}

async function request<T>(mode: IDBTransactionMode, make: (s: IDBObjectStore) => IDBRequest<T>): Promise<T> {
  const db = await database()
  return new Promise((resolve, reject) => {
    const t = db.transaction(STORE, mode)
    const r = make(t.objectStore(STORE))
    t.oncomplete = () => resolve(r.result)
    t.onerror = t.onabort = () => reject(t.error ?? r.error)
  })
}

export async function listProjects(): Promise<ProjectInfo[]> {
  const all = (await request('readonly', (s) => s.getAll())) as Project[]
  return all.map(({ id, name, changed }) => ({ id, name, changed })).sort((a, b) => b.changed - a.changed)
}

export async function readProject(id: string): Promise<Project | null> {
  return ((await request('readonly', (s) => s.get(id))) as Project | undefined) ?? null
}

export async function writeProject(p: Project): Promise<void> {
  await request('readwrite', (s) => s.put(p))
}

export async function deleteProject(id: string): Promise<void> {
  await request('readwrite', (s) => s.delete(id))
}
