import { cssColor } from '@opendashboard/painter-canvas'
import { isObject, parseBinding, sameJson, type Json } from '@opendashboard/studio-core'
import { dataCatalog } from 'opendashboard-engine'
import { useEffect, useId, useLayoutEffect, useRef, useState, type ReactNode } from 'react'
import { Icon } from './icons.tsx'
import { studio, useStudio } from './studio.ts'

export const CATALOG = dataCatalog()

// ------------------------------------------------------------------------------------------------ building blocks

export function Section({ title, children, extra, closed = false }: { title: string; children: ReactNode; extra?: ReactNode; closed?: boolean }) {
  const [open, setOpen] = useState(!closed)
  return (
    <section className="section">
      <header>
        <button className="section-title" aria-expanded={open} onClick={() => setOpen(!open)}>
          {title}
        </button>
        {extra}
      </header>
      {open && <div className="section-body">{children}</div>}
    </section>
  )
}

export function Row({ label, children, wide = false }: { label: string; children: ReactNode; wide?: boolean }) {
  return (
    <div className={wide ? 'row wide' : 'row'}>
      <span className="row-label">{label}</span>
      <div className="row-value">{children}</div>
    </div>
  )
}

/** A text field that keeps what is being typed, also while it is not valid yet. */
export function Field({
  value,
  onChange,
  label,
  id,
  list,
  placeholder,
  onStep,
  mono = false,
  lines = 1,
}: {
  value: string
  /** Returns false if the text cannot be used; it then stays marked and changes nothing. */
  onChange: (text: string) => boolean | void
  label: string
  id?: string
  list?: readonly string[]
  placeholder?: string | undefined
  onStep?: (by: number) => void
  mono?: boolean
  lines?: number
}) {
  const [text, setText] = useState<string | null>(null)
  const [bad, setBad] = useState(false)
  const listId = useId()
  const set = (t: string) => {
    setText(t)
    setBad(onChange(t) === false)
  }
  const done = () => {
    setText(null)
    setBad(false)
  }
  const common = {
    id,
    'aria-label': label,
    'aria-invalid': bad || undefined,
    className: mono ? 'field mono' : 'field',
    value: text ?? value,
    placeholder,
    spellCheck: false,
    onBlur: done,
  }
  if (lines > 1) return <textarea {...common} rows={lines} onChange={(e) => set(e.target.value)} onKeyDown={(e) => e.key === 'Escape' && e.currentTarget.blur()} />
  return (
    <>
      <input
        {...common}
        list={list ? listId : undefined}
        onFocus={(e) => e.currentTarget.select()}
        onChange={(e) => set(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === 'Enter' || e.key === 'Escape') e.currentTarget.blur()
          if (onStep && (e.key === 'ArrowUp' || e.key === 'ArrowDown')) {
            e.preventDefault()
            setText(null)
            onStep((e.key === 'ArrowUp' ? 1 : -1) * (e.shiftKey ? 10 : 1))
          }
        }}
      />
      {list && (
        <datalist id={listId}>
          {list.map((x) => (
            <option key={x} value={x} />
          ))}
        </datalist>
      )}
    </>
  )
}

/** A number, or one of the words and tokens in [words]. Empty takes the property away. */
export function NumberField({
  value,
  onChange,
  label,
  words = [],
  placeholder,
  min = -100000,
  max = 100000,
  step = 1,
  percent = false,
}: {
  value: Json | undefined
  onChange: (v: Json | undefined) => void
  label: string
  words?: readonly string[]
  placeholder?: string
  min?: number
  max?: number
  step?: number
  percent?: boolean
}) {
  const shown = typeof value === 'number' ? String(Math.round(value * 1000) / 1000) : typeof value === 'string' ? value : ''
  return (
    <Field
      label={label}
      value={shown}
      list={words}
      placeholder={placeholder}
      onChange={(t) => {
        const x = t.trim().replace(',', '.')
        if (x === '') return onChange(undefined)
        if (words.includes(x) || x.startsWith('{{')) return onChange(x)
        if (percent && /^-?\d+(\.\d+)?%$/.test(x)) return onChange(x)
        const n = Number(x)
        if (!Number.isFinite(n) || n < min || n > max) return false
        onChange(n)
      }}
      onStep={(by) => {
        const n = typeof value === 'number' ? value : value === undefined ? Number(placeholder ?? 0) || 0 : null
        if (n !== null) onChange(Math.min(max, Math.max(min, Math.round((n + by * step) * 1000) / 1000)))
      }}
    />
  )
}

export function Choice({ value, options, onChange, label }: { value: string; options: readonly (readonly [string, string])[]; onChange: (v: string) => void; label: string }) {
  return (
    <span className="select">
      <select aria-label={label} value={value} onChange={(e) => onChange(e.target.value)}>
        {!options.some(([v]) => v === value) && <option value={value}>{value || '—'}</option>}
        {options.map(([v, l]) => (
          <option key={v} value={v}>
            {l}
          </option>
        ))}
      </select>
    </span>
  )
}

