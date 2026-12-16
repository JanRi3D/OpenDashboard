import { CATEGORIES, PAGE_LAYOUTS, Preview, addModules, addPage, duplicateModule, fitsIn, instancesOf, newModule, offered, removeModule, saveAsModule, whyNoModule, type PreviewSettings, type ThemeDocument } from '@opendashboard/studio-core'
import { useEffect, useRef, useState, type DragEvent, type ReactNode } from 'react'
import { Check, Choice, Popover, Row, Switch } from './fields.tsx'
import { Icon } from './icons.tsx'
import { FileButton } from './LeftPanel.tsx'
import { addFromLibrary, startDragging, type LibraryItem } from './library.ts'
import { nodeName } from './Properties.tsx'
import { drawModule, drawPage, later } from './small.ts'
import { studio, useStudio } from './studio.ts'

export function Card({ item, label, about, children, menu }: { item: LibraryItem; label: string; about: string; children: ReactNode; menu?: ReactNode }) {
  return (
    <div className="card-holder">
      <button
        className={`card ${item.kind}`}
        draggable
        title={about}
        onDragStart={(e: DragEvent) => {
          e.dataTransfer.setData('text/plain', label)
          e.dataTransfer.effectAllowed = 'copy'
          startDragging(item)
        }}
        onDragEnd={() => startDragging(null)}
        onClick={() => addFromLibrary(item)}
      >
        {children}
        <span>{label}</span>
      </button>
      {menu}
    </div>
  )
}

/** The components that can be put into what is being edited. */
export function usable(s: ReturnType<typeof useStudio>) {
  const e = s.editor
  return (s.frame?.theme.components ?? []).filter((c) => !e || fitsIn(e.doc, e.target, c.name))
}

/** What can be done with a module or a part besides putting it somewhere. */
export function ComponentMenu({ name, label }: { name: string; label: string }) {
  const e = studio.editor!
  const used = instancesOf(e.doc, name)
  return (
    <Popover label={`More about ${label}`} className="icon-button card-menu" face={<Icon name="more" />} width={190}>
      {(close) => {
        const item = (text: string, act: () => void, off = false, why = '') => (
          <button
            className="popover-action"
            disabled={off}
            title={off ? why : undefined}
            onClick={() => {
              close()
              act()
            }}
          >
            {text}
          </button>
        )
        return (
          <>
            {item('Edit', () => studio.open({ kind: 'component', name }))}
            {item('Duplicate', () => duplicateModule(e, name))}
            {item('Save as a file', () => studio.exportModules([name], label))}
            {item('Delete', () => removeModule(e, name), used > 0, `It is used ${used === 1 ? 'once' : `${used} times`}. Take it out there first.`)}
            {used > 0 && <p className="note menu-note">Used {used === 1 ? 'once' : `${used} times`}</p>}
          </>
        )
      }}
    </Popover>
  )
}

export function Modules() {
  const s = useStudio()
  const all = usable(s).filter((c) => c.isModule)
  const named = CATEGORIES.filter(([id]) => id && all.some((c) => c.category === id))
  const groups = [...named, ...(all.some((c) => !named.some(([id]) => id === c.category)) ? ([['', named.length > 0 ? 'Other' : 'Modules']] as const) : [])]
  const only = s.editor?.selection.length === 1 ? studio.editor!.selected[0] : null
  return (
    <>
      <div className="panel-tools">
        <button className="secondary" onClick={() => studio.set({ dialog: { kind: 'newModule' } })}>
          <Icon name="plus" size={14} /> New module
        </button>
        <Popover label="Module files" className="icon-button" face={<Icon name="more" />} width={230}>
          {(close) => (
            <>
              <FileButton
                className="popover-action"
                accept=".odmodule,.odtheme,.zip"
                label="Take modules from a file"
                onFiles={(f) => {
                  close()
                  if (f[0]) void studio.bringFrom(f[0])
                }}
              >
                Take modules from a file
              </FileButton>
              <button className="popover-action" disabled={all.length === 0} onClick={() => studio.set({ dialog: { kind: 'exportModules' } })}>
                Save modules as a file
              </button>
              <p className="note menu-note">A file can be another theme or a collection of modules.</p>
            </>
          )}
        </Popover>
      </div>
      <p className="note lead">
        {only?.type === 'slot' ? `Click a module to put it into “${nodeName(only)}”.` : 'Drag a module onto the dashboard. Over a place, it takes the place of what is there.'}
      </p>
      {groups.map(([g, label]) => (
        <div key={g} className="cards">
          <h4>{label}</h4>
          {all
            .filter((c) => (g ? c.category === g : !named.some(([id]) => id === c.category)))
            .map((c) => (
              <Card key={c.name} item={{ kind: 'component', name: c.name, isModule: true }} label={c.label} about={c.description} menu={<ComponentMenu name={c.name} label={c.label} />}>
                <Thumb component={c.name} />
              </Card>
            ))}
        </div>
      ))}
    </>
  )
}

