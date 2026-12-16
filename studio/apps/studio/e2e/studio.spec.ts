import { readFileSync, writeFileSync } from 'node:fs'
import { expect, test } from '@playwright/test'
import { chosenApps, importPackage, type JsonObject } from '@opendashboard/studio-core'
import { at, begin, click, drag, exported, name, node, picture, watch } from './support.ts'

test.beforeEach(watch)

test('the way from the default theme to an own dashboard and back', async ({ page }) => {
  await begin(page)
  await expect(page.getByText('No problems')).toBeVisible()

  // Move the clock.
  await drag(page, [120, 110], [520, 210])
  await expect(name(page)).toHaveAttribute('placeholder', 'Top left')

  // Another module in the place of the readings.
  await click(page, 1500, 190)
  await page.getByLabel('Module', { exact: true }).selectOption('player')
  await expect(page.getByText('Cover, title and controls of whatever is playing.')).toBeVisible()

  // Make it wider at its left side: the right edge is what holds it.
  const before = (await page.locator('.outline.selected').boundingBox())!
  await page.mouse.move(before.x, before.y + before.height / 2)
  await page.mouse.down()
  await page.mouse.move(before.x - 60, before.y + before.height / 2, { steps: 5 })
  await page.mouse.up()
  const after = (await page.locator('.outline.selected').boundingBox())!
  expect(after.width).toBeGreaterThan(before.width + 50)
  expect(Math.abs(after.x + after.width - before.x - before.width)).toBeLessThan(2)

  // Colours and text styles of the whole theme.
  await page.keyboard.press('Escape')
  await page.getByRole('button', { name: 'Colour ink', exact: true }).click()
  await page.getByLabel('Colour as a number').fill('#FFD9A0')
  await page.keyboard.press('Escape')
  await page.getByText('display', { exact: true }).click()
  await page.getByLabel('Size of display').fill('120')
  await page.getByLabel('Size of display').blur()

  // Another app place for the first shortcut, inside the module.
  await click(page, 1140, 530)
  await page.getByRole('button', { name: /Edit the module itself/ }).click()
  await expect(page.getByText('Editing the module “Shortcuts”')).toBeVisible()
  await page.getByRole('tab', { name: 'Layers' }).click()
  await page.getByRole('treeitem').filter({ hasText: 'Shortcut' }).first().click()
  await page.getByLabel('Place', { exact: true }).fill('garage.1')
  await page.getByRole('button', { name: 'Back to the dashboard' }).click()

  // What was made is what is exported.
  await expect(page.getByText('No problems')).toBeVisible()
  const { doc, path } = await exported(page)
  const clock = node(doc, 'home.topLeft')['box'] as JsonObject
  expect(clock['left']).toBeGreaterThan(380)
  expect(clock['left']).toBeLessThan(420)
  expect(clock['top']).toBeGreaterThan(80)
  expect(clock['width']).toBe('hug')
  expect(node(doc, 'home.topRight')).toMatchObject({ box: { right: 0, top: 96 }, default: { type: 'use', id: 'home.readings', component: 'player' } })
  expect(doc.theme['tokens']).toMatchObject({ color: { ink: '#FFD9A0' }, type: { display: { size: 120 } } })
  expect(node(doc, 'app1', 'components/shortcuts.json')['props']).toEqual({ place: 'garage.1' })
  expect(doc.manifest['id']).toMatch(/^studio\.my-dashboard-[a-z0-9]+$/)

  // Open the file again: the same picture, and exporting it once more gives the same theme.
  // The example apps move into a renamed place a moment after the change, and before it is saved.
  await expect(page.getByTestId('saved')).toHaveText('Saved')
  const first = await picture(page)
  await page.getByRole('button', { name: 'All projects' }).click()
  await page.getByLabel('Open a theme file, file').setInputFiles({ name: 'mine.odtheme', mimeType: 'application/octet-stream', buffer: readFileSync(path) })
  await expect(page.getByTestId('picture')).toBeVisible()
  await expect.poll(() => picture(page)).toBe(first)
  const again = await exported(page)
  expect(readFileSync(again.path).equals(readFileSync(path))).toBe(true)
})

