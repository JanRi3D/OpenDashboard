import { readFileSync } from 'node:fs'
import { expect, test, type Page } from '@playwright/test'
import { getIn, type JsonObject } from '@opendashboard/studio-core'
import { at, begin, click, drag, exported, name, node, picture, watch } from './support.ts'

test.beforeEach(watch)

const only = 'Changes to looks and places apply to Ultrawide screens alone'
const all = 'Changes apply to every kind of screen'

test('a module of one’s own, from nothing to a setting', async ({ page }) => {
  await begin(page, 'Start with an empty page')
  // Two things on the page become one module.
  await page.getByRole('tab', { name: 'Elements' }).click()
  await page.getByRole('button', { name: 'Text', exact: true }).click()
  await page.getByLabel('Text', { exact: true }).fill('Left door')
  await page.getByRole('button', { name: 'Dial with a needle', exact: true }).click()
  await page.keyboard.press('Control+a')
  await page.keyboard.press('Control+Alt+k')
  const save = page.getByRole('dialog', { name: 'Save as a module' })
  await save.getByLabel('Name of the module').fill('Door dial')
  await save.getByLabel('Group').selectOption({ label: 'Car' })
  await save.getByRole('button', { name: 'Save' }).click()
  await expect(page.getByText('“Door dial” is in the list of modules now.')).toBeVisible()
  await page.getByRole('tab', { name: 'Modules' }).click()
  await expect(page.getByRole('button', { name: 'Door dial', exact: true })).toBeVisible()

  // Its text differs from use to use.
  await page.getByRole('button', { name: /Edit the module itself/ }).click()
  await expect(page.getByText('Editing the module “Door dial”')).toBeVisible()
  await page.getByRole('tab', { name: 'Layers' }).click()
  await page.getByRole('treeitem').filter({ hasText: 'Left door' }).click()
  await page.getByRole('button', { name: 'Says: make it a setting of the module' }).click()
  await page.getByLabel('Name of the setting').fill('Caption')
  await page.getByRole('button', { name: 'Make it a setting', exact: true }).click()
  await expect(page.locator('.chip.setting')).toHaveText(/Caption/)
  await page.getByRole('button', { name: 'Back to the dashboard' }).click()

  await page.getByRole('tab', { name: 'Modules' }).click()
  await page.getByRole('button', { name: 'Door dial', exact: true }).click()
  await page.getByLabel('Caption', { exact: true }).fill('Right door')
  await expect(page.getByText('No problems')).toBeVisible()
  const { doc } = await exported(page)
  const module = doc.json('components/door-dial.json')!
  expect(module).toMatchObject({ kind: 'module', name: 'Door dial', category: 'vehicle', params: { caption: { type: 'text', label: 'Caption', default: 'Left door' } } })
  const uses = [...doc.nodes('pages/home.json').values()].filter((n) => n.node['component'] === 'door-dial')
  expect(uses.map((u) => u.node['props'])).toEqual([undefined, { caption: 'Right door' }])

  // And back into its parts.
  await page.getByRole('button', { name: 'Turn into its parts' }).click()
  await page.getByRole('tab', { name: 'Layers' }).click()
  await expect(page.getByRole('treeitem').filter({ hasText: 'Right door' })).toBeVisible()
})

test('modules travel from one theme to another', async ({ page }) => {
  await begin(page, 'Start with Classic Dials')
  const card = page.getByRole('button', { name: 'Clock with hands', exact: true })
  await card.hover()
  const wait = page.waitForEvent('download')
  await page.getByRole('button', { name: 'More about Clock with hands' }).click()
  await page.getByRole('button', { name: 'Save as a file' }).click()
  const file = await wait
  expect(file.suggestedFilename()).toMatch(/\.odmodule$/)
  const buffer = readFileSync(await file.path())

  await page.getByRole('button', { name: 'All projects' }).click()
  await page.getByText('Start with Night Flight').click()
  await expect(page.getByTestId('picture')).toBeVisible()
  await page.getByLabel('Open a theme, module or device file, file').setInputFiles({ name: 'clock.odmodule', mimeType: 'application/octet-stream', buffer })
  const bring = page.getByRole('dialog', { name: 'Which modules do you want?' })
  await bring.getByRole('button', { name: 'Add the module' }).click()
  await expect(page.getByText(/The module was added, with/)).toBeVisible()
  // Into the place in the middle.
  await click(page, 990, 360)
  await page.getByRole('button', { name: 'Clock with hands', exact: true }).click()
  await expect(page.getByText('No problems')).toBeVisible()
  const { doc } = await exported(page)
  expect(getIn(node(doc, 'home.centre'), ['default', 'component'])).toBe('clock')
  expect([...doc.files.keys()].filter((f) => f.startsWith('assets/fonts/'))).toContain('assets/fonts/CarroisGothicSC-Regular.ttf')
})

