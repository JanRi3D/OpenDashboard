# ADAYO radios

OpenDashboard has the translator for one family of radios built in: those by ADAYO with the software `HM4Q02D` (Android
4.2.2, 1920 × 720). In them, a service of the maker, `com.adayo.canservice`, knows the car, and all apps of the maker talk
to it. So does OpenDashboard. Nothing has to be installed for it, and on every other radio this part does nothing.

- `live/AdayoCar.kt` knows what the numbers mean, in both directions. It can be tested without a radio.
- `live/AdayoLink.kt` speaks with the service, and switches the maker's window for the climate on and off.

**State: 24 December 2026.** Everything below was read out of the maker's apps, and tried with the maker's own service on
an emulator, with a made-up car behind it. That evening it ran in a car for the first time, parked and only reading. What
only the car can tell is marked with a **?**.

## What this radio has

The service keeps its numbers in tables. `CLIMATE 17` is number 17 of the table `CLIMATE` in `AdayoCar.kt`. The last
column is what the car must have been built with; the radio remembers that in the table `HAS`, where 1 means yes.

| In OpenDashboard | Number | Means | Only with |
| --- | --- | --- | --- |
| `speed` | call 11 | km/h in steps of 0.05625, below 0 is unknown. So is 460.74, seen in a parked car: all 13 bits are set. The service only knows that sign with 16 bits, and passes this one on | |
| `gear` | `BODY` 1 | 7 P, 6 R, 5 N, 4 D. What a manual gearbox says is open **?** | |
| `running` | `BODY` 11 | The engine turns if this is not 0 | not electric, `HAS` 37 |
| `fuel` | `BODY` 13 | A bare number, taken for % **?** | |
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
| `climate.left`, `climate.right` | `CLIMATE` 17, 18 | °C, −40 is LO and 87 is HI | `CLIMATE` 27 = 1, right also 7 = 1 |
| `climate.fan`, `climate.air` | `CLIMATE` 12, 8 | 0 to 8; 0 to 3 as in OpenDashboard | |
| `climate.auto`, `.cool`, `.max`, `.loop`, `.front`, `.rear` | `CLIMATE` 4, 2, 31, 9, 0, 21 | 1 on. Number 3 is 1 while all is off | automatic: `CLIMATE` 27 = 1 |
| `seat.….heat`, `seat.….cool` | `COMFORT` 94, 95 and 98, 99 | 1 off, 2 to 4 are the levels | `HAS` 5, 6 and 9, 10 |
| the same, unless `HAS` 0 is 63, 66, 67, 68, 70, 71 or 74 | `COMFORT` 49, 56 and 50, 57 | 0 off, 1 to 3 | |
| `seat.….massage`, `seat.….programme` | `COMFORT` 51, 58 and 54, 55 | 0 to 3; from 1 on | `HAS` 11, 12 |
| `seat.warm.auto`, `seat.cool.auto` | `COMFORT` 102, 103 and 106, 107 | 2 on | `HAS` 56, 58 and 57, 59 |
| `seat.entry` | `COMFORT` 110 | 2 on | `HAS` 45 |
| `wheel.heat` | `BODY` 111 | 2 on | `HAS` 64 |
| `mirrors` | `COMFORT` 60 | 1 folded **?** | `HAS` 3 or 33 |
| `light.color`, `light.level` | `COMFORT` 40, 72 | `0xRRGGBB` as the lamps want it, 0 to 100 | `HAS` 31 |
| `light.outside` | `COMFORT` 63 | 2 on | `HAS` 43 |

`HAS` 0 is the kind of car: 67 M4, 68 M4EV, 70 M4HEV, 63 SX5GHEV, 64 SX5GPHEV, 66 SX5GEV, 1 SX3, 2 SX6H, 27 SX5K, 28 SX7B.

Three control units speak in `CLIMATE`, and 20, 22 and 33 say that one of them is silent. What it knows is not shown then.

The lamps of the dashboard are lit in every car until the engine runs. They count once it has run for five seconds, or
when the car moves; those for oil and battery only while the engine runs.

## What it does not have

- **At all:** the temperatures of coolant and oil, the consumption, the number of stored faults.
- **Not yet:** revs (`BODY` 11) and the total distance (`BODY` 10), because their unit is open **?**
- **Not yet:** the four windows (`COMFORT` 8 to 15), sunroof (16) and shade (18), each tyre for itself (`TYRES` 0 to 3), the
  parts of the light in the cabin (77 to 79), light with the music (75) and the welcome light, because it is open what the
  answers mean **?** Something that moves is only offered once it can be seen where it stands.

A recording from the car answers the last two, see below. An OBD adapter can add the temperatures, consumption, faults, revs
and total distance, as far as the car tells it. Both can be connected at the same time.

## What goes to the car

Nothing before the user has allowed it, and nothing while the car moves: that is from 1 km/h on, or, if the speed is
unknown, whenever the lever is not in P. Each message is followed by a break of 120 ms, and while a finger is on its way
only the last place counts. There is no command for brakes, steering, driving modes or assistants in the app.

The climate has settings of its own (service `IACInterface`, call 3), the rest shares another list (`ICanboxInterface`,
call 15):

| In OpenDashboard | Setting |
| --- | --- |
| `climate.left`, `climate.right` | climate 10, 18 = °C − 18; LO and HI are 7, 20 = 1, 2. For the right side 4 = 1 first, so that it goes its own way |
| `climate.fan`, `climate.air` | climate 12 (0 switches all off: 0 = 0), 13 |
| `climate.auto`, `.cool`, `.loop`, `.front`, `.rear` | climate 1, 2, 3, 5, 6 = 1 or 0 |
| `climate.max` | climate 19 = 2 or 1 |
| `seat.….heat` and `.cool`, always together | 93 and 97, right 94 and 98 = level + 1. Older cars, as above: 14 and 15, right 55 and 56 |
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
