import { EASINGS, PAGE_TRANSITIONS, changeable, isObject, type Json, type JsonObject, type NodeEntry, type Path } from '@opendashboard/studio-core'
import { useState } from 'react'
import { Choice, NumberField, Row, Section, tokenNames } from './fields.tsx'
import { Icon } from './icons.tsx'

type Set = (path: Path, value: Json | undefined, label?: string) => void

const APPEARS: Record<string, JsonObject> = {
  fade: { opacity: 0 },
  rise: { opacity: 0, translate: [0, 24] },
  grow: { opacity: 0, scale: 0.9 },
}

/** Leaves out a number that is nothing. */
const tidy = (v: JsonObject, key: string): JsonObject => (v[key] === 0 ? (Object.fromEntries(Object.entries(v).filter(([k]) => k !== key)) as JsonObject) : v)

/** How a node appears, and which of its changes take time. The speeds are the theme's own. */
export function Motion({ entry, node, set }: { entry: NodeEntry; node: JsonObject; set: Set }) {
  const [added, setAdded] = useState(0)
  const motions = tokenNames('motion').map((m) => [m, m.slice(8)] as const)
  if (motions.length === 0) return null
  const usual = motions[0]![0]
  if (entry.type === 'pageHost') return <PageChange node={node} set={set} motions={motions} />
  const enter = isObject(node['enter']) ? node['enter'] : null
  const from = isObject(enter?.['from']) ? enter['from'] : {}
  const shift = Array.isArray(from['translate']) ? from['translate'] : [0, 0]
  const transitions = isObject(node['transitions']) ? node['transitions'] : {}
  const all = changeable(entry.type).filter((c) => c.gradual)
  const free = all.filter((c) => !(c.key in transitions))
  const holds = entry.type === 'frame' || entry.type === 'repeat' || entry.type === 'scroll'
  const setEnter = (v: JsonObject | undefined) => set(['enter'], v, 'Change motion')
  const setFrom = (key: string, v: Json | undefined) => {
    const { [key]: _, ...rest } = from
    setEnter({ ...enter, from: (v === undefined ? rest : { ...rest, [key]: v }) as JsonObject })
  }
  const setShift = (x: Json, y: Json) => setFrom('translate', x === 0 && y === 0 ? undefined : [x, y])
  const speed = (m: Json | undefined) => (typeof m === 'string' ? m : m === undefined ? '' : 'Its own')
  return (
    <Section title="Motion" closed={!enter && Object.keys(transitions).length === 0}>
      <Row label="Appears">
        <Choice
          label="How it appears"
          value={!enter ? '' : 'scale' in from ? 'grow' : 'translate' in from ? 'rise' : 'fade'}
          options={[['', 'At once'], ['fade', 'Fading in'], ['rise', 'Rising'], ['grow', 'Growing']]}
          onChange={(v) => setEnter(v ? { motion: usual, ...enter, from: APPEARS[v]! } : undefined)}
        />
        {enter && <Choice label="Speed of appearing" value={speed(enter['motion'])} options={motions} onChange={(v) => setEnter({ ...enter, motion: v })} />}
      </Row>
      {enter && (
        <>
          <Row label="Opacity, size">
            <NumberField label="Opacity at the start" value={from['opacity']} placeholder="1" min={0} max={1} step={0.1} onChange={(v) => setFrom('opacity', v)} />
            <NumberField label="Size at the start" value={from['scale']} placeholder="1" min={0} max={10} step={0.05} onChange={(v) => setFrom('scale', v)} />
          </Row>
          <Row label="Shifted by">
            <NumberField label="Shift to the right at the start" value={shift[0]} onChange={(v) => setShift(v ?? 0, shift[1] ?? 0)} />
            <NumberField label="Shift downwards at the start" value={shift[1]} onChange={(v) => setShift(shift[0] ?? 0, v ?? 0)} />
          </Row>
          <Row label="Waits, ms">
            <NumberField label="Milliseconds before it appears" value={enter['delay']} placeholder="0" min={0} max={5000} step={20} onChange={(v) => setEnter(tidy({ ...enter, delay: v ?? 0 }, 'delay'))} />
          </Row>
          {holds && (
            <Row label="One by one, ms">
              <NumberField label="Milliseconds from one child to the next" value={enter['stagger']} placeholder="0" min={0} max={1000} step={10} onChange={(v) => setEnter(tidy({ ...enter, stagger: v ?? 0 }, 'stagger'))} />
            </Row>
          )}
        </>
      )}
      {Object.entries(transitions).map(([key, m]) => {
        const name = all.find((c) => c.key === key)?.label ?? key
        return (
          <Row key={key} label={name}>
            <Choice label={`How fast it changes: ${name}`} value={speed(m)} options={[['', 'At once'], ...motions]} onChange={(v) => set(['transitions', key], v || undefined, 'Change motion')} />
          </Row>
        )
      })}
      {free.length > 0 && (
        <Row label="Gradually">
          <Choice
            key={added}
            label="Add something that changes gradually"
            value=""
            options={[['', 'Add …'], ...free.map((c) => [c.key, c.label] as const)]}
            onChange={(v) => {
              if (v) set(['transitions', v], usual, 'Change motion')
              setAdded(added + 1)
            }}
          />
        </Row>
      )}
    </Section>
  )
}

