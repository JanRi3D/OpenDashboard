import { describe, expect, it } from 'vitest'
import {
  Editor,
  Preview,
  addAsset,
  addPage,
  anchorOf,
  boxOf,
  chainAt,
  chooseApp,
  chosenApps,
  copyNodes,
  documentId,
  duplicate,
  exportPackage,
  fitsIn,
  group,
  importPackage,
  insertNode,
  locate,
  moveInTree,
  movePage,
  pasteNodes,
  pick,
  placeNodes,
  readClipboard,
  removeNodes,
  removePage,
  replaceModule,
  setAnchor,
  setOwnBox,
  setProperty,
  setStartPage,
  setSwipe,
  setSwipeCondition,
  setTokenColor,
  tokenColor,
  ungroup,
  usages,
  withoutPersonal,
  type Frame,
  type Rect,
} from '../src/index.ts'
import { frameOf, readTheme } from './support.ts'

const theme = readTheme()
const start = () => new Editor(theme)

function move(editor: Editor, id: string, dx: number, dy: number, dw = 0, dh = 0) {
  const f = frameOf(editor)
  const r = f.measure(id)!
  const to: Rect = { x: r.x + dx, y: r.y + dy, width: r.width + dw, height: r.height + dh }
  editor.edit('Move', (d) => placeNodes(d, new Map([[id, to]]), f.measure))
  return { from: r, to }
}

describe('moving and resizing', () => {
  it('puts a node where it was dragged and keeps what holds it', () => {
    for (const id of ['home.topLeft', 'home.topRight', 'home.bottomLeft', 'home.bottomRight', 'home.status']) {
      const editor = start()
      const before = boxOf(editor.entry(id)!.node)
      const { to } = move(editor, id, -20, 12)
      const now = frameOf(editor).measure(id)!
      expect(now.x, id).toBeCloseTo(to.x, 0)
      expect(now.y, id).toBeCloseTo(to.y, 0)
      const box = boxOf(editor.entry(id)!.node)
      expect(Object.keys(box).sort(), id).toEqual(Object.keys(before).sort())
      expect(box['width'], id).toEqual(before['width'])
      expect([anchorOf(box, 'x'), anchorOf(box, 'y')], id).toEqual([anchorOf(before, 'x'), anchorOf(before, 'y')])
    }
  })

  it('resizes from the side that is dragged', () => {
    const editor = start()
    const { from } = move(editor, 'home.bottomRight', -100, 0, 100, 0)
    const now = frameOf(editor).measure('home.bottomRight')!
    expect(now.x + now.width).toBeCloseTo(from.x + from.width, 0)
    expect(boxOf(editor.entry('home.bottomRight')!.node)).toEqual({ right: 0, bottom: 0, width: 880, height: 'hug' })
  })

  it('writes to the variant of the screen class if the node has a box of its own there', () => {
    const editor = start()
    editor.setScreen('wide')
    const f = frameOf(editor, undefined, { width: 1280, height: 720 })
    const r = f.measure('home.bottomLeft')!
    editor.edit('Move', (d) => placeNodes(d, new Map([['home.bottomLeft', { ...r, x: r.x + 10 }]]), f.measure))
    const node = editor.entry('home.bottomLeft')!.node
    expect(node['box']).toEqual({ left: 0, bottom: 0, width: 800, height: 'hug' })
    expect(node['variants']).toMatchObject({ wide: { box: { left: 10, bottom: 0, width: 600, height: 'hug' } } })
  })

  it('changes what holds a node without moving it', () => {
    const editor = start()
    const before = frameOf(editor).measure('home.bottomRight')!
    for (const anchor of ['start', 'center', 'both', 'end'] as const) {
      const f = frameOf(editor)
      setAnchor(editor, 'home.bottomRight', 'x', anchor, f.measure)
      const now = frameOf(editor).measure('home.bottomRight')!
      expect(anchorOf(boxOf(editor.entry('home.bottomRight')!.node), 'x')).toBe(anchor)
      expect(Math.abs(now.x - before.x), anchor).toBeLessThanOrEqual(0.5)
      expect(Math.abs(now.width - before.width), anchor).toBeLessThanOrEqual(1)
    }
  })

  it('gives a node a place of its own for one screen and takes it away again', () => {
    const editor = start()
    setOwnBox(editor, 'home.status', true)
    move(editor, 'home.status', -30, 0)
    const node = editor.entry('home.status')!.node
    expect(node['box']).toEqual({ right: 0, top: -10, width: 'hug', height: 76 })
    expect(node['variants']).toEqual({ ultrawide: { box: { right: 30, top: -10, width: 'hug', height: 76 } } })
    setOwnBox(editor, 'home.status', false)
    expect(editor.entry('home.status')!.node['variants']).toBeUndefined()
  })
})

