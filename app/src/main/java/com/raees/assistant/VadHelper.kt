package com.raees.assistant

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.io.File
import kotlin.math.sqrt

/**
 * Stage 2 (v0.1.8) Voice Activity Detection: awaz aane par hi sunna shuru
 * ho, khamoshi par khud ruk jaye.
 *
 * Do raste hain, pehla jo mile wo chalta hai:
 * 1. Sherpa-ONNX Silero VAD (behtar): model file filesDir/vad/silero_vad.onnx
 *    par ho, ya assets me vad/silero_vad.onnx ho. Model abhi app me nahi
 *    hai, PacksManager me us ka download agle step me judenga. Jab tak
 *    model nahi, rasta 2 chalta hai.
 * 2. Amplitude fallback (koi model nahi chahiye): chunk ka RMS dekhta hai,
 *    awaz ho to SPEECH, khamoshi ho to SILENCE.
 *
 * Endpoint: awaz shuru hone ke baad 2 second khamoshi ho to ENDPOINT, is
 * par VoskHelper sunna band kar ke final result leta hai. Shuru me 10
 * second tak koi awaz na aaye to NO_SPEECH_TIMEOUT.
 *
 * Sherpa Vad ka constructor AssetManager mangta hai, is liye Context
 * chahiye. Model load fail ho to khamoshi se amplitude rasta chalta hai,
 * app kabhi crash nahi karta.
 */
class VadHelper(context: Context) {

    enum class Result {
        SPEECH,
        SILENCE,
        ENDPOINT,
        NO_SPEECH_TIMEOUT
    }

    companion object {
        private const val TAG = "RaeesVad"
        private const val SAMPLE_RATE = 16000
        private const val SILENCE_ENDPOINT_MS = 2000L
        private const val NO_SPEECH_TIMEOUT_MS = 10_000L
        private const val RMS_THRESHOLD = 0.02f
        const val MODEL_FILE_NAME = "silero_vad.onnx"
        const val MODEL_DIR_NAME = "vad"

        fun modelFile(context: Context): File =
            File(File(context.filesDir, MODEL_DIR_NAME), MODEL_FILE_NAME)

        fun modelExists(context: Context): Boolean = modelFile(context).exists()

        private fun assetModelExists(context: Context): Boolean {
            return try {
                context.assets.open("$MODEL_DIR_NAME/$MODEL_FILE_NAME").close()
                true
            } catch (e: Exception) {
                false
            }
        }
    }

    private val appContext: Context = context.applicationContext
    private var sherpaVad: Vad? = null
    private var sherpaFailed = false
    private var speechStarted = false
    private var lastSpeechMs = 0L
    private var startMs = System.currentTimeMillis()

    /** Nayi sunne wali session se pehle state saaf karo. */
    fun reset() {
        speechStarted = false
        lastSpeechMs = 0L
        startMs = System.currentTimeMillis()
        try {
            sherpaVad?.reset()
        } catch (e: Throwable) {
            // reset bhi Sherpa native call hai; lib na ho to Error aata hai.
        }
    }

    /**
     * Aik audio chunk do (Vosk wala 16 kHz mono ShortArray).
     * Wapas: abhi awaz hai, khamoshi hai, rukna hai, ya kuch suna hi nahi.
     */
    fun onAudio(samples: ShortArray, count: Int): Result {
        val now = System.currentTimeMillis()
        val isSpeech = isSpeechNow(samples, count)
        if (isSpeech) {
            speechStarted = true
            lastSpeechMs = now
            return Result.SPEECH
        }
        if (!speechStarted && now - startMs > NO_SPEECH_TIMEOUT_MS) {
            return Result.NO_SPEECH_TIMEOUT
        }
        if (speechStarted && now - lastSpeechMs > SILENCE_ENDPOINT_MS) {
            return Result.ENDPOINT
        }
        return Result.SILENCE
    }

    private fun isSpeechNow(samples: ShortArray, count: Int): Boolean {
        if (!sherpaFailed) {
            val vad = getSherpaVad()
            if (vad != null) {
                return try {
                    val floats = FloatArray(count) { i -> samples[i] / 32768f }
                    vad.acceptWaveform(floats)
                    vad.isSpeechDetected()
                } catch (e: Throwable) {
                    // Sherpa Vad bhi native lib mangta hai; x86_64 emulator
                    // par lib nahi, is liye Error (Exception nahi) aata hai.
                    // Throwable pakro, warna amplitude fallback kabhi nahi chalega.
                    Log.e(TAG, "Sherpa VAD failed, amplitude par ja raha hun: ${e.message}")
                    sherpaFailed = true
                    releaseSherpa()
                    rmsSpeech(samples, count)
                }
            }
        }
        return rmsSpeech(samples, count)
    }

    /** Sherpa Vad pehli dafa lazily banta hai, model na ho to null. */
    private fun getSherpaVad(): Vad? {
        sherpaVad?.let { return it }
        if (sherpaFailed) return null
        if (!NativeSupport.isNativeSupported) {
            // x86_64: Sherpa native lib (arm-only) Houdini se SIGILL de
            // sakti hai; amplitude fallback hi chale, kabhi Vad() na banao.
            Log.d(TAG, "x86_64 par Sherpa VAD skip, amplitude fallback")
            sherpaFailed = true
            return null
        }
        return try {
            val modelPath = when {
                modelExists(appContext) -> modelFile(appContext).absolutePath
                assetModelExists(appContext) -> "$MODEL_DIR_NAME/$MODEL_FILE_NAME"
                else -> return null
            }
            val config = VadModelConfig(
                sileroVadModelConfig = SileroVadModelConfig(
                    model = modelPath,
                    threshold = 0.5f,
                    minSilenceDuration = 0.5f,
                    minSpeechDuration = 0.25f,
                    windowSize = 512,
                    maxSpeechDuration = 5.0f
                ),
                sampleRate = SAMPLE_RATE
            )
            Vad(appContext.assets, config).also { sherpaVad = it }
        } catch (e: Throwable) {
            // Vad(...) Sherpa native lib load karta hai; x86_64 emulator par
            // lib nahi, is liye UnsatisfiedLinkError (Error) aata hai, jo
            // catch (Exception) se nahi pakra jata. Throwable pakro taake
            // amplitude fallback chale, app na mare.
            Log.e(TAG, "Sherpa VAD init failed: ${e.message}")
            sherpaFailed = true
            null
        }
    }

    private fun rmsSpeech(samples: ShortArray, count: Int): Boolean {
        if (count <= 0) return false
        var sum = 0.0
        for (i in 0 until count) {
            val v = samples[i].toDouble() / 32768.0
            sum += v * v
        }
        val rms = sqrt(sum / count).toFloat()
        return rms > RMS_THRESHOLD
    }

    private fun releaseSherpa() {
        try {
            sherpaVad?.release()
        } catch (e: Exception) {
        }
        sherpaVad = null
    }

    fun release() {
        releaseSherpa()
    }
}
