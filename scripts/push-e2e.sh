#!/usr/bin/env bash
# Proves a real FCM notification reaches a device with the app closed.
# Runs INSIDE the emulator step, as one bash script: the runner hands each line of a
# `script:` block to /bin/sh separately, so a variable set on one line is gone on the next
# and a multi-line `if` breaks. One file, one shell.
set -uo pipefail

APP_ID="${1:-com.thomas0maged.relay}"
WORKER="${WORKER:-https://relay.thomas0maged.workers.dev}"
: "${BRIDGE_TOKEN:?BRIDGE_TOKEN secret is not set}"

set -x
adb install -r app.apk
adb shell pm list packages | grep "$APP_ID" || { echo "APP NOT INSTALLED" | tee -a result.txt; exit 1; }
adb logcat -c
# Launch the way the launcher would, then leave it alone so it can register.
adb shell monkey -p "$APP_ID" -c android.intent.category.LAUNCHER 1
sleep 45

echo "=== does the phone show up on the worker? ===" | tee -a result.txt
STATUS=$(curl -s "$WORKER/b/$BRIDGE_TOKEN/fcm/status")
echo "$STATUS" | tee -a result.txt
DEVICES=$(echo "$STATUS" | python3 -c 'import sys,json;print(json.load(sys.stdin).get("devices",0))' 2>/dev/null || echo 0)
echo "devices=$DEVICES" | tee -a result.txt

if [ "$DEVICES" = "0" ]; then
  echo "REGISTRATION FAILED: the app never registered a token." | tee -a result.txt
  adb logcat -d | grep -iE 'firebase|fcm|devicetoken|okhttp' | tail -100 > logcat.txt || true
  adb exec-out screencap -p > screen-app.png || true
  exit 1
fi

# The premise is a notification on a CLOSED app. Closed has to mean the process is gone while the
# app is still allowed to receive pushes: am force-stop puts the app in the stopped state and FCM
# cannot deliver to it at all, which is what made run 48151109127 look like a dead notification.
echo "=== close the app before the push ===" | tee -a result.txt
adb shell input keyevent KEYCODE_HOME || true
sleep 3
adb shell am kill "$APP_ID" || true
sleep 2
if adb shell pidof "$APP_ID" > /dev/null 2>&1; then
  echo "APP STILL RUNNING AFTER KILL" | tee -a result.txt
else
  echo "APP CLOSED (process gone, not force-stopped: a push can still reach it)" | tee -a result.txt
fi
STOPPED=$(adb shell dumpsys package "$APP_ID" | grep -c "stopped=true" || true)
echo "force_stopped_flag=$STOPPED" | tee -a result.txt

echo "=== worker sends a real push ===" | tee -a result.txt
curl -s -X POST "$WORKER/b/$BRIDGE_TOKEN/fcm/test" -H 'Content-Type: application/json' -d '{}' -o fcm-test.json
cat fcm-test.json | tee -a result.txt
python3 - <<'PY' | tee -a result.txt
import json
try:
    d = json.load(open('fcm-test.json'))
    print("fcm_ok=" + str(d.get('ok')))
    print("fcm_name=" + str(d.get('name') or d.get('message_id') or d.get('message') or d))
except Exception as e:
    print("fcm_test_unreadable: " + str(e))
PY

echo "=== is it on the device? ===" | tee -a result.txt
# Wait for a real NotificationRecord for this package. Grepping the package name alone matched the
# app's notification CHANNEL settings and reported NOTIFICATION PRESENT while the shade was empty.
PRESENT=0
for i in 1 2 3 4 5 6; do
  adb shell dumpsys notification --noredact > notif.txt 2>&1 || true
  if grep -qE "NotificationRecord\(.*pkg=$APP_ID" notif.txt; then PRESENT=1; break; fi
  sleep 5
