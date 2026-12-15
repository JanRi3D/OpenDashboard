# Alpha 0.1.0: what exists and what has been shown

State: 15 December 2026. Plan: [roadmap](../blueprint/05-roadmap.md). Earlier: [Phase 0](phase-0.md), [engine core](phase-1.md).

**Launcher, theme engine, default theme and Studio exist and work together. The whole way from the acceptance test has been walked on emulators and in a desktop browser. Nothing has run on the head unit yet, so the MVP is not accepted.**

The project owner asked on 15 December 2026 to go on building before the two head-unit sessions. The roadmap warns against that: no phase should rest on something an earlier phase was to measure. Section 4 names what a session can still overturn.

## 1. The acceptance test, step by step

Roadmap section 3 asks for the head unit and one current device. "Shown" here means emulators with Android 4.1 (1920 × 720, like the head unit) and Android 17, and Chrome. The release build was used on both unless noted.

| # | Step | Shown by |
|---|---|---|
| 1 | Install on Android | Both emulators |
| 2 | Load the default theme | Both. It is an ordinary package, checked and packed by the same tool authors use |
| 3 | Open that theme in the Studio | Saved from the launcher with the file dialog (17) and directly (4.1), opened in the Studio without a finding. The saved default theme equals the packed one byte for byte |
| 4–7 | Move the clock, replace a module with the music player, resize it, change colours and text styles | Automated browser test |
| 8 | Assign an installed app to a shortcut | Automated browser test with a device file. Taking the apps over: on Android 4.1 |
| 9 | Preview at different resolutions | Automated browser test, eight sizes |
| 10 | Export | Automated browser test; opening and exporting again gives the same bytes |
| 11 | Import into the launcher | Both, through the system's file dialog on 17 and from another app on 4.1 |
| 12 | The result matches the preview | By eye. The engine's drawing operations are compared automatically between the JVM and JavaScript. **There is no automated comparison of pictures**, and no tolerance, because that depends on how text is drawn (session B) |
| 13 | Shortcuts open apps | On 4.1 |
| 14 | The layout survives a restart | On 4.1, debug build, as the default home screen |
| 15 | Restore the default theme | On 4.1, debug build |

## 2. What exists

| Part | Content |
|---|---|
| Engine (`engine/`) | Packages, theme documents, expressions, fonts and text, layout, all node types of format version 1, motion, display list. The same code in the launcher and in the browser |
| Launcher (`app/`) | Home screen, start after boot, apps with search and favourites, shortcuts, music control, connections, day and night, units, English and German, theme import and export, fallback after crashes, rescue screen, diagnostics. 739 KB, no libraries beyond Kotlin's own |
| Themes | Minimal Black with Home, Music and Vehicle for ultrawide, wide and tall screens (`themes/`); the launcher's own screens are a theme as well (`app/src/main/system/`) |
| Studio (`studio/`) | The MVP column of [03-studio.md](../blueprint/03-studio.md#5-scope-by-release). 203 KB compressed |
| Tool (`tools/odtheme-cli/`) | Checks, packs, unpacks and describes themes |
| Specification (`spec/`) | Documents, packages, layout, expressions, text, display list |
| [Guide](../guide.md) | Installing, setting up, making a dashboard, getting out of trouble |

Against the roadmap:

| Phase | State |
|---|---|
| 0 Measurements | Open: sessions A and B at the head unit |
| 1 Format and engine | Built. Missing: JSON Schema, the set of about thirty conformance fixtures, pictures compared in CI |
| 2 Launcher | Built. Open: everything that needs the head unit. Missing: isolated image decoder ([0020](../adr/0020-launcher-runtime-without-service.md)) |
| 3 Studio | Built. Missing: hosting |
| 4 Round trip and alpha | Shown on emulators. Open: real devices, publishing |
| 5 Complete launcher | Partly: lists, scrolling, text input, gauges, palettes and accents, slots on the device, favourites, translations, portrait. Missing: folders, own icons, several profiles, swiping between pages, backup of the settings, weather, and comparing the other reference screens |
| 6 Car data | Not begun. Every car value says that it is not available; demo values are marked |
| 7–10 | Not begun |

## 3. Results

| Check | Result |
|---|---|
| Engine tests | 154 on the JVM, 151 under Node 26, all pass |
| Same drawing everywhere | Four reference frames, 1,200 random frames, and 400 frames of a page in motion that uses all 17 operations are identical on the JVM and in JavaScript |
| Launcher unit tests | 16 pass |
| Android lint | 0 errors, 8 warnings |
| Studio tests | 38 unit tests pass, and 14 browser tests in both Chrome and Edge |
| Three-finger gesture | Shown by a device check on both emulators: two fingers do nothing, a short touch does nothing, holding opens the menu |
| Refusing themes | A changed file in a package is refused on the device; a theme without a way to the settings cannot be used |

The device check also runs on the head unit:

```
./gradlew :app:installDebug :app:installDebugAndroidTest
adb shell am instrument -w me.ri3d.opendashboard.test/me.ri3d.opendashboard.DeviceChecks
```

## 4. Not verified

- **The head unit.** Whether its firmware accepts a third-party home screen (session A), and whether drawing is fast enough (session B). Emulator times say nothing about it, so none are given.
- **How text is drawn** ([0019](../adr/0019-text-drawn-by-the-platform-for-now.md)). Session B may replace it in both painters. Themes are not affected.
- **Real music apps**, the access to notifications, and the Bluetooth permission. The music module has been seen with demo values only.
- **USB sticks** on a real device, sleep and waking up with the ignition.
- **Firefox and Safari** for the Studio.
- **The workflows on GitHub.** Nothing has been pushed. The Studio's part was run on this computer from a clean installation.
- **Reading by a driver.** The roadmap asks for a review of warnings and demo marks with that in mind before a release.

## 5. Decided while building

For review by the project owner. Changing any of these is still cheap.

- Decision records [0019](../adr/0019-text-drawn-by-the-platform-for-now.md) to [0022](../adr/0022-personal-choices-travel-apart.md).
- The lists "Decided while building" at the end of each [specification](../../spec/README.md) chapter.
- The application id is `me.ri3d.opendashboard`, the fallback of [record 0015](../adr/0015-application-identity.md). **It has to be settled before anyone else gets a build**, because a different id is a different app for Android.
- The large clock uses digits of natural width, the readings digits of equal width.
- The format knows `exit`, dashed lines and snapping while scrolling, but they have no effect yet and are reported as warnings.
- Studio: the undo history is not kept when the page is closed. "Hidden" in the layers list is a help for editing and is not exported. No rulers and no snapping to equal gaps. A node moves to another container through the layers list only.
- The device file holds the names of the apps but not their icons; the Studio draws a letter instead.

## 6. Next

1. Session A, then session B at the head unit.
2. Confirm or replace record 0019, then compare pictures automatically.
3. The application id.
4. The acceptance test on the head unit and one current device. After that the format can become 1.0.
