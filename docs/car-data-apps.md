# Writing an app for car data

OpenDashboard knows nothing about any car. What a car knows comes from separate apps. This page shows how to write one. The exact rules are in the [specification](../spec/format/providers.md).

**Read this first.** Find out what a car allows before sending it anything. Reading from the diagnostic socket is usually harmless. Writing to a car's network can set off warnings, drain the battery or move things while somebody drives. Publish commands only if you know what each of them does in every situation, and refuse those that are not safe while driving.

## 1. Start from the example

`integrations/demo-provider/` is a complete app in one Kotlin file. It invents its values, so it runs anywhere.

1. Copy the folder, give it another name in `settings.gradle.kts` and another `namespace` and `applicationId`.
2. In `res/raw/provider.json` choose an `id` of your own, remove `simulated`, and list what your app can deliver.
3. In the service, replace the invented values by real ones.

The library is not published yet. Until then an app is built inside a copy of this repository, or with `provider-sdk/` copied into its own.

## 2. The service

```kotlin
class BusProvider : Provider() {
    override fun onWanted(wanted: Map<String, Int>) {
        // Empty: nobody is looking. Close the connection to the car.
        // Otherwise read these, each at most every so many milliseconds.
    }

    private fun onMessageFromTheCar(kmh: Double) = set("vehicle.speed", kmh / 3.6)
}
```

| Call | When |
|---|---|
| `set(key, value)` | There is a value. As often as you like and from any thread: the library sends what was asked for, at the pace that was asked for |
| `missing(key, reason)` | There is none. Say why, and never send 0 for "unknown" |
| `confirm()` | For cars that only report changes: everything said last is still true. Every second, while the connection is proven to be there |
| `setWarnings(list)` | All current warnings. An empty list means that there are none, which is different from not knowing |
| `state(state, text)` | How the connection to the car is. The user reads the text |
| `onCommand(command, argument, answer)` | Carry something out, then call `answer` once |

Units are fixed: metres per second, metres, °C, kilopascals, and 0 to 1 for percentages. The launcher converts them.

Beyond the values in [data-keys](../spec/format/data-keys.md) an app can offer its own, under `ext.<id>.`. Users can put them on their dashboard by tapping them on the app's page in the launcher, in every theme that has a place for picked values.

## 3. What to take care of

- **The battery.** When `onWanted` gets an empty map, let go of everything. If the car does not answer, ask less and less often.
- **The process can end at any time.** Keep the settings on disk and start from nothing.
- **Head units are slow.** Read only what is wanted.
- **The car's main network is not yours.** Whatever the app does, the car has to go on working as if it were not there.
- **Safety.** A dashboard is never the only place for something that matters. The instruments of the car remain the ones to trust.

## 4. Try it

Install the launcher and your app, then: Settings → Car data → your app → **Connect**. The page shows every value as the launcher gets it, also those no theme uses. `adb logcat -s OpenDashboard` says why something was refused.

Pull the plug: stop the app in Android's settings while the launcher is on the screen. The values should turn pale at once and come back by themselves.

For the OBD app there is a simulated adapter with a car behind it. It runs on a computer and needs only Python:

```
python integrations/obd/tools/fake_adapter.py
```

In an emulator, choose the Wi-Fi adapter with the address `10.0.2.2` and port 35000. Typing `fault`, `off` and `on` turns on the fault light or switches the ignition.

## 5. The OBD app

`integrations/obd/` contains two sources.

**OBD adapter** reads up to 20 values through an ELM327 adapter, by Bluetooth or Wi-Fi. Which ones depends on the car: it asks the car first what it knows. It sends only the questions for current values and for stored fault codes (services 01 and 03). It cannot clear fault codes or change anything.

**Speed from the position** takes the speed from GPS, for cars that tell nothing.

What it cannot do:

- Adapters that only know Bluetooth Low Energy.
- Doors, tyres, climate and most other comforts. They are not part of OBD-II; they need an app for the particular car.
- Head units that keep their Bluetooth to themselves. There an adapter with Wi-Fi can help.
