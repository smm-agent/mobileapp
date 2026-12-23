"""Videos on the whole screen on a device, as in X: a tap plays, a tap stops, a swipe leafs, «Правки» and back.
Servers by `adb reverse`, a freshly installed app (`adb shell pm clear app.openpost`). Decides nothing.
Run: python3 -I e2e/viewer_android.py

While a video plays the accessibility tree never rests, and `uiautomator dump` may give nothing: what is on screen is
read when the video is stopped, and that it moves — from two pictures of the screen."""
import importlib.util
import os
import sys
import time

spec = importlib.util.spec_from_file_location("opa", os.path.join(os.path.dirname(os.path.abspath(__file__)), "android.py"))
a = importlib.util.module_from_spec(spec)
spec.loader.exec_module(a)

failed = 0


def check(name, fn):
    global failed
    try:
        print("OK   |", name, "|", fn() or "", flush=True)
    except BaseException as e:  # SystemExit from find() included
        failed += 1
        a.shot("viewer-fail-%d" % failed)
        print("FAIL |", name, "|", str(e)[:400], flush=True)


def link(url):
    a.adb("shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", "'" + url + "'")


def picture():
    """The screen without the status bar, whose clock moves by itself."""
    raw = a.adb("exec-out", "screencap", binary=True)
    width, height = int.from_bytes(raw[0:4], "little"), int.from_bytes(raw[4:8], "little")
    row = width * 4
    head = len(raw) - row * height
    return raw[head + row * (height // 10): head + row * (height * 6 // 10)]


def moves():
    before = picture()
    time.sleep(0.5)
    return picture() != before


def middle(settle=1.0):
    a.adb("shell", "input", "tap", "540", "900")
    time.sleep(settle)


def swipe(up=True):
    a.adb("shell", "input", "swipe", "540", "1500" if up else "600", "540", "600" if up else "1500", "180")
    time.sleep(2)


def seconds(text):
    m, s = text.split(":")
    return int(m) * 60 + int(s)


def at():
    """Of a stopped video: its place in the run, where it stands and how long it is."""
    t = a.tags()
    now, whole = t["op:stories:time"][2].split(" / ")
    return t["op:stories:place"][2], seconds(now), seconds(whole)


def sign_in():
    a.adb("shell", "am", "start", "-n", "app.openpost/openpost.shell.MainActivity")
    time.sleep(6)
    a.tap("op:seg:password")
    # A busy emulator loses keys: what was typed is compared (the password — by its length).
    for field, text in (("email", "anna@example.com"), ("password", "anna-dev-2026")):
        for _ in range(4):
            a.write("op:connect:" + field, text)
            got = a.tags()["op:connect:" + field][2]
            if got == text or (field == "password" and len(got) == len(text)):
                break
    a.adb("shell", "input", "keyevent", "111")  # close the keyboard
    time.sleep(1)
    a.tap("op:connect:login", 6)
    a.find("op:tab:Review", 60, scroll=False)


def opens():
    link("openpost://app/openpost/open?at=feed%3Ffmt%3Dvideo")
    a.find("op:feed:play:.*", 40, scroll=False)
    time.sleep(1)
    a.tap("op:feed:play:.*", 3)
    assert moves(), "does not play by itself"
    a.shot("viewer-1-playing")
    middle()
    assert not moves(), "a tap does not stop it"
    t = a.tags()
    assert "op:stories:screen" in t and "op:editor:time" not in t, "the editor opened instead of the viewer"
    a.shot("viewer-2-stopped")
    middle()
    assert moves(), "a second tap does not go on"


def leafs():
    middle()
    first = at()
    swipe()
    assert moves(), "the next one does not play"
    a.shot("viewer-3-next")
    middle()
    assert not moves(), "a tap does not stop the next video"
    second = at()
    assert first[0] != second[0], f"the same place: {second}"
    swipe(up=False)
    assert moves(), "the first one does not play again"
    middle()
    assert at()[0] == first[0], "a swipe down does not go back"
    return f"{first[0]} → {second[0]}"


def seeks():
    _, (_, y, _, (x1, _, x2, _)) = a.find("op:stories:seek", scroll=False)
    a.adb("shell", "input", "swipe", str(x1 + (x2 - x1) // 10), str(y), str(x1 + (x2 - x1) * 8 // 10), str(y), "500")
    time.sleep(1)
    _, now, whole = at()
    assert abs(now / whole - 0.8) < 0.13, f"{now} of {whole}"
    assert not moves(), "a drag along the line starts a stopped video"
    return f"{now} of {whole} s"


def edits_and_back():
    place = at()[0]
    a.tap("op:stories:edits", 4)
    a.find("op:editor:time", scroll=False)
    a.shot("viewer-4-editor")
    a.tap("op:editor:close", 4)
    assert moves(), "does not play on the way back"
    middle()
    assert at()[0] == place, f"the editor loses the run: {place} → {at()[0]}"


def left_for_home():
    middle()
    assert moves()
    a.adb("shell", "input", "keyevent", "3")
    time.sleep(3)
    states = [l.strip() for l in a.adb("shell", "dumpsys", "media_session").splitlines() + a.adb("shell", "dumpsys", "audio").splitlines() if "state:started" in l and "app.openpost" in l]
    assert not states, f"plays in the background: {states}"
    a.adb("shell", "am", "start", "-n", "app.openpost/openpost.shell.MainActivity")
    time.sleep(3)
    assert moves(), "does not go on when the app is back"


def closes():
    a.back(2)
    t = a.tags()
    assert "op:feed" in t and "op:stories:screen" not in t, " ".join(t)[:300]


check("вход", sign_in)
if failed:
    sys.exit(1)
check("тап по видео Ленты — на весь экран, играет сразу; тап — пауза, тап — дальше", opens)
check("смахнуть вверх — следующее видео, пауза на нём; вниз — предыдущее", leafs)
check("перемотка по линии на паузе", seeks)
check("«Правки» открывают редактор, закрыть — то же видео", edits_and_back)
check("свернули приложение — видео молчит, вернулись — играет", left_for_home)
check("«Назад» — в Ленту", closes)
crash = a.adb("logcat", "-d", "-b", "crash")
print("падений:", crash.count("FATAL EXCEPTION"))
sys.exit(1 if failed or "app.openpost" in crash else 0)
