package com.raees.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * v0.1.8 Step 7: sandbox test hook — emulator mein mic nahi hota, is
 * liye test script is broadcast se voice path chalata hai.
 *
 * Action: com.raees.assistant.TEST
 * Extras:
 *   cmd=text, text="..."        -> MainActivity ko voice text (mic ya
 *                                 type box wala rasta hi chalta hai).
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
 *   cmd=callagent, action=start|stop|takeover|text, name=...,
 *     number=..., text=... -> CallAgent prototype chalao ya caller
 *                                 ki line simulate karo (item 52).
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
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (!BuildConfig.DEBUG) {
            Log.d(TAG, "release build, ignoring test hook")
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
                        else -> Log.d(TAG, "callagent unknown action=$action")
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
}
