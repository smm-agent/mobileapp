"""The assistant on a device or emulator, against a local stand (OpenPost with OPENPOST_AI_* and a fake LLM behind it).
Servers by `adb reverse`. Run: python3 -I e2e/assistant_android.py   (APK: ./gradlew :composeApp:assembleDebug).
STAND (default http://127.0.0.1:17290), STAND_EMAIL / STAND_PASSWORD (default admin@openpost.io / password).
The fake LLM answers «link /project/<id>/review» with a lone link paragraph, «tools» with a tool call, else an echo."""
import importlib.util
import json
import os
import time
import urllib.request

spec = importlib.util.spec_from_file_location("opa", os.path.join(os.path.dirname(os.path.abspath(__file__)), "android.py"))
a = importlib.util.module_from_spec(spec)
spec.loader.exec_module(a)
a.SHOTS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "screens", "android-assistant")

STAND = os.environ.get("STAND", "http://127.0.0.1:17290")
EMAIL = os.environ.get("STAND_EMAIL", "admin@openpost.io")
PASSWORD = os.environ.get("STAND_PASSWORD", "password")
PORT = STAND.rsplit(":", 1)[1]
APK = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "composeApp", "build", "outputs", "apk", "debug", "composeApp-debug.apk")
results = []


def call(path, body=None, token=None):
    req = urllib.request.Request(STAND + path, json.dumps(body).encode() if body is not None else None,
                                 {"Content-Type": "application/json", **({"Authorization": "Bearer " + token} if token else {})})
    return json.load(urllib.request.urlopen(req, timeout=30))


def check(name, fn):
    try:
        results.append(("OK  ", name, fn() or ""))
    except BaseException as e:  # SystemExit from find() included
        results.append(("FAIL", name, str(e)[:300]))
        a.shot("fail-%d" % len(results))
    print(" | ".join(results[-1]), flush=True)


def type_text(pattern, text):
    """`input text` goes through the device's shell: spaces as %s, the shell's own characters escaped."""
    a.tap(pattern, 0.5)
    escaped = "".join("\\" + c if c in "()[]<>&|;'\"`$*?!#~{}" else c for c in text).replace(" ", "%s")
    a.adb("shell", "input", "text", escaped)
    time.sleep(0.5)


def tags():
    return a.tags()


