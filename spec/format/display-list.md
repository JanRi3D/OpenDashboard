# Display list

Draft. Design: [theme format 2](../../docs/blueprint/02-theme-format.md), [architecture](../../docs/blueprint/01-architecture.md). Code: `engine/src/commonMain/kotlin/org/opendashboard/engine/scene/DisplayList.kt`.

What the engine hands to a painter. This is an agreement between the engine and its painters, not part of what a theme author writes. The Android painter (`app/…/render/Painter.kt`) and the browser painter (`studio/packages/painter-canvas`) do nothing but carry out these operations; every decision about what a theme looks like has been made before.

## 1. Form

A frame is a list of layers from back to front. A layer is a row of 32-bit integers: an operation's number, then its arguments.

- **Lengths** are sixty-fourths of a design unit: `floor(v × 64 + 0.5)`. The painter multiplies by `scale / 64`.
- **Angles** are sixty-fourths of a degree, 0 at the top and clockwise.
- **Factors** are in 1/65536.
- **Coordinates of paths** are in 1/1024 of the path's own unit.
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
| 10 | Transform | moveX moveY factor angle pivotX pivotY |
| 11 | End of the transform | |
| 12 | Arc | x y w h start sweep width cap colour |
| 13 | Filled path | path x y factorX factorY evenOdd colour |
| 14 | Outline of a path | path x y factorX factorY width cap join colour |
| 15 | Picture | source number x y w h, visible part x y w h, four radii, alpha |
| 16 | Shadow | x y w h, four radii, blur, colour |
| 17 | Gradient | radial x1 y1 x2 y2 count, then per stop: place, colour |

Radii are in the order top left, top right, bottom right, bottom left, and never exceed half the shorter side. Outlines and arcs are given by the middle of their line. A node's stroke lies inside its box: the outline is moved in by half its width and its radii are reduced by as much.

**Caps** are 0 butt, 1 round, 2 square. **Joins** are 0 miter, 1 round, 2 bevel. The miter limit is 4.

**Glyphs.** `font` is the position in the theme's font list. Each glyph carries its number in the font and its character, so that a painter can draw outlines or let the platform draw characters. One operation holds one line of text. Spaces are left out.

**Transform.** Until its end everything is scaled and turned about the pivot and then moved.

**Paths** are kept by the theme and named by their number. A path is a row of steps, each followed by its points: 0 move (1 point), 1 line (1), 2 quadratic curve (2), 3 cubic curve (3), 4 close (none). Arcs and relative steps of the source have been converted. The line width of operation 14 is not scaled by the factors.

**Pictures.** Source 0 is an image of the theme, source 1 a picture the host provided under this number. The first box is where the whole picture goes, the second the part of it that is seen. Alpha is from 0 to 255.

**Shadow.** The box is already moved by the shadow's offset. The shadow is also drawn below the node itself.

**Gradient.** Replaces the colour of the next operation. A linear one runs from the first to the second point. A radial one has its middle at the first point and reaches x2 in the horizontal and y2 in the vertical direction.

Nothing is emitted for nodes that are hidden, fully transparent or empty.

## 2. What painters do alike

Two painters that round differently show differently sharp lines. These rules apply to both.

1. Rectangles, rounded rectangles, clips and the visible part of pictures start and end on whole device pixels: `floor(v + 0.5)`. They are at least one pixel wide and high.
2. The outline of a rectangle has its outer edge on whole pixels and a line of a whole number of pixels, at least one. It is left out if the box is smaller than the line.
3. Horizontal and vertical lines are drawn as rectangles on whole pixels. Other lines are at least one pixel wide.
4. Characters are drawn one by one, each at a whole pixel horizontally, on a baseline at a whole pixel. Above 200 pixels the Android painter draws the outline, because Android refuses larger characters. **Provisional**, see [decision record 0019](../../docs/adr/0019-text-drawn-by-the-platform-for-now.md).
5. Paths are moved so that their origin lies on a whole pixel. Their lines are at least one pixel wide.
6. Ellipses and arcs are not moved to whole pixels. Their lines are at least one pixel wide.
7. A shadow is blurred with half its blur as standard deviation, as in CSS. Below one pixel it is drawn sharp.

Inside a transform these rules apply before it.

The two painters are **not expected to give equal pixels**: they smooth edges, blur and draw characters with the means of their platform. Equal are the operations, and with them every position and size.

## 3. Layers

A layer is a part a painter can keep as a bitmap and redraw on its own: the shell's own drawing, each node directly inside the shell, the page's own drawing, and each node directly inside the page. A container that clips its children stays in one layer with them. A layer is named after its node.

After each update every layer says whether it differs from the frame before. When the clock moves on by a minute, only the layer with the clock does.

How layers are used on Android is decided with the head unit (session B). The division may change then.

## 4. The same everywhere

`spec/fixtures/themes/minimal-black/expected/` holds the operations of four frames of the fixture theme as text, one operation per line. Every platform has to produce them exactly. A second test builds 300 random themes, changes their data four times each, and compares one fingerprint of all 1,200 frames; it also checks that a scene that followed the changes equals one built from scratch.

A third test draws one page that uses all 17 operations over 400 frames, while values change, a list scrolls and transitions run. Its fingerprint must be the same on every platform too. The reference frames themselves use operations 1 to 4 and 7 only.

After an intended change, the frames are written anew with `./gradlew :engine:jvmTest -Pod.update`. The difference belongs into the review.

## 5. Decided while building

1. Opacity is multiplied into the colours instead of drawing a node to a separate surface first. Overlapping parts of a half-transparent node therefore show through each other. The separate surface is slow on old Android; it can be added later as an explicit property.
2. Strokes lie inside the box.
3. The layers of section 3.
4. Whole numbers in sixty-fourths of a unit. At the head unit's scale of 1 this is finer than any visible difference.
5. The rounding rules of section 2.
