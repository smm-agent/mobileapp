"""Walks OpenPost on a device or emulator by its test tags. Run: python3 -I e2e/android.py <step…>"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ADB = os.environ.get("ADB") or os.path.expanduser("~/Android/Sdk/platform-tools/adb")
SHOTS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "screens", "android")


def adb(*args, binary=False):
    out = subprocess.run([ADB, *args], capture_output=True, timeout=120).stdout
    return out if binary else out.decode(errors="replace")


def nodes():
    for _ in range(3):
        adb("shell", "uiautomator", "dump", "/sdcard/op.xml")
        xml = adb("exec-out", "cat", "/sdcard/op.xml")
        try:
            return list(ET.fromstring(xml).iter("node"))
        except ET.ParseError:
            time.sleep(1)
    return []


def tags():
    found = {}
    for n in nodes():
        rid = n.get("resource-id", "")
        if ":" in rid:
            x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n.get("bounds")))
            if x2 > x1 and y2 > y1:
                texts = [c.get("text", "") for c in n.iter("node") if c.get("text")]
                found[rid] = ((x1 + x2) // 2, (y1 + y2) // 2, " ".join(texts), (x1, y1, x2, y2))
    return found


def find(pattern, timeout=30, scroll=True):
    end = time.time() + timeout
    tries = 0
    while True:
        t = tags()
        for rid, v in t.items():
            if re.fullmatch(pattern, rid):
                return rid, v
        if time.time() > end:
            raise SystemExit(f"no element {pattern}; have: {' '.join(t)}")
        tries += 1
        if scroll and tries > 2:
            adb("shell", "input", "swipe", "540", "1700", "540", "1100", "300")
        time.sleep(1)


def tap(pattern, settle=1.5):
    rid, (x, y, _, _) = find(pattern)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(settle)
    return rid


def write(pattern, text):
    tap(pattern, 0.5)
    adb("shell", "input", "keycombination", "113", "29")
    adb("shell", "input", "text", text)
    time.sleep(0.5)


def back(settle=2):
    adb("shell", "input", "keyevent", "4")
    time.sleep(settle)


def shot(name):
    os.makedirs(SHOTS, exist_ok=True)
    with open(os.path.join(SHOTS, name + ".png"), "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", binary=True))


def focused():
    return "".join(l for l in adb("shell", "dumpsys", "activity", "activities").splitlines() if "ResumedActivity" in l)
