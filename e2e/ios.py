"""Builds OpenPost on a Mac, walks it on a simulator of its own and checks the results on the local server.

Run (servers up, freshly seeded): python3 -I e2e/ios.py [iphone|ipad] [test…]
  OPENPOST_MAC      ssh destination of the Mac (default osx15)
  OPENPOST_MAC_SSH  extra ssh options, e.g. "-o HostKeyAlias=osx15.m42.cx -J user@jump:22"
  OPENPOST_MAC_ENV  shell lines run before the build (JAVA_HOME, ANDROID_HOME)
"""
import importlib.util
import json
import os
import re
import shlex
import subprocess
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
APP = os.path.dirname(HERE)
MAC = os.environ.get("OPENPOST_MAC", "osx15")
SSH = ["ssh", "-o", "BatchMode=yes", *shlex.split(os.environ.get("OPENPOST_MAC_SSH", ""))]
ENV = os.environ.get("OPENPOST_MAC_ENV", "export JAVA_HOME=$HOME/.jdks/jdk-17.0.20+8/Contents/Home ANDROID_HOME=$HOME/android/sdk")
REMOTE = "build/openpost"
DEVICES = {"iphone": ("OpenPost iPhone", "iPhone 16 Pro"), "ipad": ("OpenPost iPad", "iPad Air 11-inch (M3)")}

spec = importlib.util.spec_from_file_location("act", os.path.join(HERE, "server.py"))
server = importlib.util.module_from_spec(spec)
spec.loader.exec_module(server)
gql, enc = server.gql, server.enc


def mac(command, check=True, timeout=1800):
    out = subprocess.run([*SSH, MAC, command], capture_output=True, text=True, timeout=timeout)
    if check and out.returncode:
        raise SystemExit(f"on the Mac: {command[:200]}\n{out.stdout[-3000:]}{out.stderr[-1000:]}")
    return out.stdout


def sync():
    superizer = os.path.realpath(os.path.join(APP, "superizer"))
    skip = [f"--exclude={x}" for x in (".git", "build/", ".gradle/", ".kotlin/", "kotlin-js-store", "local.properties", "node_modules", ".playwright-mcp", "__pycache__")]
    mac(f"mkdir -p {REMOTE}/app {REMOTE}/superizer")
    for source, target, more in [(APP, "app", ["--exclude=/superizer", "--exclude=/screens"]), (superizer, "superizer", [])]:
        subprocess.run(["rsync", "-az", "--delete", *skip, *more, "-e", shlex.join(SSH), source + "/", f"{MAC}:{REMOTE}/{target}/"], check=True)
    mac(f'cd {REMOTE} && ln -sfn ../superizer app/superizer && for d in app superizer; do echo "sdk.dir=$HOME/android/sdk" > $d/local.properties; done')


def simulator(kind):
    name, model = DEVICES[kind]
    found = re.search(rf"{re.escape(name)} \(([0-9A-F-]{{36}})\)", mac("xcrun simctl list devices available"))
    udid = found.group(1) if found else mac(f"xcrun simctl create {shlex.quote(name)} {shlex.quote(model)}").strip()
    # Ours alone, so it starts clean.
    mac(f"xcrun simctl shutdown {udid}; xcrun simctl erase {udid} && xcrun simctl boot {udid} && xcrun simctl bootstatus {udid} -b")
    # The Keychain outlives an erase of the app, not of the device; nothing else to reset.
    return udid


def xcodebuild(udid, action, env=None, only=()):
    variables = "".join(f"export TEST_RUNNER_{k}={shlex.quote(v)}\n" for k, v in (env or {}).items())
    args = " ".join(f"-only-testing:iosAppUITests/WalkTests/{t}" for t in only)
    script = f"{ENV}\n{variables}cd $HOME/{REMOTE}/app && xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug -destination id={udid} -derivedDataPath $HOME/{REMOTE}/dd {args} {action} > $HOME/{REMOTE}/{action}.log 2>&1\n"
    code = subprocess.run([*SSH, MAC, "sh -s"], input=script, text=True, capture_output=True, timeout=3600).returncode
    log = mac(f"cat {REMOTE}/{action}.log")
    with open(f"/tmp/openpost-ios-{action}.log", "w") as f:
        f.write(log)
    return code, log


