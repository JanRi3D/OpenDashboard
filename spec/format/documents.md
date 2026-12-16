# Documents

Draft for format version 1. Design: [theme format 3 to 5](../../docs/blueprint/02-theme-format.md). Code: `engine/src/commonMain/kotlin/org/opendashboard/engine/theme/` and `…/scene/`.

How the files of a theme are read, what may stand in them, and how faults are reported. Boxes have their own chapter ([layout](layout.md)), and so has what comes out at the end ([display list](display-list.md)).

## 1. Files

| File | Content |
|---|---|
| `manifest.json` | `format`, `kind` (`theme`), `id`, `name`, `version` are required. A `format` above 1 is refused with the advice to update. Each entry of `requires` is refused today, because the engine offers no optional capability yet |
| `theme.json` | `tokens`, `palettes`, `modes`, `options`, `fonts`, `screens`, `state`, `shell`, `pages`, `start`, `pager` |
| the shell | A node. It must contain one `pageHost` |
| each page | `id`, `name`, `root`: a node. `pages` in `theme.json` lists them as `{ "id", "src", "variants" }`, where `variants` names another file for a screen class: `{ "wide": "pages/media.wide.json" }` |
| `components/<name>.json` | `params` and `root`. The file name is the component's name. With `"kind": "module"` it is offered for slots, with `name`, `category`, `description` and `size`: `default`, the width and height an editor starts with, and `min`, the smallest at which it still looks right. The engine does not use either; an editor can point out a slot that is smaller |
| `strings/<language>.json` | Translations: `{ "Outside": "Außen" }`. The theme is written in one language; a text that has no translation stays as it is. The names of palettes, options, choices, modules and places, and the descriptions of modules, are found in the same table when the launcher shows them. Texts that come from data are never translated |
| `assets/icons/*.svg`, `assets/images/*.png`, `*.jpg`, `assets/fonts/*.ttf`, `*.otf` | Pictures and fonts. Fonts are also listed in `theme.json` under `fonts` with `family`, `weight` and `src` |

JSON is read strictly: no comments, no trailing commas, no name twice in one object. Paths are relative to the package, use `/`, and cannot lead out of it.

Names of tokens, palettes, options, screen classes, states, pages and components consist of letters, digits, `_` and `-` and start with a letter. Node ids may also contain dots.

How the files are put into one package has its own chapter ([packages](packages.md)).

## 2. Tokens, palettes, options

| Group | Value |
|---|---|
| `color` | `#RRGGBB` or `#RRGGBBAA` |
| `type` | A text style: `font`, `size`, and optionally `weight` (400), `lineHeight` (multiple of the size), `tracking` (fraction of the size), `digits` (`proportional`, `tabular`), `case` (`none`, `upper`, `lower`) |
| `size`, `space`, `radius`, `stroke` | A number |
| `shadow` | `x`, `y` (0), `blur` (0 to 200) and `color`. `blur` means what it means in CSS: the edge fades from this far inside the box to this far outside it |
| `motion` | `duration` in milliseconds (0 to 10,000) and `easing`: `linear`, `ease` (default), `ease-in`, `ease-out`, `ease-in-out`, or the four numbers of a CSS `cubic-bezier` |

A palette has a `scheme` (`dark` or `light`) and replaces colours the theme defines. `modes` names the palette for day and for night; without it both are the first one. An option's choice replaces colours and number tokens with `set`, either directly or separately under `dark` and `light`. Neither can introduce a token the theme does not define.

The order is: the theme's tokens, then the palette, then the choices of all options in their written order.

Changing a palette or an accent only changes colours and takes effect in the running scene. A choice that changes a number token changes boxes, and the scene is built again.

## 3. Values

| Written | Meaning | Allowed for |
|---|---|---|
| `32`, `"#101010"`, `"row"` | The value itself | everything |
| `"$color.ink"`, `"$space.m"` | A token. The group must fit: a colour where a colour is needed, one of the four number groups where a number is needed | colours, numbers, `style` |
| `"{{ … }}"` | A binding ([expressions](expressions.md)) | colours, `opacity`, the `value` of a level, `text`, `rotate`, `scale`, `translate` |
| `"vehicle.speed > 30"` | A bare expression | `visibleWhen`, the `if` of a rule, parameters of type `expression` and `condition` |

A colour binding gives a text: `#RRGGBB` or the name of a colour token, as in `{{ state.open ? '$color.accent' : '$color.dim' }}`. Such texts are checked when the theme is loaded.

**Boxes never depend on data.** Positions, sizes, gaps, padding, radii and line widths are numbers or tokens. What changes a layout while the theme runs is a text that gets longer and a node that appears or disappears, nothing else.

