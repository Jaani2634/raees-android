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
 *   cmd=habit, type=..., key=..., count=N -> habit event N dafa
 *                                 record karo (routine test ke liye).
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
                    if (type.isBlank() || key.isBlank()) {
                        Log.d(TAG, "habit cmd with empty type/key, ignoring")
                        return
                    }
                    repeat(count) { HabitEngine.recordEvent(context, type, key) }
                    Log.d(TAG, "habit recorded: type=$type key=$key count=$count")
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
