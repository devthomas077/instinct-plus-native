#!/usr/bin/env bash
# The smallest thing that can fail: boot, install, open the app, photograph it, leave.
#
# Four runs tonight died in the harness, not in the app, and every one of them was found after a
# full build and a full matrix. This is the target that has to be green before anything is measured
# again: no methods beyond the one that opens the app on the look it ships with, no notices, no
# counters, no optional environment a caller can forget.
set -euo pipefail

NAME=${1:?a name for the frames}
PKG=com.thomas0maged.relay
RUNNER=com.thomas0maged.relay.test/androidx.test.runner.AndroidJUnitRunner

APK=$(ls app/build/outputs/apk/release/*.apk | head -1)
TESTAPK=$(ls app/build/outputs/apk/androidTest/release/*.apk | head -1)

rm -rf screenshots && mkdir -p screenshots
adb wait-for-device
for i in $(seq 1 120); do
  if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then break; fi
  sleep 2
done
adb shell input keyevent 82 || true
adb shell settings put global hide_error_dialogs 1 || true
sleep 2

echo "installing $APK"
adb install -r -t "$APK"
echo "installing $TESTAPK"
adb install -r -t "$TESTAPK"

adb logcat -c || true
adb shell am start -n "$PKG/.MainActivity" || true
sleep 8
adb exec-out screencap -p > "screenshots/${NAME}-01-start.png" || true

# The one method: it clears the stored skin and asserts the app opens on Muse, and it photographs
# what it found. The link comes from the secret the same way the walks get it.
set +e
adb shell am instrument -w -e class com.thomas0maged.relay.WalkTest#aFreshInstallOpensOnTheMuseLook \
  -e relayLink "${WALK_TOKEN:-}" "$RUNNER" > instrumentation.txt 2>&1
code=$?
set -e
sleep 2
adb exec-out screencap -p > "screenshots/${NAME}-02-chat.png" || true
adb exec-out screencap -p > "screenshots/${NAME}-03-after.png" || true

adb pull "/sdcard/Android/data/$PKG/files/shots/." screenshots/ || true
adb root > /dev/null 2>&1 || true
sleep 1
adb pull "/data/data/$PKG/files/shots/." screenshots/ || true
ls -l screenshots || true
grep -E "OK \(1 test\)|FAILURES|AssertionError" instrumentation.txt || true
exit $code
