#!/usr/bin/env python3
"""Locate the first notification card in a screenshot of the shade, in screen coordinates.

The uiautomator tree of the shade has come back without the notification rows twice
(runs 48151109127 and 48153833840) while the frame plainly shows the card, so the tap is
located from the picture. The tap is still judged by what it does: the app must be the
resumed activity and the after frame must show the chat, or the run says it did not land.

Usage: find_notification_card.py SHADE.png SCREEN_W SCREEN_H
Prints "x y" on stdout, or nothing when no card is found.
"""
import sys

from PIL import Image


def main():
    path, sw, sh = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
    img = Image.open(path).convert("RGB")
    w, h = img.size

    def is_bright(x, y):
        r, g, b = img.getpixel((x, y))
        return r > 200 and g > 200 and b > 200

    def bright_width(y):
        n = 0
        for x in range(0, w, 4):
            if is_bright(x, y):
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
        return 1

    top, bottom = bands[0]
    cx = w // 2
    cy = (top + bottom) // 2
    print(int(cx * sw / w), int(cy * sh / h))
    return 0


if __name__ == "__main__":
    sys.exit(main())
