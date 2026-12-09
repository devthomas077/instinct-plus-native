#!/usr/bin/env bash
# Walk a third-party app to its own screens and photograph them.
# usage: shots.sh <outdir> <package>
set -u
out=$1; pkg=$2; here=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$out"

# Phone-shaped screen so the frames compare with ours (411 x 891 dp).
adb shell wm size 720x1560 >/dev/null 2>&1
adb shell wm density 280 >/dev/null 2>&1
adb shell settings put global window_animation_scale 0 >/dev/null 2>&1
adb shell settings put global transition_animation_scale 0 >/dev/null 2>&1
adb shell settings put global animator_duration_scale 0 >/dev/null 2>&1
sleep 2

dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$out/$1.xml" >/dev/null 2>&1; }
shot() { adb exec-out screencap -p > "$out/$1.png" 2>/dev/null; dump "$1"; echo "shot $1"; }
tapkw() {
  local xml=$1; shift
  local xy; xy=$(python3 "$here/pick.py" "$xml" "$@") || return 1
  echo "tap [$*] -> $xy"; adb shell input tap $xy; sleep 3; return 0
}
taparrow() {
  local xy; xy=$(python3 "$here/arrow.py" "$1") || return 1
  echo "tap arrow -> $xy"; adb shell input tap $xy; sleep 3; return 0
}
ischat() { grep -qE 'class="android.widget.EditText"' "$1" 2>/dev/null; }
focus() { adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus | sed 's/.*u0 //;s/}.*//'; }
# A signup link can throw the app into a browser; come back to the app.
away() {
  case "$(focus)" in
    *"$pkg"*) return 1 ;;
    *hrome*|*rowser*|*android*) adb shell input keyevent 4; sleep 2; adb shell input keyevent 4; sleep 2; return 0 ;;
    *) return 1 ;;
  esac
}

echo "== package $pkg"
adb shell pm list packages | grep -i "$pkg" || echo "NOT INSTALLED"
adb shell monkey -p "$pkg" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 9
adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus || true

i=0
while [ $i -lt 14 ]; do
  i=$((i+1))
  shot "step$i"
  if ischat "$out/step$i.xml"; then echo "reached a chat screen at step$i"; break; fi
  away
  tapkw "$out/step$i.xml" "skip" "not now" "maybe later" "later" "start setup" "get started" "start" "continue" "next" "done" "got it" "ok" "allow" "agree" "accept" "i understand" "close" "dismiss" "تخطي" "التالي" "متابعة" "ابدأ" "موافق" "سماح" && continue
  taparrow "$out/step$i.xml" && continue
  away && continue
  echo "nothing to advance at step$i"; break
done

last="step$i"
tapkw "$out/$last.xml" "open navigation" "navigation menu" "menu" "drawer" "hamburger" "open menu" "القائمة" "الأقسام" && { shot 20-drawer; last=20-drawer; }
tapkw "$out/$last.xml" "settings" "إعدادات" "preferences" && { shot 21-settings; last=21-settings; }
tapkw "$out/$last.xml" "appearance" "theme" "display" "المظهر" "الثيم" && shot 22-appearance
tapkw "$out/$last.xml" "back" "رجوع" || true

adb shell dumpsys package "$pkg" 2>/dev/null | grep -m2 -E 'versionName|firstInstallTime' || true
adb logcat -d -t 300 2>/dev/null | grep -iE "FATAL EXCEPTION|AndroidRuntime" | tail -10 || true
