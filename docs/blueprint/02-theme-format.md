# 02 — Theme engine and theme format

Status: **agreed on 15 December 2026.** The property names below are a first draft to make the design concrete. The exact vocabulary is fixed in Phase 1 together with the JSON Schema. Terms are defined at the top of [01-architecture.md](01-architecture.md).

## 1. Goals and limits

A theme must be able to describe a complete, original interface: a minimalist black dashboard, a futuristic one, a classic analog one. All run on the same launcher without code changes.

A theme is **data**. It cannot contain scripts, native code, network addresses to call, or Android intents. This is what makes themes safe to download, previewable in a browser and maintainable for years.

What that rules out, deliberately: custom physics, 3D scenes, shaders, video backgrounds, and logic beyond expressions and state variables. A designer who needs one of these needs a new primitive in the engine, which is an engine feature request, not a theme trick.

## 2. Engine pipeline

The engine is the shared Kotlin Multiplatform library. The same stages run in the Studio and in the launcher.

| Stage | Input | Output | Notes |
|---|---|---|---|
| 1. Open | `.odtheme` bytes | File table | Container safety checks happen before anything is parsed (section 9.2). |
| 2. Parse | JSON documents | Typed model with source positions | Positions let the Studio and the import dialog point at the exact place of a problem. |
| 3. Migrate | Model in any older format version | Model in the current version | Pure functions, one per version step. |
| 4. Validate | Model | Diagnostics: errors, warnings, degradations | Schema, references, expression types, limits, reachability of system functions. |
| 5. Compile | Model + device description | Compiled scene | Chooses the screen class, expands components, parses expressions, builds the index "data key → nodes that depend on it". Colours stay symbolic so a palette switch needs no recompilation. |
| 6. Layout | Compiled scene + viewport | Boxes for every node | Includes text layout. |
| 7. Emit | Boxes + current data and state | Display list split into layers, hit regions | |
| 8. Run | Changes in data, state, time | Dirty layers with new display list slices | Incremental: only dependent expressions are re-evaluated. |

The compiled scene is an internal cache. It is never exchanged between devices and can be deleted and rebuilt at any time.

## 3. Package layout

A theme is a ZIP file with the extension `.odtheme`. A module pack uses the same container with the extension `.odmodule` and `"kind": "module"` in its manifest.

```
MinimalBlack.odtheme
├── manifest.json            identity, versions, requirements, file hashes
├── theme.json               tokens, palettes, options, fonts, screen classes, state, page list
├── shell.json               persistent layout around the pages (navigation)
├── pages/
│   ├── home.json
│   ├── apps.json
│   └── climate.json
├── components/              reusable components and modules
│   ├── dock.json
│   ├── reading.json
│   └── shortcut.json
├── assets/
│   ├── fonts/               .ttf / .otf, one file per weight
│   ├── icons/               .svg (restricted subset)
│   └── images/              .png / .jpg
├── strings/                 optional translations: en.json, de.json …
├── previews/                screenshots for theme lists and galleries
├── licenses/                licence texts for fonts and artwork
└── local/                   optional personal assignments; stripped when sharing
```

Several small JSON files instead of one large one keep changes readable in version control and let the launcher load one page at a time.

## 4. Documents

### 4.1 `manifest.json`

| Field | Meaning |
|---|---|
| `format` | Major version of the theme format (integer). |
| `kind` | `theme` or `module`. |
| `id` | Stable, globally unique identifier in reverse-domain style. Never changes between versions. |
| `name`, `description`, `authors`, `license`, `homepage` | Shown in theme lists. |
| `version` | Semantic version of this theme. |
| `engine` | Lowest engine feature level needed, for example `">=1.2"`. |
| `requires` | Engine capabilities the theme cannot work without. Missing one means the theme is refused. |
| `uses.data` | Data key groups the theme reads. Missing ones degrade, they do not block. |
| `uses.actions` | Action classes the theme triggers. Shown to the user on import. |
| `screens` | Screen classes the theme was designed for. |
| `previews` | Paths to preview images. |
| `files` | SHA-256 hash of every file in the package. |

