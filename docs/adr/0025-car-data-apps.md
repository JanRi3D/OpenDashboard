# 0025 — How car data apps and the launcher work together

- Status: Provisional. Chosen while building, open for review
- Date: 2026-12-16
- Builds on: [0006](0006-extension-model.md), [0011](0011-data-keys-and-value-status.md), [0014](0014-one-repository.md), [0020](0020-launcher-runtime-without-service.md)
- Changes: the last consequence of 0006, which expected an app to recognise "an approved OpenDashboard build"

## Context

Record 0006 decided that car data comes from separate apps over a published interface. It left open how the two find each other, who may talk to whom, and what happens when one of them misbehaves. The interface will be used by apps this project does not control, on Android versions from 4.1 to the current one, in a car.

## Decision

**Finding.** An app offers a service with a fixed intent and a file that describes its values and commands. The launcher reads the file without starting the app. Standard names mean the same everywhere and are only listed; own names start with `ext.<id>.` and are described.

**Two permissions, both given by the user.**

- *The app asks whether the launcher may use it.* The question is part of the library, so an app cannot forget it. Android names the caller, and the app remembers the key the caller is signed with. Any launcher can be allowed, not only builds of this project.
- *The launcher asks before a theme sends its first command through an app.* The answer counts for this theme file and this app. Another version of the theme asks again.

The launcher also remembers the key of every connected app. An app of the same name signed by somebody else counts as not connected and inherits nothing.

**The interface** is AIDL in which every call returns at once (`oneway`), with numbers and texts only, and fixed call numbers. An app that hangs cannot hold up the launcher, and there is nothing in a message that has to be unpacked into objects.

**Pace.** The launcher says which values it wants and how often: those on the page in sight quickly, those on other pages slowly, none when it is not on the screen. After 90 seconds out of sight it lets go of the apps. Speed and warnings are always asked for, because the launcher itself needs them.

**Trust.** Every value is checked for type, range and age. Texts are shortened and lose characters that rearrange what stands around them. More than 400 messages a second end the connection for a while.

**Several apps can know the same value.** The first in the user's order that has a current value counts.

**Old values** are drawn at half strength by the engine, in every theme. A theme author cannot forget it.

**No service.** Record 0020 asked to reconsider one here. Connections are only wanted while the launcher is on the screen, and 90 seconds bridge a change between its screens, so the object in the process is still enough.

**While driving.** Above walking pace the launcher does not let anybody rearrange the dashboard. Whether a command is safe is decided by the app, which knows the car. A critical warning is shown on every page whose theme does not show warnings; one tap puts it away.

**What ships in this repository:** the library (`provider-sdk/`), an example with invented values, and an app for ELM327 adapters and GPS. Both are cars in general, not one model; integrations for one model stay separate, as record 0014 says. The OBD app only reads. It never clears fault codes.

## Alternatives considered

- **A permission in the manifest, checked by Android:** up to Android 5 whichever app is installed first defines what it means, so a hostile one could define it as harmless.
- **A signature of this project as the condition:** closes the door to everybody who builds the launcher themselves, and to other launchers.
- **A content provider or broadcasts:** every app on the device could listen, or each value would cost a file access.
- **Descriptions sent over the connection:** the launcher would have to start every app just to show a list.
- **Commands as free text to the car:** nobody could say what the user allowed.

## Consequences

- The names and numbers in `Contract.kt` and the two AIDL files cannot change any more once others have built on them. The package name `me.ri3d.opendashboard.provider` is among them. **It has to be settled together with the application id** ([0015](0015-application-identity.md)) before the library is published.
- An app whose signing key changes has to be connected again.
- Connections and permissions belong to the device. They are not part of a profile or a backup.
- An app's own names and messages appear in the language of the device, not in the one chosen in the profile.
- Adapters that only know Bluetooth Low Energy do not work; they need Android 4.3 and differ from one maker to the next.
- Nothing of this has been tried on a real car, adapter or head unit.
