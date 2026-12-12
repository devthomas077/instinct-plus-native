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
# set -u made an unset PAUSE_BETWEEN fatal at the first expansion, which killed all three jobs of
# run 49008665268 on line 98 before a single test ran. A value the job may or may not pass gets a
# default here, where the script owns it, instead of relying on every caller to pass it.
PAUSE_BETWEEN=${PAUSE_BETWEEN:-0}
pausedOnce=0
PKG=com.thomas0maged.relay
TESTER=$PKG.test
APK=$(ls app/build/outputs/apk/release/app-release.apk 2>/dev/null || ls app/build/outputs/apk/release/*.apk | head -1)
TESTAPK=$(ls app/build/outputs/apk/androidTest/release/*.apk | head -1)

adb wait-for-device
for i in $(seq 1 120); do
  if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then break; fi
  sleep 2
done
# The geometry a job asks for, applied here rather than in the workflow's script block: the
# emulator action runs a multi-line `script:` one line at a time, so an `if` written there arrives
# at sh as its first line alone and dies with "expecting fi" (run 49006805820, all three jobs).
if [ -n "${WM_SIZE:-}" ]; then
  adb shell wm size "$WM_SIZE"
  adb shell wm density "${WM_DPI:-400}"
  adb shell wm size
  adb shell wm density
fi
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
  -e relayThread "${WALK_THREAD:-}" \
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

set +e
pausedOnce=0
for m in $METHODS; do
  # Two walks in one job read answers out of the same room, so they are serialised here rather than
  # by the matrix: the reply job sets PAUSE_BETWEEN, and the room is given that long to go quiet
  # between the two. Every other job leaves it at 0 and its methods run back to back.
  if [ "$PAUSE_BETWEEN" != "0" ] && [ "$pausedOnce" = "1" ]; then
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
    -e relayThread "${WALK_THREAD:-}" \
    "$TESTER/androidx.test.runner.AndroidJUnitRunner" | tee -a instrumentation.txt | tee "$one"
  if ! grep -qE "OK \(1 test\)|Tests run: 1" "$one"; then
    echo "::error::NO TEST RAN: «$m» matched no test in this build - the walk looked at nothing"
    exit 1
  fi
done
set -e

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
# The evidence comes off the device before anything is counted from it. A notice block that exits
# early (a grep with no match took run 48993559043's whole walk down before the pull) then costs a
# red result instead of the red result plus the frames that explain it.
adb shell dumpsys activity activities > activities.txt || true
adb pull "/sdcard/Android/data/$PKG/files/shots/." screenshots/ || true
# The same directory from inside the app, for a device whose external storage is not mounted: the
# Nexus One job pulled nothing while its tests had taken every frame.
adb root > /dev/null 2>&1 || true
sleep 1
adb pull "/data/data/$PKG/files/shots/." screenshots/ || true
adb shell rm -rf "/sdcard/Android/data/$PKG/files/shots" || true
ls -l screenshots || true
if [ -f screenshots/66-maqar-ink.txt ]; then
  echo "::notice::INK $NAME $(cat screenshots/66-maqar-ink.txt)"
fi
# The maqar's own counter, the instrument the old baseline was taken with. MaqarProbe prints
# "gles fps=<n> frames=<n> windowS=<n> lastWallMs=<n> lastCpuMs=<n>" every two seconds, so a walk
# that opens the maqar carries the number in its log. As a notice it reaches the run page, and the
# comparison with that baseline stops needing someone to download a logcat.
grep -o "gles fps=[0-9.]* frames=[0-9]* windowS=[0-9.]* lastWallMs=[0-9.]* lastCpuMs=[0-9.]*" logcat.txt 2>/dev/null | head -6 | while read -r gles; do
  echo "::notice::MAQAR $gles"
done || true
# How many writes the duplicate guard stopped, on the run page. The guard covers a race (a tap
# before the next refresh reconciles the row), so no deterministic test can reach it: a counter
# that stays at zero across runs is the evidence that refresh() alone is enough and the guard can
# go, and one that moves is the evidence it has a real case.
dups=$(grep -c "dup blocked by=" logcat.txt 2>/dev/null || true)
echo "::notice::DUPBLOCKED ${dups:-0}"
# The mini skin's own count, on the run page: how many times the walk tapped retry and how many
# copies of its one message are on screen. Run 48989120418's frame showed the same message four
# times while the walk passed, because the walk only asked whether "not sent" was gone. copies=-1
# means the tree dump failed, which is not the same as one copy.
grep -o "MINISKIN taps=[0-9]* copies=[-0-9]*" logcat.txt 2>/dev/null | tail -1 | while read -r mini; do
  echo "::notice::$mini"
done || true
# How many send attempts the app actually made, and what its own store held for the line. A send
# whose response never comes back logs no status line, so counting successes counts the wrong
# thing; the attempt lines are written before the call. STORE says whether the copies on screen are
# copies in the store.
# The step a scroll found its text at, and what it found when it ran out. The cap is a guess until
# this number says what the page really needs on the narrowest device.
grep -o "SCROLL found=[^ ]* step=[0-9]* of=[0-9]* down=[a-z]*" logcat.txt 2>/dev/null | tail -1 | while read -r sc; do
  echo "::notice::$sc"
done || true
grep -o "SCROLL notfound=[^ ]* steps=[0-9]* down=[a-z]* there=[a-z]*" logcat.txt 2>/dev/null | tail -1 | while read -r sc; do
  echo "::notice::$sc"
done || true
# The distance between the pixel at the edge of the modes row and the page colour behind it. Zero
# is a fade that reached the edge; a chip's own colour is a row that was cut.
grep -o "EDGE d=[0-9]* edge=[0-9a-f]* page=[0-9a-f]*" logcat.txt 2>/dev/null | tail -1 | while read -r ed; do
  echo "::notice::$ed"
done || true
# The walks that check the app refuses a bad token call the same endpoints and get the same 401 on
# purpose. Counted apart so nobody reads a deliberate refusal as a failure.
# It counts refused requests, not sends: the walks that check the app refuses a bad token get a 401
# on purpose, and the number here is how many of those there were. The old name said "send", which
# is a different number, so anyone reading the page could not tell what it measured.
refused=$(grep -cE "http 401 url=.*api/(send|reply_status|messages|read)" logcat.txt 2>/dev/null || true)
echo "::notice::REFUSED-ON-PURPOSE requests401=${refused:-0}"
# How many local rows were reconciled by their words rather than by an id. It is the measure of how
# often the server gave the phone nothing to match on, so it belongs on the run page.
# `|| true` on the substitution: a grep that finds nothing exits 1, and under `set -e` that ends
# the script - the same way the MINISKIN line did, and it took three green tests down with it.
words=$(grep -o "reconciled by words=[0-9]*" logcat.txt 2>/dev/null | tail -1 | sed 's/.*=//' || true)
echo "::notice::RECONCILED words=${words:-0}"
# Three numbers, not one: a send the user asked for and a send the queue retried on its own are
# different defects, and the run page carries this script's output rather than logcat, so the split
# has to be printed here or it cannot be measured from the page at all.
sends=$(grep -c "send attempt id=" logcat.txt 2>/dev/null || true)
viai=$(grep -c "send attempt .* via=instinct" logcat.txt 2>/dev/null || true)
viaf=$(grep -c "send attempt .* via=flush" logcat.txt 2>/dev/null || true)
echo "::notice::SENDS total=${sends:-0} instinct=${viai:-0} flush=${viaf:-0}"
grep -o "STORE copies=[0-9]* rows=[^ ]*" logcat.txt 2>/dev/null | tail -1 | while read -r st; do
  echo "::notice::$st"
done || true
# The box count and the driver's own name, on the run page next to the fps. A box count that only
# exists inside a downloaded artifact is a number one person can read and everyone else has to
# trust; the renderer string is the difference between "the emulator is swiftshader" as a setting
# and as a measurement.
grep -o "gles attached [0-9]*x[0-9]* boxes=[0-9]* opaque=[0-9]* clear=[0-9]*" logcat.txt 2>/dev/null | tail -1 | while read -r boxes; do
  echo "::notice::MAQAR_BOXES $boxes"
done || true
grep -o "gles renderer=.* version=.*" logcat.txt 2>/dev/null | tail -1 | while read -r gl; do
  echo "::notice::MAQAR_GL $gl"
done || true
# How long the sidebar took to stop saying «بيجيب…», in seconds, or -1.0 when a section never
# loaded. A section that never loads looks exactly like a slow one in a frame; this number is the
# difference, and it belongs on the run page rather than in a downloaded log.
grep -o "SIDEBAR sections loaded in [-0-9.]*s" logcat.txt 2>/dev/null | tail -1 | while read -r side; do
  echo "::notice::SIDEBAR $side"
done || true

# A test that failed or errored is a red walk, whatever the OK counts say.
# An assumption violation (-4) is the identity walk refusing to judge a room another writer is in.
# It is a skip with a named reason, not a failure, and reading it as red is how a guard nobody can
# tell apart from a defect gets ignored.
if grep -qE "INSTRUMENTATION_STATUS_CODE: -([0-2]|[5-9])|FAILURES!!!" instrumentation.txt; then
  echo "walk $NAME failed - see instrumentation.txt"
  # The sentence that says what broke, in the job's own log: a red job whose reason only exists in
  # a downloaded file is a job nobody can read (run 49013881587's tonight-skins).
  grep -m 3 -E "AssertionError|INSTRUMENTATION_STATUS: stack=" instrumentation.txt || true
  exit 1
fi
echo "walk $NAME finished"