### 4.2 `theme.json`

| Section | Content |
|---|---|
| `tokens` | Named design values in groups: `color`, `type` (text styles), `size`, `space`, `radius`, `stroke`, `shadow`, `motion`. Referenced as `$group.name`. |
| `palettes` | Named sets of colour overrides, each marked `dark` or `light`. The reference design's Black, Graphite, Midnight, Dusk, Paper and High contrast are six palettes of one theme. |
| `modes` | Which palette is used by day and by night. The launcher switches by time, by a headlight signal if a provider offers one, or manually. |
| `options` | Choices offered to the user in the theme screen, each a set of token overrides. The reference design's accent picker is one option with four choices. |
| `fonts` | Font files with family and weight. |
| `screens` | Screen classes with their reference size and matching condition (section 6.3). |
| `state` | UI state variables with type and default (tab selection, open panels). |
| `shell`, `pages`, `start` | The shell document, the page list and the first page. |

### 4.3 Pages, shell and nodes

A page and the shell are trees of nodes. The shell contains one `pageHost` node; pages appear inside it. A bottom bar, a side rail, a top bar or no navigation at all are all just shell layouts.

Properties every node has:

| Property | Meaning |
|---|---|
| `id` | Stable identifier, unique in the theme. User edits and theme updates are matched by id, so the Studio never regenerates ids. |
| `name` | Label for the layers panel. |
| `type` | Node type (section 5). |
| `box` | Position and size (section 6.1). |
| `opacity`, `rotate`, `scale`, `translate`, `pivot` | Visual transform. Does not affect layout. |
| `visibleWhen` | Condition. A hidden node takes no space in row and column layouts. |
| `rules` | Conditional overrides: "if this condition holds, set these properties". Used for thresholds, pressed and selected states, availability. |
| `transitions` | How a property animates when its value changes. |
| `enter`, `exit` | Animation when the node appears or disappears. |
| `on` | Actions for `tap` and `longPress`. |
| `variants` | Overrides per screen class. |
| `locked`, `label` | Editor lock; accessible name. |

**How values are written:**

- A plain value is a constant: `"radius": 32`.
- A value starting with `$` is a token: `"fill": "$color.surface"`.
- A text containing `{{ … }}` is a binding. If the whole value is one binding, the result keeps its type (number, colour, boolean); otherwise the results are inserted into the text.
- `visibleWhen` and the `if` of a rule are bare expressions.

## 5. Node types

Version 1 keeps the list short. Every type must be drawable identically by both painters, and each additional type is a permanent maintenance commitment.

| Type | Purpose | Notable properties |
|---|---|---|
| `frame` | Container and box | `layout`, `padding`, `fill`, `stroke`, `radius`, `shadow`, `clip` |
| `text` | One or more lines of text | `text`, `style`, `color`, `align`, `maxLines`, `overflow`, `fallback` |
| `shape` | Rectangle, ellipse, line, arc or free path | `shape`, `path`, `fill`, `stroke`, `start`, `end` |
| `icon` | Vector icon from the theme, or an app's icon | `icon`, `color`, `size` |
| `image` | Bitmap from the package or an image-valued data key such as album art | `src`, `fit`, `radius`, `placeholder` |
| `progress` | Linear level | `value`, `track`, `fill`, `direction` |
| `gauge` | Circular level between two angles | `value`, `startAngle`, `endAngle`, `thickness`, `track`, `fill` |
| `repeat` | Creates children from a list data key using a template | `source`, `as`, `limit`, `template`, `layout` |
| `scroll` | Scrollable region | `direction`, `snap` |
| `input` | Single-line text entry, used for app search | `value`, `placeholder`, `style` |
| `use` | Instance of a component or module | `component`, `props` |
| `slot` | Named place that holds one module, refillable on the head unit | `name`, `default`, `accepts` |
| `pageHost` | Where pages appear; shell only | `transition` |