test('one kind of screen gets a layout of its own', async ({ page }) => {
  await begin(page)
  await page.getByRole('radio', { name: only }).click()
  await drag(page, [1600, 80], [1300, 80])
  await page.getByLabel('Opacity', { exact: true }).fill('0.5')
  await page.getByLabel('Opacity', { exact: true }).blur()
  await expect(page.getByRole('button', { name: /^Different on Ultrawide/ }).first()).toBeVisible()
  const first = await exported(page)
  const id = [...first.doc.nodes('pages/home.json').values()].find((n) => getIn(n.node, ['variants', 'ultrawide', 'opacity']) === 0.5)!.id
  expect(node(first.doc, id)['opacity']).toBeUndefined()

  // The list tells what differs, and takes it back.
  await page.getByRole('button', { name: 'What is different on Ultrawide screens' }).click()
  await page.getByRole('button', { name: /^Make .* the same as on other screens$/ }).click()
  await expect(page.getByText('Nothing. Choose “Only Ultrawide” and change something')).toBeVisible()
  await page.getByText('This page has a layout of its own on Ultrawide screens').click()
  await page.keyboard.press('Escape')
  await page.getByRole('radio', { name: all }).click()
  const { doc } = await exported(page)
  expect(doc.pageFile('home', 'ultrawide')).not.toBe(doc.pageFile('home', 'wide'))

  // All screens side by side; a click goes on working on one of them.
  await page.getByRole('button', { name: 'Compare: this page on every screen' }).click()
  await expect(page.locator('.compare-cell')).toHaveCount(7)
  await page.getByRole('button', { name: 'Work on 1280 × 800' }).click()
  await expect(page.getByLabel('Screen', { exact: true })).toHaveValue('1280x800')
  await expect(page.getByTestId('picture')).toBeVisible()
})

test('rules and formulas with help while typing', async ({ page }) => {
  await begin(page, 'Start with an empty page')
  await page.getByRole('tab', { name: 'Elements' }).click()
  await page.getByRole('button', { name: 'Text', exact: true }).click()
  const text = page.getByLabel('Text', { exact: true })
  await text.fill('{{ vehicle.spe')
  await expect(page.locator('.suggestions').getByRole('option').first()).toContainText('vehicle.speed')
  await text.press('Enter')
  await expect(text).toHaveValue(/vehicle\.speed/)
  await text.fill('{{ format(vehicle.speed, ')
  await expect(page.getByRole('alert')).toContainText('Not used until it is right')
  await text.fill("{{ format(vehicle.speed, 'speed') }} now")
  await expect(page.getByText(/^Now: \d+ now$/)).toBeVisible()
  await text.fill('{{ vehicle.sped }}')
  await expect(page.getByText('Nothing is known by the name “vehicle.sped”')).toBeVisible()
  await text.fill("{{ format(vehicle.speed, 'speed') }}")
  await text.blur()

  await page.locator('.section-title').filter({ hasText: 'Rules' }).click()
  await page.getByRole('button', { name: 'Add a rule' }).click()
  await page.locator('.popover-action').filter({ hasText: 'pressed' }).click()
  await page.getByRole('button', { name: /^Rule 1, colou?r$/i }).click()
  await page.getByRole('button', { name: 'warn', exact: true }).click()
  await page.keyboard.press('Escape')
  await expect(page.getByText('No problems')).toBeVisible()
  const { doc } = await exported(page)
  const n = [...doc.nodes('pages/home.json').values()].find((x) => x.type === 'text')!.node
  expect(n['text']).toBe("{{ format(vehicle.speed, 'speed') }}")
  expect(n['rules']).toEqual([{ if: 'pressed', set: { color: '$color.warn' } }])
})