/** A few choices side by side. */
export function Switch({ value, options, onChange, label }: { value: string; options: readonly (readonly [string, ReactNode, string])[]; onChange: (v: string) => void; label: string }) {
  return (
    <div className="switch" role="radiogroup" aria-label={label}>
      {options.map(([v, face, name]) => (
        <button key={v} role="radio" aria-checked={v === value} aria-label={name} title={name} onClick={() => onChange(v)}>
          {face}
        </button>
      ))}
    </div>
  )
}

export function Check({ value, onChange, children }: { value: boolean; onChange: (v: boolean) => void; children: ReactNode }) {
  return (
    <label className="check">
      <input type="checkbox" checked={value} onChange={(e) => onChange(e.target.checked)} />
      {children}
    </label>
  )
}

export function IconButton({ icon, label, onClick, disabled = false, active = false }: { icon: string; label: string; onClick: () => void; disabled?: boolean; active?: boolean }) {
  return (
    <button className={active ? 'icon-button active' : 'icon-button'} aria-label={label} title={label} disabled={disabled} aria-pressed={active || undefined} onClick={onClick}>
      <Icon name={icon} />
    </button>
  )
}

// ------------------------------------------------------------------------------------------------ popovers

/** A button that opens a small window next to it. */
export function Popover({ face, label, className = 'plain', children, width = 264 }: { face: ReactNode; label: string; className?: string; children: (close: () => void) => ReactNode; width?: number }) {
  const [open, setOpen] = useState(false)
  const button = useRef<HTMLButtonElement>(null)
  const panel = useRef<HTMLDivElement>(null)
  const [at, setAt] = useState<{ left: number; top: number } | null>(null)

  useLayoutEffect(() => {
    if (!open) return setAt(null)
    const b = button.current!.getBoundingClientRect()
    const p = panel.current!.getBoundingClientRect()
    const left = Math.min(Math.max(8, b.right - p.width), window.innerWidth - p.width - 8)
    const below = b.bottom + 6
    setAt({ left, top: below + p.height > window.innerHeight - 8 ? Math.max(8, Math.min(b.top - p.height - 6, window.innerHeight - p.height - 8)) : below })
  }, [open])

  useEffect(() => {
    if (!open) return
    const outside = (e: Event) => {
      if (!panel.current?.contains(e.target as Node) && !button.current?.contains(e.target as Node)) setOpen(false)
    }
    const escape = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return
      e.stopPropagation()
      setOpen(false)
      button.current?.focus()
    }
    document.addEventListener('pointerdown', outside, true)
    document.addEventListener('keydown', escape, true)
    return () => {
      document.removeEventListener('pointerdown', outside, true)
      document.removeEventListener('keydown', escape, true)
    }
  }, [open])

  return (
    <>
      <button ref={button} className={className} aria-label={label} title={label} aria-expanded={open} onClick={() => setOpen(!open)}>
        {face}
      </button>
      {open && (
        <div ref={panel} className="popover" role="dialog" aria-label={label} style={{ width, left: at?.left ?? 0, top: at?.top ?? 0, visibility: at ? 'visible' : 'hidden' }}>
          {children(() => setOpen(false))}
        </div>
      )}
    </>
  )
}

// ------------------------------------------------------------------------------------------------ data

/** The list of data a theme can show, each with what it reads at the moment. */
export function DataList({ onPick, kinds }: { onPick: (key: string, example: string, kind: string) => void; kinds?: readonly string[] | undefined }) {
  const s = useStudio()
  const [find, setFind] = useState('')
  const device = s.devices.find((d) => d.id === s.device)
  const words = find.toLowerCase().split(/\s+/).filter(Boolean)
  const keys = CATALOG.filter((k) => (!kinds || kinds.includes(k.kind)) && words.every((w) => `${k.key} ${k.label} ${k.group}`.toLowerCase().includes(w)))
  let group = ''
  return (
    <div className="data-list">
      <input className="field" autoFocus placeholder="Search" aria-label="Search data" value={find} onChange={(e) => setFind(e.target.value)} />
      <div className="data-scroll">
        {keys.map((k) => {
          const head = k.group !== group ? <h4 key={`g${k.group}`}>{k.group}</h4> : null
          group = k.group
          const now = k.example ? s.frame?.session.read(`{{ ${k.example} }}`) : null
          const missing = device?.data && !device.data.has(k.key)
          return (
            <div key={k.key}>
              {head}
              <button className="data-item" onClick={() => onPick(k.key, k.example, k.kind)} title={k.key}>
                <span>
                  {k.label}
                  {missing && <em> not on this device</em>}
                </span>
                <b>{now ?? ''}</b>
              </button>
            </div>
          )
        })}
        {keys.length === 0 && <p className="note">Nothing found</p>}
      </div>
    </div>
  )
}

export const isBound = (v: Json | undefined): v is string => typeof v === 'string' && v.includes('{{')

/** The name of the data a value shows, if it is nothing but that. */
export function boundLabel(v: string): string | null {
  const b = parseBinding(v)
  const k = b ? CATALOG.find((x) => x.key === b.key) : null
  return k ? k.label : null
}

