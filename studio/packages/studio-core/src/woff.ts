/** Fonts for the web are the same fonts in another package. A theme needs them unpacked, as TrueType or OpenType. */

export type FontPackage = 'woff' | 'woff2' | null

const tag = (b: Uint8Array, at = 0) => String.fromCharCode(...b.subarray(at, at + 4))

export function fontPackage(bytes: Uint8Array): FontPackage {
  const t = tag(bytes)
  return t === 'wOFF' ? 'woff' : t === 'wOF2' ? 'woff2' : null
}

/** No font file has tables of this size; a broken one could claim any. */
const LARGEST = 32 * 1024 * 1024

async function inflate(bytes: Uint8Array): Promise<Uint8Array> {
  const stream = new Blob([bytes.slice()]).stream().pipeThrough(new DecompressionStream('deflate'))
  return new Uint8Array(await new Response(stream).arrayBuffer())
}

/**
 * Unpacks a WOFF file to the TrueType or OpenType font it was made from (W3C, WOFF File Format 1.0). Throws with a
 * sentence for the user if that is not possible. WOFF2 also rearranges the outlines; it is not unpacked here.
 */
export async function unpackWoff(bytes: Uint8Array): Promise<{ bytes: Uint8Array; end: '.ttf' | '.otf' }> {
  const broken = () => new Error('The font file is damaged')
  const v = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  if (bytes.length < 44 || v.getUint32(8) !== bytes.length) throw broken()
  const flavor = v.getUint32(4)
  const count = v.getUint16(12)
  if (count === 0 || 44 + count * 20 > bytes.length) throw broken()
  const tables: { tag: number; sum: number; data: Uint8Array }[] = []
  let total = 0
  for (let i = 0; i < count; i++) {
    const at = 44 + i * 20
    const offset = v.getUint32(at + 4)
    const packed = v.getUint32(at + 8)
    const size = v.getUint32(at + 12)
    total += size
    if (offset + packed > bytes.length || packed > size || total > LARGEST) throw broken()
    const part = bytes.subarray(offset, offset + packed)
    const data = packed === size ? part : await inflate(part).catch(() => Promise.reject(broken()))
    if (data.length !== size) throw broken()
    tables.push({ tag: v.getUint32(at), sum: v.getUint32(at + 16), data })
  }

  // The header of a font names the tables in the order of their names and says where each one starts.
  tables.sort((a, b) => a.tag - b.tag)
  const power = Math.floor(Math.log2(count))
  const out = new Uint8Array(tables.reduce((n, t) => n + ((t.data.length + 3) & ~3), 12 + count * 16))
  const o = new DataView(out.buffer)
  o.setUint32(0, flavor)
  o.setUint16(4, count)
  o.setUint16(6, 16 * 2 ** power)
  o.setUint16(8, power)
  o.setUint16(10, count * 16 - 16 * 2 ** power)
  let at = 12 + count * 16
  tables.forEach((t, i) => {
    const entry = 12 + i * 16
    o.setUint32(entry, t.tag)
    o.setUint32(entry + 4, t.sum)
    o.setUint32(entry + 8, at)
    o.setUint32(entry + 12, t.data.length)
    out.set(t.data, at)
    at += (t.data.length + 3) & ~3
  })
  return { bytes: out, end: tag(out) === 'OTTO' ? '.otf' : '.ttf' }
}
