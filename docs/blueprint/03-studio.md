# 03 — OpenDashboard Studio

Status: **agreed on 15 December 2026.** Terms are defined at the top of [01-architecture.md](01-architecture.md).

## 1. What the Studio is

A web application in which anyone can design a dashboard by dragging, resizing and styling, without writing code. It opens and saves `.odtheme` packages. It feels like a design tool on the canvas and like a website builder in the way modules are dropped in and configured.

It is a static web app: HTML, JavaScript and assets, no server. Projects live in the browser's local storage and leave it as files. That keeps hosting free, lets the Studio work offline, and allows the launcher to serve a copy of it later (see [architecture 6.2](01-architecture.md#62-later-live-link)).

## 2. Structure

```mermaid
flowchart LR
  subgraph SHELL["React shell"]
    LIB["Left: modules, components, layers, pages, assets, templates"]
    TOP["Top: undo/redo, save, import, export, preview, resolution, theme settings"]
    PROPS["Right: properties, bindings, actions, conditions"]
    CANVAS["Centre: canvas host"]
  end
  subgraph CORE["studio-core — plain TypeScript"]
    DOC["Document store: the theme as edited"]
    CMD["Commands and history"]
    SEL["Selection, snapping, guides, transforms"]
    SIMUI["Simulation control: scenarios, manual values"]
    IO["Package import/export, autosave"]
  end
  subgraph RENDER["Rendering"]
    ENG["Engine (from Kotlin, as npm package)"]
    PAINT["Canvas 2D painter"]
    OVER["Editing overlay: handles, guides, rulers"]
  end
  SHELL --> CMD
  CMD --> DOC
  DOC --> ENG
  SIMUI --> ENG
  ENG -->|"display list, hit test, diagnostics"| PAINT
  SEL --> OVER
  PAINT --> CANVAS
  OVER --> CANVAS
  IO <--> DOC
```

| Part | Responsibility | Depends on |
|---|---|---|
| **React shell** | Panels, toolbar, dialogs, keyboard shortcuts. Shows state, sends commands. | `studio-core` |
| **studio-core** | The document being edited, every editing operation as a command, undo and redo, selection, snapping maths, simulation control, import and export, autosave. No React, no DOM beyond storage and files. Fully unit-testable. | Engine |
| **Engine** | The same library the launcher uses. Validates the document, computes layout, returns the display list, answers "which node is at this point", evaluates expressions for the binding inspector. | Nothing |
| **Canvas 2D painter** | Draws the display list. Deliberately dumb. | Display list format |
| **Editing overlay** | Selection outlines, resize handles, alignment guides, rulers, distance labels. Drawn above the preview, never part of the theme. | Selection state |

The important rule: **the Studio never interprets a theme on its own.** What the canvas shows is the engine's display list, the same one the launcher would draw. If the Studio had its own idea of how a row lays out its children, the two would drift apart.

## 3. The editing model

### 3.1 Document and commands

The document is the theme's set of JSON documents held in memory as an immutable tree. Every change is a **command** with a name and its inverse: move node, resize node, set property, insert module, reorder layer, rename, group, change token, add page. The history is a list of commands.

- Undo and redo replay the list.
- Dragging produces one command on release, not one per mouse move.
- Autosave writes the document and recent history to IndexedDB a moment after each command.
- Later features come almost free from this model: a visible history panel, and collaborative editing if it is ever wanted.

Node ids are created once and never regenerated, because theme updates and users' on-device changes are matched by id.

### 3.2 Canvas interactions

| Feature | How it works |
|---|---|
| Select, multi-select | Click asks the engine's hit test; a rubber band selects by box intersection. Double-click enters a group or component. |
| Move, resize | Handles in the overlay. The result is written back as the node's `box`, keeping its constraint style: a node pinned to the right stays pinned to the right. |
| Constraints | Shown as pins on the selected node; changing them rewrites the `box` without moving the node. |
| Alignment guides and snapping | To parent edges and centre, sibling edges and centres, equal gaps, the grid and the page padding. Holding a modifier disables snapping. |
| Zoom and pan | Transform on the canvas host. The preview is rendered at device resolution and scaled, so one device pixel stays one device pixel in the 100 % view. |
| Rows, columns, grids | Dragging inside an arranged container reorders; an insertion line shows the target position. |
| Copy, paste, duplicate | New ids on paste; works across pages and across projects through the clipboard as text. |
| Grouping, locking, hiding | Group wraps nodes in a `frame`. Lock and hide are editor flags on the node. |
| Replace module | Keeps the node's id, box and slot membership and swaps the component reference, mapping parameters with the same name. |

