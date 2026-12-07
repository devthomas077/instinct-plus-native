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

sleep 20
echo "=== is it on the device? ===" | tee -a result.txt
adb shell dumpsys notification --noredact > notif.txt 2>&1 || true
grep -iE "instinct|relay" notif.txt | head -40 | tee -a result.txt || true
adb shell cmd statusbar expand-notifications || true
sleep 3
adb exec-out screencap -p > notif-shade.png || true
adb shell cmd statusbar collapse || true
adb logcat -d | grep -iE 'firebase|fcm|devicetoken' | tail -100 > logcat.txt || true
if grep -qi "$APP_ID" notif.txt; then
  echo "NOTIFICATION PRESENT" | tee -a result.txt
else
  echo "NOTIFICATION NOT FOUND IN SHADE" | tee -a result.txt
fi