Things that are *not* node types because they are combinations:

- A **button** is any node with an `on.tap` action and a rule for `pressed`.
- A **toggle** is a button whose appearance follows a condition.
- An **analog needle** is an image or path with `rotate` bound to a value, for example `"{{ mapRange(vehicle.rpm, 0, 8000, -120, 120) }}"`.
- A **tab bar** is a row of buttons that set a state variable; the tab contents use `visibleWhen` on that variable.

Planned later, each behind a capability flag: page swiping (`pager`), a host for Android app widgets, a map view, Lottie playback.

`input` is the one place where a native Android control is placed over the scene, because text entry needs the system keyboard. Its look still comes from the node's style.

## 6. Layout and display compatibility

### 6.1 Boxes

Lengths are in **design units**. A design unit is one pixel at the reference size of the active screen class and is scaled for other screens (6.3).

A node's `box` may contain `left`, `right`, `top`, `bottom`, `centerX`, `centerY`, `width`, `height`, plus `minWidth`, `maxWidth`, `minHeight`, `maxHeight` and `aspect`. On each axis exactly two of the position and size values are given:

| Given | Behaviour when the parent grows |
|---|---|
| `left` + `width` | Stays at the left edge |
| `right` + `width` | Stays at the right edge |
| `left` + `right` | Stretches |
| `centerX` + `width` | Stays centred (the value is the offset from the centre) |

Sizes can be a number, a percentage of the parent (`"50%"`) or `"hug"` (as large as the content). This is the constraint model designers know from Figma, written out explicitly so it can be validated.

### 6.2 Containers

A `frame` arranges its children by its `layout`:

| Layout | Children are placed | Used for |
|---|---|---|
| `free` (default) | By their own `box` | Pages, artwork, overlapping elements |
| `row`, `column` | One after another with `gap`, `align` and `justify`; a child with `grow` takes remaining space | Reading rows, lists, button groups |
| `grid` | In a fixed number of columns with gaps | Shortcut grids, app grids |

Rows and columns do not wrap in version 1. This keeps layout a single pass with one defined result.

### 6.3 Screen classes and scaling

A theme lists the screen classes it supports. Each has a matching condition and a reference size:

| Example class | Matches | Reference size |
|---|---|---|
| `ultrawide` | width ÷ height ≥ 2.2 | 1920 × 720 |
| `wide` | width ÷ height ≥ 1.3 | 1280 × 720 |
| `portrait` | width ÷ height < 1 | 720 × 1280 |

The launcher picks the first class that matches the real screen, then computes one uniform scale factor so that the reference size fits entirely: `scale = min(screenWidth ÷ referenceWidth, screenHeight ÷ referenceHeight)`. The layout then runs in a viewport of `screenWidth ÷ scale` by `screenHeight ÷ scale` design units. One side equals the reference, the other is equal or larger, and the box constraints decide what happens with the extra room.

| Screen | Class | Scale | Viewport in design units |
|---|---|---|---|
| 1920 × 720 | ultrawide | 1.00 | 1920 × 720 |
| 1280 × 720 | wide | 1.00 | 1280 × 720 |
| 1024 × 600 | wide | 0.80 | 1280 × 750 |
| 1280 × 800 | wide | 1.00 | 1280 × 800 |
| 1920 × 1080 | wide | 1.50 | 1280 × 720 |
| 1920 × 1200 | wide | 1.50 | 1280 × 800 |

Nothing is ever stretched non-uniformly, so circles stay circles and type keeps its proportions.

A node can override any property per screen class through `variants`, and a page can name a different source file for a class when the arrangement differs completely (typically portrait). Slot and node ids stay the same across classes, so a user's assignments carry over.

If no class matches, the launcher uses the theme's first class and letterboxes. The import dialog says so.

