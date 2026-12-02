#!/usr/bin/env python3
"""Raees Android static checks. Har check apna asal output deta hai."""
import os
import re
import sys
import xml.etree.ElementTree as ET

import yaml

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
APP = os.path.join(ROOT, "app", "src", "main")
JAVA = os.path.join(APP, "java", "com", "raees", "assistant")

passed = 0
failed = 0


def check(name, ok, detail=""):
    global passed, failed
    if ok:
        passed += 1
        print(f"PASS: {name} {detail}")
    else:
        failed += 1
        print(f"FAIL: {name} {detail}")


def read(rel):
    with open(os.path.join(ROOT, rel), encoding="utf-8") as f:
        return f.read()


def read_java(name):
    with open(os.path.join(JAVA, name), encoding="utf-8") as f:
        return f.read()


# 1. XML well-formed
xml_files = []
for dirpath, _, files in os.walk(os.path.join(APP, "res")):
    for fn in files:
        if fn.endswith(".xml"):
            xml_files.append(os.path.join(dirpath, fn))
xml_files.append(os.path.join(APP, "AndroidManifest.xml"))
bad_xml = []
for path in xml_files:
    try:
        ET.parse(path)
    except Exception as e:
        bad_xml.append(f"{os.path.basename(path)}: {e}")
check("XML well-formed", not bad_xml, f"({len(xml_files)} files, bad={bad_xml})")

# 2. Workflow YAML parse
try:
    with open(os.path.join(ROOT, ".github", "workflows", "build-apk.yml"), encoding="utf-8") as f:
        wf = yaml.safe_load(f)
    check("Workflow YAML parses", isinstance(wf, dict) and "jobs" in wf, f"jobs={list(wf.get('jobs', {}))}")
except Exception as e:
    check("Workflow YAML parses", False, str(e))

# 3. No em dash in user-facing text
em_dash_files = []
for rel in ["README-SETUP-URDU.md", "app/src/main/res/values/strings.xml"]:
    text = read(rel)
    if "\u2014" in text:
        em_dash_files.append(rel)
for name in os.listdir(JAVA):
    if name.endswith(".kt"):
        text = read_java(name)
        if "\u2014" in text:
            em_dash_files.append(name)
check("No em dash in UI strings/README/code", not em_dash_files, f"found in {em_dash_files}")

# 4. No hardcoded secrets
secret_hits = []
for dirpath, _, files in os.walk(ROOT):
    if ".git" in dirpath:
        continue
    for fn in files:
        if fn.endswith((".kt", ".kts", ".xml", ".md", ".properties")):
            path = os.path.join(dirpath, fn)
            text = open(path, encoding="utf-8", errors="ignore").read()
            for pat in [r"AIza[0-9A-Za-z_-]{10,}", r"sk-[A-Za-z0-9]{10,}", r"RAEES_TOKEN\s*="]:
                if re.search(pat, text):
                    secret_hits.append(f"{fn}: {pat}")
check("No hardcoded secrets", not secret_hits, f"hits={secret_hits}")

# 5. Gradle versions: Android 10 (29) se latest (35)
gradle = read("app/build.gradle.kts")
check("minSdk 29", "minSdk = 29" in gradle)
check("targetSdk 35", "targetSdk = 35" in gradle)
check("compileSdk 35", "compileSdk = 35" in gradle)

# 6. Reactor states and distinct animations
reactor = read_java("ReactorView.kt")
states = ["IDLE", "LISTENING", "SPEAKING", "THINKING"]
check("Reactor has 4 states", all(s in reactor for s in states), str(states))
check("Reactor setState exists", "fun setState" in reactor)
durations = re.findall(r"startRotation\((\d+)L\)", reactor)
check("Reactor distinct spin speeds", len(set(durations)) >= 3, f"durations={durations}")
check("Reactor mic ring glows when listening", "LISTENING" in reactor and "micRingPaint" in reactor)

# 7. Waveform
wave = read_java("WaveformView.kt")
check("Waveform setAmplitude", "fun setAmplitude" in wave)
check("Waveform setActive", "fun setActive" in wave)

