# Values from the car

These are the names a theme can use for the car, and the names a car data app fills ([providers](providers.md)). The list is part of the engine (`DataCatalog.kt`); a test compares this table with it.

- **Units are fixed.** An app converts what its car says: 50 km/h is written as 13.89. The launcher then shows the value in the user's unit.
- **Range.** A number outside it does not reach the theme; the value counts as faulty.
- **Old after.** A value nobody confirmed for this long has the status `stale`. After five times as long it is gone, with the status `unavailable`.
- **VSS** names the same thing in COVESA's Vehicle Signal Specification 6.1, for its exact meaning. Its units can differ, for example km/h and percent. `*` stands for every door.

| Name | Meaning | Type and unit | Range | Old after | VSS |
|---|---|---|---|---|---|
| `vehicle.speed` | Speed | number, metres per second | 0 to 140 | 2 s | `Vehicle.Speed` |
| `vehicle.rpm` | Engine speed | number, per minute | 0 to 20000 | 2 s | `Vehicle.Powertrain.CombustionEngine.Speed` |
| `vehicle.running` | The engine is running | true or false |  | 10 s | `Vehicle.Powertrain.CombustionEngine.IsRunning` |
| `vehicle.gear` | Gear | text |  | 2 s | `Vehicle.Powertrain.Transmission.SelectedGear` |
| `vehicle.fuel.level` | Fuel level | number, 0 to 1 |  | 60 s | `Vehicle.Powertrain.FuelSystem.RelativeLevel` |
| `vehicle.battery.level` | Drive battery level | number, 0 to 1 |  | 60 s | `Vehicle.Powertrain.TractionBattery.StateOfCharge.Displayed` |
| `vehicle.battery.voltage` | Voltage of the 12 V battery | number | 0 to 60 | 10 s | `Vehicle.LowVoltageBattery.CurrentVoltage` |
| `vehicle.range` | Range | number, metres | 0 to 3000000 | 60 s | `Vehicle.Powertrain.Range` |
| `vehicle.odometer` | Odometer | number, metres | 0 to 10000000000 | 60 s | `Vehicle.TraveledDistance` |
| `vehicle.consumption` | Consumption in litres per 100 km | number | 0 to 100 | 10 s | `Vehicle.Powertrain.FuelSystem.InstantConsumption` |
| `vehicle.temperature.outside` | Outside temperature | number, °C | -70 to 80 | 60 s | `Vehicle.Exterior.AirTemperature` |
| `vehicle.temperature.inside` | Inside temperature | number, °C | -70 to 100 | 60 s | `Vehicle.Cabin.HVAC.AmbientAirTemperature` |
| `vehicle.temperature.coolant` | Coolant temperature | number, °C | -70 to 250 | 10 s | `Vehicle.Powertrain.CombustionEngine.EngineCoolant.Temperature` |
| `vehicle.temperature.oil` | Oil temperature | number, °C | -70 to 250 | 10 s | `Vehicle.Powertrain.CombustionEngine.EngineOil.Temperature` |
| `vehicle.doors.open` | A door is open | true or false |  | 10 s | `Vehicle.Cabin.Door.*.*.IsOpen` |
| `vehicle.doors.frontLeft` | Front left door is open | true or false |  | 10 s | `Vehicle.Cabin.Door.Row1.*.IsOpen` |
| `vehicle.doors.frontRight` | Front right door is open | true or false |  | 10 s | `Vehicle.Cabin.Door.Row1.*.IsOpen` |
| `vehicle.doors.rearLeft` | Rear left door is open | true or false |  | 10 s | `Vehicle.Cabin.Door.Row2.*.IsOpen` |
| `vehicle.doors.rearRight` | Rear right door is open | true or false |  | 10 s | `Vehicle.Cabin.Door.Row2.*.IsOpen` |
| `vehicle.trunk` | The boot is open | true or false |  | 10 s | `Vehicle.Body.Trunk.Rear.IsOpen` |
| `vehicle.hood` | The bonnet is open | true or false |  | 10 s | `Vehicle.Body.Hood.IsOpen` |
| `vehicle.locked` | The car is locked | true or false |  | 10 s | `Vehicle.Cabin.Door.*.*.IsLocked` |
| `vehicle.parkingBrake` | The parking brake is on | true or false |  | 10 s | `Vehicle.Chassis.ParkingBrake.IsEngaged` |
| `vehicle.lights.low` | Low beam is on | true or false |  | 10 s | `Vehicle.Body.Lights.Beam.Low.IsOn` |
| `vehicle.lights.high` | High beam is on | true or false |  | 10 s | `Vehicle.Body.Lights.Beam.High.IsOn` |
| `vehicle.lights.left` | Indicating left | true or false |  | 2 s | `Vehicle.Body.Lights.DirectionIndicator.Left.IsSignaling` |
| `vehicle.lights.right` | Indicating right | true or false |  | 2 s | `Vehicle.Body.Lights.DirectionIndicator.Right.IsSignaling` |
| `vehicle.tyres.frontLeft` | Tyre pressure front left | number, kPa | 0 to 1500 | 60 s | `Vehicle.Chassis.Axle.Row1.Wheel.Left.Tire.Pressure` |
| `vehicle.tyres.frontRight` | Tyre pressure front right | number, kPa | 0 to 1500 | 60 s | `Vehicle.Chassis.Axle.Row1.Wheel.Right.Tire.Pressure` |
| `vehicle.tyres.rearLeft` | Tyre pressure rear left | number, kPa | 0 to 1500 | 60 s | `Vehicle.Chassis.Axle.Row2.Wheel.Left.Tire.Pressure` |
| `vehicle.tyres.rearRight` | Tyre pressure rear right | number, kPa | 0 to 1500 | 60 s | `Vehicle.Chassis.Axle.Row2.Wheel.Right.Tire.Pressure` |
| `vehicle.warnings` | Warnings: text, severity | list |  | 10 s |  |
| `vehicle.climate.temperature.driver` | Chosen temperature, driver | number, °C | 5 to 40 | 10 s | `Vehicle.Cabin.HVAC.Station.Row1.Driver.Temperature` |
| `vehicle.climate.seat.driver` | Seat heating, driver | number, 0 to 1 |  | 10 s | `Vehicle.Cabin.Seat.Row1.DriverSide.HeatingCooling` |
| `vehicle.climate.temperature.passenger` | Chosen temperature, passenger | number, °C | 5 to 40 | 10 s | `Vehicle.Cabin.HVAC.Station.Row1.Passenger.Temperature` |
| `vehicle.climate.seat.passenger` | Seat heating, passenger | number, 0 to 1 |  | 10 s | `Vehicle.Cabin.Seat.Row1.PassengerSide.HeatingCooling` |
| `vehicle.climate.fan` | Fan | number, 0 to 1 |  | 10 s | `Vehicle.Cabin.HVAC.Station.Row1.Driver.FanSpeed` |
| `vehicle.climate.cooling` | Air conditioning is on | true or false |  | 10 s | `Vehicle.Cabin.HVAC.IsAirConditioningActive` |
| `vehicle.climate.defrost.front` | Windscreen is being cleared | true or false |  | 10 s | `Vehicle.Cabin.HVAC.IsFrontDefrosterActive` |
| `vehicle.climate.defrost.rear` | Rear window is being heated | true or false |  | 10 s | `Vehicle.Cabin.HVAC.IsRearDefrosterActive` |
| `vehicle.climate.recirculation` | Air inside is recirculated | true or false |  | 10 s | `Vehicle.Cabin.HVAC.IsRecirculationActive` |
| `vehicle.parking.front.left` | Metres to the next obstacle, front left | number | 0 to 50 | 2 s | `Vehicle.ADAS.ObstacleDetection.Front.Left.Distance` |
| `vehicle.parking.front.centre` | Metres to the next obstacle, front centre | number | 0 to 50 | 2 s | `Vehicle.ADAS.ObstacleDetection.Front.Center.Distance` |
| `vehicle.parking.front.right` | Metres to the next obstacle, front right | number | 0 to 50 | 2 s | `Vehicle.ADAS.ObstacleDetection.Front.Right.Distance` |
| `vehicle.parking.rear.left` | Metres to the next obstacle, rear left | number | 0 to 50 | 2 s | `Vehicle.ADAS.ObstacleDetection.Rear.Left.Distance` |
| `vehicle.parking.rear.centre` | Metres to the next obstacle, rear centre | number | 0 to 50 | 2 s | `Vehicle.ADAS.ObstacleDetection.Rear.Center.Distance` |
| `vehicle.parking.rear.right` | Metres to the next obstacle, rear right | number | 0 to 50 | 2 s | `Vehicle.ADAS.ObstacleDetection.Rear.Right.Distance` |

Where the table needs more words:

- `vehicle.gear` is what the driver reads: `P`, `R`, `N`, `D`, or a number.
- `vehicle.warnings` is a list of items with `text`, in the user's language, and `severity`: `crit` for "stop now", `warn` for anything else. The critical ones come first. The launcher itself shows a critical one on every page that does not read this name.
- `vehicle.parking.…` has no value while the sensors are off or see nothing.
- `vehicle.climate.temperature.…` is what was chosen, not what is measured.

Two more kinds of names belong to the car without being values of it:

- `<name>.set`, for example `vehicle.climate.fan.set`, is `true` while a connected app can set that value, and `unsupported` otherwise.
- `signals.picked` is the list of values the user picked to be on the dashboard, each with `label` and `value` as finished texts.

Anything else a car knows goes under the app's own name: `ext.<app>.<name>`, described by the app itself.
