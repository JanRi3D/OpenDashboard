import { FUNCTIONS, applySuggestion, inFormula, suggest, unknownNames, withDefaults, wordAt, type FormulaNames, type Suggestion } from '@opendashboard/studio-core'
import { formatStyles } from 'opendashboard-engine'
import { useEffect, useId, useLayoutEffect, useRef, useState } from 'react'
import { CATALOG, Popover } from './fields.tsx'
import { studio, useStudio } from './studio.ts'

const STYLES = [...formatStyles()]

/** What a formula can talk about where it stands. */
export function formulaNames(): FormulaNames {
  const e = studio.editor
  const s = e?.getState()
  const items: string[] = []
  for (let n = s?.selection[0] ? e!.entry(s.selection[0]) : null; n; n = n.parent ? e!.entry(n.parent) : null) {
    if (n.type === 'repeat') items.push(typeof n.node['as'] === 'string' ? n.node['as'] : 'item')
  }
  return { keys: CATALOG, styles: STYLES, items, component: s?.target.kind === 'component' ? s.target.name : null }
}

/** The kind of result a place needs: a text with data in it, a number, yes or no, or anything. */
export type Wanted = 'text' | 'number' | 'boolean' | ''

const inner = (v: string) => /^\{\{([\s\S]*)\}\}$/.exec(v.trim())?.[1]?.trim() ?? v

/**
 * A field for formulas. It completes names and explains what is wrong while one types. Only a formula the engine
 * understands becomes part of the theme, so that half a word never breaks the preview.
 */
