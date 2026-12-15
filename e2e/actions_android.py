"""Screens by link and the main actions on a device, checked on the server. After stage2_android.py (signed in)."""
import importlib.util
import json
import os
import re
import subprocess
import time
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))


def load(name):
    spec = importlib.util.spec_from_file_location(name, os.path.join(HERE, name + ".py"))
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


a = load("android")
ROOT = os.environ.get("OPENPOST", "/prj/layers-fw/openpost")
BASE = "http://127.0.0.1:17280"
TOKEN = subprocess.run([ROOT + "/devtools/mobile-dev/login.sh", BASE, "anna@example.com", "anna-dev-2026", "android walk"], capture_output=True, text=True).stdout.strip()
results = []


def gql(query):
    req = urllib.request.Request(BASE + "/graphql", json.dumps({"query": query}).encode(), {"Authorization": "Bearer " + TOKEN, "Content-Type": "application/json"})
    body = json.load(urllib.request.urlopen(req, timeout=30))
    assert "errors" not in body, body["errors"]
    return body["data"]


def check(name, fn):
    try:
        results.append(("OK  ", name, fn() or ""))
    except BaseException as e:
        results.append(("FAIL", name, str(e)[:300]))
        a.shot("fail-actions-%d" % len(results))
    print(" | ".join(results[-1]), flush=True)


def link(url, wait, settle=4):
    a.adb("shell", "am", "force-stop", "app.openpost")
    a.adb("shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", "'" + url + "'")
    a.find(wait, timeout=60, scroll=False)
    time.sleep(settle)


def enc(s):
    return "".join(c if c.isalnum() or c in "-._~" else "%%%02X" % ord(c) for c in s)


def app(at, wait, settle=3):
    link("openpost://app/openpost/open?at=" + enc(at), wait, settle)


project = [p for p in gql("{ projects { id name } }")["projects"] if p["name"] == "RestoApp"][0]["id"]
queue = [dict(v, pub=g["publication"]["id"]) for g in gql('{ reviewQueue(projectId:"%s") { groups { publication { id } variants { id media { kind } } } } }' % project)["reviewQueue"]["groups"] for v in g["variants"]]
video = [v for v in queue if any(m["kind"] == "video" for m in v["media"])][0]
picture = [v for v in queue if v["media"] and all(m["kind"] == "image" for m in v["media"])][0]
base = "c/x/p/%s" % project


def screens():
    for name, at, wait in [
        ("home", base + "/home", "op:tile:waiting"), ("tasks", base + "/tasks", "op:new-task"), ("calendar", base + "/tasks?view=calendar", "op:day-list"),
        ("media", base + "/media", "op:upload"), ("more", base + "/more", "op:more:media"), ("summary", "summary", "op:seg:summary"), ("notifications", "notifications", "op:f:all"),
    ]:
        app(at, wait)
        a.shot("screen-" + name)
    return "7 экранов"


def approve():
    app(base + "/pub/%s/%s" % (picture["pub"], picture["id"]), "op:approve")
    a.tap("op:approve", settle=5)
    s = gql('{ variant(id:"%s") { status approvedRevisionId currentRevisionId } }' % picture["id"])["variant"]
    assert s["status"] == "approved" and s["approvedRevisionId"] == s["currentRevisionId"], s
    a.shot("approved")