def report(log):
    for line in log.splitlines():
        if re.search(r"Test Case .*(passed|failed)|RESULT |XCTAssert|error: -\[|\*\* TEST|BUILD (SUCCEEDED|FAILED)", line):
            print(line.strip()[:400], flush=True)


def main():
    kind = sys.argv[1] if len(sys.argv) > 1 else "iphone"
    wanted = sys.argv[2:]
    shots = f"{REMOTE}/shots/{kind}"
    sync()
    tunnel = subprocess.Popen([*SSH, "-N", "-o", "ExitOnForwardFailure=yes", "-R", "17280:127.0.0.1:17280", "-R", "17281:127.0.0.1:17281", MAC])
    try:
        time.sleep(5)
        assert tunnel.poll() is None, "the tunnel to the servers did not start"
        udid = simulator(kind)
        mac(f"rm -rf {shots}; mkdir -p {shots}")
        code, log = xcodebuild(udid, "build-for-testing")
        if code:
            print(log[-4000:])
            raise SystemExit("the build failed")
        facts = server.facts()
        base = f"c/x/p/{facts['project']}"
        link = lambda at: "openpost://app/openpost/open?at=" + enc(at)
        video, picture, other = facts["video"], facts["picture"], facts["other"]
        env = {"SHOTS": mac(f"cd {shots} && pwd").strip()}
        for name in ["home", "tasks", "content", "media", "more"]:
            env[f"LINK_{name.upper()}"] = link(f"{base}/{name}")
        env["LINK_SUMMARY"] = link("summary")
        env["LINK_NOTIFICATIONS"] = link("notifications")
        env["LINK_CONNECTIONS"] = link("connections")
        env["LINK_APPROVE"] = link(f"{base}/pub/{picture['pub']}/{picture['id']}")
        env["LINK_EDIT"] = f"openpost://app/video-editor/edits?conn=x&project={facts['project']}&pub={video['pub']}&net={video['id']}&t=3"
        env["LINK_MARKS"] = f"openpost://app/photo-editor/marks?conn=x&project={facts['project']}&pub={other['publicationId']}&net={other['id']}"
        first = ["test1SignIn", "test2ReviewAndEditor", "test3Screens", "test4ApproveByLink", "test5EditWithArea", "test6PictureMark"]
        second = ["test7PairByQrLink", "test8UploadFromPhotos"]
        failed = 0
        before = server.media_count(facts["project"])
        for group in (first, second):
            tests = [t for t in group if not wanted or t in wanted]
            if not tests:
                continue
            if group is second:
                # A pairing code lives a few minutes: asked for just before it is used.
                env["LINK_PAIR"] = server.pair_link()
            code, log = xcodebuild(udid, "test-without-building", env, tests)
            report(log)
            failed += code != 0
        checks = {
            "test4ApproveByLink": lambda: server.approved(picture["id"]),
            "test5EditWithArea": lambda: server.area_note(video["id"], "iOS area"),
            "test6PictureMark": lambda: server.picture_mark(other["id"], "iOS mark"),
            "test7PairByQrLink": lambda: server.devices_of("bob@example.com", "bob-dev-2026"),
            "test8UploadFromPhotos": lambda: server.uploaded(facts["project"], before),
        }
        for test, check in checks.items():
            if wanted and test not in wanted:
                continue
            try:
                print("SERVER OK  ", test, check())
            except Exception as e:
                failed += 1
                print("SERVER FAIL", test, str(e)[:300])
        local = os.path.join(APP, "screens", "ios", kind)
        os.makedirs(local, exist_ok=True)
        subprocess.run(["rsync", "-az", "-e", shlex.join(SSH), f"{MAC}:{shots}/", local + "/"], check=True)
        crashes = mac(f"ls ~/Library/Logs/DiagnosticReports 2>/dev/null | grep -c '^OpenPost' || true").strip()
        print("crash reports of OpenPost on the Mac:", crashes)
        raise SystemExit(1 if failed else 0)
    finally:
        tunnel.terminate()


main()
