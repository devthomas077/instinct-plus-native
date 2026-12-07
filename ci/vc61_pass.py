#!/usr/bin/env python3
"""Photograph and screen-record an already-built APK, driven by adb alone.

Nothing is built here: the APK handed in is the exact file that is on the
phone, so the pictures show what the person holding the phone sees.

usage: python3 ci/vc61_pass.py path/to/app.apk
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.thomas0maged.relay"
SHOTS = "screenshots"
VIDS = "videos"
LOG = open("ui-log.txt", "w", encoding="utf-8")


def log(*a):
    line = " ".join(str(x) for x in a)
    print(line, flush=True)
    LOG.write(line + "\n")
    LOG.flush()


def adb(*a, timeout=180):
    try:
        return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        log("adb timeout:", a)
        return subprocess.CompletedProcess(["adb", *a], 1, "", "timeout")


def sh(*a):
    return adb("shell", *a)


def wait_boot():
    adb("wait-for-device")
    for _ in range(120):
        if sh("getprop", "sys.boot_completed").stdout.strip() == "1":
            break
        time.sleep(2)
    sh("input", "keyevent", "82")
    # A loaded runner makes System UI ANR, and its dialog would cover the app.
    sh("settings", "put", "global", "hide_error_dialogs", "1")
    sh("am", "broadcast", "-a", "android.intent.action.CLOSE_SYSTEM_DIALOGS")
    time.sleep(3)


def screen_size():
    out = sh("wm", "size").stdout
    m = re.search(r"(\d+)x(\d+)", out)
    return (int(m.group(1)), int(m.group(2))) if m else (1080, 2340)


W, H = 1080, 2340


def dump():
    for _ in range(8):
        sh("uiautomator", "dump", "/sdcard/ui.xml")
        x = adb("exec-out", "cat", "/sdcard/ui.xml").stdout
        if x.strip().startswith("<"):
            return x
        time.sleep(1)
    return ""


def nodes(x=None):
    x = dump() if x is None else x
    if not x:
        return []
    if "<hierarchy" in x:
        x = x[x.find("<hierarchy"):]
    try:
        root = ET.fromstring(x)
    except Exception as e:  # noqa: BLE001
        log("xml parse failed:", e)
        return []
    out = []
    for n in root.iter("node"):
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        out.append({
            "cls": n.get("class") or "",
            "text": (n.get("text") or "").strip(),
            "desc": (n.get("content-desc") or "").strip(),
            "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2,
            "y1": y1, "y2": y2, "clickable": n.get("clickable") == "true",
        })
    return out


def show(ns, tag):
    log("--", tag, "nodes:", [n["text"] or n["desc"] for n in ns if (n["text"] or n["desc"])][:60])


def find(ns, *labels, exact=False):
    for lab in labels:
        for n in ns:
            t, d = n["text"], n["desc"]
            if (t == lab or d == lab) if exact else (lab in t or lab in d):
                return n
    return None


def tap(n):
    sh("input", "tap", str(n["cx"]), str(n["cy"]))
    time.sleep(1.4)


def tap_text(*labels, exact=False):
    ns = nodes()
    n = find(ns, *labels, exact=exact)
    if not n:
        log("MISS tap", labels)
        show(ns, "seen")
        return False
    tap(n)
    return True


def shot(name):
    sh("screencap", "-p", "/sdcard/s.png")
    adb("pull", "/sdcard/s.png", os.path.join(SHOTS, name + ".png"))
    log("SHOT", name)


def swipe_up(times=1):
    for _ in range(times):
        sh("input", "swipe", str(W // 2), str(int(H * 0.78)), str(W // 2), str(int(H * 0.30)), "400")
        time.sleep(1.0)


AR_IME = False


def ensure_arabic_ime():
    """adb types ASCII only, so an Arabic topic never lands in a field. ADBKeyBoard takes
    the text as a broadcast instead, which is the only way to put Arabic in a field."""
    global AR_IME
    apk = "/tmp/ADBKeyboard.apk"
    if not os.path.exists(apk):
        subprocess.run(
            ["curl", "-sL", "-o", apk,
             "https://github.com/senzhk/ADBKeyBoard/raw/master/ADBKeyboard.apk"],
            capture_output=True, timeout=120)
    r = adb("install", "-r", apk)
    if r.returncode != 0 or "Success" not in (r.stdout or ""):
        log("adbkeyboard install failed:", (r.stdout or "")[-120:], (r.stderr or "")[-120:])
        return False
    sh("ime", "enable", "com.android.adbkeyboard/.AdbIME")
    sh("ime", "set", "com.android.adbkeyboard/.AdbIME")
    time.sleep(1.0)
    AR_IME = True
    return True


def arabic(text):
    sh("am", "broadcast", "-a", "ADB_INPUT_TEXT", "--es", "msg", text)
    time.sleep(1.2)


def restore_ime():
    r = adb("shell", "ime", "list", "-s")
    for name in (r.stdout or "").split():
        if "adbkeyboard" not in name.lower():
            sh("ime", "set", name)
            return


def swipe_down(times=1):
    for _ in range(times):
        sh("input", "swipe", str(W // 2), str(int(H * 0.30)), str(W // 2), str(int(H * 0.78)), "400")
        time.sleep(0.8)


def swipe_strip(forward=True):
    """The mode strip scrolls sideways; a chip at the far end has to be dragged into reach.
    Its height comes from a chip that is actually on screen, because the strip moved to the
    bottom of the chat and a fixed fraction of the screen dragged across the messages."""
    anchor = None
    for n in nodes():
        if n["text"] in ("محادثة", "Chat", "مهمة", "Task", "وكيل", "Agent", "المساعد", "Assistant"):
            anchor = n
            break
    y = int(anchor["cy"]) if anchor else int(H * 0.235)
    if forward:
        sh("input", "swipe", str(int(W * 0.85)), str(y), str(int(W * 0.15)), str(y), "400")
    else:
        sh("input", "swipe", str(int(W * 0.15)), str(y), str(int(W * 0.85)), str(y), "400")
    time.sleep(1.0)


def drawer_more():
    """The drawer starts with the topics now, so the More card sits below the fold."""
    for _ in range(5):
        if tap_text("كل الأدوات في المزيد", "All tools in More"):
            return True
        swipe_up(1)
        time.sleep(0.8)
    return False


def back():
    """Leaves the current sheet/screen without ever backing out of the app itself."""
    ns = nodes()
    hit = find(ns, "رجوع", "Back", "إخفاء", "Dismiss")
    if hit:
        tap(hit)
    else:
        sh("input", "keyevent", "4")
        time.sleep(1.4)


def launch():
    sh("am", "force-stop", PKG)
    time.sleep(1)
    sh("monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(7)


DIALOG_BUTTONS = ("Not now", "Not Now", "مش دلوقتي", "Continue", "Allow", "OK", "حسناً")


def dismiss_dialogs():
    """The notification question and any system dialog sit on top of the app."""
    for _ in range(3):
        ns = nodes()
        hit = find(ns, *DIALOG_BUTTONS)
        if not hit:
            return
        log("dialog:", hit["text"] or hit["desc"])
        tap(hit)
        time.sleep(1.2)


def ensure_app():
    """Brings the app back if a stray back press or the launcher took the screen."""
    for _ in range(3):
        ns = nodes()
        if find(ns, "☰") or find(ns, "الأقسام", "Sections"):
            return
        log("app is not in front, launching again")
        launch()
        dismiss_dialogs()
    return


def switch_lang():
    """The header button only exists on the chat screen, so the app comes to the front first."""
    for attempt in range(3):
        ensure_app()
        ns = nodes()
        hit = find(ns, "English") or find(ns, "العربية")
        if hit:
            log("switching language with", hit["text"])
            tap(hit)
            time.sleep(2.0)
            return True
        log("no language button on the header, retry", attempt + 1)
        time.sleep(1.5)
    show(nodes(), "no language button")
    return False


def edit_field(ns):
    for n in ns:
        if "EditText" in n["cls"]:
            return n
    return None


def bubble(ns):
    """The widest bit of message text in the middle of the screen."""
    best = None
    for n in ns:
        if len(n["text"]) < 8:
            continue
        if not (0.18 * H < n["cy"] < 0.80 * H):
            continue
        # The model chip and the "which model replied" line are long strings in the same
        # band, and a long press on the chip opens the picker instead of the message menu.
        if "الموديل" in n["text"] or "▾" in n["text"] or "ردّ بـ" in n["text"]:
            continue
        if best is None or len(n["text"]) > len(best["text"]):
            best = n
    return best


def long_press(n):
    sh("input", "swipe", str(n["cx"]), str(n["cy"]), str(n["cx"]), str(n["cy"]), "900")
    time.sleep(1.6)


def record(name, seconds, action):
    sh("rm", "-f", "/sdcard/v.mp4")
    p = subprocess.Popen(
        ["adb", "shell", "screenrecord", "--size", "720x1280", "--bit-rate", "3000000",
         "--time-limit", str(seconds), "/sdcard/v.mp4"])
    time.sleep(2.0)
    try:
        action()
    except Exception as e:  # noqa: BLE001
        log("video action failed", name, e)
    try:
        p.wait(timeout=seconds + 90)
    except subprocess.TimeoutExpired:
        p.kill()
    path = os.path.join(VIDS, name + ".mp4")
    adb("pull", "/sdcard/v.mp4", path)
    size = os.path.getsize(path) if os.path.exists(path) else 0
    log("VIDEO", name, size, "bytes")


def step(fn, name):
    try:
        fn()
    except Exception as e:  # noqa: BLE001
        log("STEP FAILED", name, repr(e))


def main():
    global W, H
    apk = sys.argv[1]
    os.makedirs(SHOTS, exist_ok=True)
    os.makedirs(VIDS, exist_ok=True)
    wait_boot()
    W, H = screen_size()
    log("screen", W, H)
    log("installing", apk)
    log(adb("install", "-r", "-t", apk).stdout)

    launch()
    dismiss_dialogs()
    ensure_app()
    ns = nodes()
    show(ns, "first screen")

    # vc61 follows the phone's language, and the phone here speaks English.
    # The header button names the other language, so this lands on Arabic.
    if find(ns, "العربية"):
        tap_text("العربية")
        ns = nodes()
        show(ns, "after arabic")

    # The broken banner the person photographed, if this build still shows it.
    for n in ns:
        if "Branched" in n["text"] or "تأرشفت" in n["text"]:
            log("BANNER SEEN:", n["text"][:160])

    shot("ar-01-chat")

    def sidebar():
        ensure_app()
        if tap_text("☰"):
            shot("ar-02-sections")
            swipe_up(2)
            shot("ar-03-sections-scrolled")
            ns2 = nodes()
            # A task with nothing in it is the empty screen.
            t = find(ns2, "المهام", "Tasks")
            if t:
                below = [n for n in ns2 if n["y1"] > t["y1"] and n["text"] and n["cy"] < H * 0.9]
                if below:
                    tap(below[0])
                    shot("ar-04-empty")
            back()
    step(sidebar, "sidebar")

    def topic_from_drawer():
        ensure_app()
        if not tap_text("☰"):
            log("no drawer for the topic check")
            return
        time.sleep(1.2)
        if not tap_text("المحتوى والمناهج", "Content and curriculum"):
            log("no topic row in the drawer")
            back()
            return
        time.sleep(3.0)
        shot("ar-25-topic")
        if not tap_text("اقفل", "Close"):
            log("no close button on the archive bar")
        time.sleep(1.0)
    step(topic_from_drawer, "topic from drawer")

    def court():
        ensure_app()
        ensure_arabic_ime()
        if not tap_text("\u2630"):
            log("no drawer for the court")
            return
        time.sleep(1.2)
        if not drawer_more():
            log("no More card for the court")
            back()
            return
        time.sleep(1.5)
        opened = False
        for _ in range(6):
            if tap_text("\u0627\u0644\u0645\u062d\u0643\u0645\u0629", "The court"):
                opened = True
                break
            swipe_up(1)
            time.sleep(0.8)
        if not opened:
            log("no court row in More")
            back()
            return
        time.sleep(1.5)
        shot("ar-26-court")
        e = edit_field(nodes())
        if not e:
            log("no topic field in the court")
            back()
            return
        tap(e)
        time.sleep(1.0)
        typed = False
        if AR_IME:
            arabic("\u0647\u0644 \u0627\u0644\u0645\u0630\u0627\u0643\u0631\u0629 \u0628\u0627\u0644\u0644\u064a\u0644 \u0623\u062d\u0633\u0646 \u0645\u0646 \u0627\u0644\u0635\u0628\u062d")
            f = edit_field(nodes())
            typed = bool(f and f["text"].strip())
            if not typed:
                log("the Arabic topic did not land; falling back to ASCII")
        if not typed:
            sh("input", "text", "Night%sstudy%sor%smorning%sstudy")
            time.sleep(0.8)
        sh("input", "keyevent", "111")  # drop the keyboard without leaving the screen
        time.sleep(0.8)
        if not tap_text("\u0627\u0628\u062f\u0623 \u0627\u0644\u0645\u062d\u0627\u0643\u0645\u0629", "Start the session"):
            log("no start button in the court")
        time.sleep(3)
        if find(nodes(), "\u0627\u0643\u062a\u0628 \u0627\u0644\u0645\u0648\u0636\u0648\u0639 \u0627\u0644\u0623\u0648\u0644", "Write the topic first"):
            log("court refused: the topic did not land in the field")
        # The worker answers all three roles in one call; the wait is for that round trip.
        time.sleep(42)
        shot("ar-27-court-run")
        for _ in range(4):
            swipe_up(1)
            time.sleep(0.7)
        shot("ar-28-court-judge")
        # The model chip under a role: open the list the server sent, pick one.
        if tap_text("\u0632\u064a \u0627\u0644\u0645\u0648\u062f\u064a\u0644 \u0627\u0644\u062d\u0627\u0644\u064a", "Same as now"):
            time.sleep(1.4)
            shot("ar-29-court-model")
            if tap_text("GPT-OSS 120B (Groq)"):
                time.sleep(1.2)
                shot("ar-30-court-chip")
            else:
                tap_text("\u0625\u0644\u063a\u0627\u0621", "Cancel")
        time.sleep(0.8)
        for _ in range(6):
            swipe_down(1)
        if tap_text("\u0643\u0644 \u0627\u0644\u0623\u062f\u0648\u0627\u0631 \u0628\u0646\u0641\u0633 \u0627\u0644\u0645\u0648\u062f\u064a\u0644", "All roles, one model"):
            time.sleep(1.4)
            shot("ar-31-court-all")
            tap_text("\u0625\u0644\u063a\u0627\u0621", "Cancel")
            time.sleep(0.8)
        if AR_IME:
            restore_ime()
        back()


if __name__ == "__main__":
    try:
        main()
    except Exception as e:  # noqa: BLE001
        log("PASS FAILED", repr(e))
    finally:
        LOG.close()
