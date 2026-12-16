import type { Picture, Sources } from '@opendashboard/painter-canvas'
import { SAMPLE_APPS, HOST_APPS, HOST_COVER, HOST_LETTERS, HOST_PICTURE_SIZE, LETTER_COLORS, type Frame, type ThemeDocument } from '@opendashboard/studio-core'

/** Colours of the drawn app icons. */
const APP_COLORS = ['#2f7d5b', '#8c3b63', '#3a6ea5', '#a5672d', '#5d4b9c', '#33818a', '#6b6f76', '#8a7a2c']

/**
 * Fonts and images of themes, loaded once for each file. Loading takes a moment; [changed] is called when
 * something new can be drawn.
 */
export class Pictures {
  private readonly families = new WeakMap<Uint8Array, string>()
  private readonly images = new WeakMap<Uint8Array, ImageBitmap | null>()
  private readonly host = new Map<number, OffscreenCanvas>()
  private readonly ruler = new OffscreenCanvas(1, 1).getContext('2d')!
  private count = 0
  private pending = 0

  constructor(private readonly changed: () => void) {}

  get isLoading(): boolean {
    return this.pending > 0
  }

  family(bytes: Uint8Array): string {
    let name = this.families.get(bytes)
    if (!name) {
      name = `od-font-${++this.count}`
      this.families.set(bytes, name)
      const face = new FontFace(name, bytes.slice().buffer as ArrayBuffer)
      document.fonts.add(face)
      this.wait(face.load())
    }
    return name
  }

  image(bytes: Uint8Array): ImageBitmap | null {
    const known = this.images.get(bytes)
    if (known !== undefined) return known
    this.images.set(bytes, null)
    this.wait(createImageBitmap(new Blob([bytes.slice()])).then((b) => void this.images.set(bytes, b)))
    return null
  }

  private wait(work: Promise<unknown>) {
    this.pending++
    // A font or image the browser cannot read is reported by the engine; here it is simply not drawn.
    void work.catch(() => undefined).then(() => {
      this.pending--
      this.changed()
    })
  }

  ofHost(id: number): Picture | null {
    const known = this.host.get(id)
    if (known) return known
    const size = HOST_PICTURE_SIZE
    const c = new OffscreenCanvas(size, size)
    const x = c.getContext('2d')!
    if (id === HOST_COVER) {
      const g = x.createLinearGradient(0, 0, size, size)
      g.addColorStop(0, '#27406b')
      g.addColorStop(0.55, '#8d4b6f')
      g.addColorStop(1, '#e3a25a')
      x.fillStyle = g
      x.fillRect(0, 0, size, size)
      x.fillStyle = '#f7ead2'
      x.beginPath()
      x.arc(size * 0.64, size * 0.42, size * 0.15, 0, 7)
      x.fill()
      x.fillStyle = '#16203a'
      x.beginPath()
      x.moveTo(0, size)
      x.lineTo(0, size * 0.72)
      x.lineTo(size * 0.36, size * 0.56)
      x.lineTo(size * 0.7, size * 0.78)
      x.lineTo(size, size * 0.64)
      x.lineTo(size, size)
      x.fill()
    } else {
      const drawn = id >= HOST_LETTERS
      const n = drawn ? (id - HOST_LETTERS) % LETTER_COLORS : id - HOST_APPS
      const letter = drawn ? String.fromCodePoint(Math.floor((id - HOST_LETTERS) / LETTER_COLORS)) : SAMPLE_APPS[n]?.label[0]
      if (!letter) return null
      x.fillStyle = APP_COLORS[n % APP_COLORS.length]!
      x.beginPath()
      x.roundRect(0, 0, size, size, size * 0.23)
      x.fill()
      x.fillStyle = '#fff'
      x.font = `500 ${size * 0.5}px system-ui, sans-serif`
      x.textAlign = 'center'
      x.textBaseline = 'middle'
      x.fillText(letter, size / 2, size * 0.53)
    }
    this.host.set(id, c)
    return c
  }

  /** What the painter needs to draw scenes of [theme]. */
  sources(theme: Frame['theme'], doc: ThemeDocument): Sources {
    const bytes = (path: string | undefined) => {
      const c = path === undefined ? undefined : doc.files.get(path)
      return c instanceof Uint8Array ? c : null
    }
    const fonts = theme.fonts.map((f) => f.src)
    const images = theme.images
    // Asked for now, so that everything is there soon even if it is not on screen yet.
    for (const f of fonts) {
      const b = bytes(f)
      if (b) this.family(b)
    }
    const font = (i: number) => {
      const b = bytes(fonts[i])
      return b ? this.family(b) : 'sans-serif'
    }
    theme.measureForeign((i, character) => {
      this.ruler.font = `100px "${font(i)}"`
      return this.ruler.measureText(String.fromCodePoint(character)).width / 100
    })
    return {
      path: (i) => theme.path(i),
      font,
      ofTheme: (i) => {
        const b = bytes(images[i])
        return b ? this.image(b) : null
      },
      ofHost: (id) => this.ofHost(id),
    }
  }
}
