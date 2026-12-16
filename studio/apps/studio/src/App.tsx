import { Preview, chosenApps, differences, getIn, importPackage, isObject, ownLayout, sameAsOthers, screenLabel, setOwnLayout, type ThemeDocument } from '@opendashboard/studio-core'
import { sampleScenarios } from 'opendashboard-engine'
import { useEffect, useRef, useState } from 'react'
import { Compare } from './Compare.tsx'
import { Check, Choice, IconButton, NumberField, Popover, Row, Switch } from './fields.tsx'
import { Icon } from './icons.tsx'
import { installKeys } from './keys.ts'
import { FileButton, LeftPanel } from './LeftPanel.tsx'
import { BringDialog, DialogFrame, ExportModulesDialog, ModuleDialog, PageDialog } from './Modules.tsx'
import { Problems, ProblemsButton } from './Problems.tsx'
import { componentLabel, nodeName, Properties } from './Properties.tsx'
import { drawPage, later } from './small.ts'
import { Stage, zoomView } from './Stage.tsx'
import { studio, useStudio } from './studio.ts'
import { ThemeSettings } from './ThemeSettings.tsx'
import { TryStage } from './TryStage.tsx'
import { Values } from './Values.tsx'

const SCENARIOS = sampleScenarios().map((s) => [s.id, s.label] as const)

export function App() {
  const s = useStudio()
  useEffect(() => installKeys(), [])
  useEffect(() => {
    document.title = s.project ? `${s.project.name}, OpenDashboard Studio` : 'OpenDashboard Studio'
  }, [s.project?.name])
  if (s.busy) return null
  return (
    <div
      className="app"
      onDragOver={(e) => e.dataTransfer.types.includes('Files') && e.preventDefault()}
      onDrop={(e) => {
        const f = e.dataTransfer.files[0]
        if (!f) return
        e.preventDefault()
        void studio.openFile(f)
      }}
    >
      {s.project ? <Workbench /> : <Start />}
      {s.message && (
        <div className={s.message.error ? 'message error' : 'message'} role={s.message.error ? 'alert' : 'status'}>
          {s.message.text}
          {s.message.error && <IconButton icon="close" label="Close" onClick={() => studio.set({ message: null })} />}
        </div>
      )}
      {s.project && <Dialogs />}
    </div>
  )
}

function Dialogs() {
  const { dialog } = useStudio()
  switch (dialog?.kind) {
    case 'errors':
      return <ExportDialog />
    case 'apps':
      return <AppsDialog />
    case 'saveModule':
      return <ModuleDialog from="selection" />
    case 'newModule':
      return <ModuleDialog from="nothing" />
    case 'exportModules':
      return <ExportModulesDialog />
    case 'newPage':
      return <PageDialog />
    case 'bring':
      return <BringDialog from={dialog.from} file={dialog.file} />
    default:
      return null
  }
}

// ------------------------------------------------------------------------------------------------ projects

/** The themes to start from, each with a character of its own. */
const TEMPLATES: readonly (readonly [string, string, string])[] = [
  ['minimal-black', 'Minimal Black', 'Quiet and flat, large type. The theme the launcher brings along'],
  ['night-flight', 'Night Flight', 'Futuristic: thin lines, light on dark blue, rings and level lines'],
  ['classic-dials', 'Classic Dials', 'Analog: two round instruments with needles, and a clock with hands'],
]

const loaded = new Map<string, Promise<ThemeDocument>>()

function template(name: string): Promise<ThemeDocument> {
  let t = loaded.get(name)
  if (!t) {
    t = load(name)
    loaded.set(name, t)
    t.catch(() => loaded.delete(name))
  }
  return t
}

async function load(name: string): Promise<ThemeDocument> {
  const r = await fetch(`./templates/${name}.odtheme`)
  const { doc } = importPackage(new Uint8Array(await r.arrayBuffer()))
  if (!doc) throw new Error('The template cannot be read')
  return doc
}

/** The default theme with nothing on its start page: the dock stays, so that apps and settings can be reached. */
function emptied(doc: ThemeDocument): ThemeDocument {
  const page = doc.pages.find((p) => p.id === doc.start)
  const root = page ? getIn(doc.json(page.src), ['root']) : null
  if (!page || !isObject(root)) return doc
  return doc.with(new Map([[page.src, { ...doc.json(page.src)!, root: { ...root, children: [] } }]]))
}