**Honest limit:** responsive behaviour is design work. A theme drawn only for 1920 × 720 will not look good on a 4:3 screen by itself. The Studio makes this visible by previewing every listed resolution side by side, and the format makes it possible, but someone has to design each class. The default theme ships with `ultrawide` and `wide` for the MVP; portrait follows later.

### 6.4 Touch comfort

- The Studio knows each device profile's physical size and warns when an interactive node is smaller than a threshold in millimetres (starting value 9 mm, to be tuned on real units) or when text is smaller than a legibility threshold.
- The launcher enlarges the *hit area* of small interactive nodes to the threshold without changing how they look, as long as hit areas do not overlap.
- Contrast between text and its background is checked in the Studio as a warning.

## 7. Appearance

### 7.1 Tokens, palettes, modes, options

Nodes should reference tokens, not literal values. Then palettes, day and night, accents and the launcher's own system screens all follow automatically. The Studio encourages this: picking a colour offers the palette first and literal values second.

Switching palette, mode or option changes the token table only. The engine re-emits affected layers and cross-fades over the `motion.colour` duration.

### 7.2 Fills, borders, shadows, transparency

| Feature | Version 1 |
|---|---|
| Fill | Solid colour, linear gradient, radial gradient, image |
| Border | Colour, width, dashes; corner radius per corner |
| Transparency | Alpha in colours (`#RRGGBBAA`) and `opacity` per node |
| Shadow | Offset, blur, colour. Rendered once into a cached bitmap, because blur is not a GPU operation on old Android. Animating a shadow's blur is not supported. |
| Background blur ("glass") | Not in version 1. Available later as an optional capability on Android 12+, with a mandatory plain fallback. |
| Clip | To the frame's rounded rectangle |

### 7.3 Motion

| Mechanism | Example from the reference design |
|---|---|
| `transitions` on a property | The level bar animates to its new value in 400 ms; colours fade in 200 ms. |
| `rules` + `transitions` | A pressed button scales to 0.97 in 160 ms. |
| `enter` / `exit` | Page content rises 8 units and fades in, staggered by 40 ms per child. |
| Page transition on `pageHost` | Cross-fade or slide. |

Animatable properties are limited to those that are cheap on every device: opacity, translate, scale, rotate, colours, and the value of `progress` and `gauge`. Size and position in layout are not animatable in version 1. Looping keyframe animations are a later addition.

The launcher's "reduce motion" setting replaces movement and scaling by fades, as the reference design does.

### 7.4 Text

Text is where a browser and Android differ most, so the engine does not leave it to either platform.

- The engine reads glyph widths directly from the font file and positions glyphs itself. Line breaks, ellipsis and alignment are therefore decided once and are identical everywhere. The painters only draw glyphs at given positions.
- `tracking` (letter spacing), `digits: "tabular"` (all digits take the width of the widest digit, so a running clock does not jitter) and `case` are implemented in the engine. They work on Android 4.x, where the platform offers none of them.
- Fonts are always shipped in the package or taken from a small family bundled with the launcher. Themes never rely on fonts installed on the device.
- Version 1 uses **simple shaping**: one glyph per character, pair kerning from the font, no ligatures. This covers Latin, Greek, Cyrillic and CJK text. Scripts that need contextual shaping or right-to-left layout (Arabic, Hebrew, Indic scripts, Thai) fall back to the platform's text engine, with a documented weaker guarantee that the Studio and the car match.
- **Kerning** is read from the font and is part of a text's width from version 1 on, because adding it later would change the width of every text in every existing theme ([decision record 0018](../adr/0018-pair-kerning-from-format-version-1.md)). Digits set with `digits: "tabular"` are never kerned.

Whether reading font tables in the engine is good enough, or whether asking each platform to measure is sufficient, is measured in Phase 0 with the reference design's thin 128-unit clock on Android 4.x, a current Android and three browsers.

## 8. Examples

### 8.1 Example theme

Abbreviated from the planned default theme, which reproduces the reference design's Home screen.

`manifest.json`

