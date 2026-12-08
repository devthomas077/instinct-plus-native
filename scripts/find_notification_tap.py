#!/usr/bin/env python3
"""Print the centre of the first notification in a uiautomator dump of the shade.

usage: python3 scripts/find_notification_tap.py shade.xml com.thomas0maged.relay

The shade's own tree is the authority on where the row is; a fixed pixel is a guess that
moves with the number of notifications. Nothing is printed when no row is found.
"""
import re
import sys

path = sys.argv[1]
app = sys.argv[2] if len(sys.argv) > 2 else ""
try:
    xml = open(path, encoding="utf-8", errors="replace").read()
except Exception:
    sys.exit(0)

node = re.compile(r"<node[^>]*>")
bounds = re.compile(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')

best = None
for m in node.finditer(xml):
    tag = m.group(0)
    text = re.search(r'text="([^"]*)"', tag)
    desc = re.search(r'content-desc="([^"]*)"', tag)
    pkg = re.search(r'package="([^"]*)"', tag)
    hay = ((text.group(1) if text else "") + " " + (desc.group(1) if desc else "")).lower()
    mine = app and pkg and pkg.group(1) == app
    if "instinct" in hay or "i+" in hay or mine:
        b = bounds.search(tag)
        if not b:
            continue
        x1, y1, x2, y2 = (int(g) for g in b.groups())
        if x2 - x1 < 100 or y2 - y1 < 40:
            continue
        best = ((x1 + x2) // 2, (y1 + y2) // 2)
        break

if best:
    print(best[0], best[1])
