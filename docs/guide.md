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
| put another module in a place, or nothing | Settings → Home screen |
| change colours, day and night, full screen | Settings → Appearance |
| 24-hour clock, miles, Fahrenheit, language | Settings → Units and language |
| see title and cover of the music (Android 5 and later) | Settings → Show what is playing. Older versions show only what a music app announces by itself |
| see what it looks like with a car connected | Settings → Demo. The values are invented, and a yellow sign says so |

Speed, range and everything else from the car shows "—" or stays hidden: no car is connected before a later version.

## 3. Make your own dashboard

The Studio runs in a browser on a computer. It sends nothing anywhere; projects stay in that browser.

```
cd studio
npm ci
npm run dev
```

Building the engine comes first, see the [README](../README.md#building).

1. **Tell the Studio about your device.** On the device: Settings → Diagnostics → **Save a description of this device**. Copy the `.oddevice` file to the computer and open it in the Studio with **Import**. The preview gets the right size, and you can choose from your apps.
2. **Start with Minimal Black.**
3. **Change it.** Drag things on the canvas. Select a module to exchange or configure it. With nothing selected, the panel on the right holds the colours, text styles and **My apps** for the shortcuts. Double-click goes inside a container; in a module's panel, "Edit the module itself" changes it everywhere.
4. **Look at it on other screens** with the list at the top, and press **Try it** to use it.
5. **Export.** If you chose apps, the Studio asks whether the file is for your car or for others.
6. **Open the file on the device:** Settings → Themes → **Open a theme file**. The launcher checks the theme, shows a picture and asks before it uses it.

Export again after a change and open the new file: it replaces the old version and keeps your shortcuts.

## 4. If something goes wrong

- **You cannot find the settings:** hold three fingers on the screen. This works with every theme.
- **A theme does not work:** it is refused when you open it. If it fails later, the launcher goes back by itself to the theme before it, then to Minimal Black.
- **Minimal Black again:** Settings → Themes → Minimal Black → Use this theme. It cannot be removed.
- **Nothing works:** Android's list of apps has a second entry, "OpenDashboard rescue". The same screen appears by itself if nothing else does. It uses no theme and leads to Minimal Black, to Android's settings and to all your apps.
- **The old home screen:** choose it in Android's settings, or uninstall OpenDashboard there.

Use themes from people you trust. A theme contains no code and cannot read anything, but old Android versions have known flaws in how they open images ([decision record 0020](adr/0020-launcher-runtime-without-service.md)).

To report a problem, save a report under Settings → Diagnostics. It contains the model of your device and the names of your apps; read it before you pass it on.
