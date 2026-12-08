#!/usr/bin/env python3
"""Locate the first notification card in a raw screencap of the shade, in screen coordinates.

Two runs (48151109127, 48153833840) came back with a shade tree that had no notification rows
while the frame plainly showed the card, so the tap is located from the picture. This reads the
raw screencap (adb exec-out screencap, no -p) with the standard library only: the runner's python3
has no Pillow, which is why the first version of this found nothing at all.

Usage: find_notification_card.py SHADE.raw
Prints "x y", or nothing when no card is found.
"""
import sys


def load(path):
    data = open(path, "rb").read()
    if len(data) < 12:
        raise SystemExit("screencap file is too short: " + path)
    w = int.from_bytes(data[0:4], "little")
    h = int.from_bytes(data[4:8], "little")
    for off in (16, 12):
        if len(data) == off + w * h * 4:
            return w, h, off, data
    raise SystemExit("unexpected screencap layout: %d bytes for %dx%d" % (len(data), w, h))


def main():
    path = sys.argv[1]
    w, h, off, data = load(path)

    def bright_width(y):
        n = 0
        base = off + y * w * 4
        for x in range(0, w, 4):
            i = base + x * 4
            if data[i] > 200 and data[i + 1] > 200 and data[i + 2] > 200:
                n += 1
        return n * 4

    # The quick-settings panel is the first light block; the notifications start below it.
    top_limit = int(h * 0.22)
    bottom_limit = int(h * 0.90)
    bands = []
    start = None
    for y in range(top_limit, bottom_limit):
        wide = bright_width(y) > w * 0.55
        if wide and start is None:
            start = y
        elif not wide and start is not None:
            if y - start >= 60:
                bands.append((start, y))
            start = None
    if start is not None and bottom_limit - start >= 60:
        bands.append((start, bottom_limit))
    if not bands:
        print("no light card found between %d and %d px" % (top_limit, bottom_limit), file=sys.stderr)
        return 1

    top, bottom = bands[0]
    print(w // 2, (top + bottom) // 2)
    return 0


if __name__ == "__main__":
    sys.exit(main())
