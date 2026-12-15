# Documents

Draft for format version 1. Design: [theme format 3 to 5](../../docs/blueprint/02-theme-format.md). Code: `engine/src/commonMain/kotlin/org/opendashboard/engine/theme/` and `…/scene/`.

How the files of a theme are read, what may stand in them, and how faults are reported. Boxes have their own chapter ([layout](layout.md)), and so has what comes out at the end ([display list](display-list.md)).

## 1. Files

| File | Content |
|---|---|
| `manifest.json` | `format`, `kind` (`theme`), `id`, `name`, `version` are required. A `format` above 1 is refused with the advice to update. Each entry of `requires` is refused today, because the engine offers no optional capability yet |
| `theme.json` | `tokens`, `palettes`, `modes`, `options`, `fonts`, `screens`, `state`, `shell`, `pages`, `start` |
| the shell | A node. It must contain one `pageHost` |
| each page | `id`, `name`, `root`: a node |
| `components/<name>.json` | `params` and `root`. The file name is the component's name |

JSON is read strictly: no comments, no trailing commas, no name twice in one object. Paths are relative to the package, use `/`, and cannot lead out of it.

Names of tokens, palettes, options, screen classes, states, pages and components consist of letters, digits, `_` and `-` and start with a letter. Node ids may also contain dots.

How the package itself is opened (ZIP, sizes, hashes) is not written yet.

## 2. Tokens, palettes, options

| Group | Value |
|---|---|
| `color` | `#RRGGBB` or `#RRGGBBAA` |
| `type` | A text style: `font`, `size`, and optionally `weight` (400), `lineHeight` (multiple of the size), `tracking` (fraction of the size), `digits` (`proportional`, `tabular`), `case` (`none`, `upper`, `lower`) |
| `size`, `space`, `radius`, `stroke` | A number |
| `shadow`, `motion` | Accepted and not read yet |

A palette has a `scheme` (`dark` or `light`) and replaces colours the theme defines. `modes` names the palette for day and for night; without it both are the first one. An option's choice replaces colours and number tokens with `set`, either directly or separately under `dark` and `light`. Neither can introduce a token the theme does not define.

The order is: the theme's tokens, then the palette, then the choices of all options in their written order.

Changing a palette or an accent only changes colours and takes effect in the running scene. A choice that changes a number token changes boxes, and the scene is built again.

## 3. Values

| Written | Meaning | Allowed for |
|---|---|---|
| `32`, `"#101010"`, `"row"` | The value itself | everything |
| `"$color.ink"`, `"$space.m"` | A token. The group must fit: a colour where a colour is needed, one of the four number groups where a number is needed | colours, numbers, `style` |
| `"{{ … }}"` | A binding ([expressions](expressions.md)) | colours, `opacity`, the `value` of a level, `text` |
| `"vehicle.speed > 30"` | A bare expression | `visibleWhen`, the `if` of a rule, parameters of type `expression` and `condition` |

A colour binding gives a text: `#RRGGBB` or the name of a colour token, as in `{{ state.open ? '$color.accent' : '$color.dim' }}`. Such texts are checked when the theme is loaded.

**Boxes never depend on data.** Positions, sizes, gaps, padding, radii and line widths are numbers or tokens. What changes a layout while the theme runs is a text that gets longer and a node that appears or disappears, nothing else.

**No value.** A colour without a value is transparent, or for a text the default text colour; an opacity is 1; a level is 0; a text shows its `fallback`.

## 4. Nodes

Every node needs `type` and `id`. Ids are unique across the shell and all pages. Inside a component they are unique within it; from outside, the node `value` in the component used as `reading.speed` is called `reading.speed/value`.

Common properties: `name`, `label`, `locked`, `box`, `opacity`, `visibleWhen`, `rules`, `on`, `variants`.

