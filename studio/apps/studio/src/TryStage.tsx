import type { EngineScene, EngineSession } from 'opendashboard-engine'
import { useEffect, useLayoutEffect, useRef, useState, type PointerEvent } from 'react'
import { fitView } from './Stage.tsx'
import { localNow, studio, useStudio } from './studio.ts'
import { SYSTEM_TARGETS, type Frame } from '@opendashboard/studio-core'
import { CATALOG } from './fields.tsx'

const LONG_PRESS = 550
const SLOP = 12
const REACH = 8

/** Runs a theme the way the launcher does, except that nothing outside the theme happens. */
class TryOut {
  private readonly session: EngineSession
  private scene: EngineScene | null = null
  private pages: string[] = []
  private readonly started = performance.now()
  private pressed: { id: string | null; x: number; y: number; lastX: number; lastY: number; scrolling: boolean; swiping: boolean; speed: number; at: number; timer: number } | null = null
  private loop = 0
  private playing = true

  constructor(
    private readonly canvas: HTMLCanvasElement,
    private readonly frame: Frame,
    private readonly notice: (text: string) => void,
    private readonly shown: (page: string) => void,
  ) {
    this.session = frame.session
    this.show(frame.theme.start, false)
    this.loop = requestAnimationFrame(this.tick)
  }

  stop() {
    cancelAnimationFrame(this.loop)
    clearTimeout(this.pressed?.timer)
  }

  go(page: string) {
    if (page === this.pages.at(-1)) return
    this.show(page, false)
  }

  private show(page: string, backwards: boolean, side = 0) {
    const { settings } = studio.getState()
    if (backwards) this.pages.pop()
    else if (page === this.frame.theme.start) this.pages = [page]
    else this.pages.push(page)
    this.session.setBoolean('nav.canGoBack', this.pages.length > 1)
    const scene = this.session.scene(page, settings.screen, settings.width, settings.height, []) ?? null
    if (!scene) {
      this.notice(`The page “${page}” cannot be shown`)
      return
    }
    this.scene = scene
    scene.update(Number.NaN)
    if (side !== 0) scene.enterFromSide(side)
    else scene.enterPage(backwards)
    this.shown(page)
  }

  private readonly tick = (now: number) => {
    this.loop = requestAnimationFrame(this.tick)
    const { settings } = studio.getState()
    const scene = this.scene
    if (!scene) return
    studio.preview.tick(this.session, settings, (now - this.started) / 1000, localNow())
    if (!this.playing && settings.scenario) this.session.setText('media.state', 'paused')
    if (scene.needsRebuild) {
      const page = this.pages.at(-1)!
      this.scene = this.session.scene(page, settings.screen, settings.width, settings.height, []) ?? scene
    }
    this.scene!.update(now)
    this.draw()
  }

  private draw() {
    const { settings } = studio.getState()
    const scene = this.scene!
    const c = this.canvas
    if (c.width !== settings.width) c.width = settings.width
    if (c.height !== settings.height) c.height = settings.height
    const x = c.getContext('2d')!
    x.setTransform(1, 0, 0, 1, 0, 0)
    x.fillStyle = '#000'
    x.fillRect(0, 0, c.width, c.height)
    x.translate(this.frame.originX, this.frame.originY)
    const painter = studio.painter(this.frame)
    for (let i = 0; i < scene.layerCount; i++) painter.draw(x, scene.layerOps(i), scene.layerSize(i), scene.scale)
  }

  /** Points are in design units. */
  down(x: number, y: number) {
    const id = this.scene?.press(x, y, REACH) ?? null
    const timer = window.setTimeout(() => {
      if (this.pressed?.id) this.act(this.pressed.id, true)
      this.release()
    }, LONG_PRESS)
    this.pressed = { id, x, y, lastX: x, lastY: y, scrolling: false, swiping: false, speed: 0, at: performance.now(), timer }
  }

  move(x: number, y: number) {
    const p = this.pressed
    if (!p || !this.scene) return
    if (!p.scrolling && Math.hypot(x - p.x, y - p.y) > SLOP) {
      p.scrolling = true
      p.id = null
      clearTimeout(p.timer)
      this.scene.release()
      const sideways = Math.abs(x - p.x) > Math.abs(y - p.y)
      p.swiping = sideways && this.scene.canSwipe && !this.scene.scrolls(p.x, p.y, true)
    }
    if (p.swiping) {
      // A short memory, so that stopping before letting go counts as stopping.
      const now = performance.now()
      const passed = Math.max(1, now - p.at)
      p.speed += ((1000 * (x - p.lastX)) / passed - p.speed) * Math.min(1, passed / 40)
      p.at = now
      this.scene.dragPage(x - p.x)
    } else if (p.scrolling) this.scene.scrollBy(p.x, p.y, p.lastX - x, p.lastY - y)
    p.lastX = x
    p.lastY = y
  }

  up() {
    const p = this.pressed
    if (p?.swiping) {
      this.pressed = null
      this.swiped(p.lastX - p.x, performance.now() - p.at > 100 ? 0 : p.speed)
      return
    }
    this.release()
    if (p?.id) this.act(p.id, false)
  }

  /** The pages of a pager lie side by side: back leads from each of them to where one came from. */
  private swiped(by: number, speed: number) {
    const page = this.scene?.endSwipe(by, speed)
    if (!page) return
    const at = this.pages.indexOf(page)
    this.pages = at >= 0 ? this.pages.slice(0, at) : this.pages.slice(0, 1)
    this.show(page, false, by < 0 ? 1 : -1)
  }