**No value.** A colour without a value is transparent, or for a text the default text colour; an opacity is 1; a level is 0; a text shows its `fallback`.

**Old values.** A text with a value that nobody has confirmed for a while (status `stale`) is drawn at half its opacity, in every theme. `status(name) == 'stale'` lets a theme say more.

## 4. Nodes

Every node needs `type` and `id`. Ids are unique across the shell and all pages. Inside a component they are unique within it; from outside, the node `value` in the component used as `reading.speed` is called `reading.speed/value`.

Common properties: `name`, `label`, `locked`, `box`, `opacity`, `visibleWhen`, `rules`, `on`, `variants`, `rotate` (degrees, clockwise), `scale` (0 to 100), `translate` (`[x, y]`), `pivot` (share of the box, `[0.5, 0.5]` by default), `transitions`, `enter`. `name` and `locked` mean something to editors only.

| Type | Properties | Without them |
|---|---|---|
| `frame` | `layout`, `padding`, `fill`, `stroke`, `radius`, `shadow`, `clip`, `children` | no fill, no stroke, not clipped |
| `text` | `text`, `style` (both required), `color`, `align`, `maxLines`, `overflow`, `fallback` | white on dark palettes and black on light ones; `start`; 1 line; `ellipsis`; `—` |
| `shape` | `shape` (`rect`, `ellipse`, `line`, `arc`, `path`), `fill`, `stroke`, `radius`, `shadow`; for `arc` also `start`, `end`; for `path` also `path`, `pathSize` | `rect`; a whole circle |
| `icon` | `icon` (required), `color`, `size`, `radius`, `placeholder` | the text colour |
| `image` | `src` (required), `fit` (`cover`, `contain`, `fill`), `color`, `radius`, `placeholder` | `cover` |
| `progress` | `value` (required, 0 to 1), `track`, `fill`, `radius`, `direction` (`right`, `left`, `up`, `down`) | `right` |
| `gauge` | `value` (required, 0 to 1), `track`, `fill`, `startAngle`, `endAngle`, `thickness`, `cap` | -135, 135, 8, `butt` |
| `repeat` | `source` and `template` (both required), `as`, `where`, `limit`, and what a `frame` has except `children` | `item`; 500 |
| `scroll` | what a `frame` has, and `direction` (`vertical`, `horizontal`) | `vertical`; always clipped |
| `input` | `value` (required: a text state, as `state.search`), `style` (required), `placeholder`, `placeholderColor`, `color`, `align` | |
| `use` | `component` (required), `props` | |
| `slot` | `default`, `accepts` | empty |
| `pageHost` | `transition`; only in the shell, only once | pages follow each other at once |

`style` is a `$type` token or a style written out. `maxLines` 0 means no limit. `padding` is one number, `[vertical, horizontal]` or `[top, right, bottom, left]`. `radius` is one number or `[top left, top right, bottom right, bottom left]`. `stroke` is `{ "color", "width", "cap", "join" }` with width 1, `butt` and `miter` by default.

**Pictures.** `icon`, `src` and `placeholder` name a file of the package, as in `assets/icons/home.svg`. `icon` and `src` can also be one binding that gives such a path, or a picture the launcher provides: the icon of an app, the cover of a song. A picture that is missing is replaced by the `placeholder`; without one nothing is drawn. `color` paints an SVG icon, also when an `image` shows one. Images and the launcher's pictures keep their own colours.

**SVG.** Paths, basic shapes, groups, fills, lines and transforms. Colours inside the file count only as "filled" or "not filled", because an icon gets its colour from the theme. Anything else in the file is reported and left out; scripts, links and embedded images have no effect.

**Paths.** `path` is written as in SVG. `pathSize` is the area its numbers refer to, which is stretched to the box; without it the box's own units are used.

**Angles** are degrees, 0 at the top and clockwise. The end is larger than the start by at most 360.

**Gradients.** Where a shape or container takes a `fill`, it may be an object: `{ "gradient": "linear", "from": [0, 0], "to": [0, 1], "stops": [{ "at": 0, "color": "$color.ink" }, …] }` or `{ "gradient": "radial", "center": [0.5, 0.5], "radius": [0.5, 0.5], "stops": … }`. Places are shares of the box. There are 2 to 8 stops in rising order; without `at` they are spread evenly.

**Lists.** `repeat` draws its `template` once for each item of `source`. Inside, the item has the name `as`, so `{{ item.label }}`; `where` leaves items out. The layout is that of a frame. Node ids inside are unique per template, not per copy.

**Scrolling.** A `scroll` node moves its content along its direction. It clips.

**Not implemented yet.** `exit`, a stroke's `dash` and a scroll node's `snap` are ignored with a warning.

