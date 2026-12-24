# ADAYO radios

OpenDashboard has the translator for one family of radios built in: those by ADAYO with the software `HM4Q02D` (Android
4.2.2, 1920 × 720). In them, a service of the maker, `com.adayo.canservice`, knows the car, and all apps of the maker talk
to it. So does OpenDashboard. Nothing has to be installed for it, and on every other radio this part does nothing.

- `live/AdayoCar.kt` knows what the numbers mean, in both directions. It can be tested without a radio.
- `live/AdayoLink.kt` speaks with the service, and switches the maker's window for the climate on and off.
- `live/AdayoFields.kt` names the service fields in English and German.
- `live/AdayoCommands.kt` checks each queued request before sending it.

The original reader was tried with the maker's service on an emulator and in a parked car on 24 December 2026,
where it only read values. The extended reader and the command rules have been tested with simulated data on Android.
They still need checking against the car's actual equipment and feedback. A **?** marks an interpretation that needs
confirmation.

## CanService reader

Connect the radio under **Settings › Car data › This car**. While parked, open **CanService reader** there.
Pick a group and use a physical control. **Changes** shows the fields that changed since you opened that group,
even if a field returned to its original value between screen updates. The current value stays visible. To see the
sequence, save a diagnostic report. The service can combine very rapid changes before the app reads them.

The reader covers 400 indexed fields on HM4Q02D. Each number is the index in one service table. It cannot be used
as a CAN identifier or a command number. The reader has no send button.

| Group | Service table | Fields |
| --- | --- | ---: |
| Vehicle status | `BODY` | 115 |
| Climate | `CLIMATE` | 39 |
| Comfort | `COMFORT` | 118 |
| Tyres | `TYRES` | 15 |
| Parking sensors | `PARKING` | 35 |
| Equipment | `HAS` | 68 |
| Cameras and DVR | `AVM` | 10 |

Vehicle status also shows the separate speed and 12 V readings. Invalid speed values such as 460.74 km/h
stay in the diagnostic report only. The reader skips the key bytes at `COMFORT` 80–83 and never requests the VIN.

The screen distinguishes an unavailable table from one that still matches the factory defaults. A callback or a
value different from the preset confirms activity for a table. Individual fields can still contain defaults or
unsupported codes. Equipment is stored on the radio. Climate and camera data use separate service interfaces, so
an absent camera service leaves the other readings available. Disconnecting clears the current readings.

## What this radio has

The service keeps its numbers in tables. `CLIMATE 17` is number 17 of the table `CLIMATE` in `AdayoCar.kt`. The last
column is what the car must have been built with; the radio remembers that in the table `HAS`, where 1 means yes.

