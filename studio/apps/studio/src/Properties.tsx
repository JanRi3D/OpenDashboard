import {
  ACTIONS,
  SYSTEM_TARGETS,
  anchorOf,
  appPlaces,
  boxOf,
  canRemove,
  duplicate,
  effectiveNode,
  getIn,
  group,
  hasOwnBox,
  instancesOf,
  isObject,
  moduleOf,
  outermost,
  parseCondition,
  placeNodes,
  removeNodes,
  reorder,
  replaceModule,
  round,
  setAnchor,
  setOwnBox,
  setProperty,
  ungroup,
  union,
  writeCondition,
  type Anchor,
  type Axis,
  type Json,
  type JsonObject,
  type NodeEntry,
  type Operator,
  type Path,
  type Rect,
} from '@opendashboard/studio-core'
import { useState, type ReactNode } from 'react'
import { Bindable, CATALOG, Check, Choice, ColorField, DataList, Field, IconButton, NumberField, Popover, Row, Section, Switch, isBound, tokenNames } from './fields.tsx'
import { Icon } from './icons.tsx'
import { AppChoice } from './ThemeSettings.tsx'
import { studio, useStudio } from './studio.ts'

const editor = () => studio.editor!

/** Everything that can be set on the selected node, or what several selected ones have in common. */
export function Properties() {
  const s = useStudio()
  const entries = s.editor ? editor().selected : []
  if (entries.length === 0) return null
  return (
    <div className="properties" data-testid="properties" key={entries.map((e) => e.id).join()}>
      <Head entries={entries} />
      {entries.length === 1 ? <One entry={entries[0]!} /> : <Many entries={entries} />}
    </div>
  )
}

const TYPE_NAMES: Record<string, string> = {
  frame: 'Container',
  text: 'Text',
  shape: 'Shape',
  progress: 'Level',
  use: 'Module',
  slot: 'Place for a module',
  pageHost: 'Where pages appear',
  icon: 'Icon',
  image: 'Image',
  gauge: 'Gauge',
  repeat: 'List',
  scroll: 'Scrolling container',
  input: 'Text field',
}

export function nodeName(e: NodeEntry): string {
  const name = e.node['name']
  if (typeof name === 'string' && name) return name
  const use = e.type === 'use' ? componentLabel(String(e.node['component'])) : null
  if (use) return use
  const text = e.type === 'text' ? e.node['text'] : null
  if (typeof text === 'string' && text && !text.includes('{{')) return text
  return e.id.slice(e.id.lastIndexOf('.') + 1)
}

export function componentLabel(name: string): string {
  return studio.getState().frame?.theme.components.find((c) => c.name === name)?.label ?? name
}

function Head({ entries }: { entries: NodeEntry[] }) {
  const ids = entries.map((e) => e.id)
  const one = entries.length === 1 ? entries[0]! : null
  const movable = entries.every((e) => e.holder === 'children')
  const removable = entries.some(canRemove)
  return (
    <div className="prop-head">
      {one ? (
        <div className="prop-name">
          <Field label="Name" value={typeof one.node['name'] === 'string' ? one.node['name'] : ''} placeholder={nodeName(one)} onChange={(t) => setProperty(editor(), ids, ['name'], t || undefined, 'Rename')} />
          <small>
            {TYPE_NAMES[one.type] ?? one.type} <span title="The id stays the same for good: changes people make in the car are kept by it.">{one.id}</span>
          </small>
        </div>
      ) : (
        <strong>{entries.length} selected</strong>
      )}
      <div className="tools">
        <IconButton icon="copy" label="Duplicate (Ctrl+D)" disabled={!movable} onClick={() => duplicate(editor(), ids)} />
        <IconButton icon="group" label="Group (Ctrl+G)" disabled={!movable} onClick={() => group(editor(), ids, studio.measure)} />
        {one?.type === 'frame' && <IconButton icon="ungroup" label="Ungroup (Ctrl+Shift+G)" disabled={!movable} onClick={() => ungroup(editor(), one.id, studio.measure)} />}
        {one && <IconButton icon="front" label="Bring forward (])" disabled={!movable} onClick={() => reorder(editor(), one.id, 'forward')} />}
        {one && <IconButton icon="back" label="Send backward ([)" disabled={!movable} onClick={() => reorder(editor(), one.id, 'backward')} />}
        <IconButton icon="trash" label="Delete (Del)" disabled={!removable} onClick={() => removeNodes(editor(), ids)} />
      </div>
    </div>
  )
}

const ALIGNS = [
  ['align-left', 'Align left', 'x', 0],
  ['align-center', 'Centre horizontally', 'x', 0.5],
  ['align-right', 'Align right', 'x', 1],
  ['align-top', 'Align top', 'y', 0],
  ['align-middle', 'Centre vertically', 'y', 0.5],
  ['align-bottom', 'Align bottom', 'y', 1],
] as const

/** Lines things up with each other, or a single one with what it lies in. */
function Align({ entries }: { entries: readonly NodeEntry[] }) {
  const free = entries.filter((e) => e.parent && e.holder === 'children' && studio.measure(e.parent)?.layout === 'free')
  if (free.length === 0) return null
  const align = (axis: Axis, share: number) => {
    const rects = new Map(free.flatMap((e) => (studio.measure(e.id) ? [[e.id, studio.measure(e.id)! as Rect] as const] : [])))
    const to = rects.size > 1 ? union([...rects.values()]) : studio.measure(free[0]!.parent!)!.inner
    const moves = new Map<string, Rect>()
    for (const [id, r] of rects) {
      moves.set(id, axis === 'x' ? { ...plain(r), x: to.x + (to.width - r.width) * share } : { ...plain(r), y: to.y + (to.height - r.height) * share })
    }
    editor().edit('Align', (d) => placeNodes(d, moves, studio.measure))
  }
  return (
    <div className="align">
      {ALIGNS.map(([icon, label, axis, share]) => (
        <IconButton key={icon} icon={icon} label={label} onClick={() => align(axis, share)} />
      ))}
    </div>
  )
}