test('undo, redo and what is kept after a reload', async ({ page }) => {
  await begin(page)
  const start = await picture(page)
  await drag(page, [120, 110], [520, 210])
  const moved = await picture(page)
  expect(moved).not.toBe(start)
  await page.keyboard.press('Control+z')
  expect(await picture(page)).toBe(start)
  await page.keyboard.press('Control+Shift+z')
  expect(await picture(page)).toBe(moved)
  await expect(page.getByTestId('saved')).toHaveText('Saved')
  await page.reload()
  await expect(page.getByTestId('picture')).toBeVisible()
  await expect.poll(() => picture(page)).toBe(moved)
})

test('leaving right after a change disturbs nobody', async ({ page }) => {
  await begin(page)
  await click(page, 120, 110)
  await page.keyboard.press('Delete')
  await page.keyboard.press('Control+z')
  // Both in the same moment: what a change still has to do is waiting when the project closes.
  await page.evaluate(() => {
    document.querySelector<HTMLButtonElement>('button[aria-label^="Redo"]')!.click()
    document.querySelector<HTMLButtonElement>('button[aria-label="All projects"]')!.click()
  })
  await expect(page.getByRole('heading', { name: 'Your projects' })).toBeVisible()
  await page.waitForTimeout(1000)
  await page.getByRole('button', { name: /^My dashboard/ }).click()
  await expect(page.getByTestId('picture')).toBeVisible()
  await expect(page.getByRole('button', { name: /^Undo/ })).toBeEnabled()
})

test('every screen size shows the whole dashboard', async ({ page }) => {
  await begin(page)
  for (const [id, screen] of [['1024x600', 'Wide'], ['1280x720', 'Wide'], ['1280x800', 'Wide'], ['1920x1080', 'Wide'], ['1920x1200', 'Wide'], ['1080x1920', 'Upright'], ['1920x720', 'Ultrawide']] as const) {
    await page.getByLabel('Screen', { exact: true }).selectOption(id)
    await expect(page.getByRole('radiogroup', { name: 'Changes are for' })).toContainText(`Only ${screen}`)
    const size = await page.getByTestId('picture').evaluate((c) => `${(c as HTMLCanvasElement).width}x${(c as HTMLCanvasElement).height}`)
    expect(size).toBe(id)
    const b = (await page.getByTestId('picture').boundingBox())!
    const s = (await page.getByTestId('stage').boundingBox())!
    expect(b.x).toBeGreaterThanOrEqual(s.x)
    expect(b.y + b.height).toBeLessThanOrEqual(s.y + s.height)
  }
  await page.getByRole('button', { name: 'Another screen size' }).click()
  await page.getByLabel('Width in pixels').fill('1600')
  await page.getByLabel('Height in pixels').fill('480')
  await page.getByRole('button', { name: 'Use this size' }).click()
  await expect(page.getByRole('radiogroup', { name: 'Changes are for' })).toContainText('Only Ultrawide')
})

test('dragging from the library fills places and empty room', async ({ page }) => {
  await begin(page, 'Start with an empty page')
  const stage = page.getByTestId('stage')
  const drop = async (card: string, x: number, y: number) => {
    const p = await at(page, x, y)
    const s = (await stage.boundingBox())!
    await page.getByRole('button', { name: card, exact: true }).dragTo(stage, { targetPosition: { x: p.x - s.x, y: p.y - s.y } })
  }
  await drop('Clock and date', 400, 200)
  await drop('Music player', 1200, 400)
  await page.getByRole('tab', { name: 'Elements' }).click()
  await drop('Text', 900, 100)
  await page.getByLabel('Text', { exact: true }).fill('Hello')
  await drop('Place for a module', 1500, 150)
  await page.getByRole('tab', { name: 'Modules' }).click()
  await drop('Speedometer', 1500, 150)
  const { doc } = await exported(page)
  const nodes = [...doc.nodes('pages/home.json').values()].filter((n) => n.parent === 'home.root').map((n) => n.node)
  expect(nodes.map((n) => [n['type'], n['id']])).toEqual([['use', 'clock'], ['use', 'player'], ['text', 'text'], ['slot', 'place']])
  expect(nodes[2]!['text']).toBe('Hello')
  expect(nodes[3]!['default']).toMatchObject({ type: 'use', component: 'speed' })
})

