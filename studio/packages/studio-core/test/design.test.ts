import { deflateSync } from 'node:zlib'
import { functionNames, inspectFont, dataCatalog, formatStyles, type EngineTheme } from 'opendashboard-engine'
import { describe, expect, it } from 'vitest'
import {
  getIn,
  levelBinding,
  CONDITIONS,
  DEVICES,
  Editor,
  FUNCTIONS,
  PAGE_LAYOUTS,
  Preview,
  SCREENS,
  addChoice,
  addOption,
  addPage,
  addPalette,
  addState,
  addToken,
  applySuggestion,
  changeOption,
  changeable,
  choiceSet,
  containerAt,
  contrastOfHex,
  designChecks,
  differences,
  distribute,
  equalGaps,
  fontPackage,
  inFormula,
  insertNode,
  locate,
  optionsOf,
  ownLayout,
  pageFiles,
  palettesOf,
  placeNodes,
  removeChoice,
  removeNodes,
  removePage,
  removePalette,
  removeState,
  removeToken,
  removeUnused,
  renameToken,
  ruleStart,
  sameAsOthers,
  setChoiceToken,
  setOwnLayout,
  setProperty,
  setScreenClass,
  splitChoice,
  suggest,
  tokenUses,
  tokensOf,
  unknownNames,
  unpackWoff,
  unusedFiles,
  type Json,
  type JsonObject,
  type Problem,
  type ThemeDocument,
} from '../src/index.ts'
import { frameOf, readTheme } from './support.ts'

const theme = readTheme()
const start = (doc: ThemeDocument = theme) => new Editor(doc)
const errors = (editor: Editor) => new Preview().check(editor.doc).problems.filter((p) => p.severity === 'error' && !p.code.startsWith('theme.'))
const UPRIGHT = { width: 1080, height: 1920 }

function run(doc: ThemeDocument): Problem[] {
  const preview = new Preview()
  preview.check(doc)
  const g = designChecks(doc, preview.places)
  for (;;) {
    const r = g.next()
    if (r.done) return r.value
  }
}

describe('changes for one screen only', () => {
  it('leave every other screen as it is', () => {
    const editor = start()
    const wide = frameOf(editor, undefined, { width: 1280, height: 720 }).measure('home.status')!
    editor.setOnly(true)
    const f = frameOf(editor)
    const r = f.measure('home.status')!
    editor.edit('Move', (d) => placeNodes(d, new Map([['home.status', { ...r, x: r.x - 100 }]]), f.measure))
    setProperty(editor, ['home.status'], ['opacity'], 0.5, 'Change')
    expect(frameOf(editor).measure('home.status')!.x).toBeCloseTo(r.x - 100, 0)
    expect(frameOf(editor, undefined, { width: 1280, height: 720 }).measure('home.status')).toEqual(wide)
    expect(editor.entry('home.status')!.node['opacity']).toBeUndefined()
    expect(differences(editor.doc, editor.getState().target, 'ultrawide')).toContainEqual({ id: 'home.status', keys: ['box', 'opacity'] })
    sameAsOthers(editor, ['home.status'], 'opacity')
    sameAsOthers(editor, ['home.status'])
    expect(editor.doc.json('pages/home.json')).toEqual(theme.json('pages/home.json'))
  })

  it('copy a property before they change a part of it, and can take it away', () => {
    const editor = start()
    editor.open({ kind: 'component', name: 'button' })
    editor.edit('Line', (d) => d.setNode('root', ['stroke'], { color: '#112233', width: 2 }))
    editor.setOnly(true)
    setProperty(editor, ['root'], ['stroke', 'width'], 6, 'Change')
    const node = () => editor.entry('root')!.node
    expect(node()['stroke']).toEqual({ color: '#112233', width: 2 })
    expect(node()['variants']).toEqual({ ultrawide: { stroke: { color: '#112233', width: 6 } } })
    setProperty(editor, ['root'], ['stroke'], undefined, 'Remove')
    expect(node()['variants']).toEqual({ ultrawide: { stroke: { color: '#00000000', width: 0 } } })
    setProperty(editor, ['root'], ['stroke'], { color: '#112233', width: 2 }, 'Back')
    expect(node()['variants']).toBeUndefined()
    expect(errors(editor)).toEqual([])
  })

  it('hide instead of delete, and show new things only there', () => {
    const editor = start()
    editor.setOnly(true)
    removeNodes(editor, ['home.status'])
    expect(frameOf(editor).measure('home.status')!.shown).toBe(false)
    expect(frameOf(editor, undefined, UPRIGHT).measure('home.status')!.shown).toBe(true)
    const id = insertNode(editor, 'home.root', { type: 'shape', id: 'bar', fill: '#FFFFFF', box: { left: 0, top: 0, width: 10, height: 10 } })!
    expect(frameOf(editor).measure(id)!.shown).toBe(true)
    expect(frameOf(editor, undefined, UPRIGHT).measure(id)!.shown).toBe(false)
    removeNodes(editor, [id])
    expect(editor.entry(id)).toBeNull()
    expect(errors(editor)).toEqual([])
  })
})