done
grep -E "NotificationRecord\(.*pkg=$APP_ID" notif.txt | head -5 | tee -a result.txt || true
adb shell cmd statusbar expand-notifications || true
sleep 3
adb exec-out screencap -p > notif-shade.png || true
adb shell cmd statusbar collapse || true
adb logcat -d | grep -iE 'firebase|fcm|devicetoken' | tail -100 > logcat.txt || true
if [ "$PRESENT" = "1" ]; then
  echo "NOTIFICATION PRESENT" | tee -a result.txt
else
  echo "NOTIFICATION NOT FOUND ON THE DEVICE" | tee -a result.txt
fi

# A notification that cannot be tapped is a dead end: the tap has to land on the chat.
echo "=== tap the notification ===" | tee -a result.txt
adb shell cmd statusbar expand-notifications || true
sleep 3
# The shade tree is only usable once it has settled: dump, look, and if the row is not there
# yet, scroll the list and look again. A blind tap on a guessed pixel is how the last run
# "tapped" a quick-settings tile and reported that the chat did not open.
TAP=""
for attempt in 1 2; do
  adb shell uiautomator dump /sdcard/shade.xml > /dev/null 2>&1 || true
  adb shell cat /sdcard/shade.xml > shade.xml 2>/dev/null || true
  TAP=$(python3 scripts/find_notification_tap.py shade.xml "$APP_ID")
  if [ -n "${TAP:-}" ]; then
    echo "notification row found in the tree on attempt $attempt" | tee -a result.txt
    break
  fi
  sleep 2
done
adb exec-out screencap -p > shade-for-tap.png || true
if [ -z "${TAP:-}" ]; then
  # The shade tree has come back without the notification rows twice while the frame shows the
  # card. Locate it in the picture instead, and let the tap be judged by what it opens.
  SW=$(adb shell wm size | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1/p' | head -1)
  SH=$(adb shell wm size | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\2/p' | head -1)
  TAP=$(python3 scripts/find_notification_card.py shade-for-tap.png "${SW:-1080}" "${SH:-2400}" || true)
  echo "the shade tree had no row; the frame puts the card at ${TAP:-nowhere}" | tee -a result.txt
fi
if [ -z "${TAP:-}" ]; then
  echo "NO NOTIFICATION CARD IN THE TREE OR IN THE FRAME" | tee -a result.txt
  adb shell cmd statusbar collapse || true
  adb logcat -d > logcat.txt || true
  exit 1
fi
echo "tap at $TAP" | tee -a result.txt
adb shell input tap $TAP
sleep 3
# The shade can stay drawn over the app on this image; collapse it before the photograph,
# otherwise the "after" picture is the shade again and proves nothing.
adb shell cmd statusbar collapse || true
sleep 6
adb exec-out screencap -p > screen-after-tap.png || true
adb shell dumpsys activity activities > activities-after-tap.txt 2>&1 || true
if grep -qiE "mResumedActivity.*$APP_ID|topResumedActivity.*$APP_ID" activities-after-tap.txt; then
  echo "APP OPENED BY THE TAP" | tee -a result.txt
else
  echo "THE TAP DID NOT OPEN THE APP" | tee -a result.txt
fi
adb shell uiautomator dump /sdcard/after.xml > /dev/null 2>&1 || true
adb shell cat /sdcard/after.xml > after-tap.xml 2>/dev/null || true
python3 - "$APP_ID" <<'PY' | tee -a result.txt
import re
import sys

app = sys.argv[1]
try:
    xml = open('after-tap.xml', encoding='utf-8', errors='replace').read()
except Exception:
    print('no ui tree after the tap')
    raise SystemExit
packages = set(re.findall(r'package="([^"]+)"', xml))
texts = [t for t in re.findall(r'text="([^"]*)"', xml) if t.strip()]
print('app_on_screen=' + str(app in packages))
print('texts_on_screen=' + str(len(texts)))
PY
if grep -q "app_on_screen=True" result.txt && grep -qiE "mResumedActivity.*$APP_ID" activities-after-tap.txt; then
  echo "TAP OPENED THE CHAT" | tee -a result.txt
else
  echo "THE TAP DID NOT LAND ON THE CHAT" | tee -a result.txt
fi
