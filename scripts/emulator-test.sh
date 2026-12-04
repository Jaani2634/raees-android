#!/usr/bin/env bash
# Raees v0.1.6 emulator sandbox test — v2.
# GitHub Actions runner par chalta hai (reactivecircus/android-emulator-runner).
# Har screen ka screenshot le kar emulator-shots/ mein save karta hai.
# Koi step fail ho to bhi aage barhta hai, taake baaki screenshots mil jayein.
# Sirf APK install fail ho to job fail hoti hai.
#
# v2.10 changes (round 6 — home-app prefs cache + sahi din):
# - skip_onboarding: likhne ke baad dobara force-stop (Pixel Launcher
#   disable ke baad Raees home app hai; system use foran dobara start
#   karta hai aur wo purani prefs cache kar leta hai).
# - Step 10: clock Dec 4 14:01 par (alarm Dec 4 13:00 UTC ka hai).
# v2.9 changes (round 5 — ANR loop ka hal + alarm window ka hal):
# - Install ke baad Pixel Launcher disable (pm disable-user) — run #12
#   mein "Wait" dabane ke chand second baad ANR wapas aa jata tha, is
#   liye tap_id ke dump mein sirf ANR tree aata tha aur har button
#   NOT FOUND hota tha. Home humein chahiye hi nahi.
# - Step 10: clock 14:01 par (13:00 alarm ki +1h window se guzar jaye,
#   overdue alarm foran fire hoga); alarm ki poori entry clock set se
#   PEHLE dikhao.
# - Main HUD tak pohanchne ke liye onboarding prefs se skip ki jati hai
#   (debug APK, run-as se raees_settings_v7.xml mein onboarded=true).
# - PacksActivity / ComposeHudActivity android:exported=false hain, is liye
#   `am start` se nahi khulti — Packs HUD ke "Download offline model"
#   button ko tap kar ke kholi jati hai.
# - Permissions dialog fresh state mein btnPermissions tap kar ke khola jata hai.
# - ComposeHudActivity ka app mein koi entry point nahi hai (dead code),
#   is liye us ka koi alag screenshot nahi — 06 usi ko record karta hai.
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

tap_id() {
  # $1 = view id suffix, e.g. btnDownloadModel — dump se center nikaal kar tap karo
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 1
  coords=$(python3 - "$1" <<'PYEOF'
import sys, re, xml.etree.ElementTree as ET
want = sys.argv[1]
try:
    tree = ET.parse('/tmp/dump.xml')
except Exception:
    sys.exit(1)
for node in tree.iter('node'):
    rid = node.get('resource-id', '')
    if rid.endswith('id/' + want):
        b = node.get('bounds', '')
        m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', b)
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2)
            sys.exit(0)
sys.exit(1)
PYEOF
)
  if [ -z "$coords" ]; then echo "tap_id: $1 NOT FOUND"; return 1; fi
  echo "tap $1 at $coords"
  adb shell input tap $coords
}

tap_text() {
  # $1 = exact node text, e.g. Wait — dump se center nikaal kar tap karo
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 1
  coords=$(python3 - "$1" <<'PYEOF'
import sys, re, xml.etree.ElementTree as ET
want = sys.argv[1]
try:
    tree = ET.parse('/tmp/dump.xml')
except Exception:
    sys.exit(1)
for node in tree.iter('node'):
    if node.get('text', '') == want:
        b = node.get('bounds', '')
        m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', b)
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2)
            sys.exit(0)
sys.exit(1)
PYEOF
)
  if [ -z "$coords" ]; then echo "tap_text: $1 NOT FOUND"; return 1; fi
  echo "tap text '$1' at $coords"
  adb shell input tap $coords
}

