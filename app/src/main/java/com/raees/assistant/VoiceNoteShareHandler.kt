package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.FileOutputStream

/**
 * Step 9 (v0.1.9, Full Plan Section 2 G.33, test 70): voice note
 * share flow.
 *
 * WhatsApp ya kisi bhi app se voice note share ya forward karo to
 * Raees us ko sun kar (transcribe) draft banata hai, audio file
 * delete kar deta hai, aur sirf text summary rehti hai.
 *
 * Rasta:
 * 1. Shared audio ko cache mein copy karo (asal file ko haath nahi
 *    lagate, share karne wali app ki file wesi hi rehti hai).
 * 2. Transcribe karo: Whisper (model + binary ho to) se; test hook
 *    mein test transcript milta hai (emulator par asal audio nahi).
 *    Whisper setup na ho to saaf kaho, koi banawati transcript nahi.
 * 3. Transcript mein OTP/password jesa secret ho to draft nahi banta.
 * 4. Draft OfflineBrain se banta hai aur DraftEntity mein save hota
 *    hai (sender "Voice note", status pending — user Approve kare
 *    to hi kuch jaye, khud kuch nahi bhejta).
 * 5. Audio file delete karo — sirf text summary rehti hai.
 *
 * Call ki audio/video ki tarah, voice note ki audio bhi kabhi save
 * nahi rehti: transcribe ke baad cache wali copy delete ho jati hai.
 */
object VoiceNoteShareHandler {

    private const val TAG = "RaeesVoiceNote"

    data class Result(
        val draftId: Long,
        val transcript: String,
        val draft: String,
        val error: String?
    )

    /**
     * Shared voice note handle karo. uri content:// ya file:// ho
     * sakti hai. testTranscript sirf test hook deta hai (emulator
     * mein asal audio transcribe nahi ho sakta); asal share mein
     * null hota hai aur Whisper chalta hai.
     */
    fun handleSharedAudio(
        context: Context,
        uri: Uri,
        testTranscript: String?,
        onDone: (Result) -> Unit
    ) {
        val appContext = context.applicationContext
        Thread {
            val audioFile = try {
                copyToCache(appContext, uri)
            } catch (e: Exception) {
                Log.d(TAG, "audio copy failed: ${e.message}")
                null
            }
            if (audioFile == null) {
                onDone(Result(-1, "", "", "Audio copy nahi hua"))
                return@Thread
            }
            if (testTranscript != null) {
                Log.d(TAG, "voicenote test transcript mila")
                finishWithTranscript(appContext, audioFile, testTranscript, onDone)
                return@Thread
            }
            WhisperStt.transcribe(appContext, audioFile) { transcript ->
                if (transcript.isNullOrBlank()) {
                    deleteAudio(audioFile)
                    Log.d(TAG, "voicenote transcribe nahi hua, Whisper setup nahi hai")
                    onDone(Result(-1, "", "", "Transcribe nahi ho saka, Whisper setup nahi hai"))
                } else {
                    finishWithTranscript(appContext, audioFile, transcript, onDone)
                }
            }
        }.start()
    }

    private fun finishWithTranscript(
        context: Context,
        audioFile: File,
        transcript: String,
        onDone: (Result) -> Unit
    ) {
        if (Guardrails.containsSecret(transcript)) {
            deleteAudio(audioFile)
            Log.d(TAG, "voicenote secret, draft nahi bana")
            onDone(Result(-1, transcript, "", "Secret wala text, draft nahi bana"))
            return
        }
        OfflineBrain.generateReply(context, transcript, emptyList()) { reply ->
            Thread {
                try {
                    val draftText = reply.text.trim().ifBlank {
                        "Theek hai, samajh gaya."
                    }
                    val id = RaeesDatabase.get(context).draftDao().insert(
                        DraftEntity(
                            sender = "Voice note",
                            appPackage = "share",
                            text = draftText,
                            incomingText = transcript,
                            time = System.currentTimeMillis(),
                            status = "pending"
                        )
                    )
                    deleteAudio(audioFile)
                    Log.d(TAG, "voicenote draft id=$id")
                    onDone(Result(id, transcript, draftText, null))
                } catch (e: Exception) {
                    deleteAudio(audioFile)
                    Log.d(TAG, "voicenote draft save failed: ${e.message}")
                    onDone(Result(-1, transcript, "", "Draft save nahi hua"))
                }
            }.start()
        }
    }

    /** Shared audio ko cache mein copy karo (asal file ko nahi chhedo). */
    private fun copyToCache(context: Context, uri: Uri): File? {
        val input = context.contentResolver.openInputStream(uri) ?: return null
        val out = File(
            context.cacheDir,
            "voicenote_" + System.currentTimeMillis() + ".ogg"
        )
        input.use { ins ->
            FileOutputStream(out).use { outs ->
                ins.copyTo(outs)
            }
        }
        return if (out.exists() && out.length() > 0) out else null
    }

    /** Audio file delete karo aur log karo (sirf text summary rehti hai). */
    private fun deleteAudio(file: File) {
        try {
            file.delete()
        } catch (e: Exception) {
        }
        if (!file.exists()) {
            Log.d(TAG, "voicenote audio deleted")
        } else {
            Log.d(TAG, "voicenote audio delete nahi hua")
        }
    }

    /** Voice note summary screen kholo (draft id se). */
    fun openSummary(context: Context, draftId: Long) {
        val intent = Intent(context, VoiceNoteShareActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("draft_id", draftId)
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.d(TAG, "voicenote screen open failed: ${e.message}")
        }
    }
}
