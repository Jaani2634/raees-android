package com.raees.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import kotlin.math.sqrt

/**
 * Piper offline TTS, Sherpa-ONNX engine se (v0.1.7, item K).
 *
 * Awaz: Fasih (male, LOCKED pick) + Aegis (female). Dono ke .onnx
 * APK me bundled hain, koi download nahi. Sherpa-ONNX AAR
 * (k2-fsa/sherpa-onnx 1.13.3, Apache 2.0) app/libs me hai.
 *
 * Input URDU SCRIPT me hona chahiye (Transliteration se aata hai):
 * Roman Urdu seedha do to English phonemes me parhega, jo ghalat hai.
 * Sherpa-ONNX API javap + Tts.kt source se verify ki gayi hai.
 *
 * Fallback: engine na chale to caller system TTS use karta hai.
 * Kabhi crash nahi, sirf false wapas.
 */
object PiperTtsEngine {
    private const val TAG = "RaeesPiper"

    const val VOICE_FASIH = "fasih"
    const val VOICE_AEGIS = "aegis"
    const val VOICE_SYSTEM = "system"
    // Friday (Qwen3-TTS voice clone, English only): Piper voice nahi
    // hai, is liye prepare()/speak() is ko kabhi nahi milta. Choice
    // sirf MainActivity router aur settings picker me istemal hoti hai.
    const val VOICE_FRIDAY = "friday"

    /** User ki chuni hui awaz: fasih (default, male), aegis (female), system, friday. */
    fun getVoiceChoice(context: Context): String {
        val saved = context.getSharedPreferences("raees_launcher", Context.MODE_PRIVATE)
            .getString("piper_voice", null)
        if (saved != null) return saved
        // Pehli dafa: gender setting se (female ho to Aegis, warna Fasih).
        return if (SettingsStore.getVoiceGender(context) == "female") VOICE_AEGIS else VOICE_FASIH
    }

    fun setVoiceChoice(context: Context, voice: String) {
        context.getSharedPreferences("raees_launcher", Context.MODE_PRIVATE)
            .edit().putString("piper_voice", voice).apply()
        if (voice == VOICE_SYSTEM) release()
    }

    @Volatile
    private var tts: OfflineTts? = null

    @Volatile
    private var currentVoice = ""

    @Volatile
    private var preparing = false

    @Volatile
    private var stopRequested = false

    private var audioTrack: AudioTrack? = null

    /** Engine tayyar hai aur yehi voice loaded hai. */
    fun isReady(voice: String): Boolean = tts != null && currentVoice == voice

    /**
     * Engine tayyar karo (background thread par). Pehli dafa bundled
     * files filesDir me nikalti hain, phir OfflineTts banta hai.
     */
    fun prepare(context: Context, voice: String, onDone: (Boolean) -> Unit) {
        if (isReady(voice)) {
            onDone(true)
            return
        }
        if (preparing) {
            // Doosri prepare chal rahi hai: fori false dene se caller
            // ki baat (maslan call greeting) khamoshi se gir jati thi
            // (emulator run #228, FRIDAY-CALL-PIPER-FAIL). Background
            // mein intezar karo, phir dobara koshish karo; 30s se
            // zyada atke to hi false do.
            Thread {
                var waitedMs = 0
                while (preparing && waitedMs < 30000) {
                    Thread.sleep(200)
                    waitedMs += 200
                }
                if (preparing) {
                    onDone(false)
                } else {
                    prepare(context, voice, onDone)
                }
            }.start()
            return
        }
        preparing = true
        Thread {
            if (!NativeSupport.isNativeSupported) {
                // x86_64: Sherpa OfflineTts native lib (arm-only) Houdini
                // se SIGILL de sakti hai; caller system TTS fallback le.
                Log.d(TAG, "x86_64 par Sherpa TTS skip, system TTS fallback")
                preparing = false
                onDone(false)
                return@Thread
            }
            try {
                val ok = BundledPacks.ensureTts(context, voice)
                if (!ok) {
                    preparing = false
                    onDone(false)
                    return@Thread
                }
                val files = BundledPacks.ttsFiles(context, voice)
                if (files == null) {
                    preparing = false
                    onDone(false)
                    return@Thread
                }
                val (modelPath, tokensPath, dataDir) = files
                val vits = OfflineTtsVitsModelConfig(
                    model = modelPath,
                    lexicon = "",
                    tokens = tokensPath,
                    dataDir = dataDir,
                    dictDir = "",
                    noiseScale = 0.667f,
                    noiseScaleW = 0.8f,
                    lengthScale = 1.0f
                )
                val modelConfig = OfflineTtsModelConfig(vits = vits, numThreads = 1)
                val config = OfflineTtsConfig(model = modelConfig)
                try {
                    tts?.release()
                } catch (e: Exception) {
                }
                // assetManager null = newFromFile, absolute paths use hote hain.
                tts = OfflineTts(null, config)
                currentVoice = voice
                preparing = false
                onDone(true)
            } catch (e: Exception) {
                Log.e(TAG, "Piper prepare failed: ${e.message}")
                preparing = false
                onDone(false)
            }
        }.start()
    }