dismiss_anr() {
  # Emulator ka Pixel Launcher kabhi kabhi hang ho jata hai aur us ka
  # "isn't responding" dialog screen par aa kar har tap aur dump block
  # karta hai (run #7: tamam dumps mein sirf ye dialog tha). Raees ka
  # ANR nahi hai — Pixel Launcher emulator ka apna system app hai.
  # v2 (run #11): "Wait" ek dafa dabane se dialog wapas aa jata tha,
  # is liye 3 dafa retry karo; doosri dafa bhi mile to "Close app" dabao
  # (hung launcher mar jata hai, system use dobara start karta hai).
  local i
  for i in 1 2 3; do
    adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 0
    adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 0
    if ! grep -q "isn't responding" /tmp/dump.xml 2>/dev/null; then
      [ "$i" -gt 1 ] && echo "ANR cleared"
      return 0
    fi
    if [ "$i" -eq 2 ]; then
      echo "ANR dialog found again, tapping Close app"
      tap_text "Close app" || true
      sleep 5
    else
      echo "ANR dialog found, tapping Wait"
      tap_text "Wait" || true
      sleep 3
    fi
  done
  echo "WARN: ANR still present after 3 tries"
}

grant_all() {
  for p in android.permission.RECORD_AUDIO android.permission.POST_NOTIFICATIONS android.permission.CALL_PHONE android.permission.SEND_SMS android.permission.READ_SMS android.permission.READ_CONTACTS android.permission.READ_CALENDAR android.permission.CAMERA android.permission.ACCESS_FINE_LOCATION android.permission.ACCESS_COARSE_LOCATION android.permission.BLUETOOTH_CONNECT android.permission.BLUETOOTH_SCAN android.permission.READ_MEDIA_IMAGES android.permission.READ_MEDIA_AUDIO android.permission.SCHEDULE_EXACT_ALARM; do
    adb shell pm grant "$PKG" "$p" 2>/dev/null || true
  done
}

skip_onboarding() {
  # Debug APK hai, is liye run-as se prefs likh sakte hain.
  # NOTE (run #5): base64 bhi fail hua — wajah quoting hai, base64 nahi.
  # `adb shell` arguments ko space se jor kar device shell ko bhejta hai,
  # is liye local single quotes khatam ho jate hain aur device shell `|`
  # ko pipe samajh leta hai (run-as ki bajaye shell user se likhne ki
  # koshish hoti hai -> Permission denied). FIX: poora remote command
  # double quotes mein EIK argument bana kar bhejo, taake single quotes
  # device tak sahi pohanchain.
  adb shell am force-stop "$PKG" >/dev/null 2>&1 || true
  sleep 2
  adb shell run-as "$PKG" mkdir -p /data/data/com.raees.assistant/shared_prefs 2>/dev/null || echo "WARN: mkdir shared_prefs failed"
  adb shell "run-as $PKG sh -c 'echo PD94bWwgdmVyc2lvbj0iMS4wIiBlbmNvZGluZz0idXRmLTgiIHN0YW5kYWxvbmU9InllcyIgPz4KPG1hcD4KPGJvb2xlYW4gbmFtZT0ib25ib2FyZGVkIiB2YWx1ZT0idHJ1ZSIgLz4KPHN0cmluZyBuYW1lPSJzcGVlY2hfbGFuZyI+dXI8L3N0cmluZz4KPHN0cmluZyBuYW1lPSJ2b2ljZV9nZW5kZXIiPmF1dG88L3N0cmluZz4KPC9tYXA+Cg== | base64 -d > /data/data/com.raees.assistant/shared_prefs/raees_settings_v7.xml'" 2>/dev/null && echo "onboarding skipped via prefs" || echo "WARN: prefs write failed, onboarding dikhega"
  # v2.10: likhne ke BAAD dobara force-stop. Pixel Launcher disable ke
  # baad Raees hi home app hai, is liye system force-stop ke foran baad
  # LauncherActivity dobara start kar deta hai — wo process purani prefs
  # (onboarded=false) cache kar leta hai aur `am start` usi ko milta hai.
  # Dobara force-stop + 2s wait se home dobara NAYI file se start hota hai.
  adb shell am force-stop "$PKG" >/dev/null 2>&1 || true
  sleep 2
  adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_settings_v7.xml 2>/dev/null || echo "WARN: prefs readback failed"
}

