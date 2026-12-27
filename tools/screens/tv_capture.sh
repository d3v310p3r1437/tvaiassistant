#!/usr/bin/env bash
# Installs the debug APK on the Android TV emulator, opens every screen through the debug-only
# tvassistant://open link and saves a screenshot of each. Fails if the app crashes.
set -euo pipefail
APK="$1"
OUT="$2"
PKG=com.aistudio.tvassistant.zkwp
mkdir -p "$OUT"

adb wait-for-device
adb shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 2; done'
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb install -r -g "$APK"
adb logcat -c

open_screen() {
  # $1 file name, $2 query string (already URL-encoded)
  adb shell am start -W -a android.intent.action.VIEW -d "'tvassistant://open?$2'" "$PKG" >/dev/null
  sleep "${3:-4}"
  adb exec-out screencap -p > "$OUT/$1.png"
  echo "captured $1"
}

adb shell am start -W -n "$PKG/com.example.MainActivity" >/dev/null
sleep 6
adb exec-out screencap -p > "$OUT/01-start.png"

open_screen 02-assistant "tab=ASSISTANT&profile=ADULT"
# The remote's focus: three steps down from the top.
adb shell input keyevent KEYCODE_DPAD_DOWN; sleep 1
adb shell input keyevent KEYCODE_DPAD_DOWN; sleep 1
adb exec-out screencap -p > "$OUT/03-assistant-focus.png"
# "Дууг 30 болго" works without Firebase (on-device parser).
open_screen 04-assistant-answer "tab=ASSISTANT&prompt=%D0%94%D1%83%D1%83%D0%B3%2030%20%D0%B1%D0%BE%D0%BB%D0%B3%D0%BE" 6
open_screen 05-weather "tab=WEATHER" 8
open_screen 06-phone "tab=PHONE"
open_screen 07-quick-actions "tab=QUICK_ACTIONS"
open_screen 08-ambient "tab=AMBIENT" 8
open_screen 09-channels "tab=CHANNELS"
open_screen 10-family "tab=FAMILY"
open_screen 11-settings "tab=SETTINGS"
open_screen 12-child-assistant "tab=ASSISTANT&profile=CHILD"
open_screen 13-child-family-pin "tab=FAMILY"
open_screen 14-elder-assistant "tab=ASSISTANT&profile=ELDER"
open_screen 15-adult-back "tab=ASSISTANT&profile=ADULT" 2

# The TV's own home screen: the Цуурай banner among the apps and its row of cards.
adb shell input keyevent KEYCODE_HOME
sleep 6
adb exec-out screencap -p > "$OUT/16-tv-home.png"

adb logcat -d > "$OUT/logcat.txt" || true
if grep -q "FATAL EXCEPTION" "$OUT/logcat.txt"; then
  grep -A 30 "FATAL EXCEPTION" "$OUT/logcat.txt" | head -60
  echo "::error title=Emulator::the app crashed (see logcat.txt in the screenshots artifact)"
  exit 1
fi
echo "::notice title=Emulator::$(ls "$OUT"/*.png | wc -l) screenshots, no crash"
