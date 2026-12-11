#!/usr/bin/env bash
# One path through the app, on its own emulator, with the same three moments photographed as every
# other walk so ten pictures of one moment line up in a grid.
#
#   ci/walks.sh <name> "WalkTest#method [WalkTest#method ...]"
#
# The moments, identical for every walk:
#   01-start     the app after the link is handed to it: the chat, before the path is run
#   02-after-path  the app opened again after its own path
#   03-rotated   the phone turned while that state is loaded, which is where state bugs show
set -euo pipefail

NAME=${1:?walk name}
shift
METHODS=${*:?at least one test method}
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
adb shell settings put global hide_error_dialogs 1 || true
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true
sleep 3

echo "installing $APK"
adb install -r -t "$APK"
echo "installing $TESTAPK"
adb install -r -t "$TESTAPK"

rm -rf screenshots && mkdir -p screenshots
adb logcat -c || true

snap() {
  local point="$1"
  adb exec-out screencap -p > "screenshots/${NAME}-${point}.png" || true
  echo "photographed ${NAME}-${point}"
}

# Every walk starts from the same screen: the chat, with the link handed over by the runner rather
# than typed, so nothing about it is in the APK.
adb shell am instrument -w -r -e class "$PKG.LinkGateTest#aRightLinkOpensTheChat" \
  -e relayLink "${WALK_TOKEN:?WALK_TOKEN must be set in the environment}" \
  "$TESTER/androidx.test.runner.AndroidJUnitRunner" > link.txt || true
# The link test closes the app when it ends, so this snap used to photograph whatever was behind
# it: run 48768259044 came out blank at 360dp and 411dp and showed the home screen at 432dp, while
# the file name promised the chat. Open the chat again and wait for its header before the frame
# that claims to be it. The wait is bounded and the snap happens either way, so a slow start costs
# a worse picture, never a failed walk.
adb shell am start -n "$PKG/.MainActivity" > /dev/null 2>&1 || true
for i in $(seq 1 40); do
  if adb shell uiautomator dump /sdcard/walk.xml > /dev/null 2>&1 &&
     adb shell cat /sdcard/walk.xml 2>/dev/null | grep -q "☰"; then
    break
  fi
  sleep 1
done
sleep 1
snap 01-start

# A release build has HWUI profiling off, so dumpsys gfxinfo collects no frame counter at all: 22
# samples were taken in run 48798924890 and not one carried an FPS line. The property turns the
# counter on and only takes effect on a fresh process, so the app is restarted after it - after the
# 01-start frame, which is a picture of the app as the link left it.
adb shell setprop debug.hwui.profile true || true
adb shell am force-stop "$PKG" || true
adb shell am start -n "$PKG/.MainActivity" > /dev/null 2>&1 || true
for i in $(seq 1 40); do
  if adb shell uiautomator dump /sdcard/walk.xml > /dev/null 2>&1 &&
     adb shell cat /sdcard/walk.xml 2>/dev/null | grep -q "☰"; then
    break
  fi
  sleep 1
done
echo "hwui_profile=$(adb shell getprop debug.hwui.profile | tr -d '\r')"

# The offline walk has to run with the phone actually offline. It said so in a comment for months
# while the script never cut anything, so the walk was green on a phone with a working network.
# Airplane mode is set here, checked here, and checked again inside the test itself.
if [ "$NAME" = "offline" ]; then
  adb shell cmd connectivity airplane-mode enable || adb shell svc wifi disable || true
  sleep 5
  echo "airplane_mode_on=$(adb shell settings get global airplane_mode_on | tr -d '\r')"
  if adb shell ping -c 1 -W 3 1.1.1.1 > /dev/null 2>&1; then
    echo "::error::the phone still reached the network after airplane mode was set"
    exit 1
  fi
  echo "network is off: ping to 1.1.1.1 failed"
  adb shell am force-stop "$PKG" || true
fi

# The CHAT's frame rate and the maqar's ink are the two numbers this job can see. The frame counter
# here is gfxinfo for the whole app while the room walk drives it, and that walk never opens the
# maqar - its logcat holds no "gles fps=" line at all. Calling this "the room's frame rate" made it
# look like a 4.5x regression against a baseline taken with the maqar's own counter. The maqar's
# number is MaqarProbe's, and it goes out as its own notice below. Neither was recorded: the ink file was written by the
# app's own test and left inside the artifact, and nothing measured frames at all.
#
# A dump after the walk says nothing, because the app is not running by then - the first version of
# this did exactly that and found no line at all. So a sampler runs beside the walk and asks gfxinfo
# for the frame count every two seconds while the tests drive the app, and the frame rate is the rise
# between two samples over the time between them. Both numbers go out as ::notice:: lines, so they
# arrive in the log and in the annotations instead of behind a download nobody outside can make.
SAMPLER=""
if [ "$NAME" = "room" ]; then
  : > gfxinfo-samples.txt
  (
    while :; do
      fps_f=$(adb shell dumpsys gfxinfo "$PKG" 2>/dev/null | grep -m1 'Total frames rendered' | tr -dc '0-9')
      printf '%s %s\n' "$(date +%s)" "${fps_f:-0}" >> gfxinfo-samples.txt
      sleep 2
    done
  ) &
  SAMPLER=$!
