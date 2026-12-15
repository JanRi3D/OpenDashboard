# Layout

Draft for format version 1. Design: [theme format 6](../../docs/blueprint/02-theme-format.md). Code: `engine/src/commonMain/kotlin/org/opendashboard/engine/scene/BoxLayout.kt`.

How every node gets its box. Lengths are in design units: pixels at the reference size of the active screen class.

## 1. Screen class and scale

The first class whose `when` holds is used. A condition can ask about `aspect` (width divided by height), `width` and `height` in device pixels.

    scale  = min(screenWidth / referenceWidth, screenHeight / referenceHeight)
    layout area = screenWidth / scale by screenHeight / scale

If no class matches, the first one is used at its reference size, scaled to fit, with bars around it.

## 2. Sizes

| `width`, `height` | Result |
|---|---|
| a number or a number token | that many units |
| `"50%"` | a share of the parent's inner size; in a grid, of the cell's width. In a parent that hugs on that axis it counts as 0 for the parent's size. A `free` parent then gives it its share of the result; in a row, column or grid it stays 0 |
| `"hug"` | as large as the content |
| not given | see below |

Without a size, the first of these that applies:

1. In a `free` parent: `left` and `right` (or `top` and `bottom`) are both given, and the node reaches from one to the other.
2. `aspect` is given: the height is the width divided by it. If only the height is given, the width is the height times it.
3. The node has no content to take a size from (`shape`, `progress`, `pageHost`): it fills the parent in a `free` layout, and the cross direction of a row or column. Along a row or column its size is 0.
4. Otherwise it hugs its content.

`minWidth`, `maxWidth`, `minHeight`, `maxHeight` are applied last. If they contradict each other, the minimum wins.

A hugging frame is as large as its children need, plus its padding. In a `free` layout a child needs its size plus its distances from the edges; a centred child needs its size plus twice its offset. A child whose size depends on the hugging parent is sized again once the parent's size is known, so a bar without a width becomes as wide as the text above it.

`use`, `slot` and `pageHost` hold one child. If the holder has a size, the child gets it; otherwise the holder takes the child's.

## 3. Free

The default. `left`, `right`, `top`, `bottom` are distances from the parent's padding edge and may be negative or percentages. `centerX` and `centerY` are offsets from the centre. Without any of them a node sits at the top left.

On each axis, a centre together with an edge, or both edges together with a size, is an error.

## 4. Row and column

Children follow each other with `gap` between them.

- **`grow`** shares out what the other children and the gaps leave, by weight. If nothing is left, such a child has size 0. In a parent that hugs on that axis there is nothing to share, and the child keeps its own size.
- **`justify`** places the children along the direction: `start`, `center`, `end`, `between`. `between` puts the first and last child at the ends, with at least `gap` in between.
- **`align`** places them across it: `start`, `center`, `end`, `stretch`, and in a row `baseline`. `stretch` applies to children without a size of their own in that direction.
- Children that need more room than there is run over the end. Nothing shrinks and nothing wraps.
- Position properties (`left`, `centerX` and so on) have no effect on the children and are reported as a warning.

The baseline of a text is that of its first line, the baseline of a frame that of its first shown child. A node without text stands with its lower edge on the baseline.

## 5. Grid

`columns` (1 to 64) columns of equal width, filled row by row, with `columnGap` and `rowGap`, which default to `gap`. A child without a width spans its column. A row is as high as its highest child; children sit at the top left of their cell. In a grid that hugs its width, each column is as wide as the widest child.

## 6. Hidden nodes

A node whose `visibleWhen` does not hold takes no space and leaves no gap, in any layout.

## 7. Numbers

Layout uses 64-bit floating point and only adds, subtracts, multiplies, divides and compares. These operations are defined exactly, so every platform gets the same boxes to the last bit.

## 8. Bounded work

Sizing a node twice on many nested levels would multiply. A layout run therefore sizes at most 1,000 plus 20 times the number of nodes; after that, nodes keep the first size they got. 300 random themes of up to six levels stay below this bound. A theme built to exceed it gets a wrong layout instead of a frozen screen.

## 9. Decided while building

Not in the blueprint; stated above as if settled, listed here for review.

1. The blueprint says that exactly two values are given per axis. Here fewer are allowed, and section 2 says what then happens.
2. Percentages do not count towards the size of a hugging parent.
3. Shapes, levels and the page host fill; everything else hugs.
4. `grow` is written in the `box`.
5. Rows and columns run over instead of shrinking their children.
6. Grid columns have equal widths, and children sit at the top left of their cell.
7. The bound in section 8.