const plain = (r: Rect): Rect => ({ x: r.x, y: r.y, width: r.width, height: r.height })

function Many({ entries }: { entries: NodeEntry[] }) {
  const ids = entries.map((e) => e.id)
  const opacity = entries[0]!.node['opacity']
  return (
    <>
      <Align entries={outermost(entries, editor().doc)} />
      <Section title="Appearance">
        <Row label="Opacity">
          <NumberField label="Opacity" value={entries.every((e) => e.node['opacity'] === opacity) ? opacity : undefined} placeholder="1" min={0} max={1} step={0.05} onChange={(v) => setProperty(editor(), ids, ['opacity'], v, 'Change opacity')} />
        </Row>
      </Section>
    </>
  )
}

// ------------------------------------------------------------------------------------------------ one node

type Set = (path: Path, value: Json | undefined, label?: string) => void

function One({ entry }: { entry: NodeEntry }) {
  const s = useStudio()
  const node = effectiveNode(entry.node, s.editor!.screen)
  const set: Set = (path, value, label = 'Change') => setProperty(editor(), [entry.id], path, value, label)
  const own = { entry, node, set }
  return (
    <>
      {entry.holder === 'children' && <Align entries={[entry]} />}
      {(entry.type === 'use' || entry.type === 'slot') && <Module {...own} />}
      {entry.holder !== 'root' && entry.holder !== 'default' && entry.holder !== 'template' && <Place {...own} />}
      <Content {...own} />
      <Arrangement {...own} />
      <Look {...own} />
      <Actions {...own} />
      <Visibility {...own} />
      <Motion {...own} />
    </>
  )
}

interface Own {
  entry: NodeEntry
  node: JsonObject
  set: Set
}

// ------------------------------------------------------------------------------------------------ modules

function Module({ entry }: Own) {
  const s = useStudio()
  const all = s.frame?.theme.components ?? []
  const use = moduleOf(entry)
  const name = typeof use?.['component'] === 'string' ? use['component'] : ''
  const info = all.find((c) => c.name === name)
  const modules = all.filter((c) => c.isModule || c.name === name)
  const count = name ? instancesOf(editor().doc, name) : 0
  // The parameters belong to the instance, which for a place is a node of its own.
  const id = entry.type === 'slot' ? String(use?.['id'] ?? '') : entry.id
  const props = isObject(use?.['props']) ? use['props'] : {}
  return (
    <Section title="Module">
      <Row label="Shows">
        <Choice
          label="Module"
          value={name}
          options={[...(entry.type === 'slot' ? ([['', 'Nothing']] as const) : []), ...modules.map((c) => [c.name, c.label] as const)]}
          onChange={(v) => replaceModule(editor(), entry.id, v)}
        />
      </Row>
      {info?.description && <p className="note">{info.description}</p>}
      {info?.params.map((p) => (
        <Param key={`${id}.${p.name}`} id={id} component={name} param={p} value={props[p.name]} />
      ))}
      {name && (
        <button className="wide-button" onClick={() => studio.open({ kind: 'component', name })}>
          Edit the module itself{count > 1 ? `, used ${count} times` : ''}
        </button>
      )}
    </Section>
  )
}

interface ParamLike {
  name: string
  type: string
  label: string
  values: readonly string[]
}

function Param({ id, component, param, value }: { id: string; component: string; param: ParamLike; value: Json | undefined }) {
  const otherwise = getIn(editor().doc.json(editor().doc.componentFile(component)), ['params', param.name, 'default'])
  const set = (v: Json | undefined) => setProperty(editor(), [id], ['props', param.name], v, `Change ${param.label.toLowerCase()}`)
  const shown = value === undefined ? otherwise : value
  const reset = value !== undefined && otherwise !== undefined ? <IconButton icon="undo" label={`${param.label}: back to the module’s own value`} onClick={() => set(undefined)} /> : null
  const row = (field: ReactNode, wide = false) => (
    <Row label={param.label} wide={wide}>
      {field}
      {reset}
    </Row>
  )
  switch (param.type) {
    case 'number':
      return row(<NumberField label={param.label} value={shown} words={tokenNames('size')} onChange={set} />)
    case 'color':
      return row(<ColorField label={param.label} value={shown} onChange={set} none={false} />)
    case 'choice':
      return row(<Choice label={param.label} value={String(shown ?? '')} options={param.values.map((v) => [v, v] as const)} onChange={set} />)
    case 'icon':
      return row(<IconPicker label={param.label} value={shown} onChange={set} />)
    case 'condition':
      return (
        <Row label={param.label} wide>
          <OnOff label={param.label} value={shown} onChange={set} />
          {reset}
        </Row>
      )
    case 'expression':
      return row(<Formula label={param.label} value={shown} onChange={set} />)
    case 'action':
      return (
        <Row label={param.label} wide>
          <ActionList label={param.label} value={shown} onChange={set} />
        </Row>
      )
    default:
      if (/^(place|app)$/i.test(param.name)) {
        return (
          <>
            {row(<PlaceField label={param.label} value={shown} onChange={set} />)}
            {typeof shown === 'string' && shown && !shown.includes('{{') && studio.apps.length > 0 && (
              <Row label="App">
                <AppChoice place={shown} />
              </Row>
            )}
          </>
        )
      }
      return row(
        <Bindable label={param.label} value={shown} onChange={set}>
          <Field label={param.label} value={typeof shown === 'string' ? shown : ''} onChange={set} />
        </Bindable>,
      )
  }
}

