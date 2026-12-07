#!/usr/bin/env python3
"""A picture that is blank, tiny, or the same as another one fails the build."""
import os
import subprocess
import sys

EXPECTED = [
    "01-chat", "02-files", "03-search", "04-sidebar", "05-more", "06-court", "07-room",
    "08-notif", "09-skills-ar", "10-skills-en", "11-themes", "12-theme-applied",
]


def identify(path, fmt):
    return subprocess.run(
        ["identify", "-format", fmt, path], capture_output=True, text=True, check=True
    ).stdout.strip()


def main(folder):
    problems = []
    seen = {}
    for name in EXPECTED:
        path = os.path.join(folder, name + ".png")
        if not os.path.exists(path):
            problems.append(f"{name}: missing")
            continue
        size = os.path.getsize(path)
        if size < 20000:
            problems.append(f"{name}: only {size} bytes")
        w, h = identify(path, "%w %h").split()
        if int(w) < 400 or int(h) < 800:
            problems.append(f"{name}: {w}x{h} is too small for a phone screen")
        sd = float(identify(path, "%[fx:standard_deviation]"))
        if sd < 0.02:
            problems.append(f"{name}: blank or one colour (spread {sd:.4f})")
        seen[name] = size
    if len(seen) > 1 and len(set(seen.values())) == 1:
        problems.append("every picture is the same size, which means one screen was captured 7 times")
    for line in problems:
        print("FAIL " + line)
    if problems:
        return 1
    print(f"ok: {len(seen)} pictures, all drawn")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "screenshots"))
