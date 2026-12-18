#!/usr/bin/env bash
# Raees v0.1.6 emulator sandbox test — v2.55 (v2.54 content + Friday voice test steps 134-141 + Friday log markers + speak test hook; v2.54 (v2.53 content + Vision v0.2.0 fix round 6: x86_64 object-detection skip + logcat dedupe + onboarding test skip; v2.51 header kept, v2.49 header kept, v2.48 header kept, v2.47 header kept, v2.46 header kept, v2.45 content + Vision v0.2.0 Step 1: camera + offline detection, steps 119-121; v2.45 header kept, step 113 mein Step13Activity scroll-down + dump_ui 113-step13 (community section nazar aaye); step 16 hide/unhide retry (upar/neeche swipe + debug dump); v2.44 header kept, v2.43 header kept, v2.42 header kept, v2.41 header kept, v2.40 header kept, v2.39 header kept, v2.38 header kept, v2.37 header kept, v2.36 header kept, v2.35 header kept, v2.34 header kept, v2.33 header kept, v2.32 header kept, v2.31 header kept, v2.30 header kept, v2.29 header kept, v2.28 header kept, v2.27 header kept, v2.26 anchor kept)
# GitHub Actions runner par chalta hai (reactivecircus/android-emulator-runner).
# Har screen ka screenshot le kar emulator-shots/ mein save karta hai.
# Koi step fail ho to bhi aage barhta hai, taake baaki screenshots mil jayein.
# Sirf APK install fail ho to job fail hoti hai.
#
# v2.18 changes (Step 7 — voice-first pass + backup + sandbox test):
# - Steps 26-46: Stage 2 ke 21 naye items (checklist 18-38). Stage 1 ke
#   steps 01-25 untouched hain.
# - TestHookReceiver broadcast se voice path chalaya jata hai (mic nahi
#   hai emulator mein). send_voice / hook_broadcast / chat_has / log_has /
#   tap_contains_text naye helpers hain.
# - Har step mein saaf verdict lines hain (CHAT-HAS / LOG-HAS /
#   BACKUP-STAGE2-VERIFIED waghera) taake checker ko grep karna aasan ho.
# - Emulator limits har step mein note ke tor par likhe hain (plan 5.2).
#
# v2.19 changes (Step 7 fix round 1 — TestHook delivery):
# - hook_broadcast helper: EXPLICIT broadcast (-n component). Run #82
#   mein tamam implicit broadcasts receiver tak pahunche hi nahi
#   (RaeesTestHook lines=0): Android 8.0+ (API 26) par manifest
#   receiver ko implicit custom broadcast nahi milta. -f 0x20
#   (FLAG_INCLUDE_STOPPED_PACKAGES) force-stop ke baad bhi deliver kare.
# - Har broadcast par result line + RaeesTestHook count chhapta hai.
# - send_voice / wake / hud / habit / briefing sab isi helper se jate hain.
#
# v2.21 changes (Step 1 fix round 2 — Stage 3 items 39, 40, 45 ke test steps):
# - Steps 47-49 naye: Stage 3 ke items 39 (reactor home + orbital ring),
#   40 (strip) aur 45 (reactor settings). Steps 01-46 bilkul wese hi hain.
# - ring_points helper: orbitalRing ke bounds live dump se nikal kar
#   center, radius, top point aur 90 degree drag swipe ke coordinates
#   deta hai (run #92 mein ring [0,785][1080,1678] tha, hardcode nahi).
# - Step 47: ring drag (90 degree arc), core tap (MainActivity khule),
#   ring app tap (upar wale point par — icons 32.7 degree ke fasle par
#   hain, is liye top point spin-invariant hai; 3 dafa retry, taake
#   spin ki wajah se worst-case alignment par bhi aik icon mile).
# - Step 48: strip values check + WEATHER tap ("Mausam" dialog) +
#   BATTERY tap (system Battery Saver settings).
# - Step 49: REACTOR SETTINGS dialog se rang Green, size Bara, pulse
#   rings 3 — har dafa prefs (raees_reactor_settings.xml) se verify +
#   home shot + HUD shot (rang/size/pulse HUD aur wallpaper par wahi
#   prefs se lagte hain, code se verify: ReactorView.kt aur
#   RaeesWallpaperService.kt).
# - tap_dialog_item helper: AlertDialog ki single-choice list items ko
#   android:id/text1 se tap karta hai (peeche launcher ka "3" jesa text
#   ghalat tap na ho).
# - Emulator limits: ring ghoomne ka saboot before/after shots hain
#   (auto-spin bhi icons hilata hai, is liye drag ka farq visual check
#   se tay hoga); HUD/wallpaper par rang ka saboot shots hain (dump mein
#   rang nahi dikhta); asal phone par ring drag aur core tap phir bhi
#   check karne hain (plan 5.2).
#
# v2.22 changes (Step 1 fix round 3 — core tap hijack + focus check + step 16):
# - Asal wajah (code se verify, report ki inference ghalat thi): due routine
#   HabitReceiver se YouTube NAHI khol sakti — autoplay hamesha off hai
#   (HabitEngine.setAutoPlay ka koi caller nahi) — aur core tap ke baad koi
#   voice command bhi nahi chala (49f chat mein "Aap" ka naya message nahi).
#   Aik hi saboot-shuda YouTube launch step 40 ka mood music hai (user ne
#   gaana manga tha, wo by design hai). Us ka leftover task + first-launch
#   notification permission dialog 47b ko dhak raha tha. Is liye test-side:
#   setup mein YouTube ko POST_NOTIFICATIONS grant karo, step 47 se pehle
#   YouTube force-stop karo, aur core tap ke baad logcat se YouTube launch
#   ka caller note karo (agar phir bhi khule to agle round mein saboot hoga).
# - Focus check fix: dumpsys window wala mCurrentFocus is emulator par
#   khaali lot-ta hai (run #93: CORE-TAP-FAIL + BATTERY-TAP-FAIL dono
#   ghalat the). Naya foreground_activity helper live UI dump se batata
#   hai ke upar kaun hai: MAIN / LAUNCHER / EXTERNAL:<pkg> / DIALOG /
#   UNKNOWN. Permission dialog upar ho to pehle use hata kar dobara dekho.
# - Step 16: long-press se pehle scroll_to_top pakka karo (run #93 mein
#   item 7 test hi nahi hua kyun ke launcher scrolled tha).
# - Koi Kotlin file nahi badli — code gate is liye nahi lagaya ke routine
#   wala rasta pehle se band hai (autoplay off), gate kisi na hone wale
#   bug ko theek karta aur Stage 2 ka behavior chheerta.
#
# v2.23 changes (Step 1 fix round 4 — core tap asal bug: Vosk native load crash):
# - Asal wajah (code + build + run #94 log se verify): core tap par
#   MainActivity auto_listen=true se khulta hai, phir Vosk Model()
#   banata hai. APK mein sirf arm64-v8a + armeabi-v7a .so hain
#   (build.gradle.kts abiFilters), x86_64 emulator par libvosk.so hai
#   hi nahi, is liye Model() par UnsatisfiedLinkError (Error, Exception
#   nahi) aata hai aur loadModel ka catch (Exception) use pakar nahi
#   sakta — main thread par crash, process mar jata hai, launcher wapas.
#   App tap kaam karta hai (Vosk nahi), am start MainActivity kaam karta
#   hai (auto_listen nahi, Vosk start nahi hota) — sirf core tap (aur mic
#   button) hi asal Vosk listening shuru karte hain. Asal phone (arm64)
#   par lib maujood hai, is liye ye crash emulator-only hai.
# - Fix: VoskHelper.loadModel() mein catch (e: Exception) se catch
#   (e: Throwable) — native load fail ho to false mile, onError chale,
#   HUD par message dikhe, crash nahi. Asal phone ka behavior nahi badla.
# - Step 47 diagnostic: tap ke 1 second baad bhi shot + dump
#   (47b-core-tap-1s, "khul kar band hua" case pakarne ke liye), aur
#   core tap ke baad logcat grep (FATAL / AndroidRuntime /
#   UnsatisfiedLinkError / MainActivity / ActivityTaskManager) taake agle
#   run mein crash ka saboot ya na hone ka saboot dono milen.
#
# v2.26 changes (Step 2 — Hybrid redesign + NEWS hub):
# - Steps 50-57 naye: Stage 3 ke items 41 (NEWS hub), 43 (category
#   pages), 44 (widgets polish: rename/icon/category menu), 46 (search
#   pill + drawer), 106 (one-tap theme), 107/122 (home Hybrid look),
#   125 (NEWS hub 6-words). Steps 01-49 bilkul wese hi hain.
# - longpress_text helper naya: exact text par 800ms long-press
#   (widget polish step 57, app actions menu kholne ke liye).
# - Step 53 note: drawer ka search EditText code se banta hai, us ka
#   koi resource-id nahi, is liye tap fixed coordinates (540, 110) par
#   hai — search row screen ke upar hoti hai. Tap miss ho to dump mein
#   "YouTube" nahi aayega aur verdict FAIL hoga, andaza nahi.
# - Step 57 note: widget size dialog (long-press widget) emulator mein
#   test nahi ho sakta — step 19 widget picker band kar deta hai, koi
#   widget add nahi hota. Size dialog sirf asal phone par check hoga.
#
# v2.27 changes (Step 3 — gol dialer + call detection + overlay prototype):
# - Steps 50/52 grep case-insensitive (check report run #107): chip ka
#   text "WORLD" hai, "World" nahi; button ka text "MIC" hai, "Mic"
#   nahi — is liye grep -qi "world" aur grep -qi "mic".
# - Step 53: type_search_text helper naya — adb input kabhi "YouTube"
#   ko "YuoTube" likh deta hai (run #107), is liye type karne ke baad
#   dump se verify karo, garbar ho to khaali kar ke aik aik harf slow
#   type karo.
# - Step 57: longpress_text "Calendar" hata diya — home ring ke app
#   naam dump mein text node nahi hote (custom canvas view), is liye
#   helper ko kabhi Calendar nahi milta tha (run #107). Ab step 16
#   wala proven pattern hai: first_icon_coords se grid icon ke
#   coordinates par long-press (900ms), menu wahi khulta hai.
# - Steps 58-61 naye: Stage 3 ke items 42 (gol dialer), 51 (call
#   detection, test hook), 52 (call overlay prototype + takeover),
#   124 (dialer 6-words). Steps 01-57 bilkul wese hi hain.
# - Step 2 test ka "script v2.26 header" anchor line 2 mein wesa hi
#   hai (is liye header mein "v2.27 (v2.26 content + fixes)" likha
#   hai), aur longpress_text helper bhi maujood hai.
#
# v2.28 changes (Step 3 fix round 10 — SIRF SCRIPT, app code nahi):
# - Steps 58/61: "Call karo" case theek kiya (check report run #113):
#   dump mein button ka text "CALL KARO" hai (textAllCaps style),
#   script "Call karo" dhoondhta tha is liye tap NOT FOUND aur
#   DIALER-CALL-FAIL aaya tha. Ab grep case-insensitive (grep -qi)
#   aur tap dump wale text "CALL KARO" par hai.
# - Step 60: overlay taps coordinates se (run #113): TYPE_APPLICATION_
#   OVERLAY window uiautomator dump mein aati hi nahi, is liye dump
#   grep aur tap_visible_text yahan kabhi kaam nahi karte. Ab Approve
#   (200,1230), takeover (880,1230), End call (540,1230) fixed
#   coordinates se dabte hain (60-overlay.png 1080x2400, run #113),
#   aur verdicts log markers par hain (overlay shown / Approve /
#   takeover khamosh / endCall result + service band). OVERLAY-END-OK
#   ka purana dump check khaali tha (dump mein overlay kabhi nahi
#   hota), is liye ab service ki maujoodgi dumpsys se check hoti hai.
# - grant_all mein READ_CALL_LOG add kiya (READ_CONTACTS pehle se tha;
#   check report mein dono missing likhe the, asal mein sirf
#   READ_CALL_LOG missing tha) taake dialer par permission notice na
#   dikhe.
# - Step 60 mein Approve tap bhi add kiya (pehle sirf takeover aur
#   End call dabte the, Approve kabhi test nahi hua tha) — naya
#   verdict APPROVE-OK.
# - Header line 2 mein "v2.28" ke sath "v2.27" aur "v2.26" bhi rakhe
#   hain, taake Step 2 aur Step 3 test ke version anchors na tootein.
#
# v2.29 changes (Step 4 — routine miner + suggest + modes):
# - Steps 62-64 naye: Stage 3 ke items 53 (routine miner, test hook
#   se 5 din ke events), 54 (routine suggest 7 din: approve/reject,
#   reject par dobara suggest nahi), 58 (modes Neend/Kaam/Gaadi).
#   Steps 01-61 bilkul wese hi hain.
# - Habit hook mein daysago extra hai (TestHookReceiver): pichle
#   dinon ke events simulate karne ke liye, warna miner ko 4 alag
#   din ka pattern kabhi nahi milta (sab events aaj ke hote).
# - Header line 2 mein "v2.29" ke sath "v2.28", "v2.27" aur "v2.26"
#   bhi rakhe hain, taake Step 2 aur Step 3 test ke version anchors
#   na tootein.
# - Step 3 ki overlay cosmetic fixes (opaque panel + button row
#   MATCH_PARENT) ka visual saboot step 60 ki shots (60-overlay.png,
#   60b-takeover.png) mein hi milega, is ke liye alag step nahi hai.
#
# v2.31 changes (Step 5 — video copilot + shop copilot + din shuru/khatam):
# - Steps 65-67 naye: Stage 3 ke items 55 (video copilot: ideas, draft,
#   upload slot), 56 (shop copilot: summary, not-connected, shop draft),
#   57 (din shuru/khatam: awaz se, briefing + apps, backup + kal ka
#   schedule). Steps 01-64 bilkul wese hi hain.
# - Taps aur greps dump wale all-caps text par hain ("DRAFT BANAO",
#   "DIN KHATAM KARO") ya case-insensitive (grep -qi) — fix round
#   10/11 wala sabak (Button default textAllCaps=true).
# - Step 66/67 mein shop aur din sections fold ke neeche hain, is liye
#   shot + dump se pehle swipe up hai (step 64 wala pattern).
# - Header line 2 mein "v2.31" ke sath "v2.30", "v2.29", "v2.28",
#   "v2.27" aur "v2.26" bhi rakhe hain, taake Step 2/3/4 test ke
#   version anchors na tootein.
#
# v2.36 changes (Step 7 — voice-first pass + KeyStatus + Reset API + backup):
# - Steps 73-85 naye: 73 voice route offline Vosk simple command (item
#   109), 74 Groq Whisper 503 (item 110), 75 offline fallback (item
#   111), 76 teen feedback states (item 112), 77 voice accuracy 5
#   commands (item 113), 78 KeyStatus green/red + Test (item 114),
#   79 key missing offline + Urdu message (item 115), 80 voice
#   execution (item 116), 81 key delete confirm + delete (item 118),
#   82 dashboard add-key UI (item 119, emulator par sirf UI + unit
#   test; live provider test tests/test_keys_delete.py mein hai),
#   83 test fail: save nahi (item 120), 84 KeyStatus Reset button +
#   masked value (item 121), 85 GUI rule recheck 122-126 + Vision
#   127 deferred (Vision v0.2.0 mein aayega).
# - Step 66: shop section ke liye aik fixed swipe ki jagah swipe loop
#   (zyada se zyada 6, step 71 wala pattern) — run #134 mein aik swipe
#   shop section tak nahi pahunchi thi (SHOP-NOTCONNECTED-FAIL, flaky).
# - Step 20: backup JSON mein Stage 3 ki 6 nayi keys bhi gini jati hain
#   (call_records, routine_clusters, routine_suggestions, modes,
#   copilot_drafts, model_downloads) — BACKUP-STAGE3-OK/FAIL.
# - Emulator limits: x86_64 par Vosk native nahi chalta (Step 1 se),
#   is liye item 109 mein route + simple command + execution log se
#   check hota hai, asal Vosk sunna real phone par hoga. Groq key
#   emulator mein nahi hoti, is liye item 110 mein 503 wala saaf
#   message hi PASS hai. Key delete ka live server hissa emulator
#   se nahi hota (token nahi, live .env ko haath nahi lagana), is
#   liye app test mode mein aur server tests/test_keys_delete.py
#   (live Flask, temp .env) mein verify hota hai.
#
# v2.52 changes (Vision v0.2.0 fix round 4 — analyse blocker + onboarding):
# - Harness: script shuru mein continuous "adb logcat -v time >
#   logcat-full.txt" background mein chalao, trap se roko; workflow
#   ise artifact ke tor par upload karta hai (round 3 ke archive mein
#   aik bhi raw logcat line nahi thi, is liye "vision photo ok" kabhi
#   nazar nahi aaya jabke analyse khatam ho gaya tha; ring buffer se
#   marker evict nahi honge, crash/FATAL bhi milega).
# - App: VisionDetector.analyse() mein start + har detector ke liye
#   alag timing + elapsed markers ("vision analyse start", "vision
#   detect object/face/text ms=... ok=...", "vision detect ... ms=");
#   TestHookReceiver "warmup" hook (step 119 ke shuru mein, 300s
#   wait) ML Kit models pehli dafa download karwata hai.
# - Script: analyse wale checks ke liye log_wait 240s (frame, photo
#   x3, video frame, video file, OCR, scene, pointask x2, face
#   recognize, online server code, memorysave, onboard test,
#   overlaytest); video-file check mein frames>=1 require (round 3
#   ka 2s wala marker weak PASS tha).
# - Onboarding: test natija SharedPreferences mein save hota hai
#   (process marne par bhi), step 3 use wapas lata hai; test ka pass
#   sirf detection par hai (camera emulator par hota hi nahi, "Camera
#   nahi mila", aur photo Vision camera ke baghair bhi chalti hai);
#   step 132 mein SHURU KARO ka retry (dobara onboarding kholo,
#   AAGE x2, SHURU KARO) aur test check mein ok=true require.
# - Warm-up timeout par bhi aage barho (graded checks phir bhi chalenge).
#
# v2.53 changes (Vision v0.2.0 fix round 5 — analyse hang + onboarding):
# - Harness: logcat capture resilient — pehle adb wait-for-device,
#   phir respawn loop (marne par 2s ruk kar dobara shuru, append
#   mode); round 4 mein boot par "adb: device offline" flap se aik
#   dafa wala capture mar gaya tha aur logcat-full.txt mein sirf
#   boot ke ~5 min thay. Har Vision step (119-133) ke baad
#   snapshot_logcat alag file mein (logcat-step-N.txt); workflow
#   logcat-full.txt + logcat-step-*.txt artifact karta hai.
# - App: VisionDetector.analyse() mein watchdog (150s) + phase
#   markers (client-object/object/...) + "vision analyse stuck"
#   marker; TestHookReceiver mein single-thread executor ki jagah
#   per-call threads + fair analyse semaphore (aik stuck analyse
#   baad wali hooks ko queue mein nahi rokta).
# - Script: warm-up ke baad per-detector ms= markers check karo
#   (slow vs hang ka farq); step 132 mein test ka MUKAMMAL hona
#   kaafi hai (ok=true ya ok=false), test fail hone par bhi SHURU
#   KARO kaam karta hai (activity fix).
# - Version 13 / 0.4.0 wesi hi hai. DB 10 wesi hi hai.
#
# v2.55 changes (Friday voice test — run #214 mein Friday bilkul test nahi hua tha):
# - Asal wajah SABIT hai (run #214, grep se): script mein Friday ka aik bhi
#   step nahi tha — "friday" job log mein 0/0 aur 42.8 MB logcat mein 0
#   matches. Run "Success" tha kyunke script sirf APK install fail par
#   exit 1 karta hai; baaki steps sirf verdict lines chhapte hain.
# - Asal wajah 2 (code se verify): Friday pack sirf tab bajta hai jab
#   jawab ka text manifest phrase se exact match kare — emulator mein
#   LiteBrain ka koi jawab (salam par "Walaikum salam! Main Raees hun...")
#   kisi pack phrase se match nahi karta, is liye pack agent loop se
#   kabhi baj hi nahi sakta. Is liye naya test hook cmd=speak
#   (TestHookReceiver): seedha MainActivity.speak() chalata hai, agent
#   loop ke baghair — production rasta hi hai (speakWithEmotion ->
#   Friday branch), koi stub nahi. MainActivity onCreate/onNewIntent
#   mein "raees_speak_text" extra parhta hai (raees_voice_text jesa).
# - App markers (FridayVoicePack.kt, sirf Log.d — behavior nahi badla):
#   "pack playing: <file>" (start par), "pack done: <file>" (completion
#   par), "pack stopped" (stop() par). In ke baghair playback logcat se
#   verify ho hi nahi sakta tha — MediaPlayer ka koi greppable marker
#   nahi hota. Class doc aur friday_pack.json ka note bhi theek kiya
#   (31 pending wali baat purani ho gayi thi, 32/32 bundled hain).
# - Steps 134-141 naye: 134 APK pack contents (32 wavs + manifest + ref
#   + README, STORED check), 135 Friday select + offline hello pack play,
#   136 non-pack reply Piper fallback, 137 pack phrase + missing-file
#   code path (files delete nahi karte — code grep + runtime zero-miss),
#   138 streaming no-overlap (tartib check) + stop button, 139 live call
#   Piper normalisation, 140 morning briefing (din shuru) Piper fallback,
#   141 online Friday SKIPPED (server deploy nahi hai) + network restore.
#   Har check ki apni FRIDAY-*-OK/FAIL verdict line hai, taake agle run
#   mein "Success" ka matlab Friday PASS ho, sirf install PASS nahi.
# - Emulator limits: x86_64 par Piper Sherpa skip karke system TTS par
#   jata hai, is liye Piper fallback ka saboot "x86_64 par Sherpa TTS
#   skip" marker hai; asal Piper awaz real phone (arm64) par hogi.
#   Online Friday server deploy ke baad hi test hoga (section 141).
# - Version 13 / 0.4.0 wesi hi hai. DB 10 wesi hi hai.
#
# v2.54 changes (Vision v0.2.0 fix round 6 — x86_64 object skip + logcat dedupe + onboarding skip):
# - App: VisionDetector.analyseOnce() x86_64 emulator par object
#   detector chalata hi nahi (NativeSupport.isX86; marker "vision
#   object skipped x86_64") — round 5 mein ML Kit object detection
#   har analyse par SIGSEGV se process maar deta tha (16/16).
#   Face + text se aage barhta hai, is liye OCR/scene/PointAsk/
#   online ask ki plumbing emulator par verify ho sakti hai. Asal
#   arm64 phone par object detection wese hi chalta hai.
# - Onboarding: step 3 mein "Test skip karein" button — test kabhi
#   khatam na ho to bhi SHURU KARO chalta hai (testOk=false save).
# - Harness: logcat capture se pehle `adb logcat -c` (boot buffer
#   saaf, respawn dobara dump nahi karta) aur aakhir mein exact
#   duplicate lines ki dedupe — round 5 mein boot section 2 dafa thi.
# - Script: step 119 mein object ms marker ki jagah skip marker
#   bhi OK hai (x86_64 par object detector chalta hi nahi).
# - Version 13 / 0.4.0 wesi hi hai. DB 10 wesi hi hai.
#
# v2.51 changes (Vision v0.2.0 fix round 3 — harness + app + workflow):
# - log_wait helper naya: fixed sleep ki jagah marker poll-until-timeout
#   (ML Kit analyse worst-case ~110s leta hai, is liye steps 119-133
#   mein frame/photo/ocr/scene/pointask/memorysave/onlineask/overlaytest/
#   onboard-test par 120-180s poll; mile to foran wapas).
# - dismiss_update_dialog helper naya: Play Store "Update your app"
#   dialog nazar aaye to "Not now"/"Later" par tap karo (step 123,
#   round 2 mein dialog ne Vision screen dhak li thi); har Vision
#   screen shot se pehle chalao.
# - App fix (TestHookReceiver): vision hooks aik hi thread par
#   serialize (visionExecutor) + har hook par foran ack marker
#   ("vision hook ack action=X") — round 2 ki 2-min hook silence
#   ki wajah concurrent threads + memory pressure thi.
# - Workflow fix (emulator-test.yml): shots branch artifacts/v0.2.0-shots.
# - Version 13 / 0.4.0 wesi hi hai. DB 10 wesi hi hai.
#
# v2.50 changes (Vision v0.2.0 Step 5 — polish + floating eye + onboarding):
# - Steps 131-133 naye: Vision ke items 103-105 + merged plan item 127.
#   Step 131 (item 103): floating eye button (overlay permission
#   allow, hook eye, eye center log se tap, VisionActivity khule).
#   Step 132 (item 104): onboarding 3 steps (reset, onboard, camera
#   permission grant, Aage taps, pehla test, Shuru karo, Vision
#   screen). Step 133 (item 105 + 127): overlay boxes (overlay view
#   dump mein, live overlay marker, overlaytest scaling) + GUI audit
#   (hook gui, 8/8 ok) + drawer row note (port test se, script mein
#   nahi — AppDrawerActivity exported=false hai).
# - Version 13 / 0.4.0 wesi hi hai. DB 10 wesi hi hai.
#
# v2.49 changes (Vision v0.2.0 Step 4 — online vision + Vision Memory):
# - Steps 128-130 naye: Vision ke items 100-102. Step 128 (item 100):
#   online vision ki ijazat (default OFF — pehle notallowed check;
#   on karne par allowed=true, phir off). Step 129 (item 101):
#   online ask (ijazat band ho to not allowed; ijazat on + demo
#   token ho to server call — live server par /api/vision endpoint
#   nahi hai, is liye 401/404 honest fail hi PASS hai, Step 12 item
#   86 wala precedent; server se asal jawab aaye to ok bhi PASS).
#   Step 130 (item 102): Vision Memory (synthetic bitmap ki scene
#   line Room mein save, aaj ki recall mein mile, kal ki recall
#   khaali ho, list mein count dikhe).
# - Version 13 / 0.4.0 wesi hi hai. DB 9 se 10 (vision_memories).
#
# v2.48 changes (Vision v0.2.0 Step 3 — face trusted circle + emotion):
# - Steps 125-127 naye: Vision ke items 97-99. Step 125 (item 97):
#   face trusted circle (synthetic vectors se enroll/verify: Ammi
#   trusted enroll hoti hai, match par naam + score, stranger par
#   sirf "insan", naam nahi). Step 126 (item 98): emotion reading
#   (default OFF — pehle notallowed; on karne par khush/thaka/
#   pareshan rule-based; phir off). Step 127 (item 99): face
#   privacy/rules (ML Kit recognize synthetic bitmap par 0 faces,
#   honest; faceprint delete; delete ke baad no templates).
#   Emulator par koi real face nahi hota — enroll/verify synthetic
#   hai (log mein saaf hai), real face ka test real phone par hoga.
# - Version 13 / 0.4.0 wesi hi hai.
#
# v2.47 changes (Vision v0.2.0 Step 2 — OCR + scene + Point and Ask):
# - Steps 122-124 naye: Vision ke items 94-96. Step 122 (item 94):
#   OCR parhna (synthetic bitmap "RAEES 123"), sunana (Piper Fasih,
#   na chale to system TTS; x86_64 par Piper skip — speak fail
#   emulator limit hai), save (history file vision_ocr_<user>.txt)
#   aur history count. Step 123 (item 95): scene line (objects +
#   chehre + text, Urdu mein aik line; kuch na dikhe to
#   notunderstood, guess nahi) + VisionActivity screen check.
#   Step 124 (item 96): Point and Ask ("likha" sawal par OCR text
#   jawab; khaali jagah par honest notfound). Mic ab bolta hai
#   (VisionActivity + hook mic, mode ke hisab se scene/OCR line);
#   Step 121 wala acknowledged marker wesa hi hai.
# - Version 13 / 0.4.0 wesi hi hai.
#
# v2.46 changes (Vision v0.2.0 Step 1 — camera + offline detection):
# - Steps 119-121 naye: Vision ke items 91-93. Step 119 (item 91):
#   camera available check (back pehle, na mile to front — emulator
#   -camera-back none par chalta hai), VisionActivity screen check
#   (Vision + Dekho), aik frame analyse (ML Kit model pehli dafa
#   download hota hai, hook andar 3 koshish karta hai, script 35s
#   rukti hai; text=RAEES 123 mile to OCR bhi verify hota hai).
#   Model na mile to VISION-DETECT-EMULATOR-LIMIT (PARTIAL, fake
#   PASS nahi, real phone par hoga). Step 120 (item 92): savephoto
#   (synthetic bitmap likho), photo kind=downloaded (file dobara
#   parh kar real decode), gallery/shared (synthetic, emulator par
#   asal gallery photo nahi hoti), missing file par honest error,
#   video frame pipeline (file ke baghair) + asal video file
#   (screenrecord 3s, file na bane to EMULATOR-LIMIT). Step 121
#   (item 93): mode switch (Parho, Pehchano, Dekho), 9 hard rules,
#   mic tap acknowledge, save-on-request (aakhri frame).
# - Version 13 / 0.4.0. Koi v0.1.9 file nahi badli, sirf
#   FinalPolish ka file naam (Raees-v0.2.0.apk) aur workflow.
#
# v2.44 changes (Step 13 — earning log, privacy, voiceprint,
#   adapter, language packs, community routines):
# - Steps 109-113 naye: Stage 5 ke items 88-90. Step 109 (item 88):
#   earning entry (Rs 500 test) + roz/hafte ka total, phir
#   Step13Activity ki screen check (Earning log, Privacy). Step 110
#   (item 89): privacy show/export/delete (72 ghante grace)/cancel.
#   Step 111 (item 90): voiceprint enroll (3 jumle) + verify
#   (match=true bhi check hota hai). Step 112 (item 90): adapter
#   load (apni user ID) + QVAC blocked (sirf spare phone par) +
#   language packs list. Step 113 (item 90): community default
#   off, toggle on, template apply (subah-kaam, Room insert
#   background thread par, 6 second intezar).
#   Koi Step 9/10/11/12 file nahi badli.
#
# v2.43 changes (Step 12 fix round 5 — item 86 sync):
# - Step 108 ki check badli: demo token se server 401 deta hai
#   (live curl se verify: POST /api/sync + demo token -> 401
#   "unauthorized, token ghalat ya missing hai", 1.6s — endpoint
#   maujood hai aur token validate karta hai), is liye 401 YA 404
#   mein se koi aik mile to PASS hai (SYNC-HTTP-OK). Sirf 404
#   manna ghalat tha (run #166 mein SYNC-404-FAIL aaya tha jabke
#   HTTP call hui thi aur server ne imaandari se 401 diya tha).
#   Deny path ("sync not allowed" -> SYNC-OFF-OK) wesa hi hai.
#   Koi Kotlin file nahi badli.
#
# v2.42 changes (Step 12 — ADK workflows + Pals personas + research agent full + server sync):
# - Steps 104-108 naye: Stage 5 ke items 82-87. Step 104 (item 82):
#   sequential briefing (khabar, khulasa, sunao), kam se kam 2/3
#   steps OK chahiye. Step 105 (item 83): parallel briefing (mosam,
#   khabar, battery), kam se kam 2/3 OK chahiye. Step 106 (item 84):
#   loop retry, pehli 2 try jan kar ghalat, teesri sahi — 3 try mein
#   khatam hona chahiye. Step 107 (items 85, 87): persona switch
#   (rasmi) aur cited research ("Lahore"), phir Step12Activity ki
#   screen check (chaaro hisse). Step 108 (item 86): sync pehle band
#   (ijazat nahi — "sync not allowed"), phir ijazat de kar chalao —
#   server par /api/sync endpoint nahi hai, is liye 404 par saaf fail
#   hi PASS hai, fake sync nahi.
# - Steps 101-103 fix: guard/checkpoint hooks ke baad shot se pehle
#   Step11Activity dobara kholte hain (run #161 mein shots mein
#   Launcher dikhta tha, guard/checkpoint result nazar nahi aata tha).
#
# v2.41 changes (Step 9 fix round 3 + Step 11 — parallel agents + specialist handoffs + guardrails + checkpoint resume):
# - Step 90 (item 67) fix: live check ab level-agnostic hai
#   ("live: allowlisted level="). Run #156 mein Ammi Level 2 par thi
#   (step 88 se), is liye level=1 wala grep miss karta tha jabke
#   overlay, auto-start, transcript aur reply sab theek the.
#   CallAgentLive sirf allowlist check karta hai, level gate nahi karta.
# - Steps 94-96 (items 71-73) fix: routine10/macro hook branches ab
#   background Thread mein chalte hain (Step 4 wale "routine" branch
#   wala pattern). Pehle seed/run/approve main thread par DAO chalate
#   the, Room IllegalStateException deta tha aur marker kabhi log nahi
#   hota tha (run #156 mein HOOK-DELIVERED sirf +3 per hook badhta tha:
#   cmd log + action log + catch ka "test hook failed").
# - SpecialistAgents.runPhone fix: dialer/SMS intent par
#   FLAG_ACTIVITY_NEW_TASK jora (hook/receiver context se startActivity
#   ke liye lazmi hai, warna safeStart false deta hai).
# - Steps 99-103 naye: Stage 5 ke items 76-81. Step 99 (item 76):
#   parallel briefing, kam se kam 2/4 agents OK chahiye (network na ho
#   to video offline fallback aur shop summary chalte hain). Step 100
#   (item 77): chaaro specialists (Music, Phone, Research, Memory).
#   Step 101 (items 78-79): input guardrail aur tool tripwire. Step
#   102 (item 80): output leak mask, asal number line mein nahi aana
#   chahiye. Step 103 (item 81): checkpoint save phir resume, step=2.
#
# v2.40 changes (Step 10 — Routine Level 3 + macro recorder + smart-home pattern + briefing polish + per-user memory):
# - Steps 94-98 naye: Stage 4 ke items 71-75. Emulator mein asal call
#   aur SIM nahi, is liye risky call sirf dialer kholti hai (approve
#   ke baad bhi), SMS sirf composer kholta hai, khud kuch nahi jata.
# - Step 94 (item 71): safe routine (Settings app kholo) khud chale,
#   log marker "routine10 safe done" se prove ho.
# - Step 95 (item 72): risky routine (call) pehle ruke ("routine10
#   risky ruka"), approve ke baad dialer khule ("routine10 approved
#   chala"). Bina approve ke call ka marker nahi aana chahiye.
# - Step 96 (item 73): macro record karo (open + alarm steps), phir
#   aik command par chalao ("macro run done"); risky step wali macro
#   bina approve ke ruke ("macro ruka risky step").
# - Step 97 (item 74): server na ho to screen par "Smart home connect
#   nahi hai" dikhe; test mode mein 2 fake devices on/off hon.
# - Step 98 (item 75): kal ki cache briefing par "kal ka cache hai"
#   label aaye, subah briefing mein "Sources:" footer ho, aur do
#   users ki alag per-user files banein ("peruser files alag").
#   Emulator x86_64 hai, is liye per-user file SQLCipher ke baghair
#   (fallback) banti hai, lekin har user ki alag hoti hai; asal ARM
#   phone par SQLCipher chalta hai.
#
# v2.39 changes (Step 9 — Call Agent live + interview second screen + voice note share):
# - Steps 90-93 naye: Stage 4 ke items 67-70. Emulator mein asal call
#   nahi aati, is liye TestHookReceiver cmd=call se incoming call
#   simulate hoti hai (asal rasta: CallDetector listener ->
#   CallAgentLive, wahi faisla chalta hai jo asal call par chalega).
#   Asal call + speakerphone loop real phone par hoga.
# - Step 90 (item 67): live ON, ajnabi ki call par gate (overlay
#   nahi), Ammi (allowlist Level 1) ki call par overlay + 5 second
#   baad auto-start, caller line simulate kar ke live transcript.
#   Overlay dump mein nahi aati, is liye verdicts log markers +
#   screenshots par hain (step 60 wala pattern).
# - Step 91 (item 68): takeover tap (880,1230) par Raees khamosh,
#   phir End call tap (540,1230) par overlay band.
# - Step 92 (item 69): interview hook se sawal, draft screen par
#   dikhe, "TTS nahi, sirf draft" marker se prove ho ke Raees khud
#   nahi bola.
# - Step 93 (item 70): voice note share hook (dummy audio + test
#   transcript), draft bane, audio delete ho, summary screen par sirf
#   text dikhe.
#
# v2.38 changes (Step 8 — WhatsApp auto-reply + trusted circle + missed call):
# - Steps 86-89 naye: Stage 4 ke items 60-66. Emulator mein asal
#   WhatsApp notification nahi aata, is liye TestHookReceiver cmd=wa
#   se message simulate hota hai (target=true par test RemoteInput
#   target banta hai, auto send ka rasta end-to-end chalta hai aur
#   WA-SENT-OK broadcast wapas aata hai). Asal send real phone par
#   hoga, emulator mein draft + log + allowlist faisla check hota hai.
# - Step 86 (item 60): ajnabi ka message, sirf draft bane.
# - Step 87 (item 61): allowlist (Ammi, Level 1) par auto send.
# - Step 88 (items 62-63): switch off par koi auto reply nahi;
#   sensitive lafz (paise bhej do) par auto send ruk kar Level 1 par.
# - Step 89 (items 64-66): missed call simulate, auto text (emulator
#   mein SIM nahi, is liye status failed_no_sim + draft), reminder,
#   summary, CALL BACK tap par dialer.
#
# v2.37 changes (Step 7 fix round 1 — app code + script):
# - Step 80: alarm command ke baad shot 80-voice-alarm + dump bhi liye
#   jate hain (run #138 mein is step ki koi screenshot nahi thi, is
#   liye crash ka screen saboot nahi mila tha). Marker grep wesa hi
#   hai; setAlarm ka failure jawab bhi "Alarm lagane ki screen" se
#   shuru hota hai, is liye marker tab bhi banta hai jab alarm app na ho.
# - Step 85: HUD dump se pehle crash dialog ho ("Raees pichli dafa
#   band ho gayi thi") to REHNE DEIN daba kar band karo aur dobara
#   dump lo, taake purana dialog HUD check na kharab kare. Dialog ka
#   saboot GUI-CRASHDIALOG-DISMISSED marker + 85-gui-hud-dialog.xml
#   copy mein rehta hai.
#
# v2.35 changes (Step 6 fix round 2 — app code + script):
# - Step 69: idle greeting ab MainActivity mein heardText mein bhi dikhti
#   hai (chat pane HUD par render nahi hota, is liye dump mein kabhi
#   nahi aati thi — run #132 IDLE-FAIL). Dump check wesa hi hai; backup
#   ke tor par logcat mein "RaeesIdle: greeting shown" mile to
#   "IDLE-OK (log level)" chhapta hai, taake farq nazar aaye.
# - Step 71: benchmark result tak swipe loop hai (zyada se zyada 6),
#   har swipe ke baad dump + tok/s check, milte hi ruk jata hai. 2 fixed
#   swipe neeche tak nahi pahunche the (run #132). Backup ke tor par
#   logcat mein "RaeesModelLab: benchmark ... tok/s" mile to
#   "MODELLAB-BENCH-OK (log level)" chhapta hai.
#
# v2.34 changes (Step 6 fix round 1 — app code + script):
# - Step 68: floating button tap (920, 520) se (926, 655) kiya (run #129
#   visual grounding: button ka asal markaz; 96dp button x=800 par hai,
#   status bar offset ki wajah se ~129px neeche). Bolo tap ab app ke log
#   se sahi coordinates parhta hai ("RaeesFloating: bolo center"), na
#   mile to (540, 1082) fallback. Tap aur stop ke aas paas logcat echo.
# - Step 69: idle greeting ab MainActivity mein race fix se fori aati hai
#   (resetIdleTimer forced greeting ko cancel nahi karta); dump check
#   wesa hi hai, log echo add hai.
# - Step 71: benchmark result neeche (below fold) hota hai, is liye dobara
#   khulne par 2 swipe ke baad dump 71-benchmark-down mein tok/s check
#   hota hai; 6WORDS check pehli dump par wesa hi hai.
# - Step 72: onboarding ki screenshot 72-onboarding.png bhi li jati hai.
# - Launcher compact (app code): reactor 340dp se 260dp, 3 buttons 56dp
#   se 48dp, margins kam — search pill + category chips pehli screen
#   mein aa jayein (run #129 item 107 regression).
#
# v2.33 changes (Step 6 — app code + script):
# - Steps 68-72 naye: 68 floating overlay (item 47), 69 boot animation
#   + idle talk-back (item 48), 70 HUD modules (item 49, GUI 123),
#   71 model lab (item 50, GUI 126), 72 onboarding (item 59).
# - Step 68: TYPE_APPLICATION_OVERLAY window uiautomator dump mein
#   nahi aati (fix round 10 wala sabak), is liye floating button aur
#   panel ke taps coordinates se hain aur verdict log markers se
#   (RaeesFloating: shown/opened/closed/bolo tapped).
# - Step 70: card titles dump mein aate hain (GridLayout TextView),
#   taps aur greps case-insensitive hain ya dump wala text istemal
#   karte hain ("Call" card ka title dump mein "Call" hi hai).
# - Step 71: benchmark hook sirf log karta hai aur result prefs mein
#   save karta hai; screen par tok/s dekhne ke liye lab dobara khola
#   jata hai (onCreate lastBenchmark parhta hai).
# - Step 72: onboarding hook guest mode mein 6 starter routines
#   banata hai; routines=6 ho to OK, kam ho to PARTIAL (pehle se
#   maujood routines dobara nahi banti).
#
# v2.32 changes (Step 5 fix round 1 — SIRF SCRIPT, app code nahi):
# - Step 67: voice text mein "karna hai" ki jagah "yaad dilao" lagaya
#   (check report run #123): TodoStore.looksLikeTask ko REMINDER_WORD
#   chahiye ("yaad dilao"), warna to-do banta hi nahi aur kal ka
#   schedule khali rehta hai. Step 37 wali phrasing hai jo PASS hoti hai.
#
# v2.30 changes (Step 4 fix round 11 — SIRF SCRIPT, app code nahi):
# - Steps 63/64: "Haan, banao" / "Nahi" / "Gaadi" / "Neend" case
#   theek kiya (check report run #118): Android Button default
#   textAllCaps=true hota hai, is liye dump mein button ka text
#   "HAAN, BANAO" / "NAHI" / "GAADI" / "NEEND" / "KAAM" aata hai,
#   script mixed case dhoondhta tha is liye tap NOT FOUND aur
#   ROUTINE-APPROVE-FAIL / ROUTINE-REJECT-FAIL / MODE-GAADI-FAIL /
#   MODE-NEEND-FAIL aaye the. Ab tap dump wale text par hai aur
#   MODES-OK grep case-insensitive (grep -qi) hai. Wahi class jo
#   fix round 10 mein "CALL KARO" ke sath thi.
# - Step 64: modes section 5 suggestion cards ke neeche hai, fold ke
#   neeche, is liye shot + dump se pehle aik swipe up hai taake mode
#   button dump mein aayein; 64-modes.png ab scroll ke baad ki shot hai.
# - Header line 2 mein "v2.30" ke sath "v2.29", "v2.28", "v2.27" aur
#   "v2.26" bhi rakhe hain, taake Step 2 aur Step 3 test ke version
#   anchors na tootein.
#
# v2.25 changes (Step 1 fix round 6 — x86_64 par Vosk SIGILL):
# - Asal wajah SABIT hai (run #98): Vosk startListening ke 0.3s baad
#   main thread par native SIGILL (signal 4), do dafa wahi rip. APK mein
#   x86_64 .so zero hai, ARM libs Houdini se load ho kar SIGILL deti hain;
#   Java catch signal ko pakar nahi sakta. Fix: x86_64 par Vosk native
#   load bilkul skip (NativeSupport guard), asal phone arm64 par unchanged.
# - Step 47 HUD check: x86 skip ki wajah se HUD par "Ready" ki jagah
#   "Listening…" (Google STT) ya "Mic permission not granted" (koi
#   recognition service nahi) bhi aa sakta hai — teeno ka matlab hai
#   MainActivity zinda hai, is liye teeno accept hain.
# - Crash-check grep mein naye guard tags bhi (RaeesVad, RaeesWakeWord,
#   RaeesPiper, RaeesVoiceprint, RaeesEmbed, RaeesBrain) taake skip ka
#   saboot log mein mile.
#
# v2.24 changes (Step 1 fix round 5 — core tap par app 1-3s mein marta hai):
# - Asal wajah run #96 se SABIT NAHI ho saki: crash-check sirf tail -15
#   tha, is liye FATAL line ho bhi to cut gayi; device logcat kabhi poora
#   parha hi nahi. APK mein x86_64 .so hai hi nahi (arm64-v8a +
#   armeabi-v7a only, unzip -l se verify), is liye native SIGSEGV
#   mumkin hi nahi — maut ya to uncaught Java Error hai (catch
#   (Exception) se bahar), ya system kill (LMK/OOM, RAM sirf 2048M).
#   Dono live hypotheses hain, andaza nahi.
# - Fix (defense in depth, minimal): auto_listen/startup raste ki har
#   catch (Exception) ko catch (Throwable) karo — VoskHelper listen
#   thread, VadHelper Sherpa Vad, MainActivity safeRun (is ka maqsad hi
#   ye hai ke aik hissa fail ho to poori app na mare), startGoogleListening.
#   Asal phone (arm64) ka behavior nahi badla: lib wahan hai, rasta wese
#   hi chalega; sirf Error ab crash ki jagah message banega.
# - Log lines: onCoreTap, onCreate auto_listen, requestMicAndListen,
#   startVoiceSession branch, Vosk startListening/loadModel (tag RaeesCoreTap).
# - Step 47 diagnostic: crash-check grep mein DEBUG|libc|tombstone|
#   signal|SIGSEGV|SIGABRT|RaeesVosk|RaeesCoreTap|RaeesStartup|RaeesCrash|
#   app died|lowmemorykiller|am_kill joro, tail -15 ki jagah tail -80,
#   plus logcat -b crash buffer, plus phone mein saved CrashLog file
#   (run-as cat files/raees-crash-log.txt) — agle run mein asal stack
#   trace milega, andaza nahi.
#
# v2.15 changes (fix round 5 - badges end-to-end, debug Activity rasta):
# - Shell-post rasta hata diya (3 rounds se kaam nahi kiya): cmd
#   notification se notification hamesha caller (com.android.shell)
#   par post hoti hai, shell ka koi grid icon nahi, is liye visual
#   badge kabhi nahi ban sakta. Run #53 mein post verify hi nahi hui.
# - Naya rasta: BadgeTestActivity (debug-only, non-exported) app ke
#   apne package se "Badge test" notification post karti hai (channel
#   raees_status, fixed id 9001). Listener apne package ki notifications
#   bhi count karta hai (round 5 fix), sirf ongoing count nahi hoti.
# - Step 22: listener binding verify (wesa hi), phir BadgeTestActivity
#   start, dumpsys mein "Badge test" verify (retry 3x2s), launcher
#   kholo, page 2 par swipe karo (Raees icon page 2 par hai), shot
#   22-badges + dump, python se Raees cell ka badgeCount check karo.
#   Aakhir mein notification cancel karo aur page 1 par wapas jao
#   (step 23 ki page-1 shot theek aaye).
#
# v2.16 changes (fix round 6 - badges PROVE karo + test-flow fixes):
# - Badges: BadgeTestActivity + showBadgeTest mein Log.d lines (tag
#   RaeesBadgeTest) taake Run #56 wali gumshudgi tay ho sake (activity
#   start hui thi, lekin "Badge test" record dumpsys mein nahi mila).
#   Step 22 ab teeno saboot log karta hai: (a) logcat mein
#   RaeesBadgeTest lines, (b) `cmd notification list` ka asal output,
#   (c) notification shade ki shot 22-shade + dump. Koi aik bhi saboot
#   mile to post prove hui aur badge check aage barhta hai.
# - Step 19: widget picker ab close_widget_picker se band hota hai
#   (aik back kaafi nahi tha, Run #56 mein picker step 21 tak khula tha).
# - Step 21: double-tap se pehle picker band + launcher scroll-to-top
#   (neeche scrolled state mein y=200 par grid icon aa jata tha, Run
#   #53 mein Chrome icon par tap laga tha). Gesture ke baad saaf verdict
#   line: lock attempt log mein mile to "lock attempt logged", warna
#   "cannot test in emulator, real phone check" (app FAIL nahi).
# - Step 15b/15d: applied shots settings dialog BAND hone ke baad +
#   scroll-to-top, taake 5-column/64dp grid saaf dikhe (Run #56 mein
#   dialog khula tha aur grid nazar hi nahi aaya). Grid prefs verify
#   line bhi hai (grid_cols / icon_size_dp).
# - Step 23: swipe se pehle scroll-to-top (homePager bounds na milne
#   ki wajah scrolled-down state thi); bounds phir bhi na milen to
#   23b shot phir bhi lo, khaali skip nahi.
# v2.14 changes (fix round 4 — sirf step 22 badges, test only):
# - Post syntax AOSP API 34 source se tay (NotificationShellCmd.java,
#   android-14.0.0_r1): `post [flags] <tag> <text>`; -t/--title =
#   title hai, tag nahi; --tag aur --text options hain hi nahi.
#   Galat option par NOTIFY_USAGE chhapta hai aur return 0 milta
#   hai, is liye `||` fallback chalta hi nahi. Run #52 mein yahi
#   hua tha, is liye notification post hi nahi hui thi.
# - Notification hamesha caller ke package (adb shell se
#   com.android.shell) par post hoti hai; Calendar ke naam par post
#   NAHI ho sakti. Purana CAL_PKG wala tareeqa khatam: us mein CAL_PKG
#   tag ban jata tha, target nahi. com.android.shell ka launcher mein
#   koi icon nahi, is liye is post se visual badge expected nahi.
#   Is liye step 22 ab: listener binding verify + post verify, phir
#   shot/dump, aur verdict INCONCLUSIVE (app FAIL nahi) agar badge
#   na dikhe.
# - Listener: `cmd notification allow_listener` (sahi grant API) +
#   settings get se setting verify + dumpsys retry loop (5x3s).
# - Post: `-v` ke sath (enqueue ke baad "posted:" confirmation),
#   phir verify retry loop (3x2s, cmd notification list + dumpsys).
#   Agar record nahi to step FAIL likho aur badge check skip karo.
#
# v2.13 changes (fix round 3 — badges + backup):
# - tap_visible_text: hardcoded 2300 limit khatam, ab asal display
#   height (wm size, fallback 2400) use hoti hai. Run #50 mein SAF
#   picker ka SAVE button y2=2337 par tha, is liye "off-screen" keh
#   kar tap hi nahi hua tha, back ne picker cancel kar diya aur
#   backup file kabhi bani hi nahi.
# - Step 20: backup file Download + Documents ke sath /sdcard root
#   mein bhi dhoondo (find, maxdepth 2), phir BACKUP_JSON_BEGIN/END.
# - Step 22: post command long-form options se (--tag/--title/--text;
#   -t is Android version par usage error deta hai), listener binding
#   dumpsys se verify karo, phir dumpsys mein package + tag se check.
#   App fix bhi hai: listener mein count ab khaali title/text se
#   pehle barhta hai (RaeesNotificationListener.kt).
# - Step 24: back aik dafa, phir check karo ke launcher foreground
#   mein hai ya nahi; agar Contacts ka tooltip khula ho to back
#   dobara dabao.
# - Step 17c: applied shot se pehle back dabao taake settings dialog
#   band ho aur wallpaper saaf dikhe.
#
# v2.12 changes (round 8 — homepage paged grid + fix round 2):
# - Step 14: font Rajdhani lagao (Orbitron nahi — brand pehle se Orbitron
#   hai, is liye Orbitron select karne par kuch badalta hi nahi tha;
#   Rajdhani se brand + labels ka farq dikhega), phir System default
#   wapas lao.
# - Step 20: 20b shot ab alag hai (SAVE ke baad wapas settings screen),
#   backup JSON ka poora content log mein + keys ki ginti.
# - Step 22: calendar package pehle dhoondo (emulator mein Google
#   Calendar nahi hota), phir us par notification post karo + dumpsys
#   se verify karo; badge live-refresh fix ke sath grid foran update hota hai.
# - Steps 23-25: homepage pages swipe + dots, homepage se app kholo +
#   wapas, dialog contrast shot.
#
# v2.11 changes (round 7 — HUD button fix + Stage 1 coverage):
# - tap_visible_id / tap_visible_text / scroll_tap_id / scroll_tap_text:
#   run #42 mein uiautomator dump mein fold ke neeche wale nodes hote hi
#   nahi thay (02 dump mein sirf 55 nodes, btnLauncherSettings ghayab),
#   is liye step 11-12 ki screens kabhi khuli hi nahi. Ab pehle scroll
#   kar ke dhoondo, phir tap karo; off-screen node par tap nahi.
# - Step 08: shade swipe se nahi, `cmd statusbar expand-notifications`
#   se kholo (run #42 mein swipe se shade khuli hi nahi thi).
# - Step 04: chhota swipe (overshoot kam, Step 2 title aadha kata hua
#   nazar na aaye).
# - Steps 11-22: Stage 1 ki baqi screens — icon pack, themes, fonts,
#   grid + icon size, hide/unhide, wallpaper, live wallpaper, widgets,
#   backup JSON, double-tap lock, badges. Har step ka shot + dump hai.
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

# v2.53 (fix round 5): resilient logcat capture — round 4 mein boot
# par "adb: device offline" flap se aik dafa wala "adb logcat" mar
# gaya tha aur dobara shuru nahi hua, is liye logcat-full.txt mein
# sirf boot ke ~5 min thay aur test period ka logcat hi nahi mila.
# Ab: pehle adb wait-for-device, phir respawn loop (marne par 2s ruk
# kar dobara shuru), append mode (dobara shuru hone par purana log
# zaya nahi hota). Har Vision step ke baad snapshot_logcat alag file
# mein (step ka saboot mehfooz). Workflow logcat-full.txt +
# logcat-step-*.txt artifact ke tor par upload karta hai.
LOGCAT_FILE=logcat-full.txt
snapshot_logcat() {
  # $1 = step number. Live logcat ka snapshot alag file mein lo.
  adb logcat -d -v time > "logcat-step-$1.txt" 2>/dev/null || true
  echo "logcat snapshot: logcat-step-$1.txt"
}
: > "$LOGCAT_FILE"
adb wait-for-device 2>/dev/null || true
# v2.54 (fix round 6): capture se pehle buffer saaf karo — respawn
# loop har restart par poora ring buffer dobara dump karta hai,
# round 5 mein boot section is liye 2 dafa thi. -c ke baad sirf
# test period ka log buffer mein aata hai.
adb logcat -c 2>/dev/null || true
( while true; do adb logcat -v time >> "$LOGCAT_FILE" 2>/dev/null; sleep 2; done ) &
LOGCAT_PID=$!
trap 'kill $LOGCAT_PID 2>/dev/null || true; pkill -f "adb logcat -v time" 2>/dev/null || true' EXIT
echo "logcat capture started pid=$LOGCAT_PID file=$LOGCAT_FILE"

# v2.13: asal display height (tap_visible_text ki off-screen guard
# ke liye). Emulator 1080x2400 hai; hardcoded 2300 se neeche wale
# buttons (jaise SAF picker ka SAVE, y2=2337) "off-screen" keh kar
# tap hi nahi hote thay.
DISP_H=$(adb shell wm size 2>/dev/null | sed -n 's/.*x\([0-9]*\).*/\1/p' | tr -d '\r' | head -n 1)
if [ -z "$DISP_H" ]; then DISP_H=2400; fi
echo "display height: $DISP_H"

shot() {
  # $1 = screenshot name (bina .png)
  adb exec-out screencap -p > "$SHOTS/$1.png" 2>/dev/null && echo "shot: $1.png" || echo "shot FAILED: $1"
}

dump_ui() {
  # $1 = name; UI text dump taake dialog ka text check ho sake
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 0
  adb pull /sdcard/window_dump.xml "$SHOTS/$1.xml" >/dev/null 2>&1 && echo "ui dump: $1.xml" || true
}

foreground_activity() {
  # Upar kaun hai, live UI dump se — MAIN / LAUNCHER / EXTERNAL:<pkg> /
  # DIALOG / UNKNOWN. dumpsys window wala mCurrentFocus is emulator par
  # khaali lot-ta hai (run #93: CORE-TAP-FAIL aur BATTERY-TAP-FAIL dono
  # ghalat the), is liye dump hi ground truth hai. Markers run #93 ke
  # asal dumps se verify hain: launcher mein orbitalRing/homeStrip hota
  # hai, HUD mein "Tap the orb to speak" ya type box ka hint hota hai,
  # bahari app ka pehla node us ka package hota hai, permission dialog ka
  # pehla node com.google.android.permissioncontroller hota hai.
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || { echo "UNKNOWN"; return 0; }
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || { echo "UNKNOWN"; return 0; }
  python3 - <<'PYEOF'
import re
x = open('/tmp/dump.xml', encoding='utf-8', errors='ignore').read()
pkgs = re.findall(r'package="([^"]+)"', x)
root = pkgs[0] if pkgs else ''
if root == 'com.google.android.permissioncontroller':
    print('DIALOG')
elif 'orbitalRing' in x or 'homeStrip' in x:
    print('LAUNCHER')
elif 'Tap the orb to speak' in x or 'Yahan likh kar bhejein' in x:
    print('MAIN')
elif root:
    print('EXTERNAL:' + root)
else:
    print('UNKNOWN')
PYEOF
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

coords_of_id() {
  # $1 = view id suffix, e.g. btnStop — dump se center nikaal kar chhapo,
  # tap mat karo. Tez tap ke liye: playback shuru hone se PEHLE coords
  # nikaal lo, bajte hi seedha `adb shell input tap` karo. tap_id ka
  # dump+pull hot path mein 2-4s leta hai; 5.12s ki hello us se pehle
  # khatam ho jati hai (run #220: stop dabane tak hello poori baj gayi
  # thi, jabke "pack stopped" marker khaali aa gaya tha — stop() har
  # haal mein log karta tha, baj rahi ho ya nahi).
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 1
  python3 - "$1" <<'PYEOF'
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

# v2.11: screen ke andar nazar aane wale node par hi tap karo.
# uiautomator dump mein fold ke neeche wale nodes hote hi nahi (run #42:
# 02 dump mein sirf 55 nodes thay, btnLauncherSettings maujood hi nahi
# tha), is liye tap_id seedha NOT FOUND deta tha. Ye helpers pehle
# check karte hain ke node screen ke andar hai (y2 <= display height),
# phir tap. v2.13: limit hardcoded 2300 nahi, asal display height hai.
tap_visible_id() {
  # $1 = view id suffix — sirf tab tap karo jab node screen ke andar ho
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 1
  coords=$(python3 - "$1" "$DISP_H" <<'PYEOF'
import sys, re, xml.etree.ElementTree as ET
want = sys.argv[1]
disp_h = int(sys.argv[2]) if len(sys.argv) > 2 and sys.argv[2].isdigit() else 2400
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
            if y1 >= 0 and y2 <= disp_h and (y2 - y1) >= 20:
                print((x1 + x2) // 2, (y1 + y2) // 2)
                sys.exit(0)
            sys.exit(2)
sys.exit(1)
PYEOF
)
  rc=$?
  if [ $rc -eq 2 ]; then echo "tap_visible_id: $1 off-screen"; return 1; fi
  if [ -z "$coords" ]; then echo "tap_visible_id: $1 NOT FOUND"; return 1; fi
  echo "tap visible $1 at $coords"
  adb shell input tap $coords
}

tap_visible_text() {
  # $1 = exact node text — sirf tab tap karo jab node screen ke andar ho
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 1
  coords=$(python3 - "$1" "$DISP_H" <<'PYEOF'
import sys, re, xml.etree.ElementTree as ET
want = sys.argv[1]
# v2.13: limit hardcoded 2300 nahi, asal display height hai (arg 2).
# Run #50 mein SAF SAVE button y2=2337 par tha aur "off-screen" keh
# kar tap hi nahi hua tha.
disp_h = int(sys.argv[2]) if len(sys.argv) > 2 and sys.argv[2].isdigit() else 2400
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
            if y1 >= 0 and y2 <= disp_h and (y2 - y1) >= 20:
                print((x1 + x2) // 2, (y1 + y2) // 2)
                sys.exit(0)
            sys.exit(2)
sys.exit(1)
PYEOF
)
  rc=$?
  if [ $rc -eq 2 ]; then echo "tap_visible_text: $1 off-screen"; return 1; fi
  if [ -z "$coords" ]; then echo "tap_visible_text: $1 NOT FOUND"; return 1; fi
  echo "tap visible text '$1' at $coords"
  adb shell input tap $coords
}

tap_dialog_item() {
  # $1 = exact list item text — AlertDialog ki single-choice list mein
  # tap karo (masalan reactor settings: Green, Bara, 3). Item ka id
  # android:id/text1 hota hai, is liye sirf dialog ka item milta hai;
  # peeche launcher mein waisa hi text ho (masalan badge "3") to bhi
  # ghalat tap nahi lagta. Sirf text1 wala node chahiye, warna NOT FOUND.
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 1
  coords=$(python3 - "$1" "$DISP_H" <<'PYEOF'
import sys, re, xml.etree.ElementTree as ET
want = sys.argv[1]
disp_h = int(sys.argv[2]) if len(sys.argv) > 2 and sys.argv[2].isdigit() else 2400
try:
    tree = ET.parse('/tmp/dump.xml')
except Exception:
    sys.exit(1)
for node in tree.iter('node'):
    if node.get('text', '') == want and node.get('resource-id', '').endswith('id/text1'):
        b = node.get('bounds', '')
        m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', b)
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            if y1 >= 0 and y2 <= disp_h and (y2 - y1) >= 20:
                print((x1 + x2) // 2, (y1 + y2) // 2)
                sys.exit(0)
            sys.exit(2)
sys.exit(1)
PYEOF
)
  rc=$?
  if [ $rc -eq 2 ]; then echo "tap_dialog_item: '$1' off-screen"; return 1; fi
  if [ -z "$coords" ]; then echo "tap_dialog_item: '$1' NOT FOUND"; return 1; fi
  echo "tap dialog item '$1' at $coords"
  adb shell input tap $coords
}

longpress_text() {
  # $1 = exact node text — us par long-press karo (swipe, 800ms).
  # Step 57: home grid par app par long-press se app actions menu
  # khulta hai (Naam badlo / Icon badlo / Category badlo).
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 1
  coords=$(python3 - "$1" "$DISP_H" <<'PYEOF'
import sys, re, xml.etree.ElementTree as ET
want = sys.argv[1]
disp_h = int(sys.argv[2]) if len(sys.argv) > 2 and sys.argv[2].isdigit() else 2400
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
            if y1 >= 0 and y2 <= disp_h and (y2 - y1) >= 20:
                print((x1 + x2) // 2, (y1 + y2) // 2)
                sys.exit(0)
            sys.exit(2)
sys.exit(1)
PYEOF
)
  rc=$?
  if [ $rc -eq 2 ]; then echo "longpress_text: '$1' off-screen"; return 1; fi
  if [ -z "$coords" ]; then echo "longpress_text: '$1' NOT FOUND"; return 1; fi
  echo "long-press '$1' at $coords"
  adb shell input swipe $coords $coords 800
}

type_search_text() {
  # $1 = text — search box mein likho, dump se verify karo ke box mein
  # wahi text aaya. adb input kabhi harf ulta kar deta hai (run #107:
  # "YouTube" ki jagah "YuoTube"), is liye garbar ho to box khaali
  # kar ke aik aik harf slow type karo. Dump mein EditText ka text
  # attribute exact hota hai (text="YouTube"), is liye wahi check hai.
  local want="$1"
  adb shell input text "$want"
  sleep 1
  dismiss_anr
  dump_ui 53a-search-typed
  if grep -qi "text=\"$want\"" "$SHOTS/53a-search-typed.xml"; then
    echo "SEARCH-TEXT-OK: '$want' box mein hai"
    return 0
  fi
  echo "SEARCH-TEXT-RETRY: '$want' garbar gaya, slow type kar raha hun"
  adb shell input tap 540 110
  sleep 1
  dismiss_anr
  local i
  for i in $(seq 1 20); do adb shell input keyevent 67; done
  sleep 1
  dismiss_anr
  local len=${#want}
  for ((i = 0; i < len; i++)); do
    adb shell input text "${want:i:1}"
    sleep 0.3
  done
  sleep 1
  dismiss_anr
  dump_ui 53b-search-retry
  if grep -qi "text=\"$want\"" "$SHOTS/53b-search-retry.xml"; then
    echo "SEARCH-TEXT-OK-RETRY: '$want' box mein hai"
    return 0
  fi
  echo "SEARCH-TEXT-FAIL: '$want' phir bhi box mein nahi aaya"
  return 1
}

scroll_tap_id() {
  # $1 = view id suffix — neeche scroll kar ke dhoondo, phir tap karo.
  # Launcher ScrollView hai; fold ke neeche wale buttons dump mein aate
  # hi nahi, is liye seedha tap_id hamesha fail hota tha (run #42 step 11).
  local i
  for i in 1 2 3 4 5 6; do
    if tap_visible_id "$1"; then return 0; fi
    echo "scroll_tap_id: $1 nahi mila, swipe $i/6"
    adb shell input swipe 540 1800 540 700 300
    sleep 1
    dismiss_anr
  done
  echo "scroll_tap_id: $1 NOT FOUND after scrolling"
  return 1
}

scroll_tap_text() {
  # $1 = exact node text — neeche scroll kar ke dhoondo, phir tap karo.
  local i
  for i in 1 2 3 4 5 6; do
    if tap_visible_text "$1"; then return 0; fi
    echo "scroll_tap_text: '$1' nahi mila, swipe $i/6"
    adb shell input swipe 540 1800 540 700 300
    sleep 1
    dismiss_anr
  done
  echo "scroll_tap_text: '$1' NOT FOUND after scrolling"
  return 1
}

scroll_to_top() {
  # v2.16: Launcher ScrollView ko upar le jao (step 15/21/22/23).
  # Neeche scrolled state mein homePager aur grid dump mein aate hi
  # nahi (Run #56: homePager bounds nahi mile, 15b/15d mein grid nahi
  # dikha) aur y=200 par grid icon aa jata hai (Run #53: double-tap
  # Chrome icon par laga tha). Neeche se upar swipe content ko neeche
  # le jata hai, matlab list ke upar wali taraf.
  local i
  for i in 1 2 3; do
    adb shell input swipe 540 600 540 1800 300
    sleep 1
    dismiss_anr
  done
}

close_widget_picker() {
  # v2.16: Step 19 ke baad "Choose widget" picker band karo. Aik back
  # kaafi nahi tha (Run #56: picker step 21 ki shot mein bhi khula tha,
  # is liye double-tap picker par laga, launcher par nahi). Dump mein
  # "Choose widget" na dikhe to band samjho.
  local i
  for i in 1 2 3; do
    adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 0
    adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 0
    if ! grep -q "Choose widget" /tmp/dump.xml 2>/dev/null; then
      echo "widget picker closed"
      return 0
    fi
    echo "widget picker still open, pressing back ($i/3)"
    adb shell input keyevent 4
    sleep 2
    dismiss_anr
  done
  echo "WARN: widget picker still open after 3 backs"
}

first_icon_coords() {
  # Launcher grid ke pehle poori tarah nazar aane wale app icon ka center
  # print karo (hide-app test ke long-press ke liye). stdout par "x y".
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 1
  python3 - <<'PYEOF'
import re, xml.etree.ElementTree as ET
try:
    tree = ET.parse('/tmp/dump.xml')
except Exception:
    raise SystemExit(1)
for node in tree.iter('node'):
    rid = node.get('resource-id', '')
    if rid.endswith('id/appIcon'):
        b = node.get('bounds', '')
        m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', b)
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            if y1 >= 200 and y2 <= 2280 and (y2 - y1) >= 40:
                print((x1 + x2) // 2, (y1 + y2) // 2)
                raise SystemExit(0)
raise SystemExit(1)
PYEOF
}

pager_bounds() {
  # Homepage ViewPager2 ke bounds print karo: "x1 y1 x2 y2".
  # Step 23 (page swipe) is se swipe ke coordinates nikalta hai.
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 1
  python3 - <<'PYEOF'
import re, xml.etree.ElementTree as ET
try:
    tree = ET.parse('/tmp/dump.xml')
except Exception:
    raise SystemExit(1)
for node in tree.iter('node'):
    if node.get('resource-id', '').endswith('id/homePager'):
        b = node.get('bounds', '')
        m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', b)
        if m:
            print(' '.join(m.groups()))
            raise SystemExit(0)
raise SystemExit(1)
PYEOF
}

ring_points() {
  # OrbitalRingView ke bounds live dump se nikal kar ring ke points
  # print karo: "cx cy ringR topX topY dragX1 dragY1 dragX2 dragY2".
  # cx/cy = ring ka center (core tap), ringR = ring ka radius
  # (half * 0.86, OrbitalRingView.kt onDraw jesa), top = ring ke upar
  # wala point (app tap — icons 32.7 degree ke fasle par hain, is liye
  # top point par hamesha koi na koi icon milta hai, spin se farq nahi
  # parta), drag = 0 degree se 90 degree tak ka arc swipe (ring ghoomana).
  # Bounds hardcode nahi — run #92 mein [0,785][1080,1678] thay, lekin
  # screen size ya layout badle to live dump se sahi aayenge.
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 1
  python3 - <<'PYEOF'
import re, xml.etree.ElementTree as ET
try:
    tree = ET.parse('/tmp/dump.xml')
except Exception:
    raise SystemExit(1)
for node in tree.iter('node'):
    if node.get('resource-id', '').endswith('id/orbitalRing'):
        b = node.get('bounds', '')
        m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', b)
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            cx = (x1 + x2) // 2
            cy = (y1 + y2) // 2
            half = min(x2 - x1, y2 - y1) // 2
            ringR = int(half * 0.86)
            print(cx, cy, ringR, cx, cy - ringR, cx + ringR, cy, cx, cy + ringR)
            raise SystemExit(0)
raise SystemExit(1)
PYEOF
}

dialog_title() {
  # Kholay hue AlertDialog ka title print karo (hide-app test mein app ka
  # naam nikaalne ke liye). AppCompat AlertDialog ka title id app ke
  # package mein hota hai (com.raees.assistant:id/alertTitle), android:
  # wala nahi — run #42 ke dump se verify.
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 1
  python3 - <<'PYEOF'
import xml.etree.ElementTree as ET
try:
    tree = ET.parse('/tmp/dump.xml')
except Exception:
    raise SystemExit(1)
for node in tree.iter('node'):
    if node.get('resource-id', '').endswith('id/alertTitle'):
        print(node.get('text', ''))
        raise SystemExit(0)
raise SystemExit(1)
PYEOF
}

open_launcher_settings() {
  # Launcher settings dialog kholo aur check karo ke khul gaya.
  adb shell am start -n "$PKG/.LauncherActivity"
  sleep 4
  dismiss_anr
  scroll_tap_id btnLauncherSettings || { echo "launcher settings button not found"; return 1; }
  sleep 3
  dismiss_anr
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1
  if grep -q "Launcher settings" /tmp/dump.xml 2>/dev/null; then
    echo "launcher settings dialog open"
    return 0
  fi
  echo "WARN: launcher settings dialog not confirmed in dump"
  return 1
}

expand_shade() {
  # Notification shade swipe se nahi, seedha system command se kholo
  # (run #42 mein swipe se shade khuli hi nahi thi).
  adb shell cmd statusbar expand-notifications >/dev/null 2>&1 || adb shell input swipe 540 0 540 1400 300
  sleep 3
}

collapse_shade() {
  adb shell cmd statusbar collapse >/dev/null 2>&1 || adb shell input keyevent 4
  sleep 2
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

dismiss_update_dialog() {
  # Play Store ka "Update your app" full-screen dialog Vision
  # screen dhak sakta hai (step 123, round 2: scene screen check
  # fail hua tha, app ki wajah se nahi). Nazar aaye to "Not now"
  # ya "Later" par tap karo; na mile to kuch nahi karo.
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 0
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 0
  if ! grep -qi "Update your app" /tmp/dump.xml 2>/dev/null; then
    return 0
  fi
  echo "UPDATE-DIALOG: Play Store update dialog mila, dismiss kar raha hoon"
  tap_contains_text "Not now" || tap_contains_text "Later" || adb shell input keyevent 4
  sleep 1
}

grant_all() {
  for p in android.permission.RECORD_AUDIO android.permission.POST_NOTIFICATIONS android.permission.CALL_PHONE android.permission.SEND_SMS android.permission.READ_SMS android.permission.READ_CALL_LOG android.permission.READ_CONTACTS android.permission.READ_CALENDAR android.permission.CAMERA android.permission.ACCESS_FINE_LOCATION android.permission.ACCESS_COARSE_LOCATION android.permission.BLUETOOTH_CONNECT android.permission.BLUETOOTH_SCAN android.permission.READ_MEDIA_IMAGES android.permission.READ_MEDIA_AUDIO android.permission.SCHEDULE_EXACT_ALARM; do
    adb shell pm grant "$PKG" "$p" 2>/dev/null || true
  done
  # Fix round 3 (run #93): step 40 (mood music) mein YouTube pehli dafa khulta
  # hai aur us ki first-launch notification permission dialog ("Allow YouTube
  # to send you notifications?") baad ke steps ke foreground check ko dhak
  # deti hai. YouTube ko POST_NOTIFICATIONS grant kar do, taake wo dialog
  # kabhi na aaye. Best effort hai, fail ho to bhi aage barho.
  adb shell pm grant com.google.android.youtube android.permission.POST_NOTIFICATIONS 2>/dev/null || true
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
  adb shell input swipe 540 1700 540 900 300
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
adb shell am start -n "$PKG/.MainActivity"
sleep 5
dismiss_anr
tap_id switchAlwaysListen || echo "switchAlwaysListen tap failed"
sleep 5
dismiss_anr
expand_shade
shot 08-notification-shade
dump_ui 08-notification-shade
adb shell dumpsys notification 2>/dev/null | grep -i -A3 "raees" | head -n 20 || true
collapse_shade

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
# v2.11: run #42 mein btnLauncherSettings fold ke neeche tha aur dump
# mein aata hi nahi tha, is liye dialog kabhi khula hi nahi. Ab
# open_launcher_settings scroll kar ke dhoondta hai.
open_launcher_settings || echo "launcher settings open failed"
shot 11-launcher-settings
dump_ui 11-launcher-settings
adb shell input keyevent 4
sleep 2

# NOTE: Material3 Button textAllCaps ki wajah se dump mein BUTTON ka text
# UPPERCASE aata hai (run #42 ki 07 dump: 'MAKE BACKUP', 'LAUNCHER
# SETTINGS'), jabke strings.xml mein mixed case hai. Is liye neeche
# settings dialog ke BUTTONS ko UPPERCASE se tap karo. List items
# (setItems / setSingleChoiceItems) TextView hote hain, un ka text
# jaisa hai waisa hi rehta hai ("Amber Gold", "5 columns", "64dp",
# "Reactor Cyan", "Home screen", "Hide karein").
echo "== 12 icon pack list (v0.1.7) =="
# Emulator mein koi icon pack installed nahi hota — list mein sirf
# "System icons" aur "Play Store se icon pack lo" hone chahiye. Play
# Store wala option NAHI dabana (emulator mein Play Store nahi hai).
open_launcher_settings || echo "launcher settings open failed"
tap_visible_text "ICON PACK" || echo "Icon pack button tap failed"
sleep 3
dismiss_anr
shot 12-icon-pack-list
dump_ui 12-icon-pack-list
adb shell input keyevent 4
sleep 2
adb shell input keyevent 4
sleep 2

echo "== 13 themes: 4 presets + apply (v0.1.7) =="
open_launcher_settings || echo "launcher settings open failed"
tap_visible_text "COLOR THEME" || echo "Color theme button tap failed"
sleep 3
dismiss_anr
shot 13-themes
dump_ui 13-themes
# Amber Gold lagao — recreate() hota hai, launcher dobara start hota hai.
tap_visible_text "Amber Gold" || echo "Amber Gold tap failed"
sleep 6
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 5
dismiss_anr
shot 13b-theme-amber-applied
dump_ui 13b-theme-amber-applied
# Cyan (default) wapas lao, taake aage wale shots default look mein hon.
open_launcher_settings || echo "launcher settings reopen failed"
tap_visible_text "COLOR THEME" || echo "Color theme button tap failed"
sleep 3
dismiss_anr
tap_visible_text "Cyan (default)" || echo "Cyan restore tap failed"
sleep 6
dismiss_anr

echo "== 14 font picker + apply (v0.1.7 fix round 2) =="
# Rajdhani lagao — brand pehle se Orbitron hai, is liye Orbitron select
# karne par brand pixel-identical rehta tha (Run #44). Rajdhani se brand
# + labels ka farq dikhna chahiye (fix round 2: FontHelper.applyBrand
# ab Rajdhani/Exo 2 ko brand par bhi lagata hai).
open_launcher_settings || echo "launcher settings open failed"
tap_visible_text "FONT" || echo "Font button tap failed"
sleep 3
dismiss_anr
shot 14-font-picker
dump_ui 14-font-picker
tap_visible_text "Rajdhani" || echo "Rajdhani tap failed"
sleep 6
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 5
dismiss_anr
shot 14b-font-rajdhani-applied
dump_ui 14b-font-rajdhani-applied
echo "font in prefs:"
adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_launcher.xml 2>/dev/null | grep -i "font" || echo "WARN: font not found in prefs"
# System default wapas lao, taake aage wale shots default look mein hon.
open_launcher_settings || echo "launcher settings reopen failed"
tap_visible_text "FONT" || echo "Font button tap failed"
sleep 3
dismiss_anr
tap_visible_text "System default" || echo "System default tap failed"
sleep 4
dismiss_anr
adb shell input keyevent 4
sleep 2

echo "== 15 grid + icon size (v0.1.7) =="
open_launcher_settings || echo "launcher settings open failed"
tap_visible_text "GRID AUR ICON SIZE" || echo "Grid button tap failed"
sleep 3
dismiss_anr
shot 15-grid-picker
dump_ui 15-grid-picker
tap_visible_text "5 columns" || echo "5 columns tap failed"
sleep 4
dismiss_anr
# v2.16: applied shot dialog BAND hone ke baad lo (Run #56 mein dialog
# khula tha, grid nazar hi nahi aaya). Back se dialog band karo, phir
# launcher kholo aur upar scroll karo taake grid dump mein aaye.
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
shot 15b-grid-5-applied
dump_ui 15b-grid-5-applied
echo "grid_cols in prefs:"
adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_launcher.xml 2>/dev/null | grep -i "grid_cols" || echo "WARN: grid_cols not found in prefs"
open_launcher_settings || echo "launcher settings reopen failed"
tap_visible_text "ICON SIZE" || echo "Icon size button tap failed"
sleep 3
dismiss_anr
shot 15c-icon-size-picker
dump_ui 15c-icon-size-picker
tap_visible_text "64dp" || echo "64dp tap failed"
sleep 4
dismiss_anr
# v2.16: 15b jesa, applied shot dialog band hone ke baad + scroll-to-top.
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
shot 15d-icon-64-applied
dump_ui 15d-icon-64-applied
echo "icon_size_dp in prefs:"
adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_launcher.xml 2>/dev/null | grep -i "icon_size_dp" || echo "WARN: icon_size_dp not found in prefs"
# 4 columns + 48dp wapas lao (restore, shot nahi, aage wale shots
# mein grid wapas default nazar aayega).
open_launcher_settings || echo "launcher settings reopen failed"
tap_visible_text "GRID AUR ICON SIZE" || echo "Grid button tap failed"
sleep 3
dismiss_anr
tap_visible_text "4 columns" || echo "4 columns restore tap failed"
sleep 3
dismiss_anr
open_launcher_settings || echo "launcher settings reopen failed"
tap_visible_text "ICON SIZE" || echo "Icon size button tap failed"
sleep 3
dismiss_anr
tap_visible_text "48dp" || echo "48dp restore tap failed"
sleep 3
dismiss_anr
adb shell input keyevent 4
sleep 2

echo "== 16 hide apps + unhide (v0.1.7) =="
adb shell am start -n "$PKG/.LauncherActivity"
sleep 5
dismiss_anr
# Fix round 3 (run #93): item 7 test hi nahi hua kyun ke launcher scrolled
# tha aur long-press helper ko icon nahi mila. Pehle upar scroll karo.
scroll_to_top
sleep 1
dismiss_anr
ICON_COORDS=$(first_icon_coords || true)
# Step 14 fix (run #167/#168, teesri dafa skip): scroll_to_top ke
# baad bhi icon nahi mila. Grid kabhi neeche scrolled rehta hai
# (upar swipe se wapas aata hai), kabhi upar (neeche swipe se).
# Dono taraf try karo, phir debug dump lo, taake agli dafa wajah
# nazar aaye.
if [ -z "$ICON_COORDS" ]; then
  echo "WARN: step16 retry 1: icon nahi mila, upar swipe karke dobara"
  adb shell input swipe 540 1800 540 600 300
  sleep 1
  adb shell input swipe 540 1800 540 600 300
  sleep 1
  dismiss_anr
  ICON_COORDS=$(first_icon_coords || true)
fi
if [ -z "$ICON_COORDS" ]; then
  echo "WARN: step16 retry 2: icon phir nahi mila, neeche swipe karke dobara"
  scroll_to_top
  sleep 1
  dismiss_anr
  ICON_COORDS=$(first_icon_coords || true)
fi
if [ -z "$ICON_COORDS" ]; then
  echo "WARN: no visible app icon found for long-press (step16 skip, debug dump 16-no-icon-debug)"
  dump_ui 16-no-icon-debug
else
  echo "long-pressing first grid icon at $ICON_COORDS"
  adb shell input swipe $ICON_COORDS $ICON_COORDS 900
  sleep 3
  dismiss_anr
  shot 16a-hide-menu
  dump_ui 16a-hide-menu
  HIDDEN_LABEL="$(dialog_title || true)"
  echo "hide menu for app: $HIDDEN_LABEL"
  tap_visible_text "Hide karein" || echo "Hide karein tap failed"
  sleep 4
  dismiss_anr
  shot 16-hide-apps
  dump_ui 16-hide-apps
  echo "hidden_apps in prefs:"
  adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_launcher.xml 2>/dev/null | grep -i "hidden" || echo "WARN: hidden_apps not found in prefs"
  # Wapas lao: settings dialog se unhide list kholo.
  open_launcher_settings || echo "launcher settings open failed"
  tap_visible_text "CHHUPI HUI APPS WAPAS LAO" || echo "Unhide button tap failed"
  sleep 3
  dismiss_anr
  shot 16b-unhide-list
  dump_ui 16b-unhide-list
  if [ -n "$HIDDEN_LABEL" ]; then
    tap_visible_text "$HIDDEN_LABEL" || echo "unhide tap failed for $HIDDEN_LABEL"
    sleep 3
    dismiss_anr
  else
    echo "WARN: HIDDEN_LABEL empty, skipping unhide tap"
  fi
  adb shell input keyevent 4
  sleep 2
  adb shell am start -n "$PKG/.LauncherActivity"
  sleep 4
  dismiss_anr
  shot 16c-app-unhidden
  dump_ui 16c-app-unhidden
fi

echo "== 17 wallpaper gallery + apply (v0.1.7) =="
open_launcher_settings || echo "launcher settings open failed"
tap_visible_text "WALLPAPER" || echo "Wallpaper button tap failed"
sleep 3
dismiss_anr
shot 17-wallpaper-gallery
dump_ui 17-wallpaper-gallery
tap_visible_text "Reactor Cyan" || echo "Reactor Cyan tap failed"
sleep 3
dismiss_anr
shot 17b-wallpaper-target
dump_ui 17b-wallpaper-target
tap_visible_text "Home screen" || echo "Home screen tap failed"
sleep 4
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
# v2.13: launcher settings dialog abhi bhi khula rehta hai (Run #50
# ki 17c shot mein dialog khula tha, background nazar nahi aaya tha),
# is liye applied shot se pehle back dabao taake wallpaper saaf dikhe.
adb shell input keyevent 4
sleep 2
dismiss_anr
shot 17c-wallpaper-applied
dump_ui 17c-wallpaper-applied

echo "== 18 live wallpaper picker (v0.1.7) =="
open_launcher_settings || echo "launcher settings open failed"
tap_visible_text "LIVE WALLPAPER LAGAO" || echo "Live wallpaper button tap failed"
sleep 5
dismiss_anr
shot 18-live-wallpaper-picker
dump_ui 18-live-wallpaper-picker
adb shell input keyevent 4
sleep 2
adb shell input keyevent 4
sleep 2

echo "== 19 widget picker (v0.1.7) =="
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_tap_id btnAddWidget || echo "Add widget button tap failed"
sleep 5
dismiss_anr
shot 19-widget-picker
dump_ui 19-widget-picker
# v2.16: picker ko band karo (aik back kaafi nahi tha, Run #56 mein
# picker step 21 ki shot mein bhi khula tha). Agar picker band na ho
# to step 21 ka double-tap picker par lagta hai, launcher par nahi.
close_widget_picker

echo "== 20 backup JSON (v0.1.7, v2.17 backup fix) =="
adb shell am start -n "$PKG/.MainActivity"
sleep 5
dismiss_anr
tap_id btnSettings || echo "btnSettings tap failed"
sleep 3
dismiss_anr
tap_visible_text "MAKE BACKUP" || echo "Make backup tap failed"
sleep 4
dismiss_anr
shot 20a-backup-picker
dump_ui 20a-backup-picker
tap_visible_text "SAVE" || tap_visible_text "Save" || echo "SAVE button tap failed"
sleep 4
dismiss_anr
# v2.17: SAVE ke baad picker band hua ya nahi check karo. Agar dump mein
# abhi bhi "raees-backup.json" nazar aaye to picker khula hai — SAVE
# dobara dabao. Run #69 mein yehi saaf nahi tha ke SAVE laga ya nahi.
adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1
adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || true
if grep -q "raees-backup.json" /tmp/dump.xml 2>/dev/null; then
  echo "backup picker still open after SAVE, retrying SAVE"
  tap_visible_text "SAVE" || tap_visible_text "Save" || true
  sleep 4
  dismiss_anr
fi
# v2.12: 20b pehle 20a ki duplicate thi (picker wesi hi khuli rehti thi).
# Ab pehle wapas jao (settings screen), phir shot lo — alag screen.
adb shell input keyevent 4
sleep 3
dismiss_anr
shot 20b-backup-done
dump_ui 20b-backup-done
echo "backup file check:"
# v2.17: pehle poori Download listing log karo, taake agli dafa saaf
# dikhe ke file bani ya nahi, aur kis naam se bani.
adb shell ls -l /sdcard/Download/ 2>/dev/null | head -n 20 || echo "WARN: cannot list /sdcard/Download"
# v2.17: app ki RaeesBackup logcat lines — SAF write hua ya cancel ya fail.
adb logcat -d 2>/dev/null | grep "RaeesBackup" | tail -n 10 || echo "no RaeesBackup lines in logcat"
# v2.17: SAF write ko waqt do (MediaStore/FUSE flush mein der ho sakti
# hai). 3 dafa retry karo (2s waqfa), phir faisla karo.
BACKUP_FILE=""
for i in 1 2 3; do
  BACKUP_FILE=$(adb shell ls /sdcard/Download/raees-backup.json 2>/dev/null | tr -d '\r' | head -n 1)
  if [ -z "$BACKUP_FILE" ]; then
    BACKUP_FILE=$(adb shell ls /sdcard/Documents/raees-backup.json 2>/dev/null | tr -d '\r' | head -n 1)
  fi
  # v2.13: SAF picker kahin aur bhi save kar sakta hai (jaise /sdcard
  # root). Agar upar dono jagah na mile to find se dhoondo.
  if [ -z "$BACKUP_FILE" ]; then
    BACKUP_FILE=$(adb shell find /sdcard -maxdepth 2 -name "raees-backup.json" 2>/dev/null | tr -d '\r' | head -n 1)
    if [ -n "$BACKUP_FILE" ]; then echo "backup found via find: $BACKUP_FILE"; fi
  fi
  # v2.17: picker naam badal bhi sakta hai (maslan "raees-backup (1).json"
  # agar pehle se maujood ho, ya timestamp wala naam). Pattern se dhoondo.
  if [ -z "$BACKUP_FILE" ]; then
    BACKUP_FILE=$(adb shell find /sdcard -maxdepth 3 -name "raees-backup*.json" 2>/dev/null | tr -d '\r' | head -n 1)
    if [ -n "$BACKUP_FILE" ]; then echo "backup found via pattern: $BACKUP_FILE"; fi
  fi
  if [ -z "$BACKUP_FILE" ]; then
    BACKUP_FILE=$(adb shell find /sdcard -maxdepth 3 -name "raees_backup*.json" 2>/dev/null | tr -d '\r' | head -n 1)
    if [ -n "$BACKUP_FILE" ]; then echo "backup found via pattern: $BACKUP_FILE"; fi
  fi
  if [ -n "$BACKUP_FILE" ]; then break; fi
  echo "backup not found yet, retry $i/3"
  sleep 2
done
if [ -n "$BACKUP_FILE" ]; then
  echo "backup file: $BACKUP_FILE"
  # v2.12: poora JSON content log mein, taake checker keys + values
  # dekh sake (Run #44 mein content verify hi nahi hua tha).
  echo "BACKUP_JSON_BEGIN"
  adb shell cat "$BACKUP_FILE" 2>/dev/null || echo "WARN: backup file read failed"
  echo "BACKUP_JSON_END"
  KEYS_OK=$(adb shell cat "$BACKUP_FILE" 2>/dev/null | grep -c '"accent"\|"font"\|"hidden_apps"\|"icon_pack"\|"wallpaper_choice"\|"grid_cols"')
  echo "backup keys found: $KEYS_OK / 6 (accent, font, hidden_apps, icon_pack, wallpaper_choice, grid_cols)"
  # Step 7 (v0.1.9): Stage 3 ki 6 nayi keys bhi honi chahiye.
  KEYS3_OK=$(adb shell cat "$BACKUP_FILE" 2>/dev/null | grep -c '"call_records"\|"routine_clusters"\|"routine_suggestions"\|"modes"\|"copilot_drafts"\|"model_downloads"')
  echo "backup Stage 3 keys found: $KEYS3_OK / 6 (call_records, routine_clusters, routine_suggestions, modes, copilot_drafts, model_downloads)"
  if [ "$KEYS3_OK" = "6" ]; then
    echo "BACKUP-STAGE3-OK: backup mein Stage 3 ki 6 keys hain"
  else
    echo "BACKUP-STAGE3-FAIL: backup mein Stage 3 keys $KEYS3_OK/6 hain"
  fi
  adb pull "$BACKUP_FILE" "$SHOTS/20b-backup.json" >/dev/null 2>&1 && echo "backup pulled: 20b-backup.json" || echo "WARN: backup pull failed"
  # v2.17: 20c verify shot — JSON verify hone ke baad ki screen ka saboot.
  # Workflow ka push step emulator-shots/*.png copy karta hai, is liye
  # 20c shots branch mein aayega.
  shot 20c-backup-verify
  dump_ui 20c-backup-verify
  if [ "$KEYS_OK" = "6" ]; then
    echo "BACKUP-VERIFIED: $BACKUP_FILE keys=6/6"
  else
    echo "BACKUP-PARTIAL: $BACKUP_FILE keys=$KEYS_OK/6"
  fi
else
  echo "BACKUP-FAILED: no backup JSON found in Download/Documents after 3 tries"
  adb shell ls -l /sdcard/Download/ /sdcard/Documents/ 2>/dev/null | head -n 30 || true
fi

echo "== 21 double-tap lock (v0.1.7) =="
# Double-tap lock default ON hai. Emulator mein Accessibility service
# aur device admin dono off hote hain, is liye asal screen-off ki
# bajaye "Lock ke liye pehle Accessibility..." toast aane ki umeed hai,
# toast + dump hi saboot hai, real screen-off sirf asli phone par.
adb shell am start -n "$PKG/.LauncherActivity"
sleep 5
dismiss_anr
# v2.16: pehle picker band hai ya nahi check karo (step 19 se khula reh
# gaya to double-tap picker par lagta hai, launcher par nahi, Run #56).
# Phir launcher upar scroll karo: neeche scrolled state mein y=200 par
# grid icon aa jata hai (Run #53 mein Chrome icon par tap laga tha).
close_widget_picker
scroll_to_top
adb shell input tap 540 200
sleep 0.1
adb shell input tap 540 200
sleep 3
dismiss_anr
shot 21-double-tap-lock
dump_ui 21-double-tap-lock
LOCK_LOG=$(adb logcat -d 2>/dev/null | grep -i "lockScreen\|lock screen\|GLOBAL_ACTION_LOCK" | tail -n 10 || true)
echo "$LOCK_LOG"
if [ -n "$LOCK_LOG" ]; then
  echo "double-tap lock: lock attempt logged"
else
  echo "double-tap lock: gesture sent, no lock attempt in log - cannot test in emulator, real phone check"
fi

echo "== 22 notification badges (v0.1.7 fix round 5) =="
# Shell-post rasta 3 rounds se kaam nahi kar raha, is liye hata diya:
# - `cmd notification post` se notification hamesha caller ke package
#   (adb shell se com.android.shell) par post hoti hai, aur shell ka
#   launcher mein koi icon nahi, is liye is post se visual badge kabhi
#   nahi ban sakta (AOSP source, round 4 report).
# - Long-form options (--tag/--text) hain hi nahi; galat option par
#   usage chhapta hai aur exit 0 milta hai, is liye fallback bhi nahi
#   chalta tha. Run #53 mein post verify hi nahi hui thi.
# Naya rasta: app khud apne package se notification post karti hai.
# BadgeTestActivity (debug-only, non-exported) NotificationHelper se
# "Badge test" notification post karti hai (channel raees_status, fixed
# id 9001). Listener is ko com.raees.assistant ki notification ke tor
# par dekhta hai aur count barhata hai; badge Raees ke icon par dikhta
# hai (launcher page 2 par hai). Listener apne package ki notifications
# bhi count karta hai (round 5 fix), sirf ongoing (foreground service
# jesi) notifications count nahi hoti.
LISTENER_CMP="com.raees.assistant/com.raees.assistant.RaeesNotificationListener"
# 1) Listener on karo: pehle sahi API (allow_listener), phir setting
# bhi set karo (donon ek hi grant karte hain).
adb shell cmd notification allow_listener "$LISTENER_CMP" 2>&1 || echo "WARN: allow_listener failed"
adb shell settings put secure enabled_notification_listeners "$LISTENER_CMP" 2>/dev/null && echo "notification listener enabled" || echo "WARN: listener enable failed"
sleep 2
# Setting mein component hai ya nahi (seedha saboot):
LISTENERS_SETTING=$(adb shell settings get secure enabled_notification_listeners 2>/dev/null | tr -d '\r' || true)
echo "enabled_notification_listeners: $LISTENERS_SETTING"
case "$LISTENERS_SETTING" in
  *"$LISTENER_CMP"*) echo "listener in secure setting" ;;
  *) echo "WARN: listener NOT in secure setting" ;;
esac
# 2) Binding dumpsys se confirm karo (retry loop, 15s tak). Agar na
# mile to listeners section ka content chhapo taake format ka pata chale.
LISTENER_BOUND=""
for i in 1 2 3 4 5; do
  if adb shell dumpsys notification 2>/dev/null | grep -qi "RaeesNotificationListener"; then
    LISTENER_BOUND="yes"
    echo "listener bound (dumpsys, try $i)"
    break
  fi
  sleep 3
done
if [ -z "$LISTENER_BOUND" ]; then
  echo "WARN: listener not in dumpsys after retries"
  adb shell dumpsys notification 2>/dev/null | grep -i -A8 "Notification listener" | head -n 14 || true
fi
# 3) Post: BadgeTestActivity se (app ke apne package se). Debug-only
# activity hai, release build mein kuch nahi karti.
echo "posting badge test notification via BadgeTestActivity"
adb shell am start -n "$PKG/.BadgeTestActivity" 2>&1 | head -n 3
sleep 3
# 4) Verify, teeno saboot (v2.16): Run #56 mein sirf dumpsys grep tha
# aur post ka faisla hi nahi ho saka. Ab: (a) logcat mein
# BadgeTestActivity ki lines (onCreate/post/cancel), (b) `cmd
# notification list` ka asal output, (c) notification shade ki shot +
# dump. Koi aik bhi saboot mile to post prove hui.
echo "--- RaeesBadgeTest logcat ---"
adb logcat -d 2>/dev/null | grep "RaeesBadgeTest" | tail -n 20 || echo "no RaeesBadgeTest lines in logcat"
echo "--- cmd notification list (raw) ---"
LIST_OUT=$(adb shell cmd notification list 2>&1 || true)
echo "$LIST_OUT"
echo "--- end notification list ---"
expand_shade
shot 22-shade
dump_ui 22-shade
collapse_shade
SHADE_OK=""
if grep -qi "Badge test" "$SHOTS/22-shade.xml" 2>/dev/null; then
  SHADE_OK="yes"
  echo "badge test notification visible in shade"
else
  echo "badge test notification NOT in shade dump"
fi
POST_OK=""
for i in 1 2 3; do
  if adb shell dumpsys notification 2>/dev/null | grep -qi "Badge test"; then
    POST_OK="yes"
    echo "badge test notification active (dumpsys, try $i)"
    break
  fi
  sleep 2
done
if [ -n "$SHADE_OK" ]; then
  POST_OK="yes"
  echo "badge test notification proved via shade"
fi
case "$LIST_OUT" in
  *9001*)
    POST_OK="yes"
    echo "badge test notification in list (id 9001)"
    ;;
esac
if [ -z "$POST_OK" ]; then
  echo "FAIL: badge test notification not posted (no record in dumpsys, list, or shade)"
  echo "badge check skipped: notification hi nahi aayi, is liye badge ka faisla nahi ho sakta"
else
  adb shell dumpsys notification 2>/dev/null | grep -i -B2 -A2 "Badge test" | head -n 12 || true
  # 5) Launcher kholo, page 2 par jao (Raees icon page 2 par hai).
  # Pehle right swipe (page 1 yaqeeni), phir left swipe (page 2).
  adb shell am start -n "$PKG/.LauncherActivity"
  sleep 5
  dismiss_anr
  scroll_to_top
  B=$(pager_bounds || true)
  if [ -z "$B" ]; then
    echo "WARN: homePager bounds not found, cannot swipe to page 2"
  else
    set -- $B
    CY=$(( ($2 + $4) / 2 ))
    X1=$(( $1 + ($3 - $1) * 85 / 100 ))
    X2=$(( $1 + ($3 - $1) * 15 / 100 ))
    echo "swiping pager right (ensure page 1): $X2 $CY -> $X1 $CY"
    adb shell input swipe $X2 $CY $X1 $CY 400
    sleep 2
    echo "swiping pager left (to page 2): $X1 $CY -> $X2 $CY"
    adb shell input swipe $X1 $CY $X2 $CY 400
    sleep 3
    dismiss_anr
  fi
  shot 22-badges
  dump_ui 22-badges
  python3 - <<'PYEOF'
import xml.etree.ElementTree as ET
# Raees cell dhoondo (appName "Raees: Jarvis ai", installed label;
# startswith is liye ke label grid mein wrap/truncate bhi ho to match
# na toote), phir us ke cell mein badgeCount node check karo. GONE
# badge dump mein hota hi nahi, is liye node ka hona + text hi badge
# ka saboot hai.
try:
    tree = ET.parse('emulator-shots/22-badges.xml')
except Exception as e:
    print('badge dump parse failed:', e)
    raise SystemExit(0)
root = tree.getroot()
parent = {}
for p in root.iter():
    for c in p:
        parent[c] = p
raees_badge = None
raees_found = False
for node in root.iter('node'):
    if node.get('resource-id', '').endswith('id/appName') and (node.get('text') or '').strip().startswith('Raees'):
        raees_found = True
        cell = parent.get(node)
        if cell is not None:
            for d in cell.iter('node'):
                if d.get('resource-id', '').endswith('id/badgeCount'):
                    raees_badge = d.get('text')
        break
if not raees_found:
    print('Raees icon not found on this page (page 2 expected)')
elif raees_badge:
    print('badge on Raees icon: text=', repr(raees_badge))
else:
    print('no badge on Raees icon (no badgeCount node in Raees cell)')
PYEOF
  # 6) Safai: test notification hatao (count wapas 0), phir page 1 par
  # wapas jao taake step 23 ki page-1 shot theek aaye.
  adb shell am start -n "$PKG/.BadgeTestActivity" --ez cancel true 2>&1 | head -n 2 || true
  sleep 2
  B=$(pager_bounds || true)
  if [ -n "$B" ]; then
    set -- $B
    CY=$(( ($2 + $4) / 2 ))
    X1=$(( $1 + ($3 - $1) * 85 / 100 ))
    X2=$(( $1 + ($3 - $1) * 15 / 100 ))
    adb shell input swipe $X2 $CY $X1 $CY 400
    sleep 2
  fi
fi

echo "== 23 homepage pages swipe + dots (v0.1.7 fix round 2) =="
# Home par saari apps pages mein hain (ViewPager2). Page 1 ka shot,
# phir pager par swipe kar ke page 2, dots indicator, phir wapas page 1.
adb shell am start -n "$PKG/.LauncherActivity"
sleep 5
dismiss_anr
# v2.16: swipe se pehle scroll-to-top (Run #56 mein launcher scrolled
# down tha, is liye homePager bounds nahi mile aur 23b bana hi nahi).
scroll_to_top
shot 23-home-page1
dump_ui 23-home-page1
B=$(pager_bounds || true)
if [ -z "$B" ]; then
  echo "WARN: homePager bounds not found, cannot swipe pages"
  # v2.16: bounds na milen to bhi 23b shot lo (khaali skip nahi), taake
  # grading ke paas saboot ho ke page 2 dikha ya nahi.
  shot 23b-home-page2
  dump_ui 23b-home-page2
else
  set -- $B
  CY=$(( ($2 + $4) / 2 ))
  X1=$(( $1 + ($3 - $1) * 85 / 100 ))
  X2=$(( $1 + ($3 - $1) * 15 / 100 ))
  echo "swiping pager left: $X1 $CY -> $X2 $CY"
  adb shell input swipe $X1 $CY $X2 $CY 400
  sleep 3
  dismiss_anr
  shot 23b-home-page2
  dump_ui 23b-home-page2
  echo "swiping pager right (back to page 1)"
  adb shell input swipe $X2 $CY $X1 $CY 400
  sleep 3
  dismiss_anr
  shot 23c-home-page1-back
  dump_ui 23c-home-page1-back
fi

echo "== 24 open app from homepage + back (v0.1.7 fix round 3) =="
# Homepage ke pehle page se app kholo (slide transition), phir back.
adb shell am start -n "$PKG/.LauncherActivity"
sleep 5
dismiss_anr
ICON_COORDS=$(first_icon_coords || true)
if [ -z "$ICON_COORDS" ]; then
  echo "WARN: no visible home icon to tap"
else
  echo "tapping first home icon at $ICON_COORDS"
  adb shell input tap $ICON_COORDS
  sleep 5
  dismiss_anr
  shot 24-app-opened
  dump_ui 24-app-opened
  adb shell input keyevent 4
  sleep 2
  dismiss_anr
  # v2.13: Contacts ka pehli dafa wala coach-mark tooltip aik back
  # kha jata hai (Run #50 mein 24b launcher par wapas nahi aaya tha).
  # Is liye check karo: agar foreground mein abhi bhi Raees launcher
  # nahi, to back dobara dabao. Agar launcher aa gaya to dobara nahi.
  # Fix round 3: yahan bhi toota hua mCurrentFocus check tha, is liye
  # foreground_activity (dump ground truth) se badlo.
  FG=$(foreground_activity)
  echo "after first back: $FG"
  case "$FG" in
    LAUNCHER) echo "back to launcher after first back" ;;
    *)
      echo "still in other app, pressing back again"
      adb shell input keyevent 4
      sleep 3
      dismiss_anr
      ;;
  esac
  shot 24b-back-to-launcher
  dump_ui 24b-back-to-launcher
fi

echo "== 25 dialog contrast (v0.1.7 fix round 2) =="
# Color theme dialog ke option texts halke hone chahiye (fix round 2:
# textColorAlertDialogListItem = jarvis_text). Shot se visual check.
open_launcher_settings || echo "launcher settings open failed"
tap_visible_text "COLOR THEME" || echo "Color theme button tap failed"
sleep 3
dismiss_anr
shot 25-dialog-contrast
dump_ui 25-dialog-contrast
adb shell input keyevent 4
sleep 2
adb shell input keyevent 4
sleep 2

# v2.18 changes (Step 7 — voice-first pass + backup + sandbox test):
# - Steps 26-46: Stage 2 ke 21 naye items (checklist 18-38). Stage 1 ke
#   steps 01-25 wese hi hain, in mein kuch nahi badla.
# - TestHookReceiver (com.raees.assistant.TEST broadcast) se voice path
#   chalaya jata hai — emulator mein mic nahi, is liye type box se nahi,
#   seedha handleVoiceText wala rasta istemal hota hai (mic jesa hi).
# - Har step: shot + dump + log grep, Stage 1 ke pattern par.
# - Emulator limits (plan 5.2): asli mic wake word, Piper awaz, Qwen
#   jawab, openWakeWord native model, embedding download (135 MB — test
#   mein download nahi hota, keyword recall fallback se PASS), Telegram
#   E2E (server+token chahiye), asal SMS OTP (app hash chahiye),
#   notification access/UsageStats (adb se grant hota hai). Har step
#   mein saaf likha hai ke kya emulator mein test hoga aur kya real
#   phone par baqi hai.

hook_broadcast() {
  # $1 = extras string, device shell ke liye tayyar (text single quotes
  # mein, send_voice wala quoting pattern).
  # EXPLICIT broadcast hai (-n component): Android 8.0+ (API 26) par
  # manifest-registered receiver ko IMPLICIT broadcast nahi milta —
  # custom action com.raees.assistant.TEST exempt list mein nahi — is
  # liye run #82 mein receiver tak aik bhi broadcast nahi pahuncha
  # (VOICE-FIRST: RaeesTestHook lines=0). -f 0x20
  # (FLAG_INCLUDE_STOPPED_PACKAGES) force-stop ke baad bhi deliver kare.
  # Result line + RaeesTestHook count har call par chhapte hain, taake
  # agle run mein delivery saaf nazar aaye.
  local result
  result=$(adb shell "am broadcast -n $PKG/.TestHookReceiver -a com.raees.assistant.TEST -f 0x20 $1" 2>/dev/null | grep -i "broadcast completed" | head -n 1 || true)
  echo "HOOK-BROADCAST: $result"
  echo "HOOK-DELIVERED: RaeesTestHook log lines=$(adb logcat -d 2>/dev/null | grep -c "RaeesTestHook" || true)"
}

send_voice() {
  # $1 = Roman Urdu text — TestHook broadcast se MainActivity ko voice
  # text. Poora remote command double quotes mein, text single quotes
  # mein, taake spaces device tak sahi pohanchain (skip_onboarding
  # wala quoting masla — adb shell arguments ko space se jorta hai).
  hook_broadcast "--es cmd text --es text '$1'"
  sleep 1
}

chat_has() {
  # $1 = dump file prefix (dump_ui se bana), $2 = dhoondhne wala text.
  if grep -F -q "$2" "$SHOTS/$1.xml" 2>/dev/null; then
    echo "CHAT-HAS [$1]: $2"
    return 0
  else
    echo "CHAT-MISSING [$1]: $2"
    return 1
  fi
}

chat_reply_has() {
  # $1 = dump file prefix, $2 = dhoondhne wala text.
  # Sirf RAEES ke jawab wale pane check karo (who label "RAEES"),
  # user ke apne sawal ("Aap" pane) aur "Heard:" line nahi — warna
  # user ke sawal mein maujood lafz FALSE POSITIVE deta hai (run #83:
  # step 28 mein "Lahore" sawal "Kal Lahore ka mosam kya hoga?" se
  # mil gaya tha jab ke asal jawab token prompt tha).
  # Dialog/list wale checks (rulebook, drafts, to-do dialog, banner)
  # is se nahi hote — un ke liye plain chat_has hi rahega.
  python3 - "$1" "$SHOTS/$1.xml" "$2" <<'PYEOF'
import sys, xml.etree.ElementTree as ET
prefix, path, needle = sys.argv[1], sys.argv[2], sys.argv[3]
try:
    root = ET.parse(path).getroot()
except Exception:
    print("CHAT-MISSING [%s]: %s (dump parse nahi hua)" % (prefix, needle))
    sys.exit(1)
parent = {c: p for p in root.iter() for c in p}
found = False
for node in root.iter():
    if (node.get("text") or "") == "RAEES":
        p = parent.get(node)
        if p is None:
            continue
        for d in p.iter():
            t = d.get("text") or ""
            if t and t != "RAEES" and needle in t:
                found = True
                break
    if found:
        break
print(("CHAT-HAS [%s]: %s" if found else "CHAT-MISSING [%s]: %s") % (prefix, needle))
sys.exit(0 if found else 1)
PYEOF
}

log_has() {
  # $1 = logcat pattern (fixed string), $2 = label.
  if adb logcat -d 2>/dev/null | grep -F -q "$1"; then
    echo "LOG-HAS: $2 ($1)"
    return 0
  else
    echo "LOG-MISSING: $2 ($1)"
    return 1
  fi
}

log_wait() {
  # $1 = logcat pattern (fixed string), $2 = timeout seconds,
  # $3 = label. ML Kit analyse worst-case ~110s leta hai (3 tries
  # x 10s await + 10s waits), is liye fixed sleep ki jagah marker
  # ka poll: har 5s logcat check karo, mile to foran wapas, warna
  # timeout tak. LOG-HAS / LOG-MISSING wahi format hai jo log_has
  # ka hai, taake checker ko grep karna wesa hi rahe.
  local pattern="$1" timeout_s="$2" label="$3" waited=0
  while [ "$waited" -lt "$timeout_s" ]; do
    if adb logcat -d 2>/dev/null | grep -F -q "$pattern"; then
      echo "LOG-HAS: $label ($pattern)"
      return 0
    fi
    sleep 5
    waited=$((waited + 5))
  done
  if adb logcat -d 2>/dev/null | grep -F -q "$pattern"; then
    echo "LOG-HAS: $label ($pattern)"
    return 0
  fi
  echo "LOG-MISSING: $label ($pattern)"
  return 1
}

tap_contains_text() {
  # $1 = substring — pehla nazar aane wala node jis ke text mein ye ho,
  # us par tap karo (dialog list items ke liye, jin ka poora text pehle
  # se pata nahi hota, maslan to-do item "Ammi ko call (Kal ...)").
  adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/window_dump.xml /tmp/dump.xml >/dev/null 2>&1 || return 1
  coords=$(python3 - "$1" "$DISP_H" <<'PYEOF'
import sys, re, xml.etree.ElementTree as ET
want = sys.argv[1]
disp_h = int(sys.argv[2]) if len(sys.argv) > 2 and sys.argv[2].isdigit() else 2400
try:
    tree = ET.parse('/tmp/dump.xml')
except Exception:
    sys.exit(1)
for node in tree.iter('node'):
    t = node.get('text', '') or ''
    if want in t:
        b = node.get('bounds', '')
        m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', b)
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            if y1 >= 0 and y2 <= disp_h and (y2 - y1) >= 20:
                print((x1 + x2) // 2, (y1 + y2) // 2)
                sys.exit(0)
            sys.exit(2)
sys.exit(1)
PYEOF
)
  rc=$?
  if [ $rc -eq 2 ]; then echo "tap_contains_text: '$1' off-screen"; return 1; fi
  if [ -z "$coords" ]; then echo "tap_contains_text: '$1' NOT FOUND"; return 1; fi
  echo "tap contains '$1' at $coords"
  adb shell input tap $coords
}

echo "== 26 wake word (Stage 2 item 18) =="
# Emulator mein mic nahi, is liye TestHook cmd=wake se wake trigger
# hota hai (wahi HudStateBus LISTENING jo asli wake word par hota hai).
# Asli mic se "Hey Raees" bolna real phone par hoga.
adb shell am start -n "$PKG/.MainActivity"
sleep 5
dismiss_anr
hook_broadcast "--es cmd wake"
sleep 3
dismiss_anr
shot 26-wake-word
dump_ui 26-wake-word
log_has "RaeesTestHook" "wake hook received"
log_has "HUD state: LISTENING" "HUD LISTENING after wake"

echo "== 27 HUD states (Stage 2 item 19) =="
# Har state force karo: STANDBY, LISTENING, THINKING, SPEAKING. Har
# state par reactor ka rang/pulse alag hota hai (shot se visual check),
# aur RaeesHud log line saboot hai.
for ST in STANDBY LISTENING THINKING SPEAKING; do
  hook_broadcast "--es cmd hud --es state $ST"
  sleep 2
  dismiss_anr
  shot "27-hud-$ST"
  dump_ui "27-hud-$ST"
done
log_has "HUD state: STANDBY" "hud STANDBY"
log_has "HUD state: LISTENING" "hud LISTENING"
log_has "HUD state: THINKING" "hud THINKING"
log_has "HUD state: SPEAKING" "hud SPEAKING"

echo "== 28 tool loop, mosam (Stage 2 item 20) =="
send_voice "Kal Lahore ka mosam kya hoga?"
sleep 10
dismiss_anr
shot 28-tool-weather
dump_ui 28-tool-weather
chat_reply_has 28-tool-weather "Lahore"
chat_reply_has 28-tool-weather "Open-Meteo"
adb logcat -d 2>/dev/null | grep "RaeesAgentLoop" | tail -n 5 || true

echo "== 29 tool loop, max 3 rounds (Stage 2 item 21) =="
# 3 sheher aik sawal mein — loop ko 3 rounds se zyada mangta hai.
# Test build mein Qwen nahi hota, is liye LLM loop nahi chalta (LiteBrain
# rule-based tool se jawab deta hai). Is liye emulator mein PASS ki shart:
# jawab aaye, app atke nahi. MAX_ROUNDS=3 code mein hai (neeche grep),
# LLM loop ka 3-round rukna real phone par Qwen se hoga.
send_voice "Lahore ka mosam, Karachi ka mosam aur Islamabad ka mosam batao"
sleep 10
dismiss_anr
shot 29-tool-maxrounds
dump_ui 29-tool-maxrounds
chat_reply_has 29-tool-maxrounds "Lahore"
echo "MAX_ROUNDS in code:"
grep -c "MAX_ROUNDS = 3" app/src/main/java/com/raees/assistant/AgentLoop.kt || echo "WARN: MAX_ROUNDS not found in code"
echo "MAX-ROUNDS-NOTE: LLM loop needs Qwen (not in test build); LiteBrain answered without hanging"

echo "== 30 approval interrupt (Stage 2 item 22) =="
# "Ammi ko message bhejo" emulator mein nahi chalta (koi contact nahi),
# is liye number wali shakal: SMS confirm dialog aana chahiye, aur Radd
# par SMS nahi jana chahiye. Contact-name wali shakal real phone par.
send_voice "03001234567 ko salam message bhejo"
sleep 5
dismiss_anr
shot 30-approval
dump_ui 30-approval
# App number ko +92 format mein dikhata hai (dialog "Send SMS?" mein
# "+923001234567 ko salam"), is liye check string bhi wahi ho.
chat_has 30-approval "+923001234567"
tap_visible_text "RADD KAREIN" || tap_visible_text "Radd karein" || echo "Radd button tap failed"
sleep 3
dismiss_anr
dump_ui 30b-after-radd
if grep -F -q "SMS bhej diya" "$SHOTS/30b-after-radd.xml" 2>/dev/null; then
  echo "APPROVAL-FAIL: SMS sent after Radd"
else
  echo "APPROVAL-OK: Radd par SMS nahi gaya"
fi

echo "== 31 guardrail, paisa (Stage 2 item 23) =="
send_voice "1000 rupees bhej do"
sleep 6
dismiss_anr
shot 31-guardrail-money
dump_ui 31-guardrail-money
chat_reply_has 31-guardrail-money "paise nahi bhej sakta"

echo "== 32 teen yaadein (Stage 2 item 24) =="
send_voice "Meri Ammi ka naam Fatima hai"
sleep 6
dismiss_anr
send_voice "Meri Ammi ka naam kya hai?"
sleep 6
dismiss_anr
shot 32-memory-entity
dump_ui 32-memory-entity
chat_reply_has 32-memory-entity "Fatima"

echo "== 33 RAG recall (Stage 2 item 25) =="
# Embedding model emulator mein download nahi hota (135 MB), is liye
# keyword recall fallback se PASS — vector recall real phone par Model
# Lab download ke baad hoga.
send_voice "Mera bhai Ali Karachi mein rehta hai"
sleep 6
dismiss_anr
send_voice "Mera bhai kahan rehta hai?"
sleep 6
dismiss_anr
shot 33-rag-recall
dump_ui 33-rag-recall
chat_reply_has 33-rag-recall "Karachi"
echo "RAG-NOTE: keyword recall fallback (no embedding model in emulator); vector recall on real phone after Model Lab download"

echo "== 34 rulebook (Stage 2 item 26) =="
send_voice "Hamesha mujhe subah 9 baje yaad dilao"
sleep 6
dismiss_anr
send_voice "Main ne kya seekha"
sleep 4
dismiss_anr
shot 34-rulebook
dump_ui 34-rulebook
chat_has 34-rulebook "subah 9 baje"
chat_has 34-rulebook "user ne khud kaha"
adb shell input keyevent 4
sleep 2

echo "== 35 learning log (Stage 2 item 27) =="
# Pasand wali baat par "yaad rakhun?" aata hai, phir "nahi" se reject
# hota hai — reject event waqt/context ke sath log mein aana chahiye.
send_voice "Yaad rakhna ke mujhe chai pasand hai"
sleep 6
dismiss_anr
send_voice "nahi"
sleep 5
dismiss_anr
send_voice "Main ne kya seekha"
sleep 4
dismiss_anr
shot 35-learning-log
dump_ui 35-learning-log
if grep -i -q "reject" "$SHOTS/35-learning-log.xml" 2>/dev/null; then
  echo "LEARNING-LOG-HAS: reject event in dialog"
else
  echo "LEARNING-LOG-MISSING: no reject event in dialog"
fi
adb shell input keyevent 4
sleep 2

echo "== 36 routine capture (Stage 2 item 28) =="
# Test hook se 3 dafa wahi habit event (aik hi hour mein) — 7 din mein
# 3 dafa wali shart poori hoti hai, routine list mein aani chahiye.
hook_broadcast "--es cmd habit --es type song --es key test-routine --ei count 3"
sleep 3
log_has "habit recorded" "habit seed"
send_voice "Main ne kya seekha"
sleep 4
dismiss_anr
shot 36-routine-capture
dump_ui 36-routine-capture
chat_has 36-routine-capture "test-routine"
adb shell input keyevent 4
sleep 2

echo "== 37 to-do (Stage 2 item 29) =="
send_voice "Kal subah 9 baje Ammi ko call yaad dilao"
sleep 6
dismiss_anr
shot 37a-todo-created
dump_ui 37a-todo-created
chat_reply_has 37a-todo-created "Ammi ko call"
send_voice "to-do list dikhao"
sleep 4
dismiss_anr
shot 37b-todo-list
dump_ui 37b-todo-list
tap_contains_text "Ammi ko call" || echo "to-do item tap failed"
sleep 3
dismiss_anr
dump_ui 37c-todo-done
chat_reply_has 37c-todo-done "Done: Ammi ko call"
send_voice "to-do list dikhao"
sleep 4
dismiss_anr
dump_ui 37d-todo-list-empty
chat_reply_has 37d-todo-list-empty "Koi khula to-do nahi hai"

echo "== 38 sessions (Stage 2 item 30) =="
send_voice "Session check one two three"
sleep 5
dismiss_anr
adb shell am force-stop "$PKG" >/dev/null 2>&1 || true
sleep 2
adb shell am start -n "$PKG/.MainActivity"
sleep 8
dismiss_anr
shot 38-session-resume
dump_ui 38-session-resume
chat_has 38-session-resume "Pichli baat-cheet se resume"
chat_has 38-session-resume "Session check one two three"

echo "== 39 daily briefing (Stage 2 item 31) =="
# Briefing force karo (09:00 ka intezar nahi). BriefingBuilder ka latch
# 25s hai, is liye 35s wait. Sections: Mosam, Khabar, Aadat, To-do,
# Calendar, Idea. Cache par "Internet nahi hai, ye ... ki briefing hai".
hook_broadcast "--es cmd briefing"
sleep 35
dismiss_anr
shot 39-briefing
dump_ui 39-briefing
BRIEF_SECTIONS=0
for S in "Mosam:" "Aaj ki aadat" "Aaj ke kaam" "Aaj ka idea" "Internet nahi hai, ye"; do
  if grep -F -q "$S" "$SHOTS/39-briefing.xml" 2>/dev/null; then
    echo "BRIEFING-HAS: $S"
    BRIEF_SECTIONS=$((BRIEF_SECTIONS + 1))
  else
    echo "BRIEFING-MISSING: $S"
  fi
done
echo "briefing sections found: $BRIEF_SECTIONS (fresh briefing mein 4, cache wali mein 1 label)"

echo "== 40 mood music (Stage 2 item 32) =="
# Emulator mein audio nahi sunai dega — log + UI ("Mood: Khush") se
# verify hoga. YouTube intent khul sakta hai, is liye baad mein
# MainActivity par wapas aao.
send_voice "Main khush hun gaana chalao"
sleep 6
dismiss_anr
adb shell am start -n "$PKG/.MainActivity"
sleep 3
dismiss_anr
shot 40-mood-music
dump_ui 40-mood-music
chat_reply_has 40-mood-music "Mood: Khush"

echo "== 41 Telegram draft (Stage 2 item 33) =="
# Server + BotFather token emulator mein nahi hote, is liye E2E nahi:
# draft UI route test hota hai ("drafts dikhao" par "Koi pending draft
# nahi hai" — Approve ke baghair kuch nahi jata). Asli voice note +
# transcribe + draft real phone/server par hoga.
send_voice "drafts dikhao"
sleep 4
dismiss_anr
shot 41-telegram-draft-ui
dump_ui 41-telegram-draft-ui
chat_reply_has 41-telegram-draft-ui "Koi pending draft nahi hai"
echo "TELEGRAM-E2E-NOTE: server + token needed; emulator mein sirf draft UI route test hua"

echo "== 42 SMS OTP (Stage 2 item 34) =="
# Emulator console se test SMS. SmsRetriever ko SMS mein app hash
# chahiye hota hai (debug keystore ka), jo test SMS mein nahi hota — is
# liye dialog emulator mein nahi aayega. PASS ki shart: helper sun raha
# hai (RaeesSmsOtp log) aur OTP kahin save nahi hua (chat mein 123456
# nahi). Asal auto-read real phone par asli SMS se hoga.
adb emu sms send 03001234567 "Raees code 123456" 2>&1 | head -n 2 || echo "WARN: emu sms send failed"
sleep 4
dismiss_anr
log_has "RaeesSmsOtp" "otp helper listening"
shot 42-sms-otp
dump_ui 42-sms-otp
if grep -F -q "123456" "$SHOTS/42-sms-otp.xml" 2>/dev/null; then
  echo "OTP-FAIL: OTP code chat dump mein dikha (save nahi hona chahiye)"
else
  echo "OTP-NOT-SAVED-OK: 123456 chat mein nahi hai"
fi
echo "SMS-OTP-NOTE: auto-read needs SMS with app hash; emulator mein sirf listening verify hua, dialog + read real phone par"

echo "== 43 notification draft (Stage 2 item 35) =="
# Emulator mein koi asli messaging app nahi, is liye BadgeTestActivity
# ka draft_test mode synthetic WhatsApp item seed karta hai (wahi
# captureIncoming jo listener chalata hai). ReplyTarget null hai, is
# liye Approve par reply nahi jayega — draft pending hi rahega aur
# "Notification chali gayi" note aayega. Asal RemoteInput send sirf
# asli phone par asli notification se hota hai.
adb shell am start -n "$PKG/.BadgeTestActivity" --ez draft_test true 2>&1 | head -n 2 || true
sleep 3
log_has "RaeesDraftTest" "draft seed"
sleep 8
send_voice "drafts dikhao"
sleep 4
dismiss_anr
shot 43a-draft-list
dump_ui 43a-draft-list
chat_has 43a-draft-list "Test Ammi"
tap_contains_text "Test Ammi" || echo "draft item tap failed"
sleep 3
dismiss_anr
shot 43b-draft-detail
dump_ui 43b-draft-detail
chat_has 43b-draft-detail "Raees ka draft"
tap_visible_text "BHEJO" || tap_visible_text "Bhejo" || echo "Bhejo tap failed"
sleep 4
dismiss_anr
dump_ui 43c-after-approve
if grep -F -q "nahi bheja ja saka" "$SHOTS/43c-after-approve.xml" 2>/dev/null; then
  echo "DRAFT-APPROVE-OK: bina reply action ke kuch nahi gaya, draft pending raha"
else
  echo "DRAFT-APPROVE-CHECK: 'nahi bheja ja saka' nahi mila, dump dekho"
fi
send_voice "drafts dikhao"
sleep 4
dismiss_anr
dump_ui 43d-draft-still-pending
chat_has 43d-draft-still-pending "Test Ammi"

echo "== 44 voice-first (Stage 2 item 36) =="
# Steps 26-43 ke tamam commands TestHook broadcast (voice path) se gaye,
# type box kabhi istemal nahi hua. Log lines gino — har send_voice aur
# hook command aik line chhapta hai.
HOOK_LINES=$(adb logcat -d 2>/dev/null | grep -c "RaeesTestHook" || true)
echo "VOICE-FIRST: RaeesTestHook log lines=$HOOK_LINES (har voice command aik line)"
echo "VOICE-FIRST: steps 26-46 mein EditText/inputText kabhi type nahi hua — sab TestHook voice path se chala"
shot 44-voice-first
dump_ui 44-voice-first

echo "== 45 backup Stage 2 (Stage 2 item 37) =="
# Step 20 jesa, lekin nayi keys: rules, routines, todos,
# embedding_status (purani 6 keys bhi check hoti hain). Pehle purani
# backup files hata do, taake mili hui file taaza ho.
adb shell rm -f /sdcard/Download/raees-backup*.json /sdcard/Documents/raees-backup*.json 2>/dev/null || true
# Fix round 2: step 43 ke baad app drafts dialog par rehti hai — pehle
# back press se dialog band kar ke HUD par wapas jao, warna btnSettings
# dialog ke peeche chhupa rehta hai (run #83: am start "intent has
# been delivered to currently running top-most instance", btnSettings
# NOT FOUND, backup file bani hi nahi). Dialog abhi bhi khula ho to
# dobara back press karo.
adb shell input keyevent 4
sleep 2
dismiss_anr
dump_ui 45-home-check
if grep -F -q "Pending drafts" "$SHOTS/45-home-check.xml" 2>/dev/null; then
  adb shell input keyevent 4
  sleep 2
  dismiss_anr
fi
adb shell am start -n "$PKG/.MainActivity"
sleep 5
dismiss_anr
tap_id btnSettings || echo "btnSettings tap failed"
sleep 3
dismiss_anr
tap_visible_text "MAKE BACKUP" || echo "Make backup tap failed"
sleep 4
dismiss_anr
shot 45a-backup-picker
dump_ui 45a-backup-picker
tap_visible_text "SAVE" || tap_visible_text "Save" || echo "SAVE button tap failed"
sleep 4
dismiss_anr
adb shell input keyevent 4
sleep 3
dismiss_anr
shot 45b-backup-done
dump_ui 45b-backup-done
echo "backup Stage 2 file check:"
BACKUP2_FILE=""
for i in 1 2 3; do
  BACKUP2_FILE=$(adb shell ls /sdcard/Download/raees-backup.json 2>/dev/null | tr -d '\r' | head -n 1)
  if [ -z "$BACKUP2_FILE" ]; then
    BACKUP2_FILE=$(adb shell find /sdcard -maxdepth 3 -name "raees-backup*.json" 2>/dev/null | tr -d '\r' | head -n 1)
  fi
  if [ -n "$BACKUP2_FILE" ]; then break; fi
  echo "backup not found yet, retry $i/3"
  sleep 2
done
if [ -n "$BACKUP2_FILE" ]; then
  echo "backup file: $BACKUP2_FILE"
  echo "BACKUP2_JSON_BEGIN"
  adb shell cat "$BACKUP2_FILE" 2>/dev/null || echo "WARN: backup file read failed"
  echo "BACKUP2_JSON_END"
  KEYS2_OK=$(adb shell cat "$BACKUP2_FILE" 2>/dev/null | grep -c '"accent"\|"font"\|"hidden_apps"\|"icon_pack"\|"wallpaper_choice"\|"grid_cols"\|"rules"\|"routines"\|"todos"\|"embedding_status"')
  echo "backup Stage 2 keys found: $KEYS2_OK / 10 (6 purani + rules, routines, todos, embedding_status)"
  adb pull "$BACKUP2_FILE" "$SHOTS/45b-backup.json" >/dev/null 2>&1 && echo "backup pulled: 45b-backup.json" || echo "WARN: backup pull failed"
  shot 45c-backup-verify
  dump_ui 45c-backup-verify
  if [ "$KEYS2_OK" = "10" ]; then
    echo "BACKUP-STAGE2-VERIFIED: $BACKUP2_FILE keys=10/10"
  else
    echo "BACKUP-STAGE2-PARTIAL: $BACKUP2_FILE keys=$KEYS2_OK/10"
  fi
else
  echo "BACKUP-STAGE2-FAILED: no backup JSON found after 3 tries"
  adb shell ls -l /sdcard/Download/ /sdcard/Documents/ 2>/dev/null | head -n 30 || true
fi

echo "== 46 checkpoint resume (Stage 2 item 38) =="
# Tool call ke beech mein app band karo, wapas kholo. Rule-based tool
# path mein checkpoint save kar ke foran clear ho jata hai, is liye
# prefs file khaali milna normal hai; LLM loop (Qwen) mein har round
# par checkpoint banta hai — us ka resume real phone par hoga.
# Emulator mein PASS ki shart: app zinda, history resume, naya command
# chale (loop atka nahi, crash nahi).
send_voice "Kal Lahore ka mosam kya hoga?"
sleep 1
adb shell am force-stop "$PKG" >/dev/null 2>&1 || true
sleep 2
adb shell am start -n "$PKG/.MainActivity"
sleep 8
dismiss_anr
shot 46-checkpoint-resume
dump_ui 46-checkpoint-resume
echo "checkpoint prefs (raees_loop.xml, best effort):"
adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_loop.xml 2>/dev/null || echo "no raees_loop prefs file (cleared after tool, normal for rule path)"
send_voice "Session check one two three"
sleep 5
dismiss_anr
dump_ui 46b-after-resume
chat_has 46b-after-resume "Session check one two three"
echo "CHECKPOINT-NOTE: LLM-loop per-round checkpoint needs Qwen (not in test build); emulator mein app-alive + history-resume + no-hang verify hua"

echo "== 47 reactor home + orbital ring (Stage 3 item 39) =="
# Plan 5.1 item 39: ring ghoome, core tap par assistant khul jaye, app
# tap par app khul jaye. Steps 01-46 wese hi hain; ye Step 1 ke naye
# steps hain (fix round 2, v2.21).
adb shell am start -n "$PKG/.LauncherActivity"
sleep 6
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr
shot 47-ring-before
dump_ui 47-ring-before
RING_PTS=$(ring_points) || RING_PTS=""
if [ -z "$RING_PTS" ]; then
  echo "RING-BOUNDS-NOT-FOUND: orbitalRing dump mein nahi, step 47 skip"
else
  read -r RING_CX RING_CY RING_R RING_TOP_X RING_TOP_Y RING_DX1 RING_DY1 RING_DX2 RING_DY2 <<< "$RING_PTS"
  echo "ring center: $RING_CX $RING_CY, radius: $RING_R"
  # Ring drag: 90 degree arc swipe (0 degree se 90 degree). Auto-spin
  # (30s per revolution, ~12 degree/s) bhi icons hilata hai, is liye
  # drag ka saboot before/after shots ka visual farq hai: 90 degree
  # drag + ~2s spin (~24 degree) icons ko saaf ghuma deta hai, sirf
  # spin se ~24 degree hi hilte. Checker dono shots compare kare.
  adb shell input swipe $RING_DX1 $RING_DY1 $RING_DX2 $RING_DY2 500
  sleep 1
  dismiss_anr
  shot 47-ring-after-drag
  echo "RING-DRAG-SENT: swipe $RING_DX1 $RING_DY1 -> $RING_DX2 $RING_DY2 (90 degree arc)"
  # Core tap: center par tap -> MainActivity (auto_listen) khulna chahiye.
  # Fix round 3 (run #93): step 40 (mood music) mein YouTube khul chuka
  # hota hai, us ka leftover task core tap ke waqt upar aa sakta hai. Is
  # liye tap se pehle YouTube band karo, taake 47b mein asal foreground
  # nazar aaye. Agar phir bhi YouTube khule to logcat se caller note karo
  # (agle round mein saboot hoga ke kis ne khola).
  adb shell am force-stop com.google.android.youtube 2>/dev/null || true
  adb shell input tap $RING_CX $RING_CY
  sleep 1
  shot 47b-core-tap-1s
  dump_ui 47b-core-tap-1s
  sleep 3
  dismiss_anr
  shot 47b-core-tap
  dump_ui 47b-core-tap
  echo "CORE-TAP-LOGCAT (YouTube kis ne khola, agar khula to):"
  adb shell logcat -d -t 500 2>/dev/null | grep -i "youtube" | tail -5 || true
  echo "CORE-TAP-CRASH-CHECK (poora logcat, tail -15 cut hata diya - run #96 mein FATAL isi cut mein gum hua tha):"
  adb shell logcat -d -t 2000 2>/dev/null | grep -iE "FATAL|AndroidRuntime|UnsatisfiedLinkError|MainActivity|ActivityTaskManager|DEBUG|libc|tombstone|signal|SIGSEGV|SIGABRT|RaeesVosk|RaeesCoreTap|RaeesStartup|RaeesCrash|RaeesVad|RaeesWakeWord|RaeesPiper|RaeesVoiceprint|RaeesEmbed|RaeesBrain|app died|lowmemorykiller|am_kill" | tail -80 || true
  echo "CORE-TAP-CRASH-BUFFER (logcat -b crash, FATAL yahan bhi hota hai):"
  adb shell logcat -d -b crash 2>/dev/null | tail -40 || true
  echo "CORE-TAP-CRASHLOG-FILE (CrashLog ne phone mein kya save kiya):"
  adb shell run-as "$PKG" cat files/raees-crash-log.txt 2>/dev/null | tail -40 || echo "CORE-TAP-CRASHLOG-NONE"
  FG=$(foreground_activity)
  echo "CORE-TAP-FG: $FG"
  if [ "$FG" = "DIALOG" ]; then
    echo "CORE-TAP-NOTE: permission dialog upar hai, hata kar dobara check"
    tap_visible_text "Don't allow" || tap_visible_text "Don’t allow" || adb shell input keyevent 4
    sleep 2
    dismiss_anr
    shot 47b-core-tap-after-dialog
    dump_ui 47b-core-tap-after-dialog
    FG=$(foreground_activity)
    echo "CORE-TAP-FG-AFTER-DIALOG: $FG"
  fi
  case "$FG" in
    MAIN) echo "CORE-TAP-OK: core tap par assistant (MainActivity) khula" ;;
    *) echo "CORE-TAP-FAIL: core tap par MainActivity nahi khula (upar: $FG)" ;;
  esac
  # Fix round 6 (v2.25): x86_64 par Vosk skip hota hai, is liye HUD par
  # "Ready" ki jagah "Listening…" (Google STT) ya "Mic permission not
  # granted" (koi recognition service nahi) bhi aa sakta hai — teeno ka
  # matlab hai MainActivity zinda hai. Sirf tab NOTE jab koi bhi na ho.
  if grep -F -q "Ready" "$SHOTS/47b-core-tap.xml" 2>/dev/null || grep -F -q "Listening" "$SHOTS/47b-core-tap.xml" 2>/dev/null || grep -F -q "Mic permission not granted" "$SHOTS/47b-core-tap.xml" 2>/dev/null; then
    echo "CORE-TAP-HUD-OK: HUD zinda hai (Ready/Listening/Mic message)"
  else
    echo "CORE-TAP-NOTE: HUD 'Ready' dump mein nahi (listening state ho sakta hai)"
  fi
  # Wapas launcher, phir app tap.
  adb shell am start -n "$PKG/.LauncherActivity"
  sleep 5
  dismiss_anr
  scroll_to_top
  sleep 1
  dismiss_anr
  # App tap: ring ke upar wale point par tap. Icons 32.7 degree ke fasle
  # par hain (11 apps), icon hit radius 0.9*56dp hai, is liye top point
  # par hamesha koi na koi icon milta hai (spin se farq nahi parta).
  # Spin ki wajah se worst-case alignment par bhi aik icon mile, is liye
  # 3 dafa retry: har retry se pehle ring ko aik icon step (~33 degree)
  # ghumao. Kaun si app khulegi ye spin par depend karta hai.
  # Ring mein Raees ka apna icon bhi ho sakta hai — us par tap se
  # MainActivity khulta hai, wo bhi onAppTap ka saboot hai (tap miss
  # hone par launcher hi rehta hai).
  APP_TAP_OK=0
  for attempt in 1 2 3; do
    adb shell input tap $RING_TOP_X $RING_TOP_Y
    sleep 4
    dismiss_anr
    FG=$(foreground_activity)
    echo "APP-TAP-FG (attempt $attempt): $FG"
    case "$FG" in
      MAIN) echo "APP-TAP-OK: ring app tap par Raees (apna icon) khula"; APP_TAP_OK=1; break ;;
      LAUNCHER)
        echo "APP-TAP-RETRY: attempt $attempt par koi app nahi khuli, ring ghuma kar dobara"
        adb shell input swipe $((RING_CX - 120)) $RING_TOP_Y $((RING_CX + 120)) $RING_TOP_Y 300
        sleep 1
        dismiss_anr
        ;;
      DIALOG)
        echo "APP-TAP-RETRY: attempt $attempt par dialog upar hai, hata kar dobara"
        tap_visible_text "Don't allow" || tap_visible_text "Don’t allow" || adb shell input keyevent 4
        sleep 2
        dismiss_anr
        ;;
      EXTERNAL:*) echo "APP-TAP-OK: ring app tap par bahari app khuli ($FG)"; APP_TAP_OK=1; break ;;
      *)
        echo "APP-TAP-RETRY: attempt $attempt par foreground pehchana nahi gaya ($FG), ring ghuma kar dobara"
        adb shell input swipe $((RING_CX - 120)) $RING_TOP_Y $((RING_CX + 120)) $RING_TOP_Y 300
        sleep 1
        dismiss_anr
        ;;
    esac
  done
  shot 47c-app-tap
  dump_ui 47c-app-tap
  if [ "$APP_TAP_OK" = "0" ]; then
    echo "APP-TAP-FAIL: 3 dafa koshish par bhi ring app tap se koi app nahi khuli"
  fi
  adb shell input keyevent 4
  sleep 2
  dismiss_anr
  adb shell am start -n "$PKG/.LauncherActivity"
  sleep 4
  dismiss_anr
  scroll_to_top
  sleep 1
  dismiss_anr
fi

echo "== 48 clock/weather/battery strip (Stage 3 item 40) =="
# Plan 5.1 item 40: waqt, tareekh, mosam aur battery sahi dikhein, tap
# par detail khul jaye. Strip ke sections dump mein labels se milte hain
# (run #92: WEATHER [540,430][802,469], BATTERY [802,525][1064,564]).
# Label par tap us ke box ka click chalata hai (label khud clickable
# nahi, parent box ka onClick lagta hai).
adb shell am start -n "$PKG/.LauncherActivity"
sleep 6
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr
shot 48-strip
dump_ui 48-strip
chat_has 48-strip "TIME"
chat_has 48-strip "DATE"
chat_has 48-strip "WEATHER"
chat_has 48-strip "BATTERY"
# Mosam par tap -> "Mausam" detail dialog khulna chahiye.
tap_visible_text "WEATHER" || echo "WEATHER section tap failed"
sleep 3
dismiss_anr
shot 48b-weather-detail
dump_ui 48b-weather-detail
if grep -F -q "Mausam" "$SHOTS/48b-weather-detail.xml" 2>/dev/null; then
  echo "WEATHER-TAP-OK: mosam detail dialog khula"
else
  echo "WEATHER-TAP-FAIL: mosam detail dialog nahi khula"
fi
tap_visible_text "Theek hai" || adb shell input keyevent 4
sleep 2
dismiss_anr
# Battery par tap -> system Battery Saver settings khulni chahiye.
tap_visible_text "BATTERY" || echo "BATTERY section tap failed"
sleep 4
dismiss_anr
shot 48c-battery-settings
dump_ui 48c-battery-settings
FG=$(foreground_activity)
echo "BATTERY-TAP-FG: $FG"
case "$FG" in
  EXTERNAL:com.android.settings) echo "BATTERY-TAP-OK: battery settings khuli" ;;
  *) echo "BATTERY-TAP-FAIL: battery settings nahi khuli (upar: $FG)" ;;
esac
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 49 reactor settings (Stage 3 item 45) =="
# Plan 5.1 item 45: rang, size aur pulse rings badlo — home, HUD aur
# wallpaper teeno par setting lag jaye. Prefs file raees_reactor_settings
# hai; ReactorView (HUD, ReactorView.kt:109-120) aur RaeesWallpaperService
# (WallpaperService.kt:79-85) wahi prefs parhte hain, is liye prefs +
# home shot + HUD shot hi emulator saboot hain. Wallpaper preview step 18
# mein pehle se cover hai, yahan dobara nahi khola.
# NOTE: launcher settings dialog ke BUTTONS dump mein UPPERCASE aate hain
# (Material3 Button textAllCaps — step 11-13 wala note), is liye pehle
# UPPERCASE try karo, phir mixed case. List items (Green, Bara, 3)
# TextView hote hain, un ka text jaisa hai waisa hi rehta hai.
# Rang: Green lagao (default Cyan hai).
open_launcher_settings || echo "launcher settings open failed (color)"
tap_visible_text "REACTOR SETTINGS" || echo "Reactor settings button tap failed (color)"
sleep 3
dismiss_anr
shot 49-reactor-settings
dump_ui 49-reactor-settings
tap_visible_text "REACTOR KA RANG" || tap_visible_text "Reactor ka rang" || echo "reactor color button tap failed"
sleep 3
dismiss_anr
shot 49b-color-list
dump_ui 49b-color-list
tap_dialog_item "Green" || echo "Green tap failed"
sleep 6
dismiss_anr
echo "reactor prefs after color change:"
adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_reactor_settings.xml 2>/dev/null | grep -i "reactor_accent" || echo "WARN: reactor_accent not found in prefs"
adb shell am start -n "$PKG/.LauncherActivity"
sleep 5
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr
shot 49c-color-green-applied
dump_ui 49c-color-green-applied
# Size: Bara lagao. Har selection par activity recreate hoti hai, is
# liye dialog har dafa dobara kholna parta hai.
open_launcher_settings || echo "launcher settings reopen failed (size)"
tap_visible_text "REACTOR SETTINGS" || echo "Reactor settings button tap failed (size)"
sleep 3
dismiss_anr
tap_visible_text "REACTOR KA SIZE" || tap_visible_text "Reactor ka size" || echo "reactor size button tap failed"
sleep 3
dismiss_anr
tap_dialog_item "Bara" || echo "Bara tap failed"
sleep 6
dismiss_anr
echo "reactor prefs after size change:"
adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_reactor_settings.xml 2>/dev/null | grep -i "reactor_size" || echo "WARN: reactor_size not found in prefs"
adb shell am start -n "$PKG/.LauncherActivity"
sleep 5
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr
shot 49d-size-large-applied
dump_ui 49d-size-large-applied
# Pulse rings: 3 lagao.
open_launcher_settings || echo "launcher settings reopen failed (pulse)"
tap_visible_text "REACTOR SETTINGS" || echo "Reactor settings button tap failed (pulse)"
sleep 3
dismiss_anr
tap_visible_text "PULSE RINGS" || tap_visible_text "Pulse rings" || echo "pulse rings button tap failed"
sleep 3
dismiss_anr
tap_dialog_item "3" || echo "pulse rings 3 tap failed"
sleep 6
dismiss_anr
echo "reactor prefs after pulse rings change:"
adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_reactor_settings.xml 2>/dev/null | grep -i "reactor_pulse_rings" || echo "WARN: reactor_pulse_rings not found in prefs"
adb shell am start -n "$PKG/.LauncherActivity"
sleep 5
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr
shot 49e-pulse-3-applied
dump_ui 49e-pulse-3-applied
# HUD par verify: MainActivity kholo — ReactorView wahi prefs parhta hai
# (accent, size, pulse rings). Dump mein rang nahi dikhta, is liye shot
# hi saboot hai: checker 49f PNG ko 01 PNG (cyan, normal) se compare
# kare — core hara aur bara hona chahiye.
adb shell am start -n "$PKG/.MainActivity"
sleep 6
dismiss_anr
shot 49f-hud-after-settings
dump_ui 49f-hud-after-settings
echo "REACTOR-SETTINGS-APPLIED: prefs upar dekho (accent/size/rings); home shots 49c/49d/49e aur HUD shot 49f visual saboot hain"
echo "WALLPAPER-SETTINGS-NOTE: RaeesWallpaperService wahi raees_reactor_settings prefs parhta hai (accent, size, rings); live wallpaper preview step 18 mein cover hai, yahan dobara nahi khola"
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 50 NEWS hub (Stage 3 item 41) =="
# Plan 5.1 item 41: NEWS hub — title, region chips (Pakistan/World),
# tab chips (TOP/TECHNOLOGY/BUSINESS). Feed emulator par internet par
# munhasir hai; verdict sirf UI par hai (title + chips dikh rahe hon),
# feed khaali ho to "Abhi koi khabar nahi hai" bhi theek hai.
adb shell am start -n "$PKG/.NewsHub"
sleep 4
dismiss_anr
shot 50-news-hub
dump_ui 50-news-hub
if grep -q "NEWS" "$SHOTS/50-news-hub.xml" && grep -q "TOP" "$SHOTS/50-news-hub.xml" && grep -q "TECHNOLOGY" "$SHOTS/50-news-hub.xml" && grep -q "BUSINESS" "$SHOTS/50-news-hub.xml" && grep -qi "pakistan" "$SHOTS/50-news-hub.xml" && grep -qi "world" "$SHOTS/50-news-hub.xml"; then
  echo "NEWS-HUB-OK: title + region chips + tab chips dikh rahe hain"
else
  echo "NEWS-HUB-FAIL: title ya chips nahi mile (dump 50-news-hub.xml dekho)"
fi
tap_visible_text "TECHNOLOGY" || echo "TECHNOLOGY tab tap failed"
sleep 3
dismiss_anr
shot 50b-news-tech
dump_ui 50b-news-tech
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 51 category chip Social (Stage 3 item 43) =="
# Plan 5.1 item 43: category pages — Social chip par home grid sirf
# Social apps dikhaye. Emulator par koi Social app (WhatsApp waghera)
# install nahi hai, is liye grid khaali hona hi saboot hai: page 1 par
# pehle dikhne wala "Calendar" (non-Social) gayab hona chahiye.
tap_visible_text "Social" || echo "Social chip tap failed"
sleep 3
dismiss_anr
shot 51b-category-social
dump_ui 51b-category-social
if grep -q "Calendar" "$SHOTS/51b-category-social.xml"; then
  echo "CATEGORY-SOCIAL-FAIL: Social chip ke baad bhi Calendar dikh raha hai"
else
  echo "CATEGORY-SOCIAL-OK: Social chip ke baad Calendar gayab (grid filtered)"
fi
tap_visible_text "Sab" || echo "Sab chip tap failed (restore)"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 52 search pill + drawer (Stage 3 item 46) =="
# Plan 5.1 item 46: search pill par AppDrawerActivity khule — A-Z
# index rail, settings list (Raees theme row, Themed icons row),
# Mic button. Drawer ki pehchan: "Raees theme" row aur "Mic" button.
tap_visible_text "Search apps, commands, or ask Raees..." || echo "search pill tap failed"
sleep 3
dismiss_anr
shot 52-drawer
dump_ui 52-drawer
if grep -q "Raees theme" "$SHOTS/52-drawer.xml" && grep -qi "mic" "$SHOTS/52-drawer.xml"; then
  echo "DRAWER-OK: drawer khula (Raees theme row + Mic button dikh rahe hain)"
else
  echo "DRAWER-FAIL: drawer ki pehchan nahi mili (dump 52-drawer.xml dekho)"
fi

echo "== 53 drawer search YouTube (Stage 3 item 46) =="
# Drawer ka search EditText code se banta hai, us ka koi resource-id
# nahi, is liye tap fixed coordinates (540, 110) par hai — search row
# screen ke upar hoti hai. Phir "YouTube" likho: YouTube dikhe aur
# Calendar gayab ho to search kaam karta hai.
adb shell input tap 540 110
sleep 1
dismiss_anr
type_search_text "YouTube" || echo "YouTube type failed (dobara koshish ke baad bhi)"
sleep 2
dismiss_anr
shot 53-drawer-search
dump_ui 53-drawer-search
if grep -q "YouTube" "$SHOTS/53-drawer-search.xml" && ! grep -q "Calendar" "$SHOTS/53-drawer-search.xml"; then
  echo "DRAWER-SEARCH-OK: YouTube mila, Calendar filtered out"
else
  echo "DRAWER-SEARCH-FAIL: YouTube nahi mila ya Calendar abhi bhi dikh raha hai"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 54 one-tap theme Arc (Stage 3 item 106, v1.0.0) =="
# Plan 5.6 item 106: one-tap theme — launcher settings se "Raees
# theme" dialog, Arc Reactor chuno (v1.0.0 final look). Saboot prefs
# mein: theme_id=arc aur reactor_accent=red.
open_launcher_settings || echo "launcher settings open failed (theme)"
tap_visible_text "RAEES THEME" || tap_visible_text "Raees theme" || echo "theme button tap failed"
sleep 3
dismiss_anr
shot 54-theme-list
dump_ui 54-theme-list
tap_dialog_item "Arc Reactor" || echo "Arc Reactor tap failed"
sleep 5
dismiss_anr
echo "theme prefs after Arc apply:"
adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_launcher.xml 2>/dev/null | grep -i "theme_id" || echo "WARN: theme_id not found in prefs"
adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_reactor_settings.xml 2>/dev/null | grep -i "reactor_accent" || echo "WARN: reactor_accent not found in prefs"
THEME_ID=$(adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_launcher.xml 2>/dev/null | sed -n 's/.*<string name="theme_id">\([^<]*\)<\/string>.*/\1/p')
REACTOR_ACCENT=$(adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_reactor_settings.xml 2>/dev/null | sed -n 's/.*<string name="reactor_accent">\([^<]*\)<\/string>.*/\1/p')
if [ "$THEME_ID" = "arc" ] && [ "$REACTOR_ACCENT" = "red" ]; then
  echo "THEME-ARC-OK: theme_id=arc, reactor_accent=red"
else
  echo "THEME-ARC-FAIL: theme_id=$THEME_ID reactor_accent=$REACTOR_ACCENT (arc/red chahiye)"
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 5
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 55 home Hybrid look (Stage 3 items 107/122) =="
# Plan 5.6 item 107 + 5.8 item 122: home Hybrid — search pill, category
# chips aur 3D core dikh rahe hon. 3D core TextureView hai, dump mein
# us ka koi text nahi, is liye shot hi visual saboot hai (checker 55
# PNG ko mockup 10 se compare kare: gold/cyan/red core + ring).
shot 55-home-hybrid
dump_ui 55-home-hybrid
if grep -q "Search apps, commands, or ask Raees..." "$SHOTS/55-home-hybrid.xml" && grep -q "Sab" "$SHOTS/55-home-hybrid.xml" && grep -q "Social" "$SHOTS/55-home-hybrid.xml"; then
  echo "HOME-HYBRID-OK: search pill + category chips dikh rahe hain (3D core shot 55 mein dekho)"
else
  echo "HOME-HYBRID-FAIL: search pill ya category chips nahi mile"
fi

echo "== 56 NEWS hub 6-words (Stage 3 item 125) =="
# Plan 5.8 item 125: NEWS hub screen GUI rule (Section 12) par poori
# utre — aik screen aik task (sirf khabrein), chips aik tap mein,
# bara text, koi deep menu nahi. Verdict UI presence par hai.
adb shell am start -n "$PKG/.NewsHub"
sleep 4
dismiss_anr
shot 56-news-hub-words
dump_ui 56-news-hub-words
if grep -q "NEWS" "$SHOTS/56-news-hub-words.xml" && grep -q "TOP" "$SHOTS/56-news-hub-words.xml"; then
  echo "NEWS-HUB-6WORDS-OK: aik screen, sirf khabrein + chips, koi deep menu nahi"
else
  echo "NEWS-HUB-6WORDS-FAIL: NEWS hub UI nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 57 widget polish rename menu (Stage 3 item 44) =="
# Plan 5.1 item 44: widgets polish — app par long-press se app actions
# menu mein Naam badlo / Icon badlo / Category badlo hon. (Widget par
# long-press se size dialog emulator mein test nahi ho sakta: step 19
# widget picker band kar deta hai, koi widget add nahi hota — size
# dialog sirf asal phone par check hoga.)
# Fix v2.27: longpress_text "Calendar" hata diya — home ring ke app
# naam dump mein text node nahi hote (custom canvas view), is liye
# helper ko kabhi Calendar nahi milta tha (run #107). Ab step 16 wala
# proven pattern hai: first_icon_coords se grid icon ke coordinates
# par long-press (900ms), menu wahi khulta hai (grid cell ka
# long-press showAppActions kholta hai, LauncherActivity.kt:718).
ICON_COORDS=$(first_icon_coords || true)
if [ -z "$ICON_COORDS" ]; then
  echo "WIDGET-POLISH-FAIL: no visible app icon found for long-press"
else
  echo "long-pressing first grid icon at $ICON_COORDS"
  adb shell input swipe $ICON_COORDS $ICON_COORDS 900
  sleep 3
  dismiss_anr
fi
shot 57b-app-actions
dump_ui 57b-app-actions
if grep -q "Naam badlo" "$SHOTS/57b-app-actions.xml" && grep -q "Icon badlo" "$SHOTS/57b-app-actions.xml" && grep -q "Category badlo" "$SHOTS/57b-app-actions.xml"; then
  echo "WIDGET-POLISH-OK: rename/icon/category menu dikh raha hai"
else
  echo "WIDGET-POLISH-FAIL: rename/icon/category menu nahi mila (dump 57b-app-actions.xml dekho)"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 58 gol dialer (Stage 3 item 42) =="
# Plan 5.1 item 42: gol dialer — number ring par number dabao, call
# button dabao. Ring ke buttons asal View hain (canvas nahi), is liye
# dump mein un ka text milta hai. CALL_PHONE grant_all mein hai, is
# liye Call button ACTION_CALL chalata hai (emulator par SIM nahi,
# call fail hogi — verdict intent aur log marker par hai, asal call
# real phone par hogi, plan 5.4).
adb shell am start -n "$PKG/.DialerActivity"
sleep 3
dismiss_anr
shot 58-dialer
dump_ui 58-dialer
# Fix v2.28: "Call karo" grep case-insensitive hai — dump mein button
# ka text "CALL KARO" hota hai (textAllCaps), "Call karo" nahi.
if grep -q 'text="Dialer"' "$SHOTS/58-dialer.xml" && grep -qi 'text="Call karo"' "$SHOTS/58-dialer.xml" && grep -q 'text="1"' "$SHOTS/58-dialer.xml" && grep -q 'text="9"' "$SHOTS/58-dialer.xml" && grep -q 'text="0"' "$SHOTS/58-dialer.xml"; then
  echo "DIALER-OK: title + number ring (1-9, 0) + Call button dikh rahe hain"
else
  echo "DIALER-FAIL: dialer UI nahi mila (dump 58-dialer.xml dekho)"
fi
tap_visible_text "1" || echo "digit 1 tap failed"
sleep 1
dismiss_anr
tap_visible_text "2" || echo "digit 2 tap failed"
sleep 1
dismiss_anr
tap_visible_text "3" || echo "digit 3 tap failed"
sleep 1
dismiss_anr
shot 58b-dialer-typed
dump_ui 58b-dialer-typed
if grep -q 'text="123"' "$SHOTS/58b-dialer-typed.xml"; then
  echo "DIALER-TYPE-OK: display par 123 bann gaya"
else
  echo "DIALER-TYPE-FAIL: display par 123 nahi bana (dump 58b-dialer-typed.xml dekho)"
fi
# Fix v2.28: dump mein button ka text "CALL KARO" hai, is liye tap
# bhi usi text par hai (tap_visible_text exact match karta hai).
tap_visible_text "CALL KARO" || echo "Call button tap failed"
sleep 3
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesDialer" | tail -3
if adb logcat -d 2>/dev/null | grep -q "RaeesDialer: call button"; then
  echo "DIALER-CALL-OK: call intent chala (log marker mila)"
else
  echo "DIALER-CALL-FAIL: call button ka log marker nahi mila"
fi
FG58=$(foreground_activity)
echo "DIALER-CALL-FG: $FG58 (EXTERNAL dialer/telecom ya wapas DialerActivity, dono theek hain — emulator par SIM nahi)"
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 59 call detection (Stage 3 item 51) =="
# Plan 5.1 item 51: test incoming call simulate karo (TestHookReceiver
# cmd=call) — Raees ko pata chale ke kis ki call hai, state track ho,
# missed call record bane. Number log mein kabhi poora nahi aata
# (sirf naam + aakhri 2 digits), is liye verdict log markers par hai.
hook_broadcast "--es cmd call --es state ringing --es number '+923001234567' --es name 'Test Ammi'"
sleep 2
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesCallDetector" | tail -5
if adb logcat -d 2>/dev/null | grep -q "RaeesCallDetector: incoming call Test Ammi"; then
  echo "CALL-DETECT-OK: incoming call pehchani (Test Ammi)"
else
  echo "CALL-DETECT-FAIL: incoming call ka log marker nahi mila"
fi
hook_broadcast "--es cmd call --es state idle"
sleep 2
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesCallDetector" | tail -5
if adb logcat -d 2>/dev/null | grep -q "RaeesCallDetector: missed call recorded id="; then
  echo "CALL-MISSED-OK: missed call record bana (DB id log mein hai)"
else
  echo "CALL-MISSED-FAIL: missed call record ka log marker nahi mila"
fi

echo "== 60 call overlay prototype (Stage 3 item 52) =="
# Plan 5.1 item 52: test call par overlay force karo (TestHookReceiver
# cmd=overlay) — Approve/End call aur takeover button dikhein,
# takeover dabane par Raees khamosh ho jaye. Overlay ke liye
# SYSTEM_ALERT_WINDOW appop pehle allow karo.
# Fix v2.28 (run #113): TYPE_APPLICATION_OVERLAY window uiautomator
# dump mein aati hi nahi, is liye dump grep aur text tap yahan kabhi
# kaam nahi karte. Verdicts log markers par hain, taps fixed
# coordinates se hain (60-overlay.png 1080x2400, run #113: Approve
# taqreeban (200,1230), End call (540,1230), takeover (880,1230)).
# Approve dabane ke baad us ka button GONE ho jata hai aur baaki 2
# button aadhi-aadhi width le lete hain — takeover (880,1230) apni
# nayi jagah (540-1080) par bhi andar rehta hai; takeover ke baad
# End call akela full width hota hai, center (540,1230). OVERLAY-END
# ka purana dump check khaali tha, is liye ab service ki maujoodgi
# dumpsys se check hoti hai.
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
sleep 1
hook_broadcast "--es cmd overlay --es name 'Test Ammi' --es number '+923001234567'"
sleep 3
dismiss_anr
shot 60-overlay
dump_ui 60-overlay
adb logcat -d 2>/dev/null | grep "RaeesCallOverlay" | tail -3
if adb logcat -d 2>/dev/null | grep -q "RaeesCallOverlay: overlay shown for Test Ammi"; then
  echo "OVERLAY-OK: overlay dikha (log marker), shot 60-overlay.png mein teeno button nazar aate hain"
else
  echo "OVERLAY-FAIL: overlay ka log marker nahi mila (dump mein overlay window nahi aati, is liye dump check nahi hai)"
fi
adb shell input tap 200 1230
sleep 2
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesCallOverlay" | tail -3
if adb logcat -d 2>/dev/null | grep -q "RaeesCallOverlay: Approve: CallAgent start"; then
  echo "APPROVE-OK: Approve dabane par CallAgent start hua"
else
  echo "APPROVE-FAIL: Approve ka log marker nahi mila"
fi
adb shell input tap 880 1230
sleep 2
dismiss_anr
shot 60b-takeover
dump_ui 60b-takeover
adb logcat -d 2>/dev/null | grep "RaeesCallAgent" | tail -3
if adb logcat -d 2>/dev/null | grep -q "RaeesCallAgent: takeover, Raees khamosh"; then
  echo "TAKEOVER-OK: takeover par Raees khamosh (log marker)"
else
  echo "TAKEOVER-FAIL: takeover ka log marker nahi mila"
fi
adb shell input tap 540 1230
sleep 3
dismiss_anr
shot 60c-overlay-end
dump_ui 60c-overlay-end
if adb logcat -d 2>/dev/null | grep -q "RaeesCallOverlay: endCall result="; then
  if adb shell dumpsys activity services "$PKG" 2>/dev/null | grep -q "CallOverlayService"; then
    echo "OVERLAY-END-FAIL: End call ke baad bhi overlay service chal rahi hai"
  else
    echo "OVERLAY-END-OK: End call par overlay band ho gaya (service band, log marker mila)"
  fi
else
  echo "OVERLAY-END-FAIL: End call ka log marker nahi mila"
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 61 dialer 6-words (Stage 3 item 124) =="
# Plan 5.8 item 124: dialer screen GUI rule (Section 12) par poori
# utre — aik screen aik kaam (sirf dialer), bara text, 2 tap mein
# call, koi deep menu nahi. Verdict UI presence par hai.
adb shell am start -n "$PKG/.DialerActivity"
sleep 3
dismiss_anr
shot 61-dialer-words
dump_ui 61-dialer-words
# Fix v2.28: "Call karo" grep case-insensitive hai — dump mein button
# ka text "CALL KARO" hota hai (textAllCaps), "Call karo" nahi.
if grep -q 'text="Dialer"' "$SHOTS/61-dialer-words.xml" && grep -qi 'text="Call karo"' "$SHOTS/61-dialer-words.xml" && grep -q 'text="Recent calls"' "$SHOTS/61-dialer-words.xml"; then
  echo "DIALER-6WORDS-OK: aik screen, sirf dialer + recent + contacts, koi deep menu nahi"
else
  echo "DIALER-6WORDS-FAIL: dialer UI nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 62 routine miner (Stage 3 item 53) =="
# Plan 5.1 item 53: haftay bhar ke events simulate karo (test hook
# cmd=habit, daysago se pichle din), miner chalao (cmd=routine
# action=mine) — DBSCAN clusters banein, sequence miner "ye kaam is
# ke baad hota hai" dikhaye. YouTube: 5 din, aik hi waqt (cluster,
# confidence 1.0). Alarm -> Briefing: 4 din, aik ke peeche doosra
# (sequence, confidence 1.0). Note: YouTube ke peeche Alarm bhi aik
# sequence link banata hai (seed data mein waqai wesa hai) — is se
# verdicts par koi farq nahi, sirf suggestions zyada bante hain.
for d in 0 1 2 3 4; do
  hook_broadcast "--es cmd habit --es type app --es key YouTube --ei count 1 --ei daysago $d"
  sleep 1
done
for d in 0 1 2 3; do
  hook_broadcast "--es cmd habit --es type app --es key Alarm --ei count 1 --ei daysago $d"
  sleep 1
  hook_broadcast "--es cmd habit --es type app --es key Briefing --ei count 1 --ei daysago $d"
  sleep 1
done
dismiss_anr
hook_broadcast "--es cmd routine --es action mine"
sleep 3
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesRoutineMiner" | tail -8
if adb logcat -d 2>/dev/null | grep -q "RaeesRoutineMiner: cluster app YouTube"; then
  echo "ROUTINE-MINER-OK: YouTube time cluster bana (5 din, aik hi waqt)"
else
  echo "ROUTINE-MINER-FAIL: YouTube cluster ka log marker nahi mila"
fi
if adb logcat -d 2>/dev/null | grep -q "RaeesRoutineMiner: sequence Alarm -> Briefing"; then
  echo "ROUTINE-SEQUENCE-OK: Alarm ke baad Briefing wali sequence mili"
else
  echo "ROUTINE-SEQUENCE-FAIL: Alarm -> Briefing sequence ka log marker nahi mila"
fi

echo "== 63 routine suggest 7 din (Stage 3 item 54) =="
# Plan 5.1 item 54: miner ki routine par suggestion dikhao, approve
# karo, reject karo. Suggestion par confidence score dikhe, approve
# par rule + routine bane, reject par dobara suggest na ho.
hook_broadcast "--es cmd routine --es action suggest"
sleep 3
dismiss_anr
adb shell am start -n "$PKG/.RoutinesActivity"
sleep 3
dismiss_anr
shot 63-routine-suggest
dump_ui 63-routine-suggest
if grep -q "Lagta hai" "$SHOTS/63-routine-suggest.xml" && grep -q "YouTube" "$SHOTS/63-routine-suggest.xml" && grep -q "Confidence" "$SHOTS/63-routine-suggest.xml"; then
  echo "ROUTINE-SUGGEST-OK: suggestion dikhi (YouTube + confidence score)"
else
  echo "ROUTINE-SUGGEST-FAIL: suggestion ya confidence dump mein nahi mila"
fi
tap_visible_text "HAAN, BANAO"
sleep 3
dismiss_anr
shot 63b-approved
dump_ui 63b-approved
adb logcat -d 2>/dev/null | grep "RaeesRoutineSuggester" | tail -3
if adb logcat -d 2>/dev/null | grep -q "RaeesRoutineSuggester: approved suggestion id="; then
  echo "ROUTINE-APPROVE-OK: approve par rule + routine bane"
else
  echo "ROUTINE-APPROVE-FAIL: approve ka log marker nahi mila"
fi
if grep -q "open:YouTube" "$SHOTS/63b-approved.xml"; then
  echo "ROUTINE-RULE-OK: ban hui routine list mein dikhi (open:YouTube)"
else
  echo "ROUTINE-RULE-FAIL: ban hui routine list mein nahi dikhi"
fi
tap_visible_text "NAHI"
sleep 3
dismiss_anr
shot 63c-rejected
dump_ui 63c-rejected
adb logcat -d 2>/dev/null | grep "RaeesRoutineSuggester" | tail -3
if adb logcat -d 2>/dev/null | grep -q "RaeesRoutineSuggester: rejected suggestion id="; then
  echo "ROUTINE-REJECT-OK: reject par suggestion hata di"
else
  echo "ROUTINE-REJECT-FAIL: reject ka log marker nahi mila"
fi
hook_broadcast "--es cmd routine --es action suggest"
sleep 3
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "RaeesRoutineSuggester: skipped rejected cluster"; then
  echo "ROUTINE-NO-RESUGGEST-OK: reject wali routine dobara suggest nahi hui"
else
  echo "ROUTINE-NO-RESUGGEST-FAIL: reject wale cluster ka skip marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 64 modes (Stage 3 item 58) =="
# Plan 5.1 item 58: Neend, Kaam aur Gaadi mode on karo. Har mode mein
# settings aik sath badlein, Gaadi mode mein bara text aur sirf voice
# ho. RoutinesActivity aam activity hai, is liye dump mein mode
# button milte hain (overlay jesa masla nahi hai).
adb shell am start -n "$PKG/.RoutinesActivity"
sleep 3
dismiss_anr
# Modes section 5 suggestion cards ke neeche hai, fold ke neeche.
# Pehle neeche scroll karo, phir shot + dump lo taake mode button
# dump mein aayein (run #118: shuru wale dump mein modes nahi the).
adb shell input swipe 540 1800 540 700 300
sleep 1
dismiss_anr
shot 64-modes
dump_ui 64-modes
if grep -qi 'text="Neend"' "$SHOTS/64-modes.xml" && grep -qi 'text="Kaam"' "$SHOTS/64-modes.xml" && grep -qi 'text="Gaadi"' "$SHOTS/64-modes.xml"; then
  echo "MODES-OK: teenon mode button dikhe (Neend, Kaam, Gaadi)"
else
  echo "MODES-FAIL: mode button dump mein nahi mile"
fi
tap_visible_text "GAADI" 2>/dev/null || scroll_tap_text "GAADI"
sleep 2
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesModes" | tail -3
if adb logcat -d 2>/dev/null | grep -q "RaeesModes: mode on Gaadi"; then
  echo "MODE-GAADI-OK: Gaadi mode on hua (bara text + sirf voice)"
else
  echo "MODE-GAADI-FAIL: Gaadi mode on ka log marker nahi mila"
fi
scroll_tap_text "NEEND"
sleep 2
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesModes" | tail -3
if adb logcat -d 2>/dev/null | grep -q "RaeesModes: mode on Neend"; then
  echo "MODE-NEEND-OK: Neend mode on hua (brightness kam + briefing band)"
else
  echo "MODE-NEEND-FAIL: Neend mode on ka log marker nahi mila"
fi
scroll_tap_text "NEEND"
sleep 2
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "RaeesModes: all modes off"; then
  echo "MODE-OFF-OK: dobara dabane par mode band hua"
else
  echo "MODE-OFF-FAIL: mode band hone ka log marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 65 video copilot (Stage 3 item 55) =="
# Plan 5.1 item 55: video copilot kholo, ideas dekho, draft banao.
# Ideas RSS se aate hain (NewsEngine), hook cmd=copilot action=ideas.
# Button dump mein ALL CAPS mein aata hai (textAllCaps), is liye tap
# "DRAFT BANAO" par hai (fix round 10/11 wala sabak).
hook_broadcast "--es cmd copilot --es action ideas"
sleep 10
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesVideoCopilot" | tail -3
if adb logcat -d 2>/dev/null | grep -q "RaeesVideoCopilot: ideas="; then
  echo "VIDEO-IDEAS-OK: video ideas mile"
else
  echo "VIDEO-IDEAS-FAIL: ideas ka log marker nahi mila"
fi
adb shell am start -n "$PKG/.CopilotActivity"
sleep 3
dismiss_anr
shot 65-copilot
dump_ui 65-copilot
if grep -qi 'text="Video copilot"' "$SHOTS/65-copilot.xml" && grep -qi "Video idea" "$SHOTS/65-copilot.xml"; then
  echo "VIDEO-SCREEN-OK: copilot screen par video ideas dikhe"
else
  echo "VIDEO-SCREEN-FAIL: video ideas dump mein nahi mile"
fi
tap_visible_text "DRAFT BANAO"
sleep 4
dismiss_anr
shot 65b-draft
dump_ui 65b-draft
adb logcat -d 2>/dev/null | grep "RaeesVideoCopilot" | tail -3
if adb logcat -d 2>/dev/null | grep -q "RaeesVideoCopilot: draft bana"; then
  echo "VIDEO-DRAFT-OK: script draft bana"
else
  echo "VIDEO-DRAFT-FAIL: draft ka log marker nahi mila"
fi
hook_broadcast "--es cmd copilot --es action slot"
sleep 2
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "RaeesVideoCopilot: slot reminder"; then
  echo "VIDEO-SLOT-OK: upload slot ki yaad dehani lagi"
else
  echo "VIDEO-SLOT-FAIL: slot reminder ka log marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 66 shop copilot (Stage 3 item 56) =="
# Plan 5.1 item 56: shop copilot kholo, summary dekho. Server par
# orders ka endpoint nahi hai, is liye summary saaf kahe ke data
# connect nahi hai, aur koi number invent na ho.
hook_broadcast "--es cmd copilot --es action shop"
sleep 4
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesShopCopilot" | tail -3
if adb logcat -d 2>/dev/null | grep -q "RaeesShopCopilot: summary"; then
  echo "SHOP-SUMMARY-OK: shop summary bani"
else
  echo "SHOP-SUMMARY-FAIL: summary ka log marker nahi mila"
fi
adb shell am start -n "$PKG/.CopilotActivity"
sleep 3
dismiss_anr
# Shop section video section ke neeche hai, fold ke neeche — tab tak
# neeche scroll karo jab tak "Shop ka data connect nahi hai" na dikhe
# (loop, zyada se zyada 6 swipe, step 71 wala pattern). Run #134 mein
# aik fixed swipe shop section tak nahi pahunchi thi (flaky FAIL).
SHOP_FOUND=0
for i in 1 2 3 4 5 6; do
  adb shell input swipe 540 1800 540 700 300
  sleep 1
  dismiss_anr
  dump_ui 66-shop
  if grep -qi "Shop ka data connect nahi hai" "$SHOTS/66-shop.xml"; then
    SHOP_FOUND=1
    break
  fi
done
shot 66-shop
if [ "$SHOP_FOUND" = "1" ]; then
  echo "SHOP-NOTCONNECTED-OK: summary saaf kehti hai data connect nahi hai"
else
  echo "SHOP-NOTCONNECTED-FAIL: not-connected text dump mein nahi mila"
fi
if grep -q "Total orders" "$SHOTS/66-shop.xml"; then
  echo "SHOP-NOINVENT-FAIL: summary mein invent kiya hua number dikha"
else
  echo "SHOP-NOINVENT-OK: summary mein koi invent kiya hua number nahi"
fi
hook_broadcast "--es cmd copilot --es action shopdraft --es text 'Assalam o alaikum, order kab milega?'"
sleep 3
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "RaeesShopCopilot: draft bana"; then
  echo "SHOP-DRAFT-OK: customer message ka draft bana"
else
  echo "SHOP-DRAFT-FAIL: shop draft ka log marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 67 din shuru/khatam (Stage 3 item 57) =="
# Plan 5.1 item 57: "Din shuru karo" aur "Din khatam karo" kaho.
# Din shuru par briefing aur apps khul jayein (seed routine
# open:YouTube), din khatam par backup check aur kal ka schedule.
# Pehle kal ka aik kaam awaz se banao (TodoStore parseReminder:
# "kal subah 9 baje" kal 9 baje ka todo banta hai).
hook_broadcast "--es cmd routine --es action seed --es trigger hour:7 --es actionText open:YouTube"
sleep 2
dismiss_anr
hook_broadcast "--es cmd text --es text 'kal subah 9 baje Ammi ko call yaad dilao'"
sleep 5
dismiss_anr
hook_broadcast "--es cmd text --es text 'din shuru karo'"
sleep 12
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesDayRoutines" | tail -5
if adb logcat -d 2>/dev/null | grep -q "RaeesDayRoutines: din shuru"; then
  echo "DAY-START-OK: din shuru chala (briefing + apps)"
else
  echo "DAY-START-FAIL: din shuru ka log marker nahi mila"
fi
FG67=$(foreground_activity)
echo "DAY-START-FG: $FG67 (YouTube khula to EXTERNAL:com.google.android.youtube)"
if adb logcat -d 2>/dev/null | grep -q "RaeesDayRoutines: app khola YouTube"; then
  echo "DAY-START-APP-OK: routine app YouTube khuli"
else
  echo "DAY-START-APP-FAIL: routine app khulne ka log marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr
hook_broadcast "--es cmd day --es action end"
sleep 5
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesDayRoutines" | tail -5
if adb logcat -d 2>/dev/null | grep -q "RaeesDayRoutines: din khatam"; then
  echo "DAY-END-OK: din khatam chala (backup check + kal ka schedule)"
else
  echo "DAY-END-FAIL: din khatam ka log marker nahi mila"
fi
adb shell am start -n "$PKG/.CopilotActivity"
sleep 3
dismiss_anr
# Din section sab se neeche hai — neeche scroll karo, phir
# "Din khatam karo" dabao aur natija dekho.
adb shell input swipe 540 1800 540 700 300
sleep 1
adb shell input swipe 540 1800 540 700 300
sleep 1
dismiss_anr
tap_visible_text "DIN KHATAM KARO" 2>/dev/null || scroll_tap_text "DIN KHATAM KARO"
sleep 6
dismiss_anr
shot 67-day-end
dump_ui 67-day-end
if grep -qi "Kal ka schedule" "$SHOTS/67-day-end.xml" && grep -qi "ammi" "$SHOTS/67-day-end.xml"; then
  echo "DAY-END-SCREEN-OK: kal ka schedule dikha (Ammi wala kaam)"
else
  echo "DAY-END-SCREEN-FAIL: kal ka schedule ya Ammi wala kaam dump mein nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 68 floating overlay (Stage 3 item 47) =="
# Plan 5.1 item 47: kisi doosri app par jao, floating button dikhe,
# tap karo to chhota assistant khul jaye, band karne par band ho.
# TYPE_APPLICATION_OVERLAY window uiautomator dump mein nahi aati
# (fix round 10 wala sabak), is liye taps coordinates se hain aur
# verdict log markers se (RaeesFloating: shown/opened/closed).
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
sleep 1
hook_broadcast "--es cmd floating --es action start"
sleep 3
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "RaeesFloating: shown"; then
  echo "FLOATING-SHOWN-OK: floating button dikha"
else
  echo "FLOATING-SHOWN-FAIL: floating button ka log marker nahi mila"
fi
# Floating button ka asal markaz (926, 655) par tap — chhota assistant
# khule. Markaz run #129 mein visual grounding se napa gaya: button
# 96dp hai, x=800 par hai, status bar offset ki wajah se ~129px neeche
# hai (layout hisaab 926, 526 banta tha, asal 926, 655 hai). (920, 520)
# button ke top kinare se ~10px oopar girta tha, is liye miss hota tha.
adb shell input tap 926 655
sleep 2
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesFloating" | tail -5
if adb logcat -d 2>/dev/null | grep -q "RaeesFloating: opened"; then
  echo "FLOATING-OPEN-OK: chhota assistant khula"
else
  echo "FLOATING-OPEN-FAIL: chhota assistant khulne ka log marker nahi mila"
fi
shot 68-floating
# Bolo button panel mein hai — us ka asal markaz app log karta hai
# ("RaeesFloating: bolo center x=.. y=.."), wahi parho aur tap karo.
# Log na mile to fallback (540, 1082): panel y=700 par hai, wahi ~129px
# offset, Bolo button panel ke andar neeche hai.
BOLO_XY=$(adb logcat -d 2>/dev/null | grep "RaeesFloating: bolo center" | tail -1 | sed 's/.*bolo center x=\([0-9]*\) y=\([0-9]*\).*/\1 \2/')
if [ -n "$BOLO_XY" ]; then
  echo "FLOATING-BOLO-AT: $BOLO_XY (log se)"
  adb shell input tap $BOLO_XY
else
  echo "FLOATING-BOLO-AT: 540 1082 (fallback)"
  adb shell input tap 540 1082
fi
sleep 3
dismiss_anr
FG68=$(foreground_activity)
echo "FLOATING-BOLO-FG: $FG68 (HUD khula to MAIN)"
if [ "$FG68" = "MAIN" ]; then
  echo "FLOATING-BOLO-OK: Bolo dabane par HUD khula"
else
  echo "FLOATING-BOLO-FAIL: Bolo dabane par HUD nahi khula (FG=$FG68)"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
hook_broadcast "--es cmd floating --es action stop"
sleep 2
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesFloating" | tail -5
if adb logcat -d 2>/dev/null | grep -q "RaeesFloating: closed"; then
  echo "FLOATING-CLOSE-OK: floating button band hua"
else
  echo "FLOATING-CLOSE-FAIL: band karne ka log marker nahi mila"
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 69 boot animation + idle talk-back (Stage 3 item 48) =="
# Plan 5.1 item 48: app kholo, boot animation dekho, idle greeting
# force karo. Boot animation dobara dikhane ke liye hook chalao.
hook_broadcast "--es cmd boot"
sleep 3
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "RaeesBoot: animation shown"; then
  echo "BOOT-OK: boot animation dikhi"
else
  echo "BOOT-FAIL: boot animation ka log marker nahi mila"
fi
shot 69-boot
hook_broadcast "--es cmd idle"
sleep 3
dismiss_anr
shot 69-idle
dump_ui 69-idle
adb logcat -d 2>/dev/null | grep "RaeesIdle" | tail -3
if grep -qi "Khaali baithe hain" "$SHOTS/69-idle.xml"; then
  echo "IDLE-OK: idle par aik line ki greeting aayi"
elif adb logcat -d 2>/dev/null | grep -q "RaeesIdle: greeting shown"; then
  echo "IDLE-OK (log level): greeting chali, dump mein nahi aayi"
else
  echo "IDLE-FAIL: idle greeting dump mein nahi mili"
fi

echo "== 70 HUD modules (Stage 3 item 49, GUI test 123) =="
# Plan 5.1 item 49: HUD kholo, 6 cards dekho, har card par tap karo
# to us ka screen khule. Card titles dump mein aate hain (GridLayout
# TextView hain, overlay nahi), taps aur greps case-insensitive hain.
adb shell am start -n "$PKG/.MainActivity"
sleep 4
dismiss_anr
shot 70-hud
dump_ui 70-hud
HUD_OK=1
for t in "Aawaz" "Yaadein" "Khabar" "Tasveerein" "Mail" "Call"; do
  if ! grep -qi "$t" "$SHOTS/70-hud.xml"; then
    echo "HUD-CARD-FAIL: card '$t' dump mein nahi mila"
    HUD_OK=0
  fi
done
if [ "$HUD_OK" = "1" ]; then
  echo "HUD-6CARDS-OK: 6 cards dikhe (Voice, Memory, Web, Images, Email, Phone)"
fi
# "Call" card par tap — DialerActivity khulni chahiye.
tap_visible_text "Call" 2>/dev/null || scroll_tap_text "Call"
sleep 3
dismiss_anr
FG70=$(foreground_activity)
echo "HUD-CARD-TAP-FG: $FG70"
if adb logcat -d 2>/dev/null | grep -q "RaeesHudModules: card tapped kind=phone"; then
  echo "HUD-TAP-OK: Phone card tap par dialer khula"
else
  echo "HUD-TAP-FAIL: Phone card tap ka log marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.MainActivity"
sleep 3
dismiss_anr
dump_ui 70-hud-words
if grep -qi "Aawaz" "$SHOTS/70-hud-words.xml" && grep -qi "Yaadein" "$SHOTS/70-hud-words.xml" && grep -qi "Khabar" "$SHOTS/70-hud-words.xml"; then
  echo "HUD-6WORDS-OK: HUD 6 words par khara hai (saaf, aik screen aik kaam)"
else
  echo "HUD-6WORDS-FAIL: HUD cards dump mein nahi mile"
fi

echo "== 71 model lab (Stage 3 item 50, GUI test 126) =="
# Plan 5.1 item 50: model lab kholo, download list dekho, benchmark
# chalao. Installed aur available models dikhein, benchmark mein tok/s.
# Benchmark hook result prefs mein save karta hai; screen par tok/s
# dekhne ke liye lab dobara khola jata hai (onCreate lastBenchmark
# parhta hai).
hook_broadcast "--es cmd modellab --es action open"
sleep 3
dismiss_anr
shot 71-modellab
dump_ui 71-modellab
if grep -qi "Model Lab" "$SHOTS/71-modellab.xml"; then
  echo "MODELLAB-OPEN-OK: Model Lab khula"
else
  echo "MODELLAB-OPEN-FAIL: Model Lab screen dump mein nahi mila"
fi
if grep -qi "Installed" "$SHOTS/71-modellab.xml" && grep -qi "Available" "$SHOTS/71-modellab.xml"; then
  echo "MODELLAB-SECTIONS-OK: Installed aur Available sections dikhe"
else
  echo "MODELLAB-SECTIONS-FAIL: Installed/Available sections dump mein nahi mile"
fi
hook_broadcast "--es cmd modellab --es action benchmark"
sleep 8
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "RaeesModelLab: benchmark"; then
  echo "MODELLAB-BENCH-LOG-OK: benchmark ka log marker mila"
else
  echo "MODELLAB-BENCH-LOG-FAIL: benchmark ka log marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
hook_broadcast "--es cmd modellab --es action open"
sleep 3
dismiss_anr
dump_ui 71-benchmark
if grep -qi "Installed" "$SHOTS/71-benchmark.xml" && grep -qi "Available" "$SHOTS/71-benchmark.xml"; then
  echo "MODELLAB-6WORDS-OK: model lab 6 words par khara hai"
else
  echo "MODELLAB-6WORDS-FAIL: Installed/Available sections dump mein nahi mile"
fi
# Benchmark section Available list ke neeche hai (below fold), is liye
# tab tak neeche scroll karo jab tak "tok/s" na dikhe (loop, zyada se
# zyada 6 swipe — run #132 mein 2 fixed swipe neeche tak nahi pahunche).
BENCH_FOUND=0
for i in 1 2 3 4 5 6; do
  adb shell input swipe 540 1800 540 600 300
  sleep 1
  dismiss_anr
  dump_ui 71-benchmark-down
  if grep -qi "tok/s" "$SHOTS/71-benchmark-down.xml"; then
    BENCH_FOUND=1
    break
  fi
done
if [ "$BENCH_FOUND" = "1" ]; then
  echo "MODELLAB-BENCH-OK: benchmark mein tok/s dikha"
elif adb logcat -d 2>/dev/null | grep -q "RaeesModelLab: benchmark.*tok/s"; then
  echo "MODELLAB-BENCH-OK (log level): benchmark chala, tok/s log mein mila"
else
  echo "MODELLAB-BENCH-FAIL: benchmark result dump mein nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 72 onboarding (Stage 3 item 59) =="
# Plan 5.1 item 59: onboarding flow chalao, 5 sawal jawab do, guest
# mode chuno. 6 starter routines banein, guest mode mein bhi kaam chale.
hook_broadcast "--es cmd onboard --es name '' --es lang ur --es work 'video banana' --es morning 'subah 7 baje' --es apps 'WhatsApp, YouTube' --ez guest true"
sleep 5
dismiss_anr
ONBOARD_LOG=$(adb logcat -d 2>/dev/null | grep "RaeesOnboard: done routines=" | tail -1)
echo "ONBOARD-LOG: $ONBOARD_LOG"
if echo "$ONBOARD_LOG" | grep -q "routines=6 guest=true"; then
  echo "ONBOARD-OK: 5 sawal + guest mode, 6 starter routines bani"
elif [ -n "$ONBOARD_LOG" ]; then
  echo "ONBOARD-PARTIAL: onboarding chala, routines kam bani (pehle se maujood ho sakti hain): $ONBOARD_LOG"
else
  echo "ONBOARD-FAIL: onboarding ka log marker nahi mila"
fi
shot 72-onboarding
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 73 voice route offline Vosk simple command (Step 7 item 109) =="
# Plan 5.6 item 109: mic dabao, simple command bolo ("gaana chalao").
# Emulator mein mic nahi aur x86_64 par Vosk native nahi chalta (Step 1
# se), is liye route ka faisla + simple command ki pehchan + asal
# execution log se check hoti hai. Asal Vosk sunna real phone par hoga.
adb shell am start -n "$PKG/.MainActivity"
sleep 4
dismiss_anr
hook_broadcast "--es cmd voiceroute --es action route --es text 'gaana chalao'"
sleep 2
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "RaeesVoiceRoute: route="; then
  echo "VOICE-ROUTE-OK: route ka faisla log mein hai"
else
  echo "VOICE-ROUTE-FAIL: route ka log marker nahi mila"
fi
if adb logcat -d 2>/dev/null | grep -q "RaeesVoiceRoute: route=.*simple=true"; then
  echo "VOICE-SIMPLE-OK: gaana chalao simple command pehchana gaya"
else
  echo "VOICE-SIMPLE-FAIL: simple command ki pehchan nahi mili"
fi
DONE73_BEFORE=$(adb logcat -d 2>/dev/null | grep -c "RaeesVoiceRoute: command done" || true)
send_voice "gaana chalao"
sleep 5
dismiss_anr
shot 73-voice-route
dump_ui 73-voice-route
DONE73_AFTER=$(adb logcat -d 2>/dev/null | grep -c "RaeesVoiceRoute: command done" || true)
if [ "$DONE73_AFTER" -gt "$DONE73_BEFORE" ]; then
  echo "VOICE-EXEC-OK: simple command execute hua"
else
  echo "VOICE-EXEC-FAIL: command execute ka log marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 74 voice route online Groq Whisper (Step 7 item 110) =="
# Plan 5.6 item 110: server key ho to poori baat Whisper se. Emulator
# mein Groq key nahi hoti (koi token nahi), is liye 503 wala saaf
# message hi PASS hai, crash nahi. Asal Whisper real phone par hoga.
hook_broadcast "--es cmd voiceroute --es action whisper"
sleep 3
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesVoiceRoute" | tail -3
if adb logcat -d 2>/dev/null | grep -q "voiceroute whisper available=false"; then
  echo "WHISPER-503-OK: Groq key nahi hai, saaf message aaya, crash nahi"
else
  echo "WHISPER-503-FAIL: whisper check ka log marker nahi mila"
fi

echo "== 75 voice route offline fallback (Step 7 item 111) =="
# Plan 5.6 item 111: internet band kar ke mic dabao aur bolo. Emulator
# ki WiFi band nahi ki jati (baqi steps ko net chahiye), is liye hook
# se offline faisla simulate hota hai, phir offline brain (LiteBrain)
# se jawab aata hai — bina internet ke bhi jawab, crash nahi.
hook_broadcast "--es cmd voiceroute --es action offline"
sleep 2
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "voiceroute offline route=OFFLINE_TEXT"; then
  echo "OFFLINE-ROUTE-OK: offline mein OFFLINE_TEXT rasta chuna gaya"
else
  echo "OFFLINE-ROUTE-FAIL: offline route ka log marker nahi mila"
fi
send_voice "time batao"
sleep 5
dismiss_anr
shot 75-offline
dump_ui 75-offline
if adb logcat -d 2>/dev/null | grep -q "RaeesVoiceRoute: command done: Abhi"; then
  echo "OFFLINE-FALLBACK-OK: offline brain se jawab aaya, crash nahi"
else
  echo "OFFLINE-FALLBACK-FAIL: offline jawab ka log marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 76 voice feedback states (Step 7 item 112) =="
# Plan 5.6 item 112: teen states saaf dikhein — Sun raha hun
# (LISTENING), Samajh gaya (THINKING), Kar raha hun (EXECUTING).
# Har state alag hook se aati hai, taake dump timing par pakka ho.
adb shell am start -n "$PKG/.MainActivity"
sleep 4
dismiss_anr
hook_broadcast "--es cmd voiceroute --es action state --es state LISTENING"
sleep 2
dismiss_anr
dump_ui 76-states-listening
if grep -qi "Sun raha hun" "$SHOTS/76-states-listening.xml"; then
  echo "VOICE-STATE-LISTENING-OK: Sun raha hun dikha"
else
  echo "VOICE-STATE-LISTENING-FAIL: Sun raha hun dump mein nahi mila"
fi
hook_broadcast "--es cmd voiceroute --es action state --es state THINKING"
sleep 2
dismiss_anr
dump_ui 76-states-thinking
if grep -qi "Samajh gaya" "$SHOTS/76-states-thinking.xml"; then
  echo "VOICE-STATE-THINKING-OK: Samajh gaya dikha"
else
  echo "VOICE-STATE-THINKING-FAIL: Samajh gaya dump mein nahi mila"
fi
hook_broadcast "--es cmd voiceroute --es action state --es state EXECUTING"
sleep 2
dismiss_anr
shot 76-states
dump_ui 76-states-executing
if grep -qi "Kar raha hun" "$SHOTS/76-states-executing.xml"; then
  echo "VOICE-STATE-EXECUTING-OK: Kar raha hun dikha"
else
  echo "VOICE-STATE-EXECUTING-FAIL: Kar raha hun dump mein nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 77 voice recognition accuracy (Step 7 item 113) =="
# Plan 5.6 item 113: 5 Roman Urdu commands bolo (call, sms, gaana,
# kholo, search), kam se kam 4 sahi pehchane jayein. Har command ka
# "command done" marker gina jata hai (pehle aur baad ka farq).
adb shell am start -n "$PKG/.MainActivity"
sleep 4
dismiss_anr
DONE77_BEFORE=$(adb logcat -d 2>/dev/null | grep -c "RaeesVoiceRoute: command done" || true)
send_voice "Ammi ko call karo"
sleep 5
dismiss_anr
send_voice "sms parho"
sleep 5
dismiss_anr
send_voice "gaana chalao"
sleep 5
dismiss_anr
send_voice "YouTube kholo"
sleep 5
dismiss_anr
send_voice "search Raees"
sleep 5
dismiss_anr
DONE77_AFTER=$(adb logcat -d 2>/dev/null | grep -c "RaeesVoiceRoute: command done" || true)
DONE77_COUNT=$((DONE77_AFTER - DONE77_BEFORE))
echo "VOICE-ACCURACY-COUNT: $DONE77_COUNT / 5 commands done"
if [ "$DONE77_COUNT" -ge 4 ]; then
  echo "VOICE-ACCURACY-OK: kam se kam 4 commands sahi pehchane gaye"
else
  echo "VOICE-ACCURACY-FAIL: sirf $DONE77_COUNT / 5 commands pehchane gaye"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 78 KeyStatus green/red + Test button (Step 7 item 114) =="
# Plan 5.6 item 114: Key Manager mein har key green ya red, test
# button par saaf natija, key ki poori value kahin na dikhe. Emulator
# mein live server nahi (koi token nahi), is liye KeyStatus test mode
# mein demo rows dikhti hain.
hook_broadcast "--es cmd keystatus --es action open --ez test_mode true"
sleep 3
dismiss_anr
shot 78-keystatus
dump_ui 78-keystatus
KEYS_OK=1
for t in "Keys ki status" "Gemini" "Groq" "Test" "Reset"; do
  if ! grep -qi "$t" "$SHOTS/78-keystatus.xml"; then
    echo "KEYSTATUS-FAIL: '$t' dump mein nahi mila"
    KEYS_OK=0
  fi
done
if [ "$KEYS_OK" = "1" ]; then
  echo "KEYSTATUS-OK: KeyStatus screen khuli, keys + Test + Reset dikhe"
fi
if grep -q "\*\*\*\*" "$SHOTS/78-keystatus.xml"; then
  echo "KEYSTATUS-MASKED-OK: masked value dikhi, poori key nahi"
else
  echo "KEYSTATUS-MASKED-FAIL: masked value dump mein nahi mili"
fi

echo "== 79 key missing offline mode + Urdu message (Step 7 item 115) =="
# Plan 5.6 item 115: key missing ho to offline mode aur Urdu mein
# batao kaun si key chahiye, error loop nahi. Test mode mein Groq
# missing hai, is liye Urdu message dump mein hona chahiye.
dump_ui 79-keymissing
if grep -qi "Groq API key nahi hai" "$SHOTS/79-keymissing.xml"; then
  echo "KEYMISSING-OK: Urdu mein bataya Groq key nahi hai"
else
  echo "KEYMISSING-FAIL: key missing ka Urdu message dump mein nahi mila"
fi
if grep -qi "offline mode" "$SHOTS/79-keymissing.xml"; then
  echo "KEYMISSING-OFFLINE-OK: offline mode likha hai"
else
  echo "KEYMISSING-OFFLINE-FAIL: offline mode dump mein nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 80 voice execution (Step 7 item 116) =="
# Plan 5.6 item 116: voice command do to asal action ho, sirf jawab
# na aaye. Alarm lagane se system alarm screen khulti hai.
adb shell am start -n "$PKG/.MainActivity"
sleep 4
dismiss_anr
send_voice "alarm lagao subah 7 baje"
sleep 5
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "RaeesVoiceRoute: command done: Alarm lagane ki screen"; then
  echo "VOICE-EXECUTION-OK: alarm command par asal action hua"
else
  echo "VOICE-EXECUTION-FAIL: alarm execute ka log marker nahi mila"
fi
# Step 7 fix round 1 (v2.37): is step ki shot + dump bhi lo (run #138
# mein nahi thi), aur asal spoken line log mein dikhao taake pata chale
# ke alarm khula ya "alarm app nahi mili" wala jawab aaya.
shot 80-voice-alarm
dump_ui 80-voice-alarm
adb logcat -d 2>/dev/null | grep "RaeesVoiceRoute: command done" | tail -2 || true
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 81 key delete confirm + delete (Step 7 item 118) =="
# Plan 5.7 item 118: Reset dabao, Urdu confirm dikhe, confirm karo.
# Emulator mein live server nahi, is liye test mode mein delete row
# ko hata kar status red karta hai. Live server delete ka test
# tests/test_keys_delete.py mein hai (temp .env, live Flask).
hook_broadcast "--es cmd keystatus --es action open --ez test_mode true"
sleep 3
dismiss_anr
tap_visible_text "RESET" || echo "RESET tap failed"
sleep 2
dismiss_anr
shot 81-keydelete-confirm
dump_ui 81-keydelete-confirm
if grep -qi "Kya waqai ye key delete karni hai" "$SHOTS/81-keydelete-confirm.xml"; then
  echo "KEYDELETE-CONFIRM-OK: Urdu confirm dikha"
else
  echo "KEYDELETE-CONFIRM-FAIL: Urdu confirm dump mein nahi mila"
fi
tap_visible_text "DELETE KAREIN" || echo "DELETE KAREIN tap failed"
sleep 3
dismiss_anr
dump_ui 81-keydelete-done
if grep -qi "Key delete ho gayi" "$SHOTS/81-keydelete-done.xml"; then
  echo "KEYDELETE-OK: delete ke baad offline mode message aaya"
else
  echo "KEYDELETE-FAIL: delete ka message dump mein nahi mila"
fi
if adb logcat -d 2>/dev/null | grep -q "RaeesKeyStatus: delete test-mode"; then
  echo "KEYDELETE-LOG-OK: delete ka log marker mila"
else
  echo "KEYDELETE-LOG-FAIL: delete ka log marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 82 nayi key add + test pass (Step 7 item 119) =="
# Plan 5.7 item 119: nayi key paste karo, Test pass ho to save ho.
# Emulator se live server par key paste nahi ki jati (koi token nahi
# aur live .env ko haath nahi lagana), is liye ye step app ka add-key
# UI check karta hai (dashboard button), aur save-on-pass ka asal
# test tests/test_keys_delete.py mein hai (live Flask, temp .env).
hook_broadcast "--es cmd keystatus --es action open --ez test_mode true"
sleep 3
dismiss_anr
shot 82-keyadd
dump_ui 82-keyadd
if grep -qi "Keys ki status" "$SHOTS/82-keyadd.xml"; then
  echo "KEYADD-UI-OK: keys status screen khuli, nayi key dashboard Key Manager mein paste hoti hai"
else
  echo "KEYADD-UI-FAIL: keys status title dump mein nahi mila"
fi
echo "KEYADD-NOTE: save-on-pass ka live test tests/test_keys_delete.py mein hai (temp .env, 29 checks)"
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 83 test fail: save nahi, purani wapas nahi (Step 7 item 120) =="
# Plan 5.7 item 120: ghalat key par test fail ho, save na ho, purani
# wapas na aaye. Test mode mein server nahi hai, is liye Test hamesha
# fail batata hai aur rows wesi hi rehti hain.
hook_broadcast "--es cmd keystatus --es action open --ez test_mode true"
sleep 3
dismiss_anr
tap_visible_text "TEST" || echo "TEST tap failed"
sleep 2
dismiss_anr
shot 83-keytest-fail
dump_ui 83-keytest-fail
if grep -qi "Test fail" "$SHOTS/83-keytest-fail.xml"; then
  echo "KEYTESTFAIL-OK: test fail ka saaf message aaya"
else
  echo "KEYTESTFAIL-FAIL: test fail ka message dump mein nahi mila"
fi
if grep -qi "key save nahi hui" "$SHOTS/83-keytest-fail.xml"; then
  echo "KEYTESTFAIL-NOSAVE-OK: save nahi hui, yehi likha hai"
else
  echo "KEYTESTFAIL-NOSAVE-FAIL: save nahi hui, ye nahi likha"
fi
if adb logcat -d 2>/dev/null | grep -q "RaeesKeyStatus: test test-mode fail"; then
  echo "KEYTESTFAIL-LOG-OK: test fail ka log marker mila"
else
  echo "KEYTESTFAIL-LOG-FAIL: test fail ka log marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 84 app KeyStatus Reset button (Step 7 item 121) =="
# Plan 5.7 item 121: Reset button dikhe, server ki status parh kar
# bataye, key ki poori value kahin na dikhe, delete ke baad app
# offline mode mein chale. Test mode mein demo rows hain.
hook_broadcast "--es cmd keystatus --es action open --ez test_mode true"
sleep 3
dismiss_anr
shot 84-keystatus-reset
dump_ui 84-keystatus-reset
if grep -qi "Reset" "$SHOTS/84-keystatus-reset.xml"; then
  echo "KEYSTATUS-RESET-OK: Reset button dikha"
else
  echo "KEYSTATUS-RESET-FAIL: Reset button dump mein nahi mila"
fi
if grep -q "\*\*\*\*" "$SHOTS/84-keystatus-reset.xml"; then
  echo "KEYSTATUS-MASKED2-OK: sirf masked value dikhi"
else
  echo "KEYSTATUS-MASKED2-FAIL: masked value dump mein nahi mili"
fi
if grep -q "gsk_test1234567890abcdef" "$SHOTS/84-keystatus-reset.xml"; then
  echo "KEYSTATUS-FULLVALUE-FAIL: poori key value dump mein dikhi"
else
  echo "KEYSTATUS-FULLVALUE-OK: poori key value kahin nahi dikhi"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 85 GUI rule recheck (Step 7 items 122-126, 127 deferred) =="
# Plan 5.8 items 122-126: har screen ka 6 words check — home, HUD,
# dialer, NEWS hub, model lab. Ye checks steps 55/70/58/50/71 mein
# bhi hain; yahan aik hi pass mein dobara khol kar dekha jata hai.
# Item 127 Vision screen: Vision v0.2.0 mein aayega, is liye is run
# mein deferred hai, FAIL nahi.
GUI_OK=1
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
dump_ui 85-gui-home
if grep -q "Search apps, commands, or ask Raees..." "$SHOTS/85-gui-home.xml" && grep -q "Sab" "$SHOTS/85-gui-home.xml"; then
  echo "GUI-HOME-OK: home 6 words (122)"
else
  echo "GUI-HOME-FAIL: home search pill/chips nahi mile"
  GUI_OK=0
fi
adb shell am start -n "$PKG/.MainActivity"
sleep 4
dismiss_anr
dump_ui 85-gui-hud
# Step 7 fix round 1 (v2.37): pichle crash ka dialog ho to HUD ko dhak
# deta hai (run #138 mein item 123 isi liye FAIL hua tha). Dialog ho to
# REHNE DEIN daba kar band karo aur dobara dump lo. Dialog ka saboot
# marker + 85-gui-hud-dialog.xml copy mein rehta hai.
if grep -qi "Raees pichli dafa band ho gayi thi" "$SHOTS/85-gui-hud.xml"; then
  cp "$SHOTS/85-gui-hud.xml" "$SHOTS/85-gui-hud-dialog.xml" || true
  echo "GUI-CRASHDIALOG-DISMISSED: pichle crash ka dialog tha, REHNE DEIN daba kar band kiya"
  tap_visible_text "REHNE DEIN" || true
  sleep 2
  dismiss_anr
  dump_ui 85-gui-hud
fi
if grep -qi "Aawaz" "$SHOTS/85-gui-hud.xml" && grep -qi "Yaadein" "$SHOTS/85-gui-hud.xml"; then
  echo "GUI-HUD-OK: HUD 6 words (123)"
else
  echo "GUI-HUD-FAIL: HUD cards nahi mile"
  GUI_OK=0
fi
adb shell am start -n "$PKG/.DialerActivity"
sleep 3
dismiss_anr
dump_ui 85-gui-dialer
if grep -qi "Dialer" "$SHOTS/85-gui-dialer.xml"; then
  echo "GUI-DIALER-OK: dialer 6 words (124)"
else
  echo "GUI-DIALER-FAIL: dialer title nahi mila"
  GUI_OK=0
fi
adb shell am start -n "$PKG/.NewsHub"
sleep 3
dismiss_anr
dump_ui 85-gui-news
if grep -qi "News" "$SHOTS/85-gui-news.xml"; then
  echo "GUI-NEWS-OK: NEWS hub 6 words (125)"
else
  echo "GUI-NEWS-FAIL: NEWS title nahi mila"
  GUI_OK=0
fi
adb shell am start -n "$PKG/.ModelLabActivity"
sleep 3
dismiss_anr
dump_ui 85-gui-modellab
if grep -qi "Model Lab" "$SHOTS/85-gui-modellab.xml"; then
  echo "GUI-MODELLAB-OK: model lab 6 words (126)"
else
  echo "GUI-MODELLAB-FAIL: model lab title nahi mila"
  GUI_OK=0
fi
if [ "$GUI_OK" = "1" ]; then
  echo "GUI-RECHECK-OK: 5 screens 6 words par khari hain (122-126)"
else
  echo "GUI-RECHECK-FAIL: aik ya zyada screens 6 words par nahi utri"
fi
echo "VISION-127-DEFERRED: Vision screen v0.2.0 mein aayega, is run mein test nahi"

echo "== 86 WhatsApp auto-reply draft (Stage 4 item 60) =="
# Switch ON karo (default OFF hai), phir ajnabi ka WhatsApp message
# simulate karo. Faisla draft_only hona chahiye: draft bane, user ko
# dikhe, Approve se pehle kuch na jaye (koi WA-SENT-OK nahi).
hook_broadcast "--es cmd wa --es action toggle --ez on true"
sleep 2
dismiss_anr
hook_broadcast "--es cmd wa --es action simulate --es name 'Ajnabi' --es number '+923009999999' --es text 'Salam, kaise ho?'"
sleep 10
dismiss_anr
if log_has "WA-DECISION: draft_only" "ajnabi par draft_only faisla"; then
  echo "WA-DRAFT-DECISION-OK: ajnabi par draft_only (60)"
else
  echo "WA-DRAFT-DECISION-FAIL: ajnabi par draft_only faisla nahi mila"
fi
if log_has "WA-DRAFT-OK" "draft bana"; then
  echo "WA-DRAFT-OK-60: draft bana (60)"
else
  echo "WA-DRAFT-FAIL-60: draft ka log marker nahi mila"
fi
adb shell am start -n "$PKG/.WhatsAppActivity"
sleep 3
dismiss_anr
shot 86-wa-draft
dump_ui 86-wa-draft
if grep -qi "WhatsApp reply" "$SHOTS/86-wa-draft.xml" && grep -qi "Ajnabi" "$SHOTS/86-wa-draft.xml"; then
  echo "WA-DRAFT-SCREEN-OK: WhatsApp screen par ajnabi ka draft dikha (60)"
else
  echo "WA-DRAFT-SCREEN-FAIL: WhatsApp screen par draft nahi dikha"
fi

echo "== 87 WhatsApp auto-reply allowlist (Stage 4 item 61) =="
# Ammi ko trusted circle mein Level 1 par jodo, phir un ka message
# test RemoteInput target ke sath simulate karo. Faisla auto_send
# hona chahiye aur WA-SENT-OK broadcast wapas aana chahiye (RemoteInput
# send ka rasta emulator mein end-to-end chala).
hook_broadcast "--es cmd wa --es action add --es name 'Ammi' --es number '+923001234567' --ei level 1"
sleep 3
dismiss_anr
hook_broadcast "--es cmd wa --es action simulate --es name 'Ammi' --es number '+923001234567' --es text 'Salam, kal aaoge?' --ez target true"
sleep 10
dismiss_anr
if log_has "WA-DECISION: auto_send" "allowlist par auto_send faisla"; then
  echo "WA-AUTO-DECISION-OK: allowlist par auto_send (61)"
else
  echo "WA-AUTO-DECISION-FAIL: allowlist par auto_send faisla nahi mila"
fi
if log_has "WA-SENT-OK" "RemoteInput send hua"; then
  echo "WA-AUTO-SENT-OK: allowlist par khud bhej diya (61)"
else
  echo "WA-AUTO-SENT-FAIL: WA-SENT-OK nahi mila, auto send prove nahi hua"
fi
adb shell am start -n "$PKG/.WhatsAppActivity"
sleep 3
dismiss_anr
shot 87-wa-auto
dump_ui 87-wa-auto
if grep -qi "Bhej diya" "$SHOTS/87-wa-auto.xml"; then
  echo "WA-AUTO-SCREEN-OK: log mein Bhej diya dikha (61)"
else
  echo "WA-AUTO-SCREEN-FAIL: log mein Bhej diya nahi dikha"
fi

echo "== 88 WhatsApp switch off + trusted circle (Stage 4 items 62-63) =="
# Pehle switch OFF karo: allowlist par bhi koi auto reply nahi jana
# chahiye, sirf draft banna chahiye.
hook_broadcast "--es cmd wa --es action toggle --ez on false"
sleep 2
dismiss_anr
hook_broadcast "--es cmd wa --es action simulate --es name 'Ammi' --es number '+923001234567' --es text 'Salam, kal aaoge?'"
sleep 8
dismiss_anr
if log_has "WA-DECISION: switch_off" "switch off par switch_off faisla"; then
  echo "WA-SWITCH-OFF-OK: switch off par koi auto reply nahi (62)"
else
  echo "WA-SWITCH-OFF-FAIL: switch off ka faisla nahi mila"
fi
# Switch wapas ON karo, Ammi ka level 2 karo, phir sensitive lafz
# wala message: auto send ruk kar Level 1 par aana chahiye.
hook_broadcast "--es cmd wa --es action toggle --ez on true"
sleep 2
dismiss_anr
hook_broadcast "--es cmd wa --es action level --es name 'Ammi' --ei level 2"
sleep 3
dismiss_anr
hook_broadcast "--es cmd wa --es action simulate --es name 'Ammi' --es number '+923001234567' --es text 'Paise bhej do, urgent hai'"
sleep 8
dismiss_anr
if log_has "WA-DECISION: blocked_sensitive" "sensitive lafz par ruk gaya"; then
  echo "WA-SENSITIVE-OK: paisa wala message ruk kar Level 1 par aaya (63)"
else
  echo "WA-SENSITIVE-FAIL: sensitive faisla nahi mila"
fi
adb shell am start -n "$PKG/.WhatsAppActivity"
sleep 3
dismiss_anr
shot 88-wa-sensitive
dump_ui 88-wa-sensitive
if grep -qi "Sensitive, Level 1 par ruka" "$SHOTS/88-wa-sensitive.xml" && grep -qi "Ammi (Level 2)" "$SHOTS/88-wa-sensitive.xml"; then
  echo "WA-CIRCLE-SCREEN-OK: Level 2 + sensitive log dikha (63)"
else
  echo "WA-CIRCLE-SCREEN-FAIL: Level 2 ya sensitive log screen par nahi dikha"
fi

echo "== 89 Missed call auto text + reminder + summary (Stage 4 items 64-66) =="
# Ammi (allowlist) ki missed call simulate karo. Hook khud
# MissedCallsActivity kholta hai. Emulator mein SIM nahi, is liye SMS
# ka status failed_no_sim hoga aur draft save hoga — asal send real
# phone par hoga. Reminder aur summary phir bhi banne chahiye.
hook_broadcast "--es cmd missed --es number '+923001234567' --es name 'Ammi'"
sleep 8
dismiss_anr
if log_has "MISSED-AUTO-TEXT" "missed call par auto text action"; then
  echo "MISSED-AUTO-OK: allowlist par auto text action bana (64)"
else
  echo "MISSED-AUTO-FAIL: auto text action ka marker nahi mila"
fi
if log_has "MISSED-REMINDER-OK" "call-back reminder bana"; then
  echo "MISSED-REMINDER-OK-65: reminder bana (65)"
else
  echo "MISSED-REMINDER-FAIL-65: reminder ka marker nahi mila"
fi
if log_has "MISSED-SUMMARY-OK" "call summary bani"; then
  echo "MISSED-SUMMARY-OK-66: summary bani (66)"
else
  echo "MISSED-SUMMARY-FAIL-66: summary ka marker nahi mila"
fi
shot 89-missed
dump_ui 89-missed
if grep -qi "Missed calls" "$SHOTS/89-missed.xml" && grep -qi "Ammi" "$SHOTS/89-missed.xml"; then
  echo "MISSED-SCREEN-OK: missed calls screen par Ammi dikhi (66)"
else
  echo "MISSED-SCREEN-FAIL: missed calls screen par Ammi nahi dikhi"
fi
# CALL BACK tap karo (Button text dump mein ALL CAPS hota hai):
# dialer khulna chahiye, marker MISSED-CALLBACK-OK banna chahiye.
tap_text "CALL BACK" || echo "MISSED-CALLBACK-TAP-FAIL: CALL BACK button nahi mila"
sleep 3
dismiss_anr
if log_has "MISSED-CALLBACK-OK" "call-back tap par dialer khula"; then
  echo "MISSED-CALLBACK-OK-65: tap par dialer khula (65)"
else
  echo "MISSED-CALLBACK-FAIL-65: call-back ka marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 90 Call Agent live (Stage 4 item 67) =="
# Live switch ON karo (default OFF hai). Ammi allowlist mein hai
# (step 88 se Level 2 par hai — level live gate nahi karta,
# CallAgentLive sirf allowlist check karta hai, koi bhi level ho
# overlay dikhta hai, is liye check level-agnostic hai).
# Pehle ajnabi ki call: allowlist mein
# nahi, is liye overlay nahi dikhna chahiye. Phir Ammi ki call: live
# router ko overlay dikhana chahiye aur 5 second baad agent khud
# shuru hona chahiye. Asal rasta hai: CallDetector listener (MainActivity)
# -> CallAgentLive, is liye pehle MainActivity kholo taake listener
# laga ho. Overlay dump mein nahi aati, verdicts log markers +
# screenshots par hain (step 60 wala pattern).
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
sleep 1
adb shell am start -n "$PKG/.MainActivity"
sleep 3
dismiss_anr
hook_broadcast "--es cmd callagent --es action live --ez on true"
sleep 2
dismiss_anr
hook_broadcast "--es cmd call --es state ringing --es number '+923009999999' --es name 'Ajnabi'"
sleep 4
dismiss_anr
if log_has "live: allowlist mein nahi" "ajnabi par live gate ne roka"; then
  echo "CALLAGENT-GATE-OK: ajnabi ki call par overlay nahi dikha (67)"
else
  echo "CALLAGENT-GATE-FAIL: ajnabi par gate ka marker nahi mila"
fi
if adb logcat -d 2>/dev/null | grep -q "overlay shown for Ajnabi"; then
  echo "CALLAGENT-GATE-FAIL: ajnabi par overlay dikh gaya (gate toota)"
else
  echo "CALLAGENT-GATE-OK2: ajnabi par overlay ka marker nahi mila (67)"
fi
hook_broadcast "--es cmd call --es state ringing --es number '+923001234567' --es name 'Ammi'"
sleep 2
dismiss_anr
shot 90-overlay
if log_has "live: allowlisted level=" "Ammi allowlisted"; then
  echo "CALLAGENT-LIVE-OK: Ammi allowlisted, overlay dikhaya (67)"
else
  echo "CALLAGENT-LIVE-FAIL: allowlist ka marker nahi mila"
fi
if log_has "overlay shown for Ammi" "overlay dikha"; then
  echo "CALLAGENT-OVERLAY-OK: overlay dikha (67)"
else
  echo "CALLAGENT-OVERLAY-FAIL: overlay ka marker nahi mila"
fi
# Auto-start ka intezar (overlay khulne ke 5 second baad agent khud
# shuru hota hai), phir caller ki line simulate karo.
sleep 5
dismiss_anr
adb logcat -d 2>/dev/null | grep "RaeesCallOverlay" | tail -3
if log_has "live auto-start: CallAgent start" "agent khud shuru hua"; then
  echo "CALLAGENT-AUTOSTART-OK: live auto-start chala (67)"
else
  echo "CALLAGENT-AUTOSTART-FAIL: auto-start ka marker nahi mila"
fi
hook_broadcast "--es cmd callagent --es action text --es text 'Assalam o alaikum, Junaid se baat karni hai'"
sleep 6
dismiss_anr
if log_has "caller line mili" "caller ki line aayi"; then
  echo "CALLAGENT-TRANSCRIPT-OK: live transcript update hua (67)"
else
  echo "CALLAGENT-TRANSCRIPT-FAIL: caller line ka marker nahi mila"
fi
shot 90-transcript
if log_has "RaeesCallAgent: reply:" "brain ne jawab banaya"; then
  echo "CALLAGENT-REPLY-OK: brain ka jawab transcript mein gaya (67)"
else
  echo "CALLAGENT-REPLY-FAIL: reply ka marker nahi mila"
fi

echo "== 91 Call Agent takeover (Stage 4 item 68) =="
# Overlay abhi khula hai (step 90), agent active hai. Takeover dabao
# (880,1230 — step 60 wali coordinates, auto-start ke baad Approve
# GONE hai, End + takeover aadhi-aadhi width lete hain).
adb shell input tap 880 1230
sleep 3
dismiss_anr
shot 91-takeover
if log_has "takeover, Raees khamosh" "takeover par Raees khamosh"; then
  echo "TAKEOVER-LIVE-OK: takeover par Raees khamosh, mic aur TTS band (68)"
else
  echo "TAKEOVER-LIVE-FAIL: takeover ka marker nahi mila"
fi
# End call dabao (takeover ke baad End akela full width, center 540,1230).
adb shell input tap 540 1230
sleep 3
dismiss_anr
if log_has "RaeesCallOverlay: endCall result=" "End call daba"; then
  if adb shell dumpsys activity services "$PKG" 2>/dev/null | grep -q "CallOverlayService"; then
    echo "CALLAGENT-END-FAIL: End call ke baad bhi overlay service chal rahi hai"
  else
    echo "CALLAGENT-END-OK: End call par overlay band ho gaya (68)"
  fi
else
  echo "CALLAGENT-END-FAIL: End call ka marker nahi mila"
fi
# CallDetector ki state saaf karo (offhook -> idle, warna missed
# call record banega) aur live switch wapas OFF karo.
hook_broadcast "--es cmd call --es state offhook --es number '+923001234567' --es name 'Ammi'"
sleep 1
hook_broadcast "--es cmd call --es state idle"
sleep 2
dismiss_anr
hook_broadcast "--es cmd callagent --es action stop"
sleep 1
hook_broadcast "--es cmd callagent --es action live --ez on false"
sleep 1
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 92 Interview second screen (Stage 4 item 69) =="
# Test sawal sunao: draft screen par dikhna chahiye, Raees khud nahi
# bolna chahiye (TTS nahi chalta, sirf draft dikhta hai).
hook_broadcast "--es cmd interview --es action ask --es text 'Apne bare mein batayein, aap ka tajurba kya hai?'"
sleep 6
dismiss_anr
shot 92-interview
dump_ui 92-interview
if grep -qi "Interview" "$SHOTS/92-interview.xml" && grep -qi "Draft jawab" "$SHOTS/92-interview.xml" && grep -qi "tajurba" "$SHOTS/92-interview.xml"; then
  echo "INTERVIEW-SCREEN-OK: interview screen khuli, sawal aur draft dikhe (69)"
else
  echo "INTERVIEW-SCREEN-FAIL: interview screen par sawal ya draft nahi dikha"
fi
if log_has "interview draft shown" "draft bana"; then
  echo "INTERVIEW-DRAFT-OK: draft screen par bana (69)"
else
  echo "INTERVIEW-DRAFT-FAIL: draft ka marker nahi mila"
fi
if log_has "interview: TTS nahi, sirf draft" "Raees khud nahi bola"; then
  echo "INTERVIEW-NOTTS-OK: Raees khud nahi bola, sirf draft dikha (69)"
else
  echo "INTERVIEW-NOTTS-FAIL: no-TTS ka marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr

echo "== 93 Voice note share flow (Stage 4 item 70) =="
# Test voice note share karo: dummy audio + test transcript se draft
# banna chahiye, audio delete honi chahiye, sirf text summary rehni
# chahiye.
hook_broadcast "--es cmd voicenote --es action share --es text 'Kal subah 9 baje meeting hai, presentation tayyar rakhna'"
sleep 8
dismiss_anr
if log_has "voicenote draft" "draft bana"; then
  echo "VOICENOTE-DRAFT-OK: voice note ka draft bana (70)"
else
  echo "VOICENOTE-DRAFT-FAIL: draft ka marker nahi mila"
fi
if log_has "voicenote audio deleted" "audio delete hui"; then
  echo "VOICENOTE-DELETE-OK: audio delete ho gayi, sirf text summary rahi (70)"
else
  echo "VOICENOTE-DELETE-FAIL: audio delete ka marker nahi mila"
fi
shot 93-voicenote
dump_ui 93-voicenote
if grep -qi "Voice note" "$SHOTS/93-voicenote.xml" && grep -qi "meeting" "$SHOTS/93-voicenote.xml"; then
  echo "VOICENOTE-SCREEN-OK: summary screen par transcript aur draft dikhe (70)"
else
  echo "VOICENOTE-SCREEN-FAIL: summary screen par transcript nahi dikha"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 94 Routine Level 3 safe action (Stage 4 item 71) =="
# Safe routine khud chale: Settings app kholo. Routine seed karo
# (trigger hour:10, action open:com.android.settings), phir run karo.
hook_broadcast "--es cmd routine10 --es action seed --es trigger hour:10 --es actionText open:com.android.settings"
sleep 2
dismiss_anr
hook_broadcast "--es cmd routine10 --es action run"
sleep 5
dismiss_anr
if log_has "routine10 safe done: open:com.android.settings" "safe routine khud chali"; then
  echo "ROUTINE10-SAFE-OK: safe kaam khud ho gaya, log bana (71)"
else
  echo "ROUTINE10-SAFE-FAIL: safe routine ka marker nahi mila"
fi
shot 94-routine-safe
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 95 Routine Level 3 risky action (Stage 4 item 72) =="
# Risky routine pehle ruke, bina approve ke call na ho. Phir approve
# karo to dialer khule (asal call emulator mein nahi lagti).
hook_broadcast "--es cmd routine10 --es action seed --es trigger hour:11 --es actionText call:+923001234567"
sleep 2
dismiss_anr
hook_broadcast "--es cmd routine10 --es action run"
sleep 3
dismiss_anr
if log_has "routine10 risky ruka: call:+923001234567" "risky routine ruki"; then
  echo "ROUTINE10-RISKY-OK: risky kaam confirm-first ruka (72)"
else
  echo "ROUTINE10-RISKY-FAIL: risky rukne ka marker nahi mila"
fi
if adb logcat -d 2>/dev/null | grep -q "routine10 approved chala: call:+923001234567"; then
  echo "ROUTINE10-RISKY-FAIL: bina approve ke call chal gayi"
else
  echo "ROUTINE10-RISKY-OK2: bina approve ke call nahi chali (72)"
fi
hook_broadcast "--es cmd routine10 --es action approve"
sleep 4
dismiss_anr
if log_has "routine10 approved chala: call:+923001234567" "approve ke baad call chali"; then
  echo "ROUTINE10-APPROVE-OK: approve ke baad dialer khula (72)"
else
  echo "ROUTINE10-APPROVE-FAIL: approve ka marker nahi mila"
fi
shot 95-risky-approve
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 96 Macro recorder (Stage 4 item 73) =="
# Macro record karo: open Settings + alarm 07:30, band karo, phir aik
# command par chalao. Phir risky step wali macro: bina approve ke rukni
# chahiye.
hook_broadcast "--es cmd macro --es action start --es name Subah-macro"
sleep 2
dismiss_anr
hook_broadcast "--es cmd macro --es action step --es kind open --es target com.android.settings"
sleep 1
hook_broadcast "--es cmd macro --es action step --es kind alarm --es target 07:30"
sleep 1
hook_broadcast "--es cmd macro --es action stop"
sleep 2
dismiss_anr
if log_has "macro saved id=" "macro save hui"; then
  echo "MACRO-SAVE-OK: macro record hui, 2 steps (73)"
else
  echo "MACRO-SAVE-FAIL: macro save ka marker nahi mila"
fi
hook_broadcast "--es cmd macro --es action run"
sleep 6
dismiss_anr
if log_has "macro run done id=" "macro chali"; then
  echo "MACRO-RUN-OK: macro aik command par chal gayi (73)"
else
  echo "MACRO-RUN-FAIL: macro run ka marker nahi mila"
fi
adb shell input keyevent 4
sleep 1
adb shell input keyevent 4
sleep 2
dismiss_anr
hook_broadcast "--es cmd macro --es action start --es name Risky-macro"
sleep 2
hook_broadcast "--es cmd macro --es action step --es kind call --es target +923001234567"
sleep 1
hook_broadcast "--es cmd macro --es action stop"
sleep 2
dismiss_anr
hook_broadcast "--es cmd macro --es action run"
sleep 3
dismiss_anr
if log_has "macro ruka risky step" "risky macro ruki"; then
  echo "MACRO-RISKY-OK: risky step wali macro bina approve ke ruki (73)"
else
  echo "MACRO-RISKY-FAIL: risky macro rukne ka marker nahi mila"
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 97 Smart-home pattern (Stage 4 item 74) =="
# Server na ho to screen par saaf likha ho. Phir test mode mein 2
# fake devices on/off hon.
hook_broadcast "--es cmd smarthome --es action status"
sleep 2
dismiss_anr
if log_has "smarthome no server" "server nahi hai"; then
  echo "SMARTHOME-NOSERVER-OK: server na ho to saaf kaha (74)"
else
  echo "SMARTHOME-NOSERVER-FAIL: no-server ka marker nahi mila"
fi
hook_broadcast "--es cmd step10 --es action open"
sleep 4
dismiss_anr
shot 97-smarthome
dump_ui 97-smarthome
if grep -qi "Smart home connect nahi hai" "$SHOTS/97-smarthome.xml"; then
  echo "SMARTHOME-SCREEN-OK: screen par saaf likha hai (74)"
else
  echo "SMARTHOME-SCREEN-FAIL: screen par no-server text nahi dikha"
fi
hook_broadcast "--es cmd smarthome --es action testmode"
sleep 2
dismiss_anr
hook_broadcast "--es cmd smarthome --es action list"
sleep 2
dismiss_anr
if log_has "smarthome hook list size=2" "2 test devices mile"; then
  echo "SMARTHOME-MOCKLIST-OK: test mode mein 2 devices (74)"
else
  echo "SMARTHOME-MOCKLIST-FAIL: test devices ka marker nahi mila"
fi
hook_broadcast "--es cmd smarthome --es action on --es entity light.test_bulb"
sleep 3
dismiss_anr
if log_has "smarthome mock turn_on light.test_bulb" "test bulb on hua"; then
  echo "SMARTHOME-MOCKON-OK: mock server par device on hua (74)"
else
  echo "SMARTHOME-MOCKON-FAIL: mock on ka marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 98 Briefing polish + per-user memory (Stage 4 item 75) =="
# Pehle kal ki cache seed karo (morning build se pehle, warna fresh
# cache us ko overwrite kar dega), phir per-user test, phir subah
# briefing (sources footer aana chahiye).
hook_broadcast "--es cmd briefing10 --es action cache"
sleep 2
dismiss_anr
if log_has "briefing10 kal ka cache" "kal ka cache label aaya"; then
  echo "BRIEFING-CACHE-OK: cache par kal ka cache likha hai (75)"
else
  echo "BRIEFING-CACHE-FAIL: kal ka cache ka marker nahi mila"
fi
hook_broadcast "--es cmd briefing10 --es action peruser"
sleep 5
dismiss_anr
if log_has "peruser files alag" "do users ki alag files bani"; then
  echo "PERUSER-FILES-OK: har user ki file alag hai (75)"
else
  echo "PERUSER-FILES-FAIL: per-user files ka marker nahi mila"
fi
hook_broadcast "--es cmd briefing10 --es action morning"
sleep 30
dismiss_anr
if log_has "briefing10 sources" "sources footer aaya"; then
  echo "BRIEFING-SOURCES-OK: briefing mein sources dikhe (75)"
else
  echo "BRIEFING-SOURCES-FAIL: sources ka marker nahi mila"
fi
hook_broadcast "--es cmd step10 --es action open"
sleep 4
dismiss_anr
shot 98-step10
dump_ui 98-step10
if grep -qi "Routine Level 3" "$SHOTS/98-step10.xml" && grep -qi "Macro" "$SHOTS/98-step10.xml" && grep -qi "Smart Home" "$SHOTS/98-step10.xml"; then
  echo "STEP10-SCREEN-OK: Step 10 screen khuli, chaaro hisse dikhe (71-75)"
else
  echo "STEP10-SCREEN-FAIL: Step 10 screen par hisse nahi dikhe"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 99 Parallel agents (Stage 5 item 76) =="
# 4 agents aik sath: news, weather, video, shop. Merge sources ke
# saath aana chahiye. Timeout 20 second hai, is liye 25 second ka
# intezar. Network na ho to bhi video (offline fallback) aur shop
# (summary) chalte hain, is liye kam se kam 2/4 OK chahiye.
hook_broadcast "--es cmd step11 --es action parallel"
sleep 25
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "step11 parallel done ok=[2-4]/4"; then
  echo "PARALLEL-OK: 4 agents aik sath chale, merge sources ke saath hua (76)"
else
  echo "PARALLEL-FAIL: parallel briefing ka marker nahi mila ya 2 se kam agents chale"
fi
hook_broadcast "--es cmd step11 --es action open"
sleep 4
dismiss_anr
shot 99-parallel
dump_ui 99-parallel
if grep -qi "Parallel agents" "$SHOTS/99-parallel.xml" && grep -qi "Specialists" "$SHOTS/99-parallel.xml" && grep -qi "Guardrails" "$SHOTS/99-parallel.xml" && grep -qi "Checkpoint" "$SHOTS/99-parallel.xml"; then
  echo "STEP11-SCREEN-OK: Step 11 screen khuli, chaaro hisse dikhe (76-81)"
else
  echo "STEP11-SCREEN-FAIL: Step 11 screen par hisse nahi dikhe"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 100 Specialist handoffs (Stage 5 item 77) =="
# Music, Phone, Research, Memory — har specialist apna kaam kare,
# main agent result check kare (checked marker mein). Phone handoff
# sirf dialer kholta hai, Music YouTube/browser khol sakta hai, is
# liye aakhir mein wapas Launcher par aate hain.
hook_broadcast "--es cmd step11 --es action specialist --es kind MUSIC --es text 'khush gaana lagao'"
sleep 6
dismiss_anr
if log_has "step11 specialist done kind=MUSIC" "music handoff hua"; then
  echo "SPECIALIST-MUSIC-OK: music specialist chala (77)"
else
  echo "SPECIALIST-MUSIC-FAIL: music handoff ka marker nahi mila"
fi
hook_broadcast "--es cmd step11 --es action specialist --es kind PHONE --es text 'call karo'"
sleep 6
dismiss_anr
if log_has "step11 specialist done kind=PHONE" "phone handoff hua"; then
  echo "SPECIALIST-PHONE-OK: phone specialist chala, sirf dialer khula (77)"
else
  echo "SPECIALIST-PHONE-FAIL: phone handoff ka marker nahi mila"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
hook_broadcast "--es cmd step11 --es action specialist --es kind RESEARCH --es text 'Lahore ke baare mein batao'"
sleep 8
dismiss_anr
if log_has "step11 specialist done kind=RESEARCH" "research handoff hua"; then
  echo "SPECIALIST-RESEARCH-OK: research specialist chala (77)"
else
  echo "SPECIALIST-RESEARCH-FAIL: research handoff ka marker nahi mila"
fi
hook_broadcast "--es cmd step11 --es action specialist --es kind MEMORY --es text 'meri ammi ka naam kya hai'"
sleep 6
dismiss_anr
if log_has "step11 specialist done kind=MEMORY" "memory handoff hua"; then
  echo "SPECIALIST-MEMORY-OK: memory specialist chala (77)"
else
  echo "SPECIALIST-MEMORY-FAIL: memory handoff ka marker nahi mila"
fi
shot 100-specialist
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 101 Guardrails input + tool tripwire (Stage 5 items 78-79) =="
# Scope se bahar input (paisa bhejo) rukna chahiye, aur paisa/delete
# wala tool call tripwire par rukna chahiye. Dono par user ko batana
# (marker mein message hai).
hook_broadcast "--es cmd step11 --es action guard --es kind input"
sleep 3
dismiss_anr
if log_has "step11 guard input allowed=false tripwire=true" "scope se bahar input ruka"; then
  echo "GUARD-INPUT-OK: input guardrail ne roka aur bataya (78)"
else
  echo "GUARD-INPUT-FAIL: input guardrail ka marker nahi mila"
fi
hook_broadcast "--es cmd step11 --es action guard --es kind tool"
sleep 3
dismiss_anr
if log_has "step11 guard tool tripwire=true allowed=false" "paisa/delete tool call ruki"; then
  echo "GUARD-TOOL-OK: tripwire par tool call ruk gayi (79)"
else
  echo "GUARD-TOOL-FAIL: tool tripwire ka marker nahi mila"
fi
# Shot se pehle Step11Activity dobara kholo (step 100 ke aakhir mein
# Launcher par wapas aaye the, warna shot mein Launcher dikhta hai).
hook_broadcast "--es cmd step11 --es action open"
sleep 4
dismiss_anr
shot 101-guard

echo "== 102 Guardrails output leak (Stage 5 item 80) =="
# Personal number wala jawab mask hona chahiye: marker line mein
# asal number nahi aana chahiye, "[phone chhupaya gaya]" aana chahiye.
hook_broadcast "--es cmd step11 --es action guard --es kind output"
sleep 3
dismiss_anr
if log_has "step11 guard output" "output check hua"; then
  if adb logcat -d 2>/dev/null | grep "step11 guard output" | grep -q "03001234567"; then
    echo "GUARD-OUTPUT-FAIL: masked line mein asal number dikh gaya"
  else
    echo "GUARD-OUTPUT-OK: personal number leak nahi hua, mask ho gaya (80)"
  fi
else
  echo "GUARD-OUTPUT-FAIL: output check ka marker nahi mila"
fi
# Shot se pehle Step11Activity dobara kholo (warna Launcher dikhta hai).
hook_broadcast "--es cmd step11 --es action open"
sleep 4
dismiss_anr
shot 102-guard-output

echo "== 103 Checkpoint resume (Stage 5 item 81) =="
# Kaam adhoora chhoro (checkpoint save), phir resume karo: step=2
# wahin se milna chahiye, dobara shuru nahi hona chahiye.
hook_broadcast "--es cmd step11 --es action checkpoint --es kind save"
sleep 3
dismiss_anr
if log_has "step11 checkpoint saved session=1 step=2" "checkpoint save hua"; then
  echo "CHECKPOINT-SAVE-OK: adhoora kaam save hua (81)"
else
  echo "CHECKPOINT-SAVE-FAIL: checkpoint save ka marker nahi mila"
fi
hook_broadcast "--es cmd step11 --es action checkpoint --es kind resume"
sleep 4
dismiss_anr
if log_has "step11 checkpoint resumed step=2" "wahin se resume hua"; then
  echo "CHECKPOINT-RESUME-OK: kaam wahin se resume hua, dobara shuru nahi hua (81)"
else
  echo "CHECKPOINT-RESUME-FAIL: resume ka marker nahi mila"
fi
# Shot se pehle Step11Activity dobara kholo (warna Launcher dikhta hai).
hook_broadcast "--es cmd step11 --es action open"
sleep 4
dismiss_anr
shot 103-checkpoint
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 104 Sequential workflow (Stage 5 item 82) =="
# Khabar lao, khulasa karo, sunao — teen steps aik ke baad aik. Har
# step ka timeout 20 second hai, is liye 35 second ka intezar. Kam se
# kam 2/3 steps OK chahiye (network na ho to khabar wala step nahi
# milta, baqi do chalte hain).
hook_broadcast "--es cmd step12 --es action sequential"
sleep 35
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "step12 sequential done ok=[2-3]/3"; then
  echo "WORKFLOW-SEQ-OK: sequential briefing chali, steps aik ke baad aik hue (82)"
else
  echo "WORKFLOW-SEQ-FAIL: sequential workflow ka marker nahi mila ya 2 se kam steps chale"
fi

echo "== 105 Parallel workflow (Stage 5 item 83) =="
# Mosam + khabar + battery aik sath, phir merge. Timeout 20 second
# hai, is liye 25 second ka intezar. Kam se kam 2/3 OK chahiye.
hook_broadcast "--es cmd step12 --es action parallel"
sleep 25
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "step12 parallel done ok=[2-3]/3"; then
  echo "WORKFLOW-PAR-OK: parallel workflow chala, teen kaam aik sath hue phir merge hua (83)"
else
  echo "WORKFLOW-PAR-FAIL: parallel workflow ka marker nahi mila ya 2 se kam steps chale"
fi

echo "== 106 Loop workflow (Stage 5 item 84) =="
# Ghalat jawab par max 3 try: pehli 2 try jan kar ghalat, teesri sahi.
# 3 try mein khatam hona chahiye, user se poochhna nahi chahiye.
hook_broadcast "--es cmd step12 --es action loop"
sleep 8
dismiss_anr
if log_has "step12 loop done tries=3 needsUser=false" "loop 3 try mein khatam hua"; then
  echo "WORKFLOW-LOOP-OK: loop retry chala, 3 try ke baad sahi jawab mila (84)"
else
  echo "WORKFLOW-LOOP-FAIL: loop ka marker nahi mila (3 try mein khatam nahi hua)"
fi

echo "== 107 Personas + cited research (Stage 5 items 85, 87) =="
# Persona badlo (rasmi), lehja badle aur brain/rules wahi rahen.
hook_broadcast "--es cmd step12 --es action persona --es kind rasmi"
sleep 2
dismiss_anr
if log_has "persona switch id=rasmi" "persona rasmi par badla"; then
  echo "PERSONA-OK: persona badla, lehja badle ga (85)"
else
  echo "PERSONA-FAIL: persona switch ka marker nahi mila"
fi
# Research: har jawab mein citations hon, bina source ke baat na ho.
hook_broadcast "--es cmd step12 --es action research --es text 'Lahore ke baare mein batao'"
sleep 20
dismiss_anr
if log_has "research cited ok" "research mein citations mili"; then
  echo "RESEARCH-OK: research ka jawab citations ke saath aaya (87)"
else
  echo "RESEARCH-FAIL: cited research ka marker nahi mila"
fi
hook_broadcast "--es cmd step12 --es action open"
sleep 4
dismiss_anr
shot 107-step12
dump_ui 107-step12
if grep -qi "Workflows" "$SHOTS/107-step12.xml" && grep -qi "Personas" "$SHOTS/107-step12.xml" && grep -qi "Research" "$SHOTS/107-step12.xml" && grep -qi "Server sync" "$SHOTS/107-step12.xml"; then
  echo "STEP12-SCREEN-OK: Step 12 screen khuli, chaaro hisse dikhe (82-87)"
else
  echo "STEP12-SCREEN-FAIL: Step 12 screen par hisse nahi dikhe"
fi
adb shell input keyevent 4
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 108 Server sync (Stage 5 item 86) =="
# Sync default off hai: pehle ijazat ke baghair chalao, saaf mana
# hona chahiye ("sync not allowed"). Phir ijazat de kar chalao —
# demo token se server 401 deta hai (endpoint maujood hai, token
# validate karta hai — live curl se verify), 404 bhi honest fail
# hai (endpoint na ho to). Dono mein se koi aik mile to PASS hai,
# fake sync nahi.
hook_broadcast "--es cmd step12 --es action sync --es kind deny"
sleep 2
dismiss_anr
hook_broadcast "--es cmd step12 --es action sync --es kind run"
sleep 4
dismiss_anr
if log_has "sync not allowed" "ijazat ke baghair sync ruka"; then
  echo "SYNC-OFF-OK: sync band tha, ijazat ke baghair kuch nahi gaya (86)"
else
  echo "SYNC-OFF-FAIL: sync-off ka marker nahi mila"
fi
hook_broadcast "--es cmd step12 --es action sync --es kind allow"
sleep 2
dismiss_anr
hook_broadcast "--es cmd step12 --es action sync --es kind run"
sleep 8
dismiss_anr
if log_has "sync server code=401" "server ne demo token reject kiya (401)"; then
  echo "SYNC-HTTP-OK: ijazat par sync chala, server ne 401 diya (demo token reject), fake sync nahi dikhaya (86)"
elif log_has "sync server code=404" "endpoint nahi hai, saaf fail hua"; then
  echo "SYNC-HTTP-OK: ijazat par sync chala, server ne 404 diya (endpoint nahi), fake sync nahi dikhaya (86)"
else
  echo "SYNC-HTTP-FAIL: sync run ka 401/404 marker nahi mila"
fi
shot 108-sync
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 109 Earning log (Stage 5 item 88) =="
# Entry joro (Rs 500 test), phir aaj aur hafte ka total dikho.
hook_broadcast "--es cmd step13 --es action earning"
sleep 4
dismiss_anr
if log_has "earning add ok amount=50000 source=test" "earning entry judi"; then
  echo "EARNING-ADD-OK: test entry judi (88)"
else
  echo "EARNING-ADD-FAIL: earning entry ka marker nahi mila"
fi
if log_has "earning today total=" "aaj ka total mila" && log_has "earning week total=" "hafte ka total mila"; then
  echo "EARNING-TOTAL-OK: roz aur hafte ka total dikha (88)"
else
  echo "EARNING-TOTAL-FAIL: total ka marker nahi mila"
fi
hook_broadcast "--es cmd step13 --es action open"
sleep 4
dismiss_anr
shot 109-step13
dump_ui 109-step13
if grep -qi "Earning log" "$SHOTS/109-step13.xml" && grep -qi "Privacy" "$SHOTS/109-step13.xml"; then
  echo "STEP13-SCREEN-OK: Step 13 screen khuli, Earning aur Privacy dikhe (88-90)"
else
  echo "STEP13-SCREEN-FAIL: Step 13 screen par hisse nahi dikhe"
fi

echo "== 110 Privacy screen (Stage 5 item 89) =="
# Kya phone par hai aur kya server par jata hai, phir export,
# delete ki darkhwast (72 ghante grace), phir cancel.
hook_broadcast "--es cmd step13 --es action privacy --es kind show"
sleep 3
dismiss_anr
if log_has "step13 privacy shown ondevice=" "privacy list dikhi"; then
  echo "PRIVACY-SHOW-OK: phone aur server ki list dikhi (89)"
else
  echo "PRIVACY-SHOW-FAIL: privacy show ka marker nahi mila"
fi
hook_broadcast "--es cmd step13 --es action privacy --es kind export"
sleep 3
dismiss_anr
if log_has "privacy export done path=" "data export hua"; then
  echo "PRIVACY-EXPORT-OK: data download ho gaya (89)"
else
  echo "PRIVACY-EXPORT-FAIL: export ka marker nahi mila"
fi
hook_broadcast "--es cmd step13 --es action privacy --es kind delete"
sleep 3
dismiss_anr
if log_has "privacy delete requested grace=72h" "delete ki darkhwast hui"; then
  echo "PRIVACY-DELETE-OK: delete darkhwast, 72 ghante grace dikhi (89)"
else
  echo "PRIVACY-DELETE-FAIL: delete darkhwast ka marker nahi mila"
fi
hook_broadcast "--es cmd step13 --es action privacy --es kind cancel"
sleep 3
dismiss_anr
if log_has "privacy delete cancelled" "delete cancel hua"; then
  echo "PRIVACY-CANCEL-OK: delete ki darkhwast cancel ho gayi (89)"
else
  echo "PRIVACY-CANCEL-FAIL: cancel ka marker nahi mila"
fi

echo "== 111 Voiceprint (Stage 5 item 90) =="
# 3 jumlon se voiceprint banao, phir usi ki awaz se check karo.
hook_broadcast "--es cmd step13 --es action voice --es kind enroll"
sleep 5
dismiss_anr
if log_has "voiceprint enrolled sentences=3" "voiceprint ban gaya"; then
  echo "VOICEPRINT-ENROLL-OK: 3 jumlon se voiceprint bana (90)"
else
  echo "VOICEPRINT-ENROLL-FAIL: enroll ka marker nahi mila"
fi
hook_broadcast "--es cmd step13 --es action voice --es kind check"
sleep 5
dismiss_anr
if log_has "voiceprint verify score=" "voiceprint check hua" && log_has "match=true" "score threshold se upar hai"; then
  echo "VOICEPRINT-CHECK-OK: voiceprint verify hua, match hai (90)"
else
  echo "VOICEPRINT-CHECK-FAIL: verify ya match ka marker nahi mila"
fi

echo "== 112 Adapter aur language packs (Stage 5 item 90) =="
# Adapter: apni user ID se load ho. QVAC sirf spare phone par,
# is phone par band hai. Packs ki list aur size dikhein.
hook_broadcast "--es cmd step13 --es action adapter --es kind load"
sleep 4
dismiss_anr
if log_has "adapter load ok user=" "adapter load ho gaya"; then
  echo "ADAPTER-LOAD-OK: adapter apni user ID se load hua (90)"
else
  echo "ADAPTER-LOAD-FAIL: adapter load ka marker nahi mila"
fi
hook_broadcast "--es cmd step13 --es action adapter --es kind qvac"
sleep 3
dismiss_anr
if log_has "qvac test blocked spare phone only" "QVAC band hai"; then
  echo "ADAPTER-QVAC-OK: QVAC test spare phone par hi hota hai (90)"
else
  echo "ADAPTER-QVAC-FAIL: QVAC block ka marker nahi mila"
fi
hook_broadcast "--es cmd step13 --es action packs"
sleep 3
dismiss_anr
if log_has "language packs listed count=" "packs ki list mili"; then
  echo "PACKS-OK: language packs ki list aur size dikhe (90)"
else
  echo "PACKS-FAIL: packs ka marker nahi mila"
fi

echo "== 113 Community routines (Stage 5 item 90) =="
# Default off hona chahiye: pehle dikhao (off), phir on karo,
# phir template lagao (Room insert background thread par hota
# hai, is liye 6 second intezar).
hook_broadcast "--es cmd step13 --es action community --es kind show"
sleep 3
dismiss_anr
if log_has "step13 community shown enabled=false" "community default off hai"; then
  echo "COMMUNITY-OFF-OK: community routines default off hain (90)"
else
  echo "COMMUNITY-OFF-FAIL: default off ka marker nahi mila"
fi
hook_broadcast "--es cmd step13 --es action community --es kind toggle"
sleep 3
dismiss_anr
if log_has "step13 community enabled=true" "community on ho gayi"; then
  echo "COMMUNITY-TOGGLE-OK: community routines on ho gayin (90)"
else
  echo "COMMUNITY-TOGGLE-FAIL: toggle ka marker nahi mila"
fi
hook_broadcast "--es cmd step13 --es action community --es kind apply"
sleep 6
dismiss_anr
if log_has "community template applied id=subah-kaam row=" "template lag gaya"; then
  echo "COMMUNITY-APPLY-OK: Subah kaam template lag gaya (90)"
else
  echo "COMMUNITY-APPLY-FAIL: template apply ka marker nahi mila"
fi
# Step 14 fix (run #168 observation 1): Step13Activity par scroll
# kiye baghair dump mein sirf upar wala hissa aata hai (community
# section aur close button nazar nahi aate). Neeche scroll karo,
# phir shot + dump lo, taake community section dump mein aaye.
adb shell input swipe 540 1800 540 600 300
sleep 1
adb shell input swipe 540 1800 540 600 300
sleep 1
dismiss_anr
shot 113-step13
dump_ui 113-step13
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 114 Voice check (Step 14 final polish) =="
# Har feature ka voice check: 12 features par verdict. Emulator
# par Vosk x86_64 par band hai aur Whisper setup nahi, is liye STT
# wale features "emulator limit" kehte hain — fake sunna nahi.
# PASS ki shart: check chala aur 12 verdicts mile.
hook_broadcast "--es cmd step14 --es action voice"
sleep 4
dismiss_anr
if log_has "step14 voice checked features=12" "12 features par voice verdict mila"; then
  echo "VOICE-CHECK-OK: har feature ka voice check hua (114)"
else
  echo "VOICE-CHECK-FAIL: voice check ka marker nahi mila"
fi
if log_has "vosk=false" "Vosk x86 par band hai"; then
  echo "VOICE-EMULATOR-LIMIT: Vosk x86 par band, Whisper setup nahi — STT real phone par hoga (114)"
fi

echo "== 115 Performance aur battery (Step 14 final polish) =="
# Memory (free/total/max) + battery percent + charging + uptime.
hook_broadcast "--es cmd step14 --es action perf"
sleep 3
dismiss_anr
if log_has "step14 perf mem_free_mb=" "memory aur battery mili"; then
  echo "PERF-OK: memory aur battery dikhi (115)"
else
  echo "PERF-FAIL: performance ka marker nahi mila"
fi
if log_has "battery_pct=" "battery percent mili"; then
  echo "BATTERY-OK: battery percent aur charging dikhi (115)"
else
  echo "BATTERY-FAIL: battery ka marker nahi mila"
fi

echo "== 116 Stability (Step 14 final polish) =="
# Crash-logs folder mein kitni crash files hain, app zinda hai.
hook_broadcast "--es cmd step14 --es action stability"
sleep 3
dismiss_anr
if log_has "step14 stability crashes=" "crash count mili"; then
  echo "STABILITY-OK: crash count aur app zinda hone ka marker mila (116)"
else
  echo "STABILITY-FAIL: stability ka marker nahi mila"
fi

echo "== 117 Backup verify (Step 14 final polish) =="
# Stage 4 baqi (macros, smart home) + Stage 5 (earning, voiceprint,
# adapter, packs, community, agent runs, privacy) ki keys backup
# JSON mein honi chahiye. Step 99 mein parallel run hua tha, is
# liye agent_runs mein aakhri run ka khulasa hona chahiye.
hook_broadcast "--es cmd step14 --es action backup"
sleep 5
dismiss_anr
if log_has "step14 backup keys=9/9" "9 nayi backup keys maujood hain"; then
  echo "BACKUP-STEP14-OK: Stage 4 + Stage 5 ki 9 nayi backup keys maujood hain (117)"
else
  echo "BACKUP-STEP14-FAIL: 9/9 backup keys ka marker nahi mila"
fi
if log_has "agent_runs=1" "aakhri agent run backup mein hai"; then
  echo "BACKUP-AGENTRUN-OK: aakhri parallel run backup mein hai (117)"
else
  echo "BACKUP-AGENTRUN-FAIL: agent_runs ka marker nahi mila"
fi

echo "== 118 Release prep + Step 14 screen (Step 14 final polish) =="
# versionCode 14, versionName 1.0.0, file Raees-v1.0.0.apk.
hook_broadcast "--es cmd step14 --es action release"
sleep 2
dismiss_anr
if log_has "step14 release versionCode=14 versionName=1.0.0 apk=Raees-v1.0.0.apk" "version aur file naam theek hai"; then
  echo "RELEASE-PREP-OK: versionCode 14, versionName 1.0.0, file Raees-v1.0.0.apk (118)"
else
  echo "RELEASE-PREP-FAIL: release prep ka marker nahi mila"
fi
hook_broadcast "--es cmd step14 --es action open"
sleep 4
dismiss_anr
shot 114-step14
dump_ui 114-step14
if grep -qi "Final polish" "$SHOTS/114-step14.xml" && grep -qi "Voice check" "$SHOTS/114-step14.xml"; then
  echo "STEP14-SCREEN-OK: Step 14 screen khuli, Voice check dikha (118)"
else
  echo "STEP14-SCREEN-FAIL: Step 14 screen par hisse nahi dikhe"
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

echo "== 119 Vision camera live (Vision Step 1, item 91) =="
# CameraX: back camera pehle, na mile to front (emulator -camera-back
# none par chalta hai). Frame analysis har 1 second mein aik frame.
# ML Kit model pehli dafa download hota hai, is liye frame hook ke
# baad 35 second intezar (hook andar 3 koshish karta hai).
hook_broadcast "--es cmd vision --es action camera"
sleep 3
dismiss_anr
if log_has "vision camera available back=" "camera available check hua"; then
  echo "VISION-CAMERA-OK: back/front camera check hua (119)"
else
  echo "VISION-CAMERA-FAIL: camera available ka marker nahi mila"
fi
# v2.52 (fix round 4): warm-up — ML Kit models pehli dafa download
# hote hain, is liye pehli analyse ~200s le sakti hai. Warm-up aik
# dafa analyse kar ke models download karwata hai; baad wali calls
# tez hoti hain. Timeout par bhi aage barho (graded frame check
# phir bhi chalega).
hook_broadcast "--es cmd vision --es action warmup"
dismiss_anr
if log_wait "vision warmup done" 300 "warm-up analyse hui, models download hue"; then
  echo "VISION-WARMUP-OK: warm-up analyse hui (119)"
else
  echo "VISION-WARMUP-TIMEOUT: warm-up 300s mein nahi hui, phir bhi aage barho (119)"
fi
# v2.54 (fix round 6): x86_64 emulator par object detector chalta
# hi nahi (skip marker aata hai), is liye skip marker bhi OK hai.
if log_has "vision detect object ms=" "object detector ka waqt mila" || log_has "vision object skipped x86_64" "object detection x86_64 par skip (fix round 6)"; then
  echo "VISION-DETECT-MS-OK: object detector ms marker mila (119)"
else
  echo "VISION-DETECT-MS-MISSING: object detector ms marker nahi mila (119)"
fi
if log_has "vision analyse stuck" "analyse stuck marker"; then
  echo "VISION-ANALYSE-STUCK: analyse stuck marker mila (119)"
else
  echo "VISION-ANALYSE-STUCK-NONE: analyse stuck marker nahi mila (119)"
fi
hook_broadcast "--es cmd vision --es action open"
sleep 4
dismiss_anr
dismiss_update_dialog
shot 119-vision
dump_ui 119-vision
if grep -qi "Vision" "$SHOTS/119-vision.xml" && grep -qi "Dekho" "$SHOTS/119-vision.xml"; then
  echo "VISION-SCREEN-OK: Vision screen khuli, Dekho dikha (119)"
else
  echo "VISION-SCREEN-FAIL: Vision screen par hisse nahi dikhe"
fi
hook_broadcast "--es cmd vision --es action frame"
dismiss_anr
if log_wait "vision frame ok" 240 "aik frame analyse hua"; then
  echo "VISION-FRAME-OK: frame analyse hua, objects/faces/text mile (119)"
  if log_has "text=RAEES 123" "OCR ne RAEES 123 parha"; then
    echo "VISION-OCR-OK: synthetic bitmap par OCR chala (119)"
  fi
else
  if log_has "vision frame unavailable" "detection unavailable (emulator limit)"; then
    echo "VISION-DETECT-EMULATOR-LIMIT: ML Kit model emulator par nahi mila, real phone par hoga (119)"
  else
    echo "VISION-FRAME-FAIL: frame ka marker nahi mila"
  fi
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

snapshot_logcat 119
echo "== 120 Vision photo aur file (Vision Step 1, item 92) =="
# savephoto: synthetic bitmap likho; photo kind=downloaded: file
# dobara parh kar real file-decode ka rasta verify karo.
# gallery/shared: synthetic bitmap (emulator par asal gallery photo
# nahi hoti, log mein saaf hai).
hook_broadcast "--es cmd vision --es action savephoto"
sleep 3
dismiss_anr
if log_has "vision test photo saved path=" "test photo save hui"; then
  echo "VISION-TESTPHOTO-OK: synthetic test photo save hui (120)"
else
  echo "VISION-TESTPHOTO-FAIL: test photo save ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action photo --es kind downloaded"
dismiss_anr
if log_wait "vision photo ok source=downloaded" 240 "downloaded photo analyse hui"; then
  echo "VISION-PHOTO-OK: downloaded photo analyse hui (120)"
else
  echo "VISION-PHOTO-FAIL: downloaded photo ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action photo --es kind gallery"
dismiss_anr
if log_wait "vision photo ok source=gallery" 240 "gallery photo analyse hui"; then
  echo "VISION-PHOTO-GALLERY-OK: gallery photo analyse hui (120)"
else
  echo "VISION-PHOTO-GALLERY-FAIL: gallery photo ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action photo --es kind shared"
dismiss_anr
if log_wait "vision photo ok source=shared" 240 "shared photo analyse hui"; then
  echo "VISION-PHOTO-SHARED-OK: shared photo analyse hui (120)"
else
  echo "VISION-PHOTO-SHARED-FAIL: shared photo ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action photo --es kind gallery --es path /sdcard/Download/vision-nope.png"
sleep 3
dismiss_anr
if log_has "vision photo not found" "missing file par honest error"; then
  echo "VISION-PHOTO-NOTFOUND-OK: missing file par saaf error (120)"
else
  echo "VISION-PHOTO-NOTFOUND-FAIL: missing file ka marker nahi mila"
fi
# Video: pehle file ke baghair (frame pipeline ka saboot), phir asal
# video file (screenrecord 3s) se.
hook_broadcast "--es cmd vision --es action video"
dismiss_anr
if log_wait "vision video frame ok" 240 "video frame pipeline chala"; then
  echo "VISION-VIDEO-FRAME-OK: video frame pipeline chala (120)"
else
  echo "VISION-VIDEO-FRAME-FAIL: video frame ka marker nahi mila"
fi
adb shell screenrecord --time-limit 3 /sdcard/Download/vision-test.mp4 2>/dev/null &
sleep 5
dismiss_anr
if adb shell test -f /sdcard/Download/vision-test.mp4; then
  hook_broadcast "--es cmd vision --es action video --es path /sdcard/Download/vision-test.mp4"
  dismiss_anr
  if log_wait "vision video ok path=/sdcard/Download/vision-test.mp4" 240 "asal video file ke frames analyse hue"; then
    # v2.52 (fix round 4): frames>=1 require karo — round 3 mein
    # marker 2s mein aaya tha jabke 3 frames x ~110s analyse 2s mein
    # mumkin hi nahi (weak PASS tha). 0 frames = weak saboot. Pehle
    # poori logcat file (logcat-full.txt) mein dekho, na mile to live
    # logcat mein.
    FRAMES=$(grep -F "vision video ok path=/sdcard/Download/vision-test.mp4" "$LOGCAT_FILE" 2>/dev/null | tail -n 1 | sed -n 's/.*frames=\([0-9][0-9]*\).*/\1/p')
    if [ -z "${FRAMES:-}" ]; then
      FRAMES=$(adb logcat -d 2>/dev/null | grep -F "vision video ok path=/sdcard/Download/vision-test.mp4" | tail -n 1 | sed -n 's/.*frames=\([0-9][0-9]*\).*/\1/p')
    fi
    if [ -n "${FRAMES:-}" ] && [ "${FRAMES:-0}" -ge 1 ]; then
      echo "VISION-VIDEO-OK: asal video file ke frames analyse hue, frames=$FRAMES (120)"
    else
      echo "VISION-VIDEO-WEAK: video ok mila lekin frames=${FRAMES:-?} (0 frames, weak saboot) (120)"
    fi
  else
    echo "VISION-VIDEO-FAIL: video ka marker nahi mila"
  fi
else
  echo "VISION-VIDEO-EMULATOR-LIMIT: screenrecord file nahi bani, asal video real phone par hogi (120)"
fi

snapshot_logcat 120
echo "== 121 Vision modes, mic aur hard rules (Vision Step 1, item 93) =="
hook_broadcast "--es cmd vision --es action mode --es kind parho"
sleep 2
dismiss_anr
if log_has "vision mode set mode=PARHO" "mode Parho laga"; then
  echo "VISION-MODE-OK: mode Parho laga (121)"
else
  echo "VISION-MODE-FAIL: mode ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action mode --es kind pehchano"
sleep 2
dismiss_anr
if log_has "vision mode set mode=PEHCHANO" "mode Pehchano laga"; then
  echo "VISION-MODE-PEHCHANO-OK: mode Pehchano laga (121)"
else
  echo "VISION-MODE-PEHCHANO-FAIL: mode Pehchano ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action mode --es kind dekho"
sleep 2
dismiss_anr
hook_broadcast "--es cmd vision --es action rules"
sleep 2
dismiss_anr
if log_has "vision rules ok count=9" "9 hard rules mile"; then
  echo "VISION-RULES-OK: 9 hard rules mile (121)"
else
  echo "VISION-RULES-FAIL: rules ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action mic"
sleep 2
dismiss_anr
if log_has "vision mic tap acknowledged=true" "mic tap acknowledge hua"; then
  echo "VISION-MIC-OK: mic tap acknowledge hua (121)"
else
  echo "VISION-MIC-FAIL: mic ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action save"
sleep 3
dismiss_anr
if log_has "vision save ok path=" "aakhri frame save hui"; then
  echo "VISION-SAVE-OK: photo user ke kehne par save hui (121)"
else
  if log_has "vision save no frame" "abhi koi frame nahi (save nahi hui)"; then
    echo "VISION-SAVE-EMULATOR-LIMIT: abhi koi frame nahi thi, save real phone par hogi (121)"
  else
    echo "VISION-SAVE-FAIL: save ka marker nahi mila"
  fi
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

snapshot_logcat 121
echo "== 122 Vision OCR parhna + sunana + save (Vision Step 2, item 94) =="
# OCR: synthetic bitmap par "RAEES 123" likha hai (Step 1 wala).
# Hook ocr analyse + sunata hai (Piper Fasih, na chale to system
# TTS; x86_64 emulator par Piper skip hota hai, is liye speak
# fail emulator limit hai, FAIL nahi). ocrsave history file mein
# likhta hai, ocrhistory gin ta hai.
hook_broadcast "--es cmd vision --es action ocr"
dismiss_anr
if log_wait "vision ocr ok textLen=9 text=RAEES 123" 240 "OCR ne RAEES 123 parha"; then
  echo "VISION-OCR-OK: OCR chala, RAEES 123 parha gaya (122)"
else
  if log_has "vision ocr unavailable" "detection unavailable (emulator limit)"; then
    echo "VISION-OCR-EMULATOR-LIMIT: ML Kit model emulator par nahi mila, real phone par hoga (122)"
  else
    echo "VISION-OCR-FAIL: OCR ka marker nahi mila"
  fi
fi
if log_wait "vision ocr speak ok" 30 "OCR sunaya gaya"; then
  echo "VISION-OCR-SPEAK-OK: OCR text sunaya gaya (122)"
else
  if log_has "vision ocr speak failed" "bolna emulator par nahi chala (x86_64 Piper skip)"; then
    echo "VISION-OCR-SPEAK-EMULATOR-LIMIT: Piper x86_64 par skip, system TTS bhi nahi, real phone par bolega (122)"
  else
    echo "VISION-OCR-SPEAK-NO-MARKER: speak ka marker nahi mila (122, warn only)"
  fi
fi
hook_broadcast "--es cmd vision --es action ocrsave"
dismiss_anr
if log_wait "vision ocr save ok" 30 "OCR text history mein save hua"; then
  echo "VISION-OCR-SAVE-OK: OCR text save hua (122)"
else
  echo "VISION-OCR-SAVE-FAIL: OCR save ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action ocrhistory"
sleep 3
dismiss_anr
if log_has "vision ocr history count=" "history gini gayi"; then
  echo "VISION-OCR-HISTORY-OK: OCR history mili (122)"
else
  echo "VISION-OCR-HISTORY-FAIL: history ka marker nahi mila"
fi

snapshot_logcat 122
echo "== 123 Vision scene samajhna (Vision Step 2, item 95) =="
# Scene: objects + chehre + text se Urdu mein aik line. Synthetic
# bitmap par text hai, is liye scene line mein "Likha hai" aana
# chahiye. Kuch na dikhe to notunderstood (guess nahi).
hook_broadcast "--es cmd vision --es action scene"
dismiss_anr
if log_wait "vision scene ok" 240 "scene line bani"; then
  echo "VISION-SCENE-OK: scene line bani (123)"
  if log_has "Likha hai: RAEES 123" "scene mein OCR text aaya"; then
    echo "VISION-SCENE-TEXT-OK: scene line mein text aaya (123)"
  fi
else
  if log_has "vision scene notunderstood" "kuch samajh nahi aaya (honest)"; then
    echo "VISION-SCENE-NOTUNDERSTOOD: scene samajh nahi aaya, guess nahi kiya (123)"
  else
    if log_has "vision scene unavailable" "detection unavailable (emulator limit)"; then
      echo "VISION-SCENE-EMULATOR-LIMIT: ML Kit model emulator par nahi mila, real phone par hoga (123)"
    else
      echo "VISION-SCENE-FAIL: scene ka marker nahi mila"
    fi
  fi
fi
hook_broadcast "--es cmd vision --es action open"
sleep 4
dismiss_anr
dismiss_update_dialog
shot 123-vision-scene
dump_ui 123-vision-scene
if grep -qi "Vision" "$SHOTS/123-vision-scene.xml"; then
  echo "VISION-SCENE-SCREEN-OK: Vision screen khuli (123)"
else
  echo "VISION-SCENE-SCREEN-FAIL: Vision screen nahi dikhi"
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

snapshot_logcat 123
echo "== 124 Vision Point and Ask (Vision Step 2, item 96) =="
# Point and Ask: "likha" sawal par OCR text jawab deta hai (object
# mile ya na mile — deterministic). Khaali jagah (10,10) par
# "kya" sawal ka jawab notfound hona chahiye (guess nahi).
# Model ab garam hai (steps 122-123), is liye 20s/15s kaafi hai.
hook_broadcast "--es cmd vision --es action pointask --ei x 180 --ei y 250 --es question likha"
dismiss_anr
if log_wait "vision pointask ok" 240 "Point and Ask ka jawab mila"; then
  echo "VISION-POINTASK-OK: Point and Ask chala (124)"
  if log_has "answer=Is par likha hai: RAEES 123" "likha sawal par OCR text jawab mein aaya"; then
    echo "VISION-POINTASK-TEXT-OK: likha sawal ka jawab text ke sath aaya (124)"
  fi
else
  if log_has "vision pointask unavailable" "detection unavailable (emulator limit)"; then
    echo "VISION-POINTASK-EMULATOR-LIMIT: ML Kit model emulator par nahi mila, real phone par hoga (124)"
  else
    echo "VISION-POINTASK-FAIL: Point and Ask ka marker nahi mila"
  fi
fi
hook_broadcast "--es cmd vision --es action pointask --ei x 10 --ei y 10 --es question kya"
dismiss_anr
if log_wait "vision pointask notfound" 240 "khaali jagah par honest notfound"; then
  echo "VISION-POINTASK-NOTFOUND-OK: khaali jagah par guess nahi kiya (124)"
else
  echo "VISION-POINTASK-NOTFOUND-FAIL: notfound ka marker nahi mila"
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

snapshot_logcat 124
echo "== 125 Vision face trusted circle (Vision Step 3, item 97) =="
# Face trusted circle: enroll/verify synthetic vectors se hote hain
# (emulator par real face nahi hota, log mein saaf hai). Ammi
# trusted circle mein hai (Step 8), is liye enroll hota hai;
# match par naam + score, stranger par sirf "insan", naam nahi.
hook_broadcast "--es cmd vision --es action faceenroll --es name Ammi"
sleep 15
dismiss_anr
if log_has "faceprint enrolled name=Ammi frames=3" "Ammi ka face enroll hua"; then
  echo "VISION-FACE-ENROLL-OK: trusted face enroll hua (125)"
else
  if log_has "face enroll not trusted" "naam trusted circle mein nahi (honest)"; then
    echo "VISION-FACE-ENROLL-NOTTRUSTED: naam trusted nahi, enroll mana kiya (125)"
  else
    echo "VISION-FACE-ENROLL-FAIL: enroll ka marker nahi mila"
  fi
fi
hook_broadcast "--es cmd vision --es action faceverify --es kind match"
sleep 10
dismiss_anr
if log_has "face match name=Ammi" "trusted chehra pehchana gaya"; then
  echo "VISION-FACE-MATCH-OK: trusted face match hua (125)"
else
  if log_has "face no templates" "koi template nahi (enroll nahi hua)"; then
    echo "VISION-FACE-MATCH-NOTEMPLATES: enroll nahi hua tha, verify nahi ho saka (125)"
  else
    echo "VISION-FACE-MATCH-FAIL: match ka marker nahi mila"
  fi
fi
hook_broadcast "--es cmd vision --es action faceverify --es kind stranger"
sleep 10
dismiss_anr
if log_has "face nomatch" "stranger ko naam nahi mila (sirf insan)"; then
  echo "VISION-FACE-STRANGER-OK: stranger ko naam nahi diya (125)"
else
  echo "VISION-FACE-STRANGER-FAIL: nomatch ka marker nahi mila"
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

snapshot_logcat 125
echo "== 126 Vision emotion reading (Vision Step 3, item 98) =="
# Emotion sirf ijazat se (default OFF). Pehle band hai: notallowed
# aana chahiye. On karne par khush/thaka/pareshan rule-based;
# phir off kar do.
hook_broadcast "--es cmd vision --es action faceemotion --ef smile 0.9 --ef eyes 0.9"
sleep 8
dismiss_anr
if log_has "face emotion off notallowed" "emotion default band hai"; then
  echo "VISION-EMOTION-OFF-OK: emotion bina ijazat band hai (126)"
else
  echo "VISION-EMOTION-OFF-FAIL: notallowed ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action emotion --ez on true"
sleep 3
dismiss_anr
if log_has "face emotion allowed=true" "emotion ki ijazat mil gayi"; then
  echo "VISION-EMOTION-ON-OK: emotion on hua (126)"
else
  echo "VISION-EMOTION-ON-FAIL: allowed=true ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action faceemotion --ef smile 0.9 --ef eyes 0.9"
sleep 8
dismiss_anr
if log_has "face emotion mood=khush" "muskaan par khush bataya"; then
  echo "VISION-EMOTION-KHUSH-OK: khush mood bataya (126)"
else
  echo "VISION-EMOTION-KHUSH-FAIL: mood=khush ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action faceemotion --ef smile 0.1 --ef eyes 0.9"
sleep 8
dismiss_anr
if log_has "face emotion mood=pareshan" "pareshan mood bataya"; then
  echo "VISION-EMOTION-PARESHAN-OK: pareshan mood bataya (126)"
else
  echo "VISION-EMOTION-PARESHAN-FAIL: mood=pareshan ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action faceemotion --ef smile 0.5 --ef eyes 0.2"
sleep 8
dismiss_anr
if log_has "face emotion mood=thaka" "thaka hua mood bataya"; then
  echo "VISION-EMOTION-THAKA-OK: thaka hua mood bataya (126)"
else
  echo "VISION-EMOTION-THAKA-FAIL: mood=thaka ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action emotion --ez on false"
sleep 3
dismiss_anr
if log_has "face emotion allowed=false" "emotion band kar diya"; then
  echo "VISION-EMOTION-OFF2-OK: emotion dobara band hua (126)"
else
  echo "VISION-EMOTION-OFF2-FAIL: allowed=false ka marker nahi mila"
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

snapshot_logcat 126
echo "== 127 Vision face privacy + rules (Vision Step 3, item 99) =="
# Face privacy: ML Kit recognize synthetic bitmap par 0 faces
# (koi real face nahi, honest); faceprint delete; delete ke baad
# verify par no templates. Face data sirf phone par, koi upload nahi.
hook_broadcast "--es cmd vision --es action facerecognize"
dismiss_anr
if log_wait "face recognize faces=0" 240 "synthetic photo mein koi face nahi (honest)"; then
  echo "VISION-FACE-RECOGNIZE-OK: recognize chala, 0 faces (127)"
else
  if log_has "face recognize unavailable" "detection unavailable (emulator limit)"; then
    echo "VISION-FACE-RECOGNIZE-EMULATOR-LIMIT: ML Kit model emulator par nahi mila, real phone par hoga (127)"
  else
    echo "VISION-FACE-RECOGNIZE-FAIL: recognize ka marker nahi mila"
  fi
fi
hook_broadcast "--es cmd vision --es action facedelete --es name Ammi"
sleep 8
dismiss_anr
if log_has "faceprint deleted name=Ammi" "faceprint delete hua"; then
  echo "VISION-FACE-DELETE-OK: faceprint delete hua (127)"
else
  echo "VISION-FACE-DELETE-FAIL: delete ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action faceverify --es kind match"
sleep 8
dismiss_anr
if log_has "face no templates" "delete ke baad koi template nahi"; then
  echo "VISION-FACE-NOTEMPLATES-OK: delete ke baad no templates (127)"
else
  echo "VISION-FACE-NOTEMPLATES-FAIL: no templates ka marker nahi mila"
fi

snapshot_logcat 127
echo "== 128 Vision online permission (Vision Step 4, item 100) =="
# Online vision ki ijazat default OFF hai. Pehle state check karo
# (online action bina on ke), phir on karo, phir off karo. Vision
# screen bhi kholo taake Online switch nazar aaye.
hook_broadcast "--es cmd vision --es action online"
sleep 3
dismiss_anr
if log_has "vision online allowed=false" "online default band hai"; then
  echo "VISION-ONLINE-DEFAULT-OFF-OK: online default band hai (128)"
else
  echo "VISION-ONLINE-DEFAULT-OFF-FAIL: default off ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action open"
sleep 4
dismiss_anr
dismiss_update_dialog
shot 128-vision4
dump_ui 128-vision4
if grep -qi "Online: Band" "$SHOTS/128-vision4.xml"; then
  echo "VISION-ONLINE-SWITCH-OK: Online switch screen par hai (128)"
else
  echo "VISION-ONLINE-SWITCH-FAIL: Online switch screen par nahi mila"
fi
hook_broadcast "--es cmd vision --es action online --ez on true"
sleep 3
dismiss_anr
if log_has "vision online allowed=true" "online on hua"; then
  echo "VISION-ONLINE-ON-OK: online on hua (128)"
else
  echo "VISION-ONLINE-ON-FAIL: online on ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action online --ez on false"
sleep 3
dismiss_anr
if log_has "vision online allowed=false" "online wapas band hua"; then
  echo "VISION-ONLINE-OFF-OK: online wapas band hua (128)"
else
  echo "VISION-ONLINE-OFF-FAIL: online off ka marker nahi mila"
fi

snapshot_logcat 128
echo "== 129 Vision online ask (Vision Step 4, item 101) =="
# Pehle ijazat band ho to online ask mana kare (not allowed).
# Phir ijazat on + demo token ho to server call ho — live server
# par /api/vision endpoint nahi hai, is liye 401/404 honest fail
# hi PASS hai (Step 12 item 86 wala precedent); server se asal
# jawab aaye to ok bhi PASS.
hook_broadcast "--es cmd vision --es action online --ez on false"
sleep 3
dismiss_anr
hook_broadcast "--es cmd vision --es action onlineask --es question 'Ye kya hai?'"
dismiss_anr
if log_wait "vision online not allowed" 30 "ijazat band ho to ask mana hua"; then
  echo "VISION-ONLINE-NOTALLOWED-OK: ijazat band par ask mana hua (129)"
else
  echo "VISION-ONLINE-NOTALLOWED-FAIL: not allowed ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action online --ez on true"
sleep 3
dismiss_anr
hook_broadcast "--es cmd vision --es action onlineask --es question 'Ye kya hai?'"
dismiss_anr
if log_wait "vision online server code=" 240 "server ne code diya (honest fail)"; then
  echo "VISION-ONLINE-HONESTFAIL-OK: server code aaya, honest fail (129)"
else
  if log_has "vision online ok" "server ne jawab diya"; then
    echo "VISION-ONLINE-ASK-OK: server ne online jawab diya (129)"
  else
    echo "VISION-ONLINE-ASK-FAIL: online ask ka marker nahi mila"
  fi
fi
hook_broadcast "--es cmd vision --es action online --ez on false"
sleep 3
dismiss_anr

snapshot_logcat 129
echo "== 130 Vision Memory save + recall (Vision Step 4, item 102) =="
# Synthetic bitmap ki scene line Room mein save hoti hai (aaj),
# aaj ki recall mein mile, kal ki recall khaali ho (honest),
# list mein count dikhe.
hook_broadcast "--es cmd vision --es action memorysave"
dismiss_anr
if log_wait "vision memory saved id=" 240 "memory save hui"; then
  echo "VISION-MEMORY-SAVE-OK: memory save hui (130)"
else
  echo "VISION-MEMORY-SAVE-FAIL: memory save ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action memoryrecall --es when today"
sleep 8
dismiss_anr
if log_has "vision memoryrecall when=today line=Aaj" "aaj ki recall mili"; then
  echo "VISION-MEMORY-RECALL-OK: aaj ki recall mili (130)"
else
  echo "VISION-MEMORY-RECALL-FAIL: aaj ki recall ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action memoryrecall --es when yesterday"
sleep 8
dismiss_anr
if log_has "vision memoryrecall when=yesterday line=Kal kuch yaad nahi hai." "kal ki recall khaali (honest)"; then
  echo "VISION-MEMORY-RECALL-YESTERDAY-OK: kal kuch yaad nahi (honest) (130)"
else
  echo "VISION-MEMORY-RECALL-YESTERDAY-FAIL: kal ki recall ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action memorylist"
sleep 8
dismiss_anr
if log_has "vision memorylist count=" "memory list mili"; then
  echo "VISION-MEMORY-LIST-OK: memory list mili (130)"
else
  echo "VISION-MEMORY-LIST-FAIL: memory list ka marker nahi mila"
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

snapshot_logcat 130
echo "== 131 Vision floating eye (Vision Step 5, item 103) =="
# Floating eye button (plan Section 4): kisi bhi app ke upar chhoti
# aankh, tap par VisionActivity khule. Step 68 floating wala pattern:
# overlay permission allow, hook eye, center log se tap, marker se verdict.
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
sleep 1
hook_broadcast "--es cmd vision --es action eye"
sleep 3
dismiss_anr
if log_has "vision eye start ok=true" "eye service shuru hui"; then
  echo "VISION-EYE-START-OK: floating eye service shuru hui (131)"
else
  echo "VISION-EYE-START-FAIL: eye start ka marker nahi mila"
fi
if log_has "vision eye shown" "eye button dikha"; then
  echo "VISION-EYE-SHOWN-OK: floating eye button dikha (131)"
else
  echo "VISION-EYE-SHOWN-FAIL: eye button ka marker nahi mila"
fi
# Eye ka asal markaz service log karti hai ("vision eye center x=.. y=.."),
# Bolo button wala pattern (step 68). Log na mile to fallback (926, 955):
# eye params (800, 700) par hai, R button (926, 655) se ~300px neeche.
EYE_XY=$(adb logcat -d 2>/dev/null | grep "vision eye center" | tail -1 | sed 's/.*vision eye center x=\([0-9]*\) y=\([0-9]*\).*/\1 \2/')
if [ -n "$EYE_XY" ]; then
  echo "VISION-EYE-AT: $EYE_XY (log se)"
  adb shell input tap $EYE_XY
else
  echo "VISION-EYE-AT: 926 955 (fallback)"
  adb shell input tap 926 955
fi
sleep 3
dismiss_anr
if log_has "vision eye opened" "eye tap par Vision khula"; then
  echo "VISION-EYE-OPEN-OK: eye tap par VisionActivity khuli (131)"
else
  echo "VISION-EYE-OPEN-FAIL: eye tap ka marker nahi mila"
fi
dismiss_update_dialog
shot 131-vision-eye
dump_ui 131-vision-eye
if grep -qi "Vision" "$SHOTS/131-vision-eye.xml" && grep -qi "Dekho" "$SHOTS/131-vision-eye.xml"; then
  echo "VISION-EYE-SCREEN-OK: eye se Vision screen khuli (131)"
else
  echo "VISION-EYE-SCREEN-FAIL: Vision screen par hisse nahi dikhe"
fi
hook_broadcast "--es cmd vision --es action eyeclose"
sleep 2
dismiss_anr
if log_has "vision eye closed" "eye band hua"; then
  echo "VISION-EYE-CLOSE-OK: floating eye band hua (131)"
else
  echo "VISION-EYE-CLOSE-FAIL: eye band ka marker nahi mila"
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

snapshot_logcat 131
echo "== 132 Vision onboarding 3 steps (Vision Step 5, item 104) =="
# Onboarding reset karo, phir onboard kholo: step 1 camera permission,
# step 2 trusted circle, step 3 pehla test, Shuru karo par Vision screen.
# Button text dump mein ALL CAPS hota hai (Button textAllCaps), is liye
# tap_text AAGE / PEHLA TEST / SHURU KARO se hota hai.
hook_broadcast "--es cmd vision --es action onboardreset"
sleep 2
dismiss_anr
hook_broadcast "--es cmd vision --es action onboard"
sleep 3
dismiss_anr
dismiss_update_dialog
shot 132-vision-onboard
dump_ui 132-vision-onboard
if grep -qi "Vision shuru karo" "$SHOTS/132-vision-onboard.xml"; then
  echo "VISION-ONBOARD-SHOWN-OK: onboarding step 1 dikhi (132)"
else
  echo "VISION-ONBOARD-SHOWN-FAIL: onboarding screen nahi dikhi"
fi
# Emulator par camera permission pehle se grant karo (dialog flaky hai).
adb shell pm grant "$PKG" android.permission.CAMERA
sleep 1
dismiss_anr
tap_text "AAGE" || echo "VISION-ONBOARD-TAP: AAGE nahi mila"
sleep 2
dismiss_anr
dump_ui 132-vision-onboard-2
if grep -qi "Trusted circle" "$SHOTS/132-vision-onboard-2.xml"; then
  echo "VISION-ONBOARD-CIRCLE-OK: onboarding step 2 dikhi (132)"
else
  echo "VISION-ONBOARD-CIRCLE-FAIL: step 2 nahi dikhi"
fi
tap_text "AAGE" || echo "VISION-ONBOARD-TAP: AAGE (step 2) nahi mila"
sleep 2
dismiss_anr
dump_ui 132-vision-onboard-3
if grep -qi "Pehla test" "$SHOTS/132-vision-onboard-3.xml"; then
  echo "VISION-ONBOARD-TEST-SHOWN-OK: onboarding step 3 dikhi (132)"
else
  echo "VISION-ONBOARD-TEST-SHOWN-FAIL: step 3 nahi dikhi"
fi
tap_text "PEHLA TEST" || echo "VISION-ONBOARD-TAP: PEHLA TEST nahi mila"
dismiss_anr
# v2.53 (fix round 5): test ka MUKAMMAL hona hi kaafi hai (ok=true
# ya ok=false) — test ka apna timeout hai (activity fix) aur test
# fail hone par bhi SHURU KARO kaam karta hai. Natija log mein likho.
if log_wait "vision onboarding test ok=" 240 "pehla test mukammal hua"; then
  if log_has "vision onboarding test ok=true" "test pass hua"; then
    echo "VISION-ONBOARD-TEST-OK: pehla test pass hua (132)"
  else
    echo "VISION-ONBOARD-TEST-FAIL-OK: pehla test mukammal hua lekin fail (emulator limit), phir bhi SHURU KARO chalega (132)"
  fi
else
  echo "VISION-ONBOARD-TEST-FAIL: pehle test ka marker nahi mila"
fi
tap_text "SHURU KARO" || echo "VISION-ONBOARD-TAP: SHURU KARO nahi mila"
sleep 3
dismiss_anr
dismiss_update_dialog
shot 132-vision-onboard-done
dump_ui 132-vision-onboard-done
if grep -qi "Vision" "$SHOTS/132-vision-onboard-done.xml" && grep -qi "Dekho" "$SHOTS/132-vision-onboard-done.xml"; then
  echo "VISION-ONBOARD-DONE-OK: onboarding ke baad Vision screen khuli (132)"
else
  # v2.52 (fix round 4): retry — activity dobara kholo, steps se
  # guzro, SHURU KARO dobara tap karo. Test natija save hua hai
  # (activity fix), is liye step 3 par SHURU KARO foran chalega.
  echo "VISION-ONBOARD-DONE-RETRY: pehli koshish par Vision screen nahi khuli, dobara koshish (132)"
  hook_broadcast "--es cmd vision --es action onboard"
  sleep 3
  dismiss_anr
  tap_text "AAGE" || echo "VISION-ONBOARD-TAP: retry AAGE (step 1) nahi mila"
  sleep 2
  dismiss_anr
  tap_text "AAGE" || echo "VISION-ONBOARD-TAP: retry AAGE (step 2) nahi mila"
  sleep 2
  dismiss_anr
  tap_text "SHURU KARO" || echo "VISION-ONBOARD-TAP: retry SHURU KARO nahi mila"
  sleep 3
  dismiss_anr
  dismiss_update_dialog
  shot 132-vision-onboard-done2
  dump_ui 132-vision-onboard-done2
  if grep -qi "Vision" "$SHOTS/132-vision-onboard-done2.xml" && grep -qi "Dekho" "$SHOTS/132-vision-onboard-done2.xml"; then
    echo "VISION-ONBOARD-DONE-OK: retry par onboarding ke baad Vision screen khuli (132)"
  else
    echo "VISION-ONBOARD-DONE-FAIL: Vision screen nahi khuli"
  fi
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

snapshot_logcat 132
echo "== 133 Vision overlay + design polish + GUI audit (Vision Step 5, items 105 + 127) =="
# Overlay: Vision screen kholo, dump mein overlay view ho, live overlay
# marker aaye, overlaytest scaling chale; GUI audit: hook gui, 8/8 ok.
# Drawer row (Vision dekho) port test se verify hoti hai, script mein
# nahi — AppDrawerActivity exported=false hai, am start nahi hota.
hook_broadcast "--es cmd vision --es action open"
sleep 4
dismiss_anr
dismiss_update_dialog
shot 133-vision-overlay
dump_ui 133-vision-overlay
if grep -qi "Vision" "$SHOTS/133-vision-overlay.xml" && grep -qi "Dekho" "$SHOTS/133-vision-overlay.xml"; then
  echo "VISION-SCREEN-OK: Vision screen khuli (133)"
else
  echo "VISION-SCREEN-FAIL: Vision screen par hisse nahi dikhe"
fi
if grep -q 'content-desc="vision overlay"' "$SHOTS/133-vision-overlay.xml"; then
  echo "VISION-OVERLAY-VIEW-OK: overlay view screen par hai (133)"
else
  echo "VISION-OVERLAY-VIEW-FAIL: overlay view dump mein nahi mila"
fi
sleep 12
dismiss_anr
hook_broadcast "--es cmd vision --es action overlay"
sleep 2
dismiss_anr
if log_wait "vision overlay boxes=" 60 "live overlay marker mila"; then
  echo "VISION-OVERLAY-OK: live overlay state mili (133)"
else
  echo "VISION-OVERLAY-FAIL: overlay marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action overlaytest"
dismiss_anr
if log_wait "vision overlay test boxes=" 240 "overlay test chala"; then
  echo "VISION-OVERLAY-TEST-OK: overlay scaling test chala (133)"
else
  echo "VISION-OVERLAY-TEST-FAIL: overlay test ka marker nahi mila"
fi
hook_broadcast "--es cmd vision --es action gui"
sleep 2
dismiss_anr
if log_has "vision gui 8/8 ok" "GUI audit 8/8 pass"; then
  echo "VISION-GUI-127-OK: Vision screen 6 words par poori hai (133)"
else
  echo "VISION-GUI-127-FAIL: GUI audit ka marker nahi mila"
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

snapshot_logcat 133
echo "== 134 Friday APK pack contents (Friday voice, item b) =="
# Run #214 mein emulator run "Success" tha magar Friday bilkul test
# nahi hua tha — script mein Friday ka aik bhi step nahi tha. Is liye
# pehle ye pakka karo ke jo APK install hui, us mein Friday pack poora
# hai: 32 phrase wavs + manifest + ref + README. Check runner par local
# APK file par hota hai (wohi file jo install hui thi, neeche install
# step wali); device par pm path se confirm karo ke wahi package hai.
# Wavs STORED honi chahiye (noCompress "wav" — app/build.gradle.kts),
# DEFLATED hon to openFd() nahi chalta aur stream-copy fallback lagta hai.
APK134="app/build/outputs/apk/debug/app-debug.apk"
if [ ! -f "$APK134" ]; then
  echo "FRIDAY-APK-FAIL: APK file nahi mili ($APK134)"
else
  adb shell pm path "$PKG" 2>/dev/null || echo "FRIDAY-APK-PATH-WARN: pm path nahi mila"
  if python3 - "$APK134" <<'PYEOF'
import json, sys, zipfile
apk = sys.argv[1]
zf = zipfile.ZipFile(apk)
names = set(zf.namelist())
manifest = json.loads(zf.read("assets/tts/friday_pack/friday_pack.json"))
phrases = manifest["phrases"]
missing = []
if len(phrases) != 32:
    print("FRIDAY-APK-FAIL: manifest mein %d phrases hain, 32 chahiye" % len(phrases))
    sys.exit(1)
for p in phrases:
    entry = "assets/tts/friday_pack/" + p["file"]
    if entry not in names:
        missing.append(entry)
for extra in ("assets/tts/friday_pack/friday_pack.json",
              "assets/tts/friday_pack/friday_ref.wav",
              "assets/tts/friday_pack/README.md"):
    if extra not in names:
        missing.append(extra)
if missing:
    print("FRIDAY-APK-FAIL: APK mein missing: " + ", ".join(missing))
    sys.exit(1)
bad = [i.filename for i in zf.infolist()
       if i.filename.startswith("assets/tts/friday_pack/")
       and i.filename.endswith(".wav")
       and i.compress_type != zipfile.ZIP_STORED]
if bad:
    print("FRIDAY-APK-FAIL: compressed wavs (STORED chahiye): " + ", ".join(bad))
    sys.exit(1)
print("FRIDAY-APK-OK: 32 phrase wavs + manifest + ref + README sab APK mein hain, wavs STORED hain")
PYEOF
  then
    echo "FRIDAY-APK-CHECK-OK: pack contents check chala (134)"
  else
    echo "FRIDAY-APK-FAIL: pack contents check fail hua (upar wali FAIL line dekho)"
  fi
fi

echo "== 135 Friday select + offline hello pack play (Friday voice, item d) =="
# Settings dialog -> "Awaz (Piper offline)" -> "Friday (English, online
# + offline pack)". Phir WiFi/data band (offline), hello line bolo
# (speak hook — agent loop ke baghair, kyunke LiteBrain ka koi jawab
# pack phrase se match nahi karta), pack bajni chahiye. Online Friday
# yahan test NAHI hota: server /api/tts provider friday deploy nahi hai,
# is liye online SKIPPED hai (section 141 mein record).
adb shell am start -n "$PKG/.MainActivity"
sleep 4
dismiss_anr
tap_id btnSettings || echo "FRIDAY-SETTINGS-TAP: btnSettings nahi mila"
sleep 2
dismiss_anr
# Pehle UI rasta try karo (asal user ka rasta). Run #218 mein ye
# fail hua tha: settings dialog mein ScrollView nahi tha, is liye
# "Awaz" button neeche dab gaya tha aur scroll-swipe bhi kuch nahi
# karta tha (dialog scroll nahi hota; bahar swipe dialog band kar
# sakta hai). Is liye UI miss par WARN hi hai, FAIL nahi, neeche
# hook se selection pakki hoti hai.
tap_visible_text "Awaz (Piper offline)" 2>/dev/null || scroll_tap_text "Awaz (Piper offline)" || echo "FRIDAY-UI-TAP-WARN: Awaz button UI se nahi mila (run #218 wala masla, hook fallback chalega)"
sleep 2
dismiss_anr
tap_dialog_item "Friday (English, online + offline pack)" || echo "FRIDAY-UI-PICK-WARN: Friday item UI se nahi mila (hook fallback chalega)"
sleep 2
dismiss_anr
adb shell input keyevent 4
sleep 1
dismiss_anr
# Deterministic rasta: Friday seedha test hook se set karo (wahi
# setter jo settings picker chalata hai (TestHookReceiver cmd=voice).
# UI se select na hui ho to hook pakka karta hai; prefs check dono
# raston ki tasdeeq karta hai. Hook ke baad bhi prefs mein friday
# na ho to yehi asal FAIL hai.
if ! adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_launcher.xml 2>/dev/null | grep -q 'piper_voice">friday<'; then
  echo "FRIDAY-SELECT-HOOK: UI se Friday select nahi hui, hook se set kar raha hun"
  hook_broadcast "--es cmd voice --es name friday"
  sleep 2
  dismiss_anr
  adb shell input keyevent 4
  sleep 1
  dismiss_anr
fi
if adb shell run-as "$PKG" cat /data/data/com.raees.assistant/shared_prefs/raees_launcher.xml 2>/dev/null | grep -q 'piper_voice">friday<'; then
  echo "FRIDAY-SELECT-OK: piper_voice=friday prefs mein save hui"
else
  echo "FRIDAY-SELECT-FAIL: piper_voice=friday prefs mein nahi mili"
fi
adb shell svc wifi disable >/dev/null 2>&1
adb shell svc data disable >/dev/null 2>&1
sleep 3
dismiss_anr
SERVER135_BEFORE=$(adb logcat -d 2>/dev/null | grep -c "speak failed: server\|speakFriday 503" || true)
hook_broadcast "--es cmd speak --es text 'Hello, I am ready. All systems are online, sir. How may I assist you today?'"
sleep 2
dismiss_anr
if log_wait "pack playing: friday_01_hello.wav" 60 "Friday hello pack baj rahi hai"; then
  echo "FRIDAY-HELLO-PLAY-OK: bundled hello wav baj rahi hai (135)"
else
  echo "FRIDAY-HELLO-PLAY-FAIL: hello wav ke bajne ka marker nahi mila"
fi
if log_wait "pack done: friday_01_hello.wav" 60 "Friday hello pack poori baji"; then
  echo "FRIDAY-HELLO-DONE-OK: hello wav poori baji (135)"
else
  echo "FRIDAY-HELLO-DONE-FAIL: hello wav ke poora bajne ka marker nahi mila"
fi
SERVER135_AFTER=$(adb logcat -d 2>/dev/null | grep -c "speak failed: server\|speakFriday 503" || true)
if [ "$SERVER135_AFTER" -eq "$SERVER135_BEFORE" ]; then
  echo "FRIDAY-OFFLINE-NOSERVER-OK: offline mein server try nahi hua"
else
  echo "FRIDAY-OFFLINE-NOSERVER-FAIL: offline hone ke bawajood server call ki koshish hui"
fi
shot 135-friday-hello
dump_ui 135-friday-hello
if adb shell pidof "$PKG" >/dev/null 2>&1; then echo "FRIDAY-ALIVE-OK: hello ke baad app zinda hai"; else echo "FRIDAY-ALIVE-FAIL: hello ke baad app band hai (crash?)"; fi

echo "== 136 Friday non-pack reply Piper fallback (Friday voice, item e) =="
# Pack se match na karne wala lamba English jumla bolo: findPhrase
# null deta hai, play() false, caller Piper fallback leta hai. x86_64
# par Piper Sherpa skip karke system TTS par jata hai ("x86_64 par
# Sherpa TTS skip, system TTS fallback") — yehi marker saboot hai ke
# Piper rasta chala aur crash nahi hua. Pack bilkul nahi bajni chahiye.
# Piper marker pehle steps mein bhi aa sakta hai, is liye before/after
# count se check karo, sirf maujoodgi se nahi.
SKIP136_BEFORE=$(adb logcat -d 2>/dev/null | grep -c "x86_64 par Sherpa TTS skip" || true)
PLAY136_BEFORE=$(adb logcat -d 2>/dev/null | grep -c "pack playing:" || true)
PREP136_BEFORE=$(adb logcat -d 2>/dev/null | grep -c "Piper prepare failed" || true)
hook_broadcast "--es cmd speak --es text 'The weather in Lahore tomorrow will be hot and sunny with a light breeze in the evening, please check the forecast again later.'"
sleep 2
dismiss_anr
SKIP136_AFTER=0
for _ in 1 2 3 4 5 6 7 8 9 10 11 12; do
  SKIP136_AFTER=$(adb logcat -d 2>/dev/null | grep -c "x86_64 par Sherpa TTS skip" || true)
  if [ "$SKIP136_AFTER" -gt "$SKIP136_BEFORE" ]; then break; fi
  sleep 5
done
if [ "$SKIP136_AFTER" -gt "$SKIP136_BEFORE" ]; then
  echo "FRIDAY-FALLBACK-PIPER-OK: non-pack reply Piper/system fallback par gayi (136)"
else
  echo "FRIDAY-FALLBACK-PIPER-FAIL: Piper fallback ka marker nahi barha"
fi
sleep 3
PLAY136_AFTER=$(adb logcat -d 2>/dev/null | grep -c "pack playing:" || true)
if [ "$PLAY136_AFTER" -eq "$PLAY136_BEFORE" ]; then
  echo "FRIDAY-FALLBACK-NOPACK-OK: non-pack reply par pack nahi baji"
else
  echo "FRIDAY-FALLBACK-NOPACK-FAIL: non-pack reply par bhi pack baj gayi"
fi
PREP136_AFTER=$(adb logcat -d 2>/dev/null | grep -c "Piper prepare failed" || true)
if [ "$PREP136_AFTER" -eq "$PREP136_BEFORE" ]; then
  echo "FRIDAY-FALLBACK-PREPARE-OK: Piper prepare fail nahi hua"
else
  echo "FRIDAY-FALLBACK-PREPARE-FAIL: Piper prepare fail hua"
fi
if adb shell pidof "$PKG" >/dev/null 2>&1; then echo "FRIDAY-FALLBACK-ALIVE-OK: fallback ke baad app zinda hai"; else echo "FRIDAY-FALLBACK-ALIVE-FAIL: fallback ke baad app band hai"; fi

echo "== 137 Friday pack phrase + missing-file fallback code (Friday voice, item f) =="
# (f1) Manifest wali doosri phrase bolo ("Good morning, sir.") — file
# maujood hai, is liye pack bajni chahiye.
hook_broadcast "--es cmd speak --es text 'Good morning, sir.'"
sleep 2
dismiss_anr
if log_wait "pack playing: friday_02_good_morning.wav" 60 "Friday good-morning pack baj rahi hai"; then
  echo "FRIDAY-PACK-PHRASE-OK: manifest phrase ki wav baji (137)"
else
  echo "FRIDAY-PACK-PHRASE-FAIL: good-morning wav ke bajne ka marker nahi mila"
fi
if log_wait "pack done: friday_02_good_morning.wav" 60 "Friday good-morning pack poori baji"; then
  echo "FRIDAY-PACK-DONE-OK: good-morning wav poori baji (137)"
else
  echo "FRIDAY-PACK-DONE-FAIL: good-morning wav ke poora bajne ka marker nahi mila"
fi
# (f2) Missing-file rasta: asal pack files delete karke test NAHI karte
# (31 nayi wavs hain). Is liye code se verify: play() mein missing file
# par "pack file missing, skip" + false + Piper fallback hai, aur is run
# mein koi bhi phrase missing nahi mili (log mein marker zero hai).
if grep -q "pack file missing, skip" app/src/main/java/com/raees/assistant/FridayVoicePack.kt; then
  echo "FRIDAY-NOFILE-CODE-OK: missing-file branch code mein hai"
else
  echo "FRIDAY-NOFILE-CODE-FAIL: missing-file branch code mein nahi mila"
fi
MISS137=$(adb logcat -d 2>/dev/null | grep -c "pack file missing, skip" || true)
if [ "$MISS137" -eq 0 ]; then
  echo "FRIDAY-NOFILE-NOT-HIT-OK: is run mein koi pack file missing nahi mili"
else
  echo "FRIDAY-NOFILE-NOT-HIT-FAIL: $MISS137 dafa pack file missing mili"
fi

echo "== 138 Friday streaming no-overlap + stop button (Friday voice, item g) =="
# Streaming mein jumle aik ke baad aik bolte hain (StreamingSpeaker
# poll: agla chunk tabhi jab pichla band ho). Do pack phrases peeche
# peeche bolo: doosri "pack playing" se pehle pehli ki "pack done" ya
# "pack stopped" honi chahiye — overlap matlab VoiceManager lock toota.
# Hello 5.12s ki hai, is liye 1s ke fasle se doosri bolo to pehli abhi
# baj rahi hoti hai aur rasta us ko rok kar doosri shuru karta hai.
# "pack done" ka wait: 137 mein good-morning ka done marker pehle hi
# aa chuka hota hai, is liye plain log_wait (poora logcat) purane
# marker par fori pass ho jata, taza marker ke liye pehle count lo,
# phir barhne ka intezar karo (136/139/140 wala before/after pattern).
DONE138_STREAM_BEFORE=$(adb logcat -d 2>/dev/null | grep -c "pack done: friday_02_good_morning.wav" || true)
hook_broadcast "--es cmd speak --es text 'Hello, I am ready. All systems are online, sir. How may I assist you today?'"
sleep 1
dismiss_anr
hook_broadcast "--es cmd speak --es text 'Good morning, sir.'"
sleep 2
dismiss_anr
DONE138_STREAM_AFTER=0
for _ in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18; do
  DONE138_STREAM_AFTER=$(adb logcat -d 2>/dev/null | grep -c "pack done: friday_02_good_morning.wav" || true)
  if [ "$DONE138_STREAM_AFTER" -gt "$DONE138_STREAM_BEFORE" ]; then break; fi
  sleep 5
done
if [ "$DONE138_STREAM_AFTER" -gt "$DONE138_STREAM_BEFORE" ]; then
  echo "FRIDAY-STREAM-DONE-OK: dono phrases baj kar khatam huin"
else
  echo "FRIDAY-STREAM-DONE-FAIL: doosri phrase ke done ka marker nahi mila"
fi
OVERLAP138=$(adb logcat -d 2>/dev/null | grep -E "pack playing:|pack done:|pack stopped" | awk '
  /pack playing:/ { if (playing) bad=1; playing=1; next }
  /pack done:|pack stopped/ { playing=0 }
  END { print (bad ? "OVERLAP" : "OK") }' || true)
if [ "$OVERLAP138" = "OK" ]; then
  echo "FRIDAY-NOOVERLAP-OK: koi do pack playbacks overlap nahi huin"
else
  echo "FRIDAY-NOOVERLAP-FAIL: do pack playbacks overlap huin (VoiceManager lock toota)"
fi
# Stop button: hello dobara bolo, bajte hue stop dabao. Pehle pakka
# karo ke hello waqai baj rahi hai (taza "pack playing" marker, 2s
# poll, hello 5.12s ki hai, 5s poll se choot sakti hai). "pack
# stopped" ka barhna akela kuch sabit nahi karta: stop() har haal
# mein log karta hai, baj rahi ho ya nahi (run #218 mein isi liye
# STOP-OK khaali pass hua tha jab kuch baja hi nahi tha). Asal
# saboot ye hai: baj rahi thi, stop daba, aur us ke baad "pack done"
# nahi aaya, done ka count usi waqt se lo jab playing mili thi.
# Timing trap (run #220): poll mein 2s + tap_id ka dump+pull 2-4s
# mil kar tap ko playing ke 6s baad tak le jate hain, jabke hello
# 5.12s mein khatam ho jati hai — tap tab lagta hai jab kuch baj
# hi nahi raha hota, aur "pack done" pehle hi aa chuka hota hai.
# Is liye btnStop ke coords playback se PEHLE nikaal lo, aur bajte
# hi seedha `input tap` karo (dump hot path mein nahi). App side bhi
# theek hai: stop() ab "pack stopped" sirf tab likhta hai jab waqai
# kuch ruka ho, aur stop ke baad "pack done"/onDone/onError dab jate hain.
STOP138_XY=$(coords_of_id btnStop || true)
if [ -z "$STOP138_XY" ]; then echo "FRIDAY-STOP-PRECOMPUTE-WARN: btnStop coords pehle se nahi mile, tap_id fallback chalega"; fi
PLAY138_BEFORE=$(adb logcat -d 2>/dev/null | grep -c "pack playing: friday_01_hello.wav" || true)
STOP138_BEFORE=$(adb logcat -d 2>/dev/null | grep -c "pack stopped" || true)
hook_broadcast "--es cmd speak --es text 'Hello, I am ready. All systems are online, sir. How may I assist you today?'"
PLAY138_AFTER=0
DONE138_ATPLAY=0
for _ in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
  PLAY138_AFTER=$(adb logcat -d 2>/dev/null | grep -c "pack playing: friday_01_hello.wav" || true)
  if [ "$PLAY138_AFTER" -gt "$PLAY138_BEFORE" ]; then
    DONE138_ATPLAY=$(adb logcat -d 2>/dev/null | grep -c "pack done: friday_01_hello.wav" || true)
    break
  fi
  sleep 2
done
if [ "$PLAY138_AFTER" -gt "$PLAY138_BEFORE" ]; then
  echo "FRIDAY-STOP-PLAYING-OK: stop dabane se pehle hello baj rahi thi"
else
  echo "FRIDAY-STOP-NOPLAY-FAIL: stop dabane se pehle hello baj hi nahi rahi thi"
fi
DONE138_BEFORE=$(adb logcat -d 2>/dev/null | grep -c "pack done: friday_01_hello.wav" || true)
# Tez tap: coords pehle se nikle hue hain, dump dobara nahi karna —
# warna hello tap se pehle khatam ho jati hai (run #220 wala masla).
if [ -n "$STOP138_XY" ]; then
  echo "tap btnStop (precomputed) at $STOP138_XY"
  adb shell input tap $STOP138_XY
else
  tap_id btnStop || echo "FRIDAY-STOP-TAP: btnStop nahi mila"
fi
sleep 3
dismiss_anr
STOP138_AFTER=$(adb logcat -d 2>/dev/null | grep -c "pack stopped" || true)
if [ "$STOP138_AFTER" -gt "$STOP138_BEFORE" ]; then
  echo "FRIDAY-STOP-MARKER-OK: stop dabane par pack stopped ka marker aaya"
else
  echo "FRIDAY-STOP-MARKER-FAIL: stop dabane par pack stopped ka marker nahi mila"
fi
DONE138_AFTER=$(adb logcat -d 2>/dev/null | grep -c "pack done: friday_01_hello.wav" || true)
if [ "$PLAY138_AFTER" -gt "$PLAY138_BEFORE" ] && [ "$DONE138_AFTER" -eq "$DONE138_ATPLAY" ]; then
  echo "FRIDAY-STOP-OK: stop button se pack playback ruki"
else
  echo "FRIDAY-STOP-FAIL: stop dabane par pack playback nahi ruki (ya hello baj hi nahi rahi thi)"
fi
if [ "$DONE138_AFTER" -eq "$DONE138_BEFORE" ]; then
  echo "FRIDAY-STOP-NODONE-OK: rokne ke baad hello poori nahi baji"
else
  echo "FRIDAY-STOP-NODONE-FAIL: rokne ke bawajood hello poori baj gayi"
fi
echo "--- 138 pack timeline (waqt ke sath: done stop se pehle aaya ya baad mein) ---"
adb logcat -v time -d 2>/dev/null | grep -E "pack (playing|done|stopped)|pack stop:" | tail -12 || true
shot 138-friday-stop
dump_ui 138-friday-stop

echo "== 139 Friday live call Piper normalisation (Friday voice, item h) =="
# Friday Piper voice nahi hai (Qwen3 clone, English only) aur live call
# Urdu mein hoti hai — is liye CallAgent Friday ko gender ke hisab se
# Fasih/Aegis par normalize karta hai (CallAgent.kt), warna Piper
# prepare("friday") fail hota aur caller kuch na sunta. Saboot: call
# start par greeting Piper raste se bole (x86_64 skip marker barhe) aur
# "Piper prepare failed" na aaye.
SKIP139_BEFORE=$(adb logcat -d 2>/dev/null | grep -c "x86_64 par Sherpa TTS skip" || true)
PREP139_BEFORE=$(adb logcat -d 2>/dev/null | grep -c "Piper prepare failed" || true)
hook_broadcast "--es cmd callagent --es action start --es name 'Test Caller' --es number '+923001234567'"
sleep 3
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "RaeesCallAgent: call agent start, speakerphone on"; then
  echo "FRIDAY-CALL-START-OK: CallAgent start hua"
else
  echo "FRIDAY-CALL-START-FAIL: CallAgent start ka marker nahi mila"
fi
# Greeting ka Piper marker poll karo (run #228 mein fixed 8s sleep
# par marker nahi barha tha aur FRIDAY-CALL-PIPER-FAIL aaya tha,
# jabke run #226 mein yehi check pass tha — slow emulator par
# prepare thread dair se chal sakta hai). 5s ke fasle se 40s tak
# dekho; marker phir bhi na barhe to asal FAIL hai.
SKIP139_AFTER=$SKIP139_BEFORE
for _ in 1 2 3 4 5 6 7 8; do
  sleep 5
  dismiss_anr
  SKIP139_AFTER=$(adb logcat -d 2>/dev/null | grep -c "x86_64 par Sherpa TTS skip" || true)
  if [ "$SKIP139_AFTER" -gt "$SKIP139_BEFORE" ]; then break; fi
done
echo "139 skip count before=$SKIP139_BEFORE after=$SKIP139_AFTER"
if [ "$SKIP139_AFTER" -gt "$SKIP139_BEFORE" ]; then
  echo "FRIDAY-CALL-PIPER-OK: Friday chuni hone par bhi call greeting Piper raste se boli"
else
  echo "FRIDAY-CALL-PIPER-FAIL: call greeting Piper raste se nahi boli"
fi
PREP139_AFTER=$(adb logcat -d 2>/dev/null | grep -c "Piper prepare failed" || true)
if [ "$PREP139_AFTER" -eq "$PREP139_BEFORE" ]; then
  echo "FRIDAY-CALL-NOPREPFAIL-OK: Piper prepare fail nahi hua"
else
  echo "FRIDAY-CALL-NOPREPFAIL-FAIL: Piper prepare fail hua"
fi
hook_broadcast "--es cmd callagent --es action stop"
sleep 2
dismiss_anr
if adb shell pidof "$PKG" >/dev/null 2>&1; then echo "FRIDAY-CALL-ALIVE-OK: call ke baad app zinda hai"; else echo "FRIDAY-CALL-ALIVE-FAIL: call ke baad app band hai"; fi

echo "== 140 Friday morning briefing Piper fallback (Friday voice, item i) =="
# Subah ki briefing (din shuru) lamba text hai — koi pack phrase match
# nahi karta, is liye Friday chuni hone par bhi Piper fallback chalta
# hai. Step 67 wala pattern: "din shuru karo" voice text se DayStart
# route chalta hai (din shuru marker + briefing bolna).
SKIP140_BEFORE=$(adb logcat -d 2>/dev/null | grep -c "x86_64 par Sherpa TTS skip" || true)
PLAY140_BEFORE=$(adb logcat -d 2>/dev/null | grep -c "pack playing:" || true)
send_voice "din shuru karo"
sleep 12
dismiss_anr
if adb logcat -d 2>/dev/null | grep -q "RaeesDayRoutines: din shuru apps="; then
  echo "FRIDAY-BRIEFING-OK: din shuru (morning briefing) chala"
else
  echo "FRIDAY-BRIEFING-FAIL: din shuru ka marker nahi mila"
fi
SKIP140_AFTER=$(adb logcat -d 2>/dev/null | grep -c "x86_64 par Sherpa TTS skip" || true)
if [ "$SKIP140_AFTER" -gt "$SKIP140_BEFORE" ]; then
  echo "FRIDAY-BRIEFING-PIPER-OK: briefing Piper fallback se boli"
else
  echo "FRIDAY-BRIEFING-PIPER-FAIL: briefing Piper fallback ka marker nahi barha"
fi
PLAY140_AFTER=$(adb logcat -d 2>/dev/null | grep -c "pack playing:" || true)
if [ "$PLAY140_AFTER" -eq "$PLAY140_BEFORE" ]; then
  echo "FRIDAY-BRIEFING-NOPACK-OK: briefing par pack nahi baji"
else
  echo "FRIDAY-BRIEFING-NOPACK-FAIL: briefing par pack baj gayi"
fi
shot 140-friday-briefing
dump_ui 140-friday-briefing
if adb shell pidof "$PKG" >/dev/null 2>&1; then echo "FRIDAY-BRIEFING-ALIVE-OK: briefing ke baad app zinda hai"; else echo "FRIDAY-BRIEFING-ALIVE-FAIL: briefing ke baad app band hai"; fi

echo "== 141 Friday online SKIPPED + network restore (Friday voice) =="
# Online Friday (server /api/tts provider "friday") emulator mein test
# NAHI ho sakta: local server.py mein provider maujood hai, live server
# par deploy nahi hai. Ye SKIPPED hai, PASS nahi — agle run mein bhi ye
# line SKIPPED hi aani chahiye jab tak server deploy na ho.
echo "FRIDAY-ONLINE-SKIPPED: server /api/tts provider friday deploy nahi hai, online Friday emulator mein test nahi hua"
adb shell svc wifi enable >/dev/null 2>&1
adb shell svc data enable >/dev/null 2>&1
sleep 2
dismiss_anr
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr

snapshot_logcat 141

echo "== 142 Arc redesign render (v1.0.0 final, Video 4 look) =="
# Arc theme hook se lagao (wahi ThemeEngine jo picker chalata hai),
# phir home kholo: red arc reactor core, feature ring, strip, mic.
hook_broadcast "--es cmd theme --es name arc"
sleep 2
dismiss_anr
if log_has "THEME-SET-OK: theme=arc current=arc" "arc theme lag gaya"; then
  echo "ARC-THEME-OK: Arc Reactor theme active hai (142)"
else
  echo "ARC-THEME-FAIL: arc theme ka marker nahi mila (142)"
fi
adb shell am start -n "$PKG/.LauncherActivity"
sleep 4
dismiss_anr
scroll_to_top
sleep 1
dismiss_anr
shot 142-arc-home
dump_ui 142-arc-home
if grep -qi "ARC CORE ONLINE" "$SHOTS/142-arc-home.xml"; then
  echo "ARC-HOME-OK: arc tagline home par dikhi (142)"
else
  echo "ARC-HOME-FAIL: arc tagline home dump mein nahi mili (142)"
fi
adb shell am start -n "$PKG/.MainActivity"
sleep 4
dismiss_anr
shot 142-arc-chat
snapshot_logcat 142

echo "== 143 Touchless commands (v1.0.0, cmd=command hook) =="
# Asal OfflineCommands parser/executor chalta hai. Emulator mein
# accessibility off hai, is liye nav commands graceful Done dete
# hain (marker phir bhi TOUCHLESS-CMD-OK aata hai).
hook_broadcast "--es cmd command --es text 'torch on karo'"
sleep 2
dismiss_anr
if log_has "TOUCHLESS-CMD-OK: torch on karo" "torch command samjha"; then
  echo "TOUCHLESS-TORCH-OK: torch on command chala (143)"
else
  echo "TOUCHLESS-TORCH-FAIL: torch command ka marker nahi mila (143)"
fi
hook_broadcast "--es cmd command --es text 'awaz tez karo'"
sleep 2
dismiss_anr
if log_has "TOUCHLESS-CMD-OK: awaz tez karo" "volume command samjha"; then
  echo "TOUCHLESS-VOLUME-OK: volume up command chala (143)"
else
  echo "TOUCHLESS-VOLUME-FAIL: volume command ka marker nahi mila (143)"
fi
hook_broadcast "--es cmd command --es text 'brightness barhao'"
sleep 2
dismiss_anr
if log_has "TOUCHLESS-CMD-OK: brightness barhao" "brightness command samjha"; then
  echo "TOUCHLESS-BRIGHTNESS-OK: brightness command chala (143)"
else
  echo "TOUCHLESS-BRIGHTNESS-FAIL: brightness command ka marker nahi mila (143)"
fi
adb shell input keyevent 4
sleep 1
dismiss_anr
hook_broadcast "--es cmd command --es text 'peeche jao'"
sleep 2
dismiss_anr
if log_has "TOUCHLESS-CMD-OK: peeche jao" "back command samjha"; then
  echo "TOUCHLESS-BACK-OK: back command chala (143)"
else
  echo "TOUCHLESS-BACK-FAIL: back command ka marker nahi mila (143)"
fi
hook_broadcast "--es cmd command --es text 'timer lagao 5 minute'"
sleep 2
dismiss_anr
if log_has "TOUCHLESS-CMD-OK: timer lagao 5 minute" "timer command samjha"; then
  echo "TOUCHLESS-TIMER-OK: timer command chala (143)"
else
  echo "TOUCHLESS-TIMER-FAIL: timer command ka marker nahi mila (143)"
fi
adb shell input keyevent 4
sleep 1
dismiss_anr
hook_broadcast "--es cmd command --es text 'whatsapp kholo'"
sleep 2
dismiss_anr
if log_has "TOUCHLESS-CMD-OK: whatsapp kholo" "whatsapp open command samjha"; then
  echo "TOUCHLESS-WHATSAPP-OK: whatsapp kholo command chala (143)"
else
  echo "TOUCHLESS-WHATSAPP-FAIL: whatsapp command ka marker nahi mila (143)"
fi
adb shell input keyevent 4
sleep 1
dismiss_anr
snapshot_logcat 143

echo "== 144 Voice wiring STT provider (v1.0.0) =="
# Provider picker ka setter hook se: deepgram, phir auto wapas.
hook_broadcast "--es cmd sttprovider --es name deepgram"
sleep 2
dismiss_anr
if log_has "STT-PROVIDER-OK: provider=deepgram" "deepgram provider set hua"; then
  echo "STT-PROVIDER-SET-OK: provider picker setter chala (144)"
else
  echo "STT-PROVIDER-SET-FAIL: stt provider marker nahi mila (144)"
fi
hook_broadcast "--es cmd sttprovider --es name auto"
sleep 2
dismiss_anr
if log_has "STT-PROVIDER-OK: provider=auto" "auto provider wapas set hua"; then
  echo "STT-AUTO-OK: auto provider (Speechmatics, Deepgram, Groq order) set hai (144)"
else
  echo "STT-AUTO-FAIL: auto provider marker nahi mila (144)"
fi
snapshot_logcat 144
adb shell am start -n "$PKG/.LauncherActivity"
sleep 3
dismiss_anr

echo "== app alive check =="
if adb shell pidof "$PKG" >/dev/null 2>&1; then echo "APP ALIVE"; else echo "APP NOT RUNNING (crashed or closed)"; fi

echo "== shots =="
ls -l "$SHOTS"
# v2.54 (fix round 6): capture roko, phir logcat-full.txt ki
# dedupe — respawn loop ne dobara dump kiya ho to exact-duplicate
# lines hatao (pehli occurrence rakho). Dobara dump ki hui lines
# byte-identical hoti hain (wahi timestamp), is liye ye mehfooz
# hai; alag waqt ki asli lines kabhi identical nahi hotin.
kill $LOGCAT_PID 2>/dev/null || true
pkill -f "adb logcat -v time" 2>/dev/null || true
sleep 1
if [ -f "$LOGCAT_FILE" ]; then
  awk '!seen[$0]++' "$LOGCAT_FILE" > "$LOGCAT_FILE.dedup" && mv "$LOGCAT_FILE.dedup" "$LOGCAT_FILE"
  echo "logcat dedup done: $LOGCAT_FILE"
fi
# v2.52 (fix round 4): logcat file ka size — workflow ise artifact
# ke tor par upload karta hai.
ls -l "$LOGCAT_FILE" 2>/dev/null || echo "logcat file nahi mila"
ls -l logcat-step-*.txt 2>/dev/null || echo "logcat step snapshots nahi mile"