**Motion.** `transitions` says how long a change of a property takes: `{ "fill": "$motion.quick", "translate": { "duration": 200 } }`. Colours, opacity, levels, rotation, scale and translation can change gradually; boxes, texts and pictures cannot. `enter` is played when a node appears: `{ "from": { "opacity": 0, "scale": 0.96, "translate": [0, 12] }, "motion": "$motion.enter", "delay": 0 }`. With `stagger` in a container, its children enter one after the other by that many milliseconds, up to the twentieth. The page host's `transition` is `{ "kind": "none" | "fade" | "slide" | "rise", "motion", "distance" }`. With "reduce motion" nothing turns, grows or moves: those changes happen at once. Colours, opacity and levels still change gradually.

**Swiping.** `pager` in `theme.json` lists pages that lie side by side, from left to right: `["home", "media", { "page": "vehicle", "when": "available(vehicle.speed)" }]`. A sideways swipe leads to the next one; a page whose `when` does not hold is left out. The page follows the finger. It changes when it was moved by 15 % of the width or faster than 600 units a second, unless the finger was moving back at the end. A `scroll` node that moves sideways under the finger comes first. Pages not in the list, and themes without one, cannot be swiped. For the rule that the settings and the apps must be reachable, pages without a condition count as reachable from each other.

**Variants.** `variants` gives properties other values on one screen class. A property is replaced as a whole: a variant's `box` is the complete box. A variant cannot change `type`, `id`, `children`, `default`, `component`, `rules` or `on`. Where the arrangement differs that much, the page names another file for the class (section 1).

**Rules.** Each rule has an `if` and a `set`. A rule can set `fill`, `stroke` (its colour), `color`, `track`, `opacity`, `value`, `text`, `icon` or `src`, `rotate`, `scale` and `translate`, where the node has them. If several conditions hold, the last rule in the list that sets a property decides it.

**Pressed.** `pressed` is true for the node under the finger that has an action, and for the nodes inside it, up to the next node with an action of its own. `disabled` is always false in this version.

## 5. Actions

`on.tap` and `on.longPress` hold lists of actions, carried out in their order. An `input` also has `on.submit`, for Enter on the keyboard. The names are the fixed catalogue of [architecture 5.5](../../docs/blueprint/01-architecture.md); any other name is an error. The engine itself carries out two:

- `state.set` with `name` and `value`.
- `state.toggle` with `name`: true becomes false and back. A choice also needs a `value`: it goes there, or back to its default if it is already there.

All others are handed to the launcher. Arguments are checked when the theme is loaded; a text may contain bindings, which are read when the action happens.

| Action | Arguments |
|---|---|
| `nav.open` | `page`: a page of the theme |
| `nav.back`, `nav.home` | |
| `app.launch` | exactly one of `slot` (a place for an app), `role` (`navigation`, `music`, `phone`, `messages`, `browser`, `calendar`, `camera`), `package` |
| `apps.openDrawer` | |
| `media.playPause`, `media.next`, `media.previous` | |
| `media.seek` | `position` in seconds, or `by` |
| `theme.setOption` | `option`, `choice` |
| `theme.switch` | exactly one of `theme`, `palette`, `mode` |
| `system.open` | `target`; without it the launcher's menu. Besides Android's settings, the launcher's own pages can be named, such as `weather`, `car`, `profiles` and `backup` |
| `edit.open` | `slot` or `app`: what the user is asked to choose |
| `command` | `key`, `value`: a command for the car, carried out by a [car data app](providers.md). The launcher asks the user before a theme sends the first one to an app. `value` is left out for a command without an argument |

Every action belongs to a class: `navigation` (`nav`, `state`), `launch` (`app`, `apps`), `media`, `appearance` (`theme`), `control` (`command`) and `system` (the rest). If the manifest lists classes under `uses.actions`, using any other is an error.

A finger presses the front-most shown node that has an action and whose box contains the point, leaving out parts that a clipping container cuts away. Where no node is hit exactly, a node smaller than the launcher's smallest comfortable target also answers to a finger beside it.

State belongs to the running theme, not to a page, and survives going to another page.

## 6. Components

A parameter has a `type`: `text`, `number`, `color`, `icon`, `choice` (with `values`), `action`, `expression` or `condition`. `label` and `description` are for editors. It is required unless it has a `default` or is `optional`.

Parameters are filled in when the scene is built; `props.x` does not exist while the theme runs.

- In a text, a text parameter is inserted with its bindings: `"<{{ props.label }}>"` with the label `"{{ round(x.y) }} of 5"` becomes `"<{{ round(x.y) }} of 5>"`.
- As the whole value of a colour, `"{{ props.colour }}"` passes on what the user of the component wrote, also a token. Inside a longer expression a colour parameter cannot be used.
- Elsewhere `props.x` stands for the expression that was given, as if in brackets.
- An optional parameter nobody filled in has no value, so `props.level ?? 0` gives 0 and a rule with `props.warn` does not apply.

