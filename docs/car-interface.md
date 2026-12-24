# The car interface

Every maker of car radios keeps its own secrets about the car. OpenDashboard therefore speaks an open language: a small
app of its own, a *translator*, knows one kind of radio and passes on what the car says. The two talk through broadcasts
of Android. The names below are the extras of these broadcasts.

For radios by ADAYO the translator is built in, see [ADAYO radios](adayo.md). All others need one.

| Broadcast | From | Means |
| --- | --- | --- |
| `me.ri3d.dashboard.CAR` | translator | These values are true now. |
| `me.ri3d.dashboard.CAR_ASK` | OpenDashboard | Tell me everything you know. Sent at the start, and when the user connects the car. |
| `me.ri3d.dashboard.CAR_CHANGE` | OpenDashboard | Please change this. One extra, a `float`. |

## Rules

- A value is a number of any type, a boolean, or a text with a number in it. An empty text means "not known any more".
- Send what has changed, in one broadcast if it is several values. Ten times a second is enough.
- Repeat `speed` and `rpm` at least every 10 seconds, even if they stay the same. Older ones are forgotten, so that a
  dead translator does not leave a speed on the screen.
- Answer `CAR_CHANGE` with a `CAR` that holds the real value. OpenDashboard shows the new value at once and takes it back
  after 2.5 seconds if the car does not follow.
- Only send what the car has. What was never sent is not shown and not offered.
- Any app on the radio can send these broadcasts. A translator has to decide for itself what it passes on to the car.
  OpenDashboard only ever asks for what is listed under "Can be changed".

## Only read

| Name | Value |
| --- | --- |
| `speed` | km/h. Below 0 and above 300 counts as not known |
| `gear` | 0 P, 1 R, 2 N, 3 D; 11, 12, 13 … for the first, second, third gear of a manual gearbox |
| `rpm` | Engine speed, turns a minute |
| `running` | 1 while the engine runs |
| `fuel` | % |
| `charge` | Traction battery charge in % |
| `pm25` | PM2.5 level from 1 to 9, without a concentration unit |
| `climate.power`, `climate.aqs`, `climate.rear.active` | 1 when the climate, air quality system or rear climate is on |
| `climate.rear.temp` | Rear temperature setting in °C |
| `range`, `total` | km |
| `use` | Litres on 100 km |
| `inside`, `outside`, `coolant`, `oil` | °C |
| `voltage` | Volts of the 12-volt battery |
| `faults` | Number of stored faults |
| `door.fl`, `door.fr`, `door.rl`, `door.rr`, `door.boot`, `door.bonnet` | 1 open, 0 closed |
| `tyre.fl`, `tyre.fr`, `tyre.rl`, `tyre.rr` | 1 pressure too low, 0 fine |
| `rear.1` … `rear.4` | Parking sensors from left to right: 0 very close, 1 close, 2 some room, 3 and more free |
| `warn.oil`, `warn.brakes`, `warn.coolant`, `warn.steering`, `warn.battery`, `warn.engine`, `warn.tyre` | 1 while the lamp is on. If several are, the first of this list is shown. |

`gear` 1 opens the page for reversing, as long as at least one `rear.…` is known.

## Can be changed

The user allows this once, and can switch off each group in the settings. Nothing is sent while a page only shows values.
When the dashboard detects movement, it only requests manual changes to the climate, seat heating and ventilation,
and steering wheel heating. Setup tests and their resets require a stop. A translator must check each request against
the current vehicle state and its own supported controls. The [built-in ADAYO connection](adayo.md#what-goes-to-the-car)
checks again at the service before sending each command.

| Name | Value |
| --- | --- |
| `climate.left`, `climate.right` | °C. OpenDashboard asks for 16 to 33; a car that stops earlier answers with where it stopped |
| `climate.fan` | 0 to 8 |
| `climate.air` | 0 face, 1 face and feet, 2 feet, 3 feet and windscreen, 4 windscreen only. A reading of −1 means no active outlet. |
| `climate.auto`, `climate.cool`, `climate.max`, `climate.loop`, `climate.front`, `climate.rear` | 0 or 1: automatic, cooling, full cooling, recirculate, windscreen, rear window |
| `seat.left.heat`, `seat.left.cool`, `seat.left.massage`, `seat.left.programme`, the same with `right` | 0 to 3 |
| `seat.rl.heat`, `seat.rl.cool`, `seat.rr.heat`, `seat.rr.cool` | Second row left and right, 0 off, 1 to 3 increasing intensity |
| `wheel.heat`, `seat.warm.auto`, `seat.cool.auto`, `seat.entry` | 0 or 1 |
| `window.fl`, `window.fr`, `window.rl`, `window.rr`, `window.roof` | 0 closed, 1 a little open, 2 open |
| `window.shade` | 0 closed, 1 open |
| `mirrors` | 0 folded, 1 out |
| `light.color` | Red, green and blue as one number, `0xRRGGBB` |
| `light.level` | 0 to 100 |
| `light.dashboard`, `light.doors`, `light.roof`, `light.music`, `light.welcome`, `light.outside` | 0 or 1 |

## A translator in a few lines

```kotlin
// Whenever the car says something, and all of it when asked.
sendBroadcast(Intent("me.ri3d.dashboard.CAR").putExtra("speed", 72f).putExtra("door.fl", 0f))

// Since Android 8 this only works while the app runs, so it belongs into a foreground service.
registerReceiver(object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == "me.ri3d.dashboard.CAR_ASK") return sayEverything()
        for (name in intent.extras?.keySet().orEmpty()) tellTheCar(name, intent.getFloatExtra(name, 0f))
    }
}, IntentFilter("me.ri3d.dashboard.CAR_CHANGE").apply { addAction("me.ri3d.dashboard.CAR_ASK") })
```

From Android 13 on, `registerReceiver` also wants `Context.RECEIVER_EXPORTED`.

Without a car, a computer can play it:

```
adb shell am broadcast -a me.ri3d.dashboard.CAR --ef speed 72 --ei gear 3 --ef range 410 --ez door.fl true
```
