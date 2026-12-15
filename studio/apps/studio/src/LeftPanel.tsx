import {
  ELEMENTS,
  Preview,
  addAsset,
  addPage,
  getIn,
  holdsChildren,
  moveInTree,
  movePage,
  refusal,
  removePage,
  renamePage,
  setIn,
  setProperty,
  setStartPage,
  targetFiles,
  usages,
  type AssetKind,
  type Json,
  type JsonObject,
  type NodeEntry,
} from '@opendashboard/studio-core'
import { CanvasPainter } from '@opendashboard/painter-canvas'
import { useEffect, useRef, useState, type DragEvent } from 'react'
import { Field, IconButton, Section } from './fields.tsx'
import { Icon } from './icons.tsx'
import { addFromLibrary, startDragging, type LibraryItem } from './library.ts'
import { FileImage, nodeName } from './Properties.tsx'
import { localNow, studio, useStudio, type LeftTab } from './studio.ts'

const TABS: readonly (readonly [LeftTab, string])[] = [
  ['modules', 'Modules'],
  ['elements', 'Elements'],
  ['layers', 'Layers'],
  ['pages', 'Pages'],
  ['assets', 'Assets'],
]

export function LeftPanel() {
  const { left } = useStudio()
  return (
    <aside className="panel left">
      <div className="tabs" role="tablist">
        {TABS.map(([id, label]) => (
          <button key={id} role="tab" aria-selected={left === id} onClick={() => studio.set({ left: id })}>
            {label}
          </button>
        ))}
      </div>
      <div className="panel-body" role="tabpanel">
        {left === 'modules' && <Modules />}
        {left === 'elements' && <Elements />}
        {left === 'layers' && <Layers />}
        {left === 'pages' && <Pages />}
        {left === 'assets' && <Assets />}
      </div>
    </aside>
  )
}

// ------------------------------------------------------------------------------------------------ library

function Card({ item, label, about, children }: { item: LibraryItem; label: string; about: string; children: React.ReactNode }) {
  return (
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
  )
}

const CATEGORIES: Record<string, string> = { time: 'Time', media: 'Music', vehicle: 'Car', apps: 'Apps', weather: 'Weather', navigation: 'Navigation' }

function Modules() {
  const s = useStudio()
  const all = (s.frame?.theme.components ?? []).filter((c) => c.isModule)
  const groups = [...new Set(all.map((c) => c.category))]
  const only = s.editor?.selection.length === 1 ? studio.editor!.selected[0] : null
  return (
    <>
      <p className="note lead">
        {only?.type === 'slot' ? `Click a module to put it into “${nodeName(only)}”.` : 'Drag a module onto the dashboard. Over a place, it takes the place of what is there.'}
      </p>
      {groups.map((g) => (
        <div key={g} className="cards">
          <h4>{CATEGORIES[g] ?? (g || 'Other')}</h4>
          {all
            .filter((c) => c.category === g)
            .map((c) => (
              <Card key={c.name} item={{ kind: 'component', name: c.name, isModule: true }} label={c.label} about={c.description}>
                <Thumb component={c.name} />
              </Card>
            ))}
        </div>
      ))}
    </>
  )
}

const thumbs = new Preview()
const queue: (() => void)[] = []
let working = false

/** One small picture after the other, so that the rest of the interface does not wait for them. */
function later(work: () => void) {
  queue.push(work)
  if (working) return
  working = true
  const next = () => {
    const w = queue.shift()
    if (!w) {
      working = false
      return
    }
    w()
    setTimeout(next, 0)
  }
  setTimeout(next, 60)
}

/** A module as the engine draws it, made small. */
function Thumb({ component }: { component: string }) {
  const s = useStudio()
  const canvas = useRef<HTMLCanvasElement>(null)
  // Follows finished changes only: `checked` is renewed a moment after each.
  useEffect(() => {
    let wanted = true
    later(() => {
      if (wanted && canvas.current && studio.editor) drawThumb(canvas.current, component)
    })
    return () => void (wanted = false)
  }, [component, s.checked, s.pictures, s.settings])
  return <canvas ref={canvas} className="thumb" />
}