/** A module of this theme as the engine draws it, made small. */
function Thumb({ component }: { component: string }) {
  const s = useStudio()
  const canvas = useRef<HTMLCanvasElement>(null)
  // Follows finished changes only: `checked` is renewed a moment after each.
  useEffect(() => {
    let wanted = true
    later(() => {
      if (wanted && canvas.current && studio.editor) drawModule(canvas.current, component, studio.editor.doc, studio.getState().settings)
    })
    return () => void (wanted = false)
  }, [component, s.checked, s.pictures, s.settings])
  return <canvas ref={canvas} className="thumb" />
}

// ------------------------------------------------------------------------------------------------ dialogs

const close = () => studio.set({ dialog: null })

export function DialogFrame({ title, children, wide = false, alert = false }: { title: string; children: ReactNode; wide?: boolean; alert?: boolean }) {
  useEffect(() => {
    const key = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return
      e.stopPropagation()
      close()
    }
    document.addEventListener('keydown', key, true)
    return () => document.removeEventListener('keydown', key, true)
  }, [])
  return (
    <div className="veil" onPointerDown={(e) => e.target === e.currentTarget && close()}>
      <div className={wide ? 'dialog wide' : 'dialog'} role={alert ? 'alertdialog' : 'dialog'} aria-modal="true" aria-label={title}>
        <h2>{title}</h2>
        {children}
      </div>
    </div>
  )
}

function Buttons({ action, disabled = false }: { action: string; disabled?: boolean }) {
  return (
    <div className="dialog-buttons">
      <button type="button" className="secondary" onClick={close}>
        Cancel
      </button>
      <button className="primary" disabled={disabled}>
        {action}
      </button>
    </div>
  )
}

/** Name and group of a module that is made new or from what is selected. */
export function ModuleDialog({ from }: { from: 'selection' | 'nothing' }) {
  const e = studio.editor!
  const { selection } = useStudio().editor!
  const entries = e.selected
  const first = from === 'selection' && entries.length === 1 ? nodeName(entries[0]!) : ''
  const [label, setLabel] = useState(first)
  const [category, setCategory] = useState('')
  const [kind, setKind] = useState('module')
  const why = from === 'selection' ? whyNoModule(e, selection) : null
  const save = () => {
    const m = { label: label.trim(), category, isModule: kind === 'module' }
    const name = from === 'selection' ? saveAsModule(e, selection, m, studio.measure) : newModule(e, m)
    close()
    if (!name) return studio.say('This cannot become a module.', true)
    if (from === 'selection') studio.say(`“${m.label}” is in the list of ${m.isModule ? 'modules' : 'elements'} now. Double-click it on the dashboard to change the original.`)
  }
  return (
    <DialogFrame title={from === 'selection' ? 'Save as a module' : 'New module'}>
      {why ? (
        <>
          <p>{why}</p>
          <div className="dialog-buttons">
            <button className="primary" autoFocus onClick={close}>
              Close
            </button>
          </div>
        </>
      ) : (
        <form
          className="more"
          onSubmit={(x) => {
            x.preventDefault()
            if (label.trim()) save()
          }}
        >
          <Row label="Name">
            <input className="field" autoFocus aria-label="Name of the module" value={label} onFocus={(x) => x.currentTarget.select()} onChange={(x) => setLabel(x.target.value)} />
          </Row>
          <Row label="Used as">
            <Switch label="Used as" value={kind} options={[['module', 'A module', 'People can choose it for a place in the car'], ['part', 'A part', 'Only for use in this theme, such as a button']]} onChange={setKind} />
          </Row>
          {kind === 'module' && (
            <Row label="Belongs to">
              <Choice label="Group" value={category} options={CATEGORIES} onChange={setCategory} />
            </Row>
          )}
          <p className="note">{kind === 'module' ? 'In the car, people can choose a module for every place of the dashboard.' : 'A part is for building with: it is offered under Elements, and not in the car.'}</p>
          <Buttons action={from === 'selection' ? 'Save' : 'Create'} disabled={!label.trim()} />
        </form>
      )}
    </DialogFrame>
  )
}

