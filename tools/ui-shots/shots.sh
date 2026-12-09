#!/usr/bin/env bash
# Screenshot driver for a third-party app on the emulator.
# usage: shots.sh <outdir> <package>
set -u
out=$1; pkg=$2; here=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$out"
shot() {
  adb exec-out screencap -p > "$out/$1.png" 2>/dev/null
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml "$out/$1.xml" >/dev/null 2>&1
  echo "shot $1 $(ls -l "$out/$1.png" | awk '{print $5}')"
}
tapkw() {
  local xml=$1; shift
  local xy
  xy=$(python3 "$here/pick.py" "$xml" "$@") || return 1
  echo "tap [$*] -> $xy"
  adb shell input tap $xy; sleep 3; return 0
}
echo "== package $pkg"
adb shell pm list packages | grep -i "$pkg" || echo "NOT INSTALLED"
adb shell monkey -p "$pkg" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 8
shot 01-launch
# dismiss any first-run dialog so the app's own screen is visible
tapkw "$out/01-launch.xml" "got it" "ok" "continue" "skip" "التالي" "تخطي" "موافق" "ابدأ" "start" "allow" "السماح" || true
sleep 1; shot 02-after-dismiss
# drawer / navigation
tapkw "$out/02-after-dismiss.xml" "menu" "drawer" "navigation" "hamburger" "القائمة" "الأقسام" "المزيد" "more" "المحادثات" || true
sleep 1; shot 03-drawer
# settings from wherever we are
for x in 03-drawer 02-after-dismiss; do
  if tapkw "$out/$x.xml" "settings" "إعدادات" "الضبط"; then sleep 2; shot 04-settings; break; fi
done
# one more level: appearance / theme if present
if [ -f "$out/04-settings.xml" ]; then
  tapkw "$out/04-settings.xml" "appearance" "theme" "المظهر" "الثيم" "display" || true
  sleep 2; shot 05-settings-deeper
fi
adb shell dumpsys package "$pkg" | grep -m3 -E 'versionName|firstInstallTime' || true
adb logcat -d -t 200 2>/dev/null | grep -iE "FATAL|AndroidRuntime.*$pkg" | tail -20 || true