| In OpenDashboard | Number | Means | Only with |
| --- | --- | --- | --- |
| `speed` | call 11 | km/h in steps of 0.05625, below 0 is unknown. So is 460.74, seen in a parked car: all 13 bits are set. The service only knows that sign with 16 bits, and passes this one on | |
| `gear` | `BODY` 1 | 7 P, 6 R, 5 N, 4 D. What a manual gearbox says is open **?** | |
| `running` | `BODY` 11 | The engine turns if this is not 0 | not electric, `HAS` 37 |
| `fuel` | `BODY` 13 | A bare number, taken for % **?** | |
| `charge` | `BODY` 104, then 108 | Traction battery charge. Prefer the cluster percentage, otherwise use the BMS value in tenths of a percent. Zero is ambiguous. | |
| `range` | `BODY` 12 | km, 1 to 1022 | |
| `inside`, `outside` | `CLIMATE` 38, 16 | °C | |
| `voltage` | service `adayo.mcu.device`, call 18 | Volts | |
| `door.bonnet`, `.boot`, `.rr`, `.rl`, `.fr`, `.fl` | `BODY` 2 to 7 | 1 open, 0 closed **?** | |
| `rear.1` to `rear.4` | `PARKING` 16, 18, 19, 17 | 0 nothing there. Outer ones: 1 to 3, inner ones: 1 to 7, 1 is closest. 4 to 7 say that a sensor is broken, 10 and 25 that all are | |
| `warn.oil`, `warn.battery` | `BODY` 27, 28 | Lamps: 1 off, 2 on, 0 does not say | |
| `warn.coolant` | `BODY` 29, 30 | Too hot, too little | |
| `warn.brakes` | `BODY` 31, 64 | Brake fluid, brake system | |
| `warn.engine` | `BODY` 33, 34 | Engine, emissions | |
| `warn.steering` | `BODY` 60 | | |
| `warn.tyre` | `TYRES` 7, 8, 9 | Low pressure or a leak, for all four together | |
| `climate.power` | `CLIMATE` 3 | 0 on, 1 off | |
| `climate.left`, `climate.right` | `CLIMATE` 17, 18 | °C, −40 is LO and 87 is HI | `CLIMATE` 27 or `HAS` 21, right also `CLIMATE` 7 or `HAS` 22 |
| `climate.fan`, `climate.air` | `CLIMATE` 12, 8 | Fan 0 to 8. Outlets 0 to 4, including windscreen only at 4. Defrost is independent. | |
| `climate.auto`, `.cool`, `.max`, `.loop`, `.front`, `.rear` | `CLIMATE` 4, 2, 31, 9, 0, 21 | 1 on | Automatic requires `CLIMATE` 27 or `HAS` 21 |
| `climate.aqs` | `CLIMATE` 1 | Air quality control, 1 on | `HAS` 27 |
| `pm25` | `CLIMATE` 24 | Level 1 to 9, no concentration unit | |
| `climate.rear.active`, `climate.rear.temp` | `CLIMATE` 28, 19 | 1 on, setpoint in °C when active | `HAS` 4 |
| `seat.….heat`, `seat.….cool` | `COMFORT` 94, 95 and 98, 99 | 1 off, 2 to 4 are the levels | `HAS` 5, 6 and 9, 10 |
| the same, unless `HAS` 0 is 63, 66, 67, 68, 70, 71 or 74 | `COMFORT` 49, 56 and 50, 57 | 0 off, 1 to 3 | |
| `seat.rl.heat`, `seat.rr.heat`, `seat.rl.cool`, `seat.rr.cool` | `COMFORT` 96, 97 and 100, 101 | 1 off, 2 to 4 are the levels | Newer seat layout with `HAS` 53 for heat, 54 for ventilation |
| `seat.….massage`, `seat.….programme` | `COMFORT` 51, 58 and 54, 55 | 0 to 3; from 1 on | `HAS` 11, 12 |
| `seat.warm.auto`, `seat.cool.auto` | `COMFORT` 102, 103 and 106, 107 | 2 on | `HAS` 56, 58 and 57, 59 |
| `seat.entry` | `COMFORT` 110 | 2 on | `HAS` 45 |
| `wheel.heat` | `BODY` 111 | 2 on | `HAS` 64 |
| `mirrors` | `COMFORT` 60 | 1 folded **?** | `HAS` 3 or 33 |
| `light.color`, `light.level` | `COMFORT` 40, 72 | `0xRRGGBB` as the lamps want it, 0 to 100 | `HAS` 31 |
| `light.outside` | `COMFORT` 63 | 2 on | `HAS` 43 |

`HAS` 0 is the kind of car: 67 M4, 68 M4EV, 70 M4HEV, 63 SX5GHEV, 64 SX5GPHEV, 66 SX5GEV, 1 SX3, 2 SX6H, 27 SX5K, 28 SX7B.

The loss flags in `CLIMATE` are 20 for AC1, 22 for the rear defogger, 26 for air quality and 33 for AC2.
Each suppresses the corresponding readings. The raw fields remain visible for diagnosis.

The lamps of the dashboard are lit in every car until the engine runs. They count once it has run for five seconds, or
when the car moves; those for oil and battery only while the engine runs.

## What stays off the dashboard

- **At all:** the temperatures of coolant and oil, the consumption, the number of stored faults.
- Revs (`BODY` 11) and the total distance (`BODY` 10) are available in the reader. Their units are open **?**
- **Not yet:** the four windows (`COMFORT` 8 to 15), sunroof (16) and shade (18), each tyre for itself (`TYRES` 0 to 3), the
  parts of the light in the cabin (77 to 79), light with the music (75) and the welcome light, because it is open what the
  answers mean **?** Something that moves is only offered once it can be seen where it stands.

A recording from the car answers the last two, see below. An OBD adapter can add the temperatures, consumption, faults, revs
and total distance, as far as the car tells it. Both can be connected at the same time.

## What goes to the car

The user must first allow changes and enable the relevant group. While moving, manual controls are available for
seat heating and ventilation in both rows, steering wheel heating and the climate controls listed below. The car
must report the corresponding capability and reading. Other controls, including seat entry, massage, automatic
seat settings, mirrors, lighting and all setup tests and resets, require a stop.

The app checks the request at the tap and reads the service speed again before each command. A speed below
1 km/h counts as stopped. With an unknown speed, a stop requires an explicit Park reading. A blocked request
leaves other requests in the queue. Commands are spaced by 120 ms and repeated taps on one setting are combined.
Disconnecting clears the queue. No commands control braking, steering, driving modes or driver assistance.

For an Android emulator check, install the debug APK and its Android test APK. The test substitutes local Binder
objects for CanService. It simulates 72 km/h, checks the service reads, callbacks and command bytes, and then
reconnects without camera support. A successful run prints `can=passed`.

```sh
adb -s "$EMULATOR_SERIAL" shell am instrument -w -e check can me.ri3d.dashboard.test/me.ri3d.dashboard.Boards
```

The climate has settings of its own (service `IACInterface`, call 3), the rest shares another list (`ICanboxInterface`,
call 15):

