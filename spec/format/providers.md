# Car data apps

How an app tells the launcher what a car knows, and does what a theme asks of the car. The values themselves are in [data-keys](data-keys.md). For a way to build one, see the [author guide](../../docs/car-data-apps.md). Why it is done this way: [decision record 0025](../../docs/adr/0025-car-data-apps.md).

Most apps use the library in `provider-sdk/`, which takes care of sections 3 to 5. They are written down for whoever does without it.

## 1. The service

An app offers one or more sources. Each is an exported service that answers to the intent `me.ri3d.opendashboard.provider.PROVIDE`.

| In the manifest | Meaning |
|---|---|
| `android:label` | The name the user sees |
| `android:description` | One or two sentences about it. Optional |
| `<meta-data android:name="me.ri3d.opendashboard.provider" android:resource="@raw/…">` | The description, section 2 |
| `<meta-data android:name="me.ri3d.opendashboard.provider.SETTINGS" android:value="…">` | Class name of an exported activity with the settings. Optional. The launcher opens it right after the source was connected, and whenever the user asks, with the extra `language` (section 4) |

## 2. The description

A JSON file of at most 512 KB. The launcher reads it from the installed app without starting it.

```json
{
  "interface": 1,
  "id": "bus",
  "keys": [
    "vehicle.speed",
    { "key": "ext.bus.boost", "label": { "en": "Boost pressure", "de": "Ladedruck" }, "quantity": "pressure", "min": 0, "max": 300 }
  ],
  "commands": [
    "vehicle.climate.fan.set",
    { "key": "ext.bus.trip.reset", "label": "Start the trip again" }
  ]
}
```

| Field | Meaning |
|---|---|
| `interface` | 1 |
| `id` | 2 to 24 small letters and digits, beginning with a letter. All own names begin with it |
| `keys` | What it can deliver. A name from [data-keys](data-keys.md), or an object for an own value |
| `commands` | What it can do. A name from data-keys with `.set` after it, for numbers and for true or false; or an object for an own command |

At most 1,000 keys and commands together, at least one of them, none twice. Listing a value does not promise that every car has it.

An object has these fields. Anything the launcher can look up must not be described, so that a name means the same everywhere.

| Field | Meaning |
|---|---|
| `key` | `ext.<id>.` and a name of up to six parts. Each part begins with a small letter |
| `label` | A text, or one for each of `en` and `de` |
| `type` | `number`, `boolean` or `text`; for a command also `none`, which takes no argument. Without it: `number` for a value, `none` for a command |
| `quantity` | `speed` (m/s), `distance` (m), `temperature` (°C), `fraction` (0 to 1), `rotation` (per minute), `duration` (s), `pressure` (kPa). The launcher converts into the user's units |
| `min`, `max` | Outside them a value counts as faulty, and a command is not sent |
| `lifetime` | Seconds after which an unconfirmed value is old, 1 to 3600. Without it 10. Values only |

A description with a mistake is not used. The launcher shows the app with the reason.

## 3. The question to the user

The launcher opens `me.ri3d.opendashboard.provider.CONNECT` in the app, for a result, with the class name of the service in the extra `service`. The app asks the user whether the calling app may use this source and returns `RESULT_OK` or `RESULT_CANCELED`.

- The caller is whoever Android names (`getCallingPackage`), never what the intent says.
- The app remembers the caller together with the key it is signed with, and refuses everybody else.
- A question covered by another window must not be answered.

Sources that are part of the launcher's own APK are not exported and are connected without the question. Everything else in this chapter applies to them as well.

## 4. The connection

`IProvider` and `IProviderCallback` in `provider-sdk/src/main/aidl`. Every call is `oneway`. The call numbers are fixed.

1. The launcher binds to the service with the language the user chose, such as `de`, in the extra `language`, and calls `connect` with its version and a callback.
2. The app checks the caller and answers `onConnected` with its version, or `onRefused`.
3. The launcher calls `subscribe` with the names it wants, the shortest time between two values and the time after which a value is old, each in milliseconds. Every call replaces the one before. None at all means that nobody is looking: the app should let go of the car.
4. The app sends `onValues`, and `onState` when its connection to the car changes.
5. `invoke` carries a number that comes back in `onResult`. Without an answer for 8 seconds the launcher says that it did not work.
6. `disconnect` ends it.

**Values.** One call carries several, in arrays of equal length.

| `kind` | Value |
|---|---|
| 0 | None. `numbers` says why: 2 not yet, 3 not now, 4 this car does not have it, 5 a permission is missing, 6 faulty |
| 1 | `numbers` |
| 2 | `numbers`: 0 false, 1 true |
| 3 | `texts`, up to 200 characters |
| 4 | `texts`: the JSON list for `vehicle.warnings`, up to 20 items with `text` and `severity` |

`measured` is `SystemClock.elapsedRealtime()` of the moment the value was true. A time in the future counts as now.

**State:** 0 ready, 1 connecting, 2 the user has to do something in the settings, 3 failed. The text goes to the user.

**Result:** 0 done, 1 refused for now, 2 failed, 3 unknown command.

## 5. What each side can rely on

The app can rely on this:

- It is only bound to while the launcher is on the screen, and for 90 seconds after.
- A command has been allowed by the user for this theme, and its argument fits the description.

The launcher relies on nothing:

- A value that was not asked for, not offered, of another type or out of range does not reach a theme.
- After its lifetime a value is `stale`, after five times that `unavailable`. If the app's process ends, all its values are `stale` at once. The launcher connects again after 4 seconds, then less and less often, up to once a minute.
- More than 400 calls in one second end the connection for a minute.
- Unreadable messages are dropped.

## 6. In a theme

- A value is read by its name. `ext.…` names work as well; nothing checks them when the theme is loaded.
- While an app offers a command, the name of the command has the value `true`. A button that is only shown with `available(vehicle.climate.fan.set)` is there exactly when it can do something.
- The action `command` with `key` and `value` sends it ([documents, section 5](documents.md#5-actions)).
- `signals.picked` is the list of values the user picked on the app's page in the launcher, each with `label` and `value` as finished texts. A theme that shows this list can show values its author has never heard of.

## 7. Decided while building

- If several apps have the same value, the first in the user's order with a current value counts; a current value of a later app comes before an old one of an earlier app.
- `signals.picked` is written at most every 400 milliseconds.
- `vehicle.speed` and `vehicle.warnings` are always asked for, whether or not the theme shows them.
- `vehicle.warnings` carries no pictures and no codes beyond its text.
