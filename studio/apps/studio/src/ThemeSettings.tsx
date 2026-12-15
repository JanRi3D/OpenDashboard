import { chooseApp, chosenApps, getIn, isObject, setStyleProperty, setTokenColor, tokenColor, type Json, type JsonObject } from '@opendashboard/studio-core'
import { useState } from 'react'
import { Choice, ColorField, Field, HexField, IconButton, NumberField, Popover, Row, Section, Swatch, Switch } from './fields.tsx'
import { FileButton } from './LeftPanel.tsx'
import { studio, useStudio } from './studio.ts'

/** What can be set while nothing is selected: the page, and what the whole theme shares. */
export function ThemeSettings() {
  const s = useStudio()
  if (!s.editor) return null
  const { doc, target } = s.editor
  const e = studio.editor!
  const manifest = doc.manifest
  const text = (k: string) => (typeof manifest[k] === 'string' ? (manifest[k] as string) : '')
  const setManifest = (k: string, v: Json | undefined) => e.edit('Change theme details', (d) => d.set('manifest.json', [k], v), { merge: `manifest:${k}` })
  const authors = Array.isArray(manifest['authors']) ? manifest['authors'].flatMap((a) => (isObject(a) && typeof a['name'] === 'string' ? [a['name']] : [])).join(', ') : ''
  return (
    <div className="properties" data-testid="theme-settings">
      <div className="prop-head">
        <strong>{target.kind === 'component' ? 'Module' : 'Theme'}</strong>
      </div>
      {target.kind === 'component' ? <ComponentDetails name={target.name} /> : <PageDetails />}
      <Colours />
      <Styles />
      <DayNight />
      <MyApps />
      <Section title="About the theme" closed>
        <Row label="Name">
          <Field label="Name of the theme" value={text('name')} onChange={(t) => (t.trim() ? setManifest('name', t) : false)} />
        </Row>
        <Row label="Version">
          <Field label="Version" value={text('version')} onChange={(t) => (/^\d+\.\d+\.\d+$/.test(t) ? setManifest('version', t) : false)} />
        </Row>
        <Row label="Made by">
          <Field label="Made by" value={authors} onChange={(t) => setManifest('authors', t.trim() ? [{ name: t }] : undefined)} />
        </Row>
        <Row label="Licence">
          <Field label="Licence" value={text('license')} placeholder="none named" onChange={(t) => setManifest('license', t.trim() || undefined)} />
        </Row>
        <Row label="Description" wide>
          <Field label="Description" lines={3} value={text('description')} onChange={(t) => setManifest('description', t || undefined)} />
        </Row>
        <Row label="Id">
          <code className="id" title="The launcher treats files with the same id as versions of the same theme.">
            {text('id')}
          </code>
        </Row>
      </Section>
    </div>
  )
}

function PageDetails() {
  const s = useStudio()
  const { doc, target } = s.editor!
  if (target.kind !== 'page') return null
  const page = doc.pages.find((p) => p.id === target.id)
  const root = studio.rootId()
  const entry = root ? studio.editor!.entry(root) : null
  const shell = doc.shellFile
  const ground = shell ? doc.json(shell)?.['fill'] : undefined
  return (
    <Section title={page ? `Page “${page.name}”` : 'Page'}>
      <Row label="Background">
        <ColorField label="Background of this page" value={entry?.node['fill']} onChange={(v) => entry && studio.editor!.edit('Change background', (d) => d.setNode(entry.id, ['fill'], v), { merge: 'page:fill' })} />
      </Row>
      {shell && (
        <Row label="Behind all pages">
          <ColorField label="Background of all pages" value={ground} onChange={(v) => studio.editor!.edit('Change background', (d) => d.set(shell, ['fill'], v), { merge: 'shell:fill' })} />
        </Row>
      )}
      <p className="note">Select something on the canvas to change it. Double-click goes inside.</p>
    </Section>
  )
}

function ComponentDetails({ name }: { name: string }) {
  const { doc } = useStudio().editor!
  const file = doc.componentFile(name)
  const def = doc.json(file) ?? {}
  const params = isObject(def['params']) ? def['params'] : {}
  const set = (path: (string | number)[], v: Json | undefined) => studio.editor!.edit('Change module', (d) => d.set(file, path, v), { merge: `component:${path.join('.')}` })
  return (
    <Section title="This module">
      <Row label="Name">
        <Field label="Name of the module" value={String(def['name'] ?? name)} onChange={(t) => (t.trim() ? set(['name'], t) : false)} />
      </Row>
      <Row label="Description" wide>
        <Field label="Description" lines={2} value={String(def['description'] ?? '')} onChange={(t) => set(['description'], t || undefined)} />
      </Row>
      {Object.entries(params).map(([p, v]) => {
        const label = String(getIn(v, ['label']) ?? p)
        return (
          <Row key={p} label={label}>
            <Field label={`What “${label}” is called`} value={label} onChange={(t) => (t.trim() ? set(['params', p, 'label'], t) : false)} />
          </Row>
        )
      })}
      <p className="note">{Object.keys(params).length > 0 ? 'The fields above are the settings of the module; what is inside uses them as props.name.' : 'This module has no settings of its own.'} Changes apply everywhere the module is used.</p>
    </Section>
  )
}

