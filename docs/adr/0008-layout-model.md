# 0008 — Layout by constraint boxes, containers and screen classes

- Status: Accepted
- Date: 2026-12-15
- Blueprint: D8 ([theme format 6](../blueprint/02-theme-format.md#6-layout-and-display-compatibility))

## Context

Designers need free placement, as in a design tool. Head units come in very different shapes: 1024 × 600, 1280 × 720, 1280 × 800, 1920 × 720, 1920 × 1080, 1920 × 1200, ultrawide and portrait. The layout must give one defined result in both the Studio and the launcher.

## Decision

- **Boxes.** On each axis a node gives exactly two of: start edge, end edge, size, centre offset. That yields "pinned left", "pinned right", "stretched" or "centred". Sizes may be numbers, percentages of the parent, or "hug" the content. Minimum, maximum and aspect ratio are optional.
- **Containers.** A frame arranges children freely, as a row, as a column or as a grid. Rows and columns do not wrap in version 1.
- **Design units.** Lengths are pixels at the reference size of the active screen class.
- **Screen classes.** A theme lists classes with a matching condition and a reference size. The launcher picks the first match and computes one uniform scale factor so that the reference fits entirely. The layout runs in the resulting viewport; constraints distribute any extra room.
- **Variants.** A node may override properties per screen class. A page may name a different source per class. Ids stay the same across classes.
- Nothing is scaled non-uniformly.

## Alternatives considered

- **Absolute positions scaled to fit:** simple, but wastes or crops space on other shapes.
- **Full CSS-like flexbox with wrapping:** more expressive, much harder to implement identically twice and to edit visually.
- **Automatic adaptation without designer input:** not credible for free-form layouts.

## Consequences

- Supporting a new screen shape is design work per theme. The Studio shows all listed resolutions side by side and warns about missing coverage.
- The default theme ships `ultrawide` and `wide` classes for the MVP; portrait follows later.
- Layout is a single pass with one defined result, which keeps the engine fast and testable.