test('the keyboard can do what the mouse can', async ({ page }) => {
  await begin(page)
  await click(page, 120, 110)
  const before = (await page.locator('.outline.selected').boundingBox())!
  for (let i = 0; i < 5; i++) await page.keyboard.press('Shift+ArrowRight')
  const after = (await page.locator('.outline.selected').boundingBox())!
  const { k } = await at(page, 0, 0)
  expect(after.x - before.x).toBeCloseTo(50 * k, 0)
  await page.keyboard.press('Control+z')
  expect((await page.locator('.outline.selected').boundingBox())!.x).toBeCloseTo(before.x, 0)
  await page.keyboard.press('Tab')
  await expect(name(page)).toHaveAttribute('placeholder', 'Status row')
  await page.keyboard.press('Control+d')
  await expect(page.getByTestId('properties').getByText('home.status-2')).toBeVisible()
  await page.keyboard.press('Delete')
  await page.keyboard.press('Control+a')
  await expect(page.getByText('6 selected')).toBeVisible()
  await page.keyboard.press('Control+g')
  await expect(page.getByTestId('properties').getByText('home.group')).toBeVisible()
  await page.keyboard.press('Control+Shift+g')
  await expect(page.getByText('6 selected')).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(page.getByTestId('theme-settings')).toBeVisible()
})

test('layers are listed and moved the way they are seen', async ({ page }) => {
  await begin(page)
  const order = async (file: string) => {
    const { doc } = await exported(page)
    const all = [...doc.nodes(file).values()]
    return all.filter((n) => n.parent === all[0]!.id).map((n) => n.id)
  }
  const item = (text: string) => page.getByRole('treeitem').filter({ hasText: text })
  await page.getByRole('tab', { name: 'Layers' }).click()
  // Over each other: the first in the list is in front, the last one in the file.
  await item('Status row').dragTo(item('Bottom right'), { targetPosition: { x: 120, y: 3 } })
  expect(await order('pages/home.json')).toEqual(['home.topLeft', 'home.topRight', 'home.middle', 'home.bottomLeft', 'home.bottomRight', 'home.status', 'home.warning'])
  await item('Status row').dragTo(item('Top left'), { targetPosition: { x: 120, y: 23 } })
  expect((await order('pages/home.json'))[0]).toBe('home.status')
  // One after the other: the order of the list is the order on the screen.
  await click(page, 120, 110)
  await page.getByRole('button', { name: /Edit the module itself/ }).click()
  const names = () => page.getByRole('treeitem').locator('.layer-name').allTextContents()
  const before = await names()
  expect(before.indexOf('day')).toBeLessThan(before.indexOf('date'))
  await item('date').last().dragTo(item('day'), { targetPosition: { x: 120, y: 3 } })
  const after = await names()
  expect(after.indexOf('date')).toBe(after.indexOf('day') - 1)
  const placed = await order('components/clock.json')
  expect(placed.indexOf('date')).toBe(placed.indexOf('day') - 1)
})

test('copying goes through the clipboard, also to another page', async ({ page, context }) => {
  await context.grantPermissions(['clipboard-read', 'clipboard-write'])
  await begin(page)
  await click(page, 120, 110)
  await page.keyboard.press('Control+c')
  await page.getByRole('button', { name: 'Music', exact: true }).click()
  await page.keyboard.press('Control+v')
  await expect(page.getByTestId('properties').getByText('home.topLeft-2')).toBeVisible()
})