def by_text(pattern, timeout=20):
    """A node of a dialog's window by its text: dialogs carry no test tags."""
    import re
    end = time.time() + timeout
    while True:
        for n in a.nodes():
            label = n.get("text") or n.get("content-desc") or ""
            if label and re.fullmatch(pattern, label):
                x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n.get("bounds")))
                return label, ((x1 + x2) // 2, (y1 + y2) // 2)
        if time.time() > end:
            raise SystemExit("no text %s" % pattern)
        time.sleep(1)


def tap_text(pattern, settle=2):
    label, (x, y) = by_text(pattern)
    a.adb("shell", "input", "tap", str(x), str(y))
    time.sleep(settle)
    return label


def wait_for(pattern, timeout=40):
    return a.find(pattern, timeout=timeout, scroll=False)


state = {}


def setup():
    a.adb("install", "-r", APK)
    a.adb("shell", "pm", "clear", "app.openpost")
    a.adb("reverse", "tcp:" + PORT, "tcp:" + PORT)
    token = call("/api/mobile/auth/login", {"login": EMAIL, "password": PASSWORD, "device": {"name": "walk", "platform": "test"}})["result"]["token"]
    state["token"] = token
    projects = call("/graphql", {"query": "{ projects { id name } }"}, token)["data"]["projects"]
    state["project"] = projects[0]["id"]
    return state["project"]


def connect():
    a.adb("shell", "am", "start", "-n", "app.openpost/openpost.shell.MainActivity")
    wait_for("op:connect:login", 60)
    for field, value in (("server", STAND), ("email", EMAIL), ("password", PASSWORD)):
        for _ in range(3):
            a.write("op:connect:" + field, value)
            # A password is shown as dots; the others are read back.
            if field == "password" or value in a.tags().get("op:connect:" + field, (0, 0, ""))[2]:
                break
    a.adb("shell", "input", "keyevent", "111")  # close the keyboard
    time.sleep(1)
    a.tap("op:connect:login", settle=6)
    wait_for("op:tab:More")
    a.shot("01-signed-in")


def entry_in_more():
    a.tap("op:tab:More", settle=2)
    rid, _ = wait_for("op:more:assistant")
    a.shot("02-more-has-assistant")
    return rid


def open_chat():
    a.tap("op:more:assistant", settle=3)
    wait_for("assistant:input", 60)
    a.shot("03-chat-opened")
    # The person's active conversation on the server may hold turns of earlier walks: a new one is the clean start.
    a.tap("assistant:new", settle=3)
    wait_for("assistant:welcome")
    a.shot("03-welcome")
    t = tags()
    assert "assistant:suggestion-0" in t, "suggestions of the server's agent are there: %s" % list(t)
    assert "assistant:input" in t


def a_turn_with_a_tool():
    type_text("assistant:input", "what tools do you have")
    a.adb("shell", "input", "keyevent", "111")
    a.tap("assistant:send", settle=1)
    wait_for("assistant:tool-list_tools", 60)
    a.shot("04-tool-call")
    end = time.time() + 60
    while time.time() < end and "assistant:reply" not in tags():
        time.sleep(1)
    time.sleep(3)
    a.shot("05-reply")
    assert "assistant:user" in tags() and "assistant:reply" in tags()


def history_and_new():
    a.tap("assistant:conversations", settle=2)
    # The list is a side sheet: a window of its own, found by its words.
    by_text("Conversations|Диалоги")
    a.shot("06-conversations")
    tap_text("New conversation|Новый диалог", settle=3)
    wait_for("assistant:welcome")
    a.shot("07-new-conversation")


def a_link_opens_the_app_screen():
    type_text("assistant:input", "link /project/%s/review" % state["project"])
    a.adb("shell", "input", "keyevent", "111")
    a.tap("assistant:send", settle=1)
    wait_for("assistant:link", 60)
    a.shot("08-link")
    a.tap("assistant:link", settle=4)
    # A page of the project opens as the same screen of the app.
    wait_for("op:tab:Review", 30)
    focus = a.focused()
    a.shot("09-review-opened-from-the-chat")
    assert "MainActivity" in focus, focus
    # Superizer 0.14: OpenPost is the start app, the root — nothing stands under it, so the chat is not on the way back.
    t = tags()
    assert "op:tab:Review" in t and not [k for k in t if k.startswith("assistant:")], list(t)


def back_from_the_chat_returns_to_where_it_was_opened():
    a.tap("op:tab:More", settle=2)
    a.tap("op:more:assistant", settle=3)
    wait_for("assistant:input", 60)
    a.back(settle=3)
    # Back on the chat's first screen reopens OpenPost as it was: «Ещё».
    wait_for("op:more:assistant", 20)
    a.shot("10-back-from-the-chat")


def arrow_in_the_header_returns_too():
    # The chat is fullscreen with a header of its own: the arrow in it does what the system Back does.
    a.tap("op:more:assistant", settle=3)
    wait_for("assistant:back", 60)
    a.shot("10b-chat-header")
    a.tap("assistant:back", settle=3)
    wait_for("op:more:assistant", 20)
    assert "assistant:input" not in tags()


def card_on_home():
    a.tap("op:tab:Home", settle=3)
    wait_for("op:home:assistant")
    a.shot("11-home-card")
    a.tap("op:home:assistant", settle=3)
    wait_for("assistant:input", 60)
    a.shot("12-chat-from-home")


check("setup", setup)
check("sign in to the stand", connect)
check("«Ассистент» in «Ещё»", entry_in_more)
check("the chat opens with the agent's welcome", open_chat)
check("a turn with a tool call streams", a_turn_with_a_tool)
check("dialogs: the list, a new one", history_and_new)
check("a link of the reply opens the review screen of the app", a_link_opens_the_app_screen)
check("back from the chat reopens OpenPost as it was", back_from_the_chat_returns_to_where_it_was_opened)
check("the arrow in the chat's header returns the same way", arrow_in_the_header_returns_too)
check("the card on the project home opens the chat", card_on_home)
print("\n".join(" | ".join(r) for r in results))
raise SystemExit(0 if all(r[0].startswith("OK") for r in results) else 1)