describe('a layout of its own for a screen', () => {
  it('starts as what the screen showed and is independent from then on', () => {
    const editor = start()
    const before = frameOf(editor, undefined, UPRIGHT)
    setOwnLayout(editor, 'home', 'tall', true)
    const file = ownLayout(editor.doc, 'home', 'tall')!
    expect(file).toBe('pages/home-tall.json')
    expect(JSON.stringify(editor.doc.json(file))).not.toContain('variants')
    const after = frameOf(editor, undefined, UPRIGHT)
    for (const [id, p] of before.placed) if (p.shown) expect(after.measure(id), id).toEqual(p)
    editor.setScreen('tall')
    removeNodes(editor, ['home.warning'])
    expect(editor.entry('home.warning')).toBeNull()
    expect(editor.doc.json('pages/home.json')).toBe(theme.json('pages/home.json'))
    expect(errors(editor)).toEqual([])
    // Nothing needs a variant in a file that belongs to this screen alone.
    editor.setOnly(true)
    setProperty(editor, ['home.status'], ['opacity'], 0.4, 'Change')
    expect(editor.entry('home.status')!.node['opacity']).toBe(0.4)
    expect(editor.entry('home.status')!.node['variants']).toBeUndefined()

    const copy = addPage(editor, 'Second', 'home')
    expect(pageFiles(editor.doc, copy)).toEqual(['pages/second.json', 'pages/second-tall.json'])
    expect(errors(editor)).toEqual([])
    removePage(editor, copy)
    expect(editor.doc.files.has('pages/second-tall.json')).toBe(false)
    setOwnLayout(editor, 'home', 'tall', false)
    expect(editor.doc.files.has(file)).toBe(false)
    expect(editor.doc.json('theme.json')).toEqual(theme.json('theme.json'))
  })

  it('goes with the screen when the theme no longer supports it', () => {
    const editor = start()
    setOwnLayout(editor, 'media', 'tall', true)
    setScreenClass(editor, 'tall', false)
    expect(editor.doc.screens.map((s) => s.id)).toEqual(['ultrawide', 'wide'])
    expect(editor.doc.files.has('pages/media-tall.json')).toBe(false)
    expect([...editor.doc.files].filter(([, c]) => !(c instanceof Uint8Array) && JSON.stringify(c).includes('"tall"')).map(([f]) => f)).toEqual([])
    expect(errors(editor)).toEqual([])
    setScreenClass(editor, 'ultrawide', false)
    setScreenClass(editor, 'tall', true)
    setScreenClass(editor, 'ultrawide', true)
    expect(editor.doc.theme['screens']).toEqual(SCREENS.map(({ id, when, reference }) => ({ id, when, reference })))
    expect(errors(editor)).toEqual([])
  })
})

