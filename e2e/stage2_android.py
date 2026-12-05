"""Stage 2 on a device: the jumps between OpenPost and the video editor. Servers by `adb reverse`.
Run: python3 -I e2e/stage2_android.py   (a freshly installed app: `adb shell pm clear app.openpost`)."""
import importlib.util
import os
import time

spec = importlib.util.spec_from_file_location("opa", os.path.join(os.path.dirname(os.path.abspath(__file__)), "android.py"))
a = importlib.util.module_from_spec(spec)
spec.loader.exec_module(a)

results = []


def check(name, fn):
    try:
        results.append(("OK  ", name, fn() or ""))
    except BaseException as e:  # SystemExit from find() included
        results.append(("FAIL", name, str(e)[:300]))
        a.shot("fail-%d" % len(results))
    print(" | ".join(results[-1]), flush=True)


def start():
    a.adb("shell", "am", "start", "-n", "app.openpost/openpost.shell.MainActivity")


def link(url):
    a.adb("shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", "'" + url + "'")


def config():
    _, (_, _, text, _) = a.find("video-editor:config", scroll=False)
    return dict(kv.split("=", 1) for kv in text.split(" ") if "=" in kv)


def on_publication():
    a.find("op:key:link")
    t = a.tags()
    assert "op:f:video" not in t, "the list"
    assert "video-editor:done" not in t, "the editor"


def kill():
    a.adb("shell", "am", "force-stop", "app.openpost")
    time.sleep(1)


a.adb("shell", "pm", "clear", "app.openpost")
a.adb("reverse", "tcp:17280", "tcp:17280")
state = {}


def clean():
    start()
    a.find("op:connect:login", timeout=60, scroll=False)
    assert not [t for t in a.tags() if t.startswith("home:")]
    a.shot("01-clean-start")


def sign_in():
    a.write("op:connect:email", "anna@example.com")
    a.write("op:connect:password", "anna-dev-2026")
    a.adb("shell", "input", "keyevent", "111")  # close the keyboard
    time.sleep(1)
    a.tap("op:connect:login", settle=6)
    a.find("op:tab:Review", scroll=False)
    a.shot("02-signed-in")


def to_editor():
    a.tap("op:tab:Review", settle=3)
    a.tap("op:f:video")
    _, (_, _, _, box) = a.find("op:queue:.*")
    state["variant"] = a.find("op:queue:.*")[0].split(":")[2]
    a.shot("03-review")
    a.adb("shell", "input", "tap", str(box[0] + 200), str(box[1] + 200))
    time.sleep(3)
    a.shot("04-publication")
    a.tap("op:open-edits", settle=8)
    state["config"] = config()
    assert state["config"]["net"] == state["variant"], state["config"]
    a.shot("05-editor")
    return "net=%s v=%s" % (state["variant"][-6:], state["config"]["v"])


def player():
    def clock():
        return a.find("video-editor:time", scroll=False)[1][2]

    before = clock()
    assert before.endswith("00:15"), "duration: " + before
    a.tap("video-editor:play", settle=4)
    playing = clock()
    assert playing != before, "does not play: " + playing
    a.tap("video-editor:play", settle=1)
    _, (_, _, _, (x1, y1, x2, y2)) = a.find("video-editor:seek", scroll=False)
    a.adb("shell", "input", "tap", str(int(x1 + (x2 - x1) * 0.8)), str((y1 + y2) // 2))
    time.sleep(2)
    sought = clock()
    assert sought.startswith("00:1"), "seek: " + sought
    a.shot("06-editor-seek")
    return "%s → %s → %s" % (before, playing, sought)


def done():
    a.tap("video-editor:done", settle=4)
    on_publication()
    a.shot("07-after-done")


def back_from_editor():
    a.tap("op:open-edits", settle=5)
    config()
    a.back(4)
    on_publication()


def back_inside():
    a.back()
    assert "op:f:video" in a.tags(), "the queue"
    a.back()
    t = a.tags()
    assert "op:tab:Home" in t and "op:f:video" not in t, "the project's home: " + " ".join(t)
    a.back(3)
    assert "app.openpost" not in a.focused(), "back at the first screen leaves the app"
    start()
    a.find("op:tab:Review", scroll=False)


def restart_publication():
    a.tap("op:tab:Review", settle=3)
    _, (_, _, _, box) = a.find("op:queue:" + state["variant"])
    a.adb("shell", "input", "tap", str(box[0] + 200), str(box[1] + 200))
    time.sleep(3)
    on_publication()
    a.adb("shell", "input", "keyevent", "3")  # home: the app goes to the background and saves
    time.sleep(2)
    kill()
    start()
    a.find("op:key:link", timeout=60, scroll=False)


def restart_editor():
    a.tap("op:open-edits", settle=5)
    before = config()
    a.adb("shell", "input", "keyevent", "3")
    time.sleep(2)
    kill()
    start()
    a.find("video-editor:config", timeout=60, scroll=False)
    assert config() == before, (config(), before)
    a.tap("video-editor:done", settle=4)
    on_publication()
    a.shot("08-restart-done")


def link_editor():
    c = state["config"]
    q = "conn=otherdevice&project=%s&pub=%s&net=%s&v=%s&t=7" % (c["project"], c["pub"], c["net"], c["v"])
    kill()
    link("openpost://app/video-editor/edits?" + q)
    a.find("video-editor:config", timeout=60, scroll=False)
    time.sleep(6)
    got = config()
    assert got["net"] == c["net"] and got["t"] == "7", got
    _, (_, _, text, _) = a.find("video-editor:time", scroll=False)
    assert text.startswith("00:07"), "opened at t=7: " + text
    a.shot("09-link-editor")
    a.tap("video-editor:done", settle=5)
    on_publication()
    a.back(3)
    assert "video-editor:done" not in a.tags()


def link_publication():
    c = state["config"]
    at = "c%%2Fotherdevice%%2Fp%%2F%s%%2Fpub%%2F%s%%2F%s" % (c["project"], c["pub"], c["net"])
    kill()
    link("openpost://app/openpost/open?at=" + at)
    a.find("op:key:link", timeout=60, scroll=False)
    a.find("op:open-edits")
    a.shot("10-link-publication")


check("1. чистый запуск открывает OpenPost", clean)
check("вход паролем через капчу", sign_in)
check("2. «Правки видео» открывает редактор с настоящими id", to_editor)
check("плеер: пуск и перемотка", player)
check("3. «Готово» возвращает на ту же публикацию", done)
check("5a. «Назад» Android из редактора — на публикацию", back_from_editor)
check("5b. «Назад» внутри OpenPost, на первом экране — выход", back_inside)
check("6a. перезапуск на публикации", restart_publication)
check("6b. перезапуск в редакторе, «Готово» на публикацию", restart_editor)
check("4a. ссылка на редактор, «Готово» и «Назад»", link_editor)
check("4b. ссылка на публикацию", link_publication)
crash = a.adb("logcat", "-d", "-s", "AndroidRuntime:E")
print("crashes:", crash.count("FATAL EXCEPTION"))
raise SystemExit(1 if any(r[0] == "FAIL" for r in results) else 0)
