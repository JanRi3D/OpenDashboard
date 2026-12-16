import { readFileSync, readdirSync } from 'node:fs'
import { join, relative, sep } from 'node:path'
import { fileURLToPath } from 'node:url'
import { Preview, ThemeDocument, type Editor, type Frame, type PreviewSettings } from '../src/index.ts'

const THEMES = fileURLToPath(new URL('../../../../themes/', import.meta.url))

export function readTheme(name = 'minimal-black'): ThemeDocument {
  const root = join(THEMES, name)
  const files: [string, Uint8Array][] = []
  for (const f of readdirSync(root, { recursive: true, withFileTypes: true })) {
    if (!f.isFile()) continue
    const path = join(f.parentPath, f.name)
    files.push([relative(root, path).split(sep).join('/'), new Uint8Array(readFileSync(path))])
  }
  return ThemeDocument.fromFiles(files)
}

export const SETTINGS: PreviewSettings = {
  width: 1920,
  height: 720,
  screen: '',
  palette: null,
  night: true,
  choices: [],
  scenario: 'city',
  values: {},
  language: 'en',
  clock24: true,
  miles: false,
  fahrenheit: false,
}

export const NOON = Date.UTC(2026, 11, 15, 12, 30)

/** Draws what the editor shows, the way the canvas does after every change. */
export function frameOf(editor: Editor, preview = new Preview(), settings: Partial<PreviewSettings> = {}): Frame {
  const s = editor.getState()
  const f = preview.frame(s.doc, s.target, s.hidden, { ...SETTINGS, ...settings }, 3, NOON)
  if (!f) throw new Error('The theme cannot be shown')
  return f
}
