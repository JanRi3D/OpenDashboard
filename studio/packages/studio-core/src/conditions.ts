/**
 * The simple form of a condition, as the interface offers it: one data key compared with one value. Anything
 * else stays a formula. This only reads and writes text; what a condition means is the engine's business.
 */
export type Operator = 'available' | 'missing' | 'true' | 'false' | '==' | '!=' | '<' | '<=' | '>' | '>='

export interface SimpleCondition {
  key: string
  op: Operator
  value: string
}

const KEY = '[A-Za-z][A-Za-z0-9_-]*(?:\\.[A-Za-z][A-Za-z0-9_-]*)+'

/** A number can also be compared with a setting of the module the condition is in. */
const SETTING = 'props\\.[A-Za-z][A-Za-z0-9_]*'
export const isSetting = (value: string) => new RegExp(`^${SETTING}$`).test(value)

export function parseCondition(text: string): SimpleCondition | null {
  const t = text.trim()
  let m = new RegExp(`^(!?)\\s*available\\(\\s*(${KEY})\\s*\\)$`).exec(t)
  if (m) return { key: m[2]!, op: m[1] ? 'missing' : 'available', value: '' }
  m = new RegExp(`^(!?)\\s*\\(?\\s*(${KEY})\\s*(?:\\?\\?\\s*false)?\\s*\\)?$`).exec(t)
  if (m && balanced(t)) return { key: m[2]!, op: m[1] ? 'false' : 'true', value: '' }
  m = new RegExp(`^(${KEY})\\s*(==|!=|<=|>=|<|>)\\s*(-?[0-9]+(?:\\.[0-9]+)?|'[^']*'|${SETTING})$`).exec(t)
  if (m) return { key: m[1]!, op: m[2] as Operator, value: m[3]!.startsWith("'") ? m[3]!.slice(1, -1) : m[3]! }
  return null
}

/** What a condition first says about a key: that it is on, or that there is a value at all. */
export const firstCondition = (key: string, kind: string): string => writeCondition({ key, op: kind === 'boolean' ? 'true' : 'available', value: '' }, false)

function balanced(t: string): boolean {
  return (t.match(/\(/g)?.length ?? 0) === (t.match(/\)/g)?.length ?? 0)
}

/** [text] says whether the key holds a text, which has to be quoted. */
export function writeCondition(c: SimpleCondition, text: boolean): string {
  switch (c.op) {
    case 'available':
      return `available(${c.key})`
    case 'missing':
      return `!available(${c.key})`
    case 'true':
      return `${c.key} ?? false`
    case 'false':
      return `!(${c.key} ?? false)`
    default: {
      const number = /^-?[0-9]+(\.[0-9]+)?$/.test(c.value)
      return `${c.key} ${c.op} ${(number || isSetting(c.value)) && !text ? c.value : `'${c.value.replace(/'/g, '’')}'`}`
    }
  }
}

/** A property value that shows a data key: `{{ format(key, 'style') }}`. */
export interface SimpleBinding {
  key: string
  style: string
}

export function parseBinding(text: string): SimpleBinding | null {
  let m = new RegExp(`^\\{\\{\\s*(${KEY})\\s*\\}\\}$`).exec(text.trim())
  if (m) return { key: m[1]!, style: '' }
  m = new RegExp(`^\\{\\{\\s*format\\(\\s*(${KEY})\\s*,\\s*'([^']*)'\\s*\\)\\s*\\}\\}$`).exec(text.trim())
  return m ? { key: m[1]!, style: m[2]! } : null
}

export function writeBinding(b: SimpleBinding): string {
  return b.style ? `{{ format(${b.key}, '${b.style}') }}` : `{{ ${b.key} }}`
}
