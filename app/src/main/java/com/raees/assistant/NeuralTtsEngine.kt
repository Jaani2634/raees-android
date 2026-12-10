package com.raees.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

/**
 * Neural cloud TTS (Realtime Phase 1, voice upgrade).
 *
 * Awaaz server se aati hai: POST /api/tts (Raees Sydney server,
 * X-Raees-Token se). Server pehle Google Cloud TTS try karta hai,
 * phir ElevenLabs. Dono se PCM 24kHz audio milta hai, jo yahan
 * Piper wale AudioTrack raste se bajta hai (wahi amplitude
 * callback, wahi USAGE_ASSISTANT, wahi mono PCM16).
 *
 * Key phone par kabhi nahi hoti: Google/ElevenLabs key sirf
 * server dashboard Key Manager mein hoti hai (.env). Key na ho
 * to server 503 deta hai, engine fori NO_KEY batata hai aur
 * caller Piper offline fallback leta hai. Koi error loop nahi,
 * koi crash nahi. Key missing maloom ho to network call bhi
 * nahi hoti (MainActivity onCreate mein KeyStatus rows se
 * setConfigured karta hai).
 *
 * Sach (9 Dec 2026, Google Cloud docs se verify): Google Cloud
 * TTS mein ur-PK locale aur Urdu Neural2 voice hai hi nahi.
 * Urdu sirf ur-IN mein hai (Chirp3-HD 30, WaveNet 2,
 * Standard 2). Is liye pehli pasand ur-IN-Chirp3-HD hai
 * (Achernar female, Puck male), na mile to ur-IN-Wavenet-A/B.
 * Neural2 ka naam code mein kahin nahi, taake ghalat voice
 * se 400 na aaye. Server side yehi tarteeb hai (server.py
 * /api/tts dekho).
 *
 * Callbacks background thread par aate hain (OkHttp + play
 * thread), caller runOnUiThread se UI update kare, jaise
 * PiperTtsEngine ke sath hota hai. Kabhi exception nahi
 * phenkta: ghalti par onError(Reason) aata hai.
 */
object NeuralTtsEngine {

    private const val TAG = "RaeesNeuralTts"
    private const val SAMPLE_RATE = 24000

