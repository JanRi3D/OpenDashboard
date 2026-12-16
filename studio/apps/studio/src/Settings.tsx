import {
  CATEGORIES,
  addSetting,
  changeSetting,
  growsWithContent,
  getIn,
  instancesOf,
  isObject,
  linkSetting,
  makeSetting,
  moveSetting,
  paramsOf,
  removeSetting,
  sameAsOthers,
  screenLabel,
  settingOf,
  settingType,
  unlinkSetting,
  type Json,
  type NodeEntry,
  type Param,
  type ParamType,
  type Path,
} from '@opendashboard/studio-core'
import { useState, type ReactNode } from 'react'
import { Check, Choice, Field, IconButton, NumberField, Popover, Row, Section } from './fields.tsx'
import { Icon } from './icons.tsx'
import { ValueField } from './Properties.tsx'
import { studio, useStudio } from './studio.ts'

/**
 * A row for one property of a node. Inside a module the property can become a setting of the module, and if it is
 * different on the shown kind of screen, a mark says so and takes that back.
 */
export function P({ entry, label, path, children, wide = false }: { entry: NodeEntry; label: string; path: Path; children: ReactNode; wide?: boolean }) {
  const s = useStudio()
  const { doc, target, screen } = s.editor!
  const key = String(path[0])
  const variant = getIn(entry.node, ['variants', screen, key]) !== undefined
  const linked = target.kind === 'component' ? settingOf(doc, entry.node, path) : null
  const type = target.kind === 'component' && !linked ? settingType(doc, entry.node, path) : null
  const setting = linked && target.kind === 'component' ? paramsOf(doc, target.name).find((p) => p.name === linked) : null
  return (
    <Row label={label} wide={wide} mark={variant ? <OnlyHere entry={entry} property={key} screen={screen} /> : null}>
      {linked ? (
        <button className="chip setting" title="Every use of this module can set it. The value it starts with is in the list of settings of the module." onClick={() => studio.editor!.select([])}>
          Setting “{setting?.label ?? linked}”
        </button>
      ) : (
        children
      )}
      {linked && <IconButton icon="unlink" label={`${label}: no longer a setting`} onClick={() => unlinkSetting(studio.editor!, entry.id, path)} />}
      {type && <MakeSetting id={entry.id} path={path} label={label} type={type} />}
    </Row>
  )
}

/** Says that a property is different on the shown kind of screen, and makes it the same again. */
export function OnlyHere({ entry, property, screen }: { entry: NodeEntry; property: string; screen: string }) {
  const text = `Different on ${screenLabel(screen)} screens. Click to make it the same again.`
  return <button className="differs" aria-label={text} title={text} onClick={() => sameAsOthers(studio.editor!, [entry.id], property)} />
}

function MakeSetting({ id, path, label, type }: { id: string; path: Path; label: string; type: ParamType }) {
  const { doc, target } = useStudio().editor!
  const same = target.kind === 'component' ? paramsOf(doc, target.name).filter((p) => p.type === type) : []
  return (
    <Popover face={<Icon name="setting" />} label={`${label}: make it a setting of the module`} className="icon-button faint">
      {(close) => (
        <NameForm
          first={label}
          button="Make it a setting"
          label="Name of the setting"
          note="Every use of this module can then have its own value."
          onName={(n) => {
            makeSetting(studio.editor!, id, path, n)
            close()
          }}
        >
          {same.length > 0 && (
            <div className="or">
              <span className="note">Or the same as</span>
              {same.map((p) => (
                <button
                  key={p.name}
                  type="button"
                  className="popover-action"
                  onClick={() => {
                    linkSetting(studio.editor!, id, path, p.name)
                    close()
                  }}
                >
                  {p.label}
                </button>
              ))}
            </div>
          )}
        </NameForm>
      )}
    </Popover>
  )
}

/** A name and a button, for the small windows that ask for nothing else. */
export function NameForm({ first = '', button, label, note, onName, children }: { first?: string; button: string; label: string; note?: string; onName: (n: string) => void; children?: ReactNode }) {
  const [name, setName] = useState(first)
  return (
    <form
      className="more"
      onSubmit={(e) => {
        e.preventDefault()
        if (name.trim()) onName(name.trim())
      }}
    >
      <input className="field" autoFocus aria-label={label} placeholder={label} value={name} onFocus={(e) => e.currentTarget.select()} onChange={(e) => setName(e.target.value)} />
      <button className="primary" disabled={!name.trim()}>
        {button}
      </button>
      {note && <p className="note">{note}</p>}
      {children}
    </form>
  )
}

// ------------------------------------------------------------------------------------------------ the module that is open

const TYPES: readonly (readonly [ParamType, string])[] = [
  ['text', 'Text'],
  ['number', 'Number'],
  ['color', 'Colour'],
  ['icon', 'Icon'],
  ['choice', 'Choice'],
  ['condition', 'On or off'],
  ['expression', 'Formula'],
  ['action', 'Action'],
]

