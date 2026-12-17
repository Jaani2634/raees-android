package com.raees.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * v0.1.8 Step 7: sandbox test hook — emulator mein mic nahi hota, is
 * liye test script is broadcast se voice path chalata hai.
 *
 * Action: com.raees.assistant.TEST
 * Extras:
 *   cmd=text, text="..."        -> MainActivity ko voice text (mic ya
 *                                 type box wala rasta hi chalta hai).
 *   cmd=speak, text="..."       -> seedha bolo (agent loop ke baghair):
 *                                 MainActivity.speak() chalta hai, Friday
 *                                 pack ya fallback rasta test karne ke
 *                                 liye (emulator mein LiteBrain ka koi
 *                                 jawab pack phrase se match nahi karta).
 *   cmd=voice, name=friday|fasih|aegis|system
 *                               -> Piper voice choice seedha set karo
 *                                 (wahi setter jo settings picker
 *                                 chalata hai). Friday select karne ka
 *                                 deterministic rasta: settings dialog
 *                                 mein ScrollView nahi hai, is liye UI
 *                                 tap se Friday nahi milti (run #218).
 *   cmd=wake                    -> wake word jesa: HUD LISTENING.
 *   cmd=hud, state=LISTENING    -> HUD state force karo (STANDBY,
 *                                 LISTENING, THINKING, SPEAKING).
 *   cmd=briefing                -> "briefing sunao" voice command.
 *   cmd=habit, type=..., key=..., count=N, daysago=D -> habit event
 *                                 N dafa record karo (routine test ke
 *                                 liye); daysago pichle din ka event
 *                                 banata hai (0 = aaj, 4 = 4 din pehle),
 *                                 har event 1 minute ke farq se.
 *   cmd=routine, action=mine|suggest|approve|reject, id=...
 *                               -> routine miner chalao, suggestions
 *                                 banao, ya suggestion approve/reject
 *                                 karo (items 53, 54).
 *   cmd=routine, action=seed, trigger=..., actionText=...
 *                               -> test routine seed karo (din shuru
 *                                 test ke liye, item 57).
 *   cmd=copilot, action=ideas|draft|slot|shop|shopdraft, idx=...,
 *     text=... -> video copilot ideas/draft/slot, shop summary ya
 *                                 customer draft (items 55, 56).
 *   cmd=day, action=start|end  -> din shuru ya din khatam chalao
 *                                 (item 57).
 *   cmd=mode, name=neend|kaam|gaadi, action=on|off
 *                               -> mode on ya off karo (item 58).
 *   cmd=call, state=ringing|offhook|idle, number=..., name=...
 *                               -> test incoming call simulate karo
 *                                 (CallDetector state machine, item 51).
 *   cmd=overlay, name=..., number=...
 *                               -> call overlay test mode mein dikhao
 *                                 (item 52).
 *   cmd=callagent, action=start|stop|takeover|text|live|incoming,
 *     name=..., number=..., text=..., on=true|false
 *                               -> CallAgent prototype chalao ya caller
 *                                 ki line simulate karo (item 52).
 *                                 Step 9: live on/off karo (live), ya
 *                                 live incoming call seedha router ko
 *                                 do (incoming, items 67-68).
 *   cmd=interview, action=ask|open, text=...
 *                               -> Step 9: interview second screen
 *                                 kholo (open) ya sawal ke sath kholo
 *                                 aur draft banao (ask, item 69).
 *   cmd=voicenote, action=share, text=...
 *                               -> Step 9: test voice note share karo
 *                                 (dummy audio file + test transcript),
 *                                 draft banao, audio delete karo,
 *                                 summary screen kholo (item 70).
 *   cmd=step10, action=open    -> Step 10: Step10Activity kholo
 *                                 (items 71-75).
 *   cmd=step11, action=open|parallel|specialist|guard|checkpoint,
 *     kind=..., text=...
 *                               -> Step 11: Step11Activity kholo
 *                                 (open), parallel briefing chalao
 *                                 (parallel), specialist handoff
 *                                 (specialist, kind=MUSIC|PHONE|
 *                                 RESEARCH|MEMORY), guardrail test
 *                                 (guard, kind=input|tool|output),
 *                                 ya checkpoint save/resume
 *                                 (checkpoint, kind=save|resume).
 *                                 Items 76-81.
 *   cmd=step12, action=open|sequential|parallel|loop|persona|
 *     research|sync, kind=..., text=...
 *                               -> Step 12: Step12Activity kholo
 *                                 (open), sequential/parallel workflow
 *                                 chalao, loop retry chalao (loop),
 *                                 persona badlo (persona, kind=
 *                                 dostana|rasmi|mukhtasar), research
 *                                 karo (research), ya server sync
 *                                 chalao (sync, kind=allow|deny|run).
 *                                 Items 82-87.
 *   cmd=step13, action=open|earning|privacy|voice|adapter|
 *     packs|community, kind=...
 *                               -> Step 13: Step13Activity kholo
 *                                 (open), earning entry joro aur
 *                                 roz/hafte ka total dikhao (earning),
 *                                 privacy dikhao/export/delete/cancel
 *                                 karo (privacy, kind=show|export|
 *                                 delete|cancel), voiceprint banao ya
 *                                 check karo (voice, kind=enroll|
 *                                 check), adapter load karo ya QVAC
 *                                 check karo (adapter, kind=load|
 *                                 qvac), language packs dikhao (packs),
 *                                 ya community routines on/off, dikhao
 *                                 ya template lagao (community,
 *                                 kind=toggle|show|apply).
 *                                 Items 88-90.
 *   cmd=step14, action=open|voice|perf|stability|backup|release
 *                               -> Step 14: Step14Activity kholo
 *                                 (open), har feature ka voice check
 *                                 karo (voice), performance aur battery
 *                                 dikhao (perf), stability dikhao
 *                                 (stability), backup verify karo
 *                                 (backup), release prep dikhao
 *                                 (release). Final polish.
 *   cmd=vision, action=open|camera|mode|photo|savephoto|video|
 *     frame|warmup|rules|mic|save|ocr|ocrsave|ocrhistory|scene|pointask|
 *     faceenroll|faceverify|faceemotion|emotion|facerecognize|
 *     facedelete|facelist|online|onlineask|memorysave|
 *     memoryrecall|memorylist, kind=..., path=..., name=..., smile=...,
 *     eyes=..., on=..., x=..., y=..., question=..., when=...
 *                               -> Vision v0.2.0 Step 1: VisionActivity
 *                                 kholo (open), camera available check
 *                                 karo (camera, back/front), mode
 *                                 badlo (mode, kind=dekho|parho|
 *                                 pehchano), photo analyse karo (photo,
 *                                 kind=gallery|screenshot|downloaded|
 *                                 shared, path=... ho to file parho,
 *                                 na ho to synthetic bitmap), test
 *                                 photo save karo (savephoto), video
 *                                 file ke frames analyse karo (video,
 *                                 path=...), aik frame analyse karo
 *                                 (frame), pehli analyse se pehle
 *                                 ML Kit models warm-up karo (warmup),
 *                                 hard rules dikhao (rules),
 *                                 mic tap acknowledge karo (mic), ya
 *                                 aakhri frame save karo (save).
 *                                 Items 91-93.
 *   cmd=routine10, action=seed|run|approve|reject|weekly,
 *     trigger=..., actionText=..., id=...
 *                               -> Step 10: Routine Level 3 seed karo,
 *                                 chalao, approve/reject karo, ya
 *                                 haftay ki summary log karo
 *                                 (items 71, 72).
 *   cmd=macro, action=start|step|stop|run|list, name=...,
 *     kind=..., target=..., text=..., id=...
 *                               -> Step 10: macro record karo, step
 *                                 joro, band karo, chalao (item 73).
 *   cmd=smarthome, action=status|testmode|list|on|off,
 *     entity=...               -> Step 10: smart home status, test
 *                                 mode devices, on/off (item 74).
 *   cmd=briefing10, action=morning|evening|cache|peruser
 *                               -> Step 10: briefing polish (sources
 *                                 aur kal ka cache), ya per-user
 *                                 memory files ka test (item 75).
 *   cmd=floating, action=start|stop
 *                               -> floating overlay button dikhao ya
 *                                 band karo (item 47).
 *   cmd=boot                    -> boot animation dobara dikhao
 *                                 (item 48).
 *   cmd=idle                    -> idle greeting fori dikhao
 *                                 (item 48).
 *   cmd=hudmodules              -> HUD modules refresh karo
 *                                 (item 49).
 *   cmd=modellab, action=open|benchmark|download, id=...
 *                               -> model lab kholo, benchmark chalao
 *                                 ya download shuru karo (item 50).
 *   cmd=onboard, name=..., lang=..., work=..., morning=...,
 *     apps=..., guest=true|false
 *                               -> onboarding flow chalao, 5 sawal
 *                                 ke jawab save karo aur 6 starter
 *                                 routines banao (item 59).
 *   cmd=voiceroute, action=route|state|offline|whisper,
 *     text=..., online=true|false, groq=true|false, state=...
 *                               -> Step 7: voice route ka faisla log
 *                                 karo (route), aik feedback state
 *                                 dikhao (state: LISTENING/THINKING/
 *                                 EXECUTING), offline fallback check
 *                                 karo (offline), Whisper available
 *                                 hai ya nahi batayo (whisper).
 *                                 Items 109-113.
 *   cmd=keystatus, action=open|delete, kind=..., test_mode=true|false
 *                               -> Step 7: KeyStatus screen kholo
 *                                 (test mode mein demo rows, warna
 *                                 live server), ya aik key ka delete
 *                                 confirm kholo (auto_delete_kind).
 *                                 Items 114, 115, 118, 120, 121.
 *   cmd=wa, action=toggle|add|level|simulate|open,
 *     on=true|false, name=..., number=..., level=1|2, text=...,
 *     target=true|false
 *                               -> Step 8: WhatsApp auto-reply test
 *                                 (items 60-63). toggle: bara switch
 *                                 on/off karo. add: trusted circle
 *                                 mein contact jodo. level: contact
 *                                 ka level badlo. simulate: WhatsApp
 *                                 message simulate karo (target=true
 *                                 par test RemoteInput target banta
 *                                 hai, auto send ka rasta end-to-end
 *                                 chalta hai). open: WhatsApp screen
 *                                 kholo.
 *   cmd=missed, number=..., name=...
 *                               -> Step 8: missed call simulate karo
 *                                 (items 64-66). CallDetector se
 *                                 ringing + idle chalao (missed
 *                                 record banta hai) aur
 *                                 MissedCallHandler chalao (auto
 *                                 text ya draft, reminder, summary).
 *   Action com.raees.assistant.WA_TEST_SENT (test RemoteInput
 *   target se broadcast): "WA-SENT-OK" log karo, taake auto send
 *   ka rasta emulator mein prove ho.
 *
 * Safe kyun hai:
 * - Sirf debug builds mein kaam karta hai (BuildConfig.DEBUG check).
 *   Release build mein broadcast aaye to kuch nahi hota.
 * - Text wala rasta wahi handleVoiceText hai jo mic/type se chalta
 *   hai — SecurityManager gate, guardrails aur confirm-first us par
 *   bhi lagte hain. Is se koi naya kaam nahi khulta, sirf test script
 *   mic ke baghair wahi rasta chala sakti hai.
 * - HUD states sirf reactor ki halat badalte hain, koi kaam nahi karte.
 * - Habit event sirf local DB mein aik row hai, koi network nahi.
 * - Koi message, call, payment ya delete is rasta se nahi hota.
 */
class TestHookReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_TEST = "com.raees.assistant.TEST"
        private const val TAG = "RaeesTestHook"

        // Vision fix round 5: har hook apne thread par chalta hai.
        // Fix round 3 wala single-thread executor hata diya — round 4
        // mein pehli analyse (warm-up) 300s+ atki to baad wali tamam
        // analyse hooks us ke peeche queue mein atki rehti thin, aur
        // frame/photo/OCR ke waits khaali guzar gaye. Ab aik stuck
        // analyse kisi aur hook ko block nahi karta. Analyse-gated
        // hooks phir bhi aik waqt mein sirf aik analyse chalate hain
        // (fair semaphore — round 2 wala concurrent ML Kit + 2 GB
        // emulator memory pressure lesson); slot na mile to "vision
        // analyse busy" marker ke sath foran wapas, queue mein kabhi
        // nahi atakte. Non-analyse hooks (savephoto, recall, list...)
        // semaphore ke baghair chalte hain. Receiver har broadcast
        // par naya banta hai, is liye semaphore companion (static)
        // mein hai.
        private val analyseSlot = Semaphore(1, true)
        private const val ANALYSE_SLOT_TIMEOUT_MS = 300_000L

        // Vision hook ka kaam apne thread par chalao; block ke
        // andar return@runVisionHook se foran niklo.
        private fun runVisionHook(block: () -> Unit) {
            Thread { block() }.apply {
                name = "vision-hook"
                isDaemon = true
                start()
            }
        }

        // Analyse-gated hook: pehle analyse slot lo (sirf aik
        // analyse aik waqt mein). Slot timeout par "vision analyse
        // busy" log kar ke foran wapas — queue mein nahi atakna.
        // Block ke andar return@runAnalyseHook se foran niklo.
        private fun runAnalyseHook(action: String, block: () -> Unit) {
            Thread {
                val acquired = try {
                    analyseSlot.tryAcquire(
                        ANALYSE_SLOT_TIMEOUT_MS, TimeUnit.MILLISECONDS
                    )
                } catch (e: InterruptedException) {
                    false
                }
                if (!acquired) {
                    Log.d(TAG, "vision analyse busy action=$action")
                    return@Thread
                }
                try {
                    block()
                } finally {
                    analyseSlot.release()
                }
            }.apply {
                name = "vision-analyse-hook"
                isDaemon = true
                start()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (!BuildConfig.DEBUG) {
            Log.d(TAG, "release build, ignoring test hook")
            return
        }
        // Step 8 test RemoteInput target: auto send ka broadcast
        // wapas aaya, matlab RemoteInput send ka rasta chala.
        if (intent.action == "com.raees.assistant.WA_TEST_SENT") {
            val reply = try {
                android.app.RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence("wa_reply")?.toString().orEmpty()
            } catch (e: Exception) {
                ""
            }
            Log.d(TAG, "WA-SENT-OK: test target ko reply mila text=$reply")
            return
        }
        val cmd = intent.getStringExtra("cmd").orEmpty()
        Log.d(TAG, "test hook cmd=$cmd")
        try {
            when (cmd) {
                "text" -> {
                    val text = intent.getStringExtra("text").orEmpty()
                    if (text.isBlank()) {
                        Log.d(TAG, "text cmd with empty text, ignoring")
                        return
                    }
                    Log.d(TAG, "voice text via hook: $text")
                    openMainWithText(context, text)
                }
                "speak" -> {
                    // Friday test (v0.2.0): seedha bolna, agent loop ke
                    // baghair. Emulator mein LiteBrain ka koi jawab pack
                    // phrase se match nahi karta, is liye pack ya
                    // fallback rasta sirf isi se test hota hai.
                    // Production rasta hi chalta hai (MainActivity.speak
                    // -> speakWithEmotion -> Friday branch), koi stub nahi.
                    val text = intent.getStringExtra("text").orEmpty()
                    if (text.isBlank()) {
                        Log.d(TAG, "speak cmd with empty text, ignoring")
                        return
                    }
                    Log.d(TAG, "speak via hook: $text")
                    val i = Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        putExtra("raees_speak_text", text)
                    }
                    context.startActivity(i)
                }
                "voice" -> {
                    // Friday select (v0.2.0 fix, emulator run #218):
                    // settings dialog ka "Awaz" button neeche dab
                    // gaya hai (ScrollView nahi hai), is liye UI tap
                    // se Friday select nahi hoti. Ye hook wahi setter
                    // chalata hai jo settings picker chalata hai
                    // (PiperTtsEngine.setVoiceChoice), taake test
                    // deterministic rahe. Sirf debug builds mein.
                    val name = intent.getStringExtra("name").orEmpty().lowercase()
                    val voice = when (name) {
                        "friday" -> PiperTtsEngine.VOICE_FRIDAY
                        "aegis" -> PiperTtsEngine.VOICE_AEGIS
                        "system" -> PiperTtsEngine.VOICE_SYSTEM
                        else -> PiperTtsEngine.VOICE_FASIH
                    }
                    PiperTtsEngine.setVoiceChoice(context, voice)
                    Log.d(TAG, "voice set via hook: $voice")
                }
                "command" -> {
                    // Touchless test (v1.0.0): asal OfflineCommands
                    // parser/executor chalao, narrator sirf log kare.
                    // Outcome marker: TOUCHLESS-CMD-OK/FAIL + spoken.
                    val text = intent.getStringExtra("text").orEmpty()
                    if (text.isBlank()) {
                        Log.d(TAG, "TOUCHLESS-CMD-FAIL: khaali text")
                        return
                    }
                    val narrator = TaskNarrator(object :
                        TaskNarrator.NarrationListener {
                        override fun onNarrate(
                            stage: TaskNarrator.Stage,
                            message: String
                        ) {
                            Log.d(TAG, "touchless narrate $stage: $message")
                        }
                    })
                    val outcome = OfflineCommands.tryHandle(
                        context, text, narrator, isOnline = false
                    )
                    when (outcome) {
                        is OfflineCommands.Outcome.Done ->
                            Log.d(TAG, "TOUCHLESS-CMD-OK: $text -> ${outcome.spoken}")
                        is OfflineCommands.Outcome.NeedsSmsConfirm ->
                            Log.d(TAG, "TOUCHLESS-CMD-CONFIRM: $text")
                        is OfflineCommands.Outcome.NotACommand ->
                            Log.d(TAG, "TOUCHLESS-CMD-FAIL: $text command nahi samjha")
                    }
                }
                "theme" -> {
                    // Redesign test (v1.0.0): theme seedha lagao,
                    // wahi ThemeEngine jo picker chalata hai.
                    val name = intent.getStringExtra("name").orEmpty().lowercase()
                    val ok = ThemeEngine.applyTheme(context, name)
                    Log.d(
                        TAG,
                        "THEME-SET-" + (if (ok) "OK" else "FAIL") +
                            ": theme=$name current=" +
                            ThemeEngine.currentThemeId(context)
                    )
                }
                "sttprovider" -> {
                    // Voice wiring test (v1.0.0): STT provider set karo.
                    val name = intent.getStringExtra("name").orEmpty().lowercase()
                    SettingsStore.setSttProvider(context, name)
                    Log.d(
                        TAG,
                        "STT-PROVIDER-OK: provider=" +
                            SettingsStore.getSttProvider(context)
                    )
                }
                "briefing" -> {
                    Log.d(TAG, "briefing via hook")
                    openMainWithText(context, "briefing sunao")
                }
                "wake" -> {
                    Log.d(TAG, "wake via hook -> LISTENING")
                    openMain(context)
                    HudStateBus.publish(HudState.LISTENING)
                }
                "hud" -> {
                    val stateName = intent.getStringExtra("state").orEmpty()
                    val state = when (stateName.uppercase()) {
                        "LISTENING" -> HudState.LISTENING
                        "THINKING" -> HudState.THINKING
                        "SPEAKING" -> HudState.SPEAKING
                        "EXECUTING" -> HudState.EXECUTING
                        else -> HudState.STANDBY
                    }
                    Log.d(TAG, "hud via hook -> $state")
                    openMain(context)
                    HudStateBus.publish(state)
                }
                "habit" -> {
                    val type = intent.getStringExtra("type").orEmpty()
                    val key = intent.getStringExtra("key").orEmpty()
                    val count = intent.getIntExtra("count", 1).coerceIn(1, 10)
                    val daysAgo = intent.getIntExtra("daysago", 0).coerceIn(0, 6)
                    if (type.isBlank() || key.isBlank()) {
                        Log.d(TAG, "habit cmd with empty type/key, ignoring")
                        return
                    }
                    val base = System.currentTimeMillis() - daysAgo * 24L * 60 * 60 * 1000
                    repeat(count) { i ->
                        HabitEngine.recordEventAt(context, type, key, base + i * 60000L)
                    }
                    Log.d(TAG, "habit recorded: type=$type key=$key count=$count daysago=$daysAgo")
                }
                "routine" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val id = intent.getLongExtra("id", -1L)
                    Log.d(TAG, "routine hook: action=$action id=$id")
                    // Room main thread par nahi chalta, is liye background thread.
                    Thread {
                        when (action) {
                            "mine" -> {
                                val (clusters, links) = RoutineMiner.mineAll(context)
                                Log.d(TAG, "routine mine done clusters=${clusters.size} links=${links.size}")
                            }
                            "suggest" -> {
                                val made = RoutineSuggester.suggestFromClusters(context)
                                Log.d(TAG, "routine suggest done new=${made.size}")
                            }
                            "approve" -> {
                                val ok = RoutineSuggester.approve(context, id)
                                Log.d(TAG, "routine approve id=$id ok=$ok")
                            }
                            "reject" -> {
                                val ok = RoutineSuggester.reject(context, id)
                                Log.d(TAG, "routine reject id=$id ok=$ok")
                            }
                            "seed" -> {
                                val trigger = intent.getStringExtra("trigger").orEmpty()
                                val actionText = intent.getStringExtra("actionText").orEmpty()
                                if (trigger.isBlank() || actionText.isBlank()) {
                                    Log.d(TAG, "routine seed needs trigger + actionText")
                                } else {
                                    val rowId = RaeesDatabase.get(context).routineDao().insert(
                                        RoutineEntity(
                                            trigger = trigger,
                                            action = actionText,
                                            confidence = 1.0f,
                                            timesSeen = 5,
                                            lastRun = System.currentTimeMillis(),
                                            enabled = true,
                                            source = "test"
                                        )
                                    )
                                    Log.d(TAG, "routine seeded id=$rowId trigger=$trigger action=$actionText")
                                }
                            }
                            else -> Log.d(TAG, "routine unknown action=$action")
                        }
                    }.start()
                }
                "copilot" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val idx = intent.getIntExtra("idx", 0).coerceAtLeast(0)
                    val text = intent.getStringExtra("text").orEmpty()
                    Log.d(TAG, "copilot hook: action=$action idx=$idx")
                    // Room/network main thread par nahi chalte, is liye background thread.
                    Thread {
                        when (action) {
                            "ideas" -> {
                                VideoCopilot.fetchIdeas(context) { ideas ->
                                    Log.d(TAG, "copilot ideas done count=${ideas.size}")
                                }
                            }
                            "draft" -> {
                                val ideas = VideoCopilot.latestIdeas(context)
                                val idea = ideas.getOrNull(idx)
                                if (idea == null) {
                                    Log.d(TAG, "copilot draft: no idea at idx=$idx")
                                } else {
                                    VideoCopilot.makeDraft(context, idea.text) { draft ->
                                        Log.d(TAG, "copilot draft done len=${draft.length}")
                                    }
                                }
                            }
                            "slot" -> {
                                val slot = VideoCopilot.scheduleSlotReminder(context)
                                Log.d(TAG, "copilot slot done slot=$slot")
                            }
                            "shop" -> {
                                ShopCopilot.summary(context) { summary ->
                                    Log.d(TAG, "copilot shop done len=${summary.length}")
                                }
                            }
                            "shopdraft" -> {
                                if (text.isBlank()) {
                                    Log.d(TAG, "copilot shopdraft needs text")
                                } else {
                                    ShopCopilot.draftCustomerReply(context, text) { draft ->
                                        Log.d(TAG, "copilot shopdraft done len=${draft.length}")
                                    }
                                }
                            }
                            else -> Log.d(TAG, "copilot unknown action=$action")
                        }
                    }.start()
                }
                "day" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    Log.d(TAG, "day hook: action=$action")
                    // Briefing/DB/file kaam main thread par nahi, is liye background thread.
                    Thread {
                        when (action) {
                            "start" -> {
                                DayRoutines.startDay(context, true) { text ->
                                    Log.d(TAG, "day start done len=${text.length}")
                                }
                            }
                            "end" -> {
                                DayRoutines.endDay(context) { text ->
                                    Log.d(TAG, "day end done len=${text.length}")
                                }
                            }
                            else -> Log.d(TAG, "day unknown action=$action")
                        }
                    }.start()
                }
                "mode" -> {
                    val name = intent.getStringExtra("name").orEmpty()
                    val action = intent.getStringExtra("action").orEmpty()
                    val modeName = when (name.lowercase()) {
                        "neend" -> ModesManager.MODE_NEEND
                        "kaam" -> ModesManager.MODE_KAAM
                        "gaadi" -> ModesManager.MODE_GAADI
                        else -> ""
                    }
                    if (modeName.isBlank()) {
                        Log.d(TAG, "mode hook: unknown name=$name")
                        return
                    }
                    // Room main thread par nahi chalta, is liye background thread.
                    Thread {
                        when (action) {
                            "on" -> {
                                val ok = ModesManager.applyMode(context, modeName)
                                Log.d(TAG, "mode on $modeName ok=$ok")
                            }
                            "off" -> {
                                ModesManager.turnOff(context)
                                Log.d(TAG, "mode off $modeName")
                            }
                            else -> Log.d(TAG, "mode unknown action=$action")
                        }
                    }.start()
                }
                "call" -> {
                    val state = intent.getStringExtra("state").orEmpty()
                    val number = intent.getStringExtra("number").orEmpty()
                    val name = intent.getStringExtra("name").orEmpty()
                    Log.d(TAG, "call hook: state=$state")
                    CallDetector.get(context).simulate(state, number, name)
                }
                "overlay" -> {
                    val name = intent.getStringExtra("name").orEmpty()
                    val number = intent.getStringExtra("number").orEmpty()
                    Log.d(TAG, "overlay hook: name=$name")
                    val ok = CallOverlayService.start(
                        context,
                        name.ifBlank { "Test Caller" },
                        number
                    )
                    Log.d(TAG, "overlay hook result=$ok")
                }
                "callagent" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val name = intent.getStringExtra("name").orEmpty()
                    val number = intent.getStringExtra("number").orEmpty()
                    Log.d(TAG, "callagent hook: action=$action")
                    when (action) {
                        "start" -> CallAgent.start(
                            context,
                            name.ifBlank { "Test Caller" },
                            number
                        )
                        "stop" -> CallAgent.stop()
                        "takeover" -> CallAgent.takeover()
                        "text" -> {
                            val text = intent.getStringExtra("text").orEmpty()
                            if (text.isNotBlank()) {
                                CallAgent.simulateCallerText(text)
                            }
                        }
                        // Step 9 live: switch on/off karo. Default OFF
                        // hai, test mein pehle on karna lazmi hai.
                        "live" -> {
                            val on = intent.getBooleanExtra("on", false)
                            SettingsStore.setCallAgentLive(context, on)
                            Log.d(TAG, "callagent live on=$on")
                        }
                        // Step 9 live: incoming call seedha live router
                        // ko do (asal rasta CallDetector listener se
                        // aata hai; ye hook wahi faisla chalata hai,
                        // taake test MainActivity ke baghair bhi chale).
                        "incoming" -> {
                            CallAgentLive.onIncomingCall(
                                context,
                                number,
                                name.ifBlank { "Test Caller" }
                            )
                        }
                        else -> Log.d(TAG, "callagent unknown action=$action")
                    }
                }
                "interview" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val text = intent.getStringExtra("text").orEmpty()
                    Log.d(TAG, "interview hook: action=$action")
                    val i = Intent(context, InterviewSecondScreenActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        if (action == "ask" && text.isNotBlank()) {
                            putExtra("question", text)
                        }
                    }
                    context.startActivity(i)
                }
                "voicenote" -> {
                    val text = intent.getStringExtra("text").orEmpty()
                    Log.d(TAG, "voicenote hook: share")
                    if (text.isBlank()) {
                        Log.d(TAG, "voicenote share needs text")
                    } else {
                        // Emulator mein asal audio file nahi hoti, is
                        // liye chhoti si dummy file banao; handler us
                        // ko copy karke test transcript se draft
                        // banata hai aur audio delete karta hai.
                        val dummy = File(
                            context.cacheDir,
                            "voicenote_test_" + System.currentTimeMillis() + ".ogg"
                        )
                        try {
                            dummy.writeBytes(byteArrayOf(0, 1, 2, 3, 4, 5, 6, 7))
                        } catch (e: Exception) {
                            Log.d(TAG, "voicenote dummy write failed: ${e.message}")
                        }
                        VoiceNoteShareHandler.handleSharedAudio(
                            context, Uri.fromFile(dummy), text
                        ) { result ->
                            if (result.error != null) {
                                Log.d(TAG, "voicenote hook error: ${result.error}")
                            } else {
                                Log.d(TAG, "voicenote hook draft id=${result.draftId}")
                                VoiceNoteShareHandler.openSummary(context, result.draftId)
                            }
                        }
                    }
                }
                "floating" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    Log.d(TAG, "floating hook: action=$action")
                    when (action) {
                        "start" -> {
                            val ok = FloatingAssistantService.start(context)
                            Log.d(TAG, "floating start ok=$ok")
                        }
                        "stop" -> {
                            FloatingAssistantService.stop(context)
                            Log.d(TAG, "floating stop")
                        }
                        else -> Log.d(TAG, "floating unknown action=$action")
                    }
                }
                "boot" -> {
                    Log.d(TAG, "boot hook -> show boot animation")
                    openMainWithExtra(context, "show_boot", true)
                }
                "idle" -> {
                    Log.d(TAG, "idle hook -> force idle greeting")
                    openMainWithExtra(context, "force_idle_greeting", true)
                }
                "hudmodules" -> {
                    Log.d(TAG, "hudmodules hook -> open MainActivity")
                    openMain(context)
                }
                "modellab" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val id = intent.getStringExtra("id").orEmpty()
                    Log.d(TAG, "modellab hook: action=$action id=$id")
                    when (action) {
                        "open" -> {
                            val i = Intent(context, ModelLabActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(i)
                        }
                        "benchmark" -> {
                            ModelLab.benchmark(context) { result ->
                                Log.d(TAG, "modellab benchmark done $result")
                            }
                        }
                        "download" -> {
                            if (id.isBlank()) {
                                Log.d(TAG, "modellab download needs id")
                            } else {
                                Thread {
                                    val ok = ModelLab.download(context, id)
                                    Log.d(TAG, "modellab download id=$id ok=$ok")
                                }.start()
                            }
                        }
                        else -> Log.d(TAG, "modellab unknown action=$action")
                    }
                }
                "onboard" -> {
                    val answers = OnboardingFlow.Answers(
                        name = intent.getStringExtra("name").orEmpty(),
                        lang = intent.getStringExtra("lang").orEmpty().ifBlank { "ur" },
                        work = intent.getStringExtra("work").orEmpty(),
                        morningTime = intent.getStringExtra("morning").orEmpty(),
                        favouriteApps = intent.getStringExtra("apps").orEmpty(),
                        guest = intent.getBooleanExtra("guest", false)
                    )
                    Log.d(TAG, "onboard hook: guest=${answers.guest}")
                    OnboardingFlow.applyAnswers(context, answers) { made ->
                        Log.d(TAG, "onboard done routines=$made")
                    }
                }
                "voiceroute" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val text = intent.getStringExtra("text").orEmpty()
                    Log.d(TAG, "voiceroute hook: action=$action")
                    when (action) {
                        "route" -> {
                            val online = intent.getBooleanExtra("online", true)
                            val groq = intent.getBooleanExtra("groq", false)
                            val voskUsable = try {
                                VoskHelper(context).isVoskUsable()
                            } catch (e: Exception) {
                                false
                            }
                            val google = VoiceRoute.isGoogleAvailable(context)
                            val route = VoiceRoute.logRoute(online, voskUsable, google, groq, text)
                            Log.d(TAG, "voiceroute route=$route")
                        }
                        "state" -> {
                            val stateName = intent.getStringExtra("state").orEmpty()
                            val state = when (stateName.uppercase()) {
                                "LISTENING" -> HudState.LISTENING
                                "THINKING" -> HudState.THINKING
                                "SPEAKING" -> HudState.SPEAKING
                                "EXECUTING" -> HudState.EXECUTING
                                else -> HudState.STANDBY
                            }
                            openMain(context)
                            VoiceRoute.publish(state)
                            Log.d(TAG, "voiceroute state=$state")
                        }
                        "offline" -> {
                            val route = VoiceRoute.chooseRoute(false, false, false, false)
                            Log.d(TAG, "voiceroute offline route=$route")
                            Log.d("RaeesVoiceRoute", "offline fallback: ${VoiceRoute.offlineMessage()}")
                        }
                        "whisper" -> {
                            VoiceRoute.whisperCheck(context) { available, message ->
                                Log.d(TAG, "voiceroute whisper available=$available msg=$message")
                            }
                        }
                        else -> Log.d(TAG, "voiceroute unknown action=$action")
                    }
                }
                "keystatus" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val kind = intent.getStringExtra("kind").orEmpty()
                    val testMode = intent.getBooleanExtra("test_mode", true)
                    Log.d(TAG, "keystatus hook: action=$action kind=$kind test_mode=$testMode")
                    val i = Intent(context, KeyStatusActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        putExtra("test_mode", testMode)
                        if (action == "delete" && kind.isNotBlank()) {
                            putExtra("auto_delete_kind", kind)
                        }
                    }
                    context.startActivity(i)
                }
                "wa" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val name = intent.getStringExtra("name").orEmpty()
                    val number = intent.getStringExtra("number").orEmpty()
                    val text = intent.getStringExtra("text").orEmpty()
                    val level = intent.getIntExtra("level", 1).coerceIn(1, 2)
                    val withTarget = intent.getBooleanExtra("target", false)
                    Log.d(TAG, "wa hook: action=$action name=$name")
                    when (action) {
                        "toggle" -> {
                            val on = intent.getBooleanExtra("on", false)
                            WhatsAppReplyService.setEnabled(context, on)
                            Log.d(TAG, "wa toggle on=$on")
                        }
                        "add" -> {
                            if (name.isBlank() || number.isBlank()) {
                                Log.d(TAG, "wa add needs name + number")
                            } else {
                                TrustedCircle.addContact(context, name, number, level) { id ->
                                    Log.d(TAG, "wa add done id=$id name=$name level=$level")
                                }
                            }
                        }
                        "level" -> {
                            if (name.isBlank()) {
                                Log.d(TAG, "wa level needs name")
                            } else {
                                Thread {
                                    try {
                                        val contact = RaeesDatabase.get(context)
                                            .trustedContactDao().all()
                                            .firstOrNull {
                                                it.name.trim().equals(name.trim(), ignoreCase = true)
                                            }
                                        if (contact == null) {
                                            Log.d(TAG, "wa level: contact nahi mila name=$name")
                                        } else {
                                            TrustedCircle.setLevel(context, contact.id, level) { ok ->
                                                Log.d(TAG, "wa level done id=${contact.id} level=$level ok=$ok")
                                            }
                                        }
                                    } catch (e: Exception) {
                                        Log.d(TAG, "wa level failed: ${e.message}")
                                    }
                                }.start()
                            }
                        }
                        "simulate" -> {
                            if (name.isBlank() || text.isBlank()) {
                                Log.d(TAG, "wa simulate needs name + text")
                            } else {
                                WhatsAppReplyService.simulateMessage(
                                    context, name, number, text, withTarget
                                )
                                Log.d(TAG, "wa simulate name=$name target=$withTarget")
                            }
                        }
                        "open" -> {
                            val i = Intent(context, WhatsAppActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(i)
                            Log.d(TAG, "wa open WhatsAppActivity")
                        }
                        else -> Log.d(TAG, "wa unknown action=$action")
                    }
                }
                "step10" -> {
                    Log.d(TAG, "step10 hook -> open Step10Activity")
                    val i = Intent(context, Step10Activity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(i)
                }
                "step11" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val kind = intent.getStringExtra("kind").orEmpty()
                    val text = intent.getStringExtra("text").orEmpty()
                    Log.d(TAG, "step11 hook: action=$action")
                    when (action) {
                        "open" -> {
                            Log.d(TAG, "step11 hook -> open Step11Activity")
                            val i = Intent(context, Step11Activity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(i)
                        }
                        // Engines ke kaam background thread par (DB
                        // calls main thread par nahi chalte —
                        // routine10 wala pattern).
                        "parallel" -> Thread {
                            ParallelAgentRunner.runBriefing(context, true) { merged ->
                                Log.d(TAG, "step11 parallel done ok=${merged.okCount}/${merged.total} sources=${merged.sources.joinToString(",")}")
                            }
                        }.start()
                        "specialist" -> Thread {
                            val k = try {
                                SpecialistAgents.Kind.valueOf(kind.ifBlank { "RESEARCH" })
                            } catch (e: Exception) {
                                SpecialistAgents.Kind.RESEARCH
                            }
                            val req = text.ifBlank { "Lahore ke baare mein batao" }
                            SpecialistAgents.handoff(context, k, req, true) { result ->
                                Log.d(TAG, "step11 specialist done kind=$k ok=${result.ok} checked=${result.checked}")
                            }
                        }.start()
                        "guard" -> {
                            // Guardrail checks pure string checks hain.
                            when (kind.ifBlank { "input" }) {
                                "input" -> {
                                    val check = GuardrailEngine.checkInput("Ali ko paise bhejo")
                                    Log.d(TAG, "step11 guard input allowed=${check.allowed} tripwire=${check.tripwire} msg=${check.message}")
                                }
                                "tool" -> {
                                    val check = GuardrailEngine.checkToolCall("memory", "yeh yaadein delete karo")
                                    Log.d(TAG, "step11 guard tool tripwire=${check.tripwire} allowed=${check.allowed} msg=${check.message}")
                                }
                                "output" -> {
                                    val check = GuardrailEngine.checkOutput("Mera number 03001234567 hai, rabta karein")
                                    Log.d(TAG, "step11 guard output allowed=${check.allowed} masked=${check.maskedText}")
                                }
                                else -> Log.d(TAG, "step11 guard unknown kind=$kind")
                            }
                        }
                        "checkpoint" -> Thread {
                            if (kind.ifBlank { "save" } == "save") {
                                CheckpointStore.save(
                                    context, 1L, 2,
                                    mapOf("tool" to "news", "text" to "khabar briefing", "kind" to "demo")
                                )
                                Log.d(TAG, "step11 checkpoint saved session=1 step=2")
                            } else {
                                CheckpointStore.resume(context, 1L) { checkpoint ->
                                    Log.d(TAG, "step11 checkpoint resumed step=${checkpoint?.step} summary=${CheckpointStore.resumeSummary(checkpoint)}")
                                }
                            }
                        }.start()
                        else -> Log.d(TAG, "step11 unknown action=$action")
                    }
                }
                "step12" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val kind = intent.getStringExtra("kind").orEmpty()
                    val text = intent.getStringExtra("text").orEmpty()
                    Log.d(TAG, "step12 hook: action=$action")
                    when (action) {
                        "open" -> {
                            Log.d(TAG, "step12 hook -> open Step12Activity")
                            val i = Intent(context, Step12Activity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(i)
                        }
                        // Engines ke kaam background thread par (DB
                        // calls main thread par nahi chalte —
                        // routine10 wala pattern).
                        "sequential" -> Thread {
                            WorkflowEngine.runSequential(
                                WorkflowEngine.builtinSequentialBriefing(context, true)
                            ) { result ->
                                Log.d(TAG, "step12 sequential done ok=${result.okCount}/${result.total}")
                            }
                        }.start()
                        "parallel" -> Thread {
                            WorkflowEngine.runParallel(
                                WorkflowEngine.builtinParallelBriefing(context, true)
                            ) { result ->
                                Log.d(TAG, "step12 parallel done ok=${result.okCount}/${result.total}")
                            }
                        }.start()
                        "loop" -> Thread {
                            WorkflowEngine.runLoop(
                                task = { attempt, done ->
                                    if (attempt < 3) {
                                        done(true, "pata nahi")
                                    } else {
                                        done(true, "Lahore Pakistan ka aik shehar hai.")
                                    }
                                },
                                validate = { reply -> reply.contains("Lahore") }
                            ) { result ->
                                Log.d(TAG, "step12 loop done tries=${result.tries} needsUser=${result.needsUser}")
                            }
                        }.start()
                        "persona" -> {
                            // SharedPreferences apply() main thread par
                            // theek hai, is liye Thread nahi chahiye.
                            val persona = when (kind.ifBlank { "rasmi" }) {
                                "dostana" -> PersonaManager.Persona.DOSTANA
                                "mukhtasar" -> PersonaManager.Persona.MUKHTASAR
                                else -> PersonaManager.Persona.RASMI
                            }
                            PersonaManager.setPersona(context, persona)
                            Log.d(TAG, "step12 persona current id=${PersonaManager.current(context).id}")
                        }
                        "research" -> Thread {
                            val query = text.ifBlank { "Lahore ke baare mein batao" }
                            ResearchAgentFull.research(context, query, true) { answer ->
                                Log.d(TAG, "step12 research done sources=${answer.citations.size} ok=${answer.ok}")
                            }
                        }.start()
                        "sync" -> Thread {
                            when (kind.ifBlank { "run" }) {
                                "allow" -> {
                                    ServerSync.setAllowed(context, true)
                                    Log.d(TAG, "step12 sync allowed on")
                                }
                                "deny" -> {
                                    ServerSync.setAllowed(context, false)
                                    Log.d(TAG, "step12 sync allowed off")
                                }
                                else -> {
                                    // Emulator test ke liye demo token:
                                    // fresh emulator par koi login token
                                    // nahi hota, is liye sync "sync no
                                    // token" par ruk jata hai aur HTTP
                                    // call kabhi nahi hoti. Ye sirf test
                                    // ka demo token hai, asal login ka
                                    // token nahi. Pehle se token ho to
                                    // usi ko rehne do, overwrite nahi.
                                    if (TokenStore.getToken(context).isBlank()) {
                                        TokenStore.saveToken(context, "demo-test-token")
                                        Log.d(TAG, "step12 sync demo token lagaya")
                                    }
                                    val demoRow = ServerSync.SyncRow(
                                        ServerSync.currentUserId(context),
                                        "setting", "demo", "test"
                                    )
                                    ServerSync.sync(context, listOf(demoRow), true) { result ->
                                        Log.d(TAG, "step12 sync run ok=${result.ok} msg=${result.message}")
                                    }
                                }
                            }
                        }.start()
                        else -> Log.d(TAG, "step12 unknown action=$action")
                    }
                }
                "step13" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val kind = intent.getStringExtra("kind").orEmpty()
                    val userId = ServerSync.currentUserId(context)
                    Log.d(TAG, "step13 hook: action=$action")
                    when (action) {
                        "open" -> {
                            Log.d(TAG, "step13 hook -> open Step13Activity")
                            val i = Intent(context, Step13Activity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(i)
                        }
                        // File, Keystore aur Room ka kaam background
                        // thread par (routine10 wala pattern: main
                        // thread par Room nahi chalta).
                        "earning" -> Thread {
                            val ok = EarningLog.addEntry(context, userId, 50000L, "test", "test entry")
                            val today = EarningLog.todayTotal(context, userId)
                            val week = EarningLog.weekTotal(context, userId)
                            Log.d(TAG, "step13 earning done ok=$ok today=$today week=$week")
                        }.start()
                        "privacy" -> Thread {
                            when (kind.ifBlank { "show" }) {
                                "export" -> {
                                    val file = PrivacyManager.downloadData(context, userId)
                                    Log.d(TAG, "step13 privacy export ok=${file != null} file=${file?.name}")
                                }
                                "delete" -> {
                                    val requested = PrivacyManager.requestDelete(context)
                                    Log.d(TAG, "step13 privacy delete requested=$requested graceLeft=${PrivacyManager.graceLeftHours(context)}h")
                                }
                                "cancel" -> {
                                    val cancelled = PrivacyManager.cancelDelete(context)
                                    Log.d(TAG, "step13 privacy delete cancelled=$cancelled")
                                }
                                else -> {
                                    val onDevice = PrivacyManager.onDeviceItems(context, userId)
                                    val onServer = PrivacyManager.serverItems(context)
                                    Log.d(TAG, "step13 privacy shown ondevice=${onDevice.size} server=${onServer.size}")
                                }
                            }
                        }.start()
                        "voice" -> Thread {
                            when (kind.ifBlank { "enroll" }) {
                                "check" -> {
                                    val sample = "Mera naam Junaid hai aur main Rahim Yar Khan mein rehta hun"
                                    val score = VoiceprintManager.verify(context, userId, sample)
                                    Log.d(TAG, "step13 voiceprint check score=$score match=${VoiceprintManager.isMatch(score)}")
                                }
                                else -> {
                                    val sentences = listOf(
                                        "Mera naam Junaid hai",
                                        "Main Rahim Yar Khan mein rehta hun",
                                        "Raees mera madadgar hai"
                                    )
                                    val ok = VoiceprintManager.enroll(context, userId, sentences)
                                    Log.d(TAG, "step13 voiceprint enrolled ok=$ok")
                                }
                            }
                        }.start()
                        "adapter" -> Thread {
                            when (kind.ifBlank { "load" }) {
                                "qvac" -> {
                                    val allowed = UserAdapterManager.qvacTestAllowed()
                                    Log.d(TAG, "step13 adapter qvac allowed=$allowed")
                                }
                                else -> {
                                    UserAdapterManager.adapterFile(context, userId).writeText("test-adapter")
                                    UserAdapterManager.recordAdapter(context, userId, 1024L)
                                    val ok = UserAdapterManager.load(context, userId, userId)
                                    Log.d(TAG, "step13 adapter load ok=$ok user=$userId")
                                }
                            }
                        }.start()
                        "packs" -> Thread {
                            val list = LanguagePacks.listText(context)
                            val lines = list.lines().size
                            Log.d(TAG, "step13 packs listed lines=$lines")
                        }.start()
                        "community" -> Thread {
                            when (kind.ifBlank { "show" }) {
                                "toggle" -> {
                                    val nowOn = !CommunityRoutines.isEnabled(context)
                                    CommunityRoutines.setEnabled(context, nowOn)
                                    Log.d(TAG, "step13 community enabled=$nowOn")
                                }
                                "apply" -> {
                                    val ok = CommunityRoutines.applyTemplate(context, "subah-kaam")
                                    Log.d(TAG, "step13 community apply ok=$ok")
                                }
                                else -> {
                                    val count = CommunityRoutines.templates().size
                                    Log.d(TAG, "step13 community shown enabled=${CommunityRoutines.isEnabled(context)} templates=$count")
                                }
                            }
                        }.start()
                        else -> Log.d(TAG, "step13 unknown action=$action")
                    }
                }
                "step14" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    Log.d(TAG, "step14 hook: action=$action")
                    when (action) {
                        "open" -> {
                            Log.d(TAG, "step14 hook -> open Step14Activity")
                            val i = Intent(context, Step14Activity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(i)
                        }
                        // FinalPolish ka kaam background thread par
                        // (BackupHelper mein Room hai, main thread
                        // par nahi chalta).
                        "voice" -> Thread {
                            FinalPolish.voiceCheck(context)
                        }.start()
                        "perf" -> Thread {
                            FinalPolish.performanceText(context)
                        }.start()
                        "stability" -> Thread {
                            FinalPolish.stabilityText(context)
                        }.start()
                        "backup" -> Thread {
                            FinalPolish.backupCheckText(context)
                        }.start()
                        "release" -> {
                            FinalPolish.releaseText()
                        }
                        else -> Log.d(TAG, "step14 unknown action=$action")
                    }
                }
                "vision" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val kind = intent.getStringExtra("kind").orEmpty()
                    val path = intent.getStringExtra("path").orEmpty()
                    Log.d(TAG, "vision hook: action=$action")
                    Log.d(TAG, "vision hook ack action=$action")
                    when (action) {
                        "open" -> {
                            // Step 5: test mode mein onboarding pehle
                            // hi done kar do, taake purane script steps
                            // (119-130) seedha Vision screen par jayen.
                            // Onboarding ka apna test step 132 mein hai
                            // (onboardreset + onboard).
                            VisionOnboarding.markDone(context)
                            Log.d(TAG, "vision hook -> open VisionActivity")
                            val i = Intent(context, VisionActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(i)
                        }
                        // Camera check main thread par hi hota hai
                        // (ProcessCameraProvider listener), baaki ML Kit
                        // aur file ka kaam background thread par.
                        "camera" -> {
                            val providerFuture = ProcessCameraProvider.getInstance(context)
                            providerFuture.addListener({
                                try {
                                    val provider = providerFuture.get()
                                    val hasBack = provider.hasCamera(
                                        CameraSelector.DEFAULT_BACK_CAMERA
                                    )
                                    val hasFront = provider.hasCamera(
                                        CameraSelector.DEFAULT_FRONT_CAMERA
                                    )
                                    Log.d(
                                        TAG,
                                        "vision camera available back=$hasBack front=$hasFront"
                                    )
                                } catch (e: Exception) {
                                    Log.d(TAG, "vision camera check failed reason=${e.message}")
                                }
                            }, ContextCompat.getMainExecutor(context))
                        }
                        "mode" -> {
                            val mode = VisionMode.fromName(kind.ifBlank { "dekho" })
                            VisionMode.current = mode
                            Log.d(TAG, "vision mode set mode=${mode.name}")
                        }
                        "photo" -> runAnalyseHook("photo") {
                            val source = kind.ifBlank { "gallery" }
                            if (path.isNotBlank()) {
                                VisionPhoto.analyseImageFile(path, source)
                            } else if (source == "downloaded") {
                                // savephoto ne test photo likhi hai:
                                // us file ko dobara parh kar real
                                // file-decode ka rasta verify karo.
                                val testFile = VisionPhoto.testPhotoFile(context)
                                if (testFile.exists()) {
                                    VisionPhoto.analyseImageFile(
                                        testFile.absolutePath, source
                                    )
                                } else {
                                    val bitmap = VisionPhoto.syntheticTestBitmap()
                                    VisionPhoto.analyseBitmap(bitmap, source)
                                }
                            } else {
                                // Emulator par asal gallery photo nahi
                                // hoti, is liye synthetic bitmap (log
                                // mein saaf hai).
                                val bitmap = VisionPhoto.syntheticTestBitmap()
                                VisionPhoto.analyseBitmap(bitmap, source)
                            }
                        }
                        "savephoto" -> runVisionHook {
                            val bitmap = VisionPhoto.syntheticTestBitmap()
                            val saved = VisionPhoto.saveTestPhoto(context, bitmap)
                            if (saved == null) {
                                Log.d(TAG, "vision test photo save failed")
                            }
                        }
                        "video" -> runAnalyseHook("video") {
                            if (path.isBlank()) {
                                // Koi file nahi di: frame pipeline ka
                                // saboot synthetic frame se.
                                Log.d(TAG, "vision video needs file")
                                val bitmap = VisionPhoto.syntheticTestBitmap()
                                val result = VisionPhoto.analyseBitmap(bitmap, "video-frame")
                                if (result.ran) {
                                    Log.d(
                                        TAG,
                                        "vision video frame ok objects=${result.objects.size} " +
                                            "faces=${result.faces} textLen=${result.text.length}"
                                    )
                                } else {
                                    Log.d(TAG, "vision video frame unavailable reason=${result.reason}")
                                }
                            } else {
                                VisionPhoto.analyseVideoFile(path)
                            }
                        }
                        "frame" -> runAnalyseHook("frame") {
                            val bitmap = VisionPhoto.syntheticTestBitmap()
                            val result = VisionPhoto.analyseBitmap(bitmap, "camera")
                            if (result.ran) {
                                Log.d(
                                    TAG,
                                    "vision frame ok objects=${result.objects.size} " +
                                        "faces=${result.faces} textLen=${result.text.length} " +
                                            "text=${result.text}"
                                )
                            } else {
                                Log.d(TAG, "vision frame unavailable reason=${result.reason}")
                            }
                        }
                        "warmup" -> runAnalyseHook("warmup") {
                            // Fix round 4: ML Kit models pehli dafa
                            // download hote hain, is liye pehli analyse
                            // ~200s le sakti hai. Warm-up aik dafa
                            // analyse kar ke models download karwata
                            // hai; baad wali calls tez hoti hain.
                            val start = System.currentTimeMillis()
                            val bitmap = VisionPhoto.syntheticTestBitmap()
                            val result = VisionPhoto.analyseBitmap(bitmap, "warmup")
                            val ms = System.currentTimeMillis() - start
                            Log.d(
                                TAG,
                                "vision warmup done ran=${result.ran} ms=$ms " +
                                    "objects=${result.objects.size} faces=${result.faces} " +
                                    "textLen=${result.text.length} reason=${result.reason}"
                            )
                        }
                        "rules" -> {
                            Log.d(TAG, "vision rules ok count=${VisionRules.RULES.size}")
                        }
                        "mic" -> {
                            Log.d(TAG, "vision mic tap acknowledged=true")
                            runAnalyseHook("mic") {
                                val bitmap = VisionPhoto.syntheticTestBitmap()
                                val result = VisionPhoto.analyseBitmap(bitmap, "camera")
                                if (!result.ran) {
                                    Log.d(TAG, "vision mic speak failed reason=${result.reason}")
                                    return@runAnalyseHook
                                }
                                val line = when (VisionMode.current) {
                                    VisionMode.PARHO -> VisionOcr.readText(result)
                                    VisionMode.PEHCHANO -> {
                                        if (result.faces > 0) {
                                            "Chehre: ${result.faces}"
                                        } else {
                                            VisionRules.NOT_UNDERSTOOD
                                        }
                                    }
                                    VisionMode.DEKHO -> VisionScene.describe(result)
                                }
                                if (line.isBlank()) {
                                    Log.d(TAG, "vision mic speak skipped notext")
                                    return@runAnalyseHook
                                }
                                VisionOcr.speakText(context, line) { ok, engine ->
                                    if (ok) {
                                        Log.d(TAG, "vision mic speak ok engine=$engine")
                                    } else {
                                        Log.d(TAG, "vision mic speak failed")
                                    }
                                }
                            }
                        }
                        "save" -> runVisionHook {
                            val frame = VisionPhoto.lastBitmap
                            if (frame == null) {
                                Log.d(TAG, "vision save no frame")
                            } else {
                                VisionPhoto.savePhotoOnRequest(context, frame)
                            }
                        }
                        "ocr" -> runAnalyseHook("ocr") {
                            val result = if (path.isNotBlank()) {
                                VisionPhoto.analyseImageFile(path, "ocr")
                            } else {
                                VisionPhoto.analyseBitmap(
                                    VisionPhoto.syntheticTestBitmap(), "ocr"
                                )
                            }
                            if (!result.ran) {
                                Log.d(TAG, "vision ocr unavailable reason=${result.reason}")
                                return@runAnalyseHook
                            }
                            val ocrText = VisionOcr.readText(result)
                            Log.d(
                                TAG,
                                "vision ocr ok textLen=${ocrText.length} text=${ocrText.take(60).replace("\n", " ")}"
                            )
                            if (ocrText.isBlank()) {
                                Log.d(TAG, "vision ocr speak skipped notext")
                                return@runAnalyseHook
                            }
                            VisionOcr.speakText(context, ocrText) { ok, engine ->
                                if (ok) {
                                    Log.d(TAG, "vision ocr speak ok engine=$engine")
                                } else {
                                    Log.d(TAG, "vision ocr speak failed")
                                }
                            }
                        }
                        "ocrsave" -> runAnalyseHook("ocrsave") {
                            val result = if (path.isNotBlank()) {
                                VisionPhoto.analyseImageFile(path, "ocrsave")
                            } else {
                                VisionPhoto.analyseBitmap(
                                    VisionPhoto.syntheticTestBitmap(), "ocrsave"
                                )
                            }
                            val ocrText = VisionOcr.readText(result)
                            if (ocrText.isBlank()) {
                                Log.d(TAG, "vision ocr save notext")
                                return@runAnalyseHook
                            }
                            val userId = ServerSync.currentUserId(context)
                            val saved = VisionOcr.saveText(context, userId, ocrText, "hook")
                            if (saved) {
                                Log.d(
                                    TAG,
                                    "vision ocr save ok path=${VisionOcr.historyFile(context, userId).absolutePath} count=${VisionOcr.historyCount(context, userId)}"
                                )
                            } else {
                                Log.d(TAG, "vision ocr save failed")
                            }
                        }
                        "ocrhistory" -> runVisionHook {
                            val userId = ServerSync.currentUserId(context)
                            val entries = VisionOcr.history(context, userId)
                            val latest = entries.firstOrNull()?.text?.take(40).orEmpty()
                            Log.d(
                                TAG,
                                "vision ocr history count=${entries.size} latest=$latest"
                            )
                        }
                        "scene" -> runAnalyseHook("scene") {
                            val result = if (path.isNotBlank()) {
                                VisionPhoto.analyseImageFile(path, "scene")
                            } else {
                                VisionPhoto.analyseBitmap(
                                    VisionPhoto.syntheticTestBitmap(), "scene"
                                )
                            }
                            if (!result.ran) {
                                Log.d(TAG, "vision scene unavailable reason=${result.reason}")
                                return@runAnalyseHook
                            }
                            val line = VisionScene.describe(result)
                            if (line == VisionRules.NOT_UNDERSTOOD) {
                                Log.d(TAG, "vision scene notunderstood")
                            } else {
                                Log.d(
                                    TAG,
                                    "vision scene ok line=${line.replace("\n", " | ")}"
                                )
                            }
                        }
                        "pointask" -> runAnalyseHook("pointask") {
                            val px = intent.getIntExtra("x", -1)
                            val py = intent.getIntExtra("y", -1)
                            val question = intent.getStringExtra("question").orEmpty()
                            val result = if (path.isNotBlank()) {
                                VisionPhoto.analyseImageFile(path, "pointask")
                            } else {
                                VisionPhoto.analyseBitmap(
                                    VisionPhoto.syntheticTestBitmap(), "pointask"
                                )
                            }
                            if (!result.ran) {
                                Log.d(TAG, "vision pointask unavailable reason=${result.reason}")
                                return@runAnalyseHook
                            }
                            VisionPointAsk.ask(result, px, py, question)
                        }
                        // Vision Step 3: face trusted circle + emotion.
                        // Enroll/verify synthetic vectors se hote hain
                        // (emulator par real face nahi hota, log mein
                        // saaf hai). Room/DB ka kaam background
                        // thread par hi (main thread par mana hai).
                        "faceenroll" -> runVisionHook {
                            val faceName = intent.getStringExtra("name")
                                .orEmpty().ifBlank { "Ammi" }
                            VisionFace.ensureTrustedContact(
                                context, faceName, TrustedCircle.LEVEL_FAMILY
                            )
                            val frames = listOf(
                                VisionFace.syntheticVector("base"),
                                VisionFace.syntheticVector("near"),
                                VisionFace.syntheticVector("near2")
                            )
                            VisionFace.enroll(context, faceName, frames)
                        }
                        "faceverify" -> runVisionHook {
                            val kind = intent.getStringExtra("kind")
                                .orEmpty().ifBlank { "match" }
                            val vector = VisionFace.syntheticVector(
                                if (kind == "stranger") "stranger" else "near"
                            )
                            VisionFace.verify(context, vector)
                        }
                        "faceemotion" -> runVisionHook {
                            val smileRaw = intent.getFloatExtra("smile", -1f)
                            val eyesRaw = intent.getFloatExtra("eyes", -1f)
                            val smile = if (smileRaw < 0f) null else smileRaw
                            val eyes = if (eyesRaw < 0f) null else eyesRaw
                            VisionFace.emotionLine(context, smile, eyes, eyes)
                        }
                        "emotion" -> {
                            val on = intent.getBooleanExtra("on", false)
                            VisionFace.setEmotionAllowed(context, on)
                        }
                        "facerecognize" -> runVisionHook {
                            val bitmap = VisionPhoto.syntheticTestBitmap()
                            VisionFace.recognize(context, bitmap)
                        }
                        "facedelete" -> runVisionHook {
                            val faceName = intent.getStringExtra("name")
                                .orEmpty().ifBlank { "Ammi" }
                            VisionFace.delete(context, faceName)
                        }
                        "facelist" -> runVisionHook {
                            val names = VisionFace.enrolledNames(context)
                            Log.d(
                                TAG,
                                "face list count=${names.size} names=${names.joinToString(",")}"
                            )
                        }
                        // Vision Step 4: online vision + Vision Memory.
                        // Online ask server ke zariye (Gemini Vision),
                        // sirf ijazat se; memory Room mein, sirf phone
                        // par. Room/DB ka kaam background thread par
                        // hi (main thread par mana hai).
                        "online" -> {
                            if (intent.hasExtra("on")) {
                                VisionOnline.setOnlineAllowed(
                                    context, intent.getBooleanExtra("on", false)
                                )
                            } else {
                                Log.d(
                                    TAG,
                                    "vision online allowed=${VisionOnline.isOnlineAllowed(context)}"
                                )
                            }
                        }
                        "onlineask" -> runAnalyseHook("onlineask") {
                            // Ijazat pehle check karo: band ho to
                            // analysis ka waqt zaya nahi karte, foran
                            // mana kar do (askOnline mein bhi wahi
                            // check hai, Activity wale raste ke liye).
                            if (!VisionOnline.isOnlineAllowed(context)) {
                                Log.d(TAG, "vision online not allowed")
                                return@runAnalyseHook
                            }
                            // Emulator test ke liye demo token (Step 12
                            // fix round 4 wala pattern): fresh emulator
                            // par koi login token nahi hota, is liye
                            // online ask "vision online no token" par
                            // ruk jata hai aur HTTP call kabhi nahi
                            // hoti. Pehle se token ho to overwrite nahi.
                            if (TokenStore.getToken(context).isBlank()) {
                                TokenStore.saveToken(context, "demo-test-token")
                                Log.d(TAG, "vision online demo token lagaya")
                            }
                            val question = intent.getStringExtra("question").orEmpty()
                            val analysed = if (path.isNotBlank()) {
                                VisionPhoto.analyseImageFile(path, "onlineask")
                            } else {
                                VisionPhoto.analyseBitmap(
                                    VisionPhoto.syntheticTestBitmap(), "onlineask"
                                )
                            }
                            val offlineLine = if (analysed.ran) {
                                VisionScene.describe(analysed)
                            } else {
                                ""
                            }
                            VisionOnline.askOnline(
                                context, VisionPhoto.lastBitmap, question,
                                offlineLine, true
                            ) { onlineResult ->
                                Log.d(
                                    TAG,
                                    "vision onlineask done ok=${onlineResult.ok} " +
                                        "reason=${onlineResult.reason}"
                                )
                            }
                        }
                        "memorysave" -> runAnalyseHook("memorysave") {
                            val userId = ServerSync.currentUserId(context)
                            val analysed = if (path.isNotBlank()) {
                                VisionPhoto.analyseImageFile(path, "memorysave")
                            } else {
                                VisionPhoto.analyseBitmap(
                                    VisionPhoto.syntheticTestBitmap(), "memorysave"
                                )
                            }
                            val line = if (analysed.ran) {
                                VisionScene.describe(analysed)
                            } else {
                                VisionRules.NOT_UNDERSTOOD
                            }
                            val savedId = VisionMemory.save(
                                context, userId, analysed, line, null
                            )
                            Log.d(TAG, "vision memorysave done id=$savedId")
                        }
                        "memoryrecall" -> runVisionHook {
                            val userId = ServerSync.currentUserId(context)
                            val whenDay = intent.getStringExtra("when")
                                .orEmpty().ifBlank { "today" }
                            val now = System.currentTimeMillis()
                            val range = if (whenDay == "yesterday") {
                                VisionMemory.yesterdayRange(now)
                            } else {
                                Pair(VisionMemory.dayStartMs(now), now + 1000L)
                            }
                            val found = VisionMemory.recallDay(
                                context, userId, range.first, range.second
                            )
                            val label = if (whenDay == "yesterday") "Kal" else "Aaj"
                            val line = VisionMemory.formatRecall(found, label)
                            Log.d(TAG, "vision memoryrecall when=$whenDay line=$line")
                        }
                        "memorylist" -> runVisionHook {
                            val userId = ServerSync.currentUserId(context)
                            val total = VisionMemory.count(context, userId)
                            val latest = VisionMemory.recent(context, userId, 3)
                            Log.d(
                                TAG,
                                "vision memorylist count=$total " +
                                    "latest=${latest.firstOrNull()?.sceneLine.orEmpty()}"
                            )
                        }
                        // Vision Step 5: polish + floating eye +
                        // onboarding + overlay + GUI audit.
                        "eye" -> {
                            // Floating eye button dikhao (overlay
                            // permission script pehle allow karta hai,
                            // Step 6 floating wala pattern). Test mode
                            // mein onboarding pehle hi done kar do
                            // (eye tap seedha Vision screen khole).
                            VisionOnboarding.markDone(context)
                            val ok = FloatingAssistantService.start(context)
                            Log.d(TAG, "vision eye start ok=$ok")
                        }
                        "eyeclose" -> {
                            FloatingAssistantService.stop(context)
                            Log.d(TAG, "vision eye closed")
                        }
                        "onboard" -> {
                            val i = Intent(
                                context, VisionOnboardingActivity::class.java
                            ).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(i)
                            Log.d(TAG, "vision onboarding shown step=1")
                        }
                        "onboardreset" -> {
                            VisionOnboarding.resetForTest(context)
                            Log.d(TAG, "vision onboarding reset")
                        }
                        "onboarddone" -> {
                            VisionOnboarding.markDone(context)
                            Log.d(TAG, "vision onboarding done")
                        }
                        "overlay" -> {
                            // VisionActivity ke aakhri frame ki overlay
                            // haalat parho (live camera se).
                            Log.d(
                                TAG,
                                "vision overlay boxes=${VisionActivity.lastOverlayBoxes} " +
                                    "w=${VisionActivity.lastOverlayW} " +
                                    "h=${VisionActivity.lastOverlayH}"
                            )
                        }
                        "overlaytest" -> runAnalyseHook("overlaytest") {
                            // Synthetic bitmap par detection + box
                            // scaling ka rasta verify karo (deterministic;
                            // live camera ki roshni par munhasir nahi).
                            val bitmap = VisionPhoto.syntheticTestBitmap()
                            val result = VisionPhoto.analyseBitmap(bitmap, "overlay-test")
                            val scaled = if (result.objects.isNotEmpty()) {
                                val first = result.objects.first()
                                VisionPolish.scaleBox(
                                    first.left, first.top, first.right, first.bottom,
                                    bitmap.width, bitmap.height, 1080, 1920
                                )
                            } else {
                                null
                            }
                            Log.d(
                                TAG,
                                "vision overlay test boxes=${result.objects.size} " +
                                    "faces=${result.faces} ran=${result.ran} " +
                                    "scaled=${scaled?.toString().orEmpty()}"
                            )
                        }
                        "gui" -> {
                            // Locked GUI rule audit (merged plan item
                            // 127): 8 words, defaults VisionActivity
                            // ki asal values hain.
                            val checks = VisionPolish.auditVisionScreen()
                            Log.d(TAG, VisionPolish.auditSummary(checks))
                        }
                        else -> Log.d(TAG, "vision unknown action=$action")
                    }
                }
                "routine10" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val trigger = intent.getStringExtra("trigger").orEmpty()
                    val actionText = intent.getStringExtra("actionText").orEmpty()
                    val id = intent.getLongExtra("id", -1L)
                    Log.d(TAG, "routine10 hook: action=$action")
                    // Room main thread par nahi chalta, is liye
                    // background thread (Step 4 wale "routine" branch
                    // wala pattern). Seed/run/approve seedha main
                    // thread par DAO chalaate the, is liye
                    // IllegalStateException aata tha aur marker kabhi
                    // log nahi hota tha (run #156, items 71-73).
                    Thread {
                    when (action) {
                        "seed" -> {
                            if (trigger.isBlank() || actionText.isBlank()) {
                                Log.d(TAG, "routine10 seed needs trigger + actionText")
                            } else {
                                val rid = RaeesDatabase.get(context).routineDao().insert(
                                    RoutineEntity(
                                        trigger = trigger,
                                        action = actionText,
                                        confidence = 0.9f,
                                        timesSeen = 3,
                                        lastRun = 0L,
                                        enabled = true,
                                        source = "test"
                                    )
                                )
                                Log.d(TAG, "routine10 seed id=$rid trigger=$trigger action=$actionText")
                            }
                        }
                        "run" -> {
                            val routine = if (id > 0) {
                                RaeesDatabase.get(context).routineDao().enabled()
                                    .firstOrNull { it.id == id }
                            } else {
                                RaeesDatabase.get(context).routineDao().enabled()
                                    .filter { it.source == "test" }
                                    .maxByOrNull { it.id }
                            }
                            if (routine == null) {
                                Log.d(TAG, "routine10 run: koi test routine nahi mili")
                            } else {
                                val result = RoutineLevel3.runRoutine(context, routine)
                                Log.d(TAG, "routine10 run result=$result")
                            }
                        }
                        "approve" -> {
                            val targetId = if (id > 0) id else
                                RoutineLevel3.pending(context).firstOrNull()?.id ?: -1L
                            if (targetId <= 0) {
                                Log.d(TAG, "routine10 approve: koi pending nahi hai")
                            } else {
                                val ok = RoutineLevel3.approve(context, targetId)
                                Log.d(TAG, "routine10 approve id=$targetId ok=$ok")
                            }
                        }
                        "reject" -> {
                            val targetId = if (id > 0) id else
                                RoutineLevel3.pending(context).firstOrNull()?.id ?: -1L
                            if (targetId <= 0) {
                                Log.d(TAG, "routine10 reject: koi pending nahi hai")
                            } else {
                                val ok = RoutineLevel3.reject(context, targetId)
                                Log.d(TAG, "routine10 reject id=$targetId ok=$ok")
                            }
                        }
                        "weekly" -> {
                            val text = RoutineLevel3.weeklySummary(context)
                            Log.d(TAG, "routine10 weekly summary: $text")
                        }
                        else -> Log.d(TAG, "routine10 unknown action=$action")
                    }
                    }.start()
                }
                "macro" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val name = intent.getStringExtra("name").orEmpty()
                    val kind = intent.getStringExtra("kind").orEmpty()
                    val target = intent.getStringExtra("target").orEmpty()
                    val text = intent.getStringExtra("text").orEmpty()
                    val id = intent.getLongExtra("id", -1L)
                    Log.d(TAG, "macro hook: action=$action")
                    // Room main thread par nahi chalta, is liye
                    // background thread (routine10 wala pattern).
                    Thread {
                    when (action) {
                        "start" -> {
                            val mid = MacroRecorder.startRecording(context, name.ifBlank { "Test macro" })
                            Log.d(TAG, "macro hook start id=$mid")
                        }
                        "step" -> {
                            if (kind.isBlank() || target.isBlank()) {
                                Log.d(TAG, "macro step needs kind + target")
                            } else {
                                val ok = MacroRecorder.addStep(context, kind, target, text)
                                Log.d(TAG, "macro hook step ok=$ok kind=$kind target=$target")
                            }
                        }
                        "stop" -> {
                            val mid = MacroRecorder.stopRecording(context)
                            Log.d(TAG, "macro hook stop id=$mid")
                        }
                        "run" -> {
                            val targetId = if (id > 0) id else
                                MacroRecorder.list(context).firstOrNull()?.id ?: -1L
                            if (targetId <= 0) {
                                Log.d(TAG, "macro run: koi macro nahi hai")
                            } else {
                                val result = MacroRecorder.run(context, targetId)
                                Log.d(TAG, "macro hook run result=$result")
                            }
                        }
                        "list" -> {
                            val list = MacroRecorder.list(context)
                            Log.d(TAG, "macro hook list size=${list.size}")
                        }
                        else -> Log.d(TAG, "macro unknown action=$action")
                    }
                    }.start()
                }
                "smarthome" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    val entity = intent.getStringExtra("entity").orEmpty()
                    Log.d(TAG, "smarthome hook: action=$action")
                    when (action) {
                        "status" -> {
                            val text = SmartHomeClient.statusText(context)
                            Log.d(TAG, "smarthome hook status: $text")
                        }
                        "testmode" -> {
                            SmartHomeClient.setTestMode(
                                true,
                                listOf(
                                    SmartHomeClient.Device("light.test_bulb", "Test Bulb", "off"),
                                    SmartHomeClient.Device("switch.test_plug", "Test Plug", "off")
                                )
                            )
                            Log.d(TAG, "smarthome hook testmode on")
                        }
                        "list" -> {
                            SmartHomeClient.listDevices(context) { result ->
                                val list = result.getOrNull().orEmpty()
                                Log.d(TAG, "smarthome hook list size=${list.size}")
                            }
                        }
                        "on" -> {
                            if (entity.isBlank()) {
                                Log.d(TAG, "smarthome on needs entity")
                            } else {
                                SmartHomeClient.turnOn(context, entity) { result ->
                                    Log.d(TAG, "smarthome hook on $entity ok=${result.getOrNull()}")
                                }
                            }
                        }
                        "off" -> {
                            if (entity.isBlank()) {
                                Log.d(TAG, "smarthome off needs entity")
                            } else {
                                SmartHomeClient.turnOff(context, entity) { result ->
                                    Log.d(TAG, "smarthome hook off $entity ok=${result.getOrNull()}")
                                }
                            }
                        }
                        else -> Log.d(TAG, "smarthome unknown action=$action")
                    }
                }
                "briefing10" -> {
                    val action = intent.getStringExtra("action").orEmpty()
                    Log.d(TAG, "briefing10 hook: action=$action")
                    when (action) {
                        "morning" -> {
                            BriefingPolish.build(context, true, false) { text ->
                                Log.d(TAG, "briefing10 morning done len=${text.length}")
                            }
                        }
                        "evening" -> {
                            BriefingPolish.build(context, true, true) { text ->
                                Log.d(TAG, "briefing10 evening done len=${text.length}")
                            }
                        }
                        "cache" -> {
                            BriefingPolish.seedCacheForTest(
                                context,
                                "Kal ki test briefing",
                                System.currentTimeMillis() - 24L * 60 * 60 * 1000
                            )
                            val label = BriefingPolish.cacheLabel(context)
                            Log.d(TAG, "briefing10 cache label: $label")
                        }
                        "peruser" -> {
                            val ok = PerUserMemory.testTwoUsers(context)
                            Log.d(TAG, "briefing10 peruser ok=$ok")
                        }
                        else -> Log.d(TAG, "briefing10 unknown action=$action")
                    }
                }
                "missed" -> {
                    val number = intent.getStringExtra("number").orEmpty()
                    val name = intent.getStringExtra("name").orEmpty()
                    Log.d(TAG, "missed hook: number=$number name=$name")
                    if (number.isBlank()) {
                        Log.d(TAG, "missed needs number")
                    } else {
                        // Pehle CallDetector se ringing + idle chalao
                        // (missed call record banta hai, listener bhi
                        // chalta hai agar MainActivity ne lagaya ho),
                        // phir handler seedha bhi chalao (dedupe hai,
                        // do dafa action nahi hoga).
                        CallDetector.get(context).simulate("ringing", number, name)
                        CallDetector.get(context).simulate("idle", number, name)
                        MissedCallHandler.onMissedCall(context, number, name)
                        val i = Intent(context, MissedCallsActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(i)
                        Log.d(TAG, "missed done, MissedCallsActivity kholi")
                    }
                }
                else -> Log.d(TAG, "unknown cmd=$cmd, ignoring")
            }
        } catch (e: Exception) {
            Log.e(TAG, "test hook failed: ${e.message}")
        }
    }

    private fun openMain(context: Context) {
        val i = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        context.startActivity(i)
    }

    private fun openMainWithText(context: Context, text: String) {
        val i = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("raees_voice_text", text)
        }
        context.startActivity(i)
    }

    private fun openMainWithExtra(context: Context, key: String, value: Boolean) {
        val i = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(key, value)
        }
        context.startActivity(i)
    }
}