describe('history', () => {
  it('undoes and redoes exactly, and shows a drag without keeping it', () => {
    const editor = start()
    const f = frameOf(editor)
    const r = f.measure('home.topLeft')!
    for (let i = 1; i <= 5; i++) editor.dragTo((d) => placeNodes(d, new Map([['home.topLeft', { ...r, x: r.x + i * 10 }]]), f.measure))
    expect(editor.getState().undoLabel).toBeNull()
    expect(frameOf(editor).measure('home.topLeft')!.x).toBeCloseTo(r.x + 50, 0)
    editor.finishDrag('Move')
    const moved = editor.doc
    expect(editor.getState().undoLabel).toBe('Move')
    editor.undo()
    expect(editor.doc.json('pages/home.json')).toBe(theme.json('pages/home.json'))
    editor.redo()
    expect(editor.doc.json('pages/home.json')).toBe(moved.json('pages/home.json'))
  })

  it('makes one step of changes that follow each other quickly', () => {
    let now = 0
    const editor = new Editor(theme, () => now)
    for (const v of [0.9, 0.8, 0.7]) {
      setProperty(editor, ['home.topLeft'], ['opacity'], v, 'Change opacity')
      now += 100
    }
    now += 5000
    setProperty(editor, ['home.topLeft'], ['opacity'], 0.5, 'Change opacity')
    editor.undo()
    expect(editor.entry('home.topLeft')!.node['opacity']).toBe(0.7)
    editor.undo()
    expect(editor.entry('home.topLeft')!.node['opacity']).toBeUndefined()
    expect(editor.getState().undoLabel).toBeNull()
  })

  it('cancels a drag', () => {
    const editor = start()
    editor.dragTo((d) => d.setNode('home.topLeft', ['opacity'], 0.1))
    editor.cancelDrag()
    expect(editor.doc).toBe(theme)
  })
})

describe('the tree', () => {
  it('inserts, duplicates and deletes with ids of their own', () => {
    const editor = start()
    const a = insertNode(editor, 'home.root', { type: 'text', id: 'text', style: '$type.body', text: 'A' })!
    const b = insertNode(editor, 'home.root', { type: 'text', id: 'text', style: '$type.body', text: 'B' })!
    expect([a, b]).toEqual(['text', 'text-2'])
    duplicate(editor, [a])
    expect(editor.getState().selection).toEqual(['text-3'])
    removeNodes(editor, [a, b, 'text-3'])
    expect(editor.doc.nodes('pages/home.json').has('text')).toBe(false)
    expect(editor.doc.nodes('pages/home.json').size).toBe(theme.nodes('pages/home.json').size)
  })

  it('does not delete what a document cannot do without', () => {
    const editor = start()
    removeNodes(editor, ['home.root', 'shell'])
    expect(editor.doc).toBe(theme)
  })

  it('groups and ungroups without moving anything', () => {
    const editor = start()
    const ids = ['home.topLeft', 'home.bottomLeft']
    const before = ids.map((id) => frameOf(editor).measure(id)!)
    const id = group(editor, ids, frameOf(editor).measure)!
    let f = frameOf(editor)
    ids.forEach((x, i) => {
      expect(Math.abs(f.measure(x)!.x - before[i]!.x)).toBeLessThanOrEqual(1)
      expect(Math.abs(f.measure(x)!.y - before[i]!.y)).toBeLessThanOrEqual(1)
    })
    expect(editor.entry('home.topLeft')!.parent).toBe(id)
    ungroup(editor, id, f.measure)
    f = frameOf(editor)
    expect(editor.entry(id)).toBeNull()
    ids.forEach((x, i) => {
      expect(Math.abs(f.measure(x)!.x - before[i]!.x)).toBeLessThanOrEqual(1)
      expect(Math.abs(f.measure(x)!.y - before[i]!.y)).toBeLessThanOrEqual(1)
    })
  })

  it('moves a node into another container and keeps it in place', () => {
    const editor = start()
    const box = insertNode(editor, 'home.root', { type: 'frame', id: 'box', box: { left: 400, top: 100, width: 600, height: 300 }, children: [] })!
    const f = frameOf(editor)
    const before = f.measure('home.status')!
    editor.edit('Move', (d) => moveInTree(d, ['home.status'], box, 0, f.measure))
    expect(editor.entry('home.status')!.parent).toBe(box)
    const now = frameOf(editor).measure('home.status')!
    expect(Math.abs(now.x - before.x)).toBeLessThanOrEqual(1)
    expect(Math.abs(now.y - before.y)).toBeLessThanOrEqual(1)
  })

  it('reorders inside a container', () => {
    const editor = start()
    const order = () => [...editor.doc.nodes('pages/home.json').values()].filter((e) => e.parent === 'home.root').map((e) => e.id)
    const was = order()
    editor.edit('Order', (d) => moveInTree(d, [was[0]!], 'home.root', 3, () => null))
    expect(order()).toEqual([was[1], was[2], was[0], ...was.slice(3)])
    editor.edit('Order', (d) => moveInTree(d, [was[0]!], 'home.root', 0, () => null))
    expect(order()).toEqual(was)
  })

  it('copies through text, also to another page', () => {
    const editor = start()
    const nodes = readClipboard(copyNodes(editor, ['home.status'])!)!
    editor.open({ kind: 'page', id: 'media' })
    const root = [...editor.doc.nodes('pages/media.json').values()][0]!.id
    pasteNodes(editor, nodes, root, 0)
    expect(editor.getState().selection).toEqual(['home.status-2'])
    expect(readClipboard('hello')).toBeNull()
    expect(readClipboard('{"opendashboard-nodes":1,"nodes":[{"a":1}]}')).toBeNull()
    expect(new Preview().check(editor.doc).problems).toEqual([])
  })
})