/** A switch that can also follow data. */
function OnOff({ value, onChange, label }: { value: Json | undefined; onChange: (v: Json) => void; label: string }) {
  const data = typeof value === 'string' && value !== 'true' && value !== 'false'
  const on = value === true || value === 'true'
  return (
    <div className="condition">
      <Switch
        label={label}
        value={data ? 'data' : on ? 'on' : 'off'}
        options={[['off', 'Off', 'Off'], ['on', 'On', 'On'], ['data', 'Depends', 'Depends on data']]}
        onChange={(v) => onChange(v === 'data' ? 'available(media.title)' : v === 'on')}
      />
      {data && <Condition label={label} value={value} onChange={(v) => onChange(v ?? false)} />}
    </div>
  )
}

/** A bare formula, with the list of data to start from. */
function Formula({ value, onChange, label }: { value: Json | undefined; onChange: (v: Json | undefined) => void; label: string }) {
  return (
    <div className="bindable">
      <Field label={label} mono value={typeof value === 'string' ? value : value === undefined ? '' : String(value)} onChange={(t) => onChange(t.trim() || undefined)} />
      <Popover face={<Icon name="data" />} label={`${label}: choose data`} className="icon-button">
        {(close) => (
          <DataList
            onPick={(key) => {
              onChange(key)
              close()
            }}
          />
        )}
      </Popover>
    </div>
  )
}

/** A place the user can put an app into. Equal names mean the same app. */
function PlaceField({ value, onChange, label }: { value: Json | undefined; onChange: (v: Json | undefined) => void; label: string }) {
  return (
    <Field
      label={label}
      mono
      value={typeof value === 'string' ? value : ''}
      list={appPlaces(editor().doc)}
      onChange={(t) => {
        if (!/^[A-Za-z][A-Za-z0-9._-]*$/.test(t) && !t.includes('{{')) return false
        onChange(t)
      }}
    />
  )
}

function IconPicker({ value, onChange, label, folder = 'icons' }: { value: Json | undefined; onChange: (v: string) => void; label: string; folder?: 'icons' | 'images' }) {
  const doc = editor().doc
  const files = [...doc.files.keys()].filter((p) => p.startsWith(`assets/${folder}/`)).sort()
  const name = typeof value === 'string' && value ? value.slice(value.lastIndexOf('/') + 1).replace(/\.\w+$/, '') : 'Choose'
  return (
    <Popover
      label={label}
      className="color-button"
      face={
        <>
          {typeof value === 'string' && doc.files.has(value) && <FileImage path={value} />}
          <span>{name}</span>
        </>
      }
    >
      {(close) => (
        <div className="icon-grid">
          {files.map((p) => (
            <button
              key={p}
              aria-pressed={p === value}
              title={p.slice(p.lastIndexOf('/') + 1)}
              onClick={() => {
                onChange(p)
                close()
              }}
            >
              <FileImage path={p} />
            </button>
          ))}
          {files.length === 0 && <p className="note">Add files under Assets first.</p>}
        </div>
      )}
    </Popover>
  )
}

const urls = new WeakMap<Uint8Array, string>()

/** A picture file of the theme, as the browser shows it. */
export function FileImage({ path }: { path: string }) {
  const bytes = editor().doc.files.get(path)
  if (!(bytes instanceof Uint8Array)) return null
  let url = urls.get(bytes)
  if (!url) {
    const type = path.endsWith('.svg') ? 'image/svg+xml' : path.endsWith('.png') ? 'image/png' : 'image/jpeg'
    url = URL.createObjectURL(new Blob([bytes.slice()], { type }))
    urls.set(bytes, url)
  }
  return <img className={path.endsWith('.svg') ? 'file-image glyph' : 'file-image'} src={url} alt="" />
}

// ------------------------------------------------------------------------------------------------ position and size

const ANCHORS = {
  x: [
    ['start', 'Left', 'left'],
    ['center', 'Centre', 'centerX'],
    ['end', 'Right', 'right'],
    ['both', 'Both', ''],
  ],
  y: [
    ['start', 'Top', 'top'],
    ['center', 'Centre', 'centerY'],
    ['end', 'Bottom', 'bottom'],
    ['both', 'Both', ''],
  ],
} as const