# 8. Task narration: stages + per-task messages
narrator = read_java("TaskNarrator.kt")
check("Narrator stages", all(s in narrator for s in ["STARTED", "PROGRESS", "FINISHED", "FAILED"]))
offline = read_java("OfflineCommands.kt")
for task, words in [
    ("call narration", ["Call laga raha hun", "Dialer khol diya"]),
    ("sms narration", ["SMS tayyar kar raha hun", "SMS bhej diya"]),
    ("music narration", ["Gaana chala raha hun", "Gaana chala diya"]),
    ("search narration", ["Search kar raha hun", "Search khol diya"]),
]:
    check(task, all(w in offline for w in words), str(words))
check("SMS needs confirmation", "NeedsSmsConfirm" in offline)
check("Call uses ACTION_DIAL (user taps)", "Intent.ACTION_DIAL" in offline)
check("Music uses MediaStore content Uri (scoped storage)", "withAppendedId" in offline)
check("SMS manager via getSystemService", "getSystemService(SmsManager::class.java)" in offline)

# 9. Launcher functions
launcher = read_java("LauncherActivity.kt")
for name, needle in [
    ("drawer loads apps", "queryIntentActivities" in launcher),
    ("app search filter", "fun filter" in launcher),
    ("widgets via AppWidgetHost", "WidgetHelper" in launcher and "pickWidget" in launcher),
    ("widget restore on start", "restoreWidgets" in launcher),
    ("folders store", "FolderStore" in launcher),
    ("uninstall intent", "Intent.ACTION_DELETE" in launcher),
    ("recent apps", "loadRecent" in launcher and "recordRecent" in launcher),
    ("notification shade via accessibility", "expandNotifications" in launcher),
    ("settings shortcut", "Settings.ACTION_SETTINGS" in launcher),
    ("wallpaper tile", "ACTION_SET_WALLPAPER" in launcher),
    ("default launcher via RoleManager", "RoleManager.ROLE_HOME" in launcher),
    ("custom icons cyan glow", "IconHelper.processIcon" in launcher),
    ("edge-to-edge insets", "setDecorFitsSystemWindows" in launcher),
]:
    check("Launcher: " + name, needle)

# 10. Manifest compatibility
manifest = read("app/src/main/AndroidManifest.xml")
for name, needle in [
    ("accessibility service declared", "RaeesAccessibilityService" in manifest),
    ("READ_CONTACTS permission", "READ_CONTACTS" in manifest),
    ("SCHEDULE_EXACT_ALARM permission", "SCHEDULE_EXACT_ALARM" in manifest),
    ("POST_NOTIFICATIONS permission", "POST_NOTIFICATIONS" in manifest),
    ("FOREGROUND_SERVICE_MICROPHONE permission", "FOREGROUND_SERVICE_MICROPHONE" in manifest),
    ("foreground service type microphone", 'foregroundServiceType="microphone"' in manifest),
    ("predictive back enabled", "enableOnBackInvokedCallback" in manifest),
]:
    check("Manifest: " + name, needle)

# 11. MainActivity compatibility
main = read_java("MainActivity.kt")
check("Main: notification permission only Android 13+", "TIRAMISU" in main and "POST_NOTIFICATIONS" in main)
check("Main: edge-to-edge", "setDecorFitsSystemWindows" in main)
check("Main: back closes WebView first", "OnBackPressedCallback" in main)
check("Main: online/offline monitor", "NetworkMonitor" in main)
check("Main: token injected to WebView localStorage", "raeesToken" in main)
check("Main: SMS confirm dialog", "showSmsConfirmDialog" in main)

# 12. Voice: Vosk keyword spotting + online STT
vosk = read_java("VoskHelper.kt")
check("Vosk wake word grammar", '"raees"' in vosk and "[unk]" in vosk)
check("Vosk model not bundled, downloads", "MODEL_URL" in vosk and "downloadModel" in vosk)
check("Vosk honest Urdu note", "Urdu" in vosk)
voice_service = read_java("VoiceService.kt")
check("VoiceService foreground + wake word", "startForeground" in voice_service and "ACTION_WAKE_WORD" in voice_service)
boot = read_java("BootReceiver.kt")
check("BootReceiver handles Android 12+ FGS block", "showTapToStartNotification" in boot)

