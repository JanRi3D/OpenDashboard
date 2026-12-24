"""Takes a picture of every board of the design, as the app draws it with the sample values.

Build and install both packages first:
    ./gradlew :app:installDebug :app:installDebugAndroidTest
Then, for the pictures and, in "places", lists of what stands where:
    python tools/boards.py <folder for the pictures> [-s <device>[,<device>…]] [-w <width>x<height>] [-l de] [names of boards]
Several devices share the work. In the end it names every text that did not fit its place.
"""
import pathlib
import re
import shutil
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor

ROOT = pathlib.Path(__file__).resolve().parent.parent
SOURCE = ROOT / "app/src/androidTest/java/me/ri3d/dashboard/Boards.kt"
SIZES = {"Square": (1280, 720), "Compact": (800, 480)}
STATES = """
    x-Main-drive-night x-Main-none x-Main-empty-car x-Large-drive x-Large-none x-Large-warn x-Round-none x-Round-park x-Round-warn x-Scale-none x-Scale-park
    x-Scale-warn x-Square-drive x-Square-warn x-Square-none x-Compact-drive x-Compact-warn x-Compact-none x-Apps-none x-Pick-none x-Places-go x-Places-sky
    x-Places-p4 x-Look-dawn-round x-Look-day-large x-Look-dusk-scale x-CarCheck-done x-Weather-none x-Profiles-1 x-Profiles-remove x-Themes-1 x-Themes-remove
    x-Connect-1 x-Connect-2 x-Connect-3 x-Reverse-front
""".split()


def boards():
    """The names that Boards.kt knows, without the parts that only stand for a state."""
    cases = re.findall(r'^            ((?:"\w+"(?:, )?)+) ->', SOURCE.read_text(encoding="utf-8"), re.M)
    names = [name for case in cases for name in re.findall(r'"(\w+)"', case)]
    return [name for name in names if name not in ("Large", "Scale", "Round")] + STATES


def option(arguments, name):
    if name not in arguments:
        return None
    at = arguments.index(name)
    value = arguments[at + 1]
    del arguments[at:at + 2]
    return value


def take(device, names, size, language, out):
    adb = [shutil.which("adb") or "adb", *(["-s", device] if device else [])]

    def run(*command):
        return subprocess.run([*adb, *command], capture_output=True, text=True, encoding="utf-8", errors="replace").stdout

    def log():
        return run("logcat", "-d", "-s", "Boards:I")

    folder = "/data/local/tmp/boards"
    places = "/sdcard/Android/data/me.ri3d.dashboard/files/boards"
    run("logcat", "-c")
    run("shell", f"am force-stop me.ri3d.dashboard; rm -r {folder} {places}; mkdir {folder}; am instrument -e language {language} me.ri3d.dashboard.test/me.ri3d.dashboard.Boards")
    for _ in range(100):
        if "ready" in log():
            break
        time.sleep(0.2)
    else:
        sys.exit(f"The boards did not start on {device}. If OpenDashboard is its home screen, choose another one meanwhile; else see logcat.")

    # The first board is shown twice: the very first one takes a little longer than the time it has.
    steps = [f"am broadcast -a me.ri3d.dashboard.BOARD --es board {names[0]}"]
    for name in names:
        w, h = size or SIZES.get(name.removeprefix("x-").split("-")[0], (1920, 720))
        steps.append(f"am broadcast -a me.ri3d.dashboard.BOARD --es board {name} --ei w {w} --ei h {h}; screencap -p {folder}/{name}.png")
    # A shell of Android 4 takes no line longer than 4096 characters.
    for at in range(0, len(steps), 12):
        run("shell", "; ".join(steps[at:at + 12]))
    for line in log().splitlines():
        if re.search(r"^E/|\bE Boards", line):
            print(line)
    for source, target in ((folder, out), (places, out / "places")):
        target.mkdir(parents=True, exist_ok=True)
        parent = target / f"from-{device}"
        run("pull", source, str(parent))
        for file in [file for file in parent.rglob("*") if file.is_file()]:
            shutil.move(file, target / file.name)
        shutil.rmtree(parent, ignore_errors=True)
    run("shell", "am broadcast -a me.ri3d.dashboard.BOARD")


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    arguments = sys.argv[1:]
    devices = (option(arguments, "-s") or "").split(",")
    size = option(arguments, "-w")
    size = size and tuple(int(part) for part in size.split("x"))
    language = option(arguments, "-l") or "en"
    out = pathlib.Path(arguments[0])
    names = arguments[1:] or boards()
    started = time.time()
    shares = [(device, names[i::len(devices)]) for i, device in enumerate(devices) if names[i::len(devices)]]
    with ThreadPoolExecutor(len(shares)) as pool:
        list(pool.map(lambda share: take(share[0], share[1], size, language, out), shares))
    print(f"{len(names)} boards in {time.time() - started:.0f} s")
    faults = {}
    for name in names:
        for line in (out / "places" / f"{name}.txt").read_text(encoding="utf-8").splitlines():
            if line.startswith(("cut\t", "small\t")):
                parts = line.split("\t")
                faults.setdefault((parts[0], parts[5], parts[6]), []).append(name)
    for (kind, shown, text), where in sorted(faults.items()):
        print(f"{kind}: {shown} – {text} ({', '.join(where[:4])}{', …' if len(where) > 4 else ''})")


if __name__ == "__main__":
    main()