function Place({ entry, node, set }: Own) {
  const s = useStudio()
  const box = boxOf(node)
  const rect = studio.measure(entry.id)
  const parent = entry.parent ? studio.measure(entry.parent) : null
  const free = parent?.layout === 'free'
  const screen = s.editor!.screen
  const spaces = tokenNames('space')
  const setBox = (key: string, v: Json | undefined) => set(['box', key], v, 'Change position')
  const axis = (a: Axis) => {
    const anchor = anchorOf(box, a)
    const keys = a === 'x' ? (['left', 'right'] as const) : (['top', 'bottom'] as const)
    const names = a === 'x' ? ['Left', 'Right'] : ['Top', 'Bottom']
    const center = a === 'x' ? 'centerX' : 'centerY'
    return (
      <div className="axis">
        <Switch
          label={a === 'x' ? 'Held horizontally by' : 'Held vertically by'}
          value={anchor}
          options={ANCHORS[a].map(([v, l]) => [v, l, v === 'both' ? `${names[0]} and ${names[1]!.toLowerCase()} edge: grows with the screen` : `${l}${v === 'center' ? '' : ' edge'}`] as const)}
          onChange={(v) => setAnchor(editor(), entry.id, a, v as Anchor, studio.measure)}
        />
        <div className="pair">
          {anchor === 'center' && (
            <Labelled text="Offset">
              <NumberField label="Offset from the centre" value={box[center]} placeholder="0" words={spaces} percent onChange={(v) => setBox(center, v ?? 0)} />
            </Labelled>
          )}
          {(anchor === 'start' || anchor === 'both') && (
            <Labelled text={names[0]!}>
              <NumberField label={names[0]!} value={box[keys[0]]} placeholder="0" words={spaces} percent onChange={(v) => setBox(keys[0], v ?? (anchor === 'both' ? 0 : undefined))} />
            </Labelled>
          )}
          {(anchor === 'end' || anchor === 'both') && (
            <Labelled text={names[1]!}>
              <NumberField label={names[1]!} value={box[keys[1]]} placeholder="0" words={spaces} percent onChange={(v) => setBox(keys[1], v ?? 0)} />
            </Labelled>
          )}
        </div>
      </div>
    )
  }
  const size = (key: 'width' | 'height') => {
    const v = box[key]
    const now = rect ? round(rect[key]) : 0
    const mode = v === undefined ? 'auto' : v === 'hug' ? 'hug' : 'fixed'
    const both = free && anchorOf(box, key === 'width' ? 'x' : 'y') === 'both'
    if (both) return <span className="note">{now}, between the edges</span>
    return (
      <div className="size-field">
        <NumberField label={key === 'width' ? 'Width' : 'Height'} value={mode === 'fixed' ? v : undefined} placeholder={String(now)} words={tokenNames('size')} percent min={0} onChange={(x) => setBox(key, x)} />
        <Choice
          label={key === 'width' ? 'How the width is found' : 'How the height is found'}
          value={mode}
          options={[['fixed', 'Fixed'], ['hug', 'Fits content'], ['auto', 'Automatic']]}
          onChange={(m) => setBox(key, m === 'fixed' ? now : m === 'hug' ? 'hug' : undefined)}
        />
      </div>
    )
  }
  return (
    <Section title="Position and size">
      {free && axis('x')}
      {free && axis('y')}
      <Row label="Width">{size('width')}</Row>
      <Row label="Height">{size('height')}</Row>
      {parent && (parent.layout === 'row' || parent.layout === 'column') && (
        <Check value={typeof box['grow'] === 'number' && box['grow'] > 0} onChange={(v) => setBox('grow', v ? 1 : undefined)}>
          Takes the space that is left
        </Check>
      )}
      {parent && !free && <p className="note">The container around it decides where it is. Drag it to change the order.</p>}
      <Check value={hasOwnBox(entry.node, screen)} onChange={(v) => setOwnBox(editor(), entry.id, v)}>
        A place of its own on “{screen}” screens
      </Check>
    </Section>
  )
}

function Labelled({ text, children }: { text: string; children: ReactNode }) {
  return (
    <label className="labelled">
      <span>{text}</span>
      {children}
    </label>
  )
}

// ------------------------------------------------------------------------------------------------ content

const FLOW = [['start', 'Left'], ['center', 'Centre'], ['end', 'Right']] as const