function Start() {
  const s = useStudio()
  const begin = async (from: string, empty: boolean) => {
    try {
      const doc = await template(from)
      await studio.create(empty ? emptied(doc) : doc, 'My dashboard')
    } catch {
      studio.say('The template could not be loaded. Is the Studio opened through a web server?', true)
    }
  }
  return (
    <main className="start">
      <div className="start-inner">
        <h1>OpenDashboard Studio</h1>
        <p>Design a dashboard for your car’s head unit, then open the exported file there with the OpenDashboard launcher.</p>
        <div className="templates">
          {TEMPLATES.map(([id, label, about]) => (
            <button key={id} onClick={() => void begin(id, false)}>
              <TemplatePicture name={id} />
              <b>Start with {label}</b>
              <span>{about}</span>
            </button>
          ))}
        </div>
        <div className="starts">
          <button onClick={() => void begin('minimal-black', true)}>
            <b>Start with an empty page</b>
            <span>The colours, fonts, modules and dock of Minimal Black, but nothing on the first page yet</span>
          </button>
          <FileButton className="" accept=".odtheme,.zip" label="Open a theme file" onFiles={(f) => f[0] && void studio.openFile(f[0])}>
            <b>Open a theme file</b>
            <span>An .odtheme file, also by dropping it here</span>
          </FileButton>
        </div>
        {s.projects.length > 0 && (
          <>
            <h2>Your projects</h2>
            <ul className="projects">
              {s.projects.map((p) => (
                <li key={p.id}>
                  <button onClick={() => void studio.openProject(p.id)}>
                    <b>{p.name}</b>
                    <span>{new Date(p.changed).toLocaleString('en', { dateStyle: 'medium', timeStyle: 'short' })}</span>
                  </button>
                  <Popover label={`Delete ${p.name}`} className="icon-button" face={<Icon name="trash" />} width={240}>
                    {(close) => (
                      <div className="confirm">
                        <p>Delete “{p.name}” from this browser? This cannot be undone.</p>
                        <button
                          className="danger"
                          onClick={() => {
                            close()
                            void studio.remove(p.id)
                          }}
                        >
                          Delete
                        </button>
                      </div>
                    )}
                  </Popover>
                </li>
              ))}
            </ul>
            <p className="note">Projects are kept in this browser only. Export a theme to have it as a file.</p>
          </>
        )}
      </div>
    </main>
  )
}

function TemplatePicture({ name }: { name: string }) {
  const s = useStudio()
  const canvas = useRef<HTMLCanvasElement>(null)
  useEffect(() => {
    let wanted = true
    template(name).then(
      (doc) =>
        later(() => {
          if (!wanted || !canvas.current) return
          // An own engine, which knows the places for apps and fills them with examples.
          const preview = new Preview()
          preview.check(doc)
          drawPage(canvas.current, { kind: 'page', id: doc.start }, doc, { ...s.settings, width: 1920, height: 720, palette: null, choices: [] }, preview)
        }),
      () => undefined,
    )
    return () => void (wanted = false)
  }, [name, s.pictures])
  return <canvas ref={canvas} />
}

// ------------------------------------------------------------------------------------------------ workbench

function Workbench() {
  const s = useStudio()
  const editing = s.mode === 'edit'
  return (
    <>
      <Toolbar />
      <div className={editing ? 'work' : 'work trying'}>
        {editing && <LeftPanel />}
        <div className="middle">
          {s.mode !== 'try' && <Bar />}
          {s.mode === 'try' ? <TryStage /> : s.mode === 'compare' ? <Compare /> : <Stage />}
          {s.problemsOpen && <Problems />}
        </div>
        {editing && <RightPanel />}
      </div>
    </>
  )
}

/** Where things are set. It starts at its top again when something of another kind is selected. */
function RightPanel() {
  const s = useStudio()
  const panel = useRef<HTMLElement>(null)
  const selected = s.editor && s.editor.selection.length > 0 ? studio.editor!.selected : []
  const kind = selected.length > 1 ? 'many' : selected[0] ? `${selected[0].type} ${String(selected[0].node['component'] ?? '')}` : JSON.stringify(s.editor?.target)
  useEffect(() => void panel.current?.scrollTo(0, 0), [kind])
  return (
    <aside className="panel right" ref={panel}>
      {selected.length > 0 ? <Properties /> : <ThemeSettings />}
    </aside>
  )
}