def edit_with_area():
    link("openpost://app/video-editor/edits?conn=x&project=%s&pub=%s&net=%s&t=3" % (project, video["pub"], video["id"]), "op:editor:tool-note", 6)
    a.tap("op:editor:tool-note")
    a.write("op:editor:text", "Android%sarea")
    a.adb("shell", "input", "keyevent", "111")
    time.sleep(1)
    a.tap("op:editor:area")
    _, (_, _, _, (x1, y1, x2, y2)) = a.find("op:editor:frame", scroll=False)
    w, h = x2 - x1, y2 - y1
    a.adb("shell", "input", "swipe", str(int(x1 + w * 0.3)), str(int(y1 + h * 0.3)), str(int(x1 + w * 0.6)), str(int(y1 + h * 0.5)), "700")
    time.sleep(1)
    a.shot("editor-area")
    a.tap("op:editor:hint-done")
    a.tap("op:editor:save", settle=5)
    notes = gql('{ videoNotes(variantId:"%s") { text startSec props } }' % video["id"])["videoNotes"]
    n = [x for x in notes if x["text"] == "Android area"][0]
    p = n["props"]
    assert abs(n["startSec"] - 3) < 0.3 and abs(p["x"] - 45) < 4 and abs(p["w"] - 30) < 4, n
    a.shot("editor-saved")
    return json.dumps(p)


def mark_on_picture():
    other = [v for v in gql('{ variants(filter:{projectId:"%s", status:["approved","pending_review","changes_requested","draft"]}) { items { id publicationId media { kind } } } }' % project)["variants"]["items"] if v["media"] and all(m["kind"] == "image" for m in v["media"])][0]
    link("openpost://app/photo-editor/marks?conn=x&project=%s&pub=%s&net=%s" % (project, other["publicationId"], other["id"]), "op:marks:picture", 5)
    _, (_, _, _, (x1, y1, x2, y2)) = a.find("op:marks:picture", scroll=False)
    a.adb("shell", "input", "tap", str(int(x1 + (x2 - x1) * 0.25)), str(int(y1 + (y2 - y1) * 0.25)))
    time.sleep(1.5)
    a.write("op:marks:text", "Android%smark")
    a.adb("shell", "input", "keyevent", "111")
    time.sleep(1)
    a.tap("op:marks:save", settle=5)
    n = [x for x in gql('{ videoNotes(variantId:"%s") { text mediaKind props } }' % other["id"])["videoNotes"] if x["text"] == "Android mark"][0]
    assert n["mediaKind"] == "image" and abs(n["props"]["x"] - 25) < 3, n
    a.shot("photo-mark")
    return json.dumps(n["props"])


def pair_by_qr_link():
    # The code the web's page would show, asked as the web does (a cookie session).
    import http.cookiejar
    jar = http.cookiejar.CookieJar()
    web = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
    cookies = subprocess.run(["node", os.path.join(HERE, "webcode.mjs")], capture_output=True, text=True, timeout=180)
    code = re.search(r"CODE (\S+)", cookies.stdout)
    assert code, cookies.stdout + cookies.stderr[-300:]
    link("openpost://connect?v=1&server=%s&code=%s&name=Bob" % (enc("http://localhost:17280"), code.group(1)), "op:connect:code")
    a.shot("pair-confirm")
    a.tap("op:connect:login", settle=6)
    app("connections", "op:add-connection")
    t = a.tags()
    assert len([k for k in t if k.startswith("op:connection:")]) == 2, list(t)
    a.shot("connections-two")
    return "код " + code.group(1)


def scanner():
    app("connect/manual", "op:connect:link")
    assert "op:connect:scan" in a.tags(), "no scan button"
    a.tap("op:connect:scan", settle=4)
    a.shot("scanner")
    focused = a.focused()
    xml = a.adb("exec-out", "cat", "/sdcard/op.xml")
    a.back(2)
    return "после «Сканировать»: " + ("экран сканера" if "CaptureActivity" in focused else "запрос разрешения камеры" if "ermission" in focused + xml else focused[-80:])


check("экраны по ссылкам", screens)
check("согласование → в базе approved", approve)
check("правка с областью на видео", edit_with_area)
check("метка на картинке", mark_on_picture)
check("подключение по ссылке из QR (второй аккаунт)", pair_by_qr_link)
check("кнопка «Сканировать QR»", scanner)
print("crashes:", a.adb("logcat", "-d", "-s", "AndroidRuntime:E").count("FATAL EXCEPTION"))
raise SystemExit(1 if any(r[0] == "FAIL" for r in results) else 0)