function Content({ entry, node, set }: Own) {
  const doc = editor().doc
  switch (entry.type) {
    case 'text':
      return (
        <Section title="Text">
          <Bindable label="Text" value={node['text']} onChange={(v) => set(['text'], v ?? 'Text', 'Change text')}>
            <Field id="field-text" label="Text" lines={2} value={typeof node['text'] === 'string' ? node['text'] : ''} onChange={(t) => set(['text'], t, 'Change text')} />
          </Bindable>
          <Row label="Without data">
            <Field label="Shown when there is no value" value={typeof node['fallback'] === 'string' ? node['fallback'] : ''} placeholder="—" onChange={(t) => set(['fallback'], t === '' ? undefined : t)} />
          </Row>
          <Row label="Style">
            <Choice label="Text style" value={String(node['style'] ?? '')} options={tokenNames('type').map((t) => [t, t.slice(6)] as const)} onChange={(v) => set(['style'], v, 'Change text style')} />
          </Row>
          <Row label="Colour">
            <ColorField label="Text colour" value={node['color']} onChange={(v) => set(['color'], v, 'Change colour')} none={false} />
          </Row>
          <Row label="Alignment">
            <Switch label="Alignment" value={String(node['align'] ?? 'start')} options={FLOW.map(([v, l]) => [v, l, l] as const)} onChange={(v) => set(['align'], v === 'start' ? undefined : v)} />
          </Row>
          <Row label="Lines">
            <NumberField label="Most lines" value={node['maxLines']} placeholder="1" min={1} max={100} onChange={(v) => set(['maxLines'], v)} />
          </Row>
          <Row label="If too long">
            <Choice label="Text that is too long" value={String(node['overflow'] ?? 'ellipsis')} options={[['ellipsis', 'Ends with …'], ['clip', 'Is cut off']]} onChange={(v) => set(['overflow'], v === 'ellipsis' ? undefined : v)} />
          </Row>
        </Section>
      )
    case 'icon':
      return (
        <Section title="Icon">
          <Row label="Drawing">
            <Bindable label="Icon" value={node['icon']} kinds={['picture']} onChange={(v) => set(['icon'], v ?? [...doc.files.keys()].find((p) => p.startsWith('assets/icons/')) ?? '')}>
              <IconPicker label="Icon" value={node['icon']} onChange={(v) => set(['icon'], v, 'Change icon')} />
            </Bindable>
          </Row>
          <Row label="Size">
            <NumberField label="Icon size" value={node['size']} words={tokenNames('size')} min={1} onChange={(v) => set(['size'], v)} />
          </Row>
          <Row label="Colour">
            <ColorField label="Icon colour" value={node['color']} onChange={(v) => set(['color'], v, 'Change colour')} />
          </Row>
        </Section>
      )
    case 'image':
      return (
        <Section title="Image">
          <Row label="Picture">
            <Bindable label="Picture" value={node['src']} kinds={['picture']} onChange={(v) => set(['src'], v ?? [...doc.files.keys()].find((p) => p.startsWith('assets/images/')) ?? '{{ media.albumArt }}')}>
              <IconPicker label="Picture" folder="images" value={node['src']} onChange={(v) => set(['src'], v, 'Change picture')} />
            </Bindable>
          </Row>
          <Row label="Fills its box">
            <Choice label="How it fills its box" value={String(node['fit'] ?? 'cover')} options={[['cover', 'Completely, cut off'], ['contain', 'Whole picture'], ['fill', 'Stretched']]} onChange={(v) => set(['fit'], v)} />
          </Row>
        </Section>
      )
    case 'shape':
      return (
        <Section title="Shape">
          <Row label="Form">
            <Choice label="Form" value={String(node['shape'] ?? 'rect')} options={[['rect', 'Rectangle'], ['ellipse', 'Circle'], ['line', 'Line'], ['arc', 'Arc'], ...(node['shape'] === 'path' ? ([['path', 'Outline']] as const) : [])]} onChange={(v) => changeShape(entry.id, v, node)} />
          </Row>
          {node['shape'] === 'arc' && (
            <Row label="From, to">
              <NumberField label="Start angle" value={node['start']} placeholder="0" onChange={(v) => set(['start'], v)} />
              <NumberField label="End angle" value={node['end']} placeholder="360" onChange={(v) => set(['end'], v)} />
            </Row>
          )}
        </Section>
      )
    case 'progress':
    case 'gauge':
      return (
        <Section title={entry.type === 'gauge' ? 'Gauge' : 'Level'}>
          <Row label="Value, 0 to 1" wide>
            <Bindable label="Value" kinds={['number']} value={node['value']} onChange={(v) => set(['value'], typeof v === 'string' ? levelOf(v) : (v ?? 0.5), 'Change value')}>
              <NumberField label="Value" value={node['value']} min={0} max={1} step={0.05} onChange={(v) => set(['value'], v ?? 0)} />
            </Bindable>
          </Row>
          <Row label="Filled part">
            <ColorField label="Colour of the filled part" value={node['fill']} onChange={(v) => set(['fill'], v, 'Change colour')} />
          </Row>
          <Row label="Background">
            <ColorField label="Colour of the background" value={node['track']} onChange={(v) => set(['track'], v, 'Change colour')} />
          </Row>
          {entry.type === 'gauge' ? (
            <>
              <Row label="From, to">
                <NumberField label="Start angle" value={node['startAngle']} onChange={(v) => set(['startAngle'], v)} />
                <NumberField label="End angle" value={node['endAngle']} onChange={(v) => set(['endAngle'], v)} />
              </Row>
              <Row label="Line width">
                <NumberField label="Line width" value={node['thickness']} min={1} onChange={(v) => set(['thickness'], v)} />
              </Row>
              <Row label="Ends">
                <Choice label="Ends of the line" value={String(node['cap'] ?? 'butt')} options={[['butt', 'Straight'], ['round', 'Round']]} onChange={(v) => set(['cap'], v)} />
              </Row>
            </>
          ) : (
            <Row label="Fills up">
              <Choice label="Direction" value={String(node['direction'] ?? 'right')} options={[['right', 'To the right'], ['left', 'To the left'], ['up', 'Upwards'], ['down', 'Downwards']]} onChange={(v) => set(['direction'], v === 'right' ? undefined : v)} />
            </Row>
          )}
        </Section>
      )
    case 'repeat':
      return (
        <Section title="List">
          <Row label="Shows">
            <Choice label="List" value={String(node['source'] ?? '')} options={CATALOG.filter((k) => k.kind === 'list').map((k) => [k.key, k.label.replace(/:.*/, '')] as const)} onChange={(v) => set(['source'], v)} />
          </Row>
          <Row label="At most">
            <NumberField label="Most items" value={node['limit']} placeholder="500" min={1} max={1000} onChange={(v) => set(['limit'], v)} />
          </Row>
        </Section>
      )
    case 'scroll':
      return (
        <Section title="Scrolling">
          <Row label="Direction">
            <Choice label="Direction" value={String(node['direction'] ?? 'vertical')} options={[['vertical', 'Up and down'], ['horizontal', 'Sideways']]} onChange={(v) => set(['direction'], v)} />
          </Row>
        </Section>
      )
    default:
      return null
  }
}

/** A level has to be a number. What the list of data gives is made for texts. */
function levelOf(text: string): string {
  const m = /^\{\{\s*format\(\s*([A-Za-z0-9._-]+)\s*,[^)]*\)\s*\}\}$/.exec(text)
  const key = m?.[1] ?? /^\{\{\s*([A-Za-z0-9._-]+)\s*\}\}$/.exec(text)?.[1]
  return key ? `{{ ${key} ?? 0 }}` : text
}