describe('colours, sizes and the rest of the theme', () => {
  it('get another name everywhere at once', () => {
    const editor = start()
    const before = tokenUses(theme, 'color', 'accent')
    expect(before).toBeGreaterThan(3)
    expect(renameToken(editor, 'color', 'accent', 'Main colour')).toBe('main-colour')
    expect(tokenUses(editor.doc, 'color', 'accent')).toBe(0)
    expect(tokenUses(editor.doc, 'color', 'main-colour')).toBe(before)
    expect(JSON.stringify(editor.doc.theme)).not.toContain('"accent":')
    expect(JSON.stringify(editor.doc.theme)).not.toContain('color.accent')
    expect(tokensOf(editor.doc, 'color').map(([n]) => n)).toEqual(tokensOf(theme, 'color').map(([n]) => (n === 'accent' ? 'main-colour' : n)))
    expect(errors(editor)).toEqual([])
    const uses = tokenUses(theme, 'color', 'on')
    expect(uses, 'a name that others start with').toBe(0)
  })

  it('are replaced where they were used when they are deleted', () => {
    const editor = start()
    expect(removeToken(editor, 'type', 'body')).toBe(false)
    expect(removeToken(editor, 'type', 'body', 'title')).toBe(true)
    expect(removeToken(editor, 'color', 'accent', 'ink')).toBe(true)
    expect(removeToken(editor, 'size', 'control')).toBe(true)
    expect(removeToken(editor, 'color', 'warn')).toBe(true)
    expect(JSON.stringify(editor.doc.json('components/reading.json'))).toContain('#FFB224')
    expect(errors(editor)).toEqual([])
  })

  it('can be added in every group', () => {
    const editor = start()
    for (const group of ['color', 'type', 'size', 'space', 'radius', 'stroke', 'shadow', 'motion'] as const) {
      const name = addToken(editor, group, 'New one')
      expect(tokensOf(editor.doc, group).at(-1)![0]).toBe(name)
    }
    addToken(editor, 'type', 'Bigger', 'body')
    expect(errors(editor)).toEqual([])
  })
})

describe('palettes and choices for the user', () => {
  it('can be added, changed and deleted', () => {
    const editor = start()
    const id = addPalette(editor, 'My night', 'midnight')
    expect(palettesOf(editor.doc).at(-1)).toEqual({ id, label: 'My night', scheme: 'dark' })
    expect((editor.doc.theme['palettes'] as JsonObject)[id]).toMatchObject({ color: (theme.theme['palettes'] as Record<string, JsonObject>)['midnight']!['color'] as JsonObject })
    removePalette(editor, 'black')
    expect(editor.doc.theme['modes']).toEqual({ day: 'paper', night: 'graphite' })

    const option = optionsOf(editor.doc).length
    addOption(editor, 'Edges')
    addChoice(editor, option, 'Round')
    setChoiceToken(editor, option, 2, null, 'radius.card', 60)
    splitChoice(editor, option, 2, true)
    setChoiceToken(editor, option, 2, 'light', 'color.ink', '#333333')
    changeOption(editor, option, ['default'], 'round')
    expect(optionsOf(editor.doc)[option]).toMatchObject({ id: 'edges', default: 'round' })
    expect(choiceSet(optionsOf(editor.doc)[option]!.choices[2]!, 'dark')).toEqual({ 'radius.card': 60 })
    expect(errors(editor)).toEqual([])
    splitChoice(editor, option, 2, false)
    removeChoice(editor, option, 2)
    expect(optionsOf(editor.doc)[option]!.default).toBe('normal')
    expect(errors(editor)).toEqual([])
  })

  it('give a theme without palettes a first one and keep its own colours', () => {
    const bare = start(theme.with(new Map([['theme.json', Object.fromEntries(Object.entries(theme.theme).filter(([k]) => k !== 'palettes' && k !== 'modes')) as JsonObject]])))
    addPalette(bare, 'Light', null)
    expect(palettesOf(bare.doc).map((p) => p.id)).toEqual(['standard', 'light'])
  })

  it('states are deleted only when nothing needs them', () => {
    const editor = start()
    const name = addState(editor, 'Menu open', 'boolean')
    expect(name).toBe('menu_open')
    setProperty(editor, ['home.status'], ['visibleWhen'], `state.${name}`, 'Change')
    expect(errors(editor)).toEqual([])
    expect(removeState(editor, name)).toBe(false)
    editor.undo()
    expect(removeState(editor, name)).toBe(true)
  })
})

