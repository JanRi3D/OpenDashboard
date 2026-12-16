import { describe, expect, it } from 'vitest'
import {
  Editor,
  Preview,
  ThemeDocument,
  addAsset,
  addPage,
  canRemove,
  chooseApp,
  copyNodes,
  duplicate,
  group,
  holdsChildren,
  insertNode,
  moveInTree,
  movePage,
  newInstance,
  pasteNodes,
  placeNodes,
  readClipboard,
  removeNodes,
  removePage,
  renamePage,
  reorder,
  replaceModule,
  setAnchor,
  setOwnBox,
  setProperty,
  setStartPage,
  setStyleProperty,
  setTokenColor,
  ungroup,
  type NodeEntry,
  type Rect,
} from '../src/index.ts'
import { frameOf, readTheme } from './support.ts'

const theme = readTheme()

/** The same numbers for the same seed, so that a failure can be repeated. */
function dice(seed: number) {
  let s = seed >>> 0
  const next = () => {
    s = (s + 0x6d2b79f5) >>> 0
    let t = Math.imul(s ^ (s >>> 15), 1 | s)
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296
  }
  return { int: (n: number) => Math.floor(next() * n), of: <T>(list: readonly T[]): T => list[Math.floor(next() * list.length)]! }
}
type Dice = ReturnType<typeof dice>

/** Far enough apart that no two edits become one step. */
function slowly() {
  let now = 0
  return () => (now += 60000)
}

/** Every file as it would go into a package. */
function contents(doc: ThemeDocument): Map<string, string> {
  return new Map([...doc.files.keys()].sort().map((p) => [p, new TextDecoder('latin1').decode(doc.encoded(p))]))
}

function nodesOf(editor: Editor): NodeEntry[] {
  const s = editor.getState()
  const file = s.target.kind === 'page' ? s.doc.pageFile(s.target.id, s.screen) : s.doc.componentFile(s.target.name)
  return file ? [...s.doc.nodes(file).values()] : []
}

const svg = theme.encoded('assets/icons/home.svg')

/** Every command that the interface offers, each applied to something chosen at random. */
const commands: Record<string, (e: Editor, d: Dice) => void> = {
  move: (e, d) => {
    const measure = frameOf(e).measure
    const id = d.of(nodesOf(e)).id
    const r = measure(id)
    if (!r) return
    const to: Rect = { x: r.x + d.int(200) - 100, y: r.y + d.int(200) - 100, width: Math.max(1, r.width + d.int(100) - 50), height: Math.max(1, r.height + d.int(100) - 50) }
    e.edit('Move', (draft) => placeNodes(draft, new Map([[id, to]]), measure))
  },
  drag: (e, d) => {
    const id = d.of(nodesOf(e)).id
    for (let i = 0; i < 3; i++) e.dragTo((draft) => draft.setNode(id, ['opacity'], d.int(100) / 100))
    if (d.int(3) === 0) e.cancelDrag()
    else e.finishDrag('Drag')
  },
  anchor: (e, d) => setAnchor(e, d.of(nodesOf(e)).id, d.of(['x', 'y'] as const), d.of(['start', 'center', 'end', 'both'] as const), frameOf(e).measure),
  ownBox: (e, d) => setOwnBox(e, d.of(nodesOf(e)).id, d.int(2) === 0),
  property: (e, d) => setProperty(e, [d.of(nodesOf(e)).id, d.of(nodesOf(e)).id], ['opacity'], d.of([0.2, 0.7, 1, undefined]), 'Opacity'),
  remove: (e, d) => {
    const n = d.of(nodesOf(e))
    if (canRemove(n)) removeNodes(e, [n.id])
  },
  insert: (e, d) => {
    const into = nodesOf(e).filter(holdsChildren)
    if (into.length) insertNode(e, d.of(into).id, newInstance(e.doc, d.of(e.doc.componentNames)), d.int(4))
  },
  duplicate: (e, d) => duplicate(e, [d.of(nodesOf(e)).id]),
  copyPaste: (e, d) => {
    const text = copyNodes(e, [d.of(nodesOf(e)).id])
    const nodes = text && readClipboard(text)
    const into = nodesOf(e).filter(holdsChildren)
    if (nodes && into.length) pasteNodes(e, nodes, d.of(into).id, 20)
  },
  group: (e, d) => void group(e, [d.of(nodesOf(e)).id, d.of(nodesOf(e)).id], frameOf(e).measure),
  ungroup: (e, d) => void ungroup(e, d.of(nodesOf(e)).id, frameOf(e).measure),
  reorder: (e, d) => reorder(e, d.of(nodesOf(e)).id, d.of(['front', 'back', 'forward', 'backward'] as const)),
  tree: (e, d) => {
    const into = nodesOf(e).filter(holdsChildren)
    const measure = frameOf(e).measure
    if (into.length) e.edit('Arrange', (draft) => moveInTree(draft, [d.of(nodesOf(e)).id], d.of(into).id, d.int(4), measure))
  },
  replace: (e, d) => {
    const uses = nodesOf(e).filter((n) => n.type === 'use' || n.type === 'slot')
    if (uses.length) replaceModule(e, d.of(uses).id, d.of(e.doc.componentNames))
  },
  addPage: (e, d) => void addPage(e, d.of(['New', 'Trip', 'Ünï cödé']), d.int(2) ? d.of(e.doc.pages).id : undefined),
  removePage: (e, d) => {
    if (e.doc.pages.length > 1) removePage(e, d.of(e.doc.pages).id)
  },
  renamePage: (e, d) => renamePage(e, d.of(e.doc.pages).id, d.of(['A', 'B', 'C'])),
  movePage: (e, d) => movePage(e, d.of(e.doc.pages).id, d.of([-1, 1])),
  startPage: (e, d) => setStartPage(e, d.of(e.doc.pages).id),
  // A palette may leave a colour to the theme; the theme itself always has to have one.
  color: (e, d) => setTokenColor(e, d.of(['accent', 'ink', 'ground', 'edge']), null, d.of(['#FF8800', '#102030'])),
  paletteColor: (e, d) => setTokenColor(e, d.of(['accent', 'ink', 'ground', 'edge']), 'graphite', d.of(['#FF8800', '#102030', undefined])),
  style: (e, d) => setStyleProperty(e, d.of(['display', 'title', 'label', 'body']), 'size', d.of([12, 40])),
  asset: (e, d) => void e.edit('Add', (draft) => void addAsset(draft, 'icons', d.of(['home.svg', 'new.svg']), svg)),
  app: (e, d) => chooseApp(e, d.of(['home.1', 'home.2', 'dock.1']), d.of([{ label: 'Maps', package: 'org.example.maps' }, null])),
  open: (e, d) => e.open(d.int(3) ? { kind: 'page', id: d.of(e.doc.pages).id } : { kind: 'component', name: d.of(e.doc.componentNames) }),
  screen: (e, d) => e.setScreen(d.of(e.doc.screens).id),
}