export function Formula({
  value,
  onChange,
  label,
  wanted,
  braces = false,
  lines = 2,
  id,
  placeholder,
  optional = false,
  level = false,
}: {
  value: string
  onChange: (text: string) => void
  label: string
  wanted: Wanted
  /** The value is kept in double braces, which the field leaves out. */
  braces?: boolean
  lines?: number
  id?: string
  placeholder?: string
  /** Whether nothing at all is allowed. */
  optional?: boolean
  /** Whether it fills something from 0 to 1. */
  level?: boolean
}) {
  const s = useStudio()
  const kept = braces ? inner(value) : value
  const [text, setText] = useState<string | null>(null)
  const [caret, setCaret] = useState(0)
  const [typing, setTyping] = useState(false)
  const [at, setAt] = useState(0)
  const [place, setPlace] = useState<{ left: number; top: number; width: number } | null>(null)
  const field = useRef<HTMLTextAreaElement>(null)
  const fresh = useRef(false)
  const listId = useId()
  const shown = text ?? kept
  const theme = s.frame?.theme
  const bad = text === null || (optional && !text.trim()) ? null : (theme?.checkFormula(text, wanted) ?? null)
  const doc = s.editor!.doc
  const names = formulaNames()
  const formula = wanted !== 'text' || shown.includes('{{')
  const list: readonly Suggestion[] = typing && text !== null && (wanted !== 'text' || inFormula(text, caret)) ? suggest(doc, names, text, caret) : []
  const unknown = bad || !formula ? [] : unknownNames(doc, names, shown)
  // What the formula gives right now. While a module itself is open, its settings have the values they start with.
  const sample = names.component && shown.includes('props.') ? withDefaults(doc, names.component, shown) : shown
  const now = !bad && formula && shown.trim() && sample !== null && !unknown.length && s.frame ? read(sample, wanted) : null
  const over = level && now !== null && Number(now) > 1

  function read(t: string, w: Wanted): string | null {
    try {
      return s.frame!.session.read(w === 'text' ? t : `{{ ${inner(t)} }}`) ?? null
    } catch {
      return null
    }
  }

  // Undo and the like change the value from outside.
  useEffect(() => {
    if (document.activeElement !== field.current) setText(null)
  }, [value])

  useLayoutEffect(() => {
    if (list.length === 0 || !field.current) return setPlace(null)
    const r = field.current.getBoundingClientRect()
    const width = Math.max(r.width, 300)
    const height = list.length * 38 + 10
    setPlace({ width, left: Math.max(8, Math.min(r.left, window.innerWidth - width - 8)), top: r.bottom + 4 + height > window.innerHeight ? r.top - height - 4 : r.bottom + 4 })
  }, [list.length, text])

  function write(t: string) {
    setText(t)
    setAt(0)
    if (optional && !t.trim()) return onChange('')
    if (studio.getState().frame?.theme.checkFormula(t, wanted)) return
    onChange(braces ? `{{ ${inner(t)} }}` : t)
  }

  function put(t: string, to: number) {
    write(t)
    setCaret(to)
    requestAnimationFrame(() => {
      field.current?.focus()
      field.current?.setSelectionRange(to, to)
    })
  }

  function accept(x: Suggestion) {
    const r = applySuggestion(shown, caret, x)
    put(r.text, r.caret)
    setTyping(false)
  }

  return (
    <div className="formula">
      <textarea
        ref={field}
        id={id}
        className={formula ? 'field mono' : 'field'}
        rows={lines}
        aria-label={label}
        aria-invalid={bad !== null || undefined}
        aria-autocomplete="list"
        aria-expanded={list.length > 0}
        aria-controls={list.length > 0 ? listId : undefined}
        spellCheck={false}
        value={shown}
        placeholder={placeholder}
        onChange={(e) => {
          setTyping(true)
          setCaret(e.target.selectionStart)
          write(e.target.value)
        }}
        onFocus={(e) => {
          // What a new text says at first is only there to be replaced.
          fresh.current = e.currentTarget.value === 'Text'
          if (fresh.current) e.currentTarget.select()
        }}
        onMouseUp={(e) => {
          if (fresh.current) e.currentTarget.select()
          fresh.current = false
        }}
        onSelect={(e) => setCaret(e.currentTarget.selectionStart)}
        onBlur={() => {
          setTyping(false)
          if (!bad) setText(null)
        }}
        onKeyDown={(e) => {
          if (list.length > 0) {
            if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
              e.preventDefault()
              setAt((at + (e.key === 'ArrowDown' ? 1 : list.length - 1)) % list.length)
              return
            }
            if (e.key === 'Enter' || e.key === 'Tab') {
              e.preventDefault()
              accept(list[at] ?? list[0]!)
              return
            }
            if (e.key === 'Escape') {
              e.stopPropagation()
              setTyping(false)
              return
            }
          }
          if (e.key === 'Escape') {
            setText(null)
            e.currentTarget.blur()
          }
        }}
      />
      {place && list.length > 0 && (
        <div className="suggestions" role="listbox" id={listId} style={place}>
          {list.map((x, i) => (
            <button key={x.text} role="option" aria-selected={i === at} tabIndex={-1} onPointerDown={(e) => e.preventDefault()} onClick={() => accept(x)}>
              <code>{x.label}</code>
              <span>{x.about}</span>
            </button>
          ))}
        </div>
      )}
      {bad && (
        <p className="formula-bad" role="alert">
          {bad.message}. <span>Not used until it is right.</span>
        </p>
      )}
      {unknown.length > 0 && <p className="formula-unknown">Nothing is known by the name “{unknown[0]}”, so it has no value.</p>}
      {formula && (
        <div className="formula-foot">
          <span title="With the data the preview shows now">{now === null ? '' : now === '' ? 'Now: nothing' : `Now: ${now}${over ? ', more than full. Use mapRange to bring it to 0 to 1' : ''}`}</span>
          <Popover label={`${label}: functions`} className="link" face="Functions" width={340}>
            {(close) => (
              <div className="functions">
                {FUNCTIONS.map((f) => (
                  <button
                    key={f.name}
                    onClick={() => {
                      const end = field.current?.selectionStart ?? shown.length
                      const word = wordAt(shown, end)
                      // Around the word at the caret if there is one, else with room for it.
                      const arg = word.quoted ? '' : word.word
                      const call = `${f.name}(${arg})`
                      const inside = wanted !== 'text' || inFormula(shown, end)
                      const start = arg && inside ? word.start : end
                      const t = inside ? call : `{{ ${call} }}`
                      close()
                      put(shown.slice(0, start) + t + shown.slice(end), start + t.length - (inside ? 1 : 4))
                    }}
                  >
                    <code>{f.form}</code>
                    <span>{f.about}</span>
                  </button>
                ))}
              </div>
            )}
          </Popover>
        </div>
      )}
    </div>
  )
}