describe('the design checks', () => {
  it('have nothing to say about the default theme, nor about its modules on an empty page', () => {
    expect(run(theme)).toEqual([])
    const e = start()
    e.edit('Empty', (d) => d.set('pages/home.json', ['root', 'children'], []))
    expect(run(e.doc)).toEqual([])
  })

  it('name the place that has to move, not a text inside its module', () => {
    const e = start()
    const place = [...e.doc.nodes('pages/home.json').values()].find((n) => n.type === 'slot')!
    e.edit('Away', (d) => d.setNode(place.id, ['box'], { centerX: -700, top: 40, width: 480, height: 200 }))
    const found = run(e.doc).filter((p) => p.code === 'design.outside')
    expect(found.map((p) => p.node)).toEqual([place.id])
    expect(found[0]!.message).toMatch(/It is similar on \d other screens/)
    expect(locate(e.doc, found[0]!)).toMatchObject({ target: { kind: 'page', id: 'home' }, node: place.id })
    expect(DEVICES.some((d) => d.id === found[0]!.device)).toBe(true)
  })

  it('see a card that is cut off although its text still fits', () => {
    const e = start()
    e.edit('Wide', (d) =>
      d.set('pages/home.json', ['root', 'children'], [
        { type: 'frame', id: 'home.card', fill: '$color.surface', box: { centerX: 0, top: 100, width: 1500, height: 200 }, children: [{ type: 'text', id: 'home.word', style: '$type.title', text: 'Hi', box: { centerX: 0, centerY: 0 } }] },
      ]),
    )
    expect(run(e.doc).filter((p) => p.code === 'design.outside').map((p) => p.node)).toEqual(['home.card'])
  })

  it('know that a gauge is round', () => {
    const e = start()
    const at = (left: number, top: number) => {
      e.edit('Two', (d) =>
        d.set('pages/home.json', ['root', 'children'], [
          { type: 'gauge', id: 'home.ring', value: 0.5, box: { left: 400, top: 100, width: 300, height: 300 } },
          { type: 'text', id: 'home.word', style: '$type.title', text: 'Hi', box: { left, top } },
        ]),
      )
      return run(e.doc).some((p) => p.code === 'design.overlap')
    }
    expect(at(402, 100)).toBe(false)
    expect(at(660, 230)).toBe(true)
  })

  it('find what is too small, hard to see, cut, or off the screen', () => {
    const editor = start()
    editor.edit('Break', (d) =>
      d.set('pages/home.json', ['root', 'children'], [
        { type: 'text', id: 'home.small', style: { font: 'Outfit', size: 9 }, text: 'Small', box: { left: 0, top: 0 } },
        { type: 'text', id: 'home.pale', style: '$type.title', color: '#202020', text: 'Pale', box: { left: 0, top: 100 } },
        { type: 'text', id: 'home.cut', style: '$type.title', text: 'This does not fit', box: { left: 0, top: 200, width: 60 } },
        { type: 'text', id: 'home.song', style: '$type.title', text: '{{ media.title }}', box: { left: 0, top: 250, width: 60 } },
        { type: 'text', id: 'home.out', style: '$type.title', text: 'Outside', box: { left: 1800, top: 300 } },
        { type: 'frame', id: 'home.tiny', fill: '#FFFFFF', box: { left: 0, top: 400, width: 30, height: 30 }, on: { tap: [{ do: 'nav.home' }] } },
        { type: 'frame', id: 'home.card', fill: '#FFFFFF', box: { left: 300, top: 0, width: 300, height: 90 }, children: [{ type: 'text', id: 'home.onCard', style: '$type.title', color: '#000000', text: 'Black', box: { left: 8, top: 8 } }] },
      ]),
    )
    expect(errors(editor)).toEqual([])
    const found = run(editor.doc).filter((p) => p.node?.startsWith('home.'))
    const of = (node: string) => found.filter((p) => p.node === node).map((p) => p.code)
    expect(of('home.small')).toContain('design.text')
    expect(of('home.pale')).toEqual(['design.contrast'])
    expect(of('home.cut')).toEqual(['design.cut'])
    expect(of('home.song')).toEqual([])
    expect(of('home.out')).toEqual(['design.outside'])
    expect(of('home.tiny')).toEqual(['design.touch'])
    expect(of('home.onCard')).toEqual([])
  })

  it('find parts that lie on each other, and only where they do', () => {
    const e = new Editor(readTheme())
    expect(run(e.doc).filter((p) => p.code === 'design.overlap')).toEqual([])
    e.setScreen('wide')
    setProperty(e, ['home.topRight'], ['variants', 'wide', 'box'], { left: 0, top: 0, width: 'hug', height: 'hug' }, 'Move')
    const found = run(e.doc).filter((p) => p.code === 'design.overlap')
    expect(found.map((p) => p.node)).toEqual(['home.topRight'])
    expect(found[0]!.message).toMatch(/^On (1280 × 720|1024 × 600|1280 × 800|1920 × 1080|1920 × 1200) this lies on /)
  })

  it('know how much room a module needs', () => {
    const e = start()
    const place = [...e.doc.nodes('pages/home.json').values()].find((n) => n.type === 'slot')!
    const module = String(getIn(place.node, ['default', 'component']))
    e.edit('Larger', (d) => d.set(d.doc.componentFile(module), ['size', 'min'], [5000, 10]))
    expect(run(e.doc).find((p) => p.code === 'design.small' && p.node === place.id)?.message).toMatch(/this place is \d+ × \d+ units, but .* needs at least 5000 × 10/)
  })

  it('say why the launcher’s own pages do not look like the theme', () => {
    const menu = (change: (e: Editor) => void) => {
      const e = start()
      change(e)
      return run(e.doc).find((p) => p.code === 'design.menu')?.message
    }
    expect(menu(() => undefined)).toBeUndefined()
    expect(menu((e) => renameToken(e, 'color', 'surface', 'card'))).toContain('Here “surface” is missing')
    expect(menu((e) => e.edit('Pale', (d) => d.set('theme.json', ['palettes', 'dusk', 'color', 'dim'], '#33262C')))).toMatch(/“dim” on “ground” has a contrast of 1\.\d to 1 in the palette Dusk/)
    expect(menu((e) => e.edit('Glass', (d) => d.set('theme.json', ['tokens', 'color', 'surface'], '#0F0F0F80')))).toContain('are not transparent')
  })

  it('name screens without a layout and files nobody needs', () => {
    const editor = start()
    setScreenClass(editor, 'tall', false)
    editor.edit('Add', (d) => d.put('assets/images/big.png', new Uint8Array(9 * 1024 * 1024)))
    const found = run(editor.doc)
    expect(found.find((p) => p.code === 'design.coverage')?.message).toContain('1080 × 1920')
    expect(found.find((p) => p.code === 'design.unused')?.message).toContain('big.png')
    expect(found.find((p) => p.code === 'design.size')).toBeDefined()
    expect(unusedFiles(theme)).toEqual([])
    expect(removeUnused(editor)).toBeGreaterThanOrEqual(1)
    expect(unusedFiles(editor.doc)).toEqual([])
    expect(errors(editor)).toEqual([])
  })

  it('know contrast the way everybody measures it', () => {
    expect(contrastOfHex('#000000', '#FFFFFF')).toBeCloseTo(21, 5)
    expect(contrastOfHex('#777777', '#FFFFFF')).toBeCloseTo(4.48, 2)
  })
})