/** Which modules go into a file. */
export function ExportModulesDialog() {
  const s = useStudio()
  const all = (s.frame?.theme.components ?? []).filter((c) => c.isModule)
  const [chosen, setChosen] = useState<ReadonlySet<string>>(new Set(all.map((c) => c.name)))
  const [name, setName] = useState(`Modules of ${s.project?.name ?? 'my theme'}`)
  return (
    <DialogFrame title="Save modules as a file">
      <form
        className="more"
        onSubmit={(e) => {
          e.preventDefault()
          studio.exportModules([...chosen], name.trim())
        }}
      >
        <Row label="Name">
          <input className="field" autoFocus aria-label="Name of the collection" value={name} onChange={(e) => setName(e.target.value)} />
        </Row>
        <Chosen all={all.map((c) => [c.name, c.label] as const)} chosen={chosen} onChange={setChosen} />
        <p className="note">Colours, text styles, fonts and icons the modules use go along.</p>
        <Buttons action="Save" disabled={chosen.size === 0 || !name.trim()} />
      </form>
    </DialogFrame>
  )
}

function Chosen({ all, chosen, onChange }: { all: readonly (readonly [string, string])[]; chosen: ReadonlySet<string>; onChange: (s: ReadonlySet<string>) => void }) {
  return (
    <div className="chosen">
      {all.map(([name, label]) => (
        <Check
          key={name}
          value={chosen.has(name)}
          onChange={(v) => {
            const next = new Set(chosen)
            if (v) next.add(name)
            else next.delete(name)
            onChange(next)
          }}
        >
          {label}
        </Check>
      ))}
    </div>
  )
}

/** Modules of another file, as they look there. */
export function BringDialog({ from, file }: { from: ThemeDocument; file: string }) {
  const s = useStudio()
  const names = offered(from)
  const [chosen, setChosen] = useState<ReadonlySet<string>>(new Set(names.length === 1 ? names : []))
  const label = (n: string) => String(from.json(from.componentFile(n))?.['name'] ?? n)
  const toggle = (n: string) => {
    const next = new Set(chosen)
    if (!next.delete(n)) next.add(n)
    setChosen(next)
  }
  const take = () => {
    const r = addModules(studio.editor!, from, [...chosen])
    close()
    const more = [r.tokens > 0 ? `${r.tokens} ${r.tokens === 1 ? 'colour or style' : 'colours and styles'}` : '', r.files > 0 ? `${r.files} ${r.files === 1 ? 'file' : 'files'}` : ''].filter(Boolean).join(' and ')
    studio.set({ left: 'modules' })
    studio.say(`${r.modules.length === 1 ? 'The module was' : `${r.modules.length} modules were`} added${more ? `, with ${more} they need` : ''}. Everything looks the way your theme sets its colours.`)
  }
  return (
    <DialogFrame title={names.length === 0 ? 'No modules' : 'Which modules do you want?'} wide>
      {names.length === 0 ? (
        <>
          <p>{file} holds no modules.</p>
          <div className="dialog-buttons">
            <button className="primary" autoFocus onClick={close}>
              Close
            </button>
          </div>
        </>
      ) : (
        <form
          className="more"
          onSubmit={(e) => {
            e.preventDefault()
            take()
          }}
        >
          <div className="bring">
            {names.map((n) => (
              <button key={n} type="button" className="card component" aria-pressed={chosen.has(n)} onClick={() => toggle(n)}>
                <ForeignThumb from={from} component={n} settings={s.settings} />
                <span>{label(n)}</span>
              </button>
            ))}
          </div>
          <p className="note">They take over the colours and text styles of your theme where the names are the same.</p>
          <Buttons action={chosen.size > 1 ? `Add ${chosen.size} modules` : 'Add the module'} disabled={chosen.size === 0} />
        </form>
      )}
    </DialogFrame>
  )
}

