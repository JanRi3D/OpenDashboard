import {
  addChoice,
  addOption,
  addPalette,
  addState,
  addToken,
  changeOption,
  changePalette,
  changeState,
  choiceSet,
  getIn,
  isObject,
  isSplit,
  optionsOf,
  palettesOf,
  removeChoice,
  removeOption,
  removePalette,
  removeState,
  removeToken,
  renameToken,
  setChoiceToken,
  setToken,
  setTokenColor,
  splitChoice,
  stateUses,
  statesOf,
  tokenColor,
  tokenUses,
  tokensOf,
  type Choice as Answer,
  type Json,
  type Option,
  type State,
  type StateType,
  type TokenGroup,
} from '@opendashboard/studio-core'
import { useState } from 'react'
import { Check, Choice, ColorField, Field, HexField, IconButton, NumberField, Popover, Row, Section, Swatch, Switch } from './fields.tsx'
import { MotionToken, motionSummary } from './Motion.tsx'
import { studio, useStudio } from './studio.ts'

const times = (n: number) => (n === 0 ? 'Not used' : `Used ${n === 1 ? 'once' : `${n} times`}`)

/** A name that is written down only when it is finished, because everything that uses it is changed along. */
export function NameField({ value, label, onName }: { value: string; label: string; onName: (n: string) => void }) {
  const [text, setText] = useState<string | null>(null)
  const done = () => {
    if (text !== null && text.trim() && text !== value) onName(text.trim())
    setText(null)
  }
  return (
    <input
      className="field"
      aria-label={label}
      spellCheck={false}
      value={text ?? value}
      onChange={(e) => setText(e.target.value)}
      onBlur={done}
      onKeyDown={(e) => {
        if (e.key === 'Enter') e.currentTarget.blur()
        if (e.key === 'Escape') setText(null)
      }}
    />
  )
}

/** A field and a button that add something with a name. */
export function AddForm({ what, onAdd, children }: { what: string; onAdd: (name: string) => void; children?: React.ReactNode }) {
  const [name, setName] = useState('')
  return (
    <form
      className={children ? 'add-form three' : 'add-form'}
      onSubmit={(e) => {
        e.preventDefault()
        if (!name.trim()) return
        onAdd(name.trim())
        setName('')
      }}
    >
      <input className="field" placeholder={what} aria-label={what} value={name} onChange={(e) => setName(e.target.value)} />
      {children}
      <button className="secondary" disabled={!name.trim()}>
        Add
      </button>
    </form>
  )
}

/** Name, use and removal: the same for everything the theme shares. */
function TokenFoot({ group, name, onGone }: { group: TokenGroup; name: string; onGone?: () => void }) {
  const { doc } = useStudio().editor!
  const uses = tokenUses(doc, group, name)
  const others = tokensOf(doc, group).filter(([n]) => n !== name)
  const value = getIn(doc.theme, ['tokens', group, name])
  const plain = typeof value !== 'object'
  const [instead, setInstead] = useState('')
  const by = instead || (plain ? '' : (others[0]?.[0] ?? ''))
  return (
    <div className="token-foot">
      <Row label="Name">
        <NameField
          label={`Name of ${name}`}
          value={name}
          onName={(n) => {
            onGone?.()
            renameToken(studio.editor!, group, name, n)
          }}
        />
      </Row>
      <Row label={times(uses)}>
        {uses > 0 && (plain || others.length > 0) && (
          <Choice label={`What takes the place of ${name}`} value={by} options={[...(plain ? ([['', 'Then its value']] as const) : []), ...others.map(([n]) => [n, `Then ${n}`] as const)]} onChange={setInstead} />
        )}
        <IconButton
          icon="trash"
          label={`Delete ${name}`}
          disabled={uses > 0 && !plain && others.length === 0}
          onClick={() => {
            onGone?.()
            removeToken(studio.editor!, group, name, uses > 0 && by ? by : null)
          }}
        />
      </Row>
    </div>
  )
}

// ------------------------------------------------------------------------------------------------ colours and palettes

/** The palette the canvas shows. */
function useShownPalette() {
  const s = useStudio()
  const { doc } = s.editor!
  const palettes = palettesOf(doc)
  const modes = doc.theme['modes']
  const id = s.settings.palette ?? (isObject(modes) ? String(modes[s.settings.night ? 'night' : 'day'] ?? '') : '')
  return { doc, palettes, shown: palettes.find((p) => p.id === id) ?? palettes[0] ?? null }
}