```json
{
  "format": 1,
  "kind": "theme",
  "id": "org.opendashboard.theme.minimal-black",
  "name": "Minimal Black",
  "version": "1.0.0",
  "description": "Pure black, thin type, generous space.",
  "authors": [{ "name": "OpenDashboard contributors" }],
  "license": "Apache-2.0",
  "engine": ">=1.0",
  "requires": [],
  "uses": {
    "data": ["system", "apps", "media", "vehicle"],
    "actions": ["navigation", "launch", "media", "appearance", "system", "control"]
  },
  "screens": ["ultrawide", "wide"],
  "previews": ["previews/home-ultrawide.png"]
}
```

`theme.json`

```json
{
  "tokens": {
    "color": {
      "ground": "#000000", "ink": "#FFFFFF", "dim": "#A0A0A0",
      "line": "#1F1F1F", "edge": "#2A2A2A", "surface": "#0F0F0F",
      "accent": "#FFFFFF", "onAccent": "#000000",
      "warn": "#FFB224", "crit": "#FF6369", "info": "#70B8FF"
    },
    "type": {
      "display": { "font": "Outfit", "weight": 200, "size": 128, "lineHeight": 1.0, "tracking": -0.02, "digits": "tabular" },
      "reading": { "font": "Outfit", "weight": 200, "size": 88, "lineHeight": 1.0, "tracking": -0.02, "digits": "tabular" },
      "title":   { "font": "Outfit", "weight": 300, "size": 44, "lineHeight": 1.15 },
      "body":    { "font": "Outfit", "weight": 300, "size": 24 },
      "caption": { "font": "Outfit", "weight": 400, "size": 20 },
      "label":   { "font": "Outfit", "weight": 400, "size": 18 }
    },
    "size": { "control": 88, "icon": 32 },
    "motion": {
      "press":  { "duration": 160, "easing": [0.23, 1, 0.32, 1] },
      "enter":  { "duration": 280, "easing": [0.23, 1, 0.32, 1] },
      "colour": { "duration": 200, "easing": "ease" }
    }
  },
  "palettes": {
    "black": { "scheme": "dark" },
    "graphite": {
      "scheme": "dark",
      "color": { "ground": "#16171A", "ink": "#F2F2F2", "dim": "#9DA0A6", "line": "#26282C", "edge": "#34373C", "surface": "#1F2125" }
    },
    "paper": {
      "scheme": "light",
      "color": {
        "ground": "#F3F1EC", "ink": "#111111", "dim": "#5F5C55", "line": "#DEDAD1", "edge": "#C9C4B8", "surface": "#E9E6DF",
        "accent": "#111111", "onAccent": "#F3F1EC", "warn": "#9A5600", "crit": "#C2262E", "info": "#1565B0"
      }
    }
  },
  "modes": { "day": "black", "night": "black" },
  "options": [
    {
      "id": "accent", "label": "Accent", "default": "plain",
      "choices": [
        { "id": "plain", "label": "Plain" },
        { "id": "mint", "label": "Mint",
          "set": { "dark": { "color.accent": "#46D9A0", "color.onAccent": "#000000" },
                   "light": { "color.accent": "#0B7A5C", "color.onAccent": "#FFFFFF" } } }
      ]
    }
  ],
  "fonts": [
    { "family": "Outfit", "weight": 200, "src": "assets/fonts/Outfit-ExtraLight.ttf" },
    { "family": "Outfit", "weight": 300, "src": "assets/fonts/Outfit-Light.ttf" },
    { "family": "Outfit", "weight": 400, "src": "assets/fonts/Outfit-Regular.ttf" },
    { "family": "Outfit", "weight": 500, "src": "assets/fonts/Outfit-Medium.ttf" }
  ],
  "screens": [
    { "id": "ultrawide", "when": "aspect >= 2.2", "reference": [1920, 720] },
    { "id": "wide", "when": "aspect >= 1.3", "reference": [1280, 720] }
  ],
  "state": {
    "seatPanel": { "type": "choice", "values": ["none", "driver", "passenger"], "default": "none" }
  },
  "shell": "shell.json",
  "pages": [
    { "id": "home", "src": "pages/home.json" },
    { "id": "apps", "src": "pages/apps.json" }
  ],
  "start": "home"
}
```