echo "== installing APK =="
adb install -r app/build/outputs/apk/debug/app-debug.apk || { echo "INSTALL FAILED"; exit 1; }
adb shell pm list packages | grep "$PKG" || { echo "PACKAGE NOT FOUND AFTER INSTALL"; exit 1; }

echo "== disabling Pixel Launcher (ANR loop) =="
# Run #12: Pixel Launcher musalsal hang ho raha tha — "Wait" dabane ke
# chand second baad ANR dialog wapas aa jata tha, is liye tap_id ke
# dump mein sirf ANR tree aata tha aur har button NOT FOUND hota tha.
# Launcher ko disable kar do (home humein chahiye hi nahi — har screen
# `am start` se khulti hai); dismiss_anr safety net rehta hai.
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher 2>&1 || echo "WARN: launcher disable failed, force-stop se kaam chalega"
adb shell am force-stop com.google.android.apps.nexuslauncher >/dev/null 2>&1 || true
sleep 3

echo "== granting permissions =="
grant_all
dismiss_anr

echo "== 01 main HUD (onboarding skipped) =="
skip_onboarding
adb shell am start -n "$PKG/.MainActivity"
sleep 15
dismiss_anr
shot 01-hud-main
dump_ui 01-hud-main

# NOTE (run #6): LauncherActivity dikhane ke baad `am start MainActivity`
# intent deliver karta hai lekin MainActivity aage nahi aati — is liye
# Packs PEHLE karo, jab MainActivity step 01 se pehle se aage hai.
echo "== 03 packs via HUD button (before launcher) =="
dismiss_anr
tap_id btnDownloadModel || echo "btnDownloadModel tap failed"
sleep 6
dismiss_anr
shot 03-packs
dump_ui 03-packs

echo "== 02 launcher home =="
adb shell am start -n "$PKG/.LauncherActivity"
sleep 8
dismiss_anr
shot 02-launcher-home
dump_ui 02-launcher-home

echo "== 04 onboarding permissions dialog (fresh state) =="
adb shell pm clear "$PKG"
adb shell am start -n "$PKG/.MainActivity"
sleep 12
dismiss_anr
# Agar onboarding screen nahi aayi (run #6 mein kaala screen + launcher
# wapas aaya tha), to MainActivity dobara launch karo.
adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1
adb pull /sdcard/window_dump.xml /tmp/dump04.xml >/dev/null 2>&1
if ! grep -q "btnPermissions" /tmp/dump04.xml 2>/dev/null; then
  echo "onboarding not showing, relaunching MainActivity"
  adb shell am start -n "$PKG/.MainActivity"
  sleep 8
  dismiss_anr
fi
for attempt in 1 2 3; do
  dismiss_anr
  adb shell input swipe 540 1800 540 600 300
  sleep 3
  if tap_id btnPermissions; then break; fi
  echo "btnPermissions tap attempt $attempt failed, retrying"
done
sleep 4
dismiss_anr
shot 04-onboarding-permissions
dump_ui 04-onboarding-permissions
# Agar dialog phir bhi nahi khula, to crash ka saboot logcat se lo.
adb logcat -d 2>/dev/null | grep -i "FATAL\|AndroidRuntime" | tail -n 20 || true

echo "== 05 HUD after fresh state (onboarding skipped again) =="
grant_all
skip_onboarding
adb shell am start -n "$PKG/.MainActivity"
sleep 8
dismiss_anr
shot 05-hud-after-onboarding
dump_ui 05-hud-after-onboarding

echo "== 06 compose HUD =="
echo "ComposeHudActivity has no UI entry point in the app (dead code) — no separate screen; HUD shot kept as record"
dismiss_anr
shot 06-compose-hud-unreachable
dump_ui 06-compose-hud-unreachable

echo "== 07 settings dialog =="
dismiss_anr
tap_id btnSettings || echo "btnSettings tap failed"
sleep 4
dismiss_anr
shot 07-settings
dump_ui 07-settings
adb shell input keyevent 4
sleep 2