# 13. Kotlin brace balance (rough)
for name in sorted(os.listdir(JAVA)):
    if not name.endswith(".kt"):
        continue
    text = read_java(name)
    check(f"Kotlin braces balanced: {name}", text.count("{") == text.count("}"),
          f"open={text.count('{')} close={text.count('}')}")

# 14. README version table
readme = read("README-SETUP-URDU.md")
check("README has Android version table", "Android 10" in readme and "API 35" in readme)
check("README has online/offline table", "Online vs offline" in readme)
check("README has launcher functions", "App drawer" in readme and "Widgets" in readme)
check("README has state animations", "Sun raha hai" in readme)

# 15. Locked branding
branding = read_java("Branding.kt")
check("Branding is config, not hardcoded", "DEFAULT_BYLINE" in branding and "brandText(" in branding and 'BRAND_TEXT = "Raees by Junaid Nazeer"' not in branding)
main = read_java("MainActivity.kt")
launcher = read_java("LauncherActivity.kt")
check("Branding applied in MainActivity", "Branding.applyTo(binding.brandText)" in main)
check("Branding applied in LauncherActivity", "Branding.applyTo(binding.brandText)" in launcher)
check("Brand TextView in main layout", "brandText" in read("app/src/main/res/layout/activity_main.xml"))
check("Brand TextView in launcher layout", "brandText" in read("app/src/main/res/layout/activity_launcher.xml"))
check("Branding glow animation", "setShadowLayer" in branding)

# 16. Gap features: QS tile, widget, notification listener, backup, routines, proactive
check("QS tile service exists", "RaeesTileService" in read_java("RaeesTileService.kt") and "QS_TILE" in manifest)
check("Widget provider exists", "RaeesWidgetProvider" in read_java("RaeesWidgetProvider.kt"))
check("Widget info xml exists", os.path.exists(os.path.join(APP, "res", "xml", "raees_widget_info.xml")))
check("Notification listener exists", "NotificationListenerService" in read_java("RaeesNotificationListener.kt"))
check("Backup helper never exports token", "getToken" not in read_java("BackupHelper.kt"))
check("Routines: night silent + morning briefing", "NIGHT_SILENT" in read_java("RoutineScheduler.kt") and "MorningBriefingService" in read_java("RoutineScheduler.kt"))
check("Proactive scheduler 3 times", read_java("ProactiveScheduler.kt").count("schedule(context,") >= 3)
check("Haptics helper used", "HapticHelper.tap" in main and "HapticHelper.tap" in launcher)
check("Language switch exists", "LanguageHelper" in read_java("LanguageHelper.kt") and os.path.exists(os.path.join(APP, "res", "values-en", "strings.xml")))
check("Theme helper exists", "ThemeHelper" in read_java("ThemeHelper.kt"))
check("Battery receiver exists", "BATTERY_LOW" in read_java("BatteryReceiver.kt"))
check("Auto backup worker exists", "AutoBackupWorker" in read_java("AutoBackupWorker.kt"))
check("Daily summary worker exists", "DailySummaryWorker" in read_java("DailySummaryWorker.kt"))

# 17. Offline brain: LLM + lite + emotions + memory
brain = read_java("OfflineBrain.kt")
check("LLM model is Qwen2.5-1.5B Q4", "Qwen2.5-1.5B-Instruct" in brain and "q4_k_m" in brain)
check("LLM uses llama-android API", "LlamaModel" in brain and "ModelParameters" in brain)
check("LLM not bundled, downloads in-app", "downloadModel" in brain and "MODEL_URL" in brain)
check("Lite mode exists", "LiteBrain" in brain and "isLiteMode" in brain)
check("LLM honest limits in code", "Budget phone" in brain or "budget phone" in brain.lower())
emotion = read_java("EmotionEngine.kt")
check("Emotion tags present", all(e in emotion for e in ["KHUSH", "UDAAS", "EXCITED", "SERIOUS", "GUSSA"]))
check("Emotion changes TTS pitch/rate", "pitch" in emotion and "rate" in emotion)
check("Reactor emotion color", "setEmotion" in read_java("ReactorView.kt"))
db = read_java("RaeesDatabase.kt")
check("Room DB with chat/memory/idea/habit", all(e in db for e in ["ChatMessageEntity", "MemoryFactEntity", "DailyIdeaEntity", "HabitEventEntity"]))
check("Memory sync to server /api/memory", "/api/memory" in read_java("MemoryRepository.kt"))
check("Idea engine daily", "todayIdeaText" in read_java("IdeaEngine.kt"))