/** Shown while a module is open and nothing in it is selected. */
export function ModuleDetails({ name }: { name: string }) {
  const { doc } = useStudio().editor!
  const file = doc.componentFile(name)
  const def = doc.json(file) ?? {}
  const params = paramsOf(doc, name)
  const isModule = def['kind'] === 'module'
  const size = isObject(def['size']) ? def['size'] : {}
  const count = instancesOf(doc, name)
  const set = (path: Path, v: Json | undefined) => studio.editor!.edit('Change module', (d) => d.set(file, path, v), { merge: `component:${path.join('.')}` })
  const setSize = (key: 'min' | 'default', i: number, v: Json | undefined) => {
    const old = Array.isArray(size[key]) ? size[key] : [200, 120]
    if (typeof v === 'number') set(['size', key], old.map((x, j) => (i === j ? v : x)))
  }
  return (
    <>
      <Section title="This module">
        <Row label="Name">
          <Field label="Name of the module" value={String(def['name'] ?? name)} onChange={(t) => (t.trim() ? set(['name'], t) : false)} />
        </Row>
        <Row label="Description" wide>
          <Field label="Description" lines={2} value={String(def['description'] ?? '')} onChange={(t) => set(['description'], t || undefined)} />
        </Row>
        <Check value={isModule} onChange={(v) => set(['kind'], v ? 'module' : undefined)}>
          People can choose it for a place in the car
        </Check>
        {isModule && (
          <>
            <Row label="Belongs to">
              <Choice label="Group of the module" value={String(def['category'] ?? '')} options={CATEGORIES} onChange={(v) => set(['category'], v || undefined)} />
            </Row>
            <Row label="Usual size">
              <NumberField label="Usual width" value={getIn(size, ['default', 0])} min={1} onChange={(v) => setSize('default', 0, v)} />
              {growsWithContent(doc, name) ? (
                <span className="note">as high as its content</span>
              ) : (
                <NumberField label="Usual height" value={getIn(size, ['default', 1])} min={1} onChange={(v) => setSize('default', 1, v)} />
              )}
            </Row>
            <Row label="At least">
              <NumberField label="Smallest width" value={getIn(size, ['min', 0])} min={1} onChange={(v) => setSize('min', 0, v)} />
              <NumberField label="Smallest height" value={getIn(size, ['min', 1])} min={1} onChange={(v) => setSize('min', 1, v)} />
            </Row>
          </>
        )}
        <p className="note">{count === 0 ? 'Not used anywhere yet.' : `Used ${count === 1 ? 'once' : `${count} times`}. Changes apply everywhere.`}</p>
      </Section>
      <Section title="Settings of this module">
        {params.map((p, i) => (
          <OneSetting key={p.name} component={name} param={p} first={i === 0} last={i === params.length - 1} />
        ))}
        <NewSetting component={name} />
        <p className="note">
          {params.length > 0
            ? 'Each use of the module can give these its own values.'
            : 'What should differ from one use to the next becomes a setting: select something in the module and click the sliders beside a property.'}
        </p>
      </Section>
    </>
  )
}

function OneSetting({ component, param: p, first, last }: { component: string; param: Param; first: boolean; last: boolean }) {
  const e = studio.editor!
  const change = (key: 'label' | 'default' | 'values' | 'optional', v: Json | undefined) => changeSetting(e, component, p.name, key, v)
  const chooseFrom = (text: string) => {
    const list = [...new Set(text.split('\n').map((x) => x.trim()).filter(Boolean))]
    if (list.length === 0) return false
    const file = e.doc.componentFile(component)
    e.edit(
      'Change a setting',
      (d) => {
        d.set(file, ['params', p.name, 'values'], list)
        if (!list.includes(String(p.default))) d.set(file, ['params', p.name, 'default'], list[0]!)
      },
      { merge: `param:${component}:${p.name}:values` },
    )
    return true
  }
  return (
    <details className="style" name="module-setting">
      <summary>
        <b>{p.label}</b>
        <span>{TYPES.find(([t]) => t === p.type)?.[1] ?? p.type}</span>
      </summary>
      <Row label="Name">
        <Field label={`Name of the setting ${p.label}`} value={p.label} onChange={(t) => (t.trim() ? change('label', t) : false)} />
      </Row>
      {p.type === 'choice' && (
        <Row label="Choices, one in each line" wide>
          <Field label={`Choices of ${p.label}`} lines={Math.min(6, Math.max(2, p.values.length))} value={p.values.join('\n')} onChange={chooseFrom} />
        </Row>
      )}
      <Row label="Starts with" wide={p.type === 'action' || p.type === 'condition' || p.type === 'text' || p.type === 'expression'}>
        <ValueField type={p.type} name={p.name} label={`Starting value of ${p.label}`} values={p.values} value={p.default} onChange={(v) => change('default', v)} />
      </Row>
      <Check value={p.optional} onChange={(v) => change('optional', v || undefined)}>
        May be left empty
      </Check>
      <div className="tools">
        <IconButton icon="up" label={`Move ${p.label} up`} disabled={first} onClick={() => moveSetting(e, component, p.name, -1)} />
        <IconButton icon="down" label={`Move ${p.label} down`} disabled={last} onClick={() => moveSetting(e, component, p.name, 1)} />
        <IconButton icon="trash" label={`Delete the setting ${p.label}`} onClick={() => removeSetting(e, component, p.name)} />
        <code className="id" title="How formulas inside the module call it">
          props.{p.name}
        </code>
      </div>
    </details>
  )
}

function NewSetting({ component }: { component: string }) {
  const [name, setName] = useState('')
  const [type, setType] = useState<ParamType>('text')
  return (
    <form
      className="add-form three"
      onSubmit={(x) => {
        x.preventDefault()
        if (!name.trim()) return
        addSetting(studio.editor!, component, name.trim(), type)
        setName('')
      }}
    >
      <input className="field" placeholder="New setting" aria-label="Name of a new setting" value={name} onChange={(x) => setName(x.target.value)} />
      <Choice label="Kind of the new setting" value={type} options={TYPES} onChange={(v) => setType(v as ParamType)} />
      <button className="secondary" disabled={!name.trim()}>
        Add
      </button>
    </form>
  )
}