`shell.json`

```json
{
  "type": "frame",
  "id": "shell",
  "fill": "$color.ground",
  "children": [
    { "type": "pageHost", "id": "page",
      "box": { "left": 0, "right": 0, "top": 0, "bottom": 112 },
      "transition": { "kind": "fade", "motion": "$motion.enter" } },
    { "type": "use", "id": "dock", "component": "dock",
      "box": { "left": 0, "right": 0, "bottom": 0, "height": 112 } }
  ]
}
```

`pages/home.json` (clock, warning pill, two of five readings, three of six shortcuts)

```json
{
  "id": "home",
  "name": "Home",
  "root": {
    "type": "frame",
    "id": "home.root",
    "padding": [32, 56, 28, 56],
    "children": [
      {
        "type": "slot", "id": "home.topLeft", "name": "Top left",
        "box": { "left": 0, "top": 0, "width": "hug", "height": "hug" },
        "default": {
          "type": "frame", "id": "clock",
          "layout": { "type": "column", "gap": 6 },
          "children": [
            { "type": "text", "id": "clock.time", "style": "$type.display", "color": "$color.ink",
              "text": "{{ format(system.time, 'time') }}" },
            { "type": "text", "id": "clock.day", "style": "$type.title", "color": "$color.dim",
              "text": "{{ format(system.time, 'weekday') }}" },
            { "type": "text", "id": "clock.date", "style": "$type.title", "color": "$color.dim",
              "text": "{{ format(system.time, 'day-month') }}" }
          ]
        }
      },
      {
        "type": "frame", "id": "warning", "name": "Warning pill",
        "box": { "centerX": 0, "top": 4, "width": "hug", "height": 64 },
        "visibleWhen": "count(vehicle.warnings) > 0",
        "layout": { "type": "row", "gap": 14, "align": "center" },
        "padding": [0, 28, 0, 24],
        "fill": "$color.surface",
        "stroke": { "color": "$color.edge", "width": 1 },
        "radius": 32,
        "enter": { "from": { "opacity": 0, "scale": 0.95 }, "motion": "$motion.enter" },
        "on": { "tap": [{ "do": "nav.open", "page": "vehicle" }] },
        "children": [
          { "type": "shape", "id": "warning.dot", "shape": "ellipse",
            "box": { "width": 12, "height": 12 }, "fill": "$color.warn" },
          { "type": "text", "id": "warning.text", "style": "$type.body",
            "text": "{{ first(vehicle.warnings).text }}" }
        ]
      },
      {
        "type": "slot", "id": "home.bottomLeft", "name": "Bottom left",
        "box": { "left": 0, "bottom": 0, "width": "hug", "height": "hug" },
        "default": {
          "type": "frame", "id": "readings",
          "layout": { "type": "row", "gap": 64, "align": "end" },
          "children": [
            { "type": "use", "id": "reading.speed", "component": "reading",
              "box": { "width": 210 },
              "props": {
                "value": "{{ format(vehicle.speed, 'speed') }}",
                "unit": "{{ unit(vehicle.speed) }}",
                "caption": "Speed"
              } },
            { "type": "use", "id": "reading.fuel", "component": "reading",
              "box": { "width": 150 },
              "props": {
                "value": "{{ round(vehicle.fuel.level * 100) }}",
                "unit": "%",
                "caption": "Fuel",
                "level": "vehicle.fuel.level",
                "warn": "vehicle.fuel.level <= 0.12"
              } }
          ]
        }
      },
      {
        "type": "frame", "id": "shortcuts", "name": "Shortcuts",
        "box": { "right": 0, "bottom": 0, "width": 420, "height": "hug" },
        "layout": { "type": "grid", "columns": 3, "columnGap": 28, "rowGap": 24 },
        "variants": { "wide": { "box": { "right": 0, "bottom": 0, "width": 280, "height": "hug" },
                                "layout": { "type": "grid", "columns": 2, "columnGap": 28, "rowGap": 24 } } },
        "children": [
          { "type": "use", "id": "shortcut.1", "component": "shortcut",
            "props": { "icon": "assets/icons/seat.svg", "label": "Seats",
                       "action": { "do": "nav.open", "page": "climate" } } },
          { "type": "use", "id": "shortcut.2", "component": "shortcut",
            "props": { "icon": "assets/icons/wheel-heat.svg", "label": "Wheel heat",
                       "active": "vehicle.climate.wheelHeat > 0",
                       "action": { "do": "command", "key": "vehicle.climate.wheelHeat.toggle" } } },
          { "type": "use", "id": "shortcut.3", "component": "app-shortcut",
            "props": { "slot": "home.shortcut.3" } }
        ]
      }
    ]
  }
}
```