function changeShape(id: string, shape: string, node: JsonObject) {
  editor().edit('Change form', (d) => {
    d.setNode(id, ['shape'], shape)
    // Lines and arcs are nothing but a stroke.
    if ((shape === 'line' || shape === 'arc') && !isObject(node['stroke'])) {
      d.setNode(id, ['stroke'], { color: typeof node['fill'] === 'string' ? node['fill'] : '#FFFFFF', width: shape === 'arc' ? 8 : 2 })
      d.setNode(id, ['fill'], undefined)
    }
    if (shape === 'rect' || shape === 'ellipse') {
      if (node['fill'] === undefined && isObject(node['stroke'])) d.setNode(id, ['fill'], node['stroke']['color'])
      for (const k of ['start', 'end']) d.setNode(id, [k], undefined)
    }
    if (shape !== 'rect') d.setNode(id, ['radius'], undefined)
  })
}

// ------------------------------------------------------------------------------------------------ containers

function Arrangement({ entry, node, set }: Own) {
  if (entry.type !== 'frame' && entry.type !== 'repeat' && entry.type !== 'scroll') return null
  const layout = isObject(node['layout']) ? node['layout'] : {}
  const type = typeof layout['type'] === 'string' ? layout['type'] : 'free'
  const spaces = tokenNames('space')
  const change = (key: string, v: Json | undefined) => set(['layout', key], v, 'Change arrangement')
  const arrange = (t: string) => {
    if (t === 'free') set(['layout'], undefined, 'Change arrangement')
    else set(['layout'], { ...layout, type: t, ...(t === 'grid' && layout['columns'] === undefined ? { columns: 2 } : {}) }, 'Change arrangement')
  }
  return (
    <Section title="Content">
      <Row label="Arranged">
        <Choice label="Arrangement" value={type} options={[['free', 'Freely'], ['row', 'In a row'], ['column', 'In a column'], ['grid', 'In a grid']]} onChange={arrange} />
      </Row>
      {type !== 'free' && (
        <Row label="Gap">
          <NumberField label="Gap" value={layout['gap']} placeholder="0" min={0} words={spaces} onChange={(v) => change('gap', v)} />
        </Row>
      )}
      {type === 'grid' && (
        <Row label="Columns">
          <NumberField label="Columns" value={layout['columns']} min={1} max={64} onChange={(v) => change('columns', v ?? 1)} />
        </Row>
      )}
      {(type === 'row' || type === 'column') && (
        <>
          <Row label={type === 'row' ? 'Vertically' : 'Horizontally'}>
            <Choice
              label="Across the direction"
              value={String(layout['align'] ?? 'start')}
              options={[['start', type === 'row' ? 'Top' : 'Left'], ['center', 'Centre'], ['end', type === 'row' ? 'Bottom' : 'Right'], ['stretch', 'Stretched'], ...(type === 'row' ? ([['baseline', 'On the text line']] as const) : [])]}
              onChange={(v) => change('align', v === 'start' ? undefined : v)}
            />
          </Row>
          <Row label="Spread">
            <Choice label="Along the direction" value={String(layout['justify'] ?? 'start')} options={[['start', 'At the start'], ['center', 'In the middle'], ['end', 'At the end'], ['between', 'From edge to edge']]} onChange={(v) => change('justify', v === 'start' ? undefined : v)} />
          </Row>
        </>
      )}
      <Row label="Padding">
        <Sides value={node['padding']} words={spaces} onChange={(v) => set(['padding'], v, 'Change padding')} />
      </Row>
      <Check value={node['clip'] === true} onChange={(v) => set(['clip'], v || undefined)}>
        Cuts off what reaches over the edge
      </Check>
    </Section>
  )
}

/** One number for all sides, or top, right, bottom and left. */
function Sides({ value, onChange, words, names = ['Top', 'Right', 'Bottom', 'Left'] }: { value: Json | undefined; onChange: (v: Json | undefined) => void; words: readonly string[]; names?: readonly string[] }) {
  const four = Array.isArray(value) ? (value.length === 2 ? [value[0]!, value[1]!, value[0]!, value[1]!] : value) : null
  if (!four) {
    return (
      <>
        <NumberField label="All sides" value={value} placeholder="0" min={0} words={words} onChange={onChange} />
        <IconButton icon="frame" label="Set each side" onClick={() => onChange(Array(4).fill(value ?? 0) as Json[])} />
      </>
    )
  }
  return (
    <div className="sides">
      {names.map((n, i) => (
        <NumberField key={n} label={n} value={four[i]} min={0} words={words} onChange={(v) => onChange(four.map((x, j) => (i === j ? (v ?? 0) : x)))} />
      ))}
      <IconButton icon="frame" label="One value for all" active onClick={() => onChange(four[0] === 0 ? undefined : four[0])} />
    </div>
  )
}

// ------------------------------------------------------------------------------------------------ look

const BOXES = new Set(['frame', 'repeat', 'scroll', 'shape'])

