import { describe, expect, it } from 'vitest'
import {
  Editor,
  Preview,
  addModules,
  addSetting,
  changeSetting,
  growsWithContent,
  newInstance,
  parseCondition,
  withDefaults,
  writeCondition,
  detach,
  duplicateModule,
  exportPackage,
  importPackage,
  isPack,
  linkSetting,
  makeSetting,
  modulePack,
  newModule,
  offered,
  paramsOf,
  removeModule,
  removeSetting,
  saveAsModule,
  setProperty,
  settingOf,
  unlinkSetting,
  whyNoModule,
  shownBy,
  type Content,
  type JsonObject,
} from '../src/index.ts'
import { SETTINGS, frameOf, readTheme } from './support.ts'

const theme = readTheme()
const start = () => new Editor(theme)
const asModule = (label: string) => ({ label, category: 'media', isModule: true })

/** Where everything that shows something is, whatever it is called. */
function picture(editor: Editor): string[] {
  const out = frameOf(editor)
    .scene.nodes()
    .filter((n) => n.shown && !['use', 'frame', 'slot', 'pageHost', 'repeat', 'scroll'].includes(n.type))
    .map((n) => `${n.type} ${[n.x, n.y, n.width, n.height, n.opacity].map((v) => v.toFixed(1)).join(' ')} ${n.color} ${n.fill} ${n.text}`)
    .sort()
  expect(out.length).toBeGreaterThan(1)
  return out
}

/** Whether the launcher accepts the theme at all is another question than whether it is written correctly. */
const errors = (editor: Editor) => new Preview().check(editor.doc).problems.filter((p) => p.severity === 'error' && !p.code.startsWith('theme.'))

describe('what a module is like', () => {
  it('has its usual size, unless its content decides how high it is', () => {
    const editor = start()
    const name = newModule(editor, asModule('Card'))
    editor.edit('Size', (d) => d.set(`components/${name}.json`, ['size', 'default'], [420, 400]))
    const root = [...frameOf(editor).placed.values()][0]!
    expect([root.width, root.height]).toEqual([420, 400])
    expect(newInstance(editor.doc, name)['box']).toEqual({ width: 420, height: 400 })
    editor.edit('Grow', (d) => d.set(`components/${name}.json`, ['root', 'box'], {}))
    expect(growsWithContent(editor.doc, name)).toBe(true)
    expect(newInstance(editor.doc, name)['box']).toEqual({ width: 420 })
  })

  it('can be asked what a formula with its settings gives', () => {
    const editor = start()
    const name = newModule(editor, asModule('Heat'))
    addSetting(editor, name, 'Too hot from', 'number')
    changeSetting(editor, name, 'too_hot_from', 'default', 110)
    expect(withDefaults(editor.doc, name, 'vehicle.temperature.coolant >= props.too_hot_from')).toBe('vehicle.temperature.coolant >= 110')
    expect(withDefaults(editor.doc, name, 'props.unheard')).toBeNull()
    expect(parseCondition('vehicle.temperature.coolant >= props.too_hot_from')).toEqual({ key: 'vehicle.temperature.coolant', op: '>=', value: 'props.too_hot_from' })
    expect(writeCondition({ key: 'a.b', op: '>=', value: 'props.x' }, false)).toBe('a.b >= props.x')
    expect(writeCondition({ key: 'a.b', op: '==', value: 'props.x' }, true)).toBe("a.b == 'props.x'")
  })
})

describe('a module made from what is there', () => {
  it('looks the same afterwards, from one node or from several', () => {
    for (const ids of [['home.topLeft'], ['home.status'], ['home.topLeft', 'home.topRight'], ['home.bottomLeft', 'home.bottomRight', 'home.status']]) {
      const editor = start()
      const before = picture(editor)
      if (whyNoModule(editor, ids)) continue
      const name = saveAsModule(editor, ids, asModule('My corner'), frameOf(editor).measure)
      expect(name, ids.join()).toBe('my-corner')
      expect(picture(editor), ids.join()).toEqual(before)
      expect(errors(editor)).toEqual([])
      const id = editor.getState().selection[0]!
      expect(editor.entry(id)!.node).toMatchObject({ type: 'use', component: 'my-corner' })
      expect(detach(editor, id)).toBe(true)
      expect(picture(editor), ids.join()).toEqual(before)
      expect(errors(editor)).toEqual([])
    }
  })

  it('says why something cannot be one', () => {
    const editor = start()
    expect(whyNoModule(editor, [])).toContain('Select')
    expect(whyNoModule(editor, ['home.root'])).not.toBeNull()
  })
})

