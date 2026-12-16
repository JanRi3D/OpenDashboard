import { readdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'
import { DEVICES, Preview, designChecks, exportPackage, importPackage, palettesOf, unusedFiles, type Problem } from '../src/index.ts'
import { NOON, SETTINGS, readTheme } from './support.ts'

const names = readdirSync(fileURLToPath(new URL('../../../../themes/', import.meta.url)), { withFileTypes: true }).flatMap((f) => (f.isDirectory() ? [f.name] : []))

/** All of it: a car that tells everything, and a device that offers nothing but the time. */
const CARS = ['city', '']

describe.each(names)('the theme %s', (name) => {
  const doc = readTheme(name)

  it('has no problems, also after a round trip through a package', () => {
    const preview = new Preview()
    expect(preview.check(doc).problems).toEqual([])
    const again = importPackage(exportPackage(doc).bytes)
    expect(again.problems).toEqual([])
    expect(again.doc!.files.size).toBe(doc.files.size)
    expect(unusedFiles(doc)).toEqual([])
  })

  it('shows every page on every screen, with and without a car, and cuts nothing off', () => {
    const preview = new Preview()
    preview.check(doc)
    const cut: string[] = []
    for (const page of doc.pages) {
      for (const d of DEVICES) {
        for (const scenario of CARS) {
          const f = preview.frame(doc, { kind: 'page', id: page.id }, new Set(), { ...SETTINGS, width: d.width, height: d.height, scenario }, 3, NOON)
          expect(f, `${page.id} on ${d.id}`).not.toBeNull()
          for (const n of f!.scene.nodes()) {
            if (n.shown && n.type === 'use' && (n.x < -1 || n.x + n.width > f!.scene.width + 1)) cut.push(`${page.id} ${d.id}: ${n.id}`)
          }
        }
      }
    }
    expect(cut).toEqual([])
  })

  it('can be read and used while driving', () => {
    const run = designChecks(doc, new Preview().check(doc).use?.appSlots ?? [])
    let found: Problem[] = []
    for (;;) {
      const r = run.next()
      if (r.done) {
        found = r.value
        break
      }
    }
    expect(palettesOf(doc).length).toBeGreaterThan(1)
    expect(found.map((p) => `${p.file} ${p.node}: ${p.message}`)).toEqual([])
  })
})