describe('values set by hand', () => {
  it('win over the invented ones and go away again', () => {
    const editor = start()
    const preview = new Preview()
    const node = (values: Record<string, number | null>) => frameOf(editor, preview, { values }).scene.nodes().find((n) => n.id === 'home.readings/r.speed/value')!
    const text = (values: Record<string, number | null>) => node(values).text
    const before = text({})
    expect(text({ 'vehicle.speed': 200 / 3.6 })).toBe('200')
    expect(node({ 'vehicle.speed': null }).shown, 'without a speed the reading is not there').toBe(false)
    expect(text({})).toBe(before)
  })
})

describe('page layouts', () => {
  it('work on every screen', () => {
    for (const l of PAGE_LAYOUTS) {
      const editor = start()
      const id = addPage(editor, 'New page', undefined, (page) => l.make(editor.doc, page))
      expect(errors(editor), l.id).toEqual([])
      for (const d of DEVICES) {
        const f = frameOf(editor, undefined, d)
        const rects = [...f.placed.values()].filter((p) => p.type === 'slot')
        for (const r of rects) {
          expect(r.width, `${l.id} ${d.id}`).toBeGreaterThan(80)
          expect(r.height, `${l.id} ${d.id}`).toBeGreaterThan(80)
          for (const o of rects) if (o !== r) expect(r.x + r.width <= o.x + 0.5 || o.x + o.width <= r.x + 0.5 || r.y + r.height <= o.y + 0.5 || o.y + o.height <= r.y + 0.5, `${l.id} ${d.id} ${r.id} ${o.id}`).toBe(true)
        }
      }
      expect(editor.doc.pages.at(-1)!.id).toBe(id)
    }
  })
})

