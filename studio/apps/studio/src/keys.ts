import { detach, duplicate, group, placeNodes, removeNodes, reorder, ungroup, type Rect } from '@opendashboard/studio-core'
import { studio } from './studio.ts'

const typing = (t: EventTarget | null) => t instanceof HTMLElement && (t.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(t.tagName))

/** Keyboard shortcuts and the clipboard. Everything the mouse can do to a node has a key as well. */
export function installKeys(): () => void {
  const key = (e: KeyboardEvent) => {
    const s = studio.getState()
    const ed = studio.editor
    if (!ed || !s.editor) return
    const command = e.ctrlKey || e.metaKey
    const letter = e.key.toLowerCase()
    if (command && letter === 's') {
      e.preventDefault()
      studio.export()
      return
    }
    if (s.mode !== 'edit') {
      if (e.key === 'Escape') studio.set({ mode: 'edit' })
      return
    }
    if (s.dialog) return
    if (typing(e.target)) return
    const done = () => e.preventDefault()
    const ids = s.editor.selection
    const first = ids.length > 0 ? ed.entry(ids[0]!) : null

    if (command) {
      if (letter === 'z') {
        done()
        if (e.shiftKey) ed.redo()
        else ed.undo()
      } else if (letter === 'y') {
        done()
        ed.redo()
      } else if (letter === 'd') {
        done()
        duplicate(ed, ids)
      } else if (e.altKey && letter === 'k') {
        done()
        if (ids.length > 0) studio.set({ dialog: { kind: 'saveModule' } })
      } else if (e.altKey && letter === 'b') {
        done()
        ids.forEach((id) => detach(ed, id))
      } else if (letter === 'g') {
        done()
        if (e.shiftKey) ids.forEach((id) => ungroup(ed, id, studio.measure))
        else group(ed, ids, studio.measure)
      } else if (letter === 'a') {
        done()
        const parent = s.editor.scope ?? first?.parent ?? studio.rootId()
        const all = [...(s.frame?.placed.values() ?? [])].filter((p) => p.shown && ed.entry(p.id)?.parent === parent && ed.entry(p.id)?.holder === 'children')
        ed.select(all.map((p) => p.id))
      }
      return
    }
    if (e.altKey) return
    const step = e.shiftKey ? 10 : 1
    const arrows: Record<string, readonly [number, number]> = { ArrowLeft: [-step, 0], ArrowRight: [step, 0], ArrowUp: [0, -step], ArrowDown: [0, step] }
    const by = arrows[e.key]
    if (by && first) {
      done()
      const moves = new Map<string, Rect>()
      for (const id of ids) {
        const m = studio.measure(id)
        const parent = ed.entry(id)?.parent
        if (m && parent && studio.measure(parent)?.layout === 'free') moves.set(id, { x: m.x + by[0], y: m.y + by[1], width: m.width, height: m.height })
      }
      if (moves.size > 0) ed.edit('Move', (d) => placeNodes(d, moves, studio.measure), { merge: `nudge:${ids.join()}` })
      else if (first.holder === 'children' && ids.length === 1) reorder(ed, first.id, by[0] + by[1] > 0 ? 'forward' : 'backward')
      return
    }
    switch (e.key) {
      case 'Delete':
      case 'Backspace':
        done()
        removeNodes(ed, ids)
        break
      case 'Escape':
        // First out of what was entered, then nothing selected.
        if (s.editor.scope) ed.select([s.editor.scope], outerScope(s.editor.scope))
        else if (ids.length > 0) ed.select([])
        else if (s.editor.target.kind === 'component') studio.back()
        break
      case 'Enter': {
        if (!first || ids.length !== 1) break
        done()
        const inside = [...ed.doc.nodes(first.file).values()].find((n) => n.parent === first.id)
        if (inside) ed.select([inside.id], first.id)
        break
      }
      case 'Tab': {
        if (!first) break
        done()
        const beside = [...ed.doc.nodes(first.file).values()].filter((n) => n.parent === first.parent && n.holder === first.holder)
        const at = beside.findIndex((n) => n.id === first.id)
        ed.select([beside[(at + (e.shiftKey ? beside.length - 1 : 1)) % beside.length]!.id])
        break
      }
      case ']':
        if (first) reorder(ed, first.id, 'forward')
        break
      case '[':
        if (first) reorder(ed, first.id, 'backward')
        break
      case '!':
        studio.set({ view: { zoom: 0, x: 0, y: 0 } })
        break
      case ' ':
        done()
        break
    }
  }

  const copy = (e: ClipboardEvent) => {
    if (typing(e.target) || studio.getState().mode !== 'edit' || !window.getSelection()?.isCollapsed) return
    const text = studio.copy()
    if (!text) return
    e.preventDefault()
    e.clipboardData!.setData('text/plain', text)
    if (e.type === 'cut') removeNodes(studio.editor!, studio.editor!.getState().selection)
  }
  const paste = (e: ClipboardEvent) => {
    if (typing(e.target) || studio.getState().mode !== 'edit') return
    if (studio.paste(e.clipboardData?.getData('text/plain') ?? '')) e.preventDefault()
  }

  document.addEventListener('keydown', key)
  document.addEventListener('copy', copy)
  document.addEventListener('cut', copy)
  document.addEventListener('paste', paste)
  return () => {
    document.removeEventListener('keydown', key)
    document.removeEventListener('copy', copy)
    document.removeEventListener('cut', copy)
    document.removeEventListener('paste', paste)
  }
}

/** The container around [id], unless that is the page itself. */
function outerScope(id: string): string | null {
  const ed = studio.editor!
  const parent = ed.entry(id)?.parent ?? null
  return parent && ed.entry(parent)?.holder !== 'root' ? parent : null
}
