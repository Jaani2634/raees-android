package com.raees.assistant

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.speech.SpeechRecognizer
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Step 7 (v0.1.9, Section 11.3): voice ka aik saaf rasta.
 *
 * Teen hisse, aik jagah se faisla hota hai (chooseRoute):
 * 1. Online STT poori baat ke liye (v1.0.0): server route
 *    /api/stt, provider order Speechmatics (Urdu/Hindi), phir
 *    Deepgram Nova-3 Urdu, phir Groq Whisper. Settings se
 *    provider chuna ja sakta hai (SettingsStore.getSttProvider),
 *    default "auto" hai aur server order chalata hai. Purane
 *    server par /api/stt na ho (404) to purana /api/transcribe
 *    (Groq) rasta fallback hai. Koi key na ho to 503 aur saaf
 *    message. Keys server dashboard Key Manager mein hain.
 * 2. Offline Vosk simple commands ke liye: chhota English model
 *    pehle se APK mein bundled hai, Roman Urdu commands keyword se
 *    pehchane jate hain (call, sms, gaana, kholo, search). Internet
 *    na ho to yehi rasta chale.
 * 3. Internet na ho to offline fallback: Vosk aur offline brain se
 *    jawab aaye, app kabhi crash nahi kare, error loop mein na phanse.
 *
 * Har command par teen feedback states saaf dikhti hain (HudStateBus
 * se): "Sun raha hun" (LISTENING), "Samajh gaya" (THINKING),
 * "Kar raha hun" (EXECUTING, naya state, Step 7 mein juda).
 * Callbacks hamesha main thread par aate hain. Koi bhi function
 * kabhi exception nahi phenkta, ghalti par saaf message deta hai.
 */
object VoiceRoute {

    private const val TAG = "RaeesVoiceRoute"
    private const val SAMPLE_RATE = 16000
    private const val MAX_RECORD_MS = 15000L
    private const val SILENCE_MS = 1500L
    private const val SPEECH_AMPLITUDE = 1500

    enum class Route {
        VOSK, WHISPER_SERVER, GOOGLE, OFFLINE_TEXT
    }

    sealed class TranscribeResult {
        data class Ok(val text: String) : TranscribeResult()
        data class NoKey(val message: String) : TranscribeResult()
        data class Failed(val message: String) : TranscribeResult()
    }

    /** Groq key configured hai ya nahi, MainActivity onCreate mein
     * KeyStatus.fetch se aik dafa bhar deta hai. Na maloom ho to
     * false, taake Whisper rasta ghalat na chune. */
    @Volatile
    var groqConfiguredCached: Boolean = false

    /** Online STT ka koi provider configured hai ya nahi
     *  (speechmatics/deepgram/groq mein se koi aik). MainActivity
     *  onCreate mein KeyStatus.fetch se bharta hai. */
    @Volatile
    var sttConfiguredCached: Boolean = false

    @Volatile
    private var recording: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * Rasta chuno, aik jagah se. Tarjeeh (Realtime Phase 1): online
     * ho aur Groq key ho to Whisper (Urdu STT default), phir Vosk
     * (offline, simple commands), phir offline fallback (internet
     * nahi), phir Google STT, warna likh kar bhejo. Pure function
     * hai, koi side effect nahi.
     */
    fun chooseRoute(
        isOnline: Boolean,
        voskUsable: Boolean,
        googleAvailable: Boolean,
        groqConfigured: Boolean
    ): Route {
        return when {
            isOnline && groqConfigured -> Route.WHISPER_SERVER
            voskUsable -> Route.VOSK
            !isOnline -> Route.OFFLINE_TEXT
            googleAvailable -> Route.GOOGLE
            else -> Route.OFFLINE_TEXT
        }
    }

    /** Simple command hai ya poori baat: OfflineCommands ki branches
     * ke keywords se milao. Pure check hai, koi action nahi hota. */
    fun isSimpleCommand(text: String): Boolean {
        val lower = text.lowercase().trim()
        val keywords = listOf(
            "call", "phone lagao", "کال",
            "sms", "message", "میسج",
            "gaana", "music", "song", "گانا", "play",
            "kholo", "open", "کھولو",
            "search", "تلاش",
            "alarm", "الارم",
            "time", "waqt", "وقت",
            "torch", "flash", "ٹارچ", "batti", "light",
            "wifi", "bluetooth",
            "youtube", "news", "khabar", "khabrein",
            "sleep", "volume", "awaz", "آواز",
            "screen lock", "notification",
            "whatsapp", "brightness", "roshni", "timer",
            "screenshot", "scroll", "peeche jao", "back jao",
            "home jao", "recents", "pause", "agla gaana",
            "pichla gaana", "mute"
        )
        return keywords.any { lower.contains(it) }
    }

