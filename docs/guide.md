# Using OpenDashboard

This guide describes the alpha version 0.1.0. It has been tried on emulators with Android 4.1 and Android 17, **not yet on a head unit**.

## 1. Install the launcher

1. Copy the APK to a USB stick, open it on the device with a file manager and allow the installation from this source. With a cable: `adb install opendashboard.apk`.
2. Open "OpenDashboard" from the list of apps.
3. Tap **Settings** at the bottom right, then **Use as the home screen**, and choose OpenDashboard for good. Until then the old home screen stays in place, and nothing is lost.

Some head units do not let another app be the home screen. In that case OpenDashboard still works as an ordinary app.

## 2. Set it up

| You want to | Where |
|---|---|
| put an app on a shortcut | Tap an empty place. Hold a filled one to change it |
| put several apps in one place | Tap an empty place, or hold a filled one → **New folder** |
| open a route, a contact or a playlist directly | Tap an empty place, or hold a filled one → **Something inside an app**. Only some apps offer this |
| give an app another name or picture | Settings → Apps, hold the app |
| go to the next page | Swipe to the side, or use the bar at the bottom |
| put another module in a place, or nothing | Settings → Home screen |
| change colours, day and night, full screen | Settings → Appearance |
| 24-hour clock, miles, Fahrenheit, language | Settings → Units and language |
| see the weather | Settings → Weather, then search for a place |
| have different apps and colours for different people | Settings → Profiles |
| save everything, or move it to another device | Settings → Backup |
| see title and cover of the music (Android 5 and later) | Settings → Show what is playing. Older versions show only what a music app announces by itself |

**About the weather.** It comes from Open-Meteo.com, and it is the only thing OpenDashboard uses the internet for. Nothing is sent until you choose a place. Then the service learns that place, to about a kilometre, and the address of your connection. Up to Android 4.4 this is not encrypted, because the service accepts only newer encryption: whoever runs the network you are in can read the place. "No weather" ends it.

**About backups.** The file contains all profiles with their apps, folders, pictures and the weather's place, and the themes you installed. It is not encrypted, so keep it to yourself. Restoring replaces all profiles on the device. Shortcuts into apps may have to be chosen again, because Android 8 and later ties some of them to the installation.

Speed, range and everything else from the car shows "—" or stays hidden until you [connect a car](#4-connect-your-car). Everything else works without one.

## 3. Make your own dashboard

The Studio runs in a browser on a computer: **https://janri3d.github.io/OpenDashboard/**

It sends nothing anywhere; projects stay in that browser. Erasing the browser's data erases them too, so export what you want to keep. To run the Studio from your own computer, see the [README](../README.md#building).

1. **Tell the Studio about your device.** On the device: Settings → Diagnostics → **Save a description of this device**. Copy the `.oddevice` file to the computer and open it in the Studio with **Import**. The preview gets the right size, and you can choose from your apps.
2. **Start with one of the three themes:** Minimal Black, Night Flight or Classic Dials. Or with an empty page.
3. **Change it.** Drag things on the canvas. Select a module to exchange or configure it. With nothing selected, the panel on the right holds the colours, text styles and **My apps** for the shortcuts. Double-click goes inside a container; in a module's panel, "Edit the module itself" changes it everywhere.
4. **Look at it on other screens** with the list at the top, and press **Try it** to use it.
5. **Export.** If you chose apps, the Studio asks whether the file is for your car or for others.
6. **Open the file on the device:** Settings → Themes → **Open a theme file**. The launcher checks the theme, shows a picture and asks before it uses it.

Export again after a change and open the new file: it replaces the old version and keeps your shortcuts.

Modules of your own, rules, palettes, other screens and everything else are in the [guide to designing a theme](theme-guide.md).

## 4. Connect your car

OpenDashboard can read the diagnostic socket of the car (OBD-II). In Europe, cars with a petrol engine have had it since 2001 and diesels since 2004, in the USA since 1996.

**This part has only been tried with a simulated adapter and an invented car.** The instruments of your car are the ones to trust.

You need an ELM327 adapter with Bluetooth or Wi-Fi. Adapters that only know Bluetooth Low Energy do not work. Some head units do not let apps use their Bluetooth; there an adapter with Wi-Fi can help.

1. Plug in the adapter. Pair it in Android's Bluetooth settings, or connect the device to the adapter's Wi-Fi.
2. In OpenDashboard: Settings → **Car data** → **OBD adapter** → **Connect**.
3. Choose the adapter on the page that opens, and go back.

The page now shows what your car tells. Which values these are depends on the car: many give speed, engine speed and coolant temperature, fewer give the fuel level, and none gives doors or tyres this way. OpenDashboard only reads here. It cannot change anything in the car or clear fault codes.

| You want to | Where |
|---|---|
| see a value the dashboard does not show | Tap it on the page of the source. Minimal Black shows it on the page Vehicle, or wherever you put the module "Picked values" |
| have the speed without an adapter | Settings → Car data → **Speed from the position**. It needs satellites and access to the position, which you allow on the page that opens. Only the speed is used; the position is not stored or sent |
| use several sources at once | Connect them all. What several know comes from the first; **Ask this one first** changes the order |
| end it | Settings → Car data → the source → **Disconnect** |

A pale value is old: the source or the car has stopped answering. If nothing new comes, it disappears.

**Other apps** can add what they know about a car. Once installed, they appear under Settings → Car data as well. Such an app asks whether OpenDashboard may use it. Some can also change something in the car, for example the fan. Before a theme does that for the first time, OpenDashboard asks you. Allow it only for themes you trust.

While the car moves, the dashboard cannot be rearranged. A serious warning of the car appears in red at the bottom if the page does not show it; tap it to put it away.

**Unplug the adapter if the car stands for many days.** It lives on the car's battery.

## 5. If something goes wrong

- **You cannot find the settings:** hold three fingers on the screen. This works with every theme.
- **A theme does not work:** it is refused when you open it. If it fails later, the launcher goes back by itself to the theme before it, then to Minimal Black.
- **Minimal Black again:** Settings → Themes → Minimal Black → Use this theme. It cannot be removed.
- **Nothing works:** Android's list of apps has a second entry, "OpenDashboard rescue". The same screen appears by itself if nothing else does. It uses no theme and leads to Minimal Black, to Android's settings and to all your apps.
- **The car does not answer:** switch on the ignition. The page of the source under Settings → Car data says what is missing.
- **The old home screen:** choose it in Android's settings, or uninstall OpenDashboard there.

A theme contains no code and cannot read anything. Its pictures are opened in a separate process without any rights, because old Android versions have known flaws there ([decision record 0023](adr/0023-pictures-decoded-in-an-isolated-process.md)). Still, prefer themes from people you trust.

To report a problem, save a report under Settings → Diagnostics. It contains the model of your device and the names of your apps; read it before you pass it on.
