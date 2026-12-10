#!/usr/bin/env bash
# Install the built APK, share into it from another app, ask it a real question from the widget's
# dialog, put the widget on the home screen, then kill the app and reboot the phone to show the
# answer is still there. Every frame lands in frames/share-widget for the repo to keep.
set -euo pipefail

PKG=com.thomas0maged.relay
TESTER=$PKG.test
APK=$(ls app/build/outputs/apk/release/app-release.apk 2>/dev/null || ls app/build/outputs/apk/release/*.apk | head -1)
TESTAPK=$(ls app/build/outputs/apk/androidTest/release/*.apk | head -1)

wait_boot() {
  adb wait-for-device
  for i in $(seq 1 180); do
    if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then return 0; fi
    sleep 2
  done
  echo "the emulator never finished booting"
  return 1
}

wait_boot
adb shell input keyevent 82 || true
adb shell settings put global hide_error_dialogs 1 || true
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true
sleep 3

echo "installing $APK"
adb install -r -t "$APK"
echo "installing $TESTAPK"
adb install -r -t "$TESTAPK"

rm -rf frames && mkdir -p frames/share-widget
adb logcat -c || true

set +e
adb shell am instrument -w -r \
  -e class "$PKG.ShareWidgetTest" \
  "$TESTER/androidx.test.runner.AndroidJUnitRunner" | tee instrumentation.txt
INSTR_STATUS=${PIPESTATUS[0]}
set -e

# Every frame the test took, plus the tree it saw.
adb pull "/sdcard/Android/data/$PKG/files/shots" frames/share-widget/ 2>/dev/null || true

echo "== the answer survives the app being killed"
adb shell am force-stop "$PKG" || true
adb shell input keyevent KEYCODE_WAKEUP || true
adb shell input keyevent 82 || true
adb shell input keyevent HOME || true
sleep 4
adb exec-out screencap -p > frames/share-widget/08-home-after-kill.png || true

echo "== and a reboot"
adb reboot || true
sleep 20
wait_boot
adb shell input keyevent 82 || true
sleep 10
adb exec-out screencap -p > frames/share-widget/09-home-after-reboot.png || true
adb shell dumpsys appwidget > frames/share-widget/appwidget.txt 2>/dev/null || true

echo "== the answer, read back out of the widget after the reboot"
set +e
adb shell am instrument -w -r \
  -e class "$PKG.AfterRebootTest" \
  "$TESTER/androidx.test.runner.AndroidJUnitRunner" | tee instrumentation-after-reboot.txt
AFTER_STATUS=${PIPESTATUS[0]}
set -e
adb pull "/sdcard/Android/data/$PKG/files/shots" frames/share-widget/ 2>/dev/null || true
if grep -q 'FAILURES!!!' instrumentation-after-reboot.txt 2>/dev/null; then
  echo "the widget did not survive the reboot; see instrumentation-after-reboot.txt"
  AFTER_STATUS=1
fi

adb logcat -d > logcat.txt || true
if grep -q 'FAILURES!!!' instrumentation.txt 2>/dev/null; then
  echo "the tests failed; the frames above show what the phone did"
  INSTR_STATUS=1
fi
[ "${AFTER_STATUS:-0}" = "0" ] || INSTR_STATUS=1
echo "instrumentation exit: $INSTR_STATUS"
ls -la frames/share-widget | head -40
exit $INSTR_STATUS

# proof run marker 2026-12-10T03:56:57Z