test('palettes, choices for the user, states and speeds', async ({ page }) => {
  await begin(page)
  const open = (t: string) => page.locator('.section-title').filter({ hasText: t }).first().click()
  await open('Palettes')
  await page.getByLabel('Name of a new palette').fill('Sand')
  await page.getByLabel('Name of a new palette').press('Enter')
  await expect(page.getByLabel('Palette', { exact: true })).toHaveValue('sand')
  await page.getByRole('button', { name: 'Colour ink', exact: true }).click()
  await page.getByLabel('Colour as a number').fill('#FFE0B0')
  await page.keyboard.press('Escape')

  await open('Choices for the user')
  await page.getByLabel('Name of a new choice').fill('Corners')
  await page.getByLabel('Name of a new choice').press('Enter')
  await page.locator('summary').filter({ hasText: 'Corners' }).click()
  await page.getByLabel(/something else to replace/).last().selectOption('radius.card')
  await page.getByLabel(/: radius\.card$/).first().fill('2')
  await page.getByLabel(/: radius\.card$/).first().blur()

  await open('States')
  await page.getByLabel('New state', { exact: true }).fill('More')
  await page.getByLabel('New state', { exact: true }).press('Enter')
  await open('Speeds of movement')
  await page.locator('summary').filter({ hasText: 'quick' }).click()
  await page.getByLabel('Name of quick').fill('snap')
  await page.getByLabel('Name of quick').press('Enter')

  await expect(page.getByText('No problems')).toBeVisible()
  const { doc } = await exported(page)
  expect(getIn(doc.theme, ['palettes', 'sand', 'color', 'ink'])).toBe('#FFE0B0')
  expect(getIn(doc.theme, ['options', 2])).toMatchObject({ id: 'corners', label: 'Corners' })
  expect(JSON.stringify(getIn(doc.theme, ['options', 2]))).toContain('"radius.card":2')
  expect(doc.theme['state']).toMatchObject({ more: { type: 'boolean' } })
  expect(getIn(doc.theme, ['tokens', 'motion', 'quick'])).toBeUndefined()
  expect(JSON.stringify(doc.json('components/dock-button.json'))).toContain('$motion.snap')
})

test('values set by hand show what the theme does with them', async ({ page }) => {
  await begin(page, 'Start with Night Flight')
  await page.getByRole('button', { name: 'Set values by hand' }).click()
  await page.getByLabel('Search for a value to set').fill('Speed')
  await page.locator('.values').getByRole('button', { name: /^Speed/ }).first().click()
  await page.getByLabel('Speed', { exact: true }).fill('120')
  await page.getByLabel('Speed', { exact: true }).blur()
  await page.keyboard.press('Escape')
  // It is read again where the theme shows it.
  await click(page, 990, 360)
  await page.getByRole('button', { name: /Edit the module itself/ }).click()
  await expect(page.getByRole('button', { name: 'Set values by hand' })).toHaveClass(/active/)
  await page.getByRole('button', { name: 'Set values by hand' }).click()
  await page.getByRole('button', { name: 'Speed: as if the car did not say' }).click()
  await page.getByRole('button', { name: 'Speed: back to the invented value' }).click()
  await expect(page.getByRole('button', { name: 'Set values by hand' })).not.toHaveClass(/active/)
})

test('a new page starts with a layout, and things are dragged into containers', async ({ page }) => {
  await begin(page)
  await page.getByRole('tab', { name: 'Pages' }).click()
  await page.getByRole('button', { name: 'New page' }).click()
  await page.getByLabel('Name of the new page').fill('Trip')
  await page.getByRole('radio', { name: /^Empty/ }).click()
  await page.getByRole('button', { name: 'Add the page' }).click()
  await page.getByRole('tab', { name: 'Elements' }).click()
  await page.getByRole('button', { name: 'Container', exact: true }).click()
  await page.keyboard.press('Escape')
  await page.getByRole('button', { name: 'Text', exact: true }).click()
  // The text lies in the middle, on the container. Out of it and back again: it belongs to what it is dropped on.
  await drag(page, [960, 304], [400, 120])
  await drag(page, [400, 120], [900, 250])
  const { doc } = await exported(page)
  const file = doc.pages.find((p) => p.id === 'trip')!.src
  const text = [...doc.nodes(file).values()].find((n) => n.type === 'text')!
  expect(doc.nodes(file).get(text.parent!)!.node['name'] ?? text.parent).toMatch(/container/i)
  // The history goes back to any step.
  await page.getByRole('button', { name: 'History' }).click()
  await page.getByRole('button', { name: 'Before these changes' }).click()
  await page.keyboard.press('Escape')
  await page.getByRole('tab', { name: 'Pages' }).click()
  await expect(page.locator('.left, aside').first()).not.toContainText('Trip')
})

