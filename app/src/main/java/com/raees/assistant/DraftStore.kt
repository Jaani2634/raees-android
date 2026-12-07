package com.raees.assistant

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle

/**
 * Step 6 (v0.1.8): notification drafts (confirm-first).
 *
 * - RaeesNotificationListener se aane wale text message ka draft banta
 *   hai: pehle incoming message save hota hai, phir OfflineBrain se
 *   reply draft banta hai. Draft sirf tayyar hota hai — send sirf
 *   user ke Approve ke baad, RemoteInput se, original notification
 *   ke reply action par.
 * - Voice note par sirf "Voice message" label aata hai, us ka draft
 *   nahi banta (audio listener se nahi milta).
 * - OTP/password wala message kabhi draft nahi banta: Guardrails
 *   .containsSecret check har capture par hai, aur OTP kabhi DB ya
 *   learning data mein nahi jata.
 * - DraftEntity.text = bhejne wala reply draft hai; incomingText =
 *   aane wala asal message hai (Step 6 mein naya column, migration
 *   5 se 6). status: pending, approved, rejected, sent.
 * - ReplyTarget (PendingIntent + RemoteInput) sirf memory mein
 *   rehta hai, DB mein nahi — notification dismiss ho jaye to
 *   approve fail hoga aur draft pending hi rahega, user dobara
 *   koshish kar sakta hai ya reject kar sakta hai.
 * - DB kaam hamesha background thread par hota hai (Room main thread
 *   par crash karta hai); result callback se milta hai.
 */
object DraftStore {

    /** RemoteInput se bhejne ke liye zaroori cheezein (memory only). */
    data class ReplyTarget(
        val pendingIntent: PendingIntent,
        val remoteInput: RemoteInput
    )

    private val targets = HashMap<Long, ReplyTarget>()

