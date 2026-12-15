# Head-unit session A

First session at the head unit for [Phase 0](../../docs/blueprint/06-phase-0-plan.md). It answers spike 0.5 (how the unit behaves) and finishes spike 0.1 (does our toolchain's output run on it). Plan one to two hours.

**Do everything with the vehicle parked.** Nothing here changes the unit permanently: both apps can be uninstalled, and the home-role test is switched off again at the end.

## What you need

- A USB stick with the two files from the kit:
  - `od-toolchain-probe.apk`
  - `od-headunit-probe.apk`
- A phone to photograph the screen where a step says so.
- Optional: a laptop with `adb`, if the unit offers USB debugging. It is not required.

Leave the USB stick plugged in for the whole session. Both apps write their results to a folder named `OpenDashboard-probe` on every storage they are allowed to write to, including the stick.

## Before the first step: how do apps get onto the unit?

Open the unit's file manager, find the stick and tap an APK. If Android refuses, look for "Unknown sources" under Settings, Security. Please note which way worked, and whether you found a "Developer options" or "USB debugging" entry anywhere in the settings.

## Part 1: toolchain probe (5 minutes)

1. Install and open **OD toolchain probe**.
2. It runs by itself for about ten seconds and ends with a line `RESULT pass=… fail=…` and `DONE`.
3. Photograph the screen. If anything says `FAIL`, scroll so that the line is readable and photograph that as well.

## Part 2: head unit probe

Install and open **OD head unit probe**. Work through the numbered buttons. A tick appears on a button when its test has an answer.

**1 Save device report.** Tap it and wait a few seconds. The blue line says where the report was saved. If it says "saved only inside the probe", the stick was not writable: carry on, and photograph the summary at the end.

**2 Screen test.** Two steps. In the second, **look before you touch**: is there a white line along all four edges of the panel and a green square in all four corners? Then answer. On old Android the first touch may only bring the system bars back; tap again.

**3 Touch test.** Put as many fingers on the screen as you can, all at once, then tap Done. We need to know whether the panel reports three or more.

**4 Home role test.** This is the important one. Follow the steps a) to e) on the page:

- Check first that another home app is listed. The probe refuses to enable itself if there is none.
- After enabling, press the unit's Home key. If Android asks, pick the probe and "Always".
- Try Home from two or three other apps, and try any steering-wheel or panel keys that normally lead home.
- Restart the unit (ignition off and on, or the unit's own restart). Note what you see first: the stock launcher, the probe, or something else.
- Open the page again, photograph it, then tap **Disable home role**. Press Home once more and confirm the stock launcher is back.

**5 Media test.** Start music in the player you normally use, come back, and follow the steps on the page. If you use more than one source (radio, Bluetooth, USB), repeat with each and tell me which ones reacted.

**6 Ignition log.** Follow steps a) to d) on the page. Two minutes with the ignition off is enough for the first look.

**Show summary.** Scroll through it and photograph each screenful. This is the backup if the files do not make it onto the stick.

## If the unit has `adb`

Not required, but three things can only be seen this way. With the unit connected and `adb devices` showing it:

```
adb shell screencap -p /sdcard/od-screen.png
adb pull /sdcard/od-screen.png
```

That tells us whether a true screenshot can be taken on this unit, which the later acceptance test needs.

```
adb logcat -d > logcat.txt
```

Run this once after the ignition cycle and once after using the climate controls for a minute. It shows which vendor broadcasts and services become active. Keep the files in `device-dumps/` in the repository folder; that folder is excluded from version control because such logs can contain identifying details.

## When you are done

1. In the head unit probe, tap **1 Save device report** one last time.
2. Make sure **Disable home role** was tapped. The menu's second line must not say "running as HOME app".
3. Uninstall both probes (the head unit probe has a button for it), or leave them for session B.
4. Bring back the stick. Copy its `OpenDashboard-probe` folder to `device-dumps/session-a/` in the repository folder, add your photos, and tell me it is there.

## What the report contains, and what it leaves out

The report lists hardware and Android facts, screen and touch results, storage paths, pre-installed packages with what they declare publicly, running services, and the event log.

It does not record serial numbers, network addresses, network or device names, or the titles of what you play. Apps you installed yourself are counted and not listed, with two exceptions the launcher has to know about: apps that offer themselves as home app or as music player are named. Nothing is sent anywhere: the files exist only on the unit and on your stick.

## What the probe does not do

It calls no vendor service, changes no setting, needs no root access and writes nowhere except its own folders and the `OpenDashboard-probe` folder.