test('hints for the car are found, shown and gone to', async ({ page }) => {
  await begin(page, 'Start with an empty page')
  await page.getByRole('tab', { name: 'Elements' }).click()
  await page.getByRole('button', { name: 'Button', exact: true }).click()
  await page.getByLabel('Height', { exact: true }).fill('20')
  await page.getByLabel('Height', { exact: true }).blur()
  const button = page.locator('.problems-button')
  await expect(button).toContainText(/hints?/, { timeout: 15000 })
  await button.click()
  const list = page.getByRole('region', { name: 'Problems' })
  await expect(list).toContainText('are easy to hit while driving')
  const b = await at(page, 100, 100)
  await page.mouse.click(b.x, b.y)
  await list.getByText(/are easy to hit while driving/).first().click()
  await expect(page.locator('.outline.selected').first()).toBeVisible()
})

test('a font for browsers is unpacked or refused with a way out', async ({ page }) => {
  await begin(page)
  await page.getByRole('tab', { name: 'Assets' }).click()
  const add = page.getByLabel('Add font, file').or(page.getByLabel('Add fonts, file')).first()
  await add.setInputFiles({ name: 'web.woff2', mimeType: 'font/woff2', buffer: Buffer.from('wOF2rest') })
  await expect(page.getByRole('alert')).toContainText('which only browsers read')
})

test('what is set up is not lost by going to the example themes', async ({ page }) => {
  await page.goto('/')
  for (const t of ['Minimal Black', 'Night Flight', 'Classic Dials']) await expect(page.getByText(`Start with ${t}`)).toBeVisible()
  await page.getByText('Start with Classic Dials').click()
  await expect(page.getByTestId('picture')).toBeVisible()
  await expect(page.getByText('No problems')).toBeVisible()
  const { doc } = await exported(page)
  expect((doc.manifest as JsonObject)['name']).toBe('My dashboard')
})

/** The picture in the guide, docs/images/studio.png. The numbers are those of the list below it. */
async function guidePicture(page: Page, path: string) {
  await expect(page.getByText('is in the list of modules now')).toBeHidden({ timeout: 15000 })
  const named = [
    page.getByRole('button', { name: 'Set values by hand' }),
    page.getByRole('button', { name: 'Compare: this page on every screen' }),
    page.locator('.problems-button'),
    page.getByRole('button', { name: 'Text: choose data' }),
    page.getByRole('button', { name: 'Says: make it a setting of the module' }),
  ]
  for (const [i, b] of named.entries()) {
    const r = (await b.boundingBox())!
    await page.evaluate(
      ([n, x, y]) => {
        const badge = document.body.appendChild(document.createElement('b'))
        badge.className = 'guide-badge'
        badge.textContent = String(n)
        badge.style.cssText = `position:fixed;z-index:99;left:${x}px;top:${y}px;width:20px;height:20px;border-radius:10px;background:#ffb020;color:#000;font:700 13px/20px system-ui;text-align:center`
      },
      [i + 1, r.x + r.width / 2 - 10, i < 3 ? r.y + r.height + 1 : r.y - 17] as const,
    )
  }
  await page.mouse.move(700, 800)
  await page.screenshot({ path })
  await page.evaluate(() => document.querySelectorAll('.guide-badge').forEach((b) => b.remove()))
}

