#!/usr/bin/env python3
"""
The TestFlight notes: TESTFLIGHT.txt, rewritten in Russian before every upload, becomes the build's
«What to Test» in App Store Connect (testflight-distribute.py writes it there).

    python3 scripts/testflight_notes.py check <base commit>   # fails unless the file is fresh
    python3 scripts/testflight_notes.py text                  # prints what goes to TestFlight

`check` runs in ios.yml before anything is signed or compiled. Fresh means: not empty, not longer than
Apple takes, and changed between <base commit> and HEAD — between the push's previous tip and its new
one, or between the pull request's base and its merge commit. A push that brings no new notes would
give the testers the previous build's text, so it is refused.
"""
import os
import subprocess
import sys
import unicodedata

PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "TESTFLIGHT.txt")
NAME = "TESTFLIGHT.txt"
LIMIT = 4000  # betaBuildLocalizations.whatsNew


def refused(notes):
    """
    The characters App Store Connect answers with INVALID_TEXT, and then the build goes out without its notes:
    emoji and pictographs (build 25: «✦»). «№», of the same Unicode category, it takes.
    """
    return sorted({c for c in notes if unicodedata.category(c) in ("So", "Co", "Cn") and c != "№"})


def text():
    """The file without its # lines and the blank lines around them."""
    try:
        with open(PATH, encoding="utf-8") as f:
            lines = [line.rstrip() for line in f if not line.lstrip().startswith("#")]
    except FileNotFoundError:
        return ""
    return "\n".join(lines).strip()


def error(message):
    print(f"::error file={NAME}::{message}", flush=True)
    sys.exit(1)


def check(base):
    notes = text()
    if not notes:
        error(f"{NAME} is empty: write in Russian what changed since the last TestFlight build")
    if len(notes) > LIMIT:
        error(f"{NAME} holds {len(notes)} characters; TestFlight takes {LIMIT}")
    if refused(notes):
        error(f"{NAME} has characters TestFlight refuses: {' '.join(refused(notes))}. Put words in their place")
    if base and set(base) != {"0"}:
        changed = subprocess.run(["git", "diff", "--quiet", base, "HEAD", "--", NAME],
                                 cwd=os.path.dirname(PATH)).returncode
        if changed == 0:
            error(f"{NAME} did not change in what is being sent ({base[:12]}..HEAD). Before every TestFlight "
                  "upload, clear it and write anew, in Russian, what changed since the last build")
        if changed != 1:
            error(f"git could not compare {NAME} with {base} (is the history fetched? fetch-depth: 0)")
    else:
        print(f"::warning file={NAME}::No base commit to compare with; is the text new for this build?")
    print(f"{NAME} — what the testers will read:\n{notes}")


if __name__ == "__main__":
    if sys.argv[1:2] == ["text"]:
        print(text())
    elif sys.argv[1:2] == ["check"] and len(sys.argv) <= 3:
        check(sys.argv[2] if len(sys.argv) == 3 else "")
    else:
        sys.exit(__doc__)