Points to notice:

- The clock sits in a slot. Moving it in the Studio changes the slot's `box`. Swapping it on the head unit replaces the slot's content and leaves the theme file untouched.
- `format(system.time, 'time')` follows the user's 12 or 24 hour setting; `format(vehicle.speed, 'speed')` follows the chosen unit. Themes do not hard-code either.
- Shortcut 3 names an **app slot**, not an app. The `app-shortcut` module takes its icon, label and launch action from whichever app the profile assigns to that slot. The theme stays shareable.
- The shortcut grid becomes two columns on `wide` screens through `variants`.

### 8.2 Example module definition

`components/reading.json`: the large value with unit, level bar and caption used five times on the reference Home screen.

```json
{
  "format": 1,
  "kind": "module",
  "id": "org.opendashboard.module.reading",
  "name": "Reading",
  "version": "1.0.0",
  "category": "vehicle",
  "description": "A large value with a unit, an optional level bar and a caption.",
  "preview": "previews/reading.png",
  "size": { "min": [56, 140], "default": [210, 148], "resize": "horizontal" },
  "params": {
    "value":   { "type": "text", "label": "Value", "bindable": true,
                 "default": "{{ format(vehicle.speed, 'speed') }}" },
    "unit":    { "type": "text", "label": "Unit", "bindable": true,
                 "default": "{{ unit(vehicle.speed) }}" },
    "caption": { "type": "text", "label": "Caption", "default": "Speed", "translatable": true },
    "level":   { "type": "expression", "result": "fraction", "label": "Bar level", "optional": true },
    "warn":    { "type": "condition", "label": "Warn when", "optional": true },
    "colour":  { "type": "color", "label": "Colour", "default": "$color.ink" }
  },
  "root": {
    "type": "frame", "id": "root",
    "layout": { "type": "column", "gap": 12 },
    "children": [
      {
        "type": "frame", "id": "line",
        "layout": { "type": "row", "gap": 8, "align": "baseline" },
        "children": [
          { "type": "text", "id": "value", "style": "$type.reading",
            "text": "{{ props.value }}", "fallback": "—",
            "color": "{{ props.colour }}",
            "rules": [{ "if": "props.warn", "set": { "color": "$color.warn" } }],
            "transitions": { "color": "$motion.colour" } },
          { "type": "text", "id": "unit", "style": "$type.body", "color": "$color.dim",
            "text": "{{ props.unit }}" }
        ]
      },
      { "type": "progress", "id": "bar",
        "box": { "height": 2 },
        "track": "$color.edge", "fill": "{{ props.colour }}",
        "value": "{{ props.level ?? 0 }}",
        "rules": [{ "if": "props.warn", "set": { "fill": "$color.warn" } }],
        "transitions": { "value": { "duration": 400, "easing": [0.23, 1, 0.32, 1] } } },
      { "type": "text", "id": "caption", "style": "$type.caption", "color": "$color.dim",
        "text": "{{ props.caption }}" }
    ]
  }
}
```