# 18. Autonomous behaviours
check("Safety policy: outward needs confirmation", "needsConfirmation" in read_java("SafetyPolicy.kt") and "OUTWARD" in read_java("SafetyPolicy.kt"))
check("Habit engine learns 3+ repeats", "count >= 3" in read_java("HabitEngine.kt"))
check("Habit draft does not send SMS", "Draft" in read_java("HabitEngine.kt") and "sendTextMessage" not in read_java("HabitEngine.kt"))
check("Organize suggests, executes on approval", "analyze" in read_java("OrganizeEngine.kt") and "organizePhotosByMonth" in read_java("OrganizeEngine.kt"))
check("Reminder engine: calendar + SMS", "CalendarContract" in read_java("ReminderEngine.kt") and "SMS_RECEIVED" in read_java("ReminderEngine.kt"))
check("Auto backup scheduled in MainActivity", "AutoBackupWorker" in main)
check("Daily summary scheduled in MainActivity", "DailySummaryWorker" in main)

# 19. New dependencies
app_gradle = read("app/build.gradle.kts")
check("Room dependency", "room-runtime" in app_gradle and "room-compiler" in app_gradle)
check("WorkManager dependency", "work-runtime-ktx" in app_gradle)
check("llama-android dependency", "llama-android:6.0.0" in app_gradle)
check("kapt plugin", "kapt" in app_gradle)

# 20. YouTube play + remote command
yt = read_java("YouTubePlayer.kt")
check("YouTube player file exists", yt != "")
check("YouTube app intent vnd.youtube", "vnd.youtube" in yt)
check("YouTube package correct", "com.google.android.youtube" in yt)
check("YouTube web fallback", "youtube.com/results" in yt)
remote = read_java("RemoteCommandPoller.kt")
check("Remote poller polls /api/phone/commands", "/api/phone/commands" in remote)
check("Remote poller handles 404 as no endpoint", "404" in remote and "Result.success()" in remote)
check("Remote poller executes play_youtube", "play_youtube" in remote)
check("Remote poller executes sleep_timer", "sleep_timer" in remote)
check("Remote poller acknowledges done", "/done" in remote)
check("Remote commands toggle in TokenStore", "isRemoteCommands" in read_java("TokenStore.kt"))
check("Remote poller scheduled in MainActivity", "RemoteCommandPoller.schedule" in main)
check("Remote speak receiver in MainActivity", "ACTION_REMOTE_SPEAK" in main)
check("Offline playSongByName exists", "fun playSongByName" in offline)

# 21. News briefing
news = read_java("NewsEngine.kt")
check("News engine fetches Google News RSS", "news.google.com/rss" in news)
check("News cached in Room", "newsDao" in news and "NewsCacheEntity" in db)
check("News offline says stale with date", "purani khabar" in news and "fetchedAt" in news)
check("News RSS parser only item titles", "parseRssTitles" in news and "inItem" in news)
check("News routed in OfflineCommands", "doNews" in offline and "khabar" in offline)

# 22. WiFi / Bluetooth / Playit / sleep timer
wifi = read_java("WifiHelper.kt")
check("WiFi suggestion API Android 10+", "WifiNetworkSuggestion" in wifi)
check("WiFi only saved networks note", "saved" in wifi.lower())
bt = read_java("BluetoothHelper.kt")
check("Bluetooth lists paired devices", "bondedDevices" in bt)
check("Bluetooth A2DP connect best-effort", "BluetoothA2dp" in bt and "setActiveDevice" in bt)
check("Bluetooth needs BLUETOOTH_CONNECT on 31+", "BLUETOOTH_CONNECT" in bt)
playit = read_java("PlayitHelper.kt")
check("Playit package verified", "com.playit.videoplayer" in playit)
check("Playit opens by intent", "getLaunchIntentForPackage" in playit)
check("Playit Play Store fallback", "play.google.com" in playit)
sleep = read_java("SleepTimer.kt")
check("Sleep timer default 30 minutes", "DEFAULT_MINUTES = 30" in sleep)
check("Sleep timer stops playback on fire", "stopPlayback" in sleep)
check("Sleep timer routed in OfflineCommands", "doSleepTimer" in offline)
check("stopPlayback public for workers", "fun stopPlayback" in offline)
check("Manifest has WiFi/Bluetooth permissions", all(p in read("app/src/main/AndroidManifest.xml") for p in ["ACCESS_WIFI_STATE", "CHANGE_WIFI_STATE", "BLUETOOTH_CONNECT"]))
check("Manifest queries YouTube and Playit packages", "com.google.android.youtube" in read("app/src/main/AndroidManifest.xml") and "com.playit.videoplayer" in read("app/src/main/AndroidManifest.xml"))