test('data, conditions and actions without writing code', async ({ page }) => {
  await begin(page, 'Start with an empty page')
  await page.getByRole('tab', { name: 'Elements' }).click()
  await page.getByRole('button', { name: 'Text', exact: true }).click()
  await page.getByRole('button', { name: 'Text: choose data' }).click()
  await page.getByLabel('Search data').fill('outside')
  await expect(page.getByRole('button', { name: /Outside temperature.*18/ })).toBeVisible()
  await page.getByRole('button', { name: /Outside temperature/ }).click()
  await page.getByRole('button', { name: 'Visibility' }).click()
  await page.getByRole('button', { name: 'Shown when: choose data' }).click()
  await page.getByLabel('Search data').fill('fuel')
  await page.getByRole('button', { name: /Fuel level/ }).click()
  // At first it is shown if there is a value at all.
  await expect(page.getByLabel('Comparison', { exact: true })).toHaveValue('available')
  await page.getByLabel('Comparison', { exact: true }).selectOption({ label: 'is at most' })
  await page.getByLabel('Compared with').fill('70')
  await page.getByRole('button', { name: 'When pressed' }).click()
  await page.getByRole('button', { name: 'Add an action' }).first().click()
  await page.getByLabel('Page', { exact: true }).selectOption('media')
  await page.getByRole('button', { name: 'Add an action' }).first().click()
  await page.getByLabel(/action 2$/).first().selectOption('command')
  await page.getByLabel('What', { exact: true }).selectOption('vehicle.climate.cooling.set')
  const { doc } = await exported(page)
  expect(node(doc, 'text')).toMatchObject({
    text: "{{ format(vehicle.temperature.outside, 'temperature') }}",
    visibleWhen: 'vehicle.fuel.level <= 0.7',
    on: { tap: [{ do: 'nav.open', page: 'media' }, { do: 'command', key: 'vehicle.climate.cooling.set', value: '{{ !vehicle.climate.cooling }}' }] },
  })
})

test('trying a theme out: pages, pressing, and nothing outside happens', async ({ page }) => {
  await begin(page)
  await page.getByRole('button', { name: 'Try it' }).click()
  const canvas = page.getByTestId('try').locator('canvas')
  await expect(canvas).toHaveAttribute('data-page', 'home')
  const b = (await canvas.boundingBox())!
  const tap = (x: number, y: number) => page.mouse.click(b.x + (x / 1920) * b.width, b.y + (y / 720) * b.height)
  await tap(170, 660)
  await expect(canvas).toHaveAttribute('data-page', 'media')
  await tap(70, 660)
  await expect(canvas).toHaveAttribute('data-page', 'home')
  await tap(1140, 500)
  await expect(page.getByRole('status')).toContainText('home.1')
  await tap(1850, 660)
  await expect(page.getByRole('status')).toContainText('would open')
  await page.keyboard.press('Escape')
  await expect(page.getByTestId('picture')).toBeVisible()
})

test('a swipe leads to the pages the theme names for it', async ({ page }) => {
  await begin(page)
  await page.getByRole('tab', { name: 'Pages' }).click()
  await expect(page.getByRole('button', { name: 'A swipe leads to this page' })).toHaveCount(4)
  await page.getByRole('button', { name: 'Try it' }).click()
  const canvas = page.getByTestId('try').locator('canvas')
  const b = (await canvas.boundingBox())!
  const swipe = async (from: number, to: number) => {
    await page.mouse.move(b.x + from * b.width, b.y + b.height * 0.4)
    await page.mouse.down()
    await page.mouse.move(b.x + to * b.width, b.y + b.height * 0.42, { steps: 8 })
    await page.mouse.up()
  }
  await swipe(0.7, 0.3)
  await expect(canvas).toHaveAttribute('data-page', 'media')
  // The example data has a speed, so the page for the car takes part.
  await swipe(0.7, 0.3)
  await expect(canvas).toHaveAttribute('data-page', 'vehicle')
  await swipe(0.7, 0.3)
  await expect(canvas).toHaveAttribute('data-page', 'climate')
  await swipe(0.7, 0.3)
  await expect(canvas).toHaveAttribute('data-page', 'climate')
  for (let i = 0; i < 3; i++) await swipe(0.3, 0.7)
  await expect(canvas).toHaveAttribute('data-page', 'home')
  await page.keyboard.press('Escape')
  await page.getByRole('button', { name: 'A swipe leads to this page' }).nth(1).click()
  const { doc } = await exported(page)
  expect(doc.theme['pager']).toEqual([
    'home',
    { page: 'vehicle', when: 'available(vehicle.speed) || available(vehicle.fuel.level)' },
    { page: 'climate', when: 'available(vehicle.climate.temperature.driver) || available(vehicle.climate.fan)' },
  ])
})

