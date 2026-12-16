import { SCREENS, screenLabel, type Frame } from '@opendashboard/studio-core'
import { useEffect, useMemo, useRef, useState } from 'react'
import { IconButton, Switch } from './fields.tsx'
import { drawPage, later } from './small.ts'
import { studio, useStudio, type KnownDevice } from './studio.ts'

/** The open page on every screen at once, or in every palette. A click goes on working there. */
export function Compare() {
  const s = useStudio()
  const [by, setBy] = useState('screens')
  const e = s.editor
  if (!e) return null
  const palettes = s.frame?.theme.palettes ?? []
  const page = e.target.kind === 'page' ? e.target.id : e.doc.start
  const now = s.devices.find((d) => d.id === s.device) ?? s.devices[0]!
  const classes = SCREENS.filter((c) => s.devices.some((d) => screenOf(d) === c.id))
  const cell = (d: KnownDevice, palette: string | null, label: string, current: boolean) => (
    <Cell
      key={`${d.id} ${palette}`}
      page={page}
      device={d}
      palette={palette}
      label={label}
      current={current}
      hints={(s.hints ?? []).filter((p) => p.message.includes(`${d.width} × ${d.height}`)).length}
      onOpen={() => {
        if (by === 'screens') studio.setDevice(d.id)
        else studio.setSettings({ palette })
        studio.set({ mode: 'edit' })
      }}
    />
  )
  return (
    <div className="compare" data-testid="compare">
      <header>
        {palettes.length > 1 && <Switch label="Compare" value={by} options={[['screens', 'Screens', 'The page on every screen'], ['palettes', 'Palettes', 'The page in every palette']]} onChange={setBy} />}
        <span className="note">Click one to go on working there.</span>
        <IconButton icon="close" label="Close the comparison" onClick={() => studio.set({ mode: 'edit' })} />
      </header>
      {by === 'screens' || palettes.length < 2 ? (
        classes.map((c) => (
          <section key={c.id}>
            <h3>
              {screenLabel(c.id)} <span className="note">{c.about}</span>
            </h3>
            <div className="compare-row">{s.devices.filter((d) => screenOf(d) === c.id).map((d) => cell(d, s.settings.palette, d.label, d.id === s.device))}</div>
          </section>
        ))
      ) : (
        <div className="compare-row">{palettes.map((p) => cell(now, p.id, p.label, p.id === s.settings.palette))}</div>
      )}
    </div>
  )
}

const screenOf = (d: KnownDevice) => studio.getState().frame?.theme.screenFor(d.width, d.height) ?? ''

/** Physically larger screens are shown larger, as far as there is room. */
const widthOf = (d: KnownDevice) => Math.round(Math.sqrt((d.width / d.height) * 64_000) * Math.min(1.25, Math.max(0.8, d.inches / 10)))

function Cell({ page, device, palette, label, current, hints, onOpen }: { page: string; device: KnownDevice; palette: string | null; label: string; current: boolean; hints: number; onOpen: () => void }) {
  const s = useStudio()
  const canvas = useRef<HTMLCanvasElement>(null)
  const [frame, setFrame] = useState<Frame | null | undefined>(undefined)
  const settings = useMemo(() => ({ ...s.settings, width: device.width, height: device.height, screen: '', palette }), [s.settings, device, palette])
  const doc = s.editor!.doc
  useEffect(() => {
    let wanted = true
    later(() => {
      if (wanted && canvas.current) setFrame(drawPage(canvas.current, { kind: 'page', id: page }, doc, settings, 'compare'))
    })
    return () => void (wanted = false)
  }, [page, doc, settings, s.pictures])
  return (
    <button className="compare-cell" aria-current={current || undefined} aria-label={`Work on ${label}`} style={{ width: widthOf(device) }} onClick={onOpen}>
      <canvas ref={canvas} style={{ aspectRatio: `${device.width} / ${device.height}` }} />
      <span>
        {label}
        <small>{frame === null ? 'cannot be shown' : hints > 0 ? `${hints} ${hints === 1 ? 'hint' : 'hints'}` : ''}</small>
      </span>
    </button>
  )
}
