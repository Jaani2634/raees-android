#!/usr/bin/env bash
# Raees v0.1.6 emulator sandbox test.
# GitHub Actions runner par chalta hai (reactivecircus/android-emulator-runner).
# Har screen ka screenshot le kar emulator-shots/ mein save karta hai.
# Koi step fail ho to bhi aage barhta hai, taake baaki screenshots mil jayein.
# Sirf APK install fail ho to job fail hoti hai.
set -u

PKG=com.raees.assistant
SHOTS=emulator-shots
mkdir -p "$SHOTS"

shot() {
  # $1 = screenshot name (bina .png)
  adb exec-out screencap -p > "$SHOTS/$1.png" 2>/dev/null && echo "shot: $1.png" || echo "shot FAILED: $1"
}

dump_ui() {
  # $1 = name; UI text dump taake dialog ka text check ho sake
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 0
  adb pull /sdcard/window_dump.xml "$SHOTS/$1.xml" >/dev/null 2>&1 && echo "ui dump: $1.xml" || true
}

grant_all() {
  for p in android.permission.RECORD_AUDIO android.permission.POST_NOTIFICATIONS android.permission.CALL_PHONE android.permission.SEND_SMS android.permission.READ_SMS android.permission.READ_CONTACTS android.permission.READ_CALENDAR android.permission.CAMERA android.permission.ACCESS_FINE_LOCATION android.permission.ACCESS_COARSE_LOCATION android.permission.BLUETOOTH_CONNECT android.permission.BLUETOOTH_SCAN android.permission.READ_MEDIA_IMAGES android.permission.READ_MEDIA_AUDIO android.permission.SCHEDULE_EXACT_ALARM; do
    adb shell pm grant "$PKG" "$p" 2>/dev/null || true
  done
}

echo "== installing APK =="
adb install -r app/build/outputs/apk/debug/app-debug.apk || { echo "INSTALL FAILED"; exit 1; }
adb shell pm list packages | grep "$PKG" || { echo "PACKAGE NOT FOUND AFTER INSTALL"; exit 1; }

echo "== granting permissions =="
grant_all

echo "== 01 main HUD =="
adb shell am start -n "$PKG/.MainActivity"
sleep 10
shot 01-hud-main
dump_ui 01-hud-main

echo "== 02 launcher home =="
adb shell am start -n "$PKG/.LauncherActivity"
sleep 8
shot 02-launcher-home
dump_ui 02-launcher-home

echo "== 03 packs =="
adb shell am start -n "$PKG/.PacksActivity"
sleep 6
shot 03-packs
dump_ui 03-packs

echo "== 04 onboarding + permissions dialog (fresh state) =="
adb shell pm clear "$PKG"
adb shell am start -n "$PKG/.OnboardingActivity"
sleep 8
shot 04-onboarding-permissions
dump_ui 04-onboarding-permissions

echo "== 05 HUD after fresh state (permissions granted again) =="
grant_all
adb shell am start -n "$PKG/.MainActivity"
sleep 8
shot 05-hud-after-onboarding
dump_ui 05-hud-after-onboarding

echo "== 06 compose HUD =="
adb shell am start -n "$PKG/.ComposeHudActivity"
sleep 6
shot 06-compose-hud
dump_ui 06-compose-hud

echo "== app alive check =="
if adb shell pidof "$PKG" >/dev/null 2>&1; then echo "APP ALIVE"; else echo "APP NOT RUNNING (crashed or closed)"; fi

echo "== shots =="
ls -l "$SHOTS"
