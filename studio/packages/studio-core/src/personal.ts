import type { ThemeDocument } from './document.ts'
import type { Editor } from './editor.ts'
import { isObject, type JsonObject } from './json.ts'

/**
 * What in a project belongs to its author and not to the theme: the files under `local/`. So far these are the
 * apps for the theme's places. The launcher asks before it takes them over, and whoever exports a theme decides
 * whether they go along. The engine reads the same file (`PersonalPart`).
 */
const FOLDER = 'local/'
const APPS = 'local/apps.json'

export interface App {
  label: string
  package: string
}

/** The apps chosen for places such as `home.1`. */
export function chosenApps(doc: ThemeDocument): ReadonlyMap<string, App> {
  const out = new Map<string, App>()
  const places = doc.json(APPS)?.['places']
  if (!isObject(places)) return out
  for (const [place, v] of Object.entries(places)) {
    if (isObject(v) && typeof v['package'] === 'string') out.set(place, { package: v['package'], label: typeof v['label'] === 'string' ? v['label'] : v['package'] })
  }
  return out
}

/** Puts an app into a place; null leaves the choice to whoever uses the theme. */
export function chooseApp(editor: Editor, place: string, app: App | null) {
  editor.edit(app ? `Choose ${app.label}` : 'Empty a place', (d) => {
    const places = Object.fromEntries([...chosenApps(d.doc)].filter(([p]) => p !== place).map(([p, a]) => [p, { package: a.package, label: a.label }]))
    if (app) places[place] = { package: app.package, label: app.label }
    d.put(APPS, Object.keys(places).length > 0 ? ({ places } as JsonObject) : undefined)
  })
}

/** The theme as it can be given to others. */
export function withoutPersonal(doc: ThemeDocument): ThemeDocument {
  const own = [...doc.files.keys()].filter((p) => p.startsWith(FOLDER))
  return own.length > 0 ? doc.with(new Map(own.map((p) => [p, undefined]))) : doc
}