  scroll(x: number, y: number, dx: number, dy: number) {
    this.scene?.scrollBy(x, y, dx, dy)
  }

  release() {
    clearTimeout(this.pressed?.timer)
    if (this.pressed?.swiping) this.scene?.endSwipe(0, 0)
    this.pressed = null
    this.scene?.release()
  }

  back() {
    if (this.pages.length > 1) this.show(this.pages.at(-2)!, true)
  }

  private act(id: string, long: boolean) {
    const { settings } = studio.getState()
    for (const a of this.scene?.tap(id, long) ?? []) {
      switch (a.name) {
        case 'nav.open':
          this.go(a.text('page') ?? '')
          break
        case 'nav.home':
          this.go(this.frame.theme.start)
          break
        case 'nav.back':
          this.back()
          break
        case 'app.launch': {
          const what = a.text('package') ?? a.text('slot') ?? a.text('role') ?? ''
          this.notice(a.text('slot') ? `The app in the place “${what}” would open` : `The app “${what}” would open`)
          break
        }
        case 'apps.openDrawer':
          this.notice('The list of all apps would open')
          break
        case 'edit.open':
          this.notice(a.text('app') ? `You would choose the app for “${a.text('app')}”` : 'You would choose the module for this place')
          break
        case 'system.open': {
          const target = a.text('target') ?? 'menu'
          this.notice(`${SYSTEM_TARGETS.find((t) => t.id === target)?.label ?? target} would open`)
          break
        }
        case 'command': {
          const key = (a.text('key') ?? '').replace(/\.set$/, '')
          this.notice(`The car would be asked: ${CATALOG.find((k) => k.key === key)?.label ?? key} → ${a.text('value') ?? ''}`)
          break
        }
        case 'media.playPause':
          this.playing = !this.playing
          break
        case 'media.next':
          this.notice('The next track would play')
          break
        case 'media.previous':
          this.notice('The previous track would play')
          break
        case 'theme.setOption': {
          const [option, choice] = [a.text('option'), a.text('choice')]
          if (!option || !choice) break
          const kept = settings.choices.flatMap((c, i, all) => (i % 2 === 0 && c !== option ? [c, all[i + 1]!] : []))
          studio.setSettings({ choices: [...kept, option, choice] })
          break
        }
        case 'theme.switch': {
          const mode = a.text('mode')
          const palette = a.text('palette')
          if (palette) studio.setSettings({ palette })
          if (mode) studio.setSettings({ night: mode === 'toggle' ? !settings.night : mode === 'night' })
          break
        }
        default:
          this.notice(`${a.name} would be carried out`)
      }
    }
  }
}

export function TryStage() {
  const s = useStudio()
  const host = useRef<HTMLDivElement>(null)
  const canvas = useRef<HTMLCanvasElement>(null)
  const run = useRef<TryOut | null>(null)
  const [area, setArea] = useState({ width: 0, height: 0 })
  const { frame, settings } = s

  useLayoutEffect(() => {
    const h = host.current!
    const look = () => setArea({ width: h.clientWidth, height: h.clientHeight })
    look()
    const o = new ResizeObserver(look)
    o.observe(h)
    return () => o.disconnect()
  }, [])

  const theme = frame?.theme
  const page = useRef<string | null>(null)
  useEffect(() => {
    if (!frame || !canvas.current) return
    const target = studio.editor!.getState().target
    if (page.current === null) frame.session.resetState()
    // Starts where the editor is, and after another choice where it was, with the start page to go back to.
    const from = page.current ?? (target.kind === 'page' ? target.id : frame.theme.start)
    const r = new TryOut(canvas.current, frame, (t) => studio.say(t), (p) => {
      page.current = p
      canvas.current?.setAttribute('data-page', p)
    })
    r.go(from)
    run.current = r
    return () => r.stop()
    // Another size or look builds a new frame and starts again; the theme itself cannot change here.
  }, [theme, settings])

  const v = area.width > 0 ? fitView(area.width, area.height, settings.width, settings.height) : { zoom: 0, x: 0, y: 0 }
  const design = (e: { clientX: number; clientY: number }) => {
    const r = host.current!.getBoundingClientRect()
    const f = frame!
    return { x: ((e.clientX - r.left - v.x) / v.zoom - f.originX) / f.scale, y: ((e.clientY - r.top - v.y) / v.zoom - f.originY) / f.scale }
  }
  const point = (use: (x: number, y: number) => void) => (e: PointerEvent) => {
    if (!frame) return
    const p = design(e)
    use(p.x, p.y)
  }

  return (
    <div ref={host} className="stage trying" data-testid="try">
      <canvas
        ref={canvas}
        style={{ left: v.x, top: v.y, width: settings.width * v.zoom, height: settings.height * v.zoom }}
        onPointerDown={(e) => {
          e.currentTarget.setPointerCapture(e.pointerId)
          point((x, y) => run.current?.down(x, y))(e)
        }}
        onPointerMove={point((x, y) => run.current?.move(x, y))}
        onPointerUp={() => run.current?.up()}
        onPointerCancel={() => run.current?.release()}
        onWheel={(e) => {
          if (!frame) return
          const p = design(e)
          run.current?.scroll(p.x, p.y, e.deltaX / frame.scale, e.deltaY / frame.scale)
        }}
      />
    </div>
  )
}