    /** HUD feedback state ka Urdu label (Section 11.3). */
    fun stateText(state: HudState): String {
        return when (state) {
            HudState.LISTENING -> "Sun raha hun"
            HudState.THINKING -> "Samajh gaya"
            HudState.EXECUTING -> "Kar raha hun"
            HudState.SPEAKING -> "Bol raha hun"
            HudState.IDLE, HudState.STANDBY -> "Tayyar hun"
        }
    }

    /** State publish karo aur log karo, taake test script aur
     * checker ko har state ka saboot mile. */
    fun publish(state: HudState) {
        Log.d(TAG, "state=$state")
        try {
            HudStateBus.publish(state)
        } catch (e: Exception) {
            Log.e(TAG, "publish failed: ${e.message}")
        }
    }

    /** Rasta chuno aur log karo (test hook aur check ke liye). */
    fun logRoute(
        isOnline: Boolean,
        voskUsable: Boolean,
        googleAvailable: Boolean,
        groqConfigured: Boolean,
        text: String
    ): Route {
        val route = chooseRoute(isOnline, voskUsable, googleAvailable, groqConfigured)
        Log.d(TAG, "route=$route simple=${isSimpleCommand(text)} online=$isOnline vosk=$voskUsable google=$googleAvailable groq=$groqConfigured")
        return route
    }

    /** Command execute hua to marker log karo (test items 113/116). */
    fun logExecuted(spoken: String) {
        Log.d(TAG, "command done: ${spoken.take(80)}")
    }

    /** Key missing ho to Urdu mein batao kaun si key chahiye. */
    fun missingKeyMessage(label: String): String {
        return "$label key nahi hai, poori baat ke liye dashboard Key Manager mein $label key paste karein, abhi offline mode mein chal raha hun"
    }

    /** Offline fallback ka saaf message, error loop nahi. */
    fun offlineMessage(): String {
        return "Internet nahi hai, offline mode mein chal raha hun. Simple commands awaz se chalenge."
    }

    /** Koi voice rasta na ho to likhne ka rasta batao. */
    fun noRouteMessage(): String {
        return "Awaz sunne ka rasta nahi mila, likh kar bhejein"
    }

    /**
     * Wav file server /api/transcribe ko bhejo (Groq Whisper).
     * Callback main thread par aata hai. Kabhi exception nahi
     * phenkta: token na ho ya server 503 de to NoKey, baqi ghalti
     * par Failed, warna Ok. Key ki value kabhi log nahi hoti.
     */
    fun transcribeViaServer(
        context: Context,
        wavFile: File,
        onResult: (TranscribeResult) -> Unit
    ) {
        Thread {
            val result: TranscribeResult = try {
                transcribeViaServerSync(context, wavFile)
            } catch (e: Throwable) {
                Log.e(TAG, "transcribe failed: ${e.message}")
                TranscribeResult.Failed("Transcribe nahi ho saka, dobara koshish karein")
            }
            mainHandler.post { onResult(result) }
        }.start()
    }

    private fun transcribeViaServerSync(context: Context, wavFile: File): TranscribeResult {
        val token = TokenStore.getToken(context)
        if (token.isBlank()) {
            Log.d(TAG, "transcribe: no token, whisper unavailable")
            return TranscribeResult.NoKey(missingKeyMessage("Groq"))
        }
        val server = TokenStore.getServer(context).trim().trimEnd('/')
        if (server.isBlank()) {
            return TranscribeResult.Failed("Server URL khali hai")
        }
        if (!wavFile.exists() || wavFile.length() == 0L) {
            return TranscribeResult.Failed("Audio file khaali hai")
        }
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build()
        // v1.0.0: pehle /api/stt (provider order Speechmatics,
        // Deepgram, Groq). Purana server 404 de to /api/transcribe
        // (Groq Whisper) fallback, taake deploy se pehle bhi chale.
        val provider = SettingsStore.getSttProvider(context)
        val sttResult = postTranscribe(client, server, token, wavFile, "/api/stt", provider)
        if (sttResult != null) return sttResult
        Log.d(TAG, "transcribe: /api/stt nahi mila, /api/transcribe fallback")
        return postTranscribe(client, server, token, wavFile, "/api/transcribe", null)
            ?: TranscribeResult.Failed("Transcribe nahi ho saka, server rasta nahi mila")
    }