describe('taking every module of the theme apart', () => {
  it('changes nothing on any page', () => {
    let count = 0
    for (const page of theme.pages) {
      const editor = start()
      editor.open({ kind: 'page', id: page.id })
      const before = picture(editor)
      const file = theme.pageFile(page.id, '')!
      for (const e of theme.nodes(file).values()) {
        if (e.type !== 'use') continue
        expect(detach(editor, e.id), e.id).toBe(true)
        count++
        expect(errors(editor), e.id).toEqual([])
        expect(picture(editor), e.id).toEqual(before)
      }
    }
    expect(count).toBeGreaterThan(3)
  })
})

describe('settings', () => {
  function clock() {
    const editor = start()
    editor.open({ kind: 'component', name: newModule(editor, asModule('Greeting')) })
    editor.edit('Fill', (d) =>
      d.set('components/greeting.json', ['root', 'children'], [
        { type: 'text', id: 'title', text: "It's me", style: '$type.body', color: '$color.ink', box: { left: 10, top: 10 } },
        { type: 'progress', id: 'bar', value: '{{ media.progress }}', track: '#222222', fill: '#FFFFFF', visibleWhen: 'media.duration > 0', box: { left: 10, bottom: 10, width: 200, height: 8 } },
        { type: 'text', id: 'both', text: 'A', style: '$type.body', box: { right: 10, top: 10 } },
      ]),
    )
    return editor
  }

  it('start with the value the property had and change nothing', () => {
    const editor = clock()
    const before = picture(editor)
    expect(makeSetting(editor, 'title', ['text'], 'Title')).toBe('title')
    expect(makeSetting(editor, 'title', ['color'], 'Title')).toBe('title_2')
    expect(makeSetting(editor, 'title', ['style'], 'Style of the title')).toBe('style_of_the_title')
    expect(makeSetting(editor, 'title', ['box', 'left'], 'Distance')).toBe('distance')
    expect(makeSetting(editor, 'bar', ['value'], 'Level')).toBe('level')
    expect(makeSetting(editor, 'bar', ['visibleWhen'], 'Shown when')).toBe('shown_when')
    expect(makeSetting(editor, 'bar', ['on', 'tap'], 'Tap')).toBe('tap')
    expect(makeSetting(editor, 'title', ['text'], 'Again')).toBeNull()
    const params = paramsOf(editor.doc, 'greeting')
    expect(params.map((p) => [p.name, p.type, p.default])).toEqual([
      ['title', 'text', "It's me"],
      ['title_2', 'color', '$color.ink'],
      ['style_of_the_title', 'choice', '$type.body'],
      ['distance', 'number', 10],
      ['level', 'expression', 'media.progress'],
      ['shown_when', 'condition', 'media.duration > 0'],
      ['tap', 'action', []],
    ])
    expect(editor.entry('bar')!.node).toMatchObject({ value: '{{ props.level }}', visibleWhen: 'props.shown_when', on: { tap: '{{ props.tap }}' } })
    expect(settingOf(editor.doc, editor.entry('bar')!.node, ['visibleWhen'])).toBe('shown_when')
    expect(errors(editor)).toEqual([])
    expect(picture(editor)).toEqual(before)
  })

  it('come back as values when they are removed or the module is taken apart', () => {
    const editor = clock()
    makeSetting(editor, 'title', ['text'], 'Title')
    makeSetting(editor, 'bar', ['value'], 'Level')
    editor.edit('Use', (d) => d.set('components/greeting.json', ['root', 'children', 2, 'text'], "{{ props.title }} and {{ upper(props.title) }} {{ props.title == 'props.title' ? '1' : '2' }}"))
    editor.open({ kind: 'page', id: 'home' })
    editor.edit('Place', (d) =>
      d.set('pages/home.json', ['root', 'children', 0], { type: 'use', id: 'home.greeting', component: 'greeting', props: { title: 'Good day', level: '1 - media.progress' }, box: { left: 0, top: 0 } }),
    )
    expect(errors(editor)).toEqual([])
    const before = picture(editor)
    detach(editor, 'home.greeting')
    expect(picture(editor)).toEqual(before)
    expect(editor.entry('home.greeting.title')!.node['text']).toBe('Good day')
    expect(editor.entry('home.greeting.both')!.node['text']).toBe("Good day and {{ upper('Good day') }} {{ 'Good day' == 'props.title' ? '1' : '2' }}")
    expect(editor.entry('home.greeting.bar')!.node['value']).toBe('{{ 1 - media.progress }}')
    editor.undo()

    removeSetting(editor, 'greeting', 'title')
    expect(paramsOf(editor.doc, 'greeting').map((p) => p.name)).toEqual(['level'])
    expect(editor.entry('home.greeting')!.node['props']).toEqual({ level: '1 - media.progress' })
    const root = editor.doc.nodes('components/greeting.json')
    expect(root.get('title')!.node['text']).toBe("It's me")
    expect(root.get('both')!.node['text']).toContain("upper('It\\'s me')")
    expect(errors(editor)).toEqual([])
  })

  it('can be linked and unlinked by hand', () => {
    const editor = clock()
    const name = addSetting(editor, 'greeting', 'Main colour', 'color')
    linkSetting(editor, 'title', ['color'], name)
    linkSetting(editor, 'bar', ['fill'], name)
    expect(editor.entry('bar')!.node['fill']).toBe('{{ props.main_colour }}')
    expect(errors(editor)).toEqual([])
    unlinkSetting(editor, 'bar', ['fill'])
    expect(editor.entry('bar')!.node['fill']).toBe('$color.ink')
  })

  it('are handed on by a module made inside another one', () => {
    const editor = clock()
    makeSetting(editor, 'title', ['text'], 'Title')
    makeSetting(editor, 'bar', ['value'], 'Level')
    const before = picture(editor)
    saveAsModule(editor, ['title', 'bar'], { label: 'Inner', category: '', isModule: false }, frameOf(editor).measure)
    expect(editor.entry(editor.getState().selection[0]!)!.node['props']).toEqual({ title: '{{ props.title }}', level: 'props.level' })
    expect(errors(editor)).toEqual([])
    expect(picture(editor)).toEqual(before)
  })
})

