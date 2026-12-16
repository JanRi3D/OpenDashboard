import { cssColor } from '@opendashboard/painter-canvas'
import { isObject, paramsOf, parseBinding, type Json, type JsonObject } from '@opendashboard/studio-core'
import { dataCatalog } from 'opendashboard-engine'
import { useEffect, useId, useLayoutEffect, useRef, useState, type ReactNode } from 'react'
import { Formula, type Wanted } from './Formula.tsx'
import { Icon } from './icons.tsx'
import { studio, useStudio } from './studio.ts'

export const CATALOG = dataCatalog()

/** How people write what a number measures. Inside, everything is in metres, seconds and shares of one. */
const UNITS: Record<string, readonly [string, number]> = {
  speed: ['km/h', 3.6],
  distance: ['km', 0.001],
  temperature: ['°C', 1],
  share: ['%', 100],
  rotation: ['rpm', 1],
  duration: ['s', 1],
  pressure: ['bar', 0.01],
}

/** A number of the car or the device, in the unit people know it in. */
export function QuantityField({ quantity, value, label, onChange }: { quantity: string; value: number; label: string; onChange: (v: number) => void }) {
  const [unit, factor] = UNITS[quantity] ?? ['', 1]
  const tidy = (v: number, digits: number) => Number(v.toFixed(digits))
  return (
    <span className={unit ? 'with-unit' : undefined}>
      <NumberField label={label} value={tidy(value * factor, 2)} step={quantity === 'pressure' ? 0.1 : 1} onChange={(x) => typeof x === 'number' && onChange(tidy(x / factor, 4))} />
      {unit && <i>{unit}</i>}
    </span>
  )
}

// ------------------------------------------------------------------------------------------------ building blocks

export function Section({ title, children, extra, closed = false }: { title: string; children: ReactNode; extra?: ReactNode; closed?: boolean }) {
  const [open, setOpen] = useState(!closed)
  const whole = useRef<HTMLElement>(null)
  const byHand = useRef(false)
  useEffect(() => {
    if (open && byHand.current) whole.current?.scrollIntoView({ block: 'nearest' })
  }, [open])
  return (
    <section className="section" ref={whole}>
      <header>
        <button
          className="section-title"
          aria-expanded={open}
          onClick={() => {
            byHand.current = true
            setOpen(!open)
          }}
        >
          {title}
        </button>
        {extra}
      </header>
      {open && <div className="section-body">{children}</div>}
    </section>
  )
}