describe('rules and formulas', () => {
  it('offer only what the engine accepts', () => {
    for (const type of ['frame', 'text', 'shape', 'icon', 'image', 'progress', 'gauge']) {
      const editor = start()
      const base: JsonObject = { type, id: 'x', box: { width: 50, height: 50 } }
      const needed: Record<string, JsonObject> = { text: { text: 'A', style: '$type.body' }, icon: { icon: 'assets/icons/home.svg' }, image: { src: 'assets/icons/home.svg' }, progress: { value: 0.5 }, gauge: { value: 0.5 } }
      const set = Object.fromEntries(changeable(type).map((c) => [c.key, ruleStart(theme, c)])) as JsonObject
      const transitions = Object.fromEntries(changeable(type).filter((c) => c.gradual).map((c) => [c.key, '$motion.quick'])) as JsonObject
      insertNode(editor, 'home.root', { ...base, ...needed[type], rules: CONDITIONS.map((c) => ({ if: c.text, set })), transitions })
      expect(new Preview().check(editor.doc).problems, type).toEqual([])
    }
  })

  it('explain every function of the engine with an example it understands', () => {
    expect(FUNCTIONS.map((f) => f.name).sort()).toEqual([...functionNames()].sort())
    const engine: EngineTheme = frameOf(start()).theme
    for (const f of FUNCTIONS) if (f.name !== 'app') expect(engine.checkFormula(f.example, '') ?? null, f.example).toBeNull()
    expect(engine.checkFormula('round(vehicle.gear)', 'number')?.code).toBe('expr.kind')
    expect(engine.checkFormula('vehicle.speed +', 'number')?.offset).toBe(15)
    expect(engine.checkFormula('vehicle.speed', 'boolean')?.message).toContain('condition')
    expect(engine.checkFormula('{{ vehicle.speed }} km', 'text') ?? null).toBeNull()
    expect(engine.checkFormula('{{ vehicle.speed }} km', 'number')).not.toBeNull()
  })

  it('complete names, functions and styles', () => {
    const names = { keys: dataCatalog(), styles: [...formatStyles()], items: [], component: 'reading' }
    const of = (text: string, caret = text.length) => suggest(theme, names, text, caret).map((s) => s.text)
    expect(of('vehicle.sp')[0]).toBe('vehicle.speed')
    expect(of('{{ mapR')[0]).toBe('mapRange()')
    expect(of("format(vehicle.speed, 'sp")[0]).toBe('speed')
    expect(of('props.l')).toContain('props.level')
    expect(of("pressed ? '$color.ac")[0]).toBe('$color.accent')
    expect(of('tempe')).toContain('vehicle.temperature.outside')
    const s = suggest(theme, names, 'a + mapR * 2', 8)[0]!
    expect(applySuggestion('a + mapR * 2', 8, s)).toEqual({ text: 'a + mapRange() * 2', caret: 13 })
    expect(applySuggestion('a + mapR(x)', 8, s)).toEqual({ text: 'a + mapRange(x)', caret: 13 })
  })
})