test('the first theme of the theme guide, step by step', async ({ page }) => {
  // docs/theme-guide.md, section 1. Whoever changes a name here has to change it there as well.
  await begin(page, 'Start with an empty page')
  const section = (t: string) => page.getByTestId('properties').locator('.section-title').filter({ hasText: t }).first()
  const element = (t: string) => page.getByRole('button', { name: t, exact: true }).first().click()
  const pick = async (field: string) => {
    await page.getByRole('button', { name: `${field}: choose data` }).click()
    await page.getByLabel('Search data').fill('fuel')
    await page.locator('.data-item').filter({ hasText: 'Fuel level' }).first().click()
  }
  await page.getByRole('tab', { name: 'Elements' }).click()
  await element('Container')
  await page.getByLabel('Arrangement', { exact: true }).selectOption({ label: 'In a column' })
  await page.getByLabel('Gap', { exact: true }).fill('16')
  await element('Text')
  await page.getByLabel('Text', { exact: true }).fill('Fuel')
  await element('Text')
  await pick('Text')
  await page.getByLabel('Text', { exact: true }).press('End')
  await page.getByLabel('Text', { exact: true }).press('Control+End')
  await page.keyboard.type(' %')
  await expect(page.getByText(/^Now: \d+ %$/)).toBeVisible()
  await page.getByLabel('Text style', { exact: true }).selectOption({ label: 'headline' })
  await element('Level')
  await pick('Value')

  await section('Rules').click()
  await page.getByRole('button', { name: 'Add a rule' }).click()
  await page.locator('.popover-action').filter({ hasText: 'Fuel below 12 %' }).click()
  await page.getByRole('button', { name: 'Rule 1, filled part' }).click()
  await page.getByRole('button', { name: 'crit', exact: true }).click()
  const before = await picture(page)
  await page.getByRole('button', { name: 'Set values by hand' }).click()
  await page.locator('.popover .data-item').filter({ hasText: 'Fuel level' }).click()
  await page.getByLabel('Fuel level', { exact: true }).fill('8')
  await page.getByLabel('Fuel level', { exact: true }).blur()
  expect(await picture(page)).not.toBe(before)
  await page.getByRole('button', { name: 'Fuel level: back to the invented value' }).click()
  await page.keyboard.press('Escape')

  await page.getByLabel('Data in the preview').selectOption({ label: 'No data' })
  await section('Visibility').click()
  await page.getByRole('button', { name: 'Shown when: choose data' }).click()
  await page.getByLabel('Search data').fill('fuel')
  const unknown = await picture(page)
  await page.locator('.data-item').filter({ hasText: 'Fuel level' }).first().click()
  await expect(page.getByLabel('Comparison', { exact: true }).first()).toHaveValue('available')
  await expect.poll(() => picture(page)).not.toBe(unknown)
  await page.getByLabel('Data in the preview').selectOption('city')

  // On the card, beside what it holds.
  await page.keyboard.press('Escape')
  await page.keyboard.press('Escape')
  await click(page, 1130, 405)
  await expect(name(page)).toHaveAttribute('placeholder', 'container')
  await page.keyboard.press('Control+Alt+k')
  const save = page.getByRole('dialog', { name: 'Save as a module' })
  await save.getByLabel('Name of the module').fill('Fuel card')
  await save.getByLabel('Group').selectOption({ label: 'Car' })
  await save.getByRole('button', { name: 'Save' }).click()
  await page.getByRole('button', { name: /Edit the module itself/ }).click()
  const word = await at(page, 815, 290)
  await page.mouse.dblclick(word.x, word.y)
  await page.mouse.click(word.x, word.y)
  await expect(name(page)).toHaveAttribute('placeholder', 'Fuel')
  if (process.env['STUDIO_GUIDE_PICTURE']) await guidePicture(page, process.env['STUDIO_GUIDE_PICTURE'])
  await page.getByRole('button', { name: 'Says: make it a setting of the module' }).click()
  await page.getByLabel('Name of the setting').fill('Caption')
  await page.getByRole('button', { name: 'Make it a setting', exact: true }).click()
  await page.getByRole('button', { name: 'Back to the dashboard' }).click()
  await expect(page.getByLabel('Caption', { exact: true })).toHaveValue('Fuel')

  await page.keyboard.press('Delete')
  await page.getByRole('tab', { name: 'Elements' }).click()
  const stage = page.locator('.stage')
  const left = await at(page, 400, 300)
  const s = (await stage.boundingBox())!
  await page.getByRole('button', { name: 'Place for a module', exact: true }).dragTo(stage, { targetPosition: { x: left.x - s.x, y: left.y - s.y } })
  await page.getByLabel('Module', { exact: true }).selectOption({ label: 'Fuel card' })
  await page.getByRole('button', { name: 'Compare: this page on every screen' }).click()
  await expect(page.locator('.compare-cell')).toHaveCount(7)
  await page.getByRole('button', { name: 'Back to editing' }).click()
  await expect(page.getByText('No problems')).toBeVisible()
  const { doc } = await exported(page)
  expect(doc.json('components/fuel-card.json')).toMatchObject({ kind: 'module', category: 'vehicle', params: { caption: { type: 'text' } } })
  const place = [...doc.nodes('pages/home.json').values()].find((n) => n.type === 'slot')!
  expect(getIn(place.node, ['default', 'component'])).toBe('fuel-card')
})