function Toolbar() {
  const s = useStudio()
  const e = s.editor
  if (!e) return null
  const { settings } = s
  const trying = s.mode === 'try'
  const palettes = s.frame?.theme.palettes ?? []
  const options = s.frame?.theme.options ?? []
  const byHand = Object.keys(settings.values).length
  const chosen = (id: string) => {
    const i = settings.choices.findIndex((c, n) => n % 2 === 0 && c === id)
    return i >= 0 ? settings.choices[i + 1]! : null
  }
  return (
    <header className="toolbar">
      <div className="tool-group">
        <button className="home" onClick={() => void studio.leave()} title="All projects" aria-label="All projects">
          <Icon name="left" />
        </button>
        <span className="project" title={s.saved ? 'Saved in this browser' : 'Saving …'}>
          {s.project!.name}
          <small data-testid="saved">{s.saved ? 'Saved' : 'Saving …'}</small>
        </span>
        {!trying && (
          <>
            <IconButton icon="undo" label={e.undoLabel ? `Undo: ${e.undoLabel} (Ctrl+Z)` : 'Nothing to undo'} disabled={!e.undoLabel} onClick={() => studio.editor!.undo()} />
            <IconButton icon="redo" label={e.redoLabel ? `Redo: ${e.redoLabel} (Ctrl+Shift+Z)` : 'Nothing to redo'} disabled={!e.redoLabel} onClick={() => studio.editor!.redo()} />
            <Popover label="History" className="icon-button" face={<Icon name="history" />} width={260}>
              {() => <Steps />}
            </Popover>
          </>
        )}
      </div>
      <div className="tool-group middle-tools">
        <Choice label="Screen" value={s.device} options={s.devices.map((d) => [d.id, d.label] as const)} onChange={(v) => studio.setDevice(v)} />
        <Popover label="Another screen size" className="icon-button" face={<Icon name="plus" />} width={248}>
          {(close) => <OtherScreen close={close} />}
        </Popover>
        {palettes.length > 1 && (
          <Choice label="Palette" value={settings.palette ?? ''} options={[['', 'Day and night'], ...palettes.map((p) => [p.id, p.label] as const)]} onChange={(v) => studio.setSettings({ palette: v || null })} />
        )}
        {palettes.length > 1 && settings.palette === null && <Choice label="Time of day" value={settings.night ? 'night' : 'day'} options={[['day', 'Day'], ['night', 'Night']]} onChange={(v) => studio.setSettings({ night: v === 'night' })} />}
        <Choice label="Data in the preview" value={settings.scenario} options={[...SCENARIOS, ['', 'No data']]} onChange={(v) => studio.setSettings({ scenario: v })} />
        <Popover label="Set values by hand" className={byHand > 0 ? 'icon-button active' : 'icon-button'} face={<Icon name="dial" />} width={330}>
          {() => <Values />}
        </Popover>
        <Popover label="More about the preview" className="icon-button" face={<Icon name="more" />}>
          {() => (
            <div className="more">
              {options.map((o) => (
                <Row key={o.id} label={o.label}>
                  <Choice
                    label={o.label}
                    value={chosen(o.id) ?? o.default}
                    options={o.choices.map((c) => [c.id, c.label] as const)}
                    onChange={(v) => studio.setSettings({ choices: [...settings.choices.flatMap((c, i, all) => (i % 2 === 0 && c !== o.id ? [c, all[i + 1]!] : [])), o.id, v] })}
                  />
                </Row>
              ))}
              <Row label="Language">
                <Choice label="Language" value={settings.language} options={[['en', 'English'], ...(s.frame?.theme.languages ?? []).filter((l) => l !== 'en').map((l) => [l, new Intl.DisplayNames(['en'], { type: 'language' }).of(l) ?? l] as const)]} onChange={(v) => studio.setSettings({ language: v })} />
              </Row>
              <Row label="Clock">
                <Choice label="Clock" value={settings.clock24 ? '24' : '12'} options={[['24', '24 hours'], ['12', '12 hours']]} onChange={(v) => studio.setSettings({ clock24: v === '24' })} />
              </Row>
              <Row label="Distances">
                <Choice label="Distances" value={settings.miles ? 'mi' : 'km'} options={[['km', 'Kilometres'], ['mi', 'Miles']]} onChange={(v) => studio.setSettings({ miles: v === 'mi' })} />
              </Row>
              <Row label="Temperature">
                <Choice label="Temperature" value={settings.fahrenheit ? 'f' : 'c'} options={[['c', 'Celsius'], ['f', 'Fahrenheit']]} onChange={(v) => studio.setSettings({ fahrenheit: v === 'f' })} />
              </Row>
              <p className="note">Only for this preview. In the car people choose these for themselves.</p>
            </div>
          )}
        </Popover>
      </div>
      <div className="tool-group">
        <ProblemsButton />
        <button className={trying ? 'secondary on' : 'secondary'} aria-pressed={trying} onClick={() => studio.set({ mode: trying ? 'edit' : 'try' })}>
          <Icon name={trying ? 'stop' : 'play'} size={14} />
          {trying ? 'Back to editing' : 'Try it'}
        </button>
        <FileButton className="secondary" accept=".odtheme,.odmodule,.zip,.oddevice" label="Open a theme, module or device file" onFiles={(f) => f[0] && void studio.openFile(f[0])}>
          Import
        </FileButton>
        <button className="primary" onClick={() => studio.export()}>
          Export
        </button>
      </div>
    </header>
  )
}