describe('any sequence of commands', () => {
  it('is undone and redone exactly, step by step', () => {
    const used = new Set<string>()
    for (let seed = 1; seed <= 40; seed++) {
      const d = dice(seed)
      const editor = new Editor(theme, slowly())
      const states = [contents(editor.doc)]
      const log: string[] = []
      for (let i = 0; i < 40; i++) {
        const name = d.of(Object.keys(commands))
        log.push(name)
        const revision = editor.getState().revision
        try {
          commands[name]!(editor, d)
        } catch (error) {
          throw new Error(`seed ${seed}: ${log.join(', ')}`, { cause: error })
        }
        const steps = editor.getState().revision - revision
        expect(steps, `seed ${seed}: ${log.join(', ')}`).toBeLessThanOrEqual(1)
        if (steps === 1) {
          used.add(name)
          states.push(contents(editor.doc))
        }
      }
      for (let i = states.length - 2; i >= 0; i--) {
        editor.undo()
        expect(contents(editor.doc), `seed ${seed}, undo to ${i}: ${log.join(', ')}`).toEqual(states[i])
      }
      expect(editor.getState().undoLabel).toBeNull()
      for (let i = 1; i < states.length; i++) {
        editor.redo()
        expect(contents(editor.doc), `seed ${seed}, redo to ${i}: ${log.join(', ')}`).toEqual(states[i])
      }
      expect(editor.getState().redoLabel).toBeNull()
    }
    const changing = Object.keys(commands).filter((n) => n !== 'open' && n !== 'screen')
    expect(changing.filter((n) => !used.has(n)), 'commands that never changed anything').toEqual([])
  }, 60000)

  it('leaves a theme that the engine can still read', () => {
    for (let seed = 101; seed <= 130; seed++) {
      const d = dice(seed)
      const editor = new Editor(theme, slowly())
      const log: string[] = []
      for (let i = 0; i < 25; i++) {
        const name = d.of(Object.keys(commands))
        log.push(name)
        commands[name]!(editor, d)
      }
      // A user may take away the way to the settings, or a page that buttons still lead to, and is told so.
      // Everything else would be our fault.
      const faults = new Preview()
        .check(editor.doc)
        .problems.filter((p) => p.severity === 'error' && !p.code.startsWith('theme.') && p.code !== 'page.unknown')
      expect(faults.map((p) => `${p.code} ${p.file} ${p.message}`), `seed ${seed}: ${log.join(', ')}`).toEqual([])
    }
  }, 60000)
})
