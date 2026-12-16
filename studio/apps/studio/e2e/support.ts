import { readFileSync } from 'node:fs'
import { expect, type Page } from '@playwright/test'
import { importPackage, type JsonObject, type ThemeDocument } from '@opendashboard/studio-core'

/** Nothing may go wrong unseen. */
export async function watch({ page }: { page: Page }) {
  page.on('pageerror', (e) => {
    throw e
  })
  page.on('console', (m) => {
    if (m.type() === 'error') throw new Error(m.text())
  })
}

export async function begin(page: Page, start = 'Start with Minimal Black') {
  // Dashboards show the time: without this, pictures taken before and after a full minute would differ.
  await page.clock.setFixedTime(new Date('2026-12-15T12:30:00'))
  await page.goto('/')
  await page.getByText(start).click()
  await expect(page.getByTestId('picture')).toBeVisible()
}

/** A point of the dashboard, in its own pixels, on the page. */
export async function at(page: Page, x: number, y: number, width = 1920) {
  const b = (await page.getByTestId('picture').boundingBox())!
  const k = b.width / width
  return { x: b.x + x * k, y: b.y + y * k, k }
}

export async function click(page: Page, x: number, y: number) {
  const p = await at(page, x, y)
  await page.mouse.click(p.x, p.y)
}

export async function drag(page: Page, from: readonly [number, number], to: readonly [number, number]) {
  const a = await at(page, ...from)
  const b = await at(page, ...to)
  await page.mouse.move(a.x, a.y)
  await page.mouse.down()
  await page.mouse.move((a.x + b.x) / 2, (a.y + b.y) / 2, { steps: 4 })
  await page.mouse.move(b.x, b.y, { steps: 4 })
  await page.mouse.up()
}

export async function exported(page: Page): Promise<{ doc: ThemeDocument; path: string }> {
  const wait = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Export' }).click()
  const file = await wait
  const path = await file.path()
  const { doc, problems } = importPackage(new Uint8Array(readFileSync(path)))
  expect(problems).toEqual([])
  return { doc: doc!, path }
}

export const node = (doc: ThemeDocument, id: string, file = 'pages/home.json'): JsonObject => doc.nodes(file).get(id)!.node
export const picture = (page: Page) => page.getByTestId('picture').evaluate((c) => (c as HTMLCanvasElement).toDataURL())
export const name = (page: Page) => page.getByTestId('properties').getByLabel('Name', { exact: true })