# 23. Multi-step logic / if-then
plan = read_java("TaskPlan.kt")
check("TaskPlan parses pehle/phir", "pehle" in plan and "phir" in plan)
check("TaskPlan parses agar/to", "agar" in plan and " to " in plan)
check("TaskPlan evaluates battery condition", "batteryPercent" in plan and "< 20" in plan)
check("TaskPlan evaluates time condition", "Calendar" in plan and "subah" in plan)
check("TaskPlan evaluates wifi/online condition", "isWifiEnabled" in plan and "isOnline" in plan)
check("TaskPlan narrates each step", "Step ${index + 1}" in plan)
check("TaskPlan stops when condition false", "Shart poori nahi hui" in plan)
check("TaskPlan routed in OfflineCommands", "doPlan" in offline and "TaskPlan.isMultiStep" in offline)

# 24. README covers the new capabilities
readme = read("README-SETUP-URDU.md")
check("README: YouTube + remote command section", "YouTube" in readme and "remote" in readme.lower())
check("README: remote endpoint honest note", "endpoint" in readme.lower() and "404" in readme)
check("README: news briefing section", "Khabrein" in readme or "khabrein" in readme)
check("README: WiFi/Bluetooth/Playit/sleep timer", "Playit" in readme and "Sleep timer" in readme)
check("README: logic / multi-step section", "pehle" in readme and "agar" in readme)
check("README: Playit timer honesty", "Playit" in readme and "timer" in readme.lower())

# 25. Languages: online 100+ and offline 4 languages
langs = read_java("VoiceLanguages.kt")
check("Online languages include Urdu/English/Punjabi/Hindi/Arabic", all(t in langs for t in ['"ur"', '"en"', '"pa"', '"hi"', '"ar"']))
check("Online languages include Saraiki", '"skr"' in langs)
check("Saraiki online falls back to Urdu STT/TTS", '"skr", "Saraiki", "ur-PK", "ur-PK"' in langs)
check("Offline English model verified", "vosk-model-small-en-us-0.15" in langs)
check("Offline Urdu entry exists with fallback flag", '"ur"' in langs and "fallback = true" in langs)
check("Offline Punjabi entry exists with fallback flag", '"pa"' in langs and "Farsi model fallback" in langs)
check("Offline Saraiki entry exists with Urdu fallback", '"skr"' in langs and "Saraiki ka apna model" in langs)
check("Offline fallback note is honest", "Vosk model nahi milta" in langs)
check("MainActivity uses chosen STT locale", "getOnlineLanguage" in main and "sttLocale" in main)
check("MainActivity TTS uses chosen language", "ttsLocaleTag" in main)
check("Offline switch deletes only different model dirs", "m.zipName != target.zipName" in read_java("VoskHelper.kt"))
check("Urdu script keywords in OfflineCommands", "گانا" in offline and "کال" in offline and "کھولو" in offline)
check("Biometric dependency in gradle", "biometric:1.1.0" in app_gradle)