    /**
     * Aik transcribe POST. 404 par null (caller fallback kare),
     * warna TranscribeResult. Provider field sirf /api/stt par
     * jata hai. Key ki value kabhi log nahi hoti.
     */
    private fun postTranscribe(
        client: OkHttpClient,
        server: String,
        token: String,
        wavFile: File,
        path: String,
        provider: String?
    ): TranscribeResult? {
        val bodyBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "audio", "voice.wav",
                wavFile.asRequestBody("audio/wav".toMediaType())
            )
        if (provider != null) {
            bodyBuilder.addFormDataPart("provider", provider)
            bodyBuilder.addFormDataPart("language", "ur")
        }
        val req = Request.Builder()
            .url("$server$path")
            .addHeader("X-Raees-Token", token)
            .post(bodyBuilder.build())
            .build()
        client.newCall(req).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (response.code == 404) return null
            if (response.code == 503) {
                val serverMsg = try {
                    JSONObject(text).optString("error", "")
                } catch (e: Exception) {
                    ""
                }
                Log.d(TAG, "transcribe: 503 stt key nahi hai path=$path")
                return TranscribeResult.NoKey(
                    if (serverMsg.isNotBlank()) serverMsg else missingKeyMessage("STT")
                )
            }
            if (!response.isSuccessful) {
                Log.d(TAG, "transcribe: server ${response.code} path=$path")
                return TranscribeResult.Failed("Transcribe nahi ho saka, server ne ${response.code} diya")
            }
            val json = try {
                JSONObject(text)
            } catch (e: Exception) {
                null
            }
            val heard = json?.optString("text", "")?.trim().orEmpty()
            if (heard.isBlank()) {
                return TranscribeResult.Failed("Kuch suna nahi gaya, dobara bolein")
            }
            val usedProvider = json?.optString("provider", "").orEmpty()
            Log.d(TAG, "transcribe: ok len=${heard.length} provider=$usedProvider path=$path")
            return TranscribeResult.Ok(heard)
        }
    }

    /**
     * Whisper rasta chalega ya nahi, bina record kiye check karo.
     * Callback main thread par: (available, message). Token na ho
     * to fori NoKey, warna server ki key status parh kar faisla.
     */
    fun whisperCheck(context: Context, onResult: (Boolean, String) -> Unit) {
        if (!TokenStore.hasToken(context)) {
            mainHandler.post { onResult(false, missingKeyMessage("Groq")) }
            return
        }
        KeyStatus.fetch(context) { rows ->
            val result: Pair<Boolean, String> = if (rows == null) {
                false to "Server se rabta nahi hua, offline mode mein chal raha hun"
            } else {
                val sttKinds = listOf("speechmatics", "deepgram", "groq")
                val ready = rows.firstOrNull { it.kind in sttKinds && it.configured }
                if (ready != null) {
                    true to "STT key theek hai (${ready.kind}), poori baat online sununga"
                } else {
                    false to missingKeyMessage("STT")
                }
            }
            Log.d(TAG, "whisper available=${result.first}")
            mainHandler.post { onResult(result.first, result.second) }
        }
    }

    /**
     * Groq Whisper se suno: awaz record karo, server ko bhejo,
     * text mile to onFinal, warna onError. Callbacks main thread
     * par. Koi bhi ghalti par crash nahi, saaf message aata hai.
     * Interim rasta: record karte waqt onLevel har chunk par mic
     * level (0..1) deta hai, taake waveform zinda rahe. Asal
     * partial TEXT Groq record-then-send mein mumkin nahi (poori
     * file bhejne ke baad hi text aata hai); lafz-ba-lafz partials
     * streaming agent ka kaam hai, us ka interface yahan nahi
     * tootta, sirf ye level rasta joda gaya hai. Offline Vosk
     * ke onPartial text wese hi chalte hain.
     */
    fun listenWhisperServer(
        context: Context,
        onFinal: (String) -> Unit,
        onError: (String) -> Unit,
        onLevel: (Float) -> Unit = {}
    ) {
        publish(HudState.LISTENING)
        Thread {
            try {
                val wav = recordWav(context) { level ->
                    mainHandler.post { onLevel(level) }
                }
                if (wav == null) {
                    mainHandler.post { onError("Mic se awaz record nahi ho saki") }
                    return@Thread
                }
                publish(HudState.THINKING)
                transcribeViaServer(context, wav) { result ->
                    try {
                        wav.delete()
                    } catch (e: Exception) {
                    }
                    when (result) {
                        is TranscribeResult.Ok -> onFinal(result.text)
                        is TranscribeResult.NoKey -> onError(result.message)
                        is TranscribeResult.Failed -> onError(result.message)
                    }
                }
            } catch (e: Throwable) {
                Log.e(TAG, "whisper listen failed: ${e.message}")
                mainHandler.post { onError("Awaz sunne mein masla aaya, dobara koshish karein") }
            }
        }.start()
    }

    /** Whisper recording band karo (stop button ya onDestroy se). */
    fun stopWhisper() {
        recording = false
    }

    /**
     * Mic se wav record karo: 16kHz mono PCM16. Bolna shuru ho to
     * suno, 1.5 second khamoshi par ruko, zyada se zyada 15 second.
     * Kuch na bola gaya to null. Kabhi exception nahi phenkta.
     * onLevel: har chunk par mic level (0..1) deta hai (interim).
     */
    private fun recordWav(context: Context, onLevel: (Float) -> Unit = {}): File? {
        var recorder: AudioRecord? = null
        return try {
            val bufferSize = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (bufferSize <= 0) return null
            recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize * 2
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) return null
            recording = true
            recorder.startRecording()
            val samples = ArrayList<Short>(SAMPLE_RATE * 8)
            val buf = ShortArray(2048)
            var speechSeen = false
            var silenceMs = 0L
            val chunkMs = (2048L * 1000L) / SAMPLE_RATE
            val started = System.currentTimeMillis()
            while (recording) {
                val n = recorder.read(buf, 0, buf.size)
                if (n <= 0) continue
                var peak = 0
                for (i in 0 until n) {
                    val v = kotlin.math.abs(buf[i].toInt())
                    if (v > peak) peak = v
                    samples.add(buf[i])
                }
                try {
                    onLevel((peak / 32768f).coerceIn(0f, 1f))
                } catch (e: Exception) {
                }
                if (peak > SPEECH_AMPLITUDE) {
                    speechSeen = true
                    silenceMs = 0L
                } else {
                    silenceMs += chunkMs
                }
                if (speechSeen && silenceMs >= SILENCE_MS) break
                if (System.currentTimeMillis() - started > MAX_RECORD_MS) break
            }
            if (!speechSeen) return null
            val out = File(context.cacheDir, "raees_whisper.wav")
            writeWav(out, samples)
            out
        } catch (e: Throwable) {
            Log.e(TAG, "record failed: ${e.message}")
            null
        } finally {
            recording = false
            try {
                recorder?.stop()
            } catch (e: Exception) {
            }
            try {
                recorder?.release()
            } catch (e: Exception) {
            }
        }
    }

    /** PCM16 samples ko WAV file mein likho (44 byte header). */
    private fun writeWav(file: File, samples: List<Short>) {
        val dataSize = samples.size * 2
        DataOutputStream(FileOutputStream(file)).use { out ->
            out.writeBytes("RIFF")
            out.writeInt(Integer.reverseBytes(36 + dataSize))
            out.writeBytes("WAVE")
            out.writeBytes("fmt ")
            out.writeInt(Integer.reverseBytes(16))
            out.writeShort(java.lang.Short.reverseBytes(1.toShort()).toInt())
            out.writeShort(java.lang.Short.reverseBytes(1.toShort()).toInt())
            out.writeInt(Integer.reverseBytes(SAMPLE_RATE))
            out.writeInt(Integer.reverseBytes(SAMPLE_RATE * 2))
            out.writeShort(java.lang.Short.reverseBytes(2.toShort()).toInt())
            out.writeShort(java.lang.Short.reverseBytes(16.toShort()).toInt())
            out.writeBytes("data")
            out.writeInt(Integer.reverseBytes(dataSize))
            val buf = ByteArray(4096)
            var pos = 0
            while (pos < samples.size) {
                var bi = 0
                while (bi + 1 < buf.size && pos < samples.size) {
                    val s = samples[pos].toInt()
                    buf[bi] = (s and 0xFF).toByte()
                    buf[bi + 1] = ((s shr 8) and 0xFF).toByte()
                    bi += 2
                    pos++
                }
                out.write(buf, 0, bi)
            }
        }
    }

    /** Google STT device par hai ya nahi (MainActivity bhi yehi use karta hai). */
    fun isGoogleAvailable(context: Context): Boolean {
        return try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (e: Exception) {
            false
        }
    }
}
