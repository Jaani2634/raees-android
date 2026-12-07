package com.raees.assistant

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Step 8 (v0.1.9, plan Section 2 G.24, test 60-63): WhatsApp
 * auto-reply (text, Notification Listener + RemoteInput).
 *
 * Faisla (hamesha isi tartib mein):
 * 1. Switch band ho to kuch auto nahi jata, sirf draft banta hai.
 * 2. Sensitive lafz (paisa, wada, payment) ho to auto send ruk
 *    jata hai, draft Level 1 par aa jata hai, user khud faisla kare.
 * 3. Allowlist (trusted circle) mein ho to auto send hota hai.
 * 4. Ajnabi ho to sirf draft banta hai, auto send kabhi nahi.
 *
 * Switch default OFF hai (plan ke mutabiq). Har faisla wa_reply_logs
 * mein save hota hai (DB version 8), taake WhatsApp screen par dikhe.
 *
 * Asal send: DraftStore ka approve rasta (RemoteInput + original
 * notification ka reply action). Emulator mein asal WhatsApp
 * notification nahi aata, is liye test hook se simulate hota hai:
 * withTarget=true par aik test PendingIntent banta hai jo wapas
 * TestHookReceiver ko broadcast karta hai (WA-SENT-OK), taake
 * RemoteInput send ka rasta emulator mein bhi end-to-end prove ho.
 * Baileys ya kisi third-party WhatsApp API ka istemal nahi hai —
 * sirf Android Notification Listener + RemoteInput (self-first).
 */
object WhatsAppReplyService {

    private const val TAG = "RaeesWhatsApp"
    private const val PREFS = "raees_whatsapp"

    /** Sirf in apps ke WhatsApp message par auto-reply ka faisla ho. */
    val WHATSAPP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")

    /** Faisla: kind = auto_send, draft_only, switch_off, blocked_sensitive. */
    data class Decision(val kind: String, val reason: String)

