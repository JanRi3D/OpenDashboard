# Head-unit session B

Second session at the head unit for [Phase 0](../../docs/blueprint/06-phase-0-plan.md). It supplies the numbers only the unit can give: how fast the shared engine is on it (spike 0.2), how the text looks on its panel (spike 0.3), and whether drawing is fast enough (spike 0.4). Plan one to two hours.

**Do everything with the vehicle parked.** Nothing here changes the unit: the three apps only draw, measure and write result files, and can be uninstalled afterwards.

## What you need

- A USB stick with the three files from the kit:
  - `od-engine-bench.apk`
  - `od-text-card.apk`
  - `od-render-test.apk`
- A phone or camera for the text card. Photograph square-on, close enough that the clock digits fill the frame, without flash.
- Optional: a laptop with `adb`.

Leave the stick plugged in. All three apps write to a folder named `OpenDashboard-probe` on every storage they may write to, including the stick.

## Part 1: engine timing (2 minutes)

1. Install and open **OD engine bench**.
2. It measures by itself for up to a minute. A small sample picture appears at the top; the text below ends with `saved to: …` and `DONE`.
3. Photograph the screen as a backup. The file is `engine-bench.txt`.

## Part 2: text card (15 minutes)

1. Install and open **OD text card**. It draws for a few seconds and ends with `DONE`.
2. Tap the text. The card appears, with a grey line below it saying which variant is on screen. Each tap shows the next of nine variants.
3. For each variant, look first, then photograph. What I need from you is a judgement, not a measurement:
   - Are the thin clock digits clean, or do they look broken, grainy or uneven in thickness?
   - Is the small text (`RANGE`, `FUEL`, the sentence) evenly spaced and sharp?
   - Do any two variants look different to you at normal viewing distance? Which do you prefer?
4. The variants:

   | On screen | What it is |
   |---|---|
   | C | The engine places every character and supplies its outline. The third clock and the right-hand readings use the font's own fixed-width digits. |
   | S | The engine places every character at a whole pixel; Android draws the character. |
   | B | As S, at exact positions. On this Android version it should look the same as S. |
   | A | Android places and draws whole texts. Spacing differs from the others by design. |
   | C, software layer | As C, but drawn by Android's software path and shown as a picture. |
   | C and S at scale 1.0 and 0.8 | The same at smaller sizes. |

   If the card is wider than the screen at the first variants, say so; the smaller ones still fit.
5. The measured pictures are in `OpenDashboard-probe/textcard/` on the stick, with `textcard-results.txt`.

## Part 3: rendering test (10 minutes, twice)

1. Install and open **OD render test**. A dashboard-like test scene appears behind a dark panel.
2. Tap **Run all experiments** and take your hands off the screen. For about three minutes the scene changes, parts of it move, it stands still for a full minute, and at the end the app closes and reopens itself five times. That is all intended.
3. When the panel returns with `Finished`, photograph the top of it.
4. Tap **Run again** for the second run. Two runs show how much the figures vary.
5. Cold start after a restart of the unit, three times: restart the unit (ignition off and on, or its own restart), open **OD render test**, wait for the scene, and close it again with Back. Each opening adds a line `E1 start …` to the result file. No need to tap Run.

The file is `render-results.txt`; the pictures `render-scene-A.png`, `-S.png` and `-C.png` show what was drawn.

While the experiments run, please watch once and tell me:

- During the short tile animation and the page change near the end of each block, did the movement look smooth or did it stutter?
- Did anything flicker, or appear in the wrong place?

## If the unit has `adb`

Not required. If it is available, one true screenshot per text variant replaces the photographs for measuring (the photographs are still what your judgement is based on):

```
adb shell screencap -p /sdcard/od-text.png
adb pull /sdcard/od-text.png
```

## When you are done

1. Uninstall the three apps, or leave them if a third session is likely.
2. Copy the stick's `OpenDashboard-probe` folder to `device-dumps/session-b/` in the repository folder, add your photos and notes, and tell me it is there.

## What the apps record, and what they do not

Device model, Android version, screen size, graphics chip name, memory limits, and the timings. No serial numbers, no network details, no list of installed apps. Nothing is sent anywhere.