export function Colours() {
  const { doc, palettes, shown } = useShownPalette()
  const [asked, setScope] = useState<'all' | 'one' | null>(null)
  const tokens = tokensOf(doc, 'color').map(([n]) => n)
  // Until something else is asked for: the colours that are seen on the canvas. The first palette may have none of its
  // own and be the basic colours; for any other one, changing those would change its neighbours without a word.
  const scope = asked ?? (shown && (shown.id !== palettes[0]!.id || tokens.some((t) => tokenColor(doc, t, shown.id).own)) ? 'one' : 'all')
  const palette = scope === 'one' && shown ? shown.id : null
  const e = studio.editor!
  return (
    <Section title="Colours">
      {shown && (
        <Switch
          label="Which colours"
          value={scope}
          options={[['all', 'Basic colours', 'The colours every palette starts from'], ['one', `Only “${shown.label}”`, `Colours of the palette ${shown.label} alone`]]}
          onChange={(v) => setScope(v as 'all' | 'one')}
        />
      )}
      <div className="token-list">
        {tokens.map((t) => {
          const { value, own } = tokenColor(doc, t, palette)
          const covered = palette === null && shown && tokenColor(doc, t, shown.id).own
          return (
            <div key={t} className="token">
              <Popover
                label={`Colour ${t}`}
                className="color-button"
                face={
                  <>
                    <Swatch color={value} />
                    <span>{t}</span>
                    {covered && <em title={`The palette ${shown.label}, which is shown now, has a colour of its own here`}>own in {shown.label}</em>}
                  </>
                }
              >
                {(close) => (
                  <>
                    <HexField color={value} onChange={(v) => setTokenColor(e, t, palette, v)} />
                    <TokenFoot group="color" name={t} onGone={close} />
                  </>
                )}
              </Popover>
              {palette && own && <IconButton icon="undo" label={`${t}: back to the basic colour`} onClick={() => setTokenColor(e, t, palette, undefined)} />}
            </div>
          )
        })}
      </div>
      <AddForm what="Name of a new colour" onAdd={(n) => addToken(e, 'color', n)} />
      <p className="note">Everything that uses a colour changes with it.</p>
    </Section>
  )
}

export function Palettes() {
  const { doc, palettes, shown } = useShownPalette()
  const modes = isObject(doc.theme['modes']) ? doc.theme['modes'] : {}
  const e = studio.editor!
  return (
    <Section title="Palettes" closed>
      {palettes.map((p) => (
        <div key={p.id} className="palette" aria-current={p.id === shown?.id || undefined}>
          <button className="swatches" aria-label={`Show the palette ${p.label}`} title="Show it on the canvas" onClick={() => studio.setSettings({ palette: p.id })}>
            {['ground', 'surface', 'ink', 'accent'].map((t) => (
              <i key={t} style={{ background: tokenColor(doc, t, p.id).value }} />
            ))}
          </button>
          <Field label={`Name of the palette ${p.label}`} value={p.label} onChange={(t) => (t.trim() ? changePalette(e, p.id, 'label', t) : false)} />
          <Choice label={`${p.label}: dark or light`} value={p.scheme} options={[['dark', 'Dark'], ['light', 'Light']]} onChange={(v) => changePalette(e, p.id, 'scheme', v)} />
          <IconButton
            icon="trash"
            size={14}
            label={`Delete the palette ${p.label}`}
            onClick={() => {
              if (studio.getState().settings.palette === p.id) studio.setSettings({ palette: null })
              removePalette(e, p.id)
            }}
          />
        </div>
      ))}
      <AddForm
        what="Name of a new palette"
        onAdd={(n) => {
          const id = addPalette(e, n, shown?.id ?? null)
          studio.setSettings({ palette: id })
        }}
      />
      {palettes.length > 1 &&
        (['day', 'night'] as const).map((m) => (
          <Row key={m} label={m === 'day' ? 'By day' : 'At night'}>
            <Choice label={m === 'day' ? 'Palette by day' : 'Palette at night'} value={String(modes[m] ?? palettes[0]!.id)} options={palettes.map((p) => [p.id, p.label] as const)} onChange={(v) => e.edit('Change day and night', (d) => d.set('theme.json', ['modes', m], v))} />
          </Row>
        ))}
      <p className="note">
        {palettes.length === 0 ? 'A palette gives the colours of the theme other values, such as for bright daylight.' : 'A new palette starts with the colours that are shown now. Change them under Colours. In the car, people can choose palettes for themselves.'}
      </p>
    </Section>
  )
}

