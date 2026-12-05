"""Stage 2 on a device: the jumps between OpenPost and the video editor. Servers by `adb reverse`.
Run: python3 -I e2e/stage2_android.py   (a freshly installed app: `adb shell pm clear app.openpost`)."""
import importlib.util
import os
import time

spec = importlib.util.spec_from_file_location("opa", os.path.join(os.path.dirname(os.path.abspath(__file__)), "android.py"))
a = importlib.util.module_from_spec(spec)
spec.loader.exec_module(a)

results = []

import json
import subprocess
import urllib.request

ROOT = os.environ.get("OPENPOST", "/prj/layers-fw/openpost")
TOKEN = subprocess.run([ROOT + "/devtools/mobile-dev/login.sh", "http://127.0.0.1:17280", "anna@example.com", "anna-dev-2026", "android walk"], capture_output=True, text=True).stdout.strip()


def gql(query):
    req = urllib.request.Request("http://127.0.0.1:17280/graphql", json.dumps({"query": query}).encode(), {"Authorization": "Bearer " + TOKEN, "Content-Type": "application/json"})
    body = json.load(urllib.request.urlopen(req, timeout=30))
    assert "errors" not in body, body["errors"]
    return body["data"]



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


def clock():
    return a.find("op:editor:time", scroll=False)[1][2]


def on_publication():
    a.find("op:key:link")
    t = a.tags()
    assert "op:f:video" not in t, "the list"
    assert "op:editor:close" not in t, "the editor"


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
    if "op:connect:email" not in a.tags():
        a.tap("op:seg:password")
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
    rid, (_, _, _, box) = a.find("op:queue:.*")
    state["variant"] = rid.split(":")[2]
    a.shot("03-review")
    a.adb("shell", "input", "tap", str(box[0] + 200), str(box[1] + 200))
    time.sleep(3)
    a.shot("04-publication")
    v = gql('{ variant(id:"%s") { publicationId publication { projectId } } }' % state["variant"])["variant"]
    state["pub"], state["project"] = v["publicationId"], v["publication"]["projectId"]
    a.tap("op:open-edits", settle=8)
    # Dialogs are windows of their own without test tags: the count on «Список» is compared with the server's.
    expected = [n for n in gql('{ videoNotes(variantId:"%s") { id status } }' % state["variant"])["videoNotes"] if n["status"] == "open"]
    label = a.find("op:editor:tool-list", scroll=False)[1][2]
    assert label.endswith(" %d" % len(expected)), (label, len(expected))
    a.shot("05-editor")
    return "правок: %d" % len(expected)


def player():
    before = clock()
    assert before.endswith("00:15"), "duration: " + before
    a.tap("op:editor:play", settle=4)
    playing = clock()
    assert playing != before, "does not play: " + playing
    a.tap("op:editor:play", settle=1)
    _, (_, _, _, (x1, y1, x2, y2)) = a.find("op:editor:timeline", scroll=False)
    paused = clock()
    a.adb("shell", "input", "swipe", str(int(x1 + (x2 - x1) * 0.2)), str((y1 + y2) // 2), str(int(x1 + (x2 - x1) * 0.9)), str((y1 + y2) // 2), "600")
    time.sleep(2)
    sought = clock()
    assert sought != paused, "the timeline drag does not seek: " + sought
    a.shot("06-editor-seek")
    return "%s → %s → %s" % (before, playing, sought)


def done():
    a.tap("op:editor:close", settle=4)
    on_publication()
    a.shot("07-after-done")


def back_from_editor():
    a.tap("op:open-edits", settle=5)
    clock()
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
    a.tap("op:open-edits", settle=6)
    a.tap("op:editor:next", settle=2)
    before = clock()
    a.adb("shell", "input", "keyevent", "3")
    time.sleep(2)
    kill()
    start()
    a.find("op:editor:time", timeout=60, scroll=False)
    time.sleep(6)
    assert clock() == before, (clock(), before)
    a.tap("op:editor:close", settle=4)
    on_publication()
    a.shot("08-restart-done")


def link_editor():
    q = "conn=otherdevice&project=%s&pub=%s&net=%s&t=7" % (state["project"], state["pub"], state["variant"])
    kill()
    link("openpost://app/video-editor/edits?" + q)
    a.find("op:editor:time", timeout=60, scroll=False)
    time.sleep(8)
    assert clock().startswith("00:07"), "opened at t=7: " + clock()
    a.shot("09-link-editor")
    a.tap("op:editor:close", settle=5)
    on_publication()
    a.back(3)
    assert "op:editor:close" not in a.tags()


def link_publication():
    at = "c%%2Fotherdevice%%2Fp%%2F%s%%2Fpub%%2F%s%%2F%s" % (state["project"], state["pub"], state["variant"])
    kill()
    link("openpost://app/openpost/open?at=" + at)
    a.find("op:key:link", timeout=60, scroll=False)
    a.find("op:open-edits")
    a.shot("10-link-publication")


check("1. чистый запуск открывает OpenPost", clean)
check("вход паролем через капчу", sign_in)
check("2. «Правки видео» открывает редактор того же варианта", to_editor)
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
