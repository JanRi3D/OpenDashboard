import { SCREENS, chooseApp, chosenApps, isObject, ownLayout, screenLabel, setOwnLayout, setScreenClass, type Json } from '@opendashboard/studio-core'
import { Check, Choice, ColorField, Field, Row, Section } from './fields.tsx'
import { FileButton } from './LeftPanel.tsx'
import { ModuleDetails } from './Settings.tsx'
import { studio, useStudio } from './studio.ts'
import { Colours, Motions, Options, Palettes, Shadows, Sizes, States, Styles } from './Tokens.tsx'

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
      {target.kind === 'component' ? <ModuleDetails name={target.name} /> : <PageDetails />}
      <Colours />
      <Palettes />
      <Styles />
      <Sizes />
      <Shadows />
      <Motions />
      <Options />
      <States />
      <Screens />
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
        <ColorField gradients label="Background of this page" value={entry?.node['fill']} onChange={(v) => entry && studio.editor!.edit('Change background', (d) => d.setNode(entry.id, ['fill'], v), { merge: 'page:fill' })} />
      </Row>
      {shell && (
        <Row label="Behind all pages">
          <ColorField gradients label="Background of all pages" value={ground} onChange={(v) => studio.editor!.edit('Change background', (d) => d.set(shell, ['fill'], v), { merge: 'shell:fill' })} />
        </Row>
      )}
      {page && doc.screens.length > 1 && (
        <Check value={ownLayout(doc, page.id, s.editor!.screen) !== null} onChange={(v) => setOwnLayout(studio.editor!, page.id, s.editor!.screen, v)}>
          A layout of its own on {screenLabel(s.editor!.screen)} screens
        </Check>
      )}
      <p className="note">Select something on the canvas to change it. Double-click goes inside.</p>
    </Section>
  )
}

/** The kinds of screens the theme is made for. Others show the layout that comes closest. */
function Screens() {
  const { doc } = useStudio().editor!
  const supported = new Set(doc.screens.map((x) => x.id))
  return (
    <Section title="Screens" closed>
      {SCREENS.map((c) => (
        <div key={c.id}>
          <Check value={supported.has(c.id)} onChange={(v) => (v || supported.size > 1 ? setScreenClass(studio.editor!, c.id, v) : studio.say('A theme needs at least one kind of screen.', true))}>
            {c.label}
          </Check>
          <p className="note indented">{c.about}</p>
        </div>
      ))}
      <p className="note">A screen no layout is made for shows one of the others, usually not well. “Compare” above the canvas shows the page on all of them.</p>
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