    /** Sirf in apps ke text message ka draft bane (WhatsApp, Telegram). */
    private val MESSAGING_PACKAGES = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.thunderdog.challegram",
        "com.facebook.orca"
    )

    /** Voice note ka label — is par draft nahi banta, sirf label hai. */
    fun isVoiceNoteLabel(text: String): Boolean {
        val t = text.trim()
        if (t.isBlank()) return true
        val lower = t.lowercase()
        return lower.startsWith("voice message") || lower.startsWith("voice note") ||
            lower.startsWith("🎙") || lower.startsWith("audio message")
    }

    /** Drafts wali baat hai ya nahi ("drafts dikhao"). */
    fun isDraftRequest(lower: String): Boolean {
        val t = TodoStore.normalizeDigits(lower).lowercase().trim()
        return t.contains("draft dikhao") || t.contains("drafts dikhao") ||
            t.contains("pending draft") || t.contains("draft list") ||
            t == "draft" || t == "drafts"
    }

    /**
     * Incoming notification se draft banao. Messaging app na ho, apni
     * notification ho, voice note label ho ya secret (OTP/password)
     * ho to kuch nahi hota. Reply draft OfflineBrain se banta hai;
     * brain fail ho to chhota sa fallback jawab likha jata hai.
     * Sirf draft banta hai, send nahi hota (confirm-first).
     */
    fun captureIncoming(
        context: Context,
        item: NotificationStore.Item,
        replyTarget: ReplyTarget?
    ) {
        captureIncomingWithDecision(context, item, replyTarget, false) { _, _, _ -> }
    }

    /**
     * Step 8 (v0.1.9): captureIncoming jesa hi, lekin autoSend=true
     * ho to reply banne ke baad fori bhej bhi deta hai (WhatsApp
     * allowlist ka rasta). onDecision mein (kind, draftId, replyText)
     * milta hai: kind "auto_send" (bhej diya), "auto_failed" (target
     * na mila ya send fail hua, draft pending rehta hai) ya
     * "draft_only" (sirf draft bana). Ajnabi ya sensitive message
     * par caller ko autoSend=false dena chahiye, ye function khud
     * faisla nahi karta.
     */
    fun captureIncomingWithDecision(
        context: Context,
        item: NotificationStore.Item,
        replyTarget: ReplyTarget?,
        autoSend: Boolean,
        onDecision: (String, Long, String) -> Unit
    ) {
        if (item.packageName !in MESSAGING_PACKAGES) return
        if (item.packageName == context.packageName) return
        if (isVoiceNoteLabel(item.text)) return
        if (Guardrails.containsSecret(item.text)) return
        Thread {
            try {
                val now = System.currentTimeMillis()
                val id = RaeesDatabase.get(context).draftDao().insert(
                    DraftEntity(
                        sender = item.title.ifBlank { item.packageName },
                        appPackage = item.packageName,
                        text = "",
                        incomingText = item.text,
                        time = item.time,
                        status = "pending"
                    )
                )
                if (id <= 0) return@Thread
                if (replyTarget != null) {
                    synchronized(targets) { targets[id] = replyTarget }
                }
                // Reply draft brain se banao (background thread, callback).
                OfflineBrain.generateReply(context, item.text, emptyList()) { reply ->
                    Thread {
                        try {
                            val draft = RaeesDatabase.get(context).draftDao().byId(id)
                                ?: return@Thread
                            if (draft.status != "pending") return@Thread
                            val text = reply.text.trim().ifBlank {
                                "Theek hai, samajh gaya."
                            }
                            RaeesDatabase.get(context).draftDao()
                                .update(draft.copy(text = text))
                            if (autoSend) {
                                approveAndSend(context, id) { ok, _ ->
                                    onDecision(if (ok) "auto_send" else "auto_failed", id, text)
                                }
                            } else {
                                onDecision("draft_only", id, text)
                            }
                        } catch (e: Exception) {
                        }
                    }.start()
                }
            } catch (e: Exception) {
            }
        }.start()
    }

    /** Pending drafts (naye pehle). */
    fun pending(context: Context, onResult: (List<DraftEntity>) -> Unit) {
        Thread {
            val list = try {
                RaeesDatabase.get(context).draftDao().pending()
            } catch (e: Exception) {
                emptyList()
            }
            onResult(list)
        }.start()
    }

    /**
     * Approve: draft ka text RemoteInput se bhejo. Sirf approved draft
     * hi jata hai; notification chali gayi ho (reply action na mile)
     * to fail hoga aur draft pending hi rahega.
     */
    fun approveAndSend(
        context: Context,
        draftId: Long,
        onDone: (Boolean, String) -> Unit
    ) {
        Thread {
            try {
                val dao = RaeesDatabase.get(context).draftDao()
                val draft = dao.byId(draftId)
                if (draft == null) {
                    onDone(false, "Draft nahi mila")
                    return@Thread
                }
                if (draft.status != "pending") {
                    onDone(false, "Draft ab pending nahi hai (${draft.status})")
                    return@Thread
                }
                if (draft.text.isBlank()) {
                    onDone(false, "Draft abhi ban raha hai, thori der baad koshish karein")
                    return@Thread
                }
                val target = synchronized(targets) { targets[draftId] }
                if (target == null) {
                    onDone(false, "Notification chali gayi, is liye reply nahi bhej sakta")
                    return@Thread
                }
                val intent = Intent()
                val bundle = Bundle()
                bundle.putCharSequence(target.remoteInput.resultKey, draft.text)
                RemoteInput.addResultsToIntent(
                    arrayOf(target.remoteInput), intent, bundle
                )
                target.pendingIntent.send(context, 0, intent)
                dao.update(draft.copy(status = "sent"))
                synchronized(targets) { targets.remove(draftId) }
                onDone(true, "Bhej diya")
            } catch (e: Exception) {
                onDone(false, e.message ?: "Bhejne mein error")
            }
        }.start()
    }

    /** Reject: draft reject karo, reply action bhi hata do. */
    fun reject(context: Context, draftId: Long, onDone: () -> Unit) {
        Thread {
            try {
                val dao = RaeesDatabase.get(context).draftDao()
                val draft = dao.byId(draftId)
                if (draft != null && draft.status == "pending") {
                    dao.update(draft.copy(status = "rejected"))
                }
                synchronized(targets) { targets.remove(draftId) }
            } catch (e: Exception) {
            }
            onDone()
        }.start()
    }
}
