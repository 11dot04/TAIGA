#!/usr/bin/env python3
"""Writes the What's new entry for a release from the commit messages.

Any commit message line that starts with "News:" becomes one line in the entry for the tag being built.
Run by the workflow on tag builds, before the app is built; the result goes into the APK, and is not committed.
An entry already in app/src/main/assets/whatsnew.json for that version is kept, and the new lines are added after it.

  python3 tools/whatsnew.py 1.0.1
"""
import json
import re
import subprocess
import sys

PATH = "app/src/main/assets/whatsnew.json"


def git(*args):
    return subprocess.run(["git", *args], capture_output=True, text=True).stdout.strip()


def main():
    version = sys.argv[1].lstrip("v")
    tags = [t for t in git("tag", "--list", "v*", "--sort=-v:refname").splitlines() if t.lstrip("v") != version]
    prev = next((t for t in tags if re.fullmatch(r"v\d+(\.\d+)*", t)), None)
    span = f"{prev}..HEAD" if prev else "HEAD"
    lines = []
    for body in git("log", span, "--format=%B%x00").split("\x00"):
        for line in body.splitlines():
            m = re.match(r"\s*news:\s*(.+)", line, re.I)
            if m and m.group(1).strip() not in lines:
                lines.append(m.group(1).strip())
    data = json.load(open(PATH))
    entry = next((e for e in data if e["v"] == version), None)
    if entry is None:
        entry = {"v": version, "items": []}
        data.insert(0, entry)
    entry["items"] += [l for l in lines if l not in entry["items"]]
    if not entry["items"]:
        data.remove(entry)
    with open(PATH, "w") as f:
        json.dump(data, f, indent=1, ensure_ascii=False)
    print(f"{version}: {len(lines)} new lines, since {prev or 'the start'}")


main()