In the Studio this module appears in the library under "Vehicle" with its preview. Dropping it on the canvas creates a `use` node at the default size. The properties panel shows six fields generated from `params`; "Value" offers a data-key picker because it is bindable. Resize handles are offered on the horizontal axis only.

A designer's own speedometer, made by placing a text, binding it to `vehicle.speed` and styling it, is the same thing without the `params` block. "Save as module" in the Studio adds that block.

## 9. Compatibility, validation, migration, recovery

### 9.1 Versions

Three independent version numbers:

| Number | Changes when | Effect |
|---|---|---|
| Format major (`format`) | The meaning or structure of existing documents changes | Older themes are migrated automatically on import and in the Studio. A theme with a newer major than the launcher knows is refused with "update OpenDashboard". |
| Engine feature level (`engine`) | Something is added without changing existing meaning: a node type, a function, a property | A theme states the lowest level it needs. Within a major, unknown properties are ignored by the launcher with a warning and preserved by the Studio. |
| Theme version (`version`) | The designer publishes a change | Used for updates. |

Capabilities are separate from versions because they depend on the device, not on the software version: for example `media.metadata` is absent on Android 4.2 no matter how new the launcher is.

### 9.2 Validation

The same validator runs in the Studio as live checks and on the head unit as an import gate.

| Layer | Checks |
|---|---|
| Container | Size limits, file count, no paths leaving the package, compression ratio, file types by content not by name |
| Structure | Every document against the JSON Schema |
| Meaning | References to tokens, assets, components, pages and state resolve; expressions parse and their types fit; no component includes itself; node count and nesting within limits; hashes match |
| Safety | System functions reachable from the start page; action classes match the manifest |
| Device | Required capabilities present; optional ones listed as degradations |

Outcome: accepted, accepted with a list of degradations in plain language, or refused with reasons and locations.

Initial limits, to be tuned with real themes: package 32 MB, 512 files, 2,000 nodes per page after component expansion, nesting depth 32, images up to 4096 pixels per side, expressions up to 512 characters.

### 9.3 Updates and personal changes

**D10 (agreed):** An installed theme is never modified. Everything a user changes on the head unit (slot contents, app assignments, option choices, small property changes) is stored in the profile as an **overlay**: a list of changes addressed by node id.

- Updating a theme replaces the package and re-applies the overlay. Entries whose node no longer exists are dropped and listed for the user.
- "Reset this theme" deletes the overlay.
- "Restore default" activates the built-in theme.
- Sharing a theme shares the package without the overlay, unless the user chooses "export with my changes", which bakes the overlay into a new theme with a new id.

### 9.4 Migration

- Each format major has one migration function from the previous major, in the engine, covered by archived example themes of every past version.
- Migration happens on import and when the Studio opens a project. The launcher keeps the original file and stores the migrated copy beside it.
- When the launcher itself is updated, installed themes are re-validated and recompiled in the background on first start. A theme that fails keeps the launcher on the default theme and is marked "needs update" with the reason.

### 9.5 Recovery

| Problem | Behaviour |
|---|---|
| Invalid theme file | Refused at import; the active theme is untouched. |
| Theme crashes or exceeds budgets during trial rendering | Refused; reason shown. |
| Crash loop after activation | Automatic return to the last good theme, then the built-in default, then the rescue screen (see [architecture 3.4](01-architecture.md#34-activation-and-fallback)). |
| Missing asset at runtime (storage damage) | Neutral placeholder for images and icons, fallback font for fonts, entry in the diagnostic log. |
| Missing app in a shortcut | The shortcut is shown in its "unassigned" look; tapping opens the app picker. |
| Data key not available | Dash or the theme's fallback (see [architecture 5.2](01-architecture.md#52-every-value-has-a-status)). |
| Compile cache damaged | Deleted and rebuilt from the package. |
