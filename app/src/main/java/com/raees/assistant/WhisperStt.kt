package com.raees.assistant

import android.content.Context
import java.io.File

/**
 * Raees v7 Whisper offline STT hook (Android).
 *
 * Whisper multilingual model (base 141 MB, small 466 MB, tiny 75 MB)
 * Urdu, Punjabi aur Saraiki sunne ka asal hal hai, Vosk Farsi fallback
 * ki jagah. whisper.cpp binary aur model phone par hone par ye hook
 * asal transcription deta hai. Binary ya model na ho to saaf status
 * batata hai aur Vosk fallback use hota hai, koi dummy nahi.
 *
 * Model Downloads screen (PacksActivity) se download hota hai.
 */
object WhisperStt {

    enum class Status {
        READY, NO_MODEL, NO_BINARY, NOT_SETUP
    }

    fun modelFile(context: Context): File? {
        val base = File(context.getExternalFilesDir(null), "packs/whisper")
        for (name in listOf("ggml-base.bin", "ggml-small.bin", "ggml-tiny.bin")) {
            val f = File(base, name)
            if (f.exists()) return f
        }
        return null
    }

    fun binaryFile(context: Context): File? {
        val f = File(context.filesDir, "bin/whisper-cli")
        return if (f.exists() && f.canExecute()) f else null
    }

    fun status(context: Context): Status {
        val model = modelFile(context)
        val binary = binaryFile(context)
        return when {
            model != null && binary != null -> Status.READY
            model == null && binary == null -> Status.NOT_SETUP
            model == null -> Status.NO_MODEL
            else -> Status.NO_BINARY
        }
    }

    fun statusText(context: Context): String = when (status(context)) {
        Status.READY -> "Whisper ready hai: " + (modelFile(context)?.name ?: "")
        Status.NO_MODEL -> "Whisper model nahi hai. Downloads se Whisper base (141 MB) download karein."
        Status.NO_BINARY -> "Whisper binary nahi hai. whisper.cpp build karke filesDir/bin me rakhein, tab tak Vosk fallback chalega."
        Status.NOT_SETUP -> "Whisper setup nahi hai. Downloads se Whisper base download karein, tab tak Vosk fallback chalega."
    }

    /** Wav file ko transcribe karo. Callback main thread par nahi aata. */
    fun transcribe(context: Context, wavFile: File, onResult: (String?) -> Unit) {
        val model = modelFile(context)
        val binary = binaryFile(context)
        if (model == null || binary == null) {
            onResult(null)
            return
        }
        Thread {
            try {
                val out = File(context.cacheDir, "whisper_out.txt")
                val process = ProcessBuilder(
                    binary.absolutePath,
                    "-m", model.absolutePath,
                    "-f", wavFile.absolutePath,
                    "-otxt", out.absolutePath.removeSuffix(".txt")
                ).redirectErrorStream(true).start()
                val done = process.waitFor()
                val text = if (done == 0 && out.exists()) out.readText().trim() else null
                onResult(if (text.isNullOrBlank()) null else text)
            } catch (e: Exception) {
                onResult(null)
            }
        }.start()
    }
}