| In OpenDashboard | Setting |
| --- | --- |
| `climate.left`, `climate.right` | climate 10, 18 = °C − 18; LO and HI are 7, 20 = 1, 2. For the right side 4 = 1 first, so that it goes its own way |
| `climate.fan`, `climate.air` | climate 12 (0 switches all off: 0 = 0), 13 |
| `climate.auto`, `.cool`, `.loop`, `.front`, `.rear` | climate 1, 2, 3, 5, 6 = 1 or 0 |
| `climate.max` | climate 19 = 2 or 1 |
| `seat.….heat` and `.cool`, always together | 93 and 97, right 94 and 98 = level + 1. Older cars, as above: 14 and 15, right 55 and 56 |
| Second row heat and ventilation, together | Left 95 and 99, right 96 and 100. Level + 1, with the opposite function off when a level is selected. |
| `seat.….massage`, `.programme` | 12, 13, right 53, 54 = level + 1 |
| `seat.warm.auto`, `seat.cool.auto` | 101, 102 and 105, 106 = 2 or 1 |
| `seat.entry`, `wheel.heat`, `mirrors`, `light.outside` | 109, 120, 31, 57 = 2 or 1 |
| `light.color` | 92, with 40 = 1 and the brightness |
| `light.level` | 68 |

If the climate is off, it is switched on first (climate 0 = 1), except for the windscreen, the rear window, recirculation
and full cooling.

For the light in the cabin of an M4 the maker has written down what to tell the lamps for each of 63 colours, in one list
for `HAS` 8 = 0 and another for 7. `AdayoLight` holds these, picks the closest colour and finds it again in what the car
says. In all other cars a colour is simply itself.

## The radio's window for the climate

Whenever something about the climate changes, the radio slides a window of its own over everything. *Settings > Car data >
This car > The radio's climate window* switches it off. That takes administrator rights (`su`), and the radio asks for them.
Without them the window still opens, and OpenDashboard closes it at once.

While it is off, the radio's own button for the climate does nothing. It stays off when OpenDashboard is removed; so switch
it on before, or use *Disconnect*, which does the same. By hand:

```
adb shell "su -c 'pm enable com.adayo.ac/com.adayo.ac.ACService'"
```

## A recording from the car

This takes about ten minutes. The car is parked outside, not in a garage, because the engine runs for a part of it, and the
parking brake stays on. There are two ways, and the first needs no computer:

- **In OpenDashboard** (2.0.1 or newer): connect the car in *Settings > Car data > This car* and go through the list. Where it
  says **Report**, choose *Settings > Diagnostics > Save a report*. A report holds all numbers as they are at that moment, but
  only the last ten changes of each, with the time. That is why there are two. More do no harm, each one is a file of its own.
  They go to a USB stick if one is plugged in and the radio lets apps write to it. Otherwise they are in the memory of the
  radio, in the folder `OpenDashboard`: a file manager or `adb pull /sdcard/OpenDashboard` gets them out.
- **With a computer**, if the radio allows adb: `tools/adayo-record.ps1` leads through the list and writes down every change.
  What is typed before Enter becomes a note, for what the instruments say. The recording lands in the folder `radio-logs`.

The list, in this order. What the car does not have is left out.

1. Ignition on, engine off, lever in P, everything closed. Wait ten seconds.
2. Open the driver's door, and close it.
3. The same with the front right door, then rear left, then rear right.
4. Open and close the boot, then the bonnet.
5. Driver's window: all the way down, half way up, all the way up.
6. The other windows, each down and up: front right, rear left, rear right.
7. Sunroof: tilt, open, close. Then the shade: open, close.
8. Fold the mirrors with the button in the car, and fold them out.
   **Report**, the first one, with everything closed again.
9. Foot on the brake, engine still off: lever to R, N, D and back to P, two seconds each. With a manual gearbox: each gear.
10. Lever in R, engine still off: somebody walks slowly past behind the car, from left to right. Then back to P.
11. Start the engine. Write down what the instruments say: total distance, range, fuel, revs.
12. In P, press the accelerator gently to 2000 revs and hold it for three seconds.
13. Climate, with the buttons of the car: on, driver's side one warmer, down to LO, up to HI. Then the passenger's side.
14. Fan from lowest to highest, each direction of the air, A/C, recirculation, automatic, windscreen, rear window, off.
15. Seats and steering wheel: heating, ventilation and massage through all levels, and off.
16. Light in the cabin, in the radio's settings: another colour, brighter, darker, each part off and on, with the music.
17. Engine still running: open all windows, the sunroof and the shade. Write down total distance, range, fuel and revs.
    **Report**, the second one, while they are open and the engine runs. What the instruments say now belongs to it.
18. Close everything. Engine off, ignition off.

Also useful: which car it is, with engine and gearbox.

Neither way reads or keeps the chassis number, the number of the key or the password of the Wi-Fi, although the service
knows all three.