export function Row({ label, children, wide = false, mark }: { label: string; children: ReactNode; wide?: boolean; mark?: ReactNode }) {
  return (
    <div className={wide ? 'row wide' : 'row'}>
      <span className="row-label">
        {label}
        {mark}
      </span>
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

export function IconButton({ icon, label, onClick, disabled = false, active = false, size = 16 }: { icon: string; label: string; onClick: () => void; disabled?: boolean; active?: boolean; size?: number }) {
  return (
    <button className={active ? 'icon-button active' : 'icon-button'} aria-label={label} title={label} disabled={disabled} aria-pressed={active || undefined} onClick={onClick}>
      <Icon name={icon} size={size} />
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
    const place = () => {
      const b = button.current?.getBoundingClientRect()
      const p = panel.current?.getBoundingClientRect()
      if (!b || !p) return
      const left = Math.min(Math.max(8, b.right - p.width), window.innerWidth - p.width - 8)
      const below = b.bottom + 6
      const most = window.innerHeight - p.height - 8
      // Below the button, else above it, else as low as it fits.
      setAt({ left, top: below <= most ? below : Math.max(8, b.top - p.height - 6 >= 8 ? b.top - p.height - 6 : most) })
    }
    place()
    // What is inside can grow, such as a colour that becomes a gradient.
    const sized = new ResizeObserver(place)
    sized.observe(panel.current!)
    return () => sized.disconnect()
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
        <div ref={panel} className="popover" role="dialog" aria-label={label} style={{ width, left: at?.left ?? 0, top: at?.top ?? 0, opacity: at ? 1 : 0 }}>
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
  const target = s.editor?.target
  // A formula of a module can use its settings like data.
  const settings =
    s.editor && target?.kind === 'component'
      ? paramsOf(s.editor.doc, target.name).filter((p) => KIND_OF[p.type] !== undefined && (!kinds || kinds.includes(KIND_OF[p.type]!)) && words.every((w) => `${p.name} ${p.label} setting`.toLowerCase().includes(w)))
      : []
  let group = ''
  return (
    <div className="data-list">
      <input className="field" autoFocus placeholder="Search" aria-label="Search data" value={find} onChange={(e) => setFind(e.target.value)} />
      <div className="data-scroll">
        {settings.length > 0 && <h4>Settings of this module</h4>}
        {settings.map((p) => (
          <button key={p.name} className="data-item" onClick={() => onPick(`props.${p.name}`, '', KIND_OF[p.type]!)} title={`props.${p.name}`}>
            <span>{p.label}</span>
            <b>{typeof p.default === 'string' || typeof p.default === 'number' ? String(p.default) : ''}</b>
          </button>
        ))}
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
        {keys.length + settings.length === 0 && <p className="note">Nothing found</p>}
      </div>
    </div>
  )
}

/** What a setting gives a formula, in the words of the list of data. */
const KIND_OF: Partial<Record<string, string>> = { text: 'text', number: 'number', condition: 'boolean', expression: 'number', icon: 'picture' }

/** What people call a data key or a setting of the module that is open. */
export function keyLabel(key: string): string {
  const e = studio.editor?.getState()
  if (key.startsWith('props.') && e?.target.kind === 'component') return paramsOf(e.doc, e.target.name).find((p) => p.name === key.slice(6))?.label ?? key
  return CATALOG.find((k) => k.key === key)?.label ?? key
}

export const isBound = (v: Json | undefined): v is string => typeof v === 'string' && v.includes('{{')

/** The name of the data a value shows, if it is nothing but that. */
export function boundLabel(v: string): string | null {
  const b = parseBinding(v)
  const k = b ? CATALOG.find((x) => x.key === b.key) : null
  return k ? k.label : null
}

/** A text, with or without data in it. */
export function TextField({ value, onChange, label, id, lines }: { value: Json | undefined; onChange: (v: string | undefined) => void; label: string; id?: string; lines?: number }) {
  const text = typeof value === 'string' ? value : value === undefined ? '' : String(value)
  return (
    <Bindable label={label} value={value} onChange={(v) => onChange(v === undefined ? undefined : String(v))}>
      <Formula {...(id ? { id } : {})} label={label} value={text} wanted="text" lines={lines ?? Math.min(4, 1 + Math.floor(text.length / 30))} onChange={onChange} optional />
    </Bindable>
  )
}

/** A value that is either written out, with the field [children], or comes from data. Without [kinds] it is a text. */
export function Bindable({ value, onChange, children, kinds, label, level = false }: { level?: boolean; value: Json | undefined; onChange: (v: Json | undefined) => void; children: ReactNode; kinds?: readonly string[]; label: string }) {
  const bound = isBound(value)
  const name = bound ? boundLabel(value) : null
  const wanted: Wanted = kinds?.includes('number') ? 'number' : ''
  return (
    <div className="bindable">
      {/* A text keeps its field when data comes into it, so that one can go on typing. */}
      <div className="bound">
        {name ? <span className="chip">{name}</span> : null}
        {bound && kinds ? <Formula label={`${label}, formula`} level={level} value={value} wanted={wanted} braces lines={value.length > 34 ? 3 : 1} onChange={onChange} /> : children}
      </div>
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
                // Where a text is wanted the value is written in the user's units; a number stays one.
                onChange(`{{ ${(!kinds && example) || key} }}`)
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
export function ColorField({ value, onChange, label, none = true, gradients = false }: { value: Json | undefined; onChange: (v: Json | undefined) => void; label: string; none?: boolean; gradients?: boolean }) {
  const tokens = useTokens()
  const gradient = isObject(value) ? value : null
  const color = gradient ? gradientCss(gradient) : currentColor(value)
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
          {gradients && (
            <Switch
              label={`${label}: how it is filled`}
              value={gradient ? String(gradient['gradient']) : 'plain'}
              options={[['plain', 'One colour', 'One colour'], ['linear', 'Gradient', 'Gradient in a line'], ['radial', 'Round', 'Gradient from a centre']]}
              onChange={(v) => onChange(v === 'plain' ? firstColor(gradient) : asGradient(v, value))}
            />
          )}
          {gradient ? (
            <GradientEditor value={gradient} onChange={onChange} />
          ) : (
            <>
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
            </>
          )}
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

const stopsOf = (g: JsonObject): JsonObject[] => (Array.isArray(g['stops']) ? g['stops'].filter(isObject) : [])

const firstColor = (g: JsonObject | null): Json => (g && stopsOf(g)[0]?.['color']) ?? '#FFFFFF'

/** A gradient of the same colours, or one that starts with the plain colour and fades out. */
function asGradient(kind: string, value: Json | undefined): JsonObject {
  const old = isObject(value) ? stopsOf(value) : []
  const first = typeof value === 'string' ? value : '#FFFFFF'
  const stops = old.length >= 2 ? old : [{ at: 0, color: first }, { at: 1, color: `${(currentColor(first) ?? '#FFFFFF').slice(0, 7)}00` }]
  return kind === 'radial' ? { gradient: 'radial', center: [0.5, 0.5], radius: [0.5, 0.5], stops } : { gradient: 'linear', from: [0, 0], to: [0, 1], stops }
}

const pairOf = (v: Json | undefined, otherwise: readonly [number, number]): [number, number] => (Array.isArray(v) && typeof v[0] === 'number' && typeof v[1] === 'number' ? [v[0], v[1]] : [...otherwise])

/** Only for the small pictures in the panels; the canvas shows what the engine draws. */
function gradientCss(g: JsonObject): string {
  const stops = stopsOf(g)
  const list = stops.map((s, i) => `${currentColor(s['color']) ?? '#888'} ${Math.round(100 * (typeof s['at'] === 'number' ? s['at'] : i / Math.max(1, stops.length - 1)))}%`).join(', ')
  if (g['gradient'] === 'radial') return `radial-gradient(circle, ${list})`
  const [a, b] = [pairOf(g['from'], [0, 0]), pairOf(g['to'], [0, 1])]
  return `linear-gradient(${Math.round((Math.atan2(b[0] - a[0], a[1] - b[1]) * 180) / Math.PI)}deg, ${list})`
}

const DIRECTIONS: readonly (readonly [string, string, readonly number[], readonly number[]])[] = [
  ['down', 'Downwards', [0, 0], [0, 1]],
  ['up', 'Upwards', [0, 1], [0, 0]],
  ['right', 'To the right', [0, 0], [1, 0]],
  ['left', 'To the left', [1, 0], [0, 0]],
  ['corner', 'To the lower right corner', [0, 0], [1, 1]],
  ['corner2', 'To the lower left corner', [1, 0], [0, 1]],
]

function GradientEditor({ value, onChange }: { value: JsonObject; onChange: (v: Json) => void }) {
  const stops = stopsOf(value)
  const [open, setOpen] = useState(0)
  const at = (i: number) => (typeof stops[i]?.['at'] === 'number' ? (stops[i]!['at'] as number) : i / Math.max(1, stops.length - 1))
  const write = (next: JsonObject[]) => onChange({ ...value, stops: next.sort((a, b) => Number(a['at'] ?? 0) - Number(b['at'] ?? 0)) })
  const full = stops.map((s, i): JsonObject => ({ ...s, at: at(i) }))
  const set = (i: number, part: JsonObject) => write(full.map((s, j) => (i === j ? { ...s, ...part } : s)))
  const now = Math.min(open, stops.length - 1)
  const direction = DIRECTIONS.find(([, , f, t]) => String(f) === String(value['from'] ?? [0, 0]) && String(t) === String(value['to'] ?? [0, 1]))?.[0] ?? ''
  const center = pairOf(value['center'], [0.5, 0.5])
  const radius = pairOf(value['radius'], [0.5, 0.5])
  return (
    <div className="gradient">
      <span className="gradient-view" style={{ background: gradientCss({ gradient: 'linear', from: [0, 0], to: [1, 0], stops }) }} />
      {full.map((s, i) => (
        <div key={i} className="stop" aria-current={i === now || undefined}>
          <button className="color-button" aria-label={`Colour ${i + 1} of the gradient`} onClick={() => setOpen(i)}>
            <Swatch color={currentColor(s['color'])} />
            <span>{typeof s['color'] === 'string' ? s['color'].replace('$color.', '') : ''}</span>
          </button>
          <NumberField label={`Where colour ${i + 1} lies, in percent`} value={Math.round(at(i) * 100)} min={0} max={100} onChange={(v) => typeof v === 'number' && set(i, { at: v / 100 })} />
          <IconButton icon="close" size={13} label={`Remove colour ${i + 1}`} disabled={stops.length <= 2} onClick={() => write(full.filter((_, j) => j !== i))} />
        </div>
      ))}
      {stops.length < 8 && (
        <button className="add" onClick={() => write([...full, { at: Math.round((at(stops.length - 2) + at(stops.length - 1)) * 50) / 100, color: stops.at(-1)?.['color'] ?? '#FFFFFF' }])}>
          <Icon name="plus" size={14} /> Add a colour
        </button>
      )}
      <PlainColor value={full[now]?.['color']} onChange={(c) => set(now, { color: c })} />
      {value['gradient'] === 'radial' ? (
        <>
          <Row label="Centre, %">
            {(['to the right', 'downwards'] as const).map((n, i) => (
              <NumberField key={n} label={`Centre, ${n}, in percent`} value={Math.round(center[i]! * 100)} min={-100} max={200} onChange={(v) => typeof v === 'number' && onChange({ ...value, center: center.map((x, j) => (i === j ? v / 100 : x)) })} />
            ))}
          </Row>
          <Row label="Size, %">
            {(['Width', 'Height'] as const).map((n, i) => (
              <NumberField key={n} label={`${n} of the gradient, in percent`} value={Math.round(radius[i]! * 200)} min={1} max={400} onChange={(v) => typeof v === 'number' && onChange({ ...value, radius: radius.map((x, j) => (i === j ? v / 200 : x)) })} />
            ))}
          </Row>
        </>
      ) : (
        <Row label="Direction">
          <Choice
            label="Direction of the gradient"
            value={direction}
            options={[...(direction ? [] : ([['', 'Its own']] as const)), ...DIRECTIONS.map(([d, l]) => [d, l] as const)]}
            onChange={(v) => {
              const d = DIRECTIONS.find((x) => x[0] === v)
              if (d) onChange({ ...value, from: [...d[2]], to: [...d[3]] })
            }}
          />
        </Row>
      )}
    </div>
  )
}

/** The theme's colours and a fixed one, for a part of something. */
function PlainColor({ value, onChange }: { value: Json | undefined; onChange: (v: string) => void }) {
  return (
    <>
      <div className="tokens">
        {useTokens().map((t) => (
          <button key={t} aria-pressed={value === `$color.${t}`} onClick={() => onChange(`$color.${t}`)}>
            <Swatch color={currentColor(`$color.${t}`)} />
            {t}
          </button>
        ))}
      </div>
      <HexField color={currentColor(value) ?? '#FFFFFF'} onChange={onChange} />
    </>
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