describe('modules', () => {
  it('replaces the module of a place and keeps the place', () => {
    const editor = start()
    const before = editor.entry('home.topRight')!.node
    replaceModule(editor, 'home.topRight', 'player')
    const now = editor.entry('home.topRight')!.node
    expect(now['box']).toEqual(before['box'])
    expect(now['default']).toMatchObject({ type: 'use', id: 'home.readings', component: 'player' })
    expect(frameOf(editor).placed.has('home.readings')).toBe(true)
    replaceModule(editor, 'home.topRight', '')
    expect(editor.entry('home.topRight')!.node['default']).toBeUndefined()
    replaceModule(editor, 'home.topRight', 'clock-small')
    expect(editor.entry('home.topRight')!.node['default']).toMatchObject({ component: 'clock-small' })
    expect(new Preview().check(editor.doc).problems).toEqual([])
  })

  it('shows a component on its own', () => {
    const editor = start()
    for (const name of editor.doc.componentNames) {
      editor.open({ kind: 'component', name })
      const f = frameOf(editor)
      const ids = [...editor.doc.nodes(`components/${name}.json`).keys()]
      expect(f.placed.has(ids[0]!), name).toBe(true)
    }
    editor.open({ kind: 'component', name: 'reading' })
    setProperty(editor, ['caption'], ['text'], 'Tempo', 'Text')
    expect(editor.entry('caption')!.node['text']).toBe('Tempo')
  })
})

describe('pages', () => {
  it('keeps the pages of a swipe in the order of the list', () => {
    const editor = start()
    const car = 'available(vehicle.speed) || available(vehicle.fuel.level)'
    const climate = 'available(vehicle.climate.temperature.driver) || available(vehicle.climate.fan)'
    expect(editor.doc.pager).toEqual([
      { page: 'home', when: null }, { page: 'media', when: null }, { page: 'vehicle', when: car }, { page: 'climate', when: climate },
    ])
    const id = addPage(editor, 'Maps')
    setSwipe(editor, id, true)
    expect(editor.doc.pager.map((p) => p.page)).toEqual(['home', 'media', 'vehicle', 'climate', id])
    movePage(editor, id, -2)
    setSwipeCondition(editor, id, 'system.wifi.connected')
    expect(editor.doc.theme['pager']).toEqual(['home', 'media', { page: id, when: 'system.wifi.connected' }, { page: 'vehicle', when: car }, { page: 'climate', when: climate }])
    expect(new Preview().check(editor.doc).problems).toEqual([])
    removePage(editor, id)
    setSwipe(editor, 'vehicle', false)
    setSwipe(editor, 'climate', false)
    expect(editor.doc.theme['pager']).toEqual(['home', 'media'])
    setSwipe(editor, 'media', false)
    expect(editor.doc.theme['pager']).toBeUndefined()
    setSwipe(editor, 'media', true)
    expect(editor.doc.theme['pager']).toEqual(['home', 'media'])
  })

  it('adds, copies, moves and deletes pages', () => {
    const editor = start()
    const id = addPage(editor, 'Second home', 'home')
    expect(id).toBe('second-home')
    expect(editor.getState().target).toEqual({ kind: 'page', id })
    expect(editor.entry('second-home.topLeft')).not.toBeNull()
    expect(new Preview().check(editor.doc).problems).toEqual([])
    movePage(editor, id, -4)
    expect(editor.doc.pages.map((p) => p.id)).toEqual(['second-home', 'home', 'media', 'vehicle', 'climate'])
    setStartPage(editor, id)
    expect(editor.doc.start).toBe(id)
    removePage(editor, id)
    expect(editor.doc.start).toBe('home')
    expect(editor.doc.files.has('pages/second-home.json')).toBe(false)
    expect(editor.getState().target).toEqual({ kind: 'page', id: 'home' })
    editor.undo()
    expect(editor.doc.start).toBe('second-home')
    addPage(editor, '3D!')
    expect(new Preview().check(editor.doc).problems).toEqual([])
  })
})

