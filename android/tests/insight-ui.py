#!/usr/bin/env python3
"""Rendered journal smoke test on an emulator with the debug APK installed.
Run: python3 android/tests/insight-ui.py emulator-5554
Restores the journal and preferences after testing; no third-party packages.
"""
import json
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

SERIAL = sys.argv[1]
PACKAGE = "app.dial.coffee.debug"
ROOT = Path(__file__).resolve().parents[2]


def adb(*args, data=None):
    return subprocess.run(["adb", "-s", SERIAL, *args], input=data, stdout=subprocess.PIPE,
                          stderr=subprocess.PIPE, check=True).stdout


def shell(*args):
    return adb("shell", *args).decode().strip()


def read_file(path):
    result = subprocess.run(["adb", "-s", SERIAL, "exec-out", "run-as", PACKAGE, "cat", path], capture_output=True)
    return result.stdout if result.returncode == 0 else None


def write_file(path, data):
    if data is None:
        shell("run-as", PACKAGE, "rm", "-f", path)
    else:
        adb("shell", "run-as", PACKAGE, "sh", "-c", f"'cat > {path}'", data=data)


def nodes():
    shell("uiautomator", "dump", "/sdcard/insight-ui.xml")
    return list(ET.fromstring(adb("exec-out", "cat", "/sdcard/insight-ui.xml")).iter("node"))


def find(text):
    return next((n for n in nodes() if n.get("text") == text or n.get("content-desc") == text), None)


def tap(text):
    node = find(text)
    assert node is not None, f"Missing rendered text: {text}"
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    shell("input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
    time.sleep(.4)


def expect(text):
    assert find(text) is not None, f"Missing rendered text: {text}"


def scroll_to(text):
    # shortcut: swipes target dial36 at 1080×2400; derive bounds when adding other AVDs.
    for _ in range(10):
        if find(text) is not None:
            return
        shell("input", "swipe", "540", "1900", "540", "750", "350")
    raise AssertionError(f"Not found after scrolling: {text}")


def launch():
    shell("am", "start", "-n", f"{PACKAGE}/app.coffeecalc.MainActivity")
    time.sleep(2)


assert shell("getprop", "ro.kernel.qemu") == "1", "Use an emulator, never a personal device"
paths = ["files/journal.json", "shared_prefs/cc.xml"]
shell("am", "force-stop", PACKAGE)
backup = {path: read_file(path) for path in paths}
base = json.loads((ROOT / "shared/test-vectors/next-change.json").read_text())["cases"][0]["entry"]
entries = [dict(base, id="journal-ui-old", brewedAt=1000, bean="UI old", grinderId="c40", rating=3, taste=["sour"], grind="22 clicks"),
           dict(base, id="journal-ui-new", brewedAt=2000, bean="UI new", grinderId="c40", rating=4, taste=["balanced"], grind="21 clicks")]
try:
    shell("run-as", PACKAGE, "mkdir", "-p", "files", "shared_prefs")
    write_file(paths[0], json.dumps(entries).encode())
    write_file(paths[1], b'<map><boolean name="onboarded" value="true"/><boolean name="whatsnew" value="false"/></map>')
    shell("cmd", "locale", "set-app-locales", PACKAGE, "--locales", "en")
    launch()
    tap("Journal")
    tap("Compare")
    expect("Select two entries (0/2)")
    tap("UI new")
    expect("Select two entries (1/2)")
    tap("UI old")
    expect("6 unchanged")
    visible = nodes()
    old = next(n for n in visible if n.get("text") == "22 clicks")
    new = next(n for n in visible if n.get("text") == "21 clicks")
    assert int(re.findall(r"\d+", old.get("bounds"))[0]) < int(re.findall(r"\d+", new.get("bounds"))[0]), "Older must be left"
    shell("input", "keyevent", "KEYCODE_BACK")
    expect("Compare")
    tap("UI new")
    expect("Keep the same settings")
    assert find("Brew again with this change") is None
    scroll_to("22 clicks → 21 clicks")
    expect("Sour → Balanced")
    scroll_to("Sour")
    tap("Sour")
    scroll_to("Save entry")
    tap("Save entry")
    saved = json.loads(read_file(paths[0]))
    assert set(next(e for e in saved if e["id"] == "journal-ui-new")["taste"]) == {"sour", "balanced"}
    # Start again at the list top after saving and check the new suggestion.
    shell("am", "force-stop", PACKAGE)
    launch()
    tap("Journal")
    tap("UI new")
    expect("Grind 1 click finer than 21 clicks")
    tap("Brew again with this change")
    scroll_to("Grind 1 click finer than 21 clicks")
    # Temperature and ratio actions also restore their deltas into the calculator.
    for taste, actual, label, expected in [(["sour"], 210, "Raise temperature by 2°C (96 → 98°C)", "98 °C"),
                                            (["weak"], 180, "Stronger: 1:16.7 → 1:15.7", "15.667")]:
        shell("am", "force-stop", PACKAGE)
        changed = dict(entries[1], taste=taste, actualSec=actual)
        write_file(paths[0], json.dumps([changed]).encode())
        launch()
        tap("Journal")
        tap("UI new")
        expect(label)
        tap("Brew again with this change")
        scroll_to(expected)
    shell("am", "force-stop", PACKAGE)
    write_file(paths[0], json.dumps([dict(entries[1], taste=None)]).encode())
    shell("cmd", "locale", "set-app-locales", PACKAGE, "--locales", "pl")
    launch()
    tap("Dziennik")
    tap("UI new")
    expect("Dodaj smak, żeby dostać podpowiedź")
    assert find("Powtórz z tą zmianą") is None
    scroll_to("Kwaśne")
    for tag in ["Kwaśne", "Gorzkie", "Wodniste", "Za mocne", "Cierpkie", "Płaskie", "Zrównoważone"]:
        scroll_to(tag)
    tap("Zrównoważone")
    tap("Zrównoważone")
    scroll_to("Zapisz wpis")
    tap("Zapisz wpis")
    assert not json.loads(read_file(paths[0]))[0].get("taste")
    print("PASS: rendered chips, saved taste, detail suggestion/diff, comparison order/count/back, grind hint, temperature and ratio repeat")
finally:
    shell("am", "force-stop", PACKAGE)
    for path, data in backup.items():
        write_file(path, data)
    shell("cmd", "locale", "set-app-locales", PACKAGE)
