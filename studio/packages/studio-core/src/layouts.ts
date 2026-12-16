import type { ThemeDocument } from './document.ts'
import { getIn, isObject, type JsonObject } from './json.ts'

/** A starting point for a page. Every layout is made for all usual screens, with places the user can fill. */
export interface PageLayout {
  id: string
  label: string
  about: string
  make(doc: ThemeDocument, page: string): JsonObject
}

function named(doc: ThemeDocument, group: string, names: readonly string[], otherwise: string): string {
  const all = getIn(doc.theme, ['tokens', group])
  if (!isObject(all)) return otherwise
  const name = names.find((n) => n in all) ?? Object.keys(all)[0]
  return name ? `$${group}.${name}` : otherwise
}

const place = (page: string, id: string, name: string, box: JsonObject, variants?: JsonObject): JsonObject => ({ type: 'slot', id: `${page}.${id}`, name, box, ...(variants ? { variants } : {}) })

export const PAGE_LAYOUTS: readonly PageLayout[] = [
  {
    id: 'empty',
    label: 'Empty',
    about: 'Nothing but a margin',
    make: (_, page) => ({ type: 'frame', id: `${page}.root`, padding: 48, children: [] }),
  },
  {
    id: 'corners',
    label: 'Around the edges',
    about: 'A place in each corner, the middle stays free',
    make: (_, page) => ({
      type: 'frame',
      id: `${page}.root`,
      padding: 48,
      children: [
        place(page, 'topLeft', 'Top left', { left: 0, top: 0, width: '48%', height: '45%' }, { tall: { box: { left: 0, right: 0, top: 0, height: '22%' } } }),
        place(page, 'topRight', 'Top right', { right: 0, top: 0, width: '48%', height: '45%' }, { tall: { box: { left: 0, right: 0, top: '26%', height: '22%' } } }),
        place(page, 'bottomLeft', 'Bottom left', { left: 0, bottom: 0, width: '48%', height: '45%' }, { tall: { box: { left: 0, right: 0, bottom: '26%', height: '22%' } } }),
        place(page, 'bottomRight', 'Bottom right', { right: 0, bottom: 0, width: '48%', height: '45%' }, { tall: { box: { left: 0, right: 0, bottom: 0, height: '22%' } } }),
      ],
    }),
  },
  {
    id: 'columns',
    label: 'Side by side',
    about: 'Three places of the same width',
    make: (_, page) => ({
      type: 'frame',
      id: `${page}.root`,
      padding: 48,
      layout: { type: 'row', gap: 32, align: 'stretch' },
      variants: { tall: { layout: { type: 'column', gap: 32, align: 'stretch' } } },
      children: [
        place(page, 'first', 'First', { grow: 1 }),
        place(page, 'second', 'Second', { grow: 1 }),
        place(page, 'third', 'Third', { grow: 1 }),
      ],
    }),
  },
  {
    id: 'main',
    label: 'One large place',
    about: 'A large place and two small ones beside it',
    make: (_, page) => ({
      type: 'frame',
      id: `${page}.root`,
      padding: 48,
      children: [
        place(page, 'main', 'Main', { left: 0, top: 0, bottom: 0, width: '64%' }, { tall: { box: { left: 0, right: 0, top: 0, height: '56%' } } }),
        place(page, 'side', 'Beside it', { right: 0, top: 0, width: '33%', height: '47%' }, { tall: { box: { left: 0, right: 0, top: '59%', height: '19%' } } }),
        place(page, 'below', 'Below', { right: 0, bottom: 0, width: '33%', height: '47%' }, { tall: { box: { left: 0, right: 0, bottom: 0, height: '19%' } } }),
      ],
    }),
  },
  {
    id: 'apps',
    label: 'All apps',
    about: 'Every app on the head unit, to scroll through',
    make: (doc, page) => ({
      type: 'scroll',
      id: `${page}.root`,
      padding: 48,
      children: [
        {
          type: 'repeat',
          id: `${page}.apps`,
          box: { left: 0, right: 0, top: 0 },
          source: 'apps.all',
          as: 'app',
          layout: { type: 'grid', columns: 8, columnGap: 24, rowGap: 32 },
          variants: { wide: { layout: { type: 'grid', columns: 6, columnGap: 24, rowGap: 32 } }, tall: { layout: { type: 'grid', columns: 4, columnGap: 24, rowGap: 32 } } },
          template: {
            type: 'frame',
            id: `${page}.app`,
            layout: { type: 'column', gap: 10, align: 'center' },
            on: { tap: [{ do: 'app.launch', package: '{{ app.package }}' }] },
            rules: [{ if: 'pressed', set: { opacity: 0.6 } }],
            children: [
              { type: 'icon', id: `${page}.icon`, icon: '{{ app.icon }}', size: 88 },
              { type: 'text', id: `${page}.label`, style: named(doc, 'type', ['caption', 'label', 'body'], '$type.body'), color: named(doc, 'color', ['ink', 'text'], '#FFFFFF'), align: 'center', text: '{{ app.label }}' },
            ] as JsonObject[],
          },
        },
      ],
    }),
  },
]

/** Outline of a round scale with [count] strokes from one angle to another, in an area of 200 by 200 units. */
export function dialStrokes(count: number, from: number, to: number, inner: number, outer: number): string {
  const at = (angle: number, r: number) => {
    const a = (angle * Math.PI) / 180
    return `${trim(100 + r * Math.sin(a))} ${trim(100 - r * Math.cos(a))}`
  }
  let d = ''
  for (let i = 0; i < count; i++) {
    const angle = count === 1 ? from : from + ((to - from) * i) / (count - 1)
    d += `M${at(angle, inner)}L${at(angle, outer)}`
  }
  return d
}

const trim = (v: number) => String(Math.round(v * 100) / 100)
