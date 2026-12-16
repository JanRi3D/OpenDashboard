# Alpha 0.1.0: what exists and what has been shown

State: 16 December 2026. Plan: [roadmap](../blueprint/05-roadmap.md). Earlier: [Phase 0](phase-0.md), [engine core](phase-1.md).

**Launcher, theme engine, default theme and Studio exist and work together. The whole way from the acceptance test has been walked on emulators and in a desktop browser. Nothing has run on the head unit yet, so the MVP is not accepted.** Since 16 December values can come from a car; this has only been tried with a simulated one ([section 4](#4-car-data-phase-6)). Since the same day the Studio also makes modules, rules, palettes and layouts for other screens, and there are three themes ([section 5](#5-studio-2-phase-7)). A cleanup on the same day left one APK and no demo data ([record 0027](../adr/0027-one-apk-without-demo-data.md)).

The project owner asked on 15 December 2026 to go on building before the two head-unit sessions. The roadmap warns against that: no phase should rest on something an earlier phase was to measure. Section 6 names what a session can still overturn.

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
| Launcher (`app/`) | Home screen, start after boot, apps with search and favourites, shortcuts, folders, entries inside apps, own names and pictures for apps, profiles, backup and restore, weather, swiping between pages, music control, connections, day and night, units, English and German, theme import and export, fallback after crashes, rescue screen, diagnostics, car data. **One APK of 346 KB with everything in it**, no libraries beyond Kotlin's own |
| Car data (`provider-sdk/`, `integrations/`) | The reader for ELM327 adapters and GPS, built into the launcher's APK and running in its own process; the interface and library for other apps |
| Themes | Minimal Black, Night Flight and Classic Dials, each with Home, Music, Vehicle and Climate for ultrawide, wide and tall screens (`themes/`). Only the first is built into the launcher; the launcher's own screens are a theme as well (`app/src/main/system/`) |
| Studio (`studio/`) | Everything marked for the MVP in [03-studio.md](../blueprint/03-studio.md#5-scope-by-release), and most of what it marks for later ([section 5](#5-studio-2-phase-7)). 250 KB compressed |
| Tool (`tools/odtheme-cli/`) | Checks, packs, unpacks and describes themes |
| Specification (`spec/`) | Documents, packages, layout, expressions, text, display list |
| [Guide](../guide.md) | Installing, setting up, making a dashboard, connecting a car, getting out of trouble |
| [Theme guide](../theme-guide.md) | Designing a theme with modules of its own, without writing code |
| [Author guide](../car-data-apps.md) | Writing an app for car data |

Against the roadmap:

| Phase | State |
|---|---|
| 0 Measurements | Open: sessions A and B at the head unit |
| 1 Format and engine | Built. Missing: JSON Schema, the set of about thirty conformance fixtures, pictures compared in CI |
| 2 Launcher | Built, with the isolated image decoder ([0023](../adr/0023-pictures-decoded-in-an-isolated-process.md)). Open: everything that needs the head unit |
| 3 Studio | Built and [online](https://janri3d.github.io/OpenDashboard/) |
| 4 Round trip and alpha | Shown on emulators. Open: real devices, publishing |
| 5 Complete launcher | Mostly: lists, scrolling, text input, gauges, palettes and accents, slots on the device, favourites, translations, portrait, folders, own names and pictures, profiles, swiping, backup, weather. Missing: comparing the other reference screens |
| 6 Car data | Built, see section 4. Missing: the app for the owner's own car, which needs session A |
| 7 Studio 2 | Built, see section 5. Missing: WOFF2 fonts, conformance fixtures, a human designer who tries the guide |
| 8–10 | Not begun |

## 3. Results

| Check | Result |
|---|---|
| Engine tests | 167 on the JVM, 164 under Node 26, all pass |
| Same drawing everywhere | Four reference frames, 1,200 random frames, and 400 frames of a page in motion that uses all 17 operations are identical on the JVM and in JavaScript |
| Launcher unit tests | 49 pass. One of them runs every page of the default theme on eight screen shapes, with and without a car |
| Car data library and OBD reader | Unit tests pass, the reader's against a simulated adapter |
| Android lint | 0 errors in all four parts |
| Studio tests | 100 unit tests pass, and 30 browser tests in Chrome, also with the browser slowed to a quarter. 29 of them ran in Edge as well. Three more write files for the launcher. One test failed in the first of many runs in Edge, while the page was still loading; 132 repetitions passed |
| Undo | 40 random sequences of 40 steps over every editing command are undone and redone exactly. 400 sequences were run once by hand |
| A theme that crashes | With real crashes, caused on purpose in a debug build, on both emulators: the launcher goes back to the theme before it or to the built-in one, and to the rescue screen if that fails too. No tap is needed, and it stays the home screen |
| A fresh copy of the repository | Builds and passes all steps of the CI workflow on this computer |
| Three-finger gesture | Shown by a device check on both emulators: two fingers do nothing, a short touch does nothing, holding opens the menu |
| Pictures in the isolated process | Shown by a device check on both emulators: it has no rights, returns the picture unchanged, makes large ones smaller, and damaged files do no harm |
| Weather | Real answers from the service on both emulators, encrypted on Android 17 and unencrypted on 4.1 |
| Backup | Saved on Android 17, the app's data erased, restored completely there and on Android 4.1 |
| Refusing themes | A changed file in a package is refused on the device; a theme without a way to the settings cannot be used |

The device check also runs on the head unit:

```
./gradlew :app:installDebug :app:installDebugAndroidTest
adb shell am instrument -w me.ri3d.opendashboard.test/me.ri3d.opendashboard.DeviceChecks
```

### Found by these checks on 16 December

These checks, and walking through every screen on both emulators, found faults. They are corrected:

- After a crash, Android 4.1 showed a message that waits for a tap, and took the home button away from the launcher. The earlier check had only written the note of a crash by hand and could not see this.
- After a restored backup, Android 8 and later no longer knew shortcuts into apps. The launcher now reports them again; those that Android has discarded have to be chosen anew.
- An update of the launcher counted as a failed start, so that three updates in a row could end on the rescue screen.
- Characters missing from a theme's font, such as the non-breaking hyphen, were drawn with a wrong spacing.
- Profiles and themes were removed with a single tap. The launcher now asks first.
- In the Studio a module could be put into itself, which made the theme unusable until undone.
- Replacing a module by one with required parameters, such as a shortcut, left them empty, and the theme could not be exported.
- A checkout on Windows changed line endings, so that the packed default theme differed from computer to computer.

To make a theme fail on purpose, see `Fault.kt` in the launcher.

## 4. Car data (Phase 6)

How it works: decision records [0025](../adr/0025-car-data-apps.md) and [0027](../adr/0027-one-apk-without-demo-data.md). The acceptance criteria of the roadmap, shown on emulators with Android 4.1 and Android 17. Most of the walk on 17 used debug builds, that on 4.1 mostly release builds; the final release builds were installed and started on both. The walk was made when the OBD reader was still a separate app and there was an example app with invented values. After the cleanup these were shown again with the release build: connecting and values on both, the language on 17, and ending the reader's process on 4.1:

| Criterion | Result |
|---|---|
| Without an app, car modules say that nothing is available, and nothing else changes | Shown, and checked by a unit test for the home screen |
| An app brings values | Shown on both, after the cleanup with the complete app printed in the [author guide](../car-data-apps.md), built from that text |
| Killing an app's process makes its values old, and they come back | Shown on both: pale at once, back by themselves within seconds |
| A theme cannot send a command without approval | Shown on both. Declining sends nothing; after allowing, later ones go directly |
| Live values of the owner's car | **Open.** Needs the head unit |

Also shown:

- The OBD reader with a simulated Wi-Fi adapter: connecting, 18 values, fault light, ignition off and on, a wrong address.
- Speed from simulated GPS, also as a replacement when the adapter falls silent.
- Four hostile apps, part of the device check: one that never stops talking, one that sends nonsense, one that hangs and one that crashes. None of them harms the launcher in this check. A harsher attempt does, see below.
- An app with the same name but another signature gets nothing.

Found by these checks and corrected:

- A list nested a hundred thousand levels deep ended the launcher. The same was possible with a backup file and with a forged weather answer.
- An app signed by somebody else, once connected by the user, would have inherited the permission to send commands from the app whose name it took.
- The OBD reader could not start its settings on Android 4.1.
- A mistyped Wi-Fi address kept the reader looking for a long time. It is now refused at once.
- If Android refused a single message because another app had filled the launcher's inbox, the library took the launcher for gone and stayed silent. It now sends the message again.
- Pressing Home instead of Back on an app's settings page lost the connection just allowed.
- An app that had forgotten the launcher could not be asked again without disconnecting it first.

**Known limit: an app that floods on purpose can restart the launcher.** The launcher stops listening after 400 messages in a second, but Android offers no way to take the line away from the app. An app that goes on with six threads, and is kept alive by something else, fills the space in which Android's own messages to the launcher wait. Android 17 then took the launcher for dead and restarted it; after several times the launcher fell back to the theme before. It came back by itself each time. The user must have installed and allowed such an app. The remedy would be to receive apps from outside in the process of the OBD reader. That should be done before others are invited to write apps.

## 5. Studio 2 (Phase 7)

How module files and differences per screen work: [decision record 0026](../adr/0026-module-files-and-screen-differences.md). The roadmap's features:

| Feature | State |
|---|---|
| Save as module with parameters | Built. A property becomes a setting with one click |
| Module files | Built. Colours, fonts, icons and parts come along; names that mean something else are kept apart |
| Variants per screen, compare board | Built. One switch decides whether a change is for all screens or one kind; seven screens or all palettes side by side |
| Rules and formulas | Built, with suggestions while typing, the result below the field, and units people know |
| Motion | Built: what changes gradually, how things appear, how pages follow each other, speeds with names |
| Fonts and icons | WOFF is converted. **WOFF2 is refused** with advice. For icons the Studio says what it left out |
| Checks | Built: size of targets and texts, contrast in every palette, cut, overlapping or outside the screen, screens without a layout, unused files, colours for the launcher's own pages |
| Templates | Three themes, an empty page, and layouts for new pages |
| Two more example themes | Night Flight (futuristic) and Classic Dials (analog). No pictures, everything is drawn |

Of what the blueprint lists for later, these are not built: handles to turn things on the canvas, a generator for palettes, recorded drives, a timeline for motion, single cuts out of variable fonts, other languages of the Studio itself, and the link to a head unit (Phase 8). Nothing depends on them.

The acceptance criteria:

| Criterion | Result |
|---|---|
| A designer who has not seen the code builds a new theme with a custom module from the guide | **Shown with an AI reader, not yet with a person.** It had only the two guides and the Studio, no code. It built a light and a dark palette and a module of its own with two settings and rules, and used it in a place; the file has no problems and no hints, also by today's stricter checks. See below |
| The three example themes pass validation | Shown: no error and no warning. They are drawn on eight screen shapes, in every palette, with and without data, by tests of the launcher and of the Studio |
| … and conformance | **Open.** The set of conformance fixtures does not exist yet (Phase 1) |

Night Flight and Classic Dials were exported from the Studio, opened on both emulators and looked at. Their figures on a real, slow head unit are unknown, and **they cost more to draw than Minimal Black**: gradients, long paths and needles that turn. Session B should measure them too.

The reader also listed what got in its way. Corrected since, each with a test:

- The usual height of a module had no effect, and a formula could use a module's settings only if one knew their names.
- The hints overlooked a card beyond the edge whose text still fits, and a gauge on top of something. They named a text inside a module where the place had to move, and a click did not always go to the right screen.
- A level filled with data that does not go from 0 to 1, such as a temperature, was simply full. The Studio now writes the range.
- Things dragged from the list were held at the left and the top, whatever was nearest, and so left other screens.
- Rules could only start with one of six ready-made conditions.
- The example themes did not meet the Studio's own advice on a 7-inch screen: buttons and small texts were too small. All three are now free of hints, and tests keep them so.

The guide was corrected as well, and a browser test follows its first chapter step by step. No second fresh reader has tried the corrected guide. Trying it with a designer is still worth more than all of this.

Found while building and corrected, among others:

- The launcher said "not a theme package" when it could not read a file at all.
- Names of palettes, choices and modules stayed English in a German launcher.
- Changing a colour right after adding a palette changed all palettes.
- Things added with a click could lie outside a smaller screen.
- Going back to the list of projects right after a change caused an error in the page. Nothing was lost. Only GitHub's slower machines showed it.

## 6. Not verified

- **The head unit.** Whether its firmware accepts a third-party home screen (session A), and whether drawing is fast enough (session B). Emulator times say nothing about it, so none are given.
- **Car data in a car.** No real adapter, no real car, no Bluetooth connection: the emulators have none. How the many copies of the ELM327 differ is known from descriptions only. Many head units may keep their Bluetooth to themselves.
- **How text is drawn** ([0019](../adr/0019-text-drawn-by-the-platform-for-now.md)). Session B may replace it in both painters. Themes are not affected.
- **Android versions between 4.1 and 17**, in particular the encrypted weather connection on Android 5 to 7.0, which uses certificates of its own.
- **Real music apps**, the access to notifications, and the Bluetooth permission. The music module has been seen with invented values only, now only in the Studio.
- **USB sticks** on a real device, sleep and waking up with the ignition.
- **Firefox and Safari** for the Studio.
- **The release workflow on GitHub.** The checks and the website run there since 16 December; a release of this version has not been made.
- **Reading by a driver.** The roadmap asks for a review of warnings with that in mind before a release.

## 7. Decided while building

For review by the project owner. Changing any of these is still cheap.

- Decision records [0019](../adr/0019-text-drawn-by-the-platform-for-now.md) to [0027](../adr/0027-one-apk-without-demo-data.md).
- The lists "Decided while building" at the end of each [specification](../../spec/README.md) chapter.
- The application id is `me.ri3d.opendashboard`, the fallback of [record 0015](../adr/0015-application-identity.md). **It has to be settled before anyone else gets a build**, because a different id is a different app for Android. The interface for car data apps carries the same name and has to be settled with it.
- The large clock uses digits of natural width, the readings digits of equal width.
- The format knows `exit`, dashed lines and snapping while scrolling, but they have no effect yet and are reported as warnings.
- Studio: the undo history is not kept when the page is closed. "Hidden" in the layers list is a help for editing and is not exported. No rulers.
- The device file holds the names of the apps but not their icons; the Studio draws a letter instead.

## 8. Next

1. Session A, then session B at the head unit.
2. Confirm or replace record 0019, then compare pictures automatically.
3. The application id, and with it the package name of the car data interface.
4. Try the OBD reader with a real adapter. With the results of session A, decide on an app for the owner's car.
5. The acceptance test on the head unit and one current device. After that the format can become 1.0.