### 3.3 Panels

**Left**

| Tab | Content |
|---|---|
| Modules | The built-in library and imported module packs, by category, with previews. Drag onto the canvas or into a slot. |
| Components | Basic building blocks: text, image, shape, icon, progress bar, gauge, button, container, repeat, slot. |
| Layers | The node tree of the current page and shell: reorder, rename, lock, hide. |
| Pages | Add, duplicate, reorder, set the start page. |
| Assets | Images, icons, fonts with usage counts and file sizes. |
| Templates | Starter themes and page layouts. |

**Right**, depending on the selection

| Section | Content |
|---|---|
| Module parameters | Fields generated from the module's `params`. |
| Position and size | Box values, constraints, minimum and maximum size, per screen class. |
| Appearance | Fill, border, radius, shadow, opacity. Colour fields offer tokens first. |
| Typography | Text style token or custom font, weight, size, tracking, digits, alignment, overflow. |
| Data | For each bindable property: a constant, or a binding. The data-key picker shows the catalog with type, unit, an example value and whether the loaded device snapshot offers the key. A formula field with completion is available for expressions. |
| Actions | Tap and long press, chosen from the action catalog with their parameters. |
| Visibility and rules | Conditions built from dropdowns ("fuel level" "is at most" "12 %") with a switch to formula view. |
| Motion | Transitions, enter and exit animations from motion tokens. |

With nothing selected the right side shows **theme settings**: tokens, palettes, day and night mapping, options, fonts, screen classes, metadata.

**Top toolbar:** undo, redo, save state, import, export, preview mode, device and resolution, day/night, palette, simulation scenario, problems count.

### 3.4 Preview and simulation

| Feature | Behaviour |
|---|---|
| Device selector | Presets for 1024 × 600, 1280 × 720, 1280 × 800, 1920 × 720, 1920 × 1080, 1920 × 1200, a portrait size and custom sizes with a physical diagonal. A loaded device snapshot adds the real device. |
| Compare resolutions | A board view shows the current page at every preset at once, to check constraints and screen-class variants. |
| Interactive preview | Editing tools switch off; taps trigger actions, navigation works, state variables change. App launches and vehicle commands are shown as a notice instead of being executed. |
| Simulated data | Scenarios from the engine's simulator, for example "Driving", "Parked", "Door open", "Low fuel", "No vehicle data", "Music playing", "Nothing playing". The same scenarios the reference design uses as its scene switch. Individual keys can be overridden by hand, including their status, to see how the design handles "unavailable". |
| Day and night, palette, options | Switchable in the toolbar. |
| Problems panel | The engine's validation results plus Studio checks: touch targets below the size threshold, text below the legibility threshold, low contrast, nodes outside the viewport at some resolution, missing screen-class coverage, unused assets, package size. Each entry selects the offending node. |

### 3.5 Designing modules visually