describe('the list of modules', () => {
  it('copies modules and deletes only what nobody uses', () => {
    const editor = start()
    const copy = duplicateModule(editor, 'player')
    expect(editor.getState().target).toEqual({ kind: 'component', name: copy })
    expect(removeModule(editor, 'button')).toBe(false)
    expect(removeModule(editor, copy)).toBe(true)
    expect(editor.getState().target.kind).toBe('page')
    expect(editor.doc.componentNames).toEqual(theme.componentNames)
  })
})

describe('a module file', () => {
  it('holds what the modules need and nothing else', () => {
    const pack = modulePack(theme, ['player'], 'Music player')
    expect(isPack(pack)).toBe(true)
    expect(offered(pack)).toEqual(['player'])
    expect(pack.files.size).toBeLessThan(theme.files.size)
    expect([...pack.files.keys()].some((f) => f.startsWith('pages/'))).toBe(false)
    expect(pack.manifest['id']).toBe('org.example.music-player')
    const back = importPackage(exportPackage(pack).bytes).doc!
    expect([...back.files.keys()].sort()).toEqual([...pack.files.keys()].sort())
    // It can be drawn, although it is not a theme.
    const frame = new Preview().frame(back, { kind: 'component', name: 'player' }, new Set(), SETTINGS, 3, 0)!
    expect([...frame.placed.values()][0]!.width).toBeGreaterThan(100)
  })

  it('fits into a theme that has nothing', () => {
    const empty = new Editor(
      theme.with(
        new Map<string, Content | undefined>([
          ...[...theme.files.keys()].filter((f) => /^(components|assets|pages|strings|licenses)\//.test(f) || f === theme.shellFile).map((f) => [f, undefined] as const),
          ['theme.json', { screens: theme.theme['screens']!, pages: [{ id: 'home', src: 'pages/home.json' }], start: 'home' }],
          ['pages/home.json', { root: { type: 'frame', id: 'home.root', children: [] } }],
        ]),
      ),
    )
    expect(errors(empty)).toEqual([])
    const modules = offered(theme)
    const added = addModules(empty, theme, modules)
    expect(added.modules.sort()).toEqual(modules)
    expect(added.tokens).toBeGreaterThan(5)
    empty.edit('Use all', (d) => d.set('pages/home.json', ['root', 'children'], modules.flatMap((component, i) => (paramsOf(theme, component).some((p) => p.default === undefined && !p.optional) ? [] : [{ type: 'use', id: `home.m${i}`, component }]))))
    expect(errors(empty)).toEqual([])
    empty.undo()
    empty.undo()
    expect(empty.doc.componentNames).toEqual([])
  })

  it('keeps what is there and gives the new things other names', () => {
    const other = new Editor(theme)
    other.edit('Change', (d) => d.set('components/button.json', ['name'], 'Other button'))
    setProperty(other, ['home.status'], ['opacity'], 0.5, 'Change')
    const editor = start()
    const added = addModules(editor, other.doc, ['player'])
    expect(shownBy(theme.json('components/player.json')!['root'] as JsonObject)).toContain('button')
    expect(editor.doc.componentNames).toEqual([...theme.componentNames, 'button-2', 'player-2'].sort())
    expect(added.modules).toEqual(['player-2'])
    expect([...shownBy(editor.doc.json('components/player-2.json')!['root'] as JsonObject)]).toContain('button-2')
    expect(editor.doc.json('components/button.json')).toBe(theme.json('components/button.json'))
    expect(errors(editor)).toEqual([])
  })
})