function Look({ entry, node, set }: Own) {
  const boxed = BOXES.has(entry.type)
  const stroke = isObject(node['stroke']) ? node['stroke'] : null
  const shadow = isObject(node['shadow']) ? node['shadow'] : null
  const line = node['shape'] === 'line' || node['shape'] === 'arc'
  const rounded = (boxed && !line && node['shape'] !== 'ellipse') || entry.type === 'image' || entry.type === 'icon' || entry.type === 'progress'
  return (
    <Section title="Appearance">
      {boxed && !line && (
        <Row label="Fill">
          <ColorField label="Fill" value={node['fill']} onChange={(v) => set(['fill'], v, 'Change fill')} />
        </Row>
      )}
      {boxed && (
        <Row label={line ? 'Line' : 'Border'}>
          <ColorField label={line ? 'Line colour' : 'Border colour'} value={stroke?.['color']} none={!line} onChange={(v) => set(['stroke'], v === undefined ? undefined : { width: 1, ...stroke, color: v }, 'Change border')} />
          {stroke && <NumberField label="Line width" value={stroke['width']} placeholder="1" min={0} words={tokenNames('stroke')} onChange={(v) => set(['stroke', 'width'], v)} />}
        </Row>
      )}
      {rounded && (
        <Row label="Corners">
          <Sides value={node['radius']} words={tokenNames('radius')} names={['Top left', 'Top right', 'Bottom right', 'Bottom left']} onChange={(v) => set(['radius'], v, 'Change corners')} />
        </Row>
      )}
      {boxed && (
        <Row label="Shadow">
          <ColorField label="Shadow colour" value={shadow?.['color']} onChange={(v) => set(['shadow'], v === undefined ? undefined : { x: 0, y: 8, blur: 24, ...shadow, color: v }, 'Change shadow')} />
        </Row>
      )}
      {shadow && (
        <Row label="Offset, softness">
          <NumberField label="Shadow to the right" value={shadow['x']} placeholder="0" onChange={(v) => set(['shadow', 'x'], v ?? 0)} />
          <NumberField label="Shadow downwards" value={shadow['y']} placeholder="0" onChange={(v) => set(['shadow', 'y'], v ?? 0)} />
          <NumberField label="Softness of the shadow" value={shadow['blur']} placeholder="0" min={0} onChange={(v) => set(['shadow', 'blur'], v ?? 0)} />
        </Row>
      )}
      <Row label="Opacity">
        <NumberField label="Opacity" value={node['opacity']} placeholder="1" min={0} max={1} step={0.05} onChange={(v) => set(['opacity'], v, 'Change opacity')} />
      </Row>
    </Section>
  )
}

// ------------------------------------------------------------------------------------------------ actions

function Actions({ entry, node, set }: Own) {
  const on = isObject(node['on']) ? node['on'] : {}
  const count = Object.keys(on).length
  // The outermost node of a page covers the screen: nothing to press there.
  if (entry.type === 'pageHost' || entry.type === 'slot') return null
  return (
    <Section title="When pressed" closed={count === 0}>
      <Row label="Tap" wide>
        <ActionList label="Tap" value={on['tap']} onChange={(v) => set(['on', 'tap'], v, 'Change action')} />
      </Row>
      <Row label="Press and hold" wide>
        <ActionList label="Press and hold" value={on['longPress']} onChange={(v) => set(['on', 'longPress'], v, 'Change action')} />
      </Row>
    </Section>
  )
}

function ActionList({ value, onChange, label }: { value: Json | undefined; onChange: (v: Json | undefined) => void; label: string }) {
  const s = useStudio()
  if (isBound(value)) return <Field label={label} mono value={value} onChange={(t) => onChange(t || undefined)} />
  const list = Array.isArray(value) ? value.filter(isObject) : []
  const write = (next: JsonObject[]) => onChange(next.length > 0 ? next : undefined)
  const doc = editor().doc
  const start = (name: string): JsonObject => {
    const out: JsonObject = { do: name }
    for (const p of ACTIONS.find((a) => a.name === name)?.params ?? []) {
      if (p.kind === 'page') out[p.name] = doc.start
      else if (p.kind === 'place') out[p.name] = appPlaces(doc)[0] ?? 'home.1'
      else if (p.kind === 'target') out[p.name] = 'menu'
      else if (p.kind === 'state') out[p.name] = s.frame?.theme.states[0]?.name ?? ''
      else out[p.name] = ''
    }
    return out
  }
  return (
    <div className="actions">
      {list.map((a, i) => {
        const name = String(a['do'] ?? '')
        const kind = ACTIONS.find((k) => k.name === name)
        const put = (x: JsonObject) => write(list.map((y, j) => (i === j ? x : y)))
        return (
          <div className="action" key={i}>
            <Choice label={`${label}, action ${i + 1}`} value={name} options={ACTIONS.map((k) => [k.name, k.label] as const)} onChange={(v) => put(start(v))} />
            <IconButton icon="close" label="Remove this action" onClick={() => write(list.filter((_, j) => j !== i))} />
            {kind?.params.map((p) => {
              const v = typeof a[p.name] === 'string' ? (a[p.name] as string) : a[p.name] === undefined ? '' : String(a[p.name])
              const change = (x: Json | undefined) => put({ ...a, [p.name]: x ?? '' })
              return (
                <Row key={p.name} label={p.label}>
                  {isBound(v) ? (
                    <Field label={p.label} mono value={v} onChange={change} />
                  ) : p.kind === 'page' ? (
                    <Choice label={p.label} value={v} options={doc.pages.map((x) => [x.id, x.name] as const)} onChange={change} />
                  ) : p.kind === 'target' ? (
                    <Choice label={p.label} value={v} options={SYSTEM_TARGETS.map((x) => [x.id, x.label] as const)} onChange={change} />
                  ) : p.kind === 'place' ? (
                    <PlaceField label={p.label} value={v} onChange={change} />
                  ) : p.kind === 'state' ? (
                    <Choice label={p.label} value={v} options={(s.frame?.theme.states ?? []).map((x) => [x.name, x.name] as const)} onChange={change} />
                  ) : (
                    <Field label={p.label} value={v} onChange={(t) => change(t === 'true' ? true : t === 'false' ? false : t)} />
                  )}
                </Row>
              )
            })}
          </div>
        )
      })}
      <button className="add" onClick={() => write([...list, start('nav.open')])}>
        <Icon name="plus" size={14} /> Add an action
      </button>
    </div>
  )
}

