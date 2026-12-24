# OpenDashboard

**[Download the APK](https://github.com/JanRi3D/OpenDashboard/releases/latest)** · [All releases](https://github.com/JanRi3D/OpenDashboard/releases) · [Report a problem](https://github.com/JanRi3D/OpenDashboard/issues) · [OpenAuto](https://github.com/JanRi3D/OpenAuto)

<p align="center">
  <img src="docs/images/logo.svg" width="160" alt="OpenDashboard logo">
</p>

OpenDashboard is a home screen for car radios and tablets running **Android 4.1 or newer**.
It shows your speed, the next turn, music, the weather and your car at a glance.
One tap on the large button starts Android Auto.

It comes in English and German, has no ads and needs no account. The APK is about 0.4 MB.

> [!NOTE]
> Version 2 is new. It has run on emulators with Android 4.1 and 17 and in one parked car with an ADAYO radio, but hasn’t been tried on the road yet.

[Screenshots](#screenshots) · [Getting started](#getting-started) · [Connect your car](#connect-your-car) · [Make it yours](#make-it-yours) · [Troubleshooting](#troubleshooting) · [Known issues](#known-issues) · [Building](#building)

## Screenshots

<img src="docs/images/driving.png" width="1280" alt="Home screen while driving by day, with the speed, the next turn, range, weather and music, and climate, apps and the trip in the bar below">

<table>
  <tr>
    <td width="50%"><img src="docs/images/parked.png" alt="Home screen while parked at night, with a large clock and the weather of the next hours"><br>Parked, at night</td>
    <td width="50%"><img src="docs/images/round.png" alt="Home screen with a round speedometer, the next turn and the range"><br>The arrangement “Round”</td>
  </tr>
  <tr>
    <td><img src="docs/images/climate.png" alt="Climate with temperatures, fan, seat heating and where the air goes"><br>Climate</td>
    <td><img src="docs/images/reversing.png" alt="Reversing, with the parking sensors drawn behind the car and the words Very close"><br>Reversing</td>
  </tr>
  <tr>
    <td><img src="docs/images/car.png" alt="Car page with range, tyres, doors, gear, temperatures and warnings"><br>Your car</td>
    <td><img src="docs/images/look.png" alt="Settings for the look, with time of day, four arrangements and three accent colours"><br>Settings for the look</td>
  </tr>
</table>

The values in these pictures are examples.

## Getting started

1. Download the APK on the radio, or bring it along on a USB stick, and install it while parked.
2. Open OpenDashboard, tap **Use it from now on** and choose it as your home screen.
3. Set up the rest whenever you like. The first page leads to your apps, your car, the weather and
   a saved backup. Later, you find all of it under **Settings**.

**Android Auto:** Install [OpenAuto](https://github.com/JanRi3D/OpenAuto) on the same radio. The large
button then starts it, and the next turn appears on the home screen. To start it together with the
car, turn on **Settings › General › Start Android Auto by itself**.

**Music:** OpenDashboard shows and controls what other apps play. From Android 4.4 on, turn on
**Settings › General › Show what is playing** and allow the access to notifications.

**Coming from version 1:** Install version 2 over it. Your old settings aren’t taken over. The old
code is on the branch [`v1`](https://github.com/JanRi3D/OpenDashboard/tree/v1).

## Connect your car

Open **Settings › Car data**. You can combine the three sources. If several know the same value, the
upper one counts.

| Source | What you get | What you need |
| --- | --- | --- |
| **The radio itself** | Speed, engine speed, gear, range, fuel, doors, climate, warnings and parking sensors. Climate, seats, light, windows, mirrors, locks and cameras can also be used. | A radio by ADAYO with the software `HM4Q02D` ([details](docs/adayo.md)). Other radios need a small [translator app](docs/car-interface.md). |
| **OBD adapter** | Speed, engine speed, fuel, consumption, coolant, oil, 12-volt battery and the number of fault codes. It only reads. | An ELM327 adapter with Bluetooth or Wi-Fi |
| **Position** | Speed | A radio with GPS |

What appears depends on your car. Values it doesn’t report aren’t shown.

**OpenDashboard changes nothing in the car until you allow it.** After that, everything can also be
used while you drive, windows and mirrors included, so look before you tap. Only saved seat positions
need Park, and setup tests need a stop. What you see depends on what the radio reports.

On ADAYO radios, open **Settings › Car data › This car › CanService reader** while parked to see
the [raw service fields](docs/adayo.md#canservice-reader). Choose a group and tap **Changes** to
see which readings changed when you used a control in the car.

**The radio’s climate window:** Whenever the climate changes, ADAYO radios slide a window of their own
over the screen. You can switch it off under **Settings › Car data › This car**. Switch it on again
before you remove OpenDashboard, or it stays off.

## Make it yours

- **Look:** Choose one of four arrangements and an accent colour under **Settings › Look**. The colours follow the time of day.
- **Apps:** Tap an empty place in the bar to add an app, a folder or a shortcut. Hold it to change it.
- **Values:** Decide what stands where under **Settings › Home screen**.
- **Profiles:** Each one has its own apps, look and units.
- **Themes:** Open an `.odtheme` file under **Settings › Themes**, or write your own with the [theme format](docs/theme-format.md).
- **Backup:** Save everything in one file under **Settings › Backup**, on the radio or a USB stick.

Nothing can be rearranged while the car moves.

## Troubleshooting

- **You can’t find the settings:** Hold three fingers on the screen for a second. That works everywhere.
- **OpenDashboard or a theme stopped twice in a row:** The rescue screen opens. It brings back the
  built-in theme, opens your apps and Android’s settings, or gives the home screen back to another app.
- **Something else is wrong:** Save a report under **Settings › Diagnostics** and attach it to an
  [issue](https://github.com/JanRi3D/OpenDashboard/issues). It contains the names of your apps and
  what the car says, so read it before you share it.

## Privacy

OpenDashboard only goes online for the weather, once you search for a place or have chosen one.
[Open-Meteo](https://open-meteo.com) then learns that place, to about a kilometre, and your IP address.
It is asked about twice an hour. Up to Android 4.4 this connection isn’t encrypted.

## Known issues

- Themes from the [Studio](https://janri3d.github.io/OpenDashboard/) that is online today use an older format. Version 2 can’t open them yet.
- On ADAYO radios, OpenDashboard can move the windows but doesn’t show where they stand. Several newer controls haven’t been tried in a car yet. They are marked with a **?** in the [ADAYO notes](docs/adayo.md), and a [recording from a car](docs/adayo.md#a-recording-from-the-car) would help.

## Building

Use JDK 21 and Android SDK 36.1. Run these commands from the project root.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows, use `.\gradlew.bat`. The debug and release APKs are signed with different keys, so remove
one before you install the other.

The app is written in Kotlin with plain Android views and no extra libraries. `tools/boards.py` takes
a picture of every page from a connected device.

[Car interface](docs/car-interface.md) · [ADAYO radios](docs/adayo.md) · [Theme format](docs/theme-format.md)

## License

Copyright © 2026 Jan Ried. OpenDashboard uses the [GNU Affero General Public License v3.0](LICENSE).

These parts come from others:

- [Barlow](https://github.com/jpt/barlow) by the Barlow Project Authors, under the [SIL Open Font License 1.1](app/src/main/assets/fonts/OFL.txt). The bundled files are a smaller version, made with [`tools/fonts.py`](tools/fonts.py).
- Some icons follow [Lucide](https://github.com/lucide-icons/lucide/blob/main/LICENSE) (ISC), [Feather](https://github.com/feathericons/feather/blob/main/LICENSE) (MIT) and [Material Icons](https://github.com/google/material-design-icons/blob/master/LICENSE) (Apache 2.0).
- The colour tables for the cabin light on ADAYO radios, in [`AdayoCar.kt`](app/src/main/java/me/ri3d/dashboard/live/AdayoCar.kt), come from the maker’s own settings app.
- The [Kotlin standard library](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt), under the Apache License 2.0.
- Weather data by [Open-Meteo](https://open-meteo.com/en/license) and place names by [GeoNames](https://www.geonames.org), both under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

Android Auto is a trademark of Google LLC. OpenDashboard is independent of Google and of the makers of car radios.
