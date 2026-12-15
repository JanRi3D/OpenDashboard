# 0017 — How the MVP is accepted

- Status: Accepted. **The pixel tolerance is set in Phase 0.**
- Date: 2026-12-15
- Blueprint: question Q8 ([roadmap 3](../blueprint/05-roadmap.md#3-first-major-acceptance-test))

## Context

The brief defines a 15-step acceptance test for the first major milestone. Step 12 asks to "verify that the result matches the browser preview". A browser and an Android device use different graphics stacks and different panels, so identical pixels are not achievable, and "matches" needs a testable meaning.

## Decision

- The MVP is accepted when all 15 steps pass on **the reference head unit** and on **one current Android device**, and the run is recorded.
- "Matches the browser preview" means both of:
  1. The display list computed on the device and in the Studio for the same theme, viewport and data is **identical**.
  2. A screenshot of each agrees within a pixel tolerance, with no element displaced by more than one device pixel.
- The tolerance is defined and calibrated in Phase 0 (spike 0.3), in a way that excludes anti-aliasing and differences inside glyphs. It is then recorded here.
- Differences caused by the head unit's panel (colour, gamma, brightness) are outside the test.

## Alternatives considered

- **Pixel-identical output:** would require the same graphics library on both sides, excluded by 0001 and 0002.
- **Visual judgement only:** not repeatable and not automatable.

## Consequences

- The display-list comparison is the strict check and runs automatically for every change.
- The screenshot comparison is the looser check; its tolerance must be tight enough to catch misplaced or missing elements.
- Acceptance needs physical access to the head unit.
