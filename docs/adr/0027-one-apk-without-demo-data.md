# 0027 — One APK with the OBD reader inside, and no demo data

- Status: Provisional. The goal was set by the project owner, the way there was chosen while building and is open for review
- Date: 2026-12-16
- Supersedes: the simulated flag and the demo badge in [0011](0011-data-keys-and-value-status.md); the demo badge in [0007](0007-fixed-system-screens.md); demo data in [0016](0016-vehicle-data-after-mvp.md); in [0025](0025-car-data-apps.md) the section "What ships in this repository" and the consequence about the language of an app's texts
- Builds on: [0006](0006-extension-model.md), [0014](0014-one-repository.md)

## Context

The project owner asked on 16 December 2026 for a cleanup: no demo data, only one APK, and that one really small. Until then there were three: the launcher (879 KB), an app for OBD adapters and the position (92 KB), and an example app with invented values. The launcher also had a demo mode.

## Decision

**No invented values in the APK.** Demo mode, the example app, the mark for simulated sources and the yellow badge are gone. Without a car the launcher says that there is no value. The Studio still needs something to show in its preview; its sample values (`SampleData` in the engine) are used by the Studio and the tests, and the launcher's build leaves them out.

**One APK.** The OBD reader is a library module that is packed into the launcher's APK. It is still no part of the launcher:

- It runs in its own process, `:car`. If it crashes or hangs, its values grow old and the launcher goes on.
- It speaks through the same interface as any other source. The launcher's code does not refer to it; it finds it like an app from outside.
- It is not exported. Nobody else can reach it.
- Connecting it needs no question. The question protects one app from another, and here there is only one.

**Other apps can still add car data.** The interface, its library and the protections of record 0025 stay. Data from one particular car still comes from an app of its own.

**The language goes along.** The launcher tells each source which language the user chose, and the library answers in it. Built-in sources would otherwise speak another language than the page they stand on.

**Small by these means:**

- The default theme and the launcher's own screens are packed as plain files; what both need, mainly fonts, is there once. An exported default theme is still the same file as a packed one, byte for byte.
- The built-in fonts keep every letter and sign and their kerning. Ligatures, other variants of a letter, separate accents and names of glyphs are gone, which the engine never uses or nobody types. The complete fonts stay in `spec/fixtures/fonts`; `tools/fonts/small_fonts.py` makes the small ones.
- One icon in one size, besides the drawn one for Android 8 and later.
- The compiler removes names, unused code and checks of parameters that cannot fail.

## Alternatives considered

- **The OBD reader in the launcher's process:** some kilobytes less, but a fault in it would take the home screen with it.
- **Leaving it out:** smaller still by about a tenth, and no car data without writing an app.
- **Leaving out the kerning or the thin font weight:** would save about 20 KB and be visible on every page.
- **Keeping demo mode in debug builds:** two ways to get values, one of which nobody would maintain.

## Consequences

- The launcher's APK now declares the permission for the position. On Android 6 and later the user is asked only after choosing the source that needs it; up to Android 5 the list at installation shows it.
- A letter followed by a separate accent, instead of the one accented letter, is drawn with a font of the device. Themes bring their own fonts and are not affected.
- The music and car modules can only be judged with values in the Studio, with a simulated adapter, or with the real thing.
- An app with its own settings page gets the language in the intent as well; whoever ignores it shows the device's language.
