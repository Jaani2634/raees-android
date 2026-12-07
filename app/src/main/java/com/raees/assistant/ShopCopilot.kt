package com.raees.assistant

import android.content.Context
import android.util.Log

/**
 * Step 5 (v0.1.9): shop copilot — rozana summary, pending alerts,
 * customer messages ka draft (approved suggestion 4, plan Section 2
 * E.19, test 56).
 *
 * Sach: server par orders ka koi endpoint nahi hai (RaeesApi mein
 * sirf chat, voiceText aur health hain). Is liye summary hamesha
 * saaf kahega ke data connect nahi hai — koi number invent nahi
 * hoga, na orders ka, na paison ka. Endpoint aa jaye to yahi jagah
 * hai jahan summary banegi (summary function mein endpoint check
 * pehle hai).
 *
 * Customer reply ka draft: LiteBrain model ho to us se, warna
 * template — dono CopilotDrafts mein save hote hain (kind
 * shop_summary / shop_draft).
 *
 * DB calls background thread par chalti hain — caller (activity ya
 * test hook) Thread mein chalaye, Room main thread par crash karta
 * hai.
 */
object ShopCopilot {

    private const val TAG = "RaeesShopCopilot"

    const val KIND_SUMMARY = "shop_summary"
    const val KIND_DRAFT = "shop_draft"

    /** Shop ka data connect hai ya nahi — abhi endpoint nahi hai, is liye hamesha false. */
    fun hasShopEndpoint(): Boolean = false

    /**
     * Shop summary banao. Endpoint nahi hai to saaf kaho ke data
     * connect nahi hai, aur wajah bhi batao (server nahi, ya endpoint
     * nahi). Koi number invent nahi karna. Summary CopilotDrafts mein
     * save hoti hai, onDone par text milta hai.
     */
    fun summary(context: Context, onDone: (String) -> Unit) {
        val server = try {
            TokenStore.getServer(context)
        } catch (e: Exception) {
            ""
        }
        val hasToken = try {
            TokenStore.hasToken(context)
        } catch (e: Exception) {
            false
        }
        if (!hasToken || server.isBlank()) {
            val text = "Shop ka data connect nahi hai. Server se connect nahi hai, " +
                "is liye orders nahi dikha sakta. Pehle dashboard se server connect karo."
            saveSummary(context, text)
            Log.d(TAG, "summary not-connected no-server")
            onDone(text)
            return
        }
        RaeesApi.health(server) { ok ->
            val text = if (!ok) {
                "Shop ka data connect nahi hai. Server jawab nahi de raha, " +
                    "is liye orders nahi dikha sakta."
            } else {
                "Shop ka data connect nahi hai. Server par orders ka endpoint " +
                    "nahi hai, is liye koi number nahi dikha raha."
            }
            saveSummary(context, text)
            Log.d(TAG, "summary not-connected no-endpoint healthy=$ok")
            onDone(text)
        }
    }

    private fun saveSummary(context: Context, text: String) {
        Thread {
            try {
                RaeesDatabase.get(context).copilotDraftDao().insert(
                    CopilotDraftEntity(
                        kind = KIND_SUMMARY,
                        text = text,
                        created = System.currentTimeMillis(),
                        status = "draft"
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "summary save failed: ${e.message}")
            }
        }.start()
    }

    /** Customer ke message par jawab ka draft banao (LiteBrain ho to us se, warna template). */
    fun draftCustomerReply(context: Context, message: String, onDone: (String) -> Unit) {
        Thread {
            val draft = try {
                if (OfflineBrain.modelExists(context)) {
                    val prompt = "Is customer message ka chhota, polite jawab likho, " +
                        "Roman Urdu mein: $message"
                    val reply = LiteBrain.reply(context, prompt, emptyList())
                    if (reply.isBlank()) templateDraft(message) else reply
                } else {
                    templateDraft(message)
                }
            } catch (e: Exception) {
                Log.e(TAG, "customer draft failed: ${e.message}")
                templateDraft(message)
            }
            try {
                RaeesDatabase.get(context).copilotDraftDao().insert(
                    CopilotDraftEntity(
                        kind = KIND_DRAFT,
                        text = draft,
                        created = System.currentTimeMillis(),
                        status = "draft"
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "customer draft save failed: ${e.message}")
            }
            Log.d(TAG, "draft bana msg=${message.take(30)}")
            onDone(draft)
        }.start()
    }

    /** Template jawab — model na ho to bhi draft bane, kabhi khaali nahi. */
    fun templateDraft(message: String): String {
        return "Assalam o alaikum! Aap ka message mil gaya hai: \"$message\". " +
            "Shukriya, jald jawab dunga. — Raees"
    }

    /** Aakhri shop drafts (screen ke liye), background thread par chalao. */
    fun latestDrafts(context: Context, limit: Int = 3): List<CopilotDraftEntity> {
        return try {
            RaeesDatabase.get(context).copilotDraftDao().byKind(KIND_DRAFT).take(limit)
        } catch (e: Exception) {
            Log.e(TAG, "latest drafts failed: ${e.message}")
            emptyList()
        }
    }

    /** Aakhri shop summary (screen ke liye), background thread par chalao. */
    fun latestSummary(context: Context): CopilotDraftEntity? {
        return try {
            RaeesDatabase.get(context).copilotDraftDao().byKind(KIND_SUMMARY).firstOrNull()
        } catch (e: Exception) {
            Log.e(TAG, "latest summary failed: ${e.message}")
            null
        }
    }
}
