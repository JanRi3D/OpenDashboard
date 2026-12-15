# Display list

Draft. Design: [theme format 2](../../docs/blueprint/02-theme-format.md), [architecture](../../docs/blueprint/01-architecture.md). Code: `engine/src/commonMain/kotlin/org/opendashboard/engine/scene/DisplayList.kt`.

What the engine hands to a painter. This is an agreement between the engine and its painters, not part of what a theme author writes. The Android painter and the browser painter do nothing but carry out these operations; every decision about what a theme looks like has been made before.

## 1. Form

A frame is a list of layers from back to front. A layer is a row of 32-bit integers: an operation's number, then its arguments.

- **Lengths** are sixty-fourths of a design unit: `floor(v × 64 + 0.5)`. The painter multiplies by `scale / 64`.
- **Colours** are alpha, red, green, blue, eight bits each, not premultiplied. The opacity of the node and of everything around it is already in the alpha: `floor(alpha × opacity + 0.5)`.

| Number | Operation | Arguments |
|---|---|---|
| 1 | Rectangle | x y w h colour |
| 2 | Rounded rectangle | x y w h, four radii, colour |
| 3 | Ellipse | x y w h colour |
| 4 | Outline of a rounded rectangle | x y w h, four radii, width, colour |
| 5 | Outline of an ellipse | x y w h width colour |
| 6 | Line | x1 y1 x2 y2 width colour |
| 7 | Glyphs | font size colour baseline count, then per glyph: glyph number, character, x |
| 8 | Clip to a rounded rectangle | x y w h, four radii |
| 9 | End of the clip | |

Radii are in the order top left, top right, bottom right, bottom left, and never exceed half the shorter side. Outlines are given by the middle of their line. A node's stroke lies inside its box: the outline is moved in by half its width and its radii are reduced by as much.

`font` is the position in the theme's font list. Each glyph carries its number in the font and its character, because it is not decided yet whether painters draw outlines or let the platform draw characters (Phase 0 report, section 5.7). One operation holds one line of text. Spaces are left out.

Nothing is emitted for nodes that are hidden, fully transparent or empty.

## 2. Layers

A layer is a part a painter can keep as a bitmap and redraw on its own: the shell's own drawing, each node directly inside the shell, the page's own drawing, and each node directly inside the page. A container that clips its children stays in one layer with them. A layer is named after its node.

After each update every layer says whether it differs from the frame before. When the clock moves on by a minute, only the layer with the clock does.

How layers are used on Android is decided with the head unit (session B). The division may change then.

## 3. The same everywhere

`spec/fixtures/themes/minimal-black/expected/` holds the operations of four frames of the fixture theme as text, one operation per line. Every platform has to produce them exactly. A second test builds 300 random themes, changes their data four times each, and compares one fingerprint of all 1,200 frames; it also checks that a scene that followed the changes equals one built from scratch.

After an intended change, the frames are written anew with `./gradlew :engine:jvmTest -Pod.update`. The difference belongs into the review.

## 4. Decided while building

1. Opacity is multiplied into the colours instead of drawing a node to a separate surface first. Overlapping parts of a half-transparent node therefore show through each other. The separate surface is slow on old Android; it can be added later as an explicit property.
2. Strokes lie inside the box.
3. The layers of section 2.
4. Whole numbers in sixty-fourths of a unit. At the head unit's scale of 1 this is finer than any visible difference.
