package com.raees.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Vision v0.2.0 Step 2: OCR parhna, sunana aur save karna
 * (plan functions 5 OCR, 2 scene ka sunana hissa, 8 Vision plus
 * Voice ka pehla hissa).
 *
 * - readText: VisionDetector ka text hi OCR hai (Step 1 se).
 *   Board, bill, book, dabba — har tarah ka text, jo ML Kit ne
 *   parha wahi.
 * - speakText: pehle Piper (Fasih, existing TTS route). Emulator
 *   par Piper ka Sherpa native lib ARM-only hai, is liye x86_64
 *   par prepare fail hota hai (PiperTtsEngine mein likha hai) —
 *   tab system TextToSpeech fallback (ur-PK, na mile to default
 *   locale). Dono na chalen to honest fail, fake speak nahi.
 *   Bolna hamesha background thread par hota hai.
 * - History: parha hua text sirf tab save hota hai jab user kahe
 *   (hook ocrsave, ya VisionActivity mein PARHO mode ka Save
 *   button). File filesDir mein vision_ocr_<user>.txt, EarningLog
 *   wala pattern. Sirf text save hota hai, photo nahi.
 *
 * Hard rules (plan Section 7): photo sirf user de to parho;
 * save sirf user kahe to; strangers ka naam nahi; guess nahi;
 * price invent nahi (OCR mein price nikalta hi nahi).
 */
object VisionOcr {

    private const val TAG = "RaeesVision"
    private const val UTTERANCE_ID = "vision-ocr"

    data class OcrEntry(
        val timeMillis: Long,
        val source: String,
        val text: String
    )

    /** VisionDetector ka text hi OCR result hai. */
    fun readText(result: VisionDetector.VisionResult): String =
        result.text.trim()

    /**
     * Urdu text sunao. Pehle Piper (Fasih), na chale to system
     * TTS. onResult(true, engine) jab bolna shuru ho, ya
     * (false, reason) jab dono raste fail hon. Callback
     * background thread par aata hai.
     */
    fun speakText(
        context: Context,
        text: String,
        onResult: (Boolean, String) -> Unit
    ) {
        if (text.isBlank()) {
            Log.d(TAG, "vision ocr speak skipped notext")
            onResult(false, "empty")
            return
        }
        PiperTtsEngine.speak(
            context,
            text,
            PiperTtsEngine.VOICE_FASIH,
            onAmplitude = {},
            onStart = {},
            onDone = {
                Log.d(TAG, "vision ocr speak ok engine=piper")
                onResult(true, "piper")
            },
            onError = {
                Log.d(TAG, "vision ocr speak piper failed, system tts try kar raha hun")
                speakSystem(context, text, onResult)
            }
        )
    }

    /** System TextToSpeech fallback (ur-PK, na mile to default). */
    private fun speakSystem(
        context: Context,
        text: String,
        onResult: (Boolean, String) -> Unit
    ) {
        try {
            var engine: TextToSpeech? = null
            // Aik awaaz lock: naya speak aaye to ye system TTS bhi band ho.
            val gen = VoiceManager.acquire("vision-system") {
                try { engine?.stop() } catch (ignored: Exception) {}
            }
            engine = TextToSpeech(context) { status ->
                if (status != TextToSpeech.SUCCESS) {
                    Log.d(TAG, "vision ocr speak failed engine=system init")
                    VoiceManager.release(gen)
                    try { engine?.shutdown() } catch (ignored: Exception) {}
                    onResult(false, "system-init")
                    return@TextToSpeech
                }
                if (!VoiceManager.isCurrent(gen)) {
                    // Init karte waqt naya speak aa gaya: mat bolo.
                    Log.d(TAG, "vision ocr speak skipped preempted")
                    VoiceManager.release(gen)
                    try { engine?.shutdown() } catch (ignored: Exception) {}
                    onResult(false, "system-preempted")
                    return@TextToSpeech
                }
                val tts = engine ?: run {
                    VoiceManager.release(gen)
                    onResult(false, "system-null")
                    return@TextToSpeech
                }
                val urdu = tts.setLanguage(Locale("ur", "PK"))
                if (urdu == TextToSpeech.LANG_MISSING_DATA ||
                    urdu == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    tts.setLanguage(Locale.getDefault())
                }
                tts.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            Log.d(TAG, "vision ocr speak ok engine=system")
                            VoiceManager.release(gen)
                            try { tts.shutdown() } catch (ignored: Exception) {}
                            onResult(true, "system")
                        }

                        override fun onError(utteranceId: String?) {
                            Log.d(TAG, "vision ocr speak failed engine=system")
                            VoiceManager.release(gen)
                            try { tts.shutdown() } catch (ignored: Exception) {}
                            onResult(false, "system-error")
                        }
                    }
                )
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
            }
        } catch (e: Exception) {
            Log.d(TAG, "vision ocr speak failed reason=${e.message}")
            onResult(false, "system-exception")
        }
    }

    /** History file ka naam (EarningLog wala pattern). */
    fun fileNameFor(userId: String): String {
        val safe = userId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "guest" }
        return "vision_ocr_$safe.txt"
    }

    fun historyFile(context: Context, userId: String): File =
        File(context.filesDir, fileNameFor(userId))

    /**
     * Parha hua text save karo (sirf user ke kehne par).
     * Aik entry aik line: waqt | source | text.
     */
    fun saveText(context: Context, userId: String, text: String, source: String): Boolean {
        val clean = text.trim()
        if (clean.isBlank()) {
            Log.d(TAG, "vision ocr save notext")
            return false
        }
        return try {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                .format(Date())
            val singleLine = clean.replace(Regex("\\s+"), " ")
            historyFile(context, userId).appendText("$stamp | $source | $singleLine\n")
            val count = historyCount(context, userId)
            Log.d(
                TAG,
                "vision ocr save ok path=${historyFile(context, userId).absolutePath} count=$count"
            )
            true
        } catch (e: Exception) {
            Log.d(TAG, "vision ocr save failed reason=${e.message}")
            false
        }
    }

    /** Save ki hui history parho (nayi se purani). */
    fun history(context: Context, userId: String): List<OcrEntry> {
        val file = historyFile(context, userId)
        if (!file.exists()) return emptyList()
        return try {
            file.readLines().mapNotNull { line ->
                val parts = line.split(" | ")
                if (parts.size < 3) return@mapNotNull null
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                    .parse(parts[0])?.time ?: 0L
                OcrEntry(stamp, parts[1], parts.drop(2).joinToString(" | "))
            }.reversed()
        } catch (e: Exception) {
            Log.d(TAG, "vision ocr history failed reason=${e.message}")
            emptyList()
        }
    }

    fun historyCount(context: Context, userId: String): Int =
        history(context, userId).size
}
