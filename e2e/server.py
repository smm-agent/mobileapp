"""What the iOS walk asks the local dev server: ids for its links, and what the app's actions left there."""
import json
import os
import re
import sqlite3
import subprocess
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.environ.get("OPENPOST", "/prj/layers-fw/openpost")
BASE = "http://127.0.0.1:17280"
_token = []


def gql(query):
    if not _token:
        _token.append(subprocess.run([ROOT + "/devtools/mobile-dev/login.sh", BASE, "anna@example.com", "anna-dev-2026", "ios walk check"], capture_output=True, text=True, check=True).stdout.strip())
    req = urllib.request.Request(BASE + "/graphql", json.dumps({"query": query}).encode(), {"Authorization": "Bearer " + _token[0], "Content-Type": "application/json"})
    body = json.load(urllib.request.urlopen(req, timeout=30))
    assert "errors" not in body, body["errors"]
    return body["data"]


def enc(s):
    return "".join(c if c.isalnum() or c in "-._~" else "%%%02X" % ord(c) for c in s)


def facts():
    project = [p for p in gql("{ projects { id name } }")["projects"] if p["name"] == "RestoApp"][0]["id"]
    queue = [dict(v, pub=g["publication"]["id"]) for g in gql('{ reviewQueue(projectId:"%s") { groups { publication { id } variants { id media { kind } } } } }' % project)["reviewQueue"]["groups"] for v in g["variants"]]
    video = [v for v in queue if any(m["kind"] == "video" for m in v["media"])][0]
    picture = [v for v in queue if v["media"] and all(m["kind"] == "image" for m in v["media"])][0]
    items = gql('{ variants(filter:{projectId:"%s", status:["approved","pending_review","changes_requested","draft"]}) { items { id publicationId media { kind } } } }' % project)["variants"]["items"]
    other = [v for v in items if v["id"] != picture["id"] and v["media"] and all(m["kind"] == "image" for m in v["media"])]
    return {"project": project, "video": video, "picture": picture, "other": other[0] if other else dict(picture, publicationId=picture["pub"])}


def approved(variant):
    s = gql('{ variant(id:"%s") { status approvedRevisionId currentRevisionId } }' % variant)["variant"]
    assert s["status"] == "approved" and s["approvedRevisionId"] == s["currentRevisionId"], s
    return "approved"


def _note(variant, text):
    notes = gql('{ videoNotes(variantId:"%s") { text startSec mediaKind props } }' % variant)["videoNotes"]
    found = [n for n in notes if n["text"] == text]
    assert found, "no note «%s»" % text
    return found[0]


def area_note(variant, text):
    n = _note(variant, text)
    p = n["props"]
    assert abs(n["startSec"] - 3) < 0.3 and abs(p["x"] - 45) < 5 and abs(p["w"] - 30) < 5, n
    return json.dumps(p)


def picture_mark(variant, text):
    n = _note(variant, text)
    assert n["mediaKind"] == "image" and abs(n["props"]["x"] - 25) < 4, n
    return json.dumps(n["props"])


def pair_link():
    """The code the web's page would show, asked as the web does (a cookie session)."""
    out = subprocess.run(["node", os.path.join(HERE, "webcode.mjs")], capture_output=True, text=True, timeout=180)
    code = re.search(r"CODE (\S+)", out.stdout)
    assert code, out.stdout + out.stderr[-300:]
    return "openpost://connect?v=1&server=%s&code=%s&name=Bob" % (enc("http://localhost:17280"), code.group(1))


def devices_of(email, password):
    """The device list is the web's (cookies), so the test database is read instead."""
    db = sqlite3.connect("file:%s/.dev-mobile/main/openpost.sqlite?mode=ro" % ROOT, uri=True)
    rows = db.execute("select platform, name, connected_via from mobile_devices where platform = 'ios' order by created_at").fetchall()
    assert len(rows) >= 2, rows
    return str(rows)


def _media(project):
    return gql('{ media(projectId:"%s") { total } }' % project)["media"]["total"]


def media_count(project):
    return _media(project)


def uploaded(project, before):
    now = _media(project)
    assert now == before + 1, "media: %d → %d" % (before, now)
    return "media %d → %d" % (before, now)
