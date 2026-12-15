/**
 * Which node a place in a JSON text belongs to: the id of the innermost object around [offset] that has both an
 * id and a type. The engine reports problems by place, the editor selects nodes.
 */
export function nodeAtOffset(text: string, offset: number): string | null {
  if (offset < 0) return null
  const open: { id: string | null; type: boolean; from: number }[] = []
  const candidates: { id: string; from: number; to: number }[] = []
  let key: string | null = null
  let last: string | null = null
  for (let i = 0; i < text.length; i++) {
    const c = text[i]
    if (c === '"') {
      const start = i
      for (i++; i < text.length && text[i] !== '"'; i++) if (text[i] === '\\') i++
      last = text.slice(start + 1, i)
      const o = open.at(-1)
      if (key !== null && o) {
        if (key === 'id') o.id = last
        if (key === 'type') o.type = true
        key = null
      }
    } else if (c === ':') key = last
    else if (c === ',' ) key = null
    else if (c === '{' || c === '[') {
      key = null
      open.push({ id: null, type: false, from: i })
    } else if (c === '}' || c === ']') {
      const o = open.pop()
      if (o && o.id !== null && o.type && o.from <= offset && offset <= i) candidates.push({ id: o.id, from: o.from, to: i })
    }
  }
  // Inner objects end first.
  return candidates[0]?.id ?? null
}
