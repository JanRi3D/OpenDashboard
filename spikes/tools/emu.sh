# Helpers for driving an emulator from Git Bash during Phase 0. Source this file.
# MSYS would rewrite device paths such as /mnt/sdcard into Windows paths; switch that off for adb.
SDK="${ANDROID_HOME:-$(cygpath -u "$LOCALAPPDATA")/Android/Sdk}"; SDK="$(cygpath -u "$SDK" 2>/dev/null || echo "$SDK")"
ADB="$SDK/platform-tools/adb"
SER="${SER:-emulator-5584}"
adbx() { MSYS_NO_PATHCONV=1 "$ADB" -s "$SER" "$@"; }
# shot <local-file.png>: saves a screenshot of the device
shot() { adbx shell screencap -p /mnt/sdcard/od-shot.png >/dev/null 2>&1; MSYS_NO_PATHCONV=1 "$ADB" -s "$SER" pull /mnt/sdcard/od-shot.png "$(cygpath -w "$1")" >/dev/null 2>&1; echo "shot $(basename "$1"): $(stat -c %s "$1" 2>/dev/null) bytes"; }
tap() { adbx shell input tap "$1" "$2"; sleep "${3:-1.5}"; }
# hshot <local-file.png>: screenshot taken by the emulator on the host side. Use this for emulators,
# where the device's own screencap can return a scrambled image at a non-native resolution.
hshot() { local d; d="$(mktemp -d)"; "$ADB" -s "$SER" emu screenrecord screenshot "$(cygpath -w "$d")" >/dev/null 2>&1; sleep 1; mv "$d"/*.png "$1" 2>/dev/null; rmdir "$d" 2>/dev/null; echo "shot $(basename "$1"): $(stat -c %s "$1" 2>/dev/null) bytes"; }