test('files are added, used and refused with a reason', async ({ page }) => {
  await begin(page, 'Start with an empty page')
  await page.getByRole('tab', { name: 'Assets' }).click()
  const svg = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/></svg>'
  await page.getByLabel('Add icons, file').setInputFiles({ name: 'My dot.svg', mimeType: 'image/svg+xml', buffer: Buffer.from(svg) })
  await expect(page.getByText('My-dot.svg')).toBeVisible()
  await page.getByLabel('Add images, file').setInputFiles({ name: 'fake.png', mimeType: 'image/png', buffer: Buffer.from('not a picture') })
  await expect(page.getByRole('alert')).toContainText('fake.png cannot be added')
  await page.getByLabel('Add licences, file').setInputFiles({ name: 'My font, licence.txt', mimeType: 'text/plain', buffer: Buffer.from('Free for all') })
  await expect(page.getByText('My-font-licence.txt')).toBeVisible()
  await page.getByRole('tab', { name: 'Elements' }).click()
  await page.getByRole('button', { name: 'Icon', exact: true }).click()
  await page.getByTestId('properties').getByRole('button', { name: 'Icon', exact: true }).last().click()
  await page.getByTitle('My-dot.svg').click()
  const { doc } = await exported(page)
  expect(node(doc, 'icon')['icon']).toBe('assets/icons/My-dot.svg')
})

test('a theme the launcher would refuse is not exported without asking', async ({ page }) => {
  await begin(page)
  await click(page, 600, 620)
  await page.keyboard.press('Delete')
  await expect(page.getByText(/problems?$/)).toBeVisible()
  await page.getByRole('button', { name: 'Export' }).click()
  const dialog = page.getByRole('alertdialog')
  await expect(dialog).toContainText('settings cannot be reached')
  await dialog.getByRole('button', { name: 'Show the problems' }).click()
  await expect(page.getByRole('region', { name: 'Problems' })).toBeVisible()
  await page.keyboard.press('Control+z')
  await expect(page.getByText('Everything is in order.')).toBeVisible()
})

test('what is not a theme is turned away, and a device file sets the screen', async ({ page }) => {
  await page.goto('/')
  await page.getByLabel('Open a theme file, file').setInputFiles({ name: 'x.odtheme', mimeType: 'application/octet-stream', buffer: Buffer.from('hello') })
  await expect(page.getByRole('alert')).toContainText('x.odtheme cannot be opened')
  await page.getByText('Start with Minimal Black').click()
  await expect(page.getByTestId('picture')).toBeVisible()
  const device = { format: 1, kind: 'device', name: 'Test unit', screen: { width: 1024, height: 600 }, data: { 'system.time': 'ok' } }
  await page.getByLabel('Open a theme, module or device file, file').setInputFiles({ name: 'device.oddevice', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify(device)) })
  await expect(page.getByLabel('Screen', { exact: true })).toHaveValue('device:Test unit')
  await expect(page.getByRole('radiogroup', { name: 'Changes are for' })).toContainText('Only Wide')
})