    enum class Reason {
        NO_KEY, FAILED
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    // Friday (Qwen3-TTS Space) cold start ~65 s le sakta hai, is liye
    // Friday calls ke liye read timeout 150 s hai. Baaki providers
    // ke liye 60 s wesa hi hai.
    private val fridayClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(150, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    /**
     * Server par neural TTS key hai ya nahi. null = abhi maloom
     * nahi (KeyStatus fetch nahi hua), true = koi aik key hai,
     * false = dono keys nahi hain. MainActivity onCreate mein
     * KeyStatus rows se set karta hai. 503 aane par khud false
     * ho jata hai, taake har jawab par bekaar request na jaye.
     */
    @Volatile
    private var serverConfigured: Boolean? = null

    @Volatile
    private var stopRequested = false

    private var audioTrack: AudioTrack? = null

    fun setConfigured(configured: Boolean) {
        serverConfigured = configured
        Log.d(TAG, "neural tts configured=$configured")
    }

    /** Key missing pakki maloom ho to false, warna true (try karo). */
    fun mayBeConfigured(): Boolean = serverConfigured != false

    /**
     * Urdu script text neural awaz mein bolo. Piper.speak jesi
     * callbacks: onAmplitude 0..1 waveform ke liye, onStart,
     * onDone, onError(Reason). Khali text par fori onDone.
     * Key na ho to fori onError(NO_KEY), network call nahi.
     */
    fun speak(
        context: Context,
        urduText: String,
        gender: String,
        onAmplitude: (Float) -> Unit,
        onStart: () -> Unit,
        onDone: () -> Unit,
        onError: (Reason) -> Unit
    ) {
        speakWithProvider(
            context, urduText, gender, "auto", client, true,
            onAmplitude, onStart, onDone, onError
        )
    }

    /**
     * Friday voice (Qwen3-TTS clone, English only): server
     * /api/tts ko provider "friday" ke sath call karo. Friday ke
     * liye koi key nahi chahiye, is liye serverConfigured latch
     * yahan check nahi hota aur 503/502 bhi latch ko nahi chherte:
     * Friday fail ho to sirf ordinary FAILED aata hai aur caller
     * phrase pack ya Piper fallback leta hai. Callbacks speak()
     * jese hi hain. Note: text English mein aata hai, Urdu mein nahi.
     */
    fun speakFriday(
        context: Context,
        text: String,
        gender: String,
        onAmplitude: (Float) -> Unit,
        onStart: () -> Unit,
        onDone: () -> Unit,
        onError: (Reason) -> Unit
    ) {
        speakWithProvider(
            context, text, gender, "friday", fridayClient, false,
            onAmplitude, onStart, onDone, onError
        )
    }

    /**
     * speak() aur speakFriday() ka shared rasta. provider "auto"
     * (Google/ElevenLabs, key latch active) ya "friday" (key nahi,
     * latch nahi, 150 s read timeout wala client). Caller ke
     * callbacks background thread par aate hain, jaise pehle the.
     */
    private fun speakWithProvider(
        context: Context,
        text: String,
        gender: String,
        provider: String,
        httpClient: OkHttpClient,
        respectConfigured: Boolean,
        onAmplitude: (Float) -> Unit,
        onStart: () -> Unit,
        onDone: () -> Unit,
        onError: (Reason) -> Unit
    ) {
        if (text.isBlank()) {
            onDone()
            return
        }
        if (respectConfigured && serverConfigured == false) {
            Log.d(TAG, "speak skip: no neural key, Piper fallback")
            onError(Reason.NO_KEY)
            return
        }
        // Aik awaaz lock: bolne se pehle purani awaaz (Piper ya
        // Neural) cancel karo. Generation token neeche fetch aur
        // playback — dono jagah check hota hai.
        val gen = VoiceManager.acquire("neural") { stop() }
        stopRequested = false
        Thread {
            try {
                val token = TokenStore.getToken(context)
                if (token.isBlank()) {
                    Log.d(TAG, "speak skip: no server token")
                    VoiceManager.release(gen)
                    onError(Reason.NO_KEY)
                    return@Thread
                }
                val server = TokenStore.getServer(context).trim().trimEnd('/')
                if (server.isBlank()) {
                    VoiceManager.release(gen)
                    onError(Reason.FAILED)
                    return@Thread
                }
                val body = JSONObject()
                    .put("text", text)
                    .put("gender", gender)
                    .put("provider", provider)
                    .toString()
                    .toRequestBody(jsonType)
                val req = Request.Builder()
                    .url("$server/api/tts")
                    .addHeader("X-Raees-Token", token)
                    .post(body)
                    .build()
                httpClient.newCall(req).execute().use { response ->
                    if (response.code == 503) {
                        if (respectConfigured) {
                            // Key nahi hai: cache false karo, dobara
                            // request na jaye, caller Piper fallback le.
                            serverConfigured = false
                            val msg = try {
                                JSONObject(response.body?.string().orEmpty())
                                    .optString("error", "")
                            } catch (e: Exception) {
                                ""
                            }
                            Log.d(TAG, "speak 503 no key: $msg")
                            VoiceManager.release(gen)
                            onError(Reason.NO_KEY)
                        } else {
                            // Friday ke liye key nahi hoti: 503 bhi
                            // aam failure hai, latch ko mat chhero.
                            Log.d(TAG, "speakFriday 503: ordinary failure, no latch")
                            VoiceManager.release(gen)
                            onError(Reason.FAILED)
                        }
                        return@Thread
                    }
                    if (!response.isSuccessful) {
                        Log.d(TAG, "speak failed: server ${response.code}")
                        VoiceManager.release(gen)
                        onError(Reason.FAILED)
                        return@Thread
                    }
                    val respProvider = response.header("X-TTS-Provider").orEmpty()
                    val voice = response.header("X-TTS-Voice").orEmpty()
                    val rate = response.header("X-TTS-Rate")?.toIntOrNull()
                        ?: SAMPLE_RATE
                    val pcm = response.body?.bytes() ?: ByteArray(0)
                    if (pcm.isEmpty() || rate <= 0) {
                        Log.d(TAG, "speak failed: empty audio")
                        VoiceManager.release(gen)
                        onError(Reason.FAILED)
                        return@Thread
                    }
                    if (!VoiceManager.isCurrent(gen)) {
                        // Fetch karte waqt naya speak aa gaya: mat
                        // bajao, aur fallback bhi mat chalao (onDone,
                        // onError nahi) warna do awazein bolengi.
                        Log.d(TAG, "speak skipped: preempted during fetch")
                        onDone()
                        return@Thread
                    }
                    Log.d(TAG, "speak ok provider=$respProvider voice=$voice rate=$rate bytes=${pcm.size}")
                    onStart()
                    playPcm16Bytes(pcm, rate, onAmplitude, gen)
                    VoiceManager.release(gen)
                    onDone()
                }
            } catch (e: Exception) {
                Log.e(TAG, "speak failed: ${e.message}")
                VoiceManager.release(gen)
                onError(Reason.FAILED)
            }
        }.start()
    }

    /**
     * Raw s16le PCM bytes bajao (server /api/tts se aate hain).
     * PiperTtsEngine.playPcm16 jesa rasta: AudioTrack stream,
     * RMS amplitude callback, stop par ruk jao.
     */
    private fun playPcm16Bytes(bytes: ByteArray, rate: Int, onAmplitude: (Float) -> Unit, gen: Long) {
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
            var bytePos = 0
            // Generation check: sirf stopRequested kaafi nahi — naya
            // speak() stopRequested dobara false kar deta hai, is liye
            // purani generation ka loop yahan bhi rukna chahiye.
            while (bytePos + 1 < bytes.size && !stopRequested && VoiceManager.isCurrent(gen)) {
                val n = minOf(chunk.size, (bytes.size - bytePos) / 2)
                var sumSq = 0.0
                for (j in 0 until n) {
                    val lo = bytes[bytePos + j * 2].toInt() and 0xFF
                    val hi = bytes[bytePos + j * 2 + 1].toInt()
                    val s = ((hi shl 8) or lo).toShort()
                    chunk[j] = s
                    sumSq += (s / 32768.0) * (s / 32768.0)
                }
                val rms = sqrt(sumSq / n).toFloat().coerceIn(0f, 1f)
                onAmplitude(rms)
                track.write(chunk, 0, n)
                bytePos += n * 2
            }
            track.stop()
        } catch (e: Exception) {
            Log.e(TAG, "playback failed: ${e.message}")
        } finally {
            try {
                track.release()
            } catch (e: Exception) {
            }
            if (audioTrack == track) audioTrack = null
        }
    }

    /** Bolna band karo (naya jawab aate hi, ya stop button se). */
    fun stop() {
        stopRequested = true
        try {
            audioTrack?.stop()
        } catch (e: Exception) {
        }
    }
}