function drawThumb(c: HTMLCanvasElement, component: string) {
  const { settings } = studio.getState()
  const doc = studio.editor!.doc
  thumbs.places = studio.preview.places
  const f = thumbs.frame(doc, { kind: 'component', name: component }, new Set(), { ...settings, screen: '' }, 3, localNow())
  const root = f ? [...f.placed.values()][0] : null
  const ratio = window.devicePixelRatio || 1
  c.width = c.clientWidth * ratio
  c.height = c.clientHeight * ratio
  if (!f || !root || root.width < 1 || root.height < 1) return
  const w = Math.ceil(root.width * f.scale)
  const h = Math.ceil(root.height * f.scale)
  const full = new OffscreenCanvas(w, h)
  const x = full.getContext('2d')!
  x.translate(-root.x * f.scale, -root.y * f.scale)
  const painter = new CanvasPainter(studio.pictures.sources(f.theme, doc))
  for (let i = 0; i < f.scene.layerCount; i++) painter.draw(x, f.scene.layerOps(i), f.scene.layerSize(i), f.scale)
  const to = c.getContext('2d')!
  const k = Math.min((c.width * 0.9) / w, (c.height * 0.82) / h, ratio * 0.6)
  to.imageSmoothingQuality = 'high'
  to.fillStyle = `#${(f.session.color('ground') & 0xffffff).toString(16).padStart(6, '0')}`
  to.fillRect(0, 0, c.width, c.height)
  to.drawImage(full, (c.width - w * k) / 2, (c.height - h * k) / 2, w * k, h * k)
}

function Elements() {
  const s = useStudio()
  const parts = (s.frame?.theme.components ?? []).filter((c) => !c.isModule)
  return (
    <>
      <div className="cards small">
        <h4>Basic</h4>
        {ELEMENTS.map((e) => (
          <Card key={e.id} item={{ kind: 'element', id: e.id }} label={e.label} about={e.about}>
            <Icon name={e.id} size={20} />
          </Card>
        ))}
      </div>
      {parts.length > 0 && (
        <div className="cards small">
          <h4>Parts of this theme</h4>
          {parts.map((c) => (
            <Card key={c.name} item={{ kind: 'component', name: c.name, isModule: false }} label={c.label} about={c.description || c.label}>
              <Icon name="use" size={20} />
            </Card>
          ))}
        </div>
      )}
    </>
  )
}

// ------------------------------------------------------------------------------------------------ layers

function Layers() {
  const s = useStudio()
  const e = studio.editor
  const [closed, setClosed] = useState<ReadonlySet<string>>(new Set())
  const [drop, setDrop] = useState<{ id: string; where: 'before' | 'after' | 'in' } | null>(null)
  const dragging = useRef<string | null>(null)
  if (!e || !s.editor) return null
  const { doc, target, screen, selection, hidden } = s.editor
  const toggle = (id: string) => {
    const next = new Set(closed)
    if (!next.delete(id)) next.add(id)
    setClosed(next)
  }

  /** Whether [n] puts its children one after the other. They are listed in that order, others from front to back. */
  const flows = (n: NodeEntry | null) => !['undefined', 'free'].includes(String(getIn(n?.node ?? {}, ['layout', 'type'])))

  function finish(to: NodeEntry) {
    const id = dragging.current
    const d = drop
    dragging.current = null
    setDrop(null)
    if (!id || !d || id === to.id) return
    for (let p: string | null = to.id; p; p = e!.entry(p)?.parent ?? null) if (p === id) return
    e!.edit('Move', (x) => {
      if (d.where === 'in') moveInTree(x, [id], to.id, Infinity, studio.measure)
      else if (to.parent && to.holder === 'children') moveInTree(x, [id], to.parent, (d.where === 'before') === flows(e!.entry(to.parent)) ? to.index : to.index + 1, studio.measure)
    })
  }

  return (
    <>
      {targetFiles(doc, target, screen).map((file) => {
        const all = [...doc.nodes(file).values()]
        const root = all[0]
        if (!root) return null
        const list: NodeEntry[] = []
        const walk = (n: NodeEntry) => {
          list.push(n)
          if (closed.has(n.id)) return
          const inside = all.filter((x) => x.parent === n.id)
          for (const c of flows(n) ? inside : inside.reverse()) walk(c)
        }
        walk(root)
        return (
          <div key={file} className="layers" role="tree" aria-label={file === doc.shellFile ? 'On every page' : 'This page'}>
            <h4>{target.kind === 'component' ? 'This module' : file === doc.shellFile ? 'On every page' : (doc.pages.find((p) => p.src === file)?.name ?? 'This page')}</h4>
            {list.map((n) => {
              const inside = all.some((x) => x.parent === n.id)
              const locked = n.node['locked'] === true
              const shown = s.frame?.placed.get(n.id)?.shown ?? false
              return (
                <div
                  key={n.id}
                  role="treeitem"
                  aria-selected={selection.includes(n.id)}
                  aria-expanded={inside ? !closed.has(n.id) : undefined}
                  className={`layer${drop?.id === n.id ? ` ${drop.where}` : ''}${shown ? '' : ' unseen'}`}
                  style={{ paddingLeft: 6 + n.depth * 14 }}
                  draggable={n.holder === 'children'}
                  onDragStart={(x) => {
                    dragging.current = n.id
                    x.dataTransfer.setData('text/plain', n.id)
                    x.dataTransfer.effectAllowed = 'move'
                  }}
                  onDragEnd={() => setDrop(null)}
                  onDragOver={(x) => {
                    if (!dragging.current) return
                    x.preventDefault()
                    const r = x.currentTarget.getBoundingClientRect()
                    const y = (x.clientY - r.top) / r.height
                    const into = holdsChildren(n) && (n.holder === 'root' || (y > 0.3 && y < 0.7))
                    setDrop({ id: n.id, where: into ? 'in' : y < 0.5 ? 'before' : 'after' })
                  }}
                  onDrop={(x) => {
                    x.preventDefault()
                    finish(n)
                  }}
                  onClick={(x) => (x.shiftKey || x.ctrlKey || x.metaKey ? e.toggleSelected(n.id) : e.select([n.id], n.parent && n.parent !== root.id ? n.parent : null))}
                >
                  {inside ? (
                    <button
                      className="twist"
                      aria-label={closed.has(n.id) ? 'Open' : 'Close'}
                      onClick={(x) => {
                        x.stopPropagation()
                        toggle(n.id)
                      }}
                    >
                      <Icon name={closed.has(n.id) ? 'right' : 'down'} size={12} />
                    </button>
                  ) : (
                    <span className="twist" />
                  )}
                  <Icon name={n.type} size={14} />
                  <span className="layer-name">{nodeName(n)}</span>
                  <span className={`flags${locked || hidden.has(n.id) ? ' on' : ''}`}>
                    <button
                      aria-label={locked ? 'Unlock' : 'Lock'}
                      title={locked ? 'Unlock' : 'Lock: clicks on the canvas pass through'}
                      aria-pressed={locked}
                      onClick={(x) => {
                        x.stopPropagation()
                        setProperty(e, [n.id], ['locked'], locked ? undefined : true, locked ? 'Unlock' : 'Lock')
                      }}
                    >
                      <Icon name={locked ? 'lock' : 'unlock'} size={13} />
                    </button>
                    <button
                      aria-label={hidden.has(n.id) ? 'Show' : 'Hide'}
                      title={hidden.has(n.id) ? 'Show' : 'Hide here in the Studio; the theme stays as it is'}
                      aria-pressed={hidden.has(n.id)}
                      onClick={(x) => {
                        x.stopPropagation()
                        e.setHidden([n.id], !hidden.has(n.id))
                      }}
                    >
                      <Icon name={hidden.has(n.id) ? 'hidden' : 'eye'} size={13} />
                    </button>
                  </span>
                </div>
              )
            })}
          </div>
        )
      })}
    </>
  )
}