describe('colours', () => {
  it('changes a colour for all palettes or for one', () => {
    const editor = start()
    setTokenColor(editor, 'accent', null, '#FF0000')
    expect(tokenColor(editor.doc, 'accent', 'midnight')).toEqual({ value: '#FF0000', own: false })
    setTokenColor(editor, 'accent', 'black', '#00FF00')
    expect(tokenColor(editor.doc, 'accent', 'black')).toEqual({ value: '#00FF00', own: true })
    const f = frameOf(editor)
    expect(f.session.color('accent') >>> 0).toBe(0xff00ff00)
    setTokenColor(editor, 'accent', 'black', undefined)
    expect(editor.doc.theme['palettes']).toMatchObject({ black: { label: 'Black', scheme: 'dark' } })
    expect(tokenColor(editor.doc, 'accent', 'black').own).toBe(false)
  })
})

describe('the canvas', () => {
  it('finds what a click means', () => {
    const editor = start()
    const s = editor.getState()
    const f = frameOf(editor)
    const clock = f.measure('home.topLeft')!
    const chain = chainAt(s.doc, s.target, f, clock.x + 20, clock.y + 60)
    expect(chain).toEqual(['home.topLeft', 'home.clock'])
    expect(pick(chain, null)).toBe('home.topLeft')
    expect(pick(chain, 'home.topLeft')).toBe('home.clock')
    expect(pick(chain, 'elsewhere')).toBe('home.topLeft')
    expect(chainAt(s.doc, s.target, f, 900, 660)).toEqual(['dock'])
    setProperty(editor, ['home.topLeft'], ['locked'], true, 'Lock')
    expect(chainAt(editor.doc, s.target, frameOf(editor), clock.x + 20, clock.y + 60)).toEqual([])
  })

  it('knows the parts of instances and copies of lists', () => {
    const types: Record<string, string> = { list: 'repeat', 'list.item': 'frame', inner: 'use' }
    const find = (id: string) => (types[id] ? ({ id, type: types[id] } as never) : null)
    expect(documentId('list/3/list.item', find)).toBe('list.item')
    expect(documentId('list/0/inner/root', find)).toBe('inner')
    expect(documentId('inner/list/0/x', find)).toBe('inner')
    expect(documentId('gone/root', find)).toBeNull()
  })

  it('leaves out hidden nodes without changing the theme', () => {
    const editor = start()
    editor.setHidden(['home.topLeft'], true)
    expect(frameOf(editor).placed.get('home.topLeft')?.shown).toBe(false)
    expect(editor.doc).toBe(theme)
  })
})

describe('replacing a module', () => {
  it('fills in what the new one cannot do without', () => {
    const editor = start()
    replaceModule(editor, 'home.topLeft', 'shortcut')
    replaceModule(editor, 'home.topRight', 'shortcut')
    const places = ['home.topLeft', 'home.topRight'].map((id) => JSON.stringify(editor.entry(id)!.node).match(/"place":"([^"]+)"/)?.[1])
    expect(places).toEqual(['extra.1', 'extra.2'])
    expect(new Preview().check(editor.doc).problems).toEqual([])
  })
})

describe('a module that would contain itself', () => {
  it('is refused, also when it would do so through another one', () => {
    const editor = start()
    const before = editor.doc
    // The dock holds dock buttons.
    expect(fitsIn(before, { kind: 'page', id: 'home' }, 'dock')).toBe(true)
    expect(fitsIn(before, { kind: 'component', name: 'dock-button' }, 'dock')).toBe(false)
    expect(fitsIn(before, { kind: 'component', name: 'dock' }, 'dock-button')).toBe(true)
    editor.open({ kind: 'component', name: 'dock-button' })
    const root = [...editor.doc.nodes('components/dock-button.json').keys()][0]!
    expect(insertNode(editor, root, { type: 'use', id: 'x', component: 'dock' })).toBeNull()
    expect(pasteNodes(editor, [{ type: 'frame', id: 'f', children: [{ type: 'use', id: 'x', component: 'dock-button' }] }], root, 0)).toBe(false)
    expect(editor.doc).toBe(before)
  })
})