describe('help while a formula is written', () => {
  const names = { keys: [{ key: 'vehicle.speed', kind: 'number', label: 'Speed' }], styles: [], items: ['app'], component: null }

  it('is given only between the braces', () => {
    const t = 'Now {{ vehicle.speed }} km/h'
    expect([0, 5, 6, 20, 23, 28].map((at) => inFormula(t, at))).toEqual([false, false, true, true, false, false])
    expect(inFormula('{{ a }} {{ b', 12)).toBe(true)
    expect(inFormula('', 0)).toBe(false)
  })

  it('names what is not known, and nothing else', () => {
    const doc = readTheme()
    expect(unknownNames(doc, names, "{{ format(vehicle.speed, 'speed.unknown') }} of {{ app.label }}")).toEqual([])
    expect(unknownNames(doc, names, 'vehicle.sped > 3 && pressed')).toEqual(['vehicle.sped'])
    expect(unknownNames(doc, names, '{{ state.nothing ? 1 : null }}')).toEqual(['state.nothing'])
    expect(unknownNames(doc, names, 'Words outside of braces are no names {{ vehicle.speed }}')).toEqual([])
  })
})

describe('the container under a point', () => {
  it('is the one on top, and never what is being dragged', () => {
    const e = new Editor(readTheme())
    const { file, root } = { file: 'pages/home.json', root: 'home' }
    const page = [...e.doc.nodes(file).values()].find((n) => n.holder === 'root')!.id
    expect(page.startsWith(root)).toBe(true)
    const outer = insertNode(e, page, { type: 'frame', id: 'outer', box: { left: 600, top: 200, width: 400, height: 300 }, children: [] })!
    const inner = insertNode(e, outer, { type: 'frame', id: 'inner', box: { left: 100, top: 100, width: 100, height: 100 }, children: [] })!
    const f = frameOf(e)
    const o = f.measure(outer)!
    const at = (x: number, y: number, dragged: string[] = []) => containerAt(e.doc, file, f, o.x + x, o.y + y, new Set(dragged))
    expect(at(10, 10)).toBe(outer)
    expect(at(150, 150)).toBe(inner)
    expect(at(150, 150, [inner])).toBe(outer)
    expect(at(150, 150, [outer])).toBe(page)
    expect(at(-50, 10)).toBe(page)
    setProperty(e, [inner], ['locked'], true, 'Lock')
    expect(containerAt(e.doc, file, frameOf(e), o.x + 150, o.y + 150, new Set())).toBe(outer)
  })
})

describe('equal distances', () => {
  const r = (x: number, width: number) => ({ x, y: 0, width, height: 10 })
  it('are found between two neighbours and beyond them', () => {
    const at = equalGaps(r(0, 20), [r(0, 10), r(50, 10)]).map((g) => g.at)
    expect(at.sort((a, b) => a - b)).toEqual([-60, 20, 100])
    expect(equalGaps({ ...r(0, 20), y: 500 }, [r(0, 10), r(50, 10)])).toEqual([])
  })

  it('are made between several nodes', () => {
    const editor = start()
    editor.edit('Three', (d) => d.set('pages/home.json', ['root', 'children'], [0, 100, 700].map((left, i) => ({ type: 'shape', id: `home.s${i}`, fill: '#FFFFFF', box: { left, top: 0, width: 50, height: 50 } }) as Json)))
    distribute(editor, ['home.s2', 'home.s0', 'home.s1'], 'x', frameOf(editor).measure)
    expect([0, 1, 2].map((i) => frameOf(editor).measure(`home.s${i}`)!.x - frameOf(editor).measure('home.s0')!.x)).toEqual([0, 350, 700])
  })
})