// ------------------------------------------------------------------------------------------------ pages

function Pages() {
  const s = useStudio()
  const e = studio.editor
  const [name, setName] = useState('')
  if (!e || !s.editor) return null
  const { doc, target } = s.editor
  const open = target.kind === 'page' ? target.id : null
  return (
    <>
      <div className="pages">
        {doc.pages.map((p, i) => (
          <div key={p.id} className="page" aria-current={p.id === open || undefined} onClick={() => p.id !== open && studio.open({ kind: 'page', id: p.id })}>
            <Field label="Name of the page" value={p.name} onChange={(t) => (t.trim() ? renamePage(e, p.id, t) : false)} />
            <div className="tools">
              <IconButton icon="start" label={doc.start === p.id ? 'This is the start page' : 'Make it the start page'} active={doc.start === p.id} onClick={() => setStartPage(e, p.id)} />
              <IconButton icon="up" label="Move up" disabled={i === 0} onClick={() => movePage(e, p.id, -1)} />
              <IconButton icon="down" label="Move down" disabled={i === doc.pages.length - 1} onClick={() => movePage(e, p.id, 1)} />
              <IconButton icon="copy" label="Duplicate the page" onClick={() => addPage(e, `${p.name} 2`, p.id)} />
              <IconButton icon="trash" label="Delete the page" disabled={doc.pages.length < 2} onClick={() => removePage(e, p.id)} />
            </div>
          </div>
        ))}
      </div>
      <form
        className="add-form"
        onSubmit={(x) => {
          x.preventDefault()
          if (!name.trim()) return
          addPage(e, name.trim())
          setName('')
        }}
      >
        <input className="field" placeholder="Name of a new page" aria-label="Name of a new page" value={name} onChange={(x) => setName(x.target.value)} />
        <button className="primary" disabled={!name.trim()}>
          Add
        </button>
      </form>
      <p className="note">A new page can be reached as soon as something opens it: select a button and choose “Open a page” under “When pressed”.</p>
    </>
  )
}

// ------------------------------------------------------------------------------------------------ assets