test('a module compares data with its own settings', async ({ page }) => {
  await begin(page, 'Start with an empty page')
  await page.getByRole('button', { name: 'New module' }).first().click()
  const dialog = page.getByRole('dialog').first()
  await dialog.getByLabel('Name of the module').fill('Engine')
  await dialog.getByRole('button').last().click()
  // Nothing is in it yet, but its size can be seen.
  await expect(page.locator('.outline.whole')).toBeVisible()
  await page.getByLabel('Name of a new setting').fill('Too fast from')
  await page.getByLabel('Kind of the new setting').selectOption({ label: 'Number' })
  await page.getByRole('button', { name: 'Add', exact: true }).first().click()

  // Turns per minute are brought to the range of a level; one can type into the search at once.
  await page.getByRole('tab', { name: 'Elements' }).click()
  await page.getByRole('button', { name: 'Level', exact: true }).click()
  await page.getByRole('button', { name: 'Value: choose data' }).click()
  await page.keyboard.type('engine speed')
  await page.locator('.data-item').first().click()
  await expect(page.getByLabel('Value, formula', { exact: true })).toHaveValue('mapRange(vehicle.rpm, 0, 7000, 0, 1)')

  // A rule of one's own, compared with the setting.
  await page.locator('.section-title').filter({ hasText: 'Rules' }).click()
  await page.getByRole('button', { name: 'Add a rule' }).click()
  await page.locator('.popover-action').filter({ hasText: 'Something else' }).click()
  await page.keyboard.type('engine speed')
  await page.locator('.data-item').first().click()
  const rule = page.locator('.rule').last()
  await rule.getByLabel('Comparison', { exact: true }).selectOption({ label: 'is at least' })
  await rule.getByRole('button', { name: /compare with a setting$/ }).click()
  await page.locator('.popover-action').filter({ hasText: 'Too fast from' }).click()
  await expect(rule.locator('.chip.setting')).toHaveText('Too fast from')

  // A text that shows the setting tells what it gives.
  await page.getByRole('button', { name: 'Text', exact: true }).click()
  await page.getByLabel('Text', { exact: true }).fill('From {{ props.too_fast_from }}')
  await expect(page.getByText(/^Now: From 1$/)).toBeVisible()
  await expect(page.getByText('No problems')).toBeVisible()
  const { doc } = await exported(page)
  const level = [...doc.nodes('components/engine.json').values()].find((n) => n.type === 'progress')!.node
  expect(getIn(level, ['rules', 0, 'if'])).toBe('vehicle.rpm >= props.too_fast_from')
})

test('what is dropped holds on to the nearest edges, and hints lead to the screen they are about', async ({ page }) => {
  await begin(page, 'Start with an empty page')
  const stage = page.locator('.stage')
  const drop = async (card: string, x: number, y: number) => {
    const p = await at(page, x, y)
    const s = (await stage.boundingBox())!
    await page.getByRole('button', { name: card, exact: true }).dragTo(stage, { targetPosition: { x: p.x - s.x, y: p.y - s.y } })
  }
  await page.getByRole('tab', { name: 'Elements' }).click()
  await drop('Place for a module', 1500, 130)
  await expect(page.getByTestId('properties').getByRole('radio', { name: 'Right edge', exact: true })).toHaveAttribute('aria-checked', 'true')

  // A container that only fits on the widest screens.
  await page.keyboard.press('Escape')
  await page.getByRole('button', { name: 'Container', exact: true }).click()
  await page.getByLabel('Width', { exact: true }).fill('1500')
  await page.getByLabel('Width', { exact: true }).blur()
  await page.getByRole('button', { name: 'Text', exact: true }).click()
  await page.getByRole('button', { name: /hints?$/ }).click({ timeout: 15000 })
  const list = page.getByRole('region', { name: 'Problems' })
  const hint = list.getByRole('button', { name: /edge of the screen|beyond/ })
  await expect(hint).toHaveCount(1)
  await hint.click()
  await expect(page.getByLabel('Screen', { exact: true })).not.toHaveValue('1920x720')
  await expect(name(page)).toHaveAttribute('placeholder', 'container')
})

test('several uses of a module are set at once, and the way back leads to them', async ({ page }) => {
  await begin(page, 'Start with an empty page')
  const add = page.getByRole('button', { name: 'Reading', exact: true })
  await add.click()
  await add.click()
  await page.getByRole('button', { name: /Edit the module itself/ }).click()
  await page.getByRole('button', { name: 'Back to the dashboard' }).click()
  await expect(page.getByTestId('properties').getByLabel('Module', { exact: true })).toBeVisible()
  await page.keyboard.press('Control+a')
  await expect(page.getByText('Reading, 2 times')).toBeVisible()
})