// ------------------------------------------------------------------------------------------------ sizes, shadows, motion

const SIZES: readonly (readonly [TokenGroup, string])[] = [
  ['space', 'Distances'],
  ['size', 'Sizes'],
  ['radius', 'Corners'],
  ['stroke', 'Lines'],
]

/** Numbers the theme shares, such as the margin of every page. */
export function Sizes() {
  const { doc } = useStudio().editor!
  const [group, setGroup] = useState<TokenGroup>('space')
  const e = studio.editor!
  return (
    <Section title="Sizes and distances" closed>
      <Switch label="Which sizes" value={group} options={SIZES.map(([g, l]) => [g, l, l] as const)} onChange={(g) => setGroup(g as TokenGroup)} />
      <div className="token-list">
        {tokensOf(doc, group).map(([n, v]) => (
          <div key={n} className="token number">
            <Popover label={`About ${n}`} className="color-button" face={<span>{n}</span>}>
              {(close) => <TokenFoot group={group} name={n} onGone={close} />}
            </Popover>
            <NumberField label={`Value of ${n}`} value={v} min={0} onChange={(x) => typeof x === 'number' && setToken(e, group, n, [], x)} />
          </div>
        ))}
      </div>
      <AddForm what="Name of a new size" onAdd={(n) => addToken(e, group, n)} />
      <p className="note">Type $ in a number field to use one of them.</p>
    </Section>
  )
}

const numberOf = (v: Json | undefined) => (typeof v === 'number' ? v : 0)

export function Shadows() {
  const { doc } = useStudio().editor!
  const e = studio.editor!
  return (
    <Section title="Shadows" closed>
      {tokensOf(doc, 'shadow').map(([n, v]) => {
        const o = isObject(v) ? v : {}
        const set = (k: string, x: Json | undefined) => setToken(e, 'shadow', n, [k], x ?? 0)
        return (
          <details key={n} className="style" name="shadow-token">
            <summary>
              <b>{n}</b>
              <span>{`${numberOf(o['x'])}, ${numberOf(o['y'])}, soft ${numberOf(o['blur'])}`}</span>
            </summary>
            <Row label="Colour">
              <ColorField label={`Colour of the shadow ${n}`} value={o['color']} none={false} onChange={(x) => x !== undefined && set('color', x)} />
            </Row>
            <Row label="Shifted by">
              <NumberField label={`${n}: to the right`} value={o['x']} onChange={(x) => set('x', x)} />
              <NumberField label={`${n}: downwards`} value={o['y']} onChange={(x) => set('y', x)} />
            </Row>
            <Row label="Softness">
              <NumberField label={`Softness of ${n}`} value={o['blur']} min={0} max={200} onChange={(x) => set('blur', x)} />
            </Row>
            <TokenFoot group="shadow" name={n} />
          </details>
        )
      })}
      <AddForm what="Name of a new shadow" onAdd={(n) => addToken(e, 'shadow', n)} />
      <p className="note">Shadows cost an old head unit a lot of time. Use few, and none on things that move.</p>
    </Section>
  )
}

export function Motions() {
  const { doc } = useStudio().editor!
  const e = studio.editor!
  return (
    <Section title="Speeds of movement" closed>
      {tokensOf(doc, 'motion').map(([n, v]) => (
        <details key={n} className="style" name="motion-token">
          <summary>
            <b>{n}</b>
            <span>{motionSummary(v)}</span>
          </summary>
          <MotionToken name={n} value={v} onChange={(path, x) => setToken(e, 'motion', n, path, x)} />
          <TokenFoot group="motion" name={n} />
        </details>
      ))}
      <AddForm what="Name of a new speed" onAdd={(n) => addToken(e, 'motion', n)} />
      <p className="note">Under “Motion” of anything on the canvas you choose which speed it moves with.</p>
    </Section>
  )
}

// ------------------------------------------------------------------------------------------------ text styles

