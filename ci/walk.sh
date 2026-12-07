#!/usr/bin/env bash
# Install the built APK on the emulator, open every screen, keep a picture of each.
set -euo pipefail

PKG=com.thomas0maged.relay
TESTER=$PKG.test
APK=$(ls app/build/outputs/apk/release/app-release.apk 2>/dev/null || ls app/build/outputs/apk/release/*.apk | head -1)
TESTAPK=$(ls app/build/outputs/apk/androidTest/release/*.apk | head -1)

adb wait-for-device
for i in $(seq 1 120); do
  if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then break; fi
  sleep 2
done
adb shell input keyevent 82 || true
# A loaded runner makes System UI and the launcher ANR, and their dialog covers the app.
# The app is what is under test here, so the system's own error dialogs stay away.
adb shell settings put global hide_error_dialogs 1 || true
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true
sleep 3

echo "installing $APK"
adb install -r -t "$APK"
echo "installing $TESTAPK"
adb install -r -t "$TESTAPK"

rm -rf screenshots && mkdir -p screenshots

adb logcat -c || true
set +e
adb shell am instrument -w -r \
  -e class "$PKG.WalkTest" \
  "$TESTER/androidx.test.runner.AndroidJUnitRunner" | tee instrumentation.txt
set -e

# Offline phase: network off, app force-stopped, then one test that only has the phone to
# read from. It runs on its own because force-stop would kill a runner living in the app.
echo "offline phase"
adb shell svc wifi disable || true
adb shell svc data disable || true
sleep 4
adb shell am force-stop "$PKG"
sleep 2
set +e
adb shell am instrument -w -r \
  -e class "$PKG.WalkTest#offlineStillShowsTheConversation" \
  "$TESTER/androidx.test.runner.AndroidJUnitRunner" | tee -a instrumentation.txt
set -e
adb shell svc wifi enable || true
adb shell svc data enable || true
sleep 2

adb logcat -d > logcat.txt || true
adb shell dumpsys activity activities > activities.txt || true
adb shell dumpsys window windows > windows.txt || true
adb pull "/sdcard/Android/data/$PKG/files/shots/." screenshots/ || true
adb shell rm -rf "/sdcard/Android/data/$PKG/files/shots" || true
ls -l screenshots || true

ok_lines=$(grep -cE "^OK \([0-9]+ test" instrumentation.txt || true)
if [ "${ok_lines:-0}" -lt 2 ]; then
  echo "the walk failed on the emulator - see instrumentation.txt"
  exit 1
fi
