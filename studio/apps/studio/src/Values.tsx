import type { KeyInfo } from 'opendashboard-engine'
import { useState } from 'react'
import { CATALOG, Choice, IconButton, QuantityField } from './fields.tsx'
import { studio, useStudio } from './studio.ts'

/** Data a number or a switch can be set for. Lists and pictures come from the scenario alone. */
const SETTABLE = CATALOG.filter((k) => ['number', 'boolean', 'text'].includes(k.kind))

/** Values the author sets by hand, to see how the theme looks at 200 km/h or without a connection. */
export function Values() {
  const s = useStudio()
  const { values } = s.settings
  const [find, setFind] = useState('')
  const set = (key: string, v: number | string | boolean | null) => studio.setSettings({ values: { ...values, [key]: v } })
  const unset = (key: string) => studio.setSettings({ values: Object.fromEntries(Object.entries(values).filter(([k]) => k !== key)) })
  const words = find.toLowerCase().split(/\s+/).filter(Boolean)
  const used = new Set(s.checked.use?.keys ?? [])
  const left = SETTABLE.filter((k) => !(k.key in values) && (words.length > 0 ? words.every((w) => `${k.key} ${k.label} ${k.group}`.toLowerCase().includes(w)) : used.has(k.key)))
  const start = (k: KeyInfo) => {
    const now = s.frame?.session.read(`{{ ${k.key} }}`) ?? ''
    if (k.kind === 'boolean') return now !== 'true'
    if (k.kind === 'text') return now || 'Text'
    return Number.isFinite(Number(now)) && now !== '' ? Number(now) : 0
  }
  return (
    <div className="values">
      {Object.entries(values).map(([key, v]) => {
        const k = CATALOG.find((x) => x.key === key)
        if (!k) return null
        return (
          <div key={key} className="value">
            <span title={key}>{k.label}</span>
            {v === null ? (
              <span className="note">No value</span>
            ) : k.kind === 'boolean' ? (
              <Choice label={k.label} value={String(v)} options={[['true', 'Yes'], ['false', 'No']]} onChange={(x) => set(key, x === 'true')} />
            ) : k.kind === 'text' ? (
              <input className="field" aria-label={k.label} value={String(v)} onChange={(e) => set(key, e.target.value)} />
            ) : (
              <QuantityField label={k.label} quantity={k.quantity} value={Number(v)} onChange={(x) => set(key, x)} />
            )}
            <IconButton icon={v === null ? 'data' : 'hidden'} size={14} label={v === null ? `${k.label}: give it a value` : `${k.label}: as if the car did not say`} onClick={() => set(key, v === null ? start(k) : null)} />
            <IconButton icon="close" size={14} label={`${k.label}: back to the invented value`} onClick={() => unset(key)} />
          </div>
        )
      })}
      <input className="field" placeholder="Search for a value to set" aria-label="Search for a value to set" value={find} onChange={(e) => setFind(e.target.value)} />
      <div className="data-scroll">
        {words.length === 0 && left.length > 0 && <h4>Used by this theme</h4>}
        {left.slice(0, 60).map((k) => (
          <button key={k.key} className="data-item" title={k.key} onClick={() => set(k.key, start(k))}>
            <span>{k.label}</span>
            <b>{k.example ? (s.frame?.session.read(`{{ ${k.example} }}`) ?? '') : ''}</b>
          </button>
        ))}
        {left.length === 0 && <p className="note">{words.length > 0 ? 'Nothing found' : 'The theme uses no other values.'}</p>}
      </div>
      {Object.keys(values).length > 0 && (
        <button className="popover-action" onClick={() => studio.setSettings({ values: {} })}>
          Forget all of them
        </button>
      )}
      <p className="note">Only for this preview, also under “Try it”.</p>
    </div>
  )
}