/** Every step since the project was opened, and the last ones from before. A click goes there. */
function Steps() {
  useStudio()
  const { past, future } = studio.editor!.steps
  const all = [...past, ...future]
  return (
    <div className="steps">
      <button aria-current={past.length === 0 || undefined} onClick={() => studio.editor!.goTo(0)}>
        {all.length === 0 ? 'Nothing was changed yet' : 'Before these changes'}
      </button>
      {all.map((label, i) => (
        <button key={i} className={i >= past.length ? 'undone' : ''} aria-current={i === past.length - 1 || undefined} onClick={() => studio.editor!.goTo(i + 1)}>
          {label}
        </button>
      ))}
    </div>
  )
}

function OtherScreen({ close }: { close: () => void }) {
  const { settings } = useStudio()
  const [width, setWidth] = useState(settings.width)
  const [height, setHeight] = useState(settings.height)
  const [inches, setInches] = useState(10)
  return (
    <div className="more">
      <Row label="Width">
        <NumberField label="Width in pixels" value={width} min={200} max={8000} onChange={(v) => typeof v === 'number' && setWidth(Math.round(v))} />
      </Row>
      <Row label="Height">
        <NumberField label="Height in pixels" value={height} min={200} max={8000} onChange={(v) => typeof v === 'number' && setHeight(Math.round(v))} />
      </Row>
      <Row label="Diagonal, inches">
        <NumberField label="Diagonal in inches" value={inches} min={3} max={30} step={0.5} onChange={(v) => typeof v === 'number' && setInches(v)} />
      </Row>
      <button
        className="primary"
        onClick={() => {
          studio.addDevice(width, height, inches)
          close()
        }}
      >
        Use this size
      </button>
      <p className="note">The launcher can save a description of your head unit under Diagnostics. Import that file to design for exactly that device.</p>
    </div>
  )
}

/** Where on the dashboard one is, and the zoom. */
function Bar() {
  const s = useStudio()
  const e = s.editor
  if (!e) return null
  const { doc, target } = e
  const scope = e.scope ? studio.editor!.entry(e.scope) : null
  const zoom = (factor: number) => {
    const r = document.querySelector('.stage')!.getBoundingClientRect()
    studio.set({ view: zoomView(s.view, factor, r.width / 2, r.height / 2) })
  }
  return (
    <div className="bar">
      {target.kind === 'component' ? (
        <>
          <button className="link" onClick={() => studio.back()}>
            <Icon name="left" size={13} /> Back to the dashboard
          </button>
          <span>Editing the module “{componentLabel(target.name)}”</span>
        </>
      ) : (
        <nav className="page-tabs" aria-label="Pages">
          {doc.pages.map((p) => (
            <button key={p.id} aria-current={p.id === target.id || undefined} onClick={() => studio.open({ kind: 'page', id: p.id })}>
              {p.name}
            </button>
          ))}
        </nav>
      )}
      {scope && (
        <button className="link" onClick={() => studio.editor!.select([scope.id], null)}>
          Inside “{typeof scope.node['name'] === 'string' ? scope.node['name'] : scope.id}”, leave
        </button>
      )}
      <span className="space" />
      {doc.screens.length > 1 && <ScreenChanges />}
      <IconButton icon="compare" label={s.mode === 'compare' ? 'Back to editing' : 'Compare: this page on every screen'} active={s.mode === 'compare'} onClick={() => studio.set({ mode: s.mode === 'compare' ? 'edit' : 'compare' })} />
      {s.mode === 'edit' && <div className="zoom">
        <button aria-label="Smaller" onClick={() => zoom(1 / 1.25)}>
          −
        </button>
        <button title="Actual size" onClick={() => zoom(1 / s.view.zoom)}>
          {Math.round(s.view.zoom * 100)} %
        </button>
        <button aria-label="Larger" onClick={() => zoom(1.25)}>
          +
        </button>
        <IconButton icon="fit" label="Show all of it (Shift+1)" onClick={() => studio.set({ view: { zoom: 0, x: 0, y: 0 } })} />
      </div>}
    </div>
  )
}

