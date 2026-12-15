import type { ThemeDocument } from './document.ts'
import { isObject, type JsonObject } from './json.ts'

/** A screen to look at a theme on. Sizes are device pixels. */
export interface Device {
  id: string
  label: string
  width: number
  height: number
}

export const DEVICES: readonly Device[] = [
  { id: '1920x720', label: '1920 × 720', width: 1920, height: 720 },
  { id: '1280x720', label: '1280 × 720', width: 1280, height: 720 },
  { id: '1024x600', label: '1024 × 600', width: 1024, height: 600 },
  { id: '1280x800', label: '1280 × 800', width: 1280, height: 800 },
  { id: '1920x1080', label: '1920 × 1080', width: 1920, height: 1080 },
  { id: '1920x1200', label: '1920 × 1200', width: 1920, height: 1200 },
  { id: '1080x1920', label: '1080 × 1920, upright', width: 1080, height: 1920 },
]

/** One thing an action can do, with the parameters the interface asks for. */
export interface ActionKind {
  name: string
  label: string
  params: { name: string; label: string; kind: 'page' | 'place' | 'package' | 'state' | 'text' | 'option' | 'target' }[]
}

export const ACTIONS: readonly ActionKind[] = [
  { name: 'nav.open', label: 'Open a page', params: [{ name: 'page', label: 'Page', kind: 'page' }] },
  { name: 'nav.home', label: 'Go to the start page', params: [] },
  { name: 'nav.back', label: 'Go back', params: [] },
  { name: 'app.launch', label: 'Open the app in a place', params: [{ name: 'slot', label: 'Place', kind: 'place' }] },
  { name: 'edit.open', label: 'Let the user choose the app for a place', params: [{ name: 'app', label: 'Place', kind: 'place' }] },
  { name: 'apps.openDrawer', label: 'Show all apps', params: [] },
  { name: 'media.playPause', label: 'Play or pause', params: [] },
  { name: 'media.next', label: 'Next track', params: [] },
  { name: 'media.previous', label: 'Previous track', params: [] },
  { name: 'state.set', label: 'Set a state', params: [{ name: 'name', label: 'State', kind: 'state' }, { name: 'value', label: 'Value', kind: 'text' }] },
  { name: 'state.toggle', label: 'Switch a state', params: [{ name: 'name', label: 'State', kind: 'state' }] },
  { name: 'system.open', label: 'Open settings', params: [{ name: 'target', label: 'Which', kind: 'target' }] },
]

export const SYSTEM_TARGETS: readonly { id: string; label: string }[] = [
  { id: 'menu', label: 'OpenDashboard’s menu' },
  { id: 'settings', label: 'OpenDashboard’s settings' },
  { id: 'android', label: 'Android’s settings' },
  { id: 'wifi', label: 'Wi-Fi' },
  { id: 'bluetooth', label: 'Bluetooth' },
  { id: 'sound', label: 'Sound' },
  { id: 'display', label: 'Display' },
]

/** A basic building block as it is first put on the canvas. */
export interface Element {
  id: string
  label: string
  about: string
  make(doc: ThemeDocument): JsonObject
}

function token(doc: ThemeDocument, group: string, names: readonly string[], otherwise: string): string {
  const tokens = doc.theme['tokens']
  const all = isObject(tokens) && isObject(tokens[group]) ? tokens[group] : {}
  const name = names.find((n) => n in all) ?? Object.keys(all)[0]
  return name ? `$${group}.${name}` : otherwise
}

const ink = (d: ThemeDocument) => token(d, 'color', ['ink', 'text', 'foreground'], '#FFFFFF')
const surface = (d: ThemeDocument) => token(d, 'color', ['surface', 'card'], '#222222')
const accent = (d: ThemeDocument) => token(d, 'color', ['accent', 'primary'], '#FFFFFF')
const onAccent = (d: ThemeDocument) => token(d, 'color', ['onAccent', 'ground'], '#000000')
const edge = (d: ThemeDocument) => token(d, 'color', ['edge', 'line'], '#444444')
const body = (d: ThemeDocument) => token(d, 'type', ['title', 'body'], '')