describe('packages', () => {
  it('gives back an untouched theme byte for byte', () => {
    const bytes = exportPackage(theme).bytes
    const { doc, problems } = importPackage(bytes)
    expect(problems).toEqual([])
    for (const path of theme.files.keys()) {
      if (path !== 'manifest.json') expect([...doc!.encoded(path)], path).toEqual([...theme.encoded(path)])
    }
    expect([...exportPackage(doc!).bytes]).toEqual([...bytes])
  })

  it('carries a change through export and import', () => {
    const editor = start()
    move(editor, 'home.topLeft', 100, 20)
    const { doc } = importPackage(exportPackage(editor.doc).bytes)
    expect(doc!.json('pages/home.json')).toEqual(editor.doc.json('pages/home.json'))
    const again = new Editor(doc!)
    expect(frameOf(again).measure('home.topLeft')).toEqual(frameOf(editor).measure('home.topLeft'))
  })

  it('says why a file is not a theme', () => {
    const r = importPackage(new TextEncoder().encode('hello'))
    expect(r.doc).toBeNull()
    expect(r.problems.length).toBeGreaterThan(0)
  })

  it('adds files under free names and counts their use', () => {
    const editor = start()
    const svg = theme.encoded('assets/icons/home.svg')
    const paths: string[] = []
    editor.edit('Add', (d) => {
      paths.push(addAsset(d, 'icons', 'Mein Häuschen (1).SVG', svg), addAsset(d, 'icons', 'home.svg', svg))
    })
    expect(paths).toEqual(['assets/icons/Mein-Ha-uschen-1.svg', 'assets/icons/home-2.svg'])
    expect(usages(editor.doc, 'assets/icons/home.svg')).toBeGreaterThan(0)
    expect(usages(editor.doc, 'assets/icons/home-2.svg')).toBe(0)
  })
})

describe('problems', () => {
  it('lead to the node they are about', () => {
    const editor = start()
    setProperty(editor, ['home.status'], ['component'], 'nothing', 'Break')
    const found = new Preview().check(editor.doc).problems
    expect(found.length).toBeGreaterThan(0)
    expect(locate(editor.doc, found[0]!)).toEqual({ target: { kind: 'page', id: 'home' }, node: 'home.status' })
  })

  it('include a theme that leaves the user without settings', () => {
    const editor = start()
    removeNodes(editor, ['dock'])
    expect(new Preview().check(editor.doc).problems.map((p) => p.code)).toContain('theme.settings')
  })
})

/** How often a word is drawn. Each letter takes three numbers: the glyph, the character and its place. */
function writes(f: Frame, word: string): number {
  let n = 0
  for (let l = 0; l < f.scene.layerCount; l++) {
    const ops = f.scene.layerOps(l)
    for (let i = 0; i + word.length * 3 <= f.scene.layerSize(l); i++) if ([...word].every((c, k) => ops[i + k * 3] === c.codePointAt(0))) n++
  }
  return n
}

describe('the author’s own apps', () => {
  const maps = { label: 'Maps', package: 'org.example.maps' }

  it('are kept apart from the theme and can be undone', () => {
    const editor = start()
    chooseApp(editor, 'home.1', maps)
    chooseApp(editor, 'dock.2', { label: 'Music', package: 'org.example.music' })
    expect([...chosenApps(editor.doc)]).toEqual([['home.1', maps], ['dock.2', { label: 'Music', package: 'org.example.music' }]])
    expect(new Preview().check(editor.doc).problems).toEqual([])
    expect([...withoutPersonal(editor.doc).files.keys()]).toEqual([...theme.files.keys()])
    chooseApp(editor, 'home.1', null)
    chooseApp(editor, 'dock.2', null)
    expect(editor.doc.files.has('local/apps.json')).toBe(false)
    editor.undo()
    editor.undo()
    expect(chosenApps(editor.doc).size).toBe(2)
    editor.undo()
    editor.undo()
    expect(editor.doc.files).toEqual(theme.files)
  })

  it('show in the preview under their names', () => {
    const editor = start()
    chooseApp(editor, 'home.1', maps)
    const preview = new Preview()
    preview.check(editor.doc)
    expect(writes(frameOf(editor, preview), 'Maps')).toBe(1)
    chooseApp(editor, 'home.1', { ...maps, label: 'Roads' })
    expect(writes(frameOf(editor, preview), 'Maps')).toBe(0)
    expect(writes(frameOf(editor, preview), 'Roads')).toBe(1)
  })
})