function paletteList(theme: JsonObject): [string, string][] {
  const p = theme['palettes']
  return isObject(p) ? Object.entries(p).map(([id, v]) => [id, isObject(v) && typeof v['label'] === 'string' ? v['label'] : id]) : []
}

function Colours() {
  const s = useStudio()
  const { doc } = s.editor!
  const palettes = paletteList(doc.theme)
  const [asked, setScope] = useState<'all' | 'one' | null>(null)
  const modes = doc.theme['modes']
  const shown = s.settings.palette ?? (isObject(modes) ? String(modes[s.settings.night ? 'night' : 'day'] ?? '') : '')
  const label = palettes.find(([id]) => id === shown)?.[1] ?? shown
  const tokens = s.frame?.theme.colorTokens ?? []
  // Until something else is asked for: the colours that are seen on the canvas.
  const scope = asked ?? (shown && tokens.some((t) => tokenColor(doc, t, shown).own) ? 'one' : 'all')
  const palette = scope === 'one' && shown ? shown : null
  const [name, setName] = useState('')
  const e = studio.editor!
  return (
    <Section title="Colours">
      {palettes.length > 0 && (
        <Switch
          label="Which colours"
          value={scope}
          options={[['all', 'Basic colours', 'The colours every palette starts from'], ['one', `Only “${label}”`, `Colours of the palette ${label} alone`]]}
          onChange={(v) => setScope(v as 'all' | 'one')}
        />
      )}
      <div className="token-list">
        {tokens.map((t) => {
          const { value, own } = tokenColor(doc, t, palette)
          const covered = palette === null && shown && tokenColor(doc, t, shown).own
          return (
            <div key={t} className="token">
              <Popover
                label={`Colour ${t}`}
                className="color-button"
                face={
                  <>
                    <Swatch color={value} />
                    <span>{t}</span>
                    {covered && <em title={`The palette ${label}, which is shown now, has a colour of its own here`}>own in {label}</em>}
                  </>
                }
              >
                {() => <HexField color={value} onChange={(v) => setTokenColor(e, t, palette, v)} />}
              </Popover>
              {palette && own && <IconButton icon="undo" label={`${t}: back to the basic colour`} onClick={() => setTokenColor(e, t, palette, undefined)} />}
            </div>
          )
        })}
      </div>
      <form
        className="add-form"
        onSubmit={(x) => {
          x.preventDefault()
          const n = name.trim()
          if (!/^[A-Za-z][A-Za-z0-9_-]*$/.test(n) || tokens.includes(n)) return studio.say('A colour needs a new name of letters, digits and hyphens', true)
          setTokenColor(e, n, null, '#808080')
          setName('')
        }}
      >
        <input className="field" placeholder="Name of a new colour" aria-label="Name of a new colour" value={name} onChange={(x) => setName(x.target.value)} />
        <button className="secondary" disabled={!name.trim()}>
          Add
        </button>
      </form>
      <p className="note">Everything that uses a colour changes with it.</p>
    </Section>
  )
}

function Styles() {
  const s = useStudio()
  const { doc } = s.editor!
  const styles = getIn(doc.theme, ['tokens', 'type'])
  const fonts = s.frame?.theme.fonts ?? []
  const families = [...new Set(fonts.map((f) => f.family))]
  const [name, setName] = useState('')
  const e = studio.editor!
  if (!isObject(styles)) return null
  return (
    <Section title="Text styles">
      {Object.entries(styles).map(([id, v]) => {
        if (!isObject(v)) return null
        const weights = fonts.filter((f) => f.family === v['font']).map((f) => f.weight)
        const set = (k: string, x: Json | undefined) => setStyleProperty(e, id, k, x)
        return (
          <details key={id} className="style">
            <summary>
              <b>{id}</b>
              <span>
                {String(v['font'])} {String(v['weight'] ?? 400)}, {String(v['size'])}
              </span>
            </summary>
            <Row label="Font">
              <Choice label={`Font of ${id}`} value={String(v['font'] ?? '')} options={families.map((f) => [f, f] as const)} onChange={(x) => changeFont(id, x, Number(v['weight'] ?? 400))} />
            </Row>
            <Row label="Weight">
              <Choice label={`Weight of ${id}`} value={String(v['weight'] ?? 400)} options={weights.map((w) => [String(w), String(w)] as const)} onChange={(x) => set('weight', Number(x))} />
            </Row>
            <Row label="Size">
              <NumberField label={`Size of ${id}`} value={v['size']} min={4} max={400} onChange={(x) => x !== undefined && set('size', x)} />
            </Row>
            <Row label="Line height">
              <NumberField label={`Line height of ${id}`} value={v['lineHeight']} placeholder="1.2" min={0.5} max={4} step={0.05} onChange={(x) => set('lineHeight', x)} />
            </Row>
            <Row label="Letter spacing">
              <NumberField label={`Letter spacing of ${id}`} value={v['tracking']} placeholder="0" min={-0.5} max={2} step={0.005} onChange={(x) => set('tracking', x)} />
            </Row>
            <Row label="Digits">
              <Choice label={`Digits of ${id}`} value={String(v['digits'] ?? 'proportional')} options={[['proportional', 'Natural widths'], ['tabular', 'Equal widths']]} onChange={(x) => set('digits', x === 'proportional' ? undefined : x)} />
            </Row>
          </details>
        )
      })}
      <form
        className="add-form"
        onSubmit={(x) => {
          x.preventDefault()
          const n = name.trim()
          if (!/^[A-Za-z][A-Za-z0-9_-]*$/.test(n) || n in styles) return studio.say('A text style needs a new name of letters, digits and hyphens', true)
          const first = Object.values(styles).find(isObject)
          e.edit('Add text style', (d) => d.set('theme.json', ['tokens', 'type', n], { ...(first ?? {}), size: 28 } as JsonObject))
          setName('')
        }}
      >
        <input className="field" placeholder="Name of a new text style" aria-label="Name of a new text style" value={name} onChange={(x) => setName(x.target.value)} />
        <button className="secondary" disabled={!name.trim()}>
          Add
        </button>
      </form>
    </Section>
  )
}

