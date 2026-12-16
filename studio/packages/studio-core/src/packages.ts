import { PackageFiles, openPackage, type Finding } from 'opendashboard-engine'
import { ThemeDocument, type Content } from './document.ts'
import { isObject } from './json.ts'

export interface Problem {
  /** A hint is about a theme that works but could be easier to use. */
  severity: 'error' | 'warning' | 'degradation' | 'hint'
  code: string
  message: string
  file: string
  /** Counted from 1; 0 if the problem has no place in a file. */
  line: number
  offset: number
  /** The node it is about, where that is known without looking at the text. */
  node?: string
  /** The id of the screen on which it can be seen best. */
  device?: string
}

export function problems(findings: readonly Finding[]): Problem[] {
  return findings.map((f) => ({
    severity: f.severity as Problem['severity'],
    code: f.code,
    message: f.message,
    file: f.file,
    line: Math.max(0, f.line),
    offset: f.offset,
  }))
}

export const signed = (b: Uint8Array): Int8Array<ArrayBuffer> => new Int8Array(b.buffer as ArrayBuffer, b.byteOffset, b.byteLength)
export const unsigned = (b: Int8Array): Uint8Array => new Uint8Array(b.buffer, b.byteOffset, b.byteLength)

/** Reads an `.odtheme` file. The document is null if it is not one. */
export function importPackage(bytes: Uint8Array): { doc: ThemeDocument | null; problems: Problem[] } {
  const r = openPackage(signed(bytes))
  const files = r.files
  if (!files) return { doc: null, problems: problems(r.findings) }
  const doc = ThemeDocument.fromFiles(files.paths().map((p) => [p, unsigned(files.bytes(p) ?? new Int8Array()).slice()] as const))
  if (!doc.json('manifest.json') || !doc.json('theme.json')) {
    return { doc: null, problems: [...problems(r.findings), { severity: 'error', code: 'package.empty', message: 'The file holds no readable theme', file: '', line: 0, offset: -1 }] }
  }
  return { doc, problems: problems(r.findings) }
}

/** Writes the theme as an `.odtheme` file. Documents that were not changed keep the text they were read with. */
export function exportPackage(doc: ThemeDocument): { bytes: Uint8Array; refused: string[] } {
  const files = new PackageFiles()
  const refused: string[] = []
  for (const path of [...doc.files.keys()].sort()) {
    const reason = files.add(path, signed(doc.encoded(path)))
    if (reason) refused.push(`${path}: ${reason}`)
  }
  return { bytes: unsigned(files.pack()), refused }
}

/** Whether a file may be part of a theme; the reason if not. */
export function refusal(path: string, bytes: Uint8Array): string | null {
  return new PackageFiles().add(path, signed(bytes)) ?? null
}

/** The engine's copy of a document's files, brought up to date by what changed since the last time. */
export class EngineFiles {
  readonly files = new PackageFiles()
  private last = new Map<string, Content>()

  /** [encode] can put something else in the place of a document, such as a page with hidden nodes. */
  sync(contents: ReadonlyMap<string, Content>, encode: (path: string, content: Content) => Uint8Array) {
    for (const path of this.last.keys()) if (!contents.has(path)) this.files.remove(path)
    for (const [path, content] of contents) {
      if (this.last.get(path) === content) continue
      const bytes = encode(path, content)
      if (isObject(content)) {
        this.files.putText(path, new TextDecoder().decode(bytes))
      } else {
        this.files.remove(path)
        this.files.add(path, signed(bytes))
      }
    }
    this.last = new Map(contents)
  }
}