| Type | Properties | Without them |
|---|---|---|
| `frame` | `layout`, `padding`, `fill`, `stroke`, `radius`, `clip`, `children` | no fill, no stroke, not clipped |
| `text` | `text`, `style` (both required), `color`, `align`, `maxLines`, `overflow`, `fallback` | white on dark palettes and black on light ones; `start`; 1 line; `ellipsis`; `—` |
| `shape` | `shape` (`rect`, `ellipse`, `line`), `fill`, `stroke`, `radius` | `rect` |
| `progress` | `value` (required, 0 to 1), `track`, `fill`, `radius` | |
| `use` | `component` (required), `props` | |
| `slot` | `default`, `accepts` | empty |
| `pageHost` | none; only in the shell, only once | |

`style` is a `$type` token or a style written out. `maxLines` 0 means no limit. `padding` is one number, `[vertical, horizontal]` or `[top, right, bottom, left]`. `radius` is one number or `[top left, top right, bottom right, bottom left]`. `stroke` is `{ "color", "width" }` with width 1 by default.

**Not implemented yet.** The types `icon`, `image`, `gauge`, `repeat`, `scroll`, `input` and the shapes `arc` and `path` are an error, because a hole would stay in the picture. `rotate`, `scale`, `translate`, `pivot`, `transitions`, `enter`, `exit`, `shadow`, a stroke's `dash`, a level's `direction` and a page host's `transition` are ignored with a warning.

**Variants.** `variants` gives properties other values on one screen class. A property is replaced as a whole: a variant's `box` is the complete box. A variant cannot change `type`, `id`, `children`, `default`, `component`, `rules` or `on`. Where the arrangement differs that much, the page names another file for the class.

**Rules.** Each rule has an `if` and a `set`. A rule can set `fill`, `stroke` (its colour), `color`, `track`, `opacity`, `value` and `text`, where the node has them. If several conditions hold, the last rule in the list that sets a property decides it.

**Pressed.** `pressed` is true for the node under the finger that has an action, and for the nodes inside it, up to the next node with an action of its own. `disabled` is always false in this version.

## 5. Actions

`on.tap` and `on.longPress` hold lists of actions, carried out in their order. The names are the fixed catalogue of [architecture 5.5](../../docs/blueprint/01-architecture.md); any other name is an error. The engine itself carries out two:

- `state.set` with `name` and `value`.
- `state.toggle` with `name`: true becomes false and back. A choice also needs a `value`: it goes there, or back to its default if it is already there.

All others are handed to the launcher. `nav.open` is checked against the page list. The arguments of the remaining actions are not checked yet.

A finger presses the front-most shown node that has an action and whose box contains the point, leaving out parts that a clipping container cuts away. Enlarging small targets is not implemented yet.

State belongs to the running theme, not to a page, and survives going to another page.

## 6. Components

A parameter has a `type`: `text`, `number`, `color`, `expression` or `condition`. It is required unless it has a `default` or is `optional`.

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
| `theme.noScreens`, `theme.noPages`, `screen.unknown`, `page.unknown` | Screens and pages |
| `node.type`, `node.notImplemented`, `id.invalid`, `id.duplicate` | Nodes |
| `box.conflict`, `variant.property`, `rule.property` | Boxes, variants, rules |
| `shell.noPageHost`, `pageHost.place` | Shell |
| `use.unknownComponent`, `use.missingProp`, `use.cycle` | Components |
| `state.unknown`, `action.unknown`, `action.arguments` | State and actions |
| `expr.*` | Expressions ([chapter](expressions.md)) |
| `limit.*` | Section 8 |

Warnings (the theme works): `property.unknown`, `property.notImplemented`, `box.ignored`, `use.unknownProp`.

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

## 9. Decided while building

Not in the blueprint; stated above as if settled, listed here for review.

1. Boxes never depend on data, and rules change only looks, a level and a text. The blueprint leaves open which properties a rule may set.
2. Later rules win.
3. A variant replaces a property as a whole, and cannot replace children, rules or actions.
4. Unimplemented node types are errors, unimplemented properties are warnings.
5. The defaults in section 4, in particular the dash as fallback and the text colour that follows the palette's scheme.
6. `pressed` reaches into the pressed node but not into nodes with their own action.
7. `state.toggle` on a choice returns to the default value.
8. Colour bindings give texts, and may name colour tokens.
9. Ids are unique across all pages, not only within one.
10. The limits in section 8.