A component cannot contain itself. Components that no page uses are checked too, because they can be put into a slot later.

## 7. Faults

Checking a theme means building every page for every screen class and every component on its own, with the same code that builds it for display. Checking goes on after a fault, so one run lists them all. Each finding has a stable code, a message, and file, line and column. A fault inside an expression points into the expression; a fault in a filled-in parameter points to where the parameter is used or given. The same finding is listed once, and a faulty token is not reported again wherever it is used.

Errors (the theme is refused):

| Codes | About |
|---|---|
| `json.syntax`, `file.missing`, `file.path` | Files |
| `manifest.format`, `.kind`, `.id`, `.version`, `.requires` | Manifest |
| `value.type`, `value.range`, `value.choice`, `property.missing`, `name.invalid` | Any value |
| `color.invalid`, `token.syntax`, `token.kind`, `token.unknown` | Colours and tokens |
| `palette.unknown`, `option.default`, `state.default`, `param.type` | `theme.json` and parameters |
| `font.invalid`, `font.duplicate`, `style.noFont` | Fonts |
| `asset.unknown`, `image.invalid`, `icon.invalid`, `path.invalid` | Pictures and paths |
| `theme.noScreens`, `theme.noPages`, `screen.unknown`, `page.unknown`, `pager.duplicate` | Screens and pages |
| `node.type`, `id.invalid`, `id.duplicate`, `input.state`, `repeat.name` | Nodes |
| `box.conflict`, `variant.property`, `rule.property`, `transition.property`, `enter.stagger` | Boxes, variants, rules, motion |
| `value.fixed` | Data where only a fixed value or a parameter is possible |
| `shell.noPageHost`, `pageHost.place` | Shell |
| `use.unknownComponent`, `use.missingProp`, `use.cycle` | Components |
| `state.unknown`, `action.unknown`, `action.arguments`, `option.unknown`, `manifest.actions` | State and actions |
| `package.*` | The package ([chapter](packages.md)) |
| `expr.*` | Expressions ([chapter](expressions.md)) |
| `limit.*` | Section 8 |

Warnings (the theme works): `property.unknown`, `property.notImplemented`, `box.ignored`, `use.unknownProp`, `icon.ignored`, `icon.empty`, `overlay.invalid`, `personal.invalid`, `pager.single`.

The launcher adds errors of its own before it accepts a theme: `theme.apps` and `theme.settings` if the list of all apps or the settings cannot be reached from the start page on every screen class, and `theme.screen`, `theme.trial` and `theme.memory` if drawing every page once fails on the device.

## 8. Limits

They bound what a hostile or broken theme can cost. A real theme stays far below them.

| Limit | Value |
|---|---|
| Nodes of one page with its shell, components filled in | 2,000 |
| Depth of nesting | 32 |
| Characters of one text or expression | 8,192 |
| Parts of one text, parameters filled in | 256 |
| Parts of one expression, parameters filled in | 1,000 |
| Parts of all expressions of one page | 200,000 |
| Findings kept | 200; the rest are counted |

## 9. Colours the launcher borrows

The launcher's own pages take over the colours of the active theme by name: `ground`, `surface`, `ink`, `dim`, `accent`, `onAccent`, and if they are there `line`, `edge`, `warn`, `crit` and `info`. They do so only if the first six exist, are opaque, and can be read in the palette in use: `ink` on `ground` and on `surface` at least 4 to 1, `dim` on both at least 2.5 to 1, `onAccent` on `accent` at least 3 to 1, measured as in WCAG 2. Otherwise the pages keep their own colours. A theme is never refused for this.

## 10. Decided while building

Not in the blueprint; stated above as if settled, listed here for review.

1. Boxes never depend on data, and rules change only looks, a level and a text. The blueprint leaves open which properties a rule may set.
2. Later rules win.
3. A variant replaces a property as a whole, and cannot replace children, rules or actions.
4. Unimplemented properties are warnings.
5. The defaults in section 4, in particular the dash as fallback and the text colour that follows the palette's scheme.
6. `pressed` reaches into the pressed node but not into nodes with their own action.
7. `state.toggle` on a choice returns to the default value.
8. Colour bindings give texts, and may name colour tokens.
9. Ids are unique across all pages, not only within one.
10. The limits in section 8, and at most 1,000 copies of one list.
11. An SVG icon has one colour, which comes from the theme.
12. Boxes do not change gradually, because that would lay out the page again for every frame.
13. A translation replaces whole texts of the theme, found by their wording.
14. After a swipe, going back leads to where the user was before the first swipe, not through every page.