echo "== 08 notification shade (always-listen foreground service) =="
dismiss_anr
tap_id switchAlwaysListen || echo "switchAlwaysListen tap failed"
sleep 5
dismiss_anr
adb shell input swipe 540 0 540 1400 300
sleep 3
shot 08-notification-shade
adb shell dumpsys notification 2>/dev/null | grep -i -A3 "raees" | head -n 20 || true
adb shell input keyevent 4
sleep 2

echo "== 09 offline mode (network off, cold start) =="
# Run #9 mein airplane mode se network band hi nahi hua tha (WiFi icon
# on raha) aur activity pehle se chal rahi thi. Is dafa svc se WiFi/data
# seedha band karo aur app ko cold start do, taake health check
# network ke baghair chale.
adb shell svc wifi disable >/dev/null 2>&1
adb shell svc data disable >/dev/null 2>&1
adb shell am force-stop "$PKG" >/dev/null 2>&1 || true
sleep 3
adb shell am start -n "$PKG/.MainActivity"
sleep 15
dismiss_anr
shot 09-offline-mode
dump_ui 09-offline-mode
adb shell svc wifi enable >/dev/null 2>&1
adb shell svc data enable >/dev/null 2>&1
sleep 3

echo "== 10 scheduled notification (clock to Dec 4 14:01) =="
# 13:00 wali ProactiveScheduler notification mic ke baghair bhi post
# hoti hai — is se scheduler + icon dono check hote hain. Emulator ki
# tareekh Dec 3 hai.
# v2.9: run #12 ke dumpsys se pata chala ke PROACTIVE alarm scheduled
# HAI, lekin us ki window +1h hai (inexact alarm) — is liye 90s/180s
# wait se notification nahi aayi. Clock seedha 14:01 par set karo
# (window 13:00-14:00 se guzar jaye, alarm overdue ho kar foran fire
# hoga), phir 60s wait, shade + dumpsys. Alarm ki poori entry bhi dikhao.
adb root >/dev/null 2>&1 || true
adb wait-for-device
adb shell settings put global auto_time 0 >/dev/null 2>&1
adb shell settings put global auto_timezone 0 >/dev/null 2>&1
adb shell dumpsys alarm 2>/dev/null | grep -A6 "PROACTIVE" | head -n 12 || echo "WARN: no PROACTIVE alarm in dumpsys"
adb shell date 120414012026.00 >/dev/null 2>&1 && echo "clock set to Dec 4 14:01" || echo "WARN: clock set failed"
sleep 60
dismiss_anr
adb shell input swipe 540 0 540 1400 300
sleep 3
shot 10-scheduled-notification
adb shell dumpsys notification 2>/dev/null | grep -i -A2 "raees" | head -n 20 || true
adb shell input keyevent 4
sleep 2

echo "== 11 launcher settings dialog (v0.1.7) =="
# Launcher settings: icon pack, theme, font, grid, hide, badges, wallpaper.
adb shell am start -n "$PKG/.LauncherActivity"
sleep 6
dismiss_anr
tap_id btnLauncherSettings || echo "btnLauncherSettings tap failed"
sleep 3
dismiss_anr
shot 11-launcher-settings
dump_ui 11-launcher-settings

echo "== 12 wallpaper gallery (v0.1.7) =="
# Dialog ke andar "Wallpaper" button dabao, gallery khulegi.
tap_text "Wallpaper" || echo "Wallpaper button tap failed"
sleep 3
dismiss_anr
shot 12-wallpaper-gallery
dump_ui 12-wallpaper-gallery
adb shell input keyevent 4
sleep 2
adb shell input keyevent 4
sleep 2

echo "== app alive check =="
if adb shell pidof "$PKG" >/dev/null 2>&1; then echo "APP ALIVE"; else echo "APP NOT RUNNING (crashed or closed)"; fi

echo "== shots =="
ls -l "$SHOTS"