describe('the history', () => {
  it('can be kept and gone through', () => {
    const editor = start()
    for (const v of [0.1, 0.2, 0.3]) editor.edit(`To ${v}`, (d) => d.setNode('home.status', ['opacity'], v))
    editor.undo()
    const again = new Editor(editor.doc, undefined, structuredClone(editor.history))
    expect(again.steps).toEqual({ past: ['To 0.1', 'To 0.2'], future: ['To 0.3'] })
    expect(again.getState().undoLabel).toBe('To 0.2')
    again.goTo(3)
    expect(again.entry('home.status')!.node['opacity']).toBe(0.3)
    again.goTo(0)
    expect(again.doc.json('pages/home.json')).toEqual(theme.json('pages/home.json'))
  })
})

describe('web fonts', () => {
  it('are unpacked to what they were made from', async () => {
    const font = theme.files.get('assets/fonts/Outfit-Regular.ttf') as Uint8Array
    const v = new DataView(font.buffer, font.byteOffset)
    const count = v.getUint16(4)
    const tables = Array.from({ length: count }, (_, i) => {
      const at = 12 + i * 16
      const data = font.subarray(v.getUint32(at + 8), v.getUint32(at + 8) + v.getUint32(at + 12))
      const packed = deflateSync(data)
      return { head: font.subarray(at, at + 8), size: data.length, data: packed.length < data.length ? new Uint8Array(packed) : data }
    })
    const out = new Uint8Array(44 + count * 20 + tables.reduce((n, t) => n + ((t.data.length + 3) & ~3), 0))
    const o = new DataView(out.buffer)
    o.setUint32(0, 0x774f4646)
    o.setUint32(4, v.getUint32(0))
    o.setUint32(8, out.length)
    o.setUint16(12, count)
    let at = 44 + count * 20
    tables.forEach((t, i) => {
      out.set(t.head.subarray(0, 4), 44 + i * 20)
      o.setUint32(44 + i * 20 + 4, at)
      o.setUint32(44 + i * 20 + 8, t.data.length)
      o.setUint32(44 + i * 20 + 12, t.size)
      out.set(t.head.subarray(4, 8), 44 + i * 20 + 16)
      out.set(t.data, at)
      at += (t.data.length + 3) & ~3
    })
    expect(fontPackage(out)).toBe('woff')
    expect(fontPackage(font)).toBeNull()
    const r = await unpackWoff(out)
    expect(r.end).toBe('.ttf')
    const before = inspectFont(new Int8Array(font))
    const after = inspectFont(new Int8Array(r.bytes))
    expect(after.error ?? null).toBeNull()
    expect(after.glyphs).toBe(before.glyphs)
    await expect(unpackWoff(out.subarray(0, 100))).rejects.toThrow('damaged')
    const broken = out.slice()
    broken.fill(7, 44 + count * 20)
    await expect(unpackWoff(broken)).rejects.toThrow('damaged')
  })
})


describe('a level', () => {
  it('is carried over to 0 to 1 whatever it measures', () => {
    expect(levelBinding('vehicle.fuel.level', 'share')).toBe('{{ vehicle.fuel.level }}')
    const frame = frameOf(start())
    for (const k of dataCatalog().filter((x) => x.kind === 'number')) {
      const now = Number(frame.session.read(levelBinding(k.key, k.quantity)))
      if (/^vehicle\.(speed|rpm|fuel|battery|temperature|range|tyres)/.test(k.key)) expect(now, k.key).toBeLessThanOrEqual(1)
    }
  })
})
