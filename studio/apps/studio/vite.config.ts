import { mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { join, relative, sep } from 'node:path'
import { fileURLToPath } from 'node:url'
import react from '@vitejs/plugin-react'
import { PackageFiles } from 'opendashboard-engine'
import { defineConfig, type Plugin } from 'vite'

const here = fileURLToPath(new URL('.', import.meta.url))
const themes = join(here, '../../../themes')

/** Packs the themes of the repository, so that the Studio can offer them as starting points. */
function templates(): Plugin {
  return {
    name: 'opendashboard-templates',
    buildStart() {
      const out = join(here, 'public/templates')
      mkdirSync(out, { recursive: true })
      for (const name of readdirSync(themes)) {
        const files = new PackageFiles()
        for (const f of readdirSync(join(themes, name), { recursive: true, withFileTypes: true })) {
          if (!f.isFile()) continue
          const path = join(f.parentPath, f.name)
          const reason = files.add(relative(join(themes, name), path).split(sep).join('/'), new Int8Array(readFileSync(path)))
          if (reason) throw new Error(reason)
        }
        writeFileSync(join(out, `${name}.odtheme`), new Uint8Array(files.pack().buffer))
      }
    },
  }
}

export default defineConfig({
  // Relative addresses: the Studio runs from any folder of any web server.
  base: './',
  plugins: [templates(), react()],
  // The licences of the libraries in the bundle ask to be passed on with it.
  build: { target: 'es2023', chunkSizeWarningLimit: 1500, license: { fileName: 'licences.md' } },
  server: { port: 5174, strictPort: true, fs: { allow: [join(here, '../../..')] } },
  preview: { port: 5175, strictPort: true },
})