function PageChange({ node, set, motions }: { node: JsonObject; set: Set; motions: readonly (readonly [string, string])[] }) {
  const t = isObject(node['transition']) ? node['transition'] : {}
  const kind = String(t['kind'] ?? 'none')
  return (
    <Section title="When the page changes">
      <Row label="The new page">
        <Choice label="How a new page appears" value={kind} options={PAGE_TRANSITIONS} onChange={(v) => set(['transition'], v === 'none' ? undefined : { motion: motions[0]![0], ...t, kind: v }, 'Change motion')} />
      </Row>
      {kind !== 'none' && (
        <Row label="Speed">
          <Choice label="Speed of the page change" value={String(t['motion'] ?? '')} options={motions} onChange={(v) => set(['transition', 'motion'], v, 'Change motion')} />
        </Row>
      )}
      {(kind === 'slide' || kind === 'rise') && (
        <Row label="Distance">
          <NumberField label="Distance the new page moves" value={t['distance']} placeholder="usual" min={0} onChange={(v) => set(['transition', 'distance'], v, 'Change motion')} />
        </Row>
      )}
    </Section>
  )
}

// ------------------------------------------------------------------------------------------------ the speeds of the theme

const curveOf = (v: Json | undefined): readonly number[] => (Array.isArray(v) && v.length === 4 ? v.map(Number) : EASINGS.find((e) => e.id === (v ?? 'ease'))!.curve)

export const motionSummary = (v: Json): string => (isObject(v) ? `${Number(v['duration'] ?? 0)} ms` : '')

/** How long a movement takes, and how it starts and ends. */
export function MotionToken({ name, value, onChange }: { name: string; value: Json; onChange: (path: Path, v: Json | undefined) => void }) {
  const m = isObject(value) ? value : {}
  const easing = m['easing']
  const own = Array.isArray(easing)
  const c = curveOf(easing)
  const [run, setRun] = useState(0)
  return (
    <>
      <Row label="Takes, ms">
        <NumberField label={`Milliseconds of ${name}`} value={m['duration']} min={0} max={5000} step={10} onChange={(v) => v !== undefined && onChange(['duration'], v)} />
      </Row>
      <Row label="Course">
        <Choice label={`Course of ${name}`} value={own ? 'own' : String(easing ?? 'ease')} options={[...EASINGS.map((e) => [e.id, e.label] as const), ['own', 'A curve of its own']]} onChange={(v) => onChange(['easing'], v === 'own' ? [...c] : v)} />
      </Row>
      <Curve value={c} {...(own ? { onChange: (v: number[]) => onChange(['easing'], v) } : {})} label={`Curve of ${name}`} />
      <div className="motion-test">
        <button className="link" onClick={() => setRun(run + 1)}>
          <Icon name="play" size={12} /> Show
        </button>
        <span className="track">{run > 0 && <i key={run} style={{ animation: `try-motion ${Number(m['duration'] ?? 200)}ms cubic-bezier(${c.join()}) forwards` }} />}</span>
      </div>
    </>
  )
}

const [WIDE, HIGH, EDGE] = [236, 120, 24]

/** The course of a movement: time to the right, way upwards. The two points can be dragged if it is an own curve. */
function Curve({ value, onChange, label }: { value: readonly number[]; onChange?: (v: number[]) => void; label: string }) {
  const [x1 = 0, y1 = 0, x2 = 1, y2 = 1] = value
  const px = (x: number) => EDGE + x * (WIDE - 2 * EDGE)
  const py = (y: number) => HIGH - EDGE - y * (HIGH - 2 * EDGE)
  const grab = (i: 0 | 1) => (e: React.PointerEvent<SVGCircleElement>) => {
    if (!onChange) return
    const r = e.currentTarget.ownerSVGElement!.getBoundingClientRect()
    const move = (p: PointerEvent) => {
      const x = Math.min(1, Math.max(0, (((p.clientX - r.left) / r.width) * WIDE - EDGE) / (WIDE - 2 * EDGE)))
      const y = Math.min(1.3, Math.max(-0.3, (HIGH - EDGE - ((p.clientY - r.top) / r.height) * HIGH) / (HIGH - 2 * EDGE)))
      const at = [Math.round(x * 100) / 100, Math.round(y * 100) / 100]
      onChange(i === 0 ? [...at, x2, y2] : [x1, y1, ...at])
    }
    const up = () => {
      window.removeEventListener('pointermove', move)
      window.removeEventListener('pointerup', up)
    }
    window.addEventListener('pointermove', move)
    window.addEventListener('pointerup', up)
  }
  return (
    <svg className="curve" viewBox={`0 0 ${WIDE} ${HIGH}`} role="img" aria-label={label}>
      <path className="frame" d={`M${px(0)} ${py(1)}H${px(1)}V${py(0)}H${px(0)}Z`} />
      {onChange && <path className="arms" d={`M${px(0)} ${py(0)}L${px(x1)} ${py(y1)}M${px(1)} ${py(1)}L${px(x2)} ${py(y2)}`} />}
      <path className="line" d={`M${px(0)} ${py(0)}C${px(x1)} ${py(y1)} ${px(x2)} ${py(y2)} ${px(1)} ${py(1)}`} />
      {onChange && <circle className="grab" cx={px(x1)} cy={py(y1)} r={6} onPointerDown={grab(0)} />}
      {onChange && <circle className="grab" cx={px(x2)} cy={py(y2)} r={6} onPointerDown={grab(1)} />}
    </svg>
  )
}