/** Another font may not come in the same weight; the nearest one is taken. */
function changeFont(style: string, family: string, weight: number) {
  const weights = (studio.getState().frame?.theme.fonts ?? []).filter((f) => f.family === family).map((f) => f.weight)
  const nearest = weights.reduce((a, b) => (Math.abs(b - weight) < Math.abs(a - weight) ? b : a), weights[0] ?? weight)
  studio.editor!.edit('Change font', (d) => {
    d.set('theme.json', ['tokens', 'type', style, 'font'], family)
    d.set('theme.json', ['tokens', 'type', style, 'weight'], nearest)
  })
}

function DayNight() {
  const s = useStudio()
  const { doc } = s.editor!
  const palettes = paletteList(doc.theme)
  if (palettes.length < 2) return null
  const modes = isObject(doc.theme['modes']) ? doc.theme['modes'] : {}
  return (
    <Section title="Day and night" closed>
      {(['day', 'night'] as const).map((m) => (
        <Row key={m} label={m === 'day' ? 'By day' : 'At night'}>
          <Choice label={m === 'day' ? 'Palette by day' : 'Palette at night'} value={String(modes[m] ?? palettes[0]![0])} options={palettes} onChange={(v) => studio.editor!.edit('Change day and night', (d) => d.set('theme.json', ['modes', m], v))} />
        </Row>
      ))}
      <p className="note">In the car people can choose other palettes for themselves.</p>
    </Section>
  )
}

/** Which app a place holds. Not part of the theme: it is kept apart and only exported for the author's own car. */
export function AppChoice({ place }: { place: string }) {
  const s = useStudio()
  const now = chosenApps(s.editor!.doc).get(place)
  const apps = [...studio.apps].sort((a, b) => a.label.localeCompare(b.label))
  if (now && !apps.some((a) => a.package === now.package)) apps.unshift(now)
  return (
    <Choice
      label={`App for ${readable(place)}`}
      value={now?.package ?? ''}
      options={[['', 'Chosen in the car'], ...apps.map((a) => [a.package, a.label] as const)]}
      onChange={(v) => chooseApp(studio.editor!, place, apps.find((a) => a.package === v) ?? null)}
    />
  )
}

/** `home.1` becomes "Home 1", as in the launcher. */
const readable = (place: string) => {
  const t = place.split(/[._-]/).join(' ')
  return t.slice(0, 1).toUpperCase() + t.slice(1)
}

function MyApps() {
  const s = useStudio()
  const chosen = chosenApps(s.editor!.doc)
  const places = [...new Set([...(s.checked.use?.appSlots ?? []), ...chosen.keys()])].sort((a, b) => a.localeCompare(b, 'en', { numeric: true }))
  if (places.length === 0) return null
  const known = studio.apps.length > 0
  return (
    <Section title="My apps" closed>
      {(known ? places : places.filter((p) => chosen.has(p))).map((p) => (
        <Row key={p} label={readable(p)}>
          <AppChoice place={p} />
        </Row>
      ))}
      {!known && (
        <FileButton className="secondary" accept=".oddevice" label="Open a device file" onFiles={(f) => f[0] && void studio.openFile(f[0])}>
          Open a device file
        </FileButton>
      )}
      <p className="note">
        {known
          ? 'For your own car. You decide at each export whether they go along.'
          : 'To choose the apps for shortcuts here, open the file that the launcher writes under Diagnostics, “Save a description of this device”. Without it, they are chosen in the car.'}
      </p>
    </Section>
  )
}