// ------------------------------------------------------------------------------------------------ visibility

const OPERATORS: Record<string, readonly (readonly [Operator, string])[]> = {
  boolean: [['true', 'is on'], ['false', 'is off'], ['available', 'is known'], ['missing', 'is not known']],
  number: [['<=', 'is at most'], ['>=', 'is at least'], ['<', 'is below'], ['>', 'is above'], ['==', 'is exactly'], ['available', 'is known'], ['missing', 'is not known']],
  text: [['==', 'is'], ['!=', 'is not'], ['available', 'is known'], ['missing', 'is not known']],
  other: [['available', 'is known'], ['missing', 'is not known']],
}

function Visibility({ entry, node, set }: Own) {
  if (entry.type === 'pageHost') return null
  const v = typeof node['visibleWhen'] === 'string' ? node['visibleWhen'] : undefined
  return (
    <Section title="Visibility" closed={v === undefined}>
      <Condition label="Shown when" value={v} onChange={(x) => set(['visibleWhen'], x, 'Change visibility')} />
    </Section>
  )
}

/** "Data, comparison, value", or a formula for everything else. */
function Condition({ value, onChange, label }: { value: string | undefined; onChange: (v: string | undefined) => void; label: string }) {
  const simple = value === undefined ? null : parseCondition(value)
  const [formula, setFormula] = useState(value !== undefined && !simple)
  const picker = (face: ReactNode, className: string) => (
    <Popover label={`${label}: choose data`} face={face} className={className}>
      {(close) => (
        <DataList
          onPick={(key, _, kind) => {
            const op = (OPERATORS[kind] ?? OPERATORS['other']!)[0]![0]
            onChange(writeCondition({ key, op, value: kind === 'number' ? '0' : kind === 'text' ? '' : '' }, kind === 'text'))
            setFormula(false)
            close()
          }}
        />
      )}
    </Popover>
  )
  if (value === undefined) {
    return (
      <div className="condition">
        <span className="note">Always</span>
        {picker('Only when …', 'add')}
      </div>
    )
  }
  const info = simple ? CATALOG.find((k) => k.key === simple.key) : null
  const ops = OPERATORS[info?.kind ?? 'other'] ?? OPERATORS['other']!
  const asks = simple && !['available', 'missing', 'true', 'false'].includes(simple.op)
  return (
    <div className="condition">
      {simple && !formula ? (
        <>
          {picker(info?.label ?? simple.key, 'color-button')}
          <Choice label="Comparison" value={simple.op} options={ops} onChange={(op) => onChange(writeCondition({ ...simple, op: op as Operator }, info?.kind === 'text'))} />
          {asks && <Field label="Compared with" value={simple.value} onChange={(t) => (info?.kind === 'number' && !/^-?\d+(\.\d+)?$/.test(t) ? false : onChange(writeCondition({ ...simple, value: t }, info?.kind === 'text')))} />}
        </>
      ) : (
        <Field label={`${label}, formula`} mono lines={2} value={value} onChange={(t) => (t.trim() ? onChange(t) : false)} />
      )}
      <div className="condition-foot">
        {simple && (
          <button className="link" onClick={() => setFormula(!formula)}>
            {formula ? 'Simple view' : 'Formula'}
          </button>
        )}
        <button className="link" onClick={() => onChange(undefined)}>
          Remove
        </button>
      </div>
    </div>
  )
}

// ------------------------------------------------------------------------------------------------ motion

const APPEARS: Record<string, JsonObject> = {
  fade: { opacity: 0 },
  rise: { opacity: 0, translate: [0, 24] },
  grow: { opacity: 0, scale: 0.9 },
}
/** The properties of each type that change with data. */
const MOVING: Record<string, readonly string[]> = { progress: ['value'], gauge: ['value'], text: ['color', 'opacity'], icon: ['color', 'opacity'], shape: ['fill', 'opacity'], frame: ['fill', 'opacity'] }

function Motion({ entry, node, set }: Own) {
  const motions = tokenNames('motion')
  if (motions.length === 0 || entry.type === 'pageHost') return null
  const enter = isObject(node['enter']) ? node['enter'] : null
  const from = isObject(enter?.['from']) ? enter['from'] : null
  const appears = !enter ? '' : from && 'scale' in from ? 'grow' : from && 'translate' in from ? 'rise' : 'fade'
  const moving = MOVING[entry.type]
  const transitions = isObject(node['transitions']) ? node['transitions'] : {}
  const change = moving ? transitions[moving[0]!] : undefined
  const names = motions.map((m) => [m, m.slice(8)] as const)
  return (
    <Section title="Motion" closed={!enter && change === undefined}>
      <Row label="Appears">
        <Choice label="How it appears" value={appears} options={[['', 'At once'], ['fade', 'Fading in'], ['rise', 'Rising'], ['grow', 'Growing']]} onChange={(v) => set(['enter'], v ? { ...(enter ?? { motion: motions[0]! }), from: APPEARS[v]! } : undefined, 'Change motion')} />
        {enter && <Choice label="Speed of appearing" value={String(enter['motion'] ?? '')} options={names} onChange={(v) => set(['enter', 'motion'], v)} />}
      </Row>
      {moving && (
        <Row label="Changes">
          <Choice label="How changes happen" value={typeof change === 'string' ? change : ''} options={[['', 'At once'], ...names]} onChange={(v) => set(['transitions'], v ? { ...transitions, ...Object.fromEntries(moving.map((m) => [m, v])) } : undefined, 'Change motion')} />
        </Row>
      )}
    </Section>
  )
}