# 26. Biometric + PIN confirmation
bio = read_java("BiometricAuth.kt")
check("BiometricAuth uses BiometricPrompt", "BiometricPrompt" in bio)
check("BiometricAuth checks BIOMETRIC_STRONG", "BIOMETRIC_STRONG" in bio)
check("BiometricAuth has PIN fallback callback", "onFallbackPin" in bio)
check("BiometricAuth reports no-hardware status", "BIOMETRIC_ERROR_NO_HARDWARE" in bio)
sec = read_java("SecurityManager.kt")
check("Confirm method setting exists", "getConfirmMethod" in sec and "setConfirmMethod" in sec)
check("Confirm methods are biometric/pin/voice", all(m in sec for m in ["CONFIRM_BIOMETRIC", "CONFIRM_PIN", "CONFIRM_VOICE"]))
check("MainActivity confirm gate uses method", "confirmSensitiveThen" in main and "getConfirmMethod" in main)
check("MainActivity biometric path exists", "confirmBiometricThen" in main)
check("MainActivity PIN confirm path exists", "confirmPinThen" in main)
check("MainActivity confirm method chooser exists", "showConfirmMethodDialog" in main)
check("README: biometric + PIN section", "Fingerprint" in readme and "BiometricPrompt" in readme)
check("README: Saraiki honest note", "Saraiki" in readme and "100%" in readme)

# 27. Intruder detection: photo + screenshot + WhatsApp + repeat warning
intruder = read_java("IntruderEngine.kt")
check("IntruderEngine has onFailedAttempt trigger", "fun onFailedAttempt" in intruder)
check("IntruderEngine saves own WhatsApp number", "fun saveWhatsAppNumber" in intruder and "whatsapp_number" in intruder)
check("IntruderEngine sends photo via WhatsApp intent", "fun sendToWhatsApp" in intruder and "com.whatsapp" in intruder and "ACTION_SEND" in intruder)
check("IntruderEngine WhatsApp uses FileProvider Uri", "FileProvider.getUriForFile" in intruder)
check("IntruderEngine face hash + hamming", "fun faceHash" in intruder and "fun hammingDistance" in intruder)
check("IntruderEngine repeat check is honest best-effort", "REPEAT_HASH_DISTANCE" in intruder and "wahi banda lagta hai" in intruder)
check("IntruderEngine schedules 2h reminder", "REMINDER_DELAY_HOURS" in intruder and "IntruderReminderWorker" in intruder)
check("IntruderEngine photos stay on phone", "intruderDir" in intruder and "filesDir" in intruder)
cam = read_java("IntruderCamera.kt")
check("IntruderCamera uses Camera2 front camera", "LENS_FACING_FRONT" in cam and "ImageReader" in cam and "ImageFormat.JPEG" in cam)
check("IntruderCamera silent, no preview", "TEMPLATE_STILL_CAPTURE" in cam and "SurfaceView" not in cam)
check("IntruderCamera has timeout and permission check", "TIMEOUT_MS" in cam and "Manifest.permission.CAMERA" in cam)
shot = read_java("ScreenshotHelper.kt")
check("ScreenshotHelper uses MediaProjection", "MediaProjectionManager" in shot and "createVirtualDisplay" in shot)
check("ScreenshotHelper needs one-time grant", "requestPermission" in shot and "onPermissionGranted" in shot)
svc = read_java("IntruderCaptureService.kt")
check("Capture service is foreground", "startForeground" in svc)
check("Capture service saves record + notifies + schedules reminder", "saveRecord" in svc and "NotificationHelper.show" in svc and "scheduleReminder" in svc)
check("Capture service opens warning on repeat", "IntruderWarningActivity" in svc and "isRepeat" in svc)
warn = read_java("IntruderWarningActivity.kt")
check("Warning activity speaks + shows on lock screen", "TextToSpeech" in warn and "FLAG_SHOW_WHEN_LOCKED" in warn)
check("Warning activity uses intruder strings", "intruder_warning_text" in warn)
worker = read_java("IntruderReminderWorker.kt")
check("Reminder worker notifies only if unseen", "unacknowledgedCount" in worker and "NotificationHelper.show" in worker)
db = read_java("RaeesDatabase.kt")
check("Room has IntruderEntity + IntruderDao", "IntruderEntity" in db and "IntruderDao" in db)
check("Room version bumped to 4", "version = 4" in db)
check("IntruderDao has recent/unacknowledged/markSent", all(x in db for x in ["fun recent", "unacknowledgedCount", "markSent"]))
manifest = read("app/src/main/AndroidManifest.xml")
check("Manifest: capture service camera type", "IntruderCaptureService" in manifest and 'foregroundServiceType="camera"' in manifest)
check("Manifest: warning activity showWhenLocked", "IntruderWarningActivity" in manifest and 'showWhenLocked="true"' in manifest)
check("Manifest: FileProvider declared", "FileProvider" in manifest and "file_paths" in manifest)
check("Manifest: WhatsApp package query", "com.whatsapp" in manifest)
check("Manifest: foreground camera permission", "FOREGROUND_SERVICE_CAMERA" in manifest)
check("FileProvider paths xml exists", os.path.exists(os.path.join(APP, "res", "xml", "file_paths.xml")))
check("Warning layout exists", os.path.exists(os.path.join(APP, "res", "layout", "activity_intruder_warning.xml")))
main = read_java("MainActivity.kt")
check("MainActivity hooks intruder on sensitive confirm fail", main.count("IntruderEngine.onFailedAttempt") >= 3)
check("MainActivity intruder settings dialog", "showIntruderSettingsDialog" in main)
check("MainActivity intruder gallery dialog", "showIntruderGalleryDialog" in main)
check("MainActivity checks pending intruder reminder on start", "checkPendingIntruderReminder" in main)
check("MainActivity screenshot permission launcher", "screenshotPermissionLauncher" in main and "ScreenshotHelper.onPermissionGranted" in main)
admin = read_java("RaeesDeviceAdminReceiver.kt")
check("Device admin receiver triggers on password fail", "onPasswordFailed" in admin and "IntruderEngine.onFailedAttempt" in admin)
strings = read("app/src/main/res/values/strings.xml")
check("Strings have intruder warning text", "intruder_warning_text" in strings and "intruder_warning_title" in strings)
check("Strings have intruder WhatsApp hint", "intruder_whatsapp_hint" in strings)
readme = read("README-SETUP-URDU.md")
check("README: intruder detection section", "Intruder detection" in readme)
check("README: intruder photo limits honest", "Background se" in readme and "block kar deta hai" in readme)
check("README: WhatsApp intent honesty", "Direct API send mumkin nahi" in readme)
check("README: repeat match honesty", "face recognition nahi hai" in readme)
check("README: screenshot permission honesty", "MediaProjection permission" in readme)

