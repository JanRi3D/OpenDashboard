import { describe, expect, it } from 'vitest'
import { ACTIONS, ELEMENTS, Editor, Preview, commandValue, formatJson, insertNode, insertionIndex, parseBinding, parseCondition, setIn, snap, snapTargets, writeBinding, writeCondition, type Json } from '../src/index.ts'
import { frameOf, readTheme } from './support.ts'

describe('JSON', () => {
  it('changes one place and shares the rest', () => {
    const a = { x: { y: [1, 2] }, z: { k: 1 } }
    const b = setIn(a, ['x', 'y', 1], 3) as typeof a
    expect(b).toEqual({ x: { y: [1, 3] }, z: { k: 1 } })
    expect(b.z).toBe(a.z)
    expect(setIn(a, ['z', 'k'], undefined)).toEqual({ x: { y: [1, 2] } })
    expect(setIn(a, ['q', 'r'], 1)).toEqual({ ...a, q: { r: 1 } })
    expect(setIn(a, ['q', 'r'], undefined)).toBe(a)
  })

  it('writes text that reads back the same, with lines of a bearable length', () => {
    const doc = readTheme()
    for (const path of doc.files.keys()) {
      const v = doc.json(path)
      if (!v) continue
      const text = formatJson(v)
      expect(JSON.parse(text), path).toEqual(v)
      expect(Object.keys(JSON.parse(text) as object)).toEqual(Object.keys(v))
      expect(text.split('\n').filter((l) => l.length > 130 && !l.includes('": "')), path).toEqual([])
    }
  })
})

describe('snapping', () => {
  const inner = { x: 0, y: 0, width: 1000, height: 500 }
  const all = { x: ['start', 'center', 'end'], y: ['start', 'center', 'end'] } as const
  it('pulls to the nearest line within reach', () => {
    const t = snapTargets(inner, [{ x: 100, y: 100, width: 200, height: 50 }])
    const r = snap({ x: 297, y: 400, width: 50, height: 50 }, t, 5, all)
    expect([r.dx, r.dy]).toEqual([3, 0])
    expect(r.guides).toEqual([{ axis: 'x', at: 300, from: 400, to: 450 }])
    expect(snap({ x: 700, y: 400, width: 50, height: 50 }, t, 5, all).guides).toEqual([])
    expect(snap({ x: 477, y: 230, width: 50, height: 50 }, t, 5, all)).toMatchObject({ dx: -2, dy: -5 })
  })
  it('moves only the edge that is dragged', () => {
    const t = snapTargets(inner, [])
    expect(snap({ x: 3, y: 10, width: 994, height: 10 }, t, 5, { x: ['end'], y: [] })).toMatchObject({ dx: 3, dy: 0 })
  })
  it('finds the place in a row, column and grid', () => {
    const row = [0, 100, 200].map((x) => ({ x, y: 0, width: 80, height: 50 }))
    expect([10, 50, 150, 900].map((x) => insertionIndex('row', row, x, 10))).toEqual([0, 1, 2, 3])
    const grid = [0, 1, 2, 3].map((n) => ({ x: (n % 2) * 100, y: Math.floor(n / 2) * 100, width: 80, height: 80 }))
    expect(insertionIndex('grid', grid, 70, 120)).toBe(3)
  })
})

describe('conditions and bindings', () => {
  it('reads back what it writes', () => {
    for (const c of [
      { key: 'media.title', op: 'available', value: '' },
      { key: 'media.title', op: 'missing', value: '' },
      { key: 'vehicle.doors.open', op: 'true', value: '' },
      { key: 'vehicle.doors.open', op: 'false', value: '' },
      { key: 'vehicle.fuel.level', op: '<=', value: '0.12' },
    ] as const) {
      expect(parseCondition(writeCondition(c, false))).toEqual(c)
    }
    expect(parseCondition(writeCondition({ key: 'media.state', op: '==', value: 'playing' }, true))).toEqual({ key: 'media.state', op: '==', value: 'playing' })
    expect(writeCondition({ key: 'vehicle.gear', op: '==', value: '1' }, true)).toBe("vehicle.gear == '1'")
    for (const b of [{ key: 'vehicle.speed', style: 'speed' }, { key: 'media.title', style: '' }]) expect(parseBinding(writeBinding(b))).toEqual(b)
  })
  it('leaves everything else to the formula view', () => {
    for (const t of ['a.b > 1 && c.d', "(media.state ?? 'stopped') == 'playing'", 'count(vehicle.warnings) > 0', 'props.level > 1 ? 2 : 3']) expect(parseCondition(t)).toBeNull()
    expect(parseBinding('{{ a.b }} km')).toBeNull()
  })
})

describe('the library', () => {
  it('offers building blocks the engine accepts and draws', () => {
    const doc = readTheme()
    for (const e of ELEMENTS) {
      const editor = new Editor(doc)
      const id = insertNode(editor, 'home.root', e.make(doc))!
      expect(new Preview().check(editor.doc).problems, e.id).toEqual([])
      expect(frameOf(editor).placed.get(id)?.shown, e.id).toBe(true)
    }
  })

  it('offers actions the engine knows', () => {
    const values: Record<string, Json> = { page: 'home', place: 'home.1', package: 'a.b', state: 'open', text: 'true', option: 'accent', target: 'menu', command: 'vehicle.climate.fan.set' }
    for (const a of ACTIONS) {
      const doc = readTheme()
      const theme = { ...doc.theme, state: { open: { type: 'boolean', default: false } } }
      const editor = new Editor(doc.with(new Map([['theme.json', theme]])))
      const action = { do: a.name, ...Object.fromEntries(a.params.map((p) => [p.name, a.name === 'state.set' && p.name === 'value' ? true : values[p.kind]!])) }
      insertNode(editor, 'home.root', { type: 'shape', id: 's', shape: 'rect', box: { width: 10, height: 10 }, on: { tap: [action] } })
      expect(new Preview().check(editor.doc).problems, a.name).toEqual([])
    }
  })

  it('suggests values for the car that the engine understands', () => {
    for (const [key, kind] of [['vehicle.climate.fan', 'number'], ['vehicle.climate.temperature.driver', 'number'], ['vehicle.climate.cooling', 'boolean']] as const) {
      const editor = new Editor(readTheme())
      const action = { do: 'command', key: `${key}.set`, value: commandValue(key, kind) }
      insertNode(editor, 'home.root', { type: 'shape', id: 's', shape: 'rect', box: { width: 10, height: 10 }, on: { tap: [action] } })
      expect(new Preview().check(editor.doc).problems, key).toEqual([])
    }
  })
})
