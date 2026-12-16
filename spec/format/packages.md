# Packages

Draft for format version 1. Design: [theme format 3 and 9](../../docs/blueprint/02-theme-format.md). Code: `engine/src/commonMain/kotlin/org/opendashboard/engine/pack/`.

A theme travels as one file that ends in `.odtheme`. It is an ordinary ZIP file. The launcher, the Studio and the command-line tool open and write it with the same code.

## 1. Content

| Path | Content |
|---|---|
| `manifest.json` | Required. See [documents](documents.md) |
| `local/apps.json` | Optional, and not part of the theme: section 6 |
| everything else | What the other documents name, and texts such as licences |

Files are told by their ending: `json`, `svg`, `txt` and `md` are texts in UTF-8, `png`, `jpg` and `jpeg` images, `ttf` and `otf` fonts. Any other kind of file is refused. An image must be what its ending says, judged by its content.

Paths are relative, use `/`, have at most 240 characters, and contain no `.`, `..`, `\` or `:`. Two paths that differ only in capitals are refused, because they would be one file on some systems.

## 2. Opening

A package may come from anywhere, so it is checked before anything in it is used. The first fault ends the reading.

| Limit | Value |
|---|---|
| The package | 32 MB |
| All files unpacked | 96 MB |
| Files | 512 |
| One text file | 2 MB |
| An image | 4,096 pixels in each direction |
| Compression | A file above 1 MB may not unpack to more than 200 times its packed size |

Files are stored or compressed with Deflate. Encrypted packages, packages in several parts and ZIP64 are refused. The check sum of every file must fit.

## 3. Hashes

`files` in the manifest lists the SHA-256 of every other file. If the list is there, it must be complete and every hash must fit; otherwise the package is refused. Without the list the package is accepted, so that a theme zipped by hand works too.

The hashes find damage and careless changes. They do not say who made a theme: whoever changes a file can also change its hash.

## 4. Writing

Equal content gives equal bytes: the manifest first, the other files in the order of their paths, stored without compression, all with the date 1 January 1980. Fonts and images hardly shrink, and a package can be compared by its hash. Everything in the manifest but `files` stays as its author wrote it.

## 5. Installing

The launcher keeps a package as it arrived and never changes it. What the user changes on the device is kept separately ([decision record 0010](../../docs/adr/0010-immutable-themes-and-overlay.md)).

A package with the `id` of an installed theme takes its place, whatever its version. The one that was on the screen until then stays on the disk and is no longer listed. It is what the launcher goes back to if the new one fails, and it is deleted with the next update.

## 6. The personal part

`local/` holds what belongs to the person who made the file and not to the theme ([decision record 0022](../../docs/adr/0022-personal-choices-travel-apart.md)). So far that is one document:

```json
{ "places": { "home.1": { "package": "org.example.maps", "label": "Maps" } } }
```

A place is one the theme names in `app()` or in the `slot` of `app.launch`. A launcher asks before it takes the apps over, offers only those that are installed, and leaves out `local/` when it passes the theme on. The file is covered by the hashes like any other. Entries that cannot be meant are left out with the warning `personal.invalid`, as are those after the 200th.

## 7. Module files

A file that ends in `.odmodule` is the same container and holds modules instead of a theme ([decision record 0026](../../docs/adr/0026-module-files-and-screen-differences.md)). Editors exchange them; the launcher refuses them with `manifest.kind`. Sections 1 to 4 hold for them as well.

| Path | Content |
|---|---|
| `manifest.json` | As for a theme, with `"kind": "module"` and `modules`: the names of the components it offers |
| `theme.json` | `tokens`, `fonts` and `state`, as far as the components need them. No pages, screens or palettes |
| `components/` | The offered modules, and the components they use |
| `assets/` | The icons, images and fonts they use |
| `licenses/` | If fonts are in the file, all licence texts of the theme they come from |

Whoever takes modules in keeps its own tokens, fonts and states where the names are the same. A component or file with a name that is taken by something else gets a new name, and what refers to it is adapted. An action `nav.open` to a page that does not exist becomes `nav.home`.

## 8. Faults

| Code | Meaning |
|---|---|
| `package.notZip` | Not a ZIP file |
| `package.size`, `package.files` | Above a limit of section 2 |
| `package.damaged`, `package.encrypted` | Cannot be unpacked |
| `package.path` | A path that is not allowed, or twice the same |
| `package.content` | A file that is not what its ending says, or of a kind that does not belong in a theme |
| `package.hash` | A file was changed, is missing or is not listed |

## 9. Decided while building

Not in the blueprint; stated above as if settled, listed here for review.

1. Stored, not compressed, when written.
2. Hashes are optional, but complete if they are there.
3. The limits in section 2 that the blueprint does not name: unpacked size, text files, compression.
4. The content of module files (section 7), and that names of the receiving theme win.
5. The same `id` always replaces, also with an older or equal version. Otherwise somebody who tries out a theme again and again would collect copies of it.