# 28. Jetpack Compose Canvas HUD
compose_canvas = read_java("RaeesComposeCanvas.kt")
check("Compose Canvas file exists", os.path.exists(os.path.join(JAVA, "RaeesComposeCanvas.kt")))
check("Compose Canvas uses foundation Canvas", "androidx.compose.foundation.Canvas" in compose_canvas)
check("Compose Canvas frame loop", "withFrameNanos" in compose_canvas)
check("Compose Canvas draws reactor arcs", "drawArc" in compose_canvas)
check("Compose Canvas radial glow", "radialGradient" in compose_canvas)
check("Compose Canvas has reactor, particles, waveform", all(x in compose_canvas for x in ["RaeesReactorCanvas", "RaeesParticlesCanvas", "RaeesWaveformCanvas"]))
check("Compose Canvas state based styles", "HudState" in compose_canvas and "LISTENING" in compose_canvas and "SPEAKING" in compose_canvas)
compose_hud = read_java("ComposeHudActivity.kt")
check("Compose HUD activity exists", os.path.exists(os.path.join(JAVA, "ComposeHudActivity.kt")))
check("Compose HUD activity uses setContent", "setContent" in compose_hud and "ComponentActivity" in compose_hud)
check("Compose HUD branding from config", "Branding.brandText(" in compose_hud)
gradle = read("app/build.gradle.kts")
check("Gradle enables Compose", "compose = true" in gradle and "compose-bom" in gradle)
check("Gradle Compose compiler version matches Kotlin 1.9", "1.5.14" in gradle)
check("Manifest declares Compose HUD activity", "ComposeHudActivity" in manifest)
check("README: design section Compose Canvas", "Jetpack Compose Canvas" in readme and "RaeesFX" in readme)
check("README: design explains why not simple CSS", "Simple CSS kyun nahi" in readme)

print(f"\n{passed} passed, {failed} failed")
sys.exit(1 if failed else 0)
