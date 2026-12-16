# Writing an app for car data

OpenDashboard brings along what works in many cars: a reader for OBD adapters, and the speed from the position. What one particular car knows comes from a separate app. This page shows how to write one. The exact rules are in the [specification](../spec/format/providers.md).

**Read this first.** Find out what a car allows before sending it anything. Reading from the diagnostic socket is usually harmless. Writing to a car's network can set off warnings, drain the battery or move things while somebody drives. Publish commands only if you know what each of them does in every situation, and refuse those that are not safe while driving.

## 1. A complete app

Four files are enough. This one always says 50 km/h, so it runs anywhere. Replace the invented speed before you give it to anyone.

The library is not published yet. Until then an app is built inside a copy of this repository, as here, or with `provider-sdk/` copied into its own. Put the files into a folder such as `integrations/mycar/` and add `include(":integrations:mycar")` to `settings.gradle.kts`.

`build.gradle.kts`

```kotlin
plugins { alias(libs.plugins.android.application) }

android {
    namespace = "com.example.mycar"
    compileSdk { version = release(36) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "com.example.mycar"
        minSdk = 16
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }
}

dependencies { implementation(project(":provider-sdk")) }
```

`src/main/AndroidManifest.xml`. Everybody can bind to the service and gets nothing: the library asks the user first.

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:label="My car">
        <service android:name=".MyCar" android:exported="true">
            <intent-filter>
                <action android:name="me.ri3d.opendashboard.provider.PROVIDE" />
            </intent-filter>
            <meta-data android:name="me.ri3d.opendashboard.provider" android:resource="@raw/provider" />
        </service>
    </application>
</manifest>
```

`src/main/res/raw/provider.json`. The launcher reads it without starting the app.

```json
{
  "interface": 1,
  "id": "mycar",
  "keys": [
    "vehicle.speed",
    { "key": "ext.mycar.boost", "label": "Boost pressure", "quantity": "pressure", "min": 0, "max": 300 }
  ]
}
```

`src/main/kotlin/com/example/mycar/MyCar.kt`

```kotlin
package com.example.mycar

import android.os.Handler
import android.os.Looper
import me.ri3d.opendashboard.provider.Provider
import me.ri3d.opendashboard.provider.State

class MyCar : Provider() {
    private val main = Handler(Looper.getMainLooper())

    private val read = object : Runnable {
        override fun run() {
            set("vehicle.speed", 50 / 3.6)
            set("ext.mycar.boost", 80.0)
            main.postDelayed(this, 200)
        }
    }

    override fun onWanted(wanted: Map<String, Int>) {
        main.removeCallbacks(read)
        if (wanted.isEmpty()) return // Nobody is looking: close the connection to the car.
        state(State.READY)
        read.run()
    }
}
```

## 2. The service

`onWanted` says which values are wanted, and how many milliseconds may pass between two of each. An empty map means that nobody is looking.

| Call | When |
|---|---|
| `set(key, value)` | There is a value. As often as you like and from any thread: the library sends what was asked for, at the pace that was asked for |
| `missing(key, reason)` | There is none. Say why, and never send 0 for "unknown" |
| `confirm()` | For cars that only report changes: everything said last is still true. Every second, while the connection is proven to be there |
| `setWarnings(list)` | All current warnings. An empty list means that there are none, which is different from not knowing |
| `state(state, text)` | How the connection to the car is. The user reads the text |
| `onCommand(command, argument, answer)` | Carry something out, then call `answer` once |

Texts for the user should come from `getString`. From Android 4.2 on it speaks the language chosen in the launcher inside the service, which need not be Android's. A page with settings gets that language in the extra `language` of its intent; `Language.resources` turns it into texts.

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

For the OBD reader there is a simulated adapter with a car behind it. It runs on a computer and needs only Python:

```
python integrations/obd/tools/fake_adapter.py
```

In an emulator, choose the Wi-Fi adapter with the address `10.0.2.2` and port 35000. Typing `fault`, `off` and `on` turns on the fault light or switches the ignition.

## 5. The OBD reader

`integrations/obd/` contains two sources. They are part of the launcher's APK, so there is nothing to install, and connecting them needs no question. Apart from that they are sources like any other: they run in a process of their own, use the same library and may fail without harming the launcher. A larger example than the one above.

**OBD adapter** reads up to 20 values through an ELM327 adapter, by Bluetooth or Wi-Fi. Which ones depends on the car: it asks the car first what it knows. It sends only the questions for current values and for stored fault codes (services 01 and 03). It cannot clear fault codes or change anything.

**Speed from the position** takes the speed from GPS, for cars that tell nothing. The launcher has the permission for the position only because of this source. Since Android 6 the user is asked for it on the page that opens after connecting this source, not before.

What it cannot do:

- Adapters that only know Bluetooth Low Energy.
- Doors, tyres, climate and most other comforts. They are not part of OBD-II; they need an app for the particular car.
- Head units that keep their Bluetooth to themselves. There an adapter with Wi-Fi can help.
