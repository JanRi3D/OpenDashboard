#!/usr/bin/env bash
# Spike 0.3: runs the text card app on a connected Android device or emulator and collects its pictures.
#   text-android.sh <adb serial> <result name> <host|screencap>
# "host" takes screenshots through the emulator console (needed for the Android 4.1 emulator, whose own
# screencap is unreliable); "screencap" uses the device's screencap.
# Run from the repository root. Results go to spikes/engine-kmp/web/results/text/<result name>/.
set -u
SER="$1"; NAME="$2"; SHOT="${3:-screencap}"
SDK="$(cygpath -u "$LOCALAPPDATA")/Android/Sdk"; ADB="$SDK/platform-tools/adb.exe"
OUT="spikes/engine-kmp/web/results/text/$NAME"; PKG=org.opendashboard.spike.textcard
a() { MSYS_NO_PATHCONV=1 "$ADB" -s "$SER" "$@"; }
mkdir -p "$OUT"

"$ADB" -s "$SER" install -r spikes/engine-kmp/textcard/build/outputs/apk/release/textcard-release.apk >/dev/null 2>&1
a shell am force-stop $PKG; a logcat -c
a shell am start -W -n $PKG/.TextCardActivity >/dev/null 2>&1
for i in $(seq 1 90); do a logcat -d -s ODText:I 2>/dev/null | grep -qE "DONE|FAILED" && break; sleep 2; done
a logcat -d -v raw -s ODText:I 2>/dev/null | tr -d '\r' | grep -vE "^-----|^$" > "$OUT/results.txt"

# The pictures drawn into bitmaps (software rendering).
DIR=$(a shell 'ls -d /sdcard/Android/data/'$PKG'/files/textcard 2>/dev/null || ls -d /mnt/sdcard/Android/data/'$PKG'/files/textcard' | tr -d '\r' | head -1)
for f in $(a shell ls "$DIR" | tr -d '\r' | grep -E "\.png$"); do a pull "$DIR/$f" "$(cygpath -w "$OUT/$f")" >/dev/null 2>&1; done

# The same card through the normal on-screen (hardware) path.
shot() { # <file>
  if [ "$SHOT" = host ]; then
    local d; d="$(cygpath -w "$(pwd)/$OUT")"
    rm -f "$OUT"/Screenshot_*.png
    "$ADB" -s "$SER" emu screenrecord screenshot "$d" >/dev/null 2>&1; sleep 1
    mv "$OUT"/Screenshot_*.png "$OUT/$1" 2>/dev/null
  else
    MSYS_NO_PATHCONV=1 "$ADB" -s "$SER" exec-out screencap -p > "$OUT/$1"
  fi
}
show() { # <file> <extras...>
  local file="$1"; shift
  a shell am force-stop $PKG
  a shell am start -W -n $PKG/.TextCardActivity --es mode show "$@" >/dev/null 2>&1
  sleep 2.5
  shot "$file"
}
for c in A B C S; do
  for s in 0.8 1.0 1.5; do
    label=$(printf "%03d" "$(echo "$s" | awk '{print int($1*100+0.5)}')")
    show "$c-$label-hw.png" --es candidate $c --es scale $s
  done
  show "$c-100-shift-hw.png" --es candidate $c --es scale 1.0 --ez shift true
done
show "B-100-hw-plain.png" --es candidate B --es scale 1.0 --ez plain true
show "B-150-hw-plain.png" --es candidate B --es scale 1.5 --ez plain true
show "B-100-hw-swlayer.png" --es candidate B --es scale 1.0 --es layer software
show "B-150-hw-swlayer.png" --es candidate B --es scale 1.5 --es layer software
show "C-150-hw-swlayer.png" --es candidate C --es scale 1.5 --es layer software
a logcat -d -v raw -s ODText:I 2>/dev/null | tr -d '\r' | grep "shown:" | tail -1 >> "$OUT/results.txt"
# The tap-through viewer, as it is used without a computer.
a shell am force-stop $PKG; a logcat -c
a shell am start -W -n $PKG/.TextCardActivity >/dev/null 2>&1
for i in $(seq 1 60); do a logcat -d -s ODText:I 2>/dev/null | grep -qE "DONE|FAILED" && break; sleep 2; done
a shell input tap 300 200; sleep 1.5; a shell input tap 300 200; sleep 2
shot "viewer.png"
a shell am force-stop $PKG
ls "$OUT" | wc -l