test('apps of the own device are chosen here and go along only if wanted', async ({ page }) => {
  await begin(page)
  await page.getByRole('button', { name: 'My apps' }).click()
  await expect(page.getByText('Without it, they are chosen in the car.')).toBeVisible()
  const device = { format: 1, kind: 'device', name: 'Test unit', screen: { width: 1920, height: 720 }, data: {}, apps: [{ label: 'Road Maps', package: 'org.example.maps' }, { label: 'Tunes', package: 'org.example.tunes' }] }
  await page.getByLabel('Open a device file, file').setInputFiles({ name: 'device.oddevice', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify(device)) })
  const before = await picture(page)
  await page.getByLabel('App for Home 1', { exact: true }).selectOption({ label: 'Road Maps' })
  await expect.poll(() => picture(page)).not.toBe(before)
  await page.getByLabel('App for Dock 1', { exact: true }).selectOption({ label: 'Tunes' })

  const save = async (button: string) => {
    const wait = page.waitForEvent('download')
    await page.getByRole('button', { name: 'Export' }).click()
    await page.getByRole('button', { name: button }).click()
    const path = await (await wait).path()
    return { path, doc: importPackage(new Uint8Array(readFileSync(path))).doc! }
  }
  const mine = await save('For my car')
  expect([...chosenApps(mine.doc)]).toEqual([['home.1', device.apps[0]], ['dock.1', device.apps[1]]])
  const shared = await save('For others')
  expect([...shared.doc.files.keys()].filter((p) => p.startsWith('local/'))).toEqual([])
  expect(readFileSync(shared.path).includes('org.example')).toBe(false)
  const to = process.env['STUDIO_EXPORT_TO']
  if (to) writeFileSync(`${to}-apps.odtheme`, readFileSync(mine.path))

  // The device is known again after a reload; taking both choices back leaves nothing to ask about.
  await expect(page.getByTestId('saved')).toHaveText('Saved')
  await page.reload()
  await page.getByRole('button', { name: 'My apps' }).click()
  await expect(page.getByLabel('App for Home 1', { exact: true })).toHaveValue('org.example.maps')
  await expect(page.getByLabel('App for Home 2', { exact: true }).locator('option')).toHaveCount(3)
  await page.getByLabel('App for Home 1', { exact: true }).selectOption('')
  await page.getByLabel('App for Dock 1', { exact: true }).selectOption('')
  expect([...(await exported(page)).doc.files.keys()]).not.toContain('local/apps.json')
})

test('projects are listed, opened and deleted', async ({ page }) => {
  await begin(page)
  await page.getByRole('button', { name: 'About the theme' }).click()
  await page.getByLabel('Name of the theme').fill('Night garage')
  await expect(page.getByTestId('saved')).toHaveText('Saved')
  await page.getByRole('button', { name: 'All projects' }).click()
  await expect(page.getByRole('button', { name: /^Night garage/ })).toBeVisible()
  await page.getByRole('button', { name: 'Delete Night garage' }).click()
  await page.getByRole('button', { name: 'Delete', exact: true }).click()
  await expect(page.getByText('Your projects')).toBeHidden()
})

// Kept for the launcher: the theme of the first test, to be opened on a device. See docs/reports/phase-1.md.
test('a file for the launcher', async ({ page }) => {
  const to = process.env['STUDIO_EXPORT_TO']
  test.skip(!to)
  await begin(page)
  await drag(page, [120, 110], [520, 210])
  await click(page, 1500, 190)
  await page.getByLabel('Module', { exact: true }).selectOption('speed')
  await page.keyboard.press('Escape')
  await page.getByRole('button', { name: 'Colour ink', exact: true }).click()
  await page.getByLabel('Colour as a number').fill('#FFD9A0')
  await page.keyboard.press('Escape')
  const { path } = await exported(page)
  writeFileSync(`${to}.odtheme`, readFileSync(path))
  const png = await picture(page)
  writeFileSync(`${to}.png`, Buffer.from(png.slice(png.indexOf(',') + 1), 'base64'))
})

for (const t of ['Night Flight', 'Classic Dials']) {
  test(`${t} for the launcher`, async ({ page }) => {
    const to = process.env['STUDIO_EXPORT_TO']
    test.skip(!to)
    await begin(page, `Start with ${t}`)
    const file = `${to}-${t.toLowerCase().replace(' ', '-')}`
    writeFileSync(`${file}.odtheme`, readFileSync((await exported(page)).path))
    const wait = page.waitForEvent('download')
    await page.getByRole('button', { name: 'Module files' }).click()
    await page.getByRole('button', { name: 'Save modules as a file' }).click()
    await page.getByRole('dialog', { name: 'Save modules as a file' }).getByRole('button', { name: 'Save', exact: true }).click()
    writeFileSync(`${file}.odmodule`, readFileSync(await (await wait).path()))
  })
}
