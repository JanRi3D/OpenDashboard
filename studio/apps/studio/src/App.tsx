import { chosenApps, getIn, importPackage, isObject, type Problem, type ThemeDocument } from '@opendashboard/studio-core'
import { demoScenarios } from 'opendashboard-engine'
import { useEffect, useState } from 'react'
import { Choice, IconButton, NumberField, Popover, Row } from './fields.tsx'
import { Icon } from './icons.tsx'
import { installKeys } from './keys.ts'
import { FileButton, LeftPanel } from './LeftPanel.tsx'
import { componentLabel, Properties } from './Properties.tsx'
import { Stage, zoomView } from './Stage.tsx'
import { studio, useStudio } from './studio.ts'
import { ThemeSettings } from './ThemeSettings.tsx'
import { TryStage } from './TryStage.tsx'

const SCENARIOS = demoScenarios().map((s) => [s.id, s.label] as const)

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
      {s.exportAsked === 'errors' && <ExportDialog />}
      {s.exportAsked === 'apps' && <AppsDialog />}
    </div>
  )
}

// ------------------------------------------------------------------------------------------------ projects

async function template(name: string): Promise<ThemeDocument> {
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
  const begin = async (name: string, empty: boolean) => {
    try {
      const doc = await template('minimal-black')
      await studio.create(empty ? emptied(doc) : doc, name)
    } catch {
      studio.say('The template could not be loaded. Is the Studio opened through a web server?', true)
    }
  }
  return (
    <main className="start">
      <div className="start-inner">
        <h1>OpenDashboard Studio</h1>
        <p>Design a dashboard for your car’s head unit, then open the exported file there with the OpenDashboard launcher.</p>
        <div className="starts">
          <button onClick={() => void begin('My dashboard', false)}>
            <b>Start with Minimal Black</b>
            <span>The theme the launcher brings along, ready to be changed</span>
          </button>
          <button onClick={() => void begin('My dashboard', true)}>
            <b>Start with an empty page</b>
            <span>Its colours, fonts, modules and dock, but nothing on the first page yet</span>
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

// ------------------------------------------------------------------------------------------------ workbench

function Workbench() {
  const s = useStudio()
  const trying = s.mode === 'try'
  return (
    <>
      <Toolbar />
      <div className={trying ? 'work trying' : 'work'}>
        {!trying && <LeftPanel />}
        <div className="middle">
          {!trying && <Bar />}
          {trying ? <TryStage /> : <Stage />}
          {s.problemsOpen && <Problems />}
        </div>
        {!trying && <aside className="panel right">{s.editor && s.editor.selection.length > 0 && studio.editor!.selected.length > 0 ? <Properties /> : <ThemeSettings />}</aside>}
      </div>
    </>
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
  const errors = s.checked.problems.filter((p) => p.severity === 'error').length
  const count = s.checked.problems.length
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
        <button className={errors > 0 ? 'problems-button errors' : 'problems-button'} aria-expanded={s.problemsOpen} onClick={() => studio.set({ problemsOpen: !s.problemsOpen })}>
          {count > 0 && <Icon name="warning" size={14} />}
          {count === 0 ? 'No problems' : count === 1 ? '1 problem' : `${count} problems`}
        </button>
        <button className={trying ? 'secondary on' : 'secondary'} aria-pressed={trying} onClick={() => studio.set({ mode: trying ? 'edit' : 'try' })}>
          <Icon name={trying ? 'stop' : 'play'} size={14} />
          {trying ? 'Back to editing' : 'Try it'}
        </button>
        <FileButton className="secondary" accept=".odtheme,.zip,.oddevice" label="Open a theme or device file" onFiles={(f) => f[0] && void studio.openFile(f[0])}>
          Import
        </FileButton>
        <button className="primary" onClick={() => studio.export()}>
          Export
        </button>
      </div>
    </header>
  )
}

function OtherScreen({ close }: { close: () => void }) {
  const { settings } = useStudio()
  const [width, setWidth] = useState(settings.width)
  const [height, setHeight] = useState(settings.height)
  return (
    <div className="more">
      <Row label="Width">
        <NumberField label="Width in pixels" value={width} min={200} max={8000} onChange={(v) => typeof v === 'number' && setWidth(Math.round(v))} />
      </Row>
      <Row label="Height">
        <NumberField label="Height in pixels" value={height} min={200} max={8000} onChange={(v) => typeof v === 'number' && setHeight(Math.round(v))} />
      </Row>
      <button
        className="primary"
        onClick={() => {
          studio.addDevice(width, height)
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
          <button className="link" onClick={() => studio.open({ kind: 'page', id: doc.start })}>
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
      <span className="screen-class" title="The layout this screen gets">
        {s.frame?.scene.screen}
      </span>
      <div className="zoom">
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
      </div>
    </div>
  )
}

const SEVERITY: Record<Problem['severity'], string> = { error: 'Error', warning: 'Note', degradation: 'Limited' }

function Problems() {
  const { checked } = useStudio()
  return (
    <div className="problems" role="region" aria-label="Problems">
      <header>
        <b>Problems</b>
        <span className="note">The launcher refuses a theme with errors. Notes do no harm.</span>
        <IconButton icon="close" label="Close" onClick={() => studio.set({ problemsOpen: false })} />
      </header>
      {checked.problems.length === 0 && <p className="note">Everything is in order.</p>}
      <ul>
        {checked.problems.map((p, i) => (
          <li key={i}>
            <button onClick={() => studio.showProblem(p)} className={p.severity}>
              <em>{SEVERITY[p.severity]}</em>
              <span>{p.message}</span>
              <small>{p.file && `${p.file}${p.line > 0 ? `, line ${p.line}` : ''}`}</small>
            </button>
          </li>
        ))}
      </ul>
    </div>
  )
}

function ExportDialog() {
  const { checked } = useStudio()
  const errors = checked.problems.filter((p) => p.severity === 'error')
  const close = () => studio.set({ exportAsked: null })
  return (
    <div className="veil" onPointerDown={(e) => e.target === e.currentTarget && close()}>
      <div className="dialog" role="alertdialog" aria-label="The theme has errors">
        <h2>The launcher will refuse this theme</h2>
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
              close()
              studio.set({ problemsOpen: true, mode: 'edit' })
            }}
          >
            Show the problems
          </button>
        </div>
      </div>
    </div>
  )
}

/** The author's own apps are useful in their car, and nobody else's business. */
function AppsDialog() {
  const { editor } = useStudio()
  const names = editor ? [...new Set([...chosenApps(editor.doc).values()].map((a) => a.label))] : []
  const close = () => studio.set({ exportAsked: null })
  // Errors were asked about before.
  const go = (apps: boolean) => studio.export({ anyway: true, apps })
  return (
    <div className="veil" onPointerDown={(e) => e.target === e.currentTarget && close()}>
      <div className="dialog" role="alertdialog" aria-label="Your apps">
        <h2>Who is this file for?</h2>
        <p>You chose apps for places of this theme: {names.slice(0, 8).join(', ')}{names.length > 8 ? ' and others' : ''}. With them, the launcher offers to set up the shortcuts when you open the file.</p>
        <div className="dialog-buttons">
          <button className="secondary" onClick={() => go(false)}>
            For others, without my apps
          </button>
          <button className="primary" autoFocus onClick={() => go(true)}>
            For my car, with my apps
          </button>
        </div>
      </div>
    </div>
  )
}
