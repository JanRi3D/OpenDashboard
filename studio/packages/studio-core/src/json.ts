/** JSON values as the editor keeps them. They are never changed; an edit makes new ones along the changed path. */
export type Json = null | boolean | number | string | Json[] | JsonObject
export interface JsonObject {
  [key: string]: Json
}
export type Path = readonly (string | number)[]

export function isObject(v: unknown): v is JsonObject {
  return typeof v === 'object' && v !== null && !Array.isArray(v) && !(v instanceof Uint8Array)
}

export function getIn(v: Json | undefined, path: Path): Json | undefined {
  let at: Json | undefined = v
  for (const step of path) {
    if (Array.isArray(at)) at = at[step as number]
    else if (isObject(at)) at = at[step]
    else return undefined
  }
  return at
}

/**
 * Returns [v] with [value] at [path]; undefined removes the entry. Objects on the way are made where they are
 * missing, and an object that becomes empty by a removal is removed as well, except at the top.
 */
export function setIn(v: Json | undefined, path: Path, value: Json | undefined): Json {
  if (path.length === 0) return value as Json
  const [step, ...rest] = path as [string | number, ...(string | number)[]]
  if (Array.isArray(v)) {
    const out = v.slice()
    if (rest.length === 0 && value === undefined) out.splice(step as number, 1)
    else out[step as number] = setIn(v[step as number], rest, value)
    return out
  }
  const from = isObject(v) ? v : {}
  if (value === undefined) {
    if (!(step in from)) return from
    const child = rest.length === 0 ? undefined : setIn(from[step], rest, undefined)
    const gone = child === undefined || (isObject(child) && Object.keys(child).length === 0)
    const out: JsonObject = {}
    for (const k of Object.keys(from)) {
      if (k !== String(step)) out[k] = from[k]!
      else if (!gone) out[k] = child!
    }
    return out
  }
  return { ...from, [step]: setIn(from[step], rest, value) }
}

export function sameJson(a: Json | undefined, b: Json | undefined): boolean {
  if (a === b) return true
  if (Array.isArray(a) && Array.isArray(b)) return a.length === b.length && a.every((x, i) => sameJson(x, b[i]))
  if (isObject(a) && isObject(b)) {
    const keys = Object.keys(a)
    return keys.length === Object.keys(b).length && keys.every((k) => k in b && sameJson(a[k], b[k]))
  }
  return false
}

const WIDTH = 118

/**
 * Writes a document the way a person would: short things on one line, the rest broken up. Themes are kept in
 * version control and compared, so equal content always gives equal text.
 */
export function formatJson(v: Json, indent = 0): string {
  const one = inline(v)
  if (one.length + indent <= WIDTH && !(isObject(v) && 'children' in v && one.length > 60)) return one
  const pad = ' '.repeat(indent + 2)
  const end = '\n' + ' '.repeat(indent)
  if (Array.isArray(v)) return '[\n' + v.map((x) => pad + formatJson(x, indent + 2)).join(',\n') + end + ']'
  if (!isObject(v)) return one
  const lines: string[] = []
  let line = ''
  const entries = Object.entries(v).filter(([, x]) => x !== undefined)
  entries.forEach(([k, x], n) => {
    const text = JSON.stringify(k) + ': ' + formatJson(x, indent + 2) + (n < entries.length - 1 ? ',' : '')
    const broken = text.includes('\n')
    if (line && (broken || line.length + text.length + indent + 3 > WIDTH)) {
      lines.push(line)
      line = ''
    }
    if (broken) lines.push(text)
    else line = line ? line + ' ' + text : text
  })
  if (line) lines.push(line)
  return '{\n' + lines.map((l) => pad + l).join('\n') + end + '}'
}

function inline(v: Json): string {
  if (Array.isArray(v)) return '[' + v.map(inline).join(', ') + ']'
  if (!isObject(v)) return JSON.stringify(v)
  const e = Object.entries(v).filter(([, x]) => x !== undefined)
  return e.length === 0 ? '{}' : '{ ' + e.map(([k, x]) => JSON.stringify(k) + ': ' + inline(x)).join(', ') + ' }'
}