/** A value that is either written out, with the field [children], or comes from data. */
export function Bindable({ value, onChange, children, kinds, label }: { value: Json | undefined; onChange: (v: Json | undefined) => void; children: ReactNode; kinds?: readonly string[]; label: string }) {
  const bound = isBound(value)
  const name = bound ? boundLabel(value) : null
  return (
    <div className="bindable">
      {bound ? (
        <div className="bound">
          {name && <span className="chip">{name}</span>}
          <Field label={`${label}, formula`} value={value} mono lines={value.length > 34 ? 3 : 1} onChange={(t) => onChange(t)} />
        </div>
      ) : (
        children
      )}
      <Popover face={<Icon name="data" />} label={`${label}: choose data`} className={bound ? 'icon-button active' : 'icon-button'}>
        {(close) => (
          <>
            {bound && (
              <button
                className="popover-action"
                onClick={() => {
                  onChange(undefined)
                  close()
                }}
              >
                Use a fixed value instead
              </button>
            )}
            <DataList
              kinds={kinds}
              onPick={(key, example) => {
                onChange(`{{ ${example || key} }}`)
                close()
              }}
            />
          </>
        )}
      </Popover>
    </div>
  )
}

// ------------------------------------------------------------------------------------------------ colours

const HEX = /^#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$/

export function useTokens(): readonly string[] {
  return useStudio().frame?.theme.colorTokens ?? []
}

/** The colour a value has at the moment, as CSS; null if it depends on data. */
export function currentColor(value: Json | undefined): string | null {
  if (typeof value !== 'string') return null
  if (value.startsWith('$color.')) {
    const f = studio.getState().frame
    return f ? cssColor(f.session.color(value.slice(7))) : null
  }
  return HEX.test(value) ? value : null
}

export function Swatch({ color }: { color: string | null }) {
  return <span className="swatch">{color ? <i style={{ background: color }} /> : <i className="none" />}</span>
}

/** Colour fields offer the theme's own colours first: those change with the palette. */
export function ColorField({ value, onChange, label, none = true }: { value: Json | undefined; onChange: (v: Json | undefined) => void; label: string; none?: boolean }) {
  const tokens = useTokens()
  const color = currentColor(value)
  const gradient = isObject(value)
  const name = value === undefined ? 'None' : gradient ? 'Gradient' : typeof value === 'string' && value.startsWith('$color.') ? value.slice(7) : String(value)
  return (
    <Popover
      label={label}
      className="color-button"
      face={
        <>
          <Swatch color={color} />
          <span>{name}</span>
        </>
      }
    >
      {(close) => (
        <div className="color-panel">
          <div className="tokens">
            {tokens.map((t) => (
              <button
                key={t}
                aria-pressed={value === `$color.${t}`}
                onClick={() => {
                  onChange(`$color.${t}`)
                  close()
                }}
              >
                <Swatch color={currentColor(`$color.${t}`)} />
                {t}
              </button>
            ))}
          </div>
          <HexField color={color ?? '#FFFFFF'} onChange={onChange} />
          {none && value !== undefined && (
            <button
              className="popover-action"
              onClick={() => {
                onChange(undefined)
                close()
              }}
            >
              No colour
            </button>
          )}
        </div>
      )}
    </Popover>
  )
}

/** A fixed colour: the browser's picker, the number, and how see-through it is. */
export function HexField({ color, onChange }: { color: string; onChange: (v: string) => void }) {
  const base = color.slice(0, 7).toUpperCase()
  const alpha = color.length === 9 ? parseInt(color.slice(7), 16) / 255 : 1
  const write = (hex: string, a: number) => onChange(hex.toUpperCase() + (a >= 1 ? '' : Math.round(a * 255).toString(16).padStart(2, '0').toUpperCase()))
  return (
    <div className="hex">
      <input type="color" aria-label="Pick a colour" value={base.toLowerCase()} onChange={(e) => write(e.target.value, alpha)} />
      <Field
        label="Colour as a number"
        mono
        value={base}
        onChange={(t) => {
          const h = t.trim().startsWith('#') ? t.trim() : `#${t.trim()}`
          if (!HEX.test(h)) return false
          write(h.slice(0, 7), h.length === 9 ? parseInt(h.slice(7), 16) / 255 : alpha)
        }}
      />
      <NumberField label="Opacity of the colour in percent" value={Math.round(alpha * 100)} min={0} max={100} onChange={(v) => typeof v === 'number' && write(base, v / 100)} />
    </div>
  )
}

// ------------------------------------------------------------------------------------------------ tokens

/** Names of the tokens of a group, as they are written in a value: `$space.page`. */
export function tokenNames(group: string): string[] {
  const tokens = studio.editor?.doc.theme['tokens']
  const g = isObject(tokens) ? tokens[group] : null
  return isObject(g) ? Object.keys(g).map((k) => `$${group}.${k}`) : []
}

export function useSame<T extends Json>(values: readonly (T | undefined)[]): T | undefined {
  return values.length > 0 && values.every((v) => sameJson(v, values[0])) ? values[0] : undefined
}