export function Styles() {
  const s = useStudio()
  const { doc } = s.editor!
  const fonts = s.frame?.theme.fonts ?? []
  const families = [...new Set(fonts.map((f) => f.family))]
  const e = studio.editor!
  return (
    <Section title="Text styles">
      {tokensOf(doc, 'type').map(([id, v]) => {
        if (!isObject(v)) return null
        const weights = fonts.filter((f) => f.family === v['font']).map((f) => f.weight)
        const set = (k: string, x: Json | undefined) => setToken(e, 'type', id, [k], x)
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
            <Row label="Letters">
              <Choice label={`Letters of ${id}`} value={String(v['case'] ?? 'none')} options={[['none', 'As written'], ['upper', 'All capitals'], ['lower', 'All small']]} onChange={(x) => set('case', x === 'none' ? undefined : x)} />
            </Row>
            <TokenFoot group="type" name={id} />
          </details>
        )
      })}
      <AddForm what="Name of a new text style" onAdd={(n) => addToken(e, 'type', n, tokensOf(doc, 'type')[0]?.[0])} />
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

// ------------------------------------------------------------------------------------------------ what people can choose in the car

export function Options() {
  const { doc } = useStudio().editor!
  const options = optionsOf(doc)
  const e = studio.editor!
  return (
    <Section title="Choices for the user" closed>
      {options.map((o, i) => (
        <OneOption key={o.id} option={o} index={i} />
      ))}
      <AddForm what="Name of a new choice" onAdd={(n) => addOption(e, n)} />
      <p className="note">Questions people answer in the settings of the car, such as “Buttons: normal or large”. Each answer can replace colours and sizes of the theme.</p>
    </Section>
  )
}

function OneOption({ option: o, index }: { option: Option; index: number }) {
  const e = studio.editor!
  return (
    <details className="style" name="theme-option">
      <summary>
        <b>{o.label}</b>
        <span>{o.choices.map((c) => c.label).join(', ')}</span>
      </summary>
      <Row label="Name">
        <Field label={`Name of the choice ${o.label}`} value={o.label} onChange={(t) => (t.trim() ? changeOption(e, index, ['label'], t) : false)} />
        <IconButton icon="trash" size={14} label={`Delete the choice ${o.label}`} onClick={() => removeOption(e, index)} />
      </Row>
      <Row label="At first">
        <Choice label={`${o.label}: the answer at first`} value={o.default} options={o.choices.map((c) => [c.id, c.label] as const)} onChange={(v) => changeOption(e, index, ['default'], v)} />
      </Row>
      {o.choices.map((c, k) => (
        <OneAnswer key={c.id} answer={c} option={o} index={index} at={k} />
      ))}
      <AddForm what={`Another answer for ${o.label}`} onAdd={(n) => addChoice(e, index, n)} />
    </details>
  )
}

const CHANGEABLE: readonly TokenGroup[] = ['color', 'size', 'space', 'radius', 'stroke']

function OneAnswer({ answer: c, option: o, index, at }: { answer: Answer; option: Option; index: number; at: number }) {
  const { doc } = useStudio().editor!
  const e = studio.editor!
  const [added, setAdded] = useState(0)
  const split = isSplit(c)
  const schemes: readonly ('dark' | 'light' | null)[] = split ? ['dark', 'light'] : [null]
  const all = CHANGEABLE.flatMap((g) => tokensOf(doc, g).map(([n, v]) => [`${g}.${n}`, v] as const))
  return (
    <div className="answer">
      <div className="answer-head">
        <Field label={`Answer ${at + 1} of ${o.label}`} value={c.label} onChange={(t) => (t.trim() ? changeOption(e, index, ['choices', at, 'label'], t) : false)} />
        <IconButton icon="close" size={13} label={`Delete the answer ${c.label}`} disabled={o.choices.length < 2} onClick={() => removeChoice(e, index, at)} />
      </div>
      {schemes.map((scheme) => {
        const set = choiceSet(c, scheme ?? 'dark')
        const write = (token: string, v: Json | undefined) => setChoiceToken(e, index, at, scheme, token, v)
        const left = all.filter(([t]) => !(t in set))
        return (
          <div key={scheme ?? ''} className="answer-set">
            {scheme && <span className="note">{scheme === 'dark' ? 'On dark palettes' : 'On light palettes'}</span>}
            {Object.entries(set).map(([token, v]) => (
              <Row key={token} label={token.slice(token.indexOf('.') + 1)}>
                {token.startsWith('color.') ? (
                  <ColorField label={`${c.label}: ${token}`} value={v} none={false} onChange={(x) => write(token, x ?? v)} />
                ) : typeof v === 'object' ? (
                  <span className="note">Its own</span>
                ) : (
                  <NumberField label={`${c.label}: ${token}`} value={v} min={0} onChange={(x) => typeof x === 'number' && write(token, x)} />
                )}
                <IconButton icon="close" size={13} label={`${c.label}: leave ${token} as it is`} onClick={() => write(token, undefined)} />
              </Row>
            ))}
            <Choice
              key={added}
              label={`${c.label}: something else to replace${scheme ? ` on ${scheme} palettes` : ''}`}
              value=""
              options={[['', 'Replaces …'], ...left.map(([t]) => [t, t.replace('.', ': ')] as const)]}
              onChange={(t) => {
                const v = all.find(([x]) => x === t)?.[1]
                if (v !== undefined) write(t, v)
                setAdded(added + 1)
              }}
            />
          </div>
        )
      })}
      {c.set !== null && (
        <Check value={split} onChange={(v) => splitChoice(e, index, at, v)}>
          Different on dark and light palettes
        </Check>
      )}
    </div>
  )
}

// ------------------------------------------------------------------------------------------------ states

const STATE_TYPES: readonly (readonly [StateType, string])[] = [
  ['boolean', 'Yes or no'],
  ['choice', 'One of several'],
  ['number', 'Number'],
  ['text', 'Text'],
]

/** What the theme remembers while it runs: which tab is open, whether something is unfolded. */
export function States() {
  const { doc } = useStudio().editor!
  const states = statesOf(doc)
  const [type, setType] = useState<StateType>('boolean')
  const e = studio.editor!
  return (
    <Section title="States" closed>
      {states.map((s) => (
        <OneState key={s.name} state={s} />
      ))}
      <AddForm what="New state" onAdd={(n) => addState(e, n, type)}>
        <Choice label="Kind of the new state" value={type} options={STATE_TYPES} onChange={(v) => setType(v as StateType)} />
      </AddForm>
      <p className="note">What the theme remembers while it runs, such as whether something is unfolded. A button changes it with “Change a state”; “Shown when” and rules look at it as state.name.</p>
    </Section>
  )
}

function OneState({ state: s }: { state: State }) {
  const { doc } = useStudio().editor!
  const e = studio.editor!
  const uses = stateUses(doc, s.name)
  const first = s.default
  return (
    <details className="style" name="theme-state">
      <summary>
        <b>{s.name}</b>
        <span>{STATE_TYPES.find(([t]) => t === s.type)?.[1]}</span>
      </summary>
      {s.type === 'choice' && (
        <Row label="One of, one in each line" wide>
          <Field
            label={`Values of ${s.name}`}
            lines={Math.max(2, Math.min(6, s.values.length))}
            value={s.values.join('\n')}
            onChange={(t) => {
              const list = [...new Set(t.split('\n').map((x) => x.trim()).filter(Boolean))]
              if (list.length === 0) return false
              changeState(e, s.name, 'values', list)
              return true
            }}
          />
        </Row>
      )}
      <Row label="At first">
        {s.type === 'boolean' ? (
          <Choice label={`${s.name} at first`} value={String(first ?? false)} options={[['false', 'No'], ['true', 'Yes']]} onChange={(v) => changeState(e, s.name, 'default', v === 'true')} />
        ) : s.type === 'choice' ? (
          <Choice label={`${s.name} at first`} value={String(first ?? '')} options={s.values.map((v) => [v, v] as const)} onChange={(v) => changeState(e, s.name, 'default', v)} />
        ) : s.type === 'number' ? (
          <NumberField label={`${s.name} at first`} value={first} onChange={(v) => changeState(e, s.name, 'default', v ?? 0)} />
        ) : (
          <Field label={`${s.name} at first`} value={typeof first === 'string' ? first : ''} onChange={(v) => changeState(e, s.name, 'default', v)} />
        )}
      </Row>
      <Row label={times(uses)}>
        <IconButton icon="trash" label={uses > 0 ? 'It is in use and cannot be deleted' : `Delete the state ${s.name}`} disabled={uses > 0} onClick={() => removeState(e, s.name)} />
      </Row>
    </details>
  )
}