A designer builds a module from basic components on the canvas, exactly like page content. "Save as module" then asks which properties should become parameters and what they are called. The result is a component document with a `params` block (see the [example](02-theme-format.md#82-example-module-definition)) that appears in the module library and can be exported as a module pack.

Editing a module's definition updates all its instances. Per-instance changes are limited to parameters and box in the first Studio versions; free overrides of inner nodes, as in mature design tools, are a later feature because they complicate updates considerably.

## 4. Keeping browser and car consistent

This is the central technical promise, so it gets several independent safeguards.

| Safeguard | What it guarantees |
|---|---|
| One engine | Layout, text fitting, expression results, visibility, animation timing and the display list are computed by the same code on both sides. Given the same theme, viewport and data, the display lists are **identical**, not similar. This is checked by comparing hashes. |
| Engine-owned text layout | Glyph positions come from the font file, not from the platform. Line breaks and ellipsis cannot differ. |
| Bundled fonts only | No dependency on fonts installed on either machine. |
| A drawing vocabulary both sides share | The display list only contains operations that Android's Canvas and the browser's Canvas 2D both implement with the same meaning: fills, strokes, rounded rectangles, arcs, paths, gradients, images, clips, opacity, affine transforms, positioned glyphs. Blur is pre-rendered by the same algorithm in the engine instead of being left to each platform. |
| Colour | All colours are sRGB, no wide-gamut values in version 1. |
| Conformance fixtures | A growing set of small themes with data snapshots. Continuous integration renders each with both painters and compares the images within a tolerance. A change that makes the painters disagree fails the build. |
| Device screenshot in the Studio | With the live link, the Studio fetches the real frame from the head unit and overlays it on its own rendering with a difference view. |

What still differs, and cannot be made equal without shipping the same graphics library on both sides:

- **Anti-aliasing** of edges and curves: differences of a fraction of a pixel in edge colour.
- **Glyph rasterisation:** hinting and smoothing differ between Android versions and browsers. Thin fonts at small sizes show it most. Positions are equal, pixels inside the glyphs are not.
- **Display hardware:** panel colour, gamma and brightness of a head unit are not those of a laptop. The Studio cannot fix that; a simple brightness and gamma preview setting can approximate it.
- **Gradient banding** on panels with reduced colour depth.

So "matches" is defined for acceptance tests as: identical display lists, and screenshots that agree within a pixel tolerance that excludes anti-aliasing and glyph-interior differences, with no element displaced by more than one device pixel. The tolerance value is calibrated in Phase 0.

If Canvas 2D proves too different from Android in practice, the painter can be replaced by one based on Skia compiled to WebAssembly without changing anything else. That is the reason the painter is kept so small.

## 5. Scope by release

A Figma-like editor is the kind of software that looks finished at 20 % of the work. The scope is therefore cut deliberately.

| Capability | MVP | Later |
|---|---|---|
| Open, edit, export a theme package | ✓ | |
| Canvas: select, move, resize, constraints, snapping, zoom, pan | ✓ | Rotation handles, distribute tools |
| Multi-select, copy and paste, duplicate, group, lock, hide | ✓ | |
| Layers and pages | ✓ | |
| Properties: box, appearance, typography | ✓ | |
| Tokens and palettes editing | Colours and text styles | Full token management, palette generator |
| Module library: insert, replace, configure | ✓ | Module packs import |
| Bindings and actions through pickers | ✓ | Formula editor with completion |
| Visibility conditions | Simple builder | Rules editor |
| Resolution presets and device snapshot | ✓ | Compare board |
| Screen-class variants | Per-node box overrides | Full variant workflow |
| Simulated data scenarios | ✓ | Per-key manual control, recorded drives |
| Interactive preview | Navigation and state | Animation scrubbing |
| Undo, redo, autosave | ✓ | History panel |
| Asset import: images, SVG icons, TTF/OTF fonts | ✓ | Font conversion from web formats, variable font instancing |
| Save as module, parameters | | ✓ |
| Motion editing | Choose from motion tokens | Timeline |
| Problems panel | Engine validation | Touch size, contrast, coverage checks |
| Templates | The default theme as a starting point | Gallery |
| Live link to a head unit | | ✓ |
| Translations of the Studio interface | English | More languages |

## 6. Technology notes

- **TypeScript** in strict mode for everything.
- **React** for the shell, with a small state library that exposes `studio-core`'s store to components. No global framework lock-in inside `studio-core`.
- **Canvas 2D** for the preview; the overlay is a second canvas or SVG layer above it.
- **IndexedDB** for projects and assets. The File System Access API is not required, because it is unavailable when the Studio is served by the head unit over plain HTTP; when present it can be used as a convenience.
- **Zip in the browser** through a small library; packages are assembled and hashed client-side.
- **SVG import** converts icons to the restricted subset the format allows (paths, basic shapes, fills, strokes) and reports what it dropped.
- **Vite** for building, **Vitest** for unit tests, **Playwright** for end-to-end tests including the acceptance workflow.
- **Browser support:** current Chrome, Edge, Firefox and Safari on desktop. The Studio is a desktop tool; tablets are a later consideration.
- **Accessibility:** panels and dialogs keyboard-operable; canvas operations have keyboard equivalents (arrow keys nudge, tab cycles nodes).