function icon(doc: ThemeDocument, name: string): string {
  const icons = [...doc.files.keys()].filter((p) => p.startsWith('assets/icons/'))
  return icons.find((p) => p.endsWith(`/${name}.svg`)) ?? icons[0] ?? `assets/icons/${name}.svg`
}

export const ELEMENTS: readonly Element[] = [
  {
    id: 'text',
    label: 'Text',
    about: 'Words, or a value from the car or the device',
    make: (d) => ({ type: 'text', id: 'text', style: body(d), color: ink(d), text: 'Text' }),
  },
  {
    id: 'icon',
    label: 'Icon',
    about: 'A one-coloured drawing',
    make: (d) => ({ type: 'icon', id: 'icon', icon: icon(d, 'home'), size: 48, color: ink(d) }),
  },
  {
    id: 'image',
    label: 'Image',
    about: 'A picture, or the cover of the music',
    make: () => ({ type: 'image', id: 'image', src: '{{ media.albumArt }}', fit: 'cover', radius: 16, box: { width: 200, height: 200 } }),
  },
  {
    id: 'shape',
    label: 'Shape',
    about: 'A rectangle, circle or line',
    make: (d) => ({ type: 'shape', id: 'shape', shape: 'rect', fill: surface(d), radius: 16, box: { width: 200, height: 120 } }),
  },
  {
    id: 'button',
    label: 'Button',
    about: 'Something to press',
    make: (d) => ({
      type: 'frame',
      id: 'button',
      box: { height: 72 },
      padding: [0, 32],
      radius: 36,
      fill: accent(d),
      layout: { type: 'row', align: 'center', justify: 'center', gap: 12 },
      on: { tap: [{ do: 'nav.home' }] },
      rules: [{ if: 'pressed', set: { opacity: 0.6 } }],
      children: [{ type: 'text', id: 'button.label', style: body(d), color: onAccent(d), text: 'Button' }],
    }),
  },
  {
    id: 'frame',
    label: 'Container',
    about: 'Holds other things, freely or in a row, column or grid',
    make: (d) => ({ type: 'frame', id: 'container', box: { width: 400, height: 240 }, padding: 24, radius: 24, fill: surface(d), children: [] }),
  },
  {
    id: 'progress',
    label: 'Level',
    about: 'A bar that fills up',
    make: (d) => ({ type: 'progress', id: 'level', box: { width: 320, height: 8 }, radius: 4, value: '{{ media.progress ?? 0 }}', track: edge(d), fill: accent(d) }),
  },
  {
    id: 'gauge',
    label: 'Gauge',
    about: 'A round dial',
    make: (d) => ({
      type: 'gauge',
      id: 'gauge',
      box: { width: 240, height: 240 },
      startAngle: -130,
      endAngle: 130,
      thickness: 12,
      cap: 'round',
      value: '{{ vehicle.fuel.level ?? 0 }}',
      track: edge(d),
      fill: accent(d),
    }),
  },
  {
    id: 'repeat',
    label: 'List',
    about: 'One copy of its content for each item, such as the favourite apps',
    make: (d) => ({
      type: 'repeat',
      id: 'list',
      source: 'apps.favorites',
      as: 'app',
      limit: 6,
      layout: { type: 'row', gap: 24 },
      template: {
        type: 'frame',
        id: 'list.item',
        layout: { type: 'column', gap: 8, align: 'center' },
        on: { tap: [{ do: 'app.launch', package: '{{ app.package }}' }] },
        children: [
          { type: 'icon', id: 'list.icon', icon: '{{ app.icon }}', size: 72 },
          { type: 'text', id: 'list.label', style: token(d, 'type', ['label', 'caption', 'body'], ''), color: ink(d), text: '{{ app.label }}' },
        ] as JsonObject[],
      },
    }),
  },
  {
    id: 'slot',
    label: 'Place for a module',
    about: 'The user can put another module here in the car',
    make: () => ({ type: 'slot', id: 'place', name: 'Place', box: { width: 480, height: 200 } }),
  },
]