    /** Bara on/off switch — default OFF (plan ke mutabiq). */
    fun isEnabled(context: Context): Boolean {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean("auto_reply_on", false)
        } catch (e: Exception) {
            false
        }
    }

    fun setEnabled(context: Context, on: Boolean) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("auto_reply_on", on).apply()
            Log.d(TAG, "WA-SWITCH: ${if (on) "on" else "off"}")
        } catch (e: Exception) {
            Log.d(TAG, "WA-SWITCH failed: ${e.message}")
        }
    }

    /**
     * Faisla karo. Sirf background thread se call karo (trusted
     * circle Room parhta hai, main thread par mana hai).
     */
    fun decide(
        context: Context,
        senderName: String,
        senderNumber: String,
        text: String
    ): Decision {
        if (!isEnabled(context)) {
            return Decision("switch_off", "Switch band hai")
        }
        if (TrustedCircle.containsSensitive(text)) {
            return Decision(
                "blocked_sensitive",
                "Sensitive lafz hai, Level 1 par ruk gaya"
            )
        }
        val level = TrustedCircle.levelFor(context, senderName, senderNumber)
            ?: return Decision("draft_only", "Allowlist mein nahi hai")
        return Decision("auto_send", "Level $level allowlist")
    }

    /**
     * WhatsApp notification aayi: faisla karo, draft banao, allowlist
     * par auto send karo, warna sirf draft. Har faisla log hota hai.
     * Background thread par chalta hai (Room + draft generation).
     */
    fun onWhatsAppMessage(
        context: Context,
        item: NotificationStore.Item,
        replyTarget: DraftStore.ReplyTarget?
    ) {
        Thread {
            try {
                val decision = decide(context, item.title, "", item.text)
                Log.d(TAG, "WA-DECISION: ${decision.kind} sender=${item.title}")
                DraftStore.captureIncomingWithDecision(
                    context,
                    item,
                    replyTarget,
                    decision.kind == "auto_send"
                ) { kind, draftId, replyText ->
                    // Step 8 fix round 1: log mein faisla save karo,
                    // send ka natija nahi. Callback kind sirf
                    // auto_send / auto_failed / draft_only deta hai,
                    // is liye sensitive par draft_only save hota tha
                    // aur screen par "Sirf draft" dikhta tha.
                    // auto_failed alag rakho, taake fail hua send
                    // "Bhej diya" na ban jaye.
                    val savedDecision =
                        if (kind == "auto_failed") "auto_failed" else decision.kind
                    Thread {
                        try {
                            RaeesDatabase.get(context).waReplyLogDao().insert(
                                WhatsAppReplyLogEntity(
                                    senderName = item.title,
                                    senderNumber = "",
                                    incomingText = item.text,
                                    replyText = replyText,
                                    decision = savedDecision,
                                    time = System.currentTimeMillis()
                                )
                            )
                        } catch (e: Exception) {
                            Log.d(TAG, "WA-LOG failed: ${e.message}")
                        }
                    }.start()
                    Log.d(TAG, "WA-LOG: $savedDecision draft=$draftId sender=${item.title}")
                    if (kind == "auto_send") {
                        Log.d(TAG, "WA-AUTO-OK draft=$draftId sender=${item.title}")
                    } else {
                        Log.d(TAG, "WA-DRAFT-OK draft=$draftId decision=$savedDecision")
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "WA-MESSAGE failed: ${e.message}")
            }
        }.start()
    }

    /**
     * Test hook (sirf debug build): WhatsApp message simulate karo.
     * withTarget=true par test RemoteInput target banta hai, jis se
     * auto send ka rasta emulator mein bhi end-to-end chalta hai.
     */
    fun simulateMessage(
        context: Context,
        senderName: String,
        senderNumber: String,
        text: String,
        withTarget: Boolean
    ) {
        val item = NotificationStore.Item(
            packageName = "com.whatsapp",
            title = senderName,
            text = text,
            time = System.currentTimeMillis()
        )
        val target = if (withTarget) buildTestTarget(context) else null
        // Number bhi faisle mein chahiye, is liye seedha decide wala
        // rasta yahan chalao (onWhatsAppMessage mein number nahi hota,
        // notification mein sirf naam hota hai).
        Thread {
            try {
                val decision = decide(context, senderName, senderNumber, text)
                Log.d(TAG, "WA-DECISION: ${decision.kind} sender=$senderName")
                DraftStore.captureIncomingWithDecision(
                    context,
                    item,
                    target,
                    decision.kind == "auto_send"
                ) { kind, draftId, replyText ->
                    // Step 8 fix round 1: log mein faisla save karo,
                    // send ka natija nahi (onWhatsAppMessage jesa hi).
                    val savedDecision =
                        if (kind == "auto_failed") "auto_failed" else decision.kind
                    Thread {
                        try {
                            RaeesDatabase.get(context).waReplyLogDao().insert(
                                WhatsAppReplyLogEntity(
                                    senderName = senderName,
                                    senderNumber = senderNumber,
                                    incomingText = text,
                                    replyText = replyText,
                                    decision = savedDecision,
                                    time = System.currentTimeMillis()
                                )
                            )
                        } catch (e: Exception) {
                            Log.d(TAG, "WA-LOG failed: ${e.message}")
                        }
                    }.start()
                    Log.d(TAG, "WA-LOG: $savedDecision draft=$draftId sender=$senderName")
                    if (kind == "auto_send") {
                        Log.d(TAG, "WA-AUTO-OK draft=$draftId sender=$senderName")
                    } else {
                        Log.d(TAG, "WA-DRAFT-OK draft=$draftId decision=$savedDecision")
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "WA-SIMULATE failed: ${e.message}")
            }
        }.start()
    }

    /** Test RemoteInput target: reply wapas hamari app ko broadcast kare. */
    private fun buildTestTarget(context: Context): DraftStore.ReplyTarget {
        val intent = Intent("com.raees.assistant.WA_TEST_SENT")
            .setPackage(context.packageName)
        val pi = PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        val input = RemoteInput.Builder("wa_reply").setLabel("Reply").build()
        return DraftStore.ReplyTarget(pi, input)
    }

    /** Haal ke reply logs (background thread se hi call karo). */
    fun recentLogs(context: Context, onResult: (List<WhatsAppReplyLogEntity>) -> Unit) {
        Thread {
            val list = try {
                RaeesDatabase.get(context).waReplyLogDao().recent(20)
            } catch (e: Exception) {
                emptyList()
            }
            onResult(list)
        }.start()
    }
}