const KINDS: readonly { kind: AssetKind; label: string; accept: string; note: string }[] = [
  { kind: 'icons', label: 'Icons', accept: '.svg', note: 'SVG drawings in one colour' },
  { kind: 'images', label: 'Images', accept: '.png,.jpg,.jpeg', note: 'PNG or JPEG' },
  { kind: 'fonts', label: 'Fonts', accept: '.ttf,.otf', note: 'TTF or OTF. Check that the licence allows passing the font on.' },
]

function Assets() {
  const s = useStudio()
  const e = studio.editor
  if (!e || !s.editor) return null
  const doc = s.editor.doc
  return (
    <>
      {KINDS.map(({ kind, label, accept, note }) => {
        const files = [...doc.files.keys()].filter((p) => p.startsWith(`assets/${kind}/`)).sort()
        return (
          <Section key={kind} title={label} extra={<FileButton accept={accept} label={`Add ${label.toLowerCase()}`} onFiles={(f) => void addFiles(kind, f)} />}>
            {files.map((p) => {
              const used = usages(doc, p)
              const bytes = doc.files.get(p)
              return (
                <div key={p} className="asset">
                  {kind === 'fonts' ? <Icon name="text" size={18} /> : <FileImage path={p} />}
                  <span>
                    {p.slice(p.lastIndexOf('/') + 1)}
                    <small>
                      {bytes instanceof Uint8Array ? `${Math.max(1, Math.round(bytes.length / 1024))} KB, ` : ''}
                      {used === 0 ? 'not used' : `used ${used === 1 ? 'once' : `${used} times`}`}
                    </small>
                  </span>
                  <IconButton icon="trash" label={used > 0 ? 'It is in use and cannot be deleted' : 'Delete'} disabled={used > 0} onClick={() => e.edit('Delete file', (d) => d.put(p, undefined))} />
                </div>
              )
            })}
            <p className="note">{note}</p>
          </Section>
        )
      })}
    </>
  )
}

export function FileButton({ accept, label, onFiles, children, className = 'icon-button' }: { accept: string; label: string; onFiles: (f: File[]) => void; children?: React.ReactNode; className?: string }) {
  const input = useRef<HTMLInputElement>(null)
  return (
    <>
      <button className={className} aria-label={label} title={label} onClick={() => input.current!.click()}>
        {children ?? <Icon name="plus" />}
      </button>
      <input
        ref={input}
        type="file"
        accept={accept}
        multiple
        hidden
        aria-label={`${label}, file`}
        onChange={(e) => {
          onFiles([...(e.target.files ?? [])])
          e.target.value = ''
        }}
      />
    </>
  )
}

/** Puts files into the theme. A font is also entered in the theme's list, or no text could use it. */
export async function addFiles(kind: AssetKind, files: readonly File[]) {
  const e = studio.editor
  if (!e || files.length === 0) return
  const ready: { name: string; bytes: Uint8Array }[] = []
  for (const f of files) {
    const bytes = new Uint8Array(await f.arrayBuffer())
    const reason = refusal(`assets/${kind}/file${f.name.slice(f.name.lastIndexOf('.')).toLowerCase()}`, bytes)
    if (reason) studio.say(`${f.name} cannot be added: ${reason}`, true)
    else ready.push({ name: f.name, bytes })
  }
  if (ready.length === 0) return
  e.edit(ready.length === 1 ? 'Add file' : 'Add files', (d) => {
    for (const { name, bytes } of ready) {
      const path = addAsset(d, kind, name, bytes)
      if (kind !== 'fonts') continue
      const list = d.doc.theme['fonts']
      const { family, weight } = fontName(name)
      d.put('theme.json', setIn(d.doc.theme, ['fonts'], [...(Array.isArray(list) ? list : []), { family, weight, src: path } as Json]) as JsonObject)
    }
  })
}

const WEIGHTS: readonly (readonly [RegExp, number])[] = [
  [/extra-?light|ultra-?light/i, 200],
  [/thin|hairline/i, 100],
  [/semi-?bold|demi-?bold/i, 600],
  [/extra-?bold|ultra-?bold/i, 800],
  [/light/i, 300],
  [/medium/i, 500],
  [/bold/i, 700],
  [/black|heavy/i, 900],
]

/** Font files are usually called "Family-Weight". */
export function fontName(file: string): { family: string; weight: number } {
  const stem = file.replace(/\.\w+$/, '')
  const weight = WEIGHTS.find(([r]) => r.test(stem))?.[1] ?? 400
  const family = stem
    .replace(/[-_ ]*(extra|ultra|semi|demi)?-?(thin|hairline|light|regular|normal|book|medium|bold|black|heavy)([-_ ]*italic)?$/i, '')
    .replace(/[-_]+/g, ' ')
    .trim()
  return { family: family || stem, weight }
}
