import { CONDITIONS, changeable, firstCondition, getIn, isObject, ruleStart, type Changeable, type Json, type JsonObject, type NodeEntry, type Path } from '@opendashboard/studio-core'
import { useState } from 'react'
import { Bindable, ColorField, DataList, IconButton, NumberField, Popover, Row, Section, TextField } from './fields.tsx'
import { Icon } from './icons.tsx'
import { Condition, IconPicker } from './Properties.tsx'
import { studio } from './studio.ts'

type Set = (path: Path, value: Json | undefined, label?: string) => void

/** What changes by itself: "if this holds, that looks different". */
export function Rules({ entry, set }: { entry: NodeEntry; set: Set }) {
  const all = changeable(entry.type)
  if (entry.type === 'pageHost' || entry.type === 'use' || entry.type === 'slot') return null
  const rules = Array.isArray(entry.node['rules']) ? entry.node['rules'].filter(isObject) : []
  const write = (next: JsonObject[]) => set(['rules'], next.length > 0 ? next : undefined, 'Change rules')
  const put = (i: number, part: JsonObject) => write(rules.map((r, j) => (i === j ? { ...r, ...part } : r)))
  const move = (i: number, by: number) => {
    const next = [...rules]
    const [r] = next.splice(i, 1)
    next.splice(i + by, 0, r!)
    write(next)
  }
  const doc = studio.editor!.doc
  const first = all.find((c) => c.kind === 'color') ?? all[0]!
  const start = (c: Changeable): Json => ruleStart(doc, c) ?? ''
  return (
    <Section title="Rules" closed={rules.length === 0}>
      {rules.map((r, i) => {
        const changes = isObject(r['set']) ? r['set'] : {}
        const left = all.filter((c) => !(c.key in changes))
        return (
          <div key={i} className="rule">
            <div className="rule-head">
              <span>If</span>
              <IconButton icon="up" size={13} label={`Rule ${i + 1}: earlier`} disabled={i === 0} onClick={() => move(i, -1)} />
              <IconButton icon="down" size={13} label={`Rule ${i + 1}: later`} disabled={i === rules.length - 1} onClick={() => move(i, 1)} />
              <IconButton icon="close" size={13} label={`Remove rule ${i + 1}`} onClick={() => write(rules.filter((_, j) => j !== i))} />
            </div>
            <Condition always={false} label={`Rule ${i + 1}, if`} value={String(r['if'] ?? 'pressed')} onChange={(v) => put(i, { if: v ?? 'pressed' })} />
            <span className="then">then</span>
            {Object.entries(changes).map(([key, v]) => {
              const c = all.find((x) => x.key === key)
              const name = (c?.label ?? key).toLowerCase()
              return (
                <Row key={key} label={c?.label ?? key}>
                  {c && <ChangeField c={c} label={`Rule ${i + 1}, ${name}`} value={v} onChange={(x) => put(i, { set: { ...changes, [key]: x ?? v } })} />}
                  <IconButton
                    icon="close"
                    size={13}
                    label={`Rule ${i + 1}: leave ${name} as it is`}
                    disabled={Object.keys(changes).length === 1}
                    onClick={() => put(i, { set: Object.fromEntries(Object.entries(changes).filter(([k]) => k !== key)) as JsonObject })}
                  />
                </Row>
              )
            })}
            {left.length > 0 && (
              <Popover label={`Rule ${i + 1}: change something else as well`} className="add" face={<><Icon name="plus" size={14} /> Also change</>} width={180}>
                {(close) =>
                  left.map((c) => (
                    <button
                      key={c.key}
                      className="popover-action"
                      onClick={() => {
                        put(i, { set: { ...changes, [c.key]: start(c) } })
                        close()
                      }}
                    >
                      {c.label}
                    </button>
                  ))
                }
              </Popover>
            )}
          </div>
        )
      })}
      <Popover label="Add a rule" className="add" face={<><Icon name="plus" size={14} /> Add a rule</>} width={230}>
        {(close) => (
          <FirstCondition
            onPick={(c) => {
              write([...rules, { if: c, set: { [first.key]: start(first) } }])
              close()
              requestAnimationFrame(() => [...document.querySelectorAll('.rule')].at(-1)?.scrollIntoView({ block: 'nearest' }))
            }}
          />
        )}
      </Popover>
      {rules.length > 1 && <p className="note">If several hold at once, the last one that changes a property decides.</p>}
    </Section>
  )
}

/** What a new rule depends on: something usual, or any data. */
function FirstCondition({ onPick }: { onPick: (condition: string) => void }) {
  const [other, setOther] = useState(false)
  if (other) return <DataList onPick={(key, _, kind) => onPick(firstCondition(key, kind))} />
  return (
    <>
      {CONDITIONS.map((c) => (
        <button key={c.text} className="popover-action" onClick={() => onPick(c.text)}>
          {c.label}
        </button>
      ))}
      <button className="popover-action" onClick={() => setOther(true)}>
        Something else …
      </button>
    </>
  )
}

/** The field for what a rule sets. */
function ChangeField({ c, value, onChange, label }: { c: Changeable; value: Json | undefined; onChange: (v: Json | undefined) => void; label: string }) {
  switch (c.kind) {
    case 'color':
      return <ColorField label={label} value={value} none={false} onChange={onChange} />
    case 'stroke':
      return <ColorField label={label} value={isObject(value) ? getIn(value, ['color']) : undefined} none={false} onChange={(v) => onChange(v === undefined ? undefined : { color: v })} />
    case 'text':
      return <TextField label={label} value={value} onChange={(v) => onChange(v ?? '')} />
    case 'icon':
      return <IconPicker label={label} value={value} onChange={onChange} folder={c.key === 'src' ? 'images' : 'icons'} />
    case 'offset': {
      const at = Array.isArray(value) ? value : [0, 0]
      return (
        <>
          <NumberField label={`${label}, to the right`} value={at[0]} onChange={(v) => onChange([v ?? 0, at[1] ?? 0])} />
          <NumberField label={`${label}, downwards`} value={at[1]} onChange={(v) => onChange([at[0] ?? 0, v ?? 0])} />
        </>
      )
    }
    default: {
      const most = c.key === 'rotate' ? 3600 : c.kind === 'level' || c.key === 'opacity' ? 1 : 100
      return (
        <Bindable label={label} kinds={['number']} value={value} onChange={(v) => onChange(v ?? ruleStart(studio.editor!.doc, c))}>
          <NumberField label={label} value={value} min={c.key === 'rotate' ? -3600 : 0} max={most} step={c.key === 'rotate' ? 5 : 0.05} onChange={onChange} />
        </Bindable>
      )
    }
  }
}