const KEYS: Record<string, string> = {
  box: 'place and size',
  visibleWhen: 'visibility',
  layout: 'arrangement',
  style: 'text style',
  fill: 'fill',
  stroke: 'line',
  radius: 'corners',
  padding: 'padding',
  color: 'colour',
  maxLines: 'lines',
}

/** Whether changes are for every screen or only for the kind that is shown, and what is different there already. */
function ScreenChanges() {
  const s = useStudio()
  const { doc, target, screen, only } = s.editor!
  const e = studio.editor!
  const name = screenLabel(screen)
  const page = target.kind === 'page' ? target.id : null
  const own = page !== null && ownLayout(doc, page, screen) !== null
  const found = differences(doc, target, screen)
  return (
    <div className={only ? 'screens only' : 'screens'}>
      <Switch
        label="Changes are for"
        value={only ? 'one' : 'all'}
        options={[['all', 'All screens', 'Changes apply to every kind of screen'], ['one', `Only ${name}`, `Changes to looks and places apply to ${name} screens alone`]]}
        onChange={(v) => e.setOnly(v === 'one')}
      />
      <Popover label={`What is different on ${name} screens`} className={found.length > 0 || own ? 'icon-button active' : 'icon-button'} face={<Icon name="down" size={13} />} width={300}>
        {() => (
          <div className="more">
            {page !== null && (
              <Check value={own} onChange={(v) => setOwnLayout(e, page, screen, v)}>
                This page has a layout of its own on {name} screens
              </Check>
            )}
            {own && <p className="note">Everything on this page is for {name} screens alone now: things can also be added and left out.</p>}
            <b>Different on {name} screens</b>
            {found.length === 0 && <p className="note">{own ? 'Nothing else.' : `Nothing. Choose “Only ${name}” and change something, to make it different there.`}</p>}
            <ul className="differences">
              {found.map((d) => {
                const entry = e.entry(d.id)
                return (
                  <li key={d.id}>
                    <button onClick={() => e.select([d.id], null)}>
                      {entry ? nodeName(entry) : d.id}
                      <small>{d.keys.map((k) => KEYS[k] ?? k).join(', ')}</small>
                    </button>
                    <IconButton icon="undo" size={14} label={`Make ${entry ? nodeName(entry) : d.id} the same as on other screens`} onClick={() => sameAsOthers(e, [d.id])} />
                  </li>
                )
              })}
            </ul>
            {found.length > 1 && (
              <button className="popover-action" onClick={() => sameAsOthers(e, found.map((d) => d.id))}>
                Make all of them the same again
              </button>
            )}
          </div>
        )}
      </Popover>
    </div>
  )
}

const closeDialog = () => studio.set({ dialog: null })

function ExportDialog() {
  const { checked } = useStudio()
  const errors = checked.problems.filter((p) => p.severity === 'error')
  return (
    <DialogFrame alert title="The launcher will refuse this theme">
      <p>{errors.length === 1 ? 'One thing has' : `${errors.length} things have`} to be fixed first:</p>
      <ul>
        {errors.slice(0, 4).map((p, i) => (
          <li key={i}>{p.message}</li>
        ))}
      </ul>
      <div className="dialog-buttons">
        <button className="secondary" onClick={() => studio.export({ anyway: true })}>
          Export anyway
        </button>
        <button
          className="primary"
          autoFocus
          onClick={() => {
            closeDialog()
            studio.set({ problemsOpen: true, mode: 'edit' })
          }}
        >
          Show the problems
        </button>
      </div>
    </DialogFrame>
  )
}

/** The author's own apps are useful in their car, and nobody else's business. */
function AppsDialog() {
  const { editor } = useStudio()
  const names = editor ? [...new Set([...chosenApps(editor.doc).values()].map((a) => a.label))] : []
  // Errors were asked about before.
  const go = (apps: boolean) => studio.export({ anyway: true, apps })
  return (
    <DialogFrame alert title="Who is this file for?">
      <p>
        You chose apps for places of this theme: {names.slice(0, 8).join(', ')}
        {names.length > 8 ? ' and others' : ''}. With them, the launcher offers to set up the shortcuts when you open the file.
      </p>
      <div className="dialog-buttons">
        <button className="secondary" onClick={() => go(false)}>
          For others, without my apps
        </button>
        <button className="primary" autoFocus onClick={() => go(true)}>
          For my car, with my apps
        </button>
      </div>
    </DialogFrame>
  )
}