fi

set +e
pausedOnce=0
for m in $METHODS; do
  # Two walks in one job read answers out of the same room, so they are serialised here rather than
  # by the matrix: the reply job sets PAUSE_BETWEEN, and the room is given that long to go quiet
  # between the two. Every other job leaves it at 0 and its methods run back to back.
  if [ -n "$PAUSE_BETWEEN" ] && [ "$PAUSE_BETWEEN" != "0" ] && [ "$pausedOnce" = "1" ]; then
    echo "pause ${PAUSE_BETWEEN}s before $m, so the room goes quiet"
    sleep "$PAUSE_BETWEEN"
  fi
  pausedOnce=1
  echo "== $m"
  # Kept per method: a class#method that no longer exists runs nothing and still prints "OK (0
  # tests)", which reads exactly like a pass. Run 48340719266 proved it: the link probe named
  # WalkTest for a method that lives in LinkGateTest, zero tests ran, and the probe called the
  # walk blind. A walk that ran no test has not looked at anything.
  one="instrumentation-${NAME}-$(echo "$m" | tr '#/' '__').txt"
  adb shell am instrument -w -r -e class "$PKG.$m" \
    -e relayLink "$WALK_TOKEN" \
    "$TESTER/androidx.test.runner.AndroidJUnitRunner" | tee -a instrumentation.txt | tee "$one"
  if ! grep -qE "OK \(1 test\)|Tests run: 1" "$one"; then
    echo "::error::NO TEST RAN: «$m» matched no test in this build - the walk looked at nothing"
    exit 1
  fi
done
set -e

if [ -n "$SAMPLER" ]; then
  kill "$SAMPLER" 2>/dev/null || true
  sleep 1
  echo "gfxinfo samples: $(wc -l < gfxinfo-samples.txt 2>/dev/null || echo 0)"
  awk 'NR==1 { pf=$2; pt=$1; next }
       { if ($2 > pf && $1 > pt) { d=$2-pf; t=$1-pt; if (t > 0) printf "::notice::FPS chat %d frames over %ds = %d/100 fps, %dms per frame\n", d, t, int(d*100/t), int(t*1000/d) } pf=$2; pt=$1 }' gfxinfo-samples.txt | tail -8 || true
  # The whole walk, not two-second windows: the number the old baseline was taken with, so the two
  # can be compared at all. The rises are summed rather than last-minus-first because a method that
  # relaunches the app (every skin test does) resets the counter, and a negative or a reset would
  # read as a slow frame instead of a new process.
  awk 'NR==1 { f=$2; t=$1; next }
       { d=$2-f; if (d>0) { tot+=d; sec+=$1-t } f=$2; t=$1 }
       END { if (sec>0 && tot>0) printf "::notice::FPS chat walk total %d frames over %ds = %d/100 fps, %dms per frame\n", tot, sec, int(tot*100/sec), int(sec*1000/tot) }' gfxinfo-samples.txt || true
fi

adb shell am force-stop "$PKG" || true
sleep 2
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1 || true
sleep 8
snap 02-after-path

adb shell settings put system accelerometer_rotation 0 || true
adb shell settings put system user_rotation 1 || true
sleep 4
snap 03-rotated
adb shell settings put system user_rotation 0 || true
sleep 2

adb logcat -d > logcat.txt || true
# The maqar's own counter, the instrument the old baseline was taken with. MaqarProbe prints
# "gles fps=<n> frames=<n> windowS=<n> lastWallMs=<n> lastCpuMs=<n>" every two seconds, so a walk
# that opens the maqar carries the number in its log. As a notice it reaches the run page, and the
# comparison with that baseline stops needing someone to download a logcat.
grep -o "gles fps=[0-9.]* frames=[0-9]* windowS=[0-9.]* lastWallMs=[0-9.]* lastCpuMs=[0-9.]*" logcat.txt 2>/dev/null | head -6 | while read -r gles; do
  echo "::notice::MAQAR $gles"
done || true
adb shell dumpsys activity activities > activities.txt || true
adb pull "/sdcard/Android/data/$PKG/files/shots/." screenshots/ || true
adb shell rm -rf "/sdcard/Android/data/$PKG/files/shots" || true
ls -l screenshots || true
if [ -f screenshots/66-maqar-ink.txt ]; then
  echo "::notice::INK $NAME $(cat screenshots/66-maqar-ink.txt)"
fi

# A test that failed or errored is a red walk, whatever the OK counts say.
# An assumption violation (-4) is the identity walk refusing to judge a room another writer is in.
# It is a skip with a named reason, not a failure, and reading it as red is how a guard nobody can
# tell apart from a defect gets ignored.
if grep -qE "INSTRUMENTATION_STATUS_CODE: -([0-2]|[5-9])|FAILURES!!!" instrumentation.txt; then
  echo "walk $NAME failed - see instrumentation.txt"
  exit 1
fi
echo "walk $NAME finished"