    /**
     * Urdu script text bolo. onAmplitude 0..1 waveform ke liye aata hai.
     * Bolna background thread par hota hai, UI thread kabhi block nahi.
     */
    fun speak(
        context: Context,
        urduText: String,
        voice: String,
        onAmplitude: (Float) -> Unit,
        onStart: () -> Unit,
        onDone: () -> Unit,
        onError: () -> Unit
    ) {
        if (urduText.isBlank()) {
            onDone()
            return
        }
        // Aik awaaz lock: bolne se pehle purani awaaz cancel karo.
        // Lock ke baghair do speak() calls ke alag AudioTrack aik
        // sath bajte the (2-3 awazein). Generation token neeche
        // prepare, generate aur playback — teeno jagah check hota hai.
        val gen = VoiceManager.acquire("piper") { stop() }
        if (!isReady(voice)) {
            prepare(context, voice) { ok ->
                if (!VoiceManager.isCurrent(gen)) {
                    // Beech mein naya speak aa gaya: fallback (system
                    // TTS) mat chalao, warna do awazein aik sath bolengi.
                    onDone()
                    return@prepare
                }
                if (ok) speak(context, urduText, voice, onAmplitude, onStart, onDone, onError)
                else {
                    VoiceManager.release(gen)
                    onError()
                }
            }
            return
        }
        stopRequested = false
        Thread {
            try {
                val engine = tts ?: run {
                    VoiceManager.release(gen)
                    onError()
                    return@Thread
                }
                val audio = engine.generate(urduText, 0, 1.0f)
                if (!VoiceManager.isCurrent(gen)) {
                    // Generate karte waqt naya speak aa gaya: mat bajao.
                    onDone()
                    return@Thread
                }
                val samples = audio.samples
                val rate = audio.sampleRate
                if (samples.isEmpty() || rate <= 0) {
                    VoiceManager.release(gen)
                    onError()
                    return@Thread
                }
                onStart()
                playPcm16(samples, rate, onAmplitude, gen)
                VoiceManager.release(gen)
                onDone()
            } catch (e: Exception) {
                Log.e(TAG, "Piper speak failed: ${e.message}")
                VoiceManager.release(gen)
                onError()
            }
        }.start()
    }

    private fun playPcm16(samples: FloatArray, rate: Int, onAmplitude: (Float) -> Unit, gen: Long) {
        val minBuf = AudioTrack.getMinBufferSize(
            rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(rate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf.coerceAtLeast(8192))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        audioTrack = track
        try {
            track.play()
            val chunk = ShortArray(4096)
            var i = 0
            // Generation check: sirf stopRequested kaafi nahi — naya
            // speak() stopRequested dobara false kar deta hai, is liye
            // purani generation ka loop yahan bhi rukna chahiye.
            while (i < samples.size && !stopRequested && VoiceManager.isCurrent(gen)) {
                val n = minOf(chunk.size, samples.size - i)
                var sumSq = 0.0
                for (j in 0 until n) {
                    val s = (samples[i + j].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                    chunk[j] = s
                    sumSq += (s / 32768.0) * (s / 32768.0)
                }
                val rms = sqrt(sumSq / n).toFloat().coerceIn(0f, 1f)
                onAmplitude(rms)
                track.write(chunk, 0, n)
                i += n
            }
            track.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Piper playback failed: ${e.message}")
        } finally {
            try {
                track.release()
            } catch (e: Exception) {
            }
            if (audioTrack == track) audioTrack = null
        }
    }

    /** Bolna band karo (naya jawab aate hi). */
    fun stop() {
        stopRequested = true
        try {
            audioTrack?.stop()
        } catch (e: Exception) {
        }
    }

    fun release() {
        stop()
        try {
            tts?.release()
        } catch (e: Exception) {
        }
        tts = null
        currentVoice = ""
    }

    /** Voice ke files kahan hain (BundledPacks se). */
    fun voiceDir(context: Context, voice: String): File =
        File(context.filesDir, "tts/$voice")
}