/** Needs an own engine for each document, but only while the dialog is open. */
const foreign = new WeakMap<ThemeDocument, Preview>()

function ForeignThumb({ from, component, settings }: { from: ThemeDocument; component: string; settings: PreviewSettings }) {
  const s = useStudio()
  const canvas = useRef<HTMLCanvasElement>(null)
  useEffect(() => {
    let wanted = true
    if (!foreign.has(from)) {
      const p = new Preview()
      p.check(from)
      foreign.set(from, p)
    }
    later(() => {
      if (wanted && canvas.current) drawModule(canvas.current, component, from, { ...settings, palette: null, choices: [] }, foreign.get(from)!)
    })
    return () => void (wanted = false)
  }, [from, component, settings, s.pictures])
  return <canvas ref={canvas} className="thumb" />
}

/** A new page: its name and what it starts with. */
export function PageDialog() {
  const s = useStudio()
  const doc = s.editor!.doc
  const [name, setName] = useState('')
  const [layout, setLayout] = useState<string>(PAGE_LAYOUTS[0]!.id)
  return (
    <DialogFrame title="New page" wide>
      <form
        className="more"
        onSubmit={(e) => {
          e.preventDefault()
          const l = PAGE_LAYOUTS.find((x) => x.id === layout)
          const id = addPage(studio.editor!, name.trim() || 'New page', undefined, l ? (page) => l.make(doc, page) : undefined)
          close()
          studio.open({ kind: 'page', id })
        }}
      >
        <Row label="Name">
          <input className="field" autoFocus aria-label="Name of the new page" placeholder="New page" value={name} onChange={(e) => setName(e.target.value)} />
        </Row>
        <div className="layout-choice" role="radiogroup" aria-label="What the page starts with">
          {PAGE_LAYOUTS.map((l) => (
            <button key={l.id} type="button" role="radio" aria-checked={l.id === layout} className="card component" title={l.about} onClick={() => setLayout(l.id)}>
              <LayoutThumb id={l.id} />
              <span>
                {l.label}
                <small>{l.about}</small>
              </span>
            </button>
          ))}
        </div>
        <p className="note">A page is reached as soon as something opens it: a button with “Open a page”, or a swipe.</p>
        <Buttons action="Add the page" />
      </form>
    </DialogFrame>
  )
}

function LayoutThumb({ id }: { id: string }) {
  const s = useStudio()
  const canvas = useRef<HTMLCanvasElement>(null)
  useEffect(() => {
    let wanted = true
    later(() => {
      const c = canvas.current
      const l = PAGE_LAYOUTS.find((x) => x.id === id)
      if (!wanted || !c || !l || !studio.editor) return
      const doc = studio.editor.doc
      const page = doc.pages[0]!
      // The layout in the place of a page that is there, so that the shell and the colours are the theme's own.
      const root = l.make(doc, 'layout')
      const trial = doc.with(new Map([[page.src, { root }]]))
      const { settings } = studio.getState()
      const f = drawPage(c, { kind: 'page', id: page.id }, trial, settings, 'layouts')
      if (!f) return
      const to = c.getContext('2d')!
      const k = c.width / settings.width
      to.strokeStyle = '#5b9dff'
      to.fillStyle = '#5b9dff22'
      to.lineWidth = 1.5
      for (const p of f.placed.values()) {
        if (p.type !== 'slot') continue
        const r = [(f.originX + p.x * f.scale) * k, (f.originY + p.y * f.scale) * k, p.width * f.scale * k, p.height * f.scale * k] as const
        to.beginPath()
        to.roundRect(...r, 5)
        to.fill()
        to.stroke()
      }
    })
    return () => void (wanted = false)
  }, [id, s.settings])
  return <canvas ref={canvas} className="page-thumb" style={{ aspectRatio: `${s.settings.width} / ${s.settings.height}` }} />
}
