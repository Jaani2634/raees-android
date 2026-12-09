package com.raees.assistant

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * Vosk offline speech recognition.
 *
 * Sach ye hai: offline Urdu ka chhota model Vosk par maujood nahi hai.
 * Is liye offline mode me chhota English model (vosk-model-small-en-us-0.15,
 * lagbhag 40 MB) use hota hai. v0.2.0 se ye model APK me BUNDLED NAHI
 * hai (base APK halka rahe): pehli dafa PacksManager se WiFi par
 * download hota hai, ya seedha URL se (downloadFromUrl). Asset ho
 * (purana build) to asset se nikal aata hai. Roman Urdu commands
 * keyword se pehchane jate hain, jaise call, sms, gaana, kholo, search.
 *
 * Wake word: keyword spotting grammar ["raees", "[unk]"] se hota hai,
 * sirf tab jab model tayyar ho. Bina model ke hamesha sunna
 * kaam nahi karta, aur app ye saaf batata hai.
 */
class VoskHelper(private val context: Context) {

    companion object {
        const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
        const val MODEL_DIR_NAME = "vosk-model-small-en-us-0.15"
        private const val SAMPLE_RATE = 16000
        private const val TAG = "RaeesVosk"

        // x86 skip ka log aik dafa: modelExists() har voice session par
        // chalta hai, har dafa log likhna spam hoga.
        @Volatile
        private var x86SkipLogged = false
    }

    interface Listener {
        fun onPartial(text: String, level: Float)
        fun onFinal(text: String)
        fun onError(message: String)
    }

    private var model: Model? = null
    private var listening = false
    private var listenThread: Thread? = null
    // Stage 2 VAD: set ho to khamoshi par sunna khud ruk jata hai.
    private var vadHelper: VadHelper? = null

    fun setVadHelper(helper: VadHelper?) {
        vadHelper = helper
    }

    fun modelDir(): File = File(context.filesDir, VoiceLanguages.getOfflineModel(context).zipName)

    fun currentOfflineLanguage(): String = VoiceLanguages.getOfflineModel(context).code

    fun modelExists(): Boolean {
        val dir = modelDir()
        return dir.exists() && File(dir, "am").exists() && File(dir, "conf").exists()
    }

    /**
     * Vosk chal sakta hai ya nahi: model files hon AUR device ka ABI
     * bundled native libs (arm64-v8a / armeabi-v7a) se mile. x86_64
     * emulator par model files maujood hain lekin libvosk sirf arm ke
     * liye hai — Houdini translation se load ho kar SIGILL (signal 4)
     * se process marta hai, Java catch is ko pakar nahi sakta (run #98).
     * Is liye x86 par false: caller Google STT ya "no model" rasta le.
     * Asal phone (arm64) par wese hi true rehta hai. modelExists()
     * storage ka sach rehta hai (files hain ya nahi), taake download /
     * extract rasta ghalat na ho.
     */
    fun isVoskUsable(): Boolean {
        if (!NativeSupport.isNativeSupported) {
            if (!x86SkipLogged) {
                x86SkipLogged = true
                Log.d(TAG, "x86_64 par native Vosk skip, isVoskUsable=false")
            }
            return false
        }
        return modelExists()
    }

    private fun loadModel(): Boolean {
        if (model != null) return true
        if (!NativeSupport.isNativeSupported) {
            // x86_64: Model() native lib load karega jo SIGILL se marega.
            // Yahan tak pahuncha hi nahi hona chahiye (isVoskUsable
            // pehle hi false deta hai), lekin defense in depth: kabhi
            // Model() na chalao, false do, HUD zinda rahe.
            Log.d(TAG, "x86_64 par native Vosk skip")
            return false
        }
        if (!modelExists()) return false
        return try {
            model = Model(modelDir().absolutePath)
            true
        } catch (e: Throwable) {
            // Native lib na ho (masalan x86_64 emulator, APK mein sirf
            // arm64-v8a + armeabi-v7a hain) to Model() par
            // UnsatisfiedLinkError aata hai, jo Error hai, Exception
            // nahi. Is liye Throwable pakro: model na ho to crash
            // nahi, listener ko onError mile aur HUD par message dikhe.
            Log.e(TAG, "Model load failed: ${e.message}")
            false
        }
    }

    /**
     * Offline language badlo: ek waqt me ek model rehta hai. Naya model
     * download hone se pehle purana model delete ho jata hai, taake
     * phone ki jagah na bhare. Urdu/Punjabi ka model maujood nahi hai,
     * is liye wo list me hain hi nahi.
     */
    fun switchOfflineLanguage(langCode: String, onProgress: (Int) -> Unit, onDone: (Boolean) -> Unit) {
        val target = VoiceLanguages.OFFLINE_MODELS.firstOrNull { it.code == langCode } ?: return onDone(false)
        VoiceLanguages.setOfflineModel(context, langCode)
        model = null
        Thread {
            try {
                // Sirf wo model dirs delete hon jo target se alag hain.
                // Urdu/Punjabi/Saraiki aik hi Farsi model share karte hain,
                // is liye un ka dir delete nahi hona chahiye.
                for (m in VoiceLanguages.OFFLINE_MODELS) {
                    if (m.zipName != target.zipName) {
                        File(context.filesDir, m.zipName).deleteRecursively()
                    }
                }
            } catch (e: Exception) {
            }
            downloadFromUrl(target.url, onProgress, onDone)
        }.start()
    }

    /** Model download karta hai, progress 0..100 callback me deta hai.
     *  v0.2.0 on-demand: pehle asset ya PacksManager download se nikalo
     *  (ensureVosk dono dekhta hai), warna URL se download karo. */
    fun downloadModel(onProgress: (Int) -> Unit, onDone: (Boolean) -> Unit) {
        Thread {
            onProgress(50)
            val ok = BundledPacks.ensureVosk(context)
            onProgress(100)
            if (ok && modelExists()) {
                onDone(true)
                return@Thread
            }
            downloadFromUrl(VoiceLanguages.getOfflineModel(context).url, onProgress, onDone)
        }.start()
    }

    private fun downloadFromUrl(url: String, onProgress: (Int) -> Unit, onDone: (Boolean) -> Unit) {
        Thread {
            try {
                val client = OkHttpClient.Builder()
                    .connectTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(120, TimeUnit.SECONDS)
                    .build()
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) {
                        onDone(false)
                        return@Thread
                    }
                    val body = response.body ?: run { onDone(false); return@Thread }
                    val total = body.contentLength()
                    val tmpZip = File(context.cacheDir, "vosk-model.zip")
                    var readSoFar = 0L
                    FileOutputStream(tmpZip).use { out ->
                        body.byteStream().use { input ->
                            val buf = ByteArray(8192)
                            var n: Int
                            while (input.read(buf).also { n = it } != -1) {
                                out.write(buf, 0, n)
                                readSoFar += n
                                if (total > 0) onProgress(((readSoFar * 100) / total).toInt())
                            }
                        }
                    }
                    unzip(tmpZip, context.filesDir)
                    tmpZip.delete()
                    onProgress(100)
                    onDone(modelExists())
                }
            } catch (e: Exception) {
                Log.e(TAG, "Model download failed: ${e.message}")
                onDone(false)
            }
        }.start()
    }

    private fun unzip(zipFile: File, targetDir: File) {
        ZipInputStream(zipFile.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val outFile = File(targetDir, entry.name)
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { out ->
                        val buf = ByteArray(8192)
                        var n: Int
                        while (zis.read(buf).also { n = it } != -1) out.write(buf, 0, n)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    /**
     * Aik command sunta hai. keywordMode true ho to sirf "raees" wake word
     * sunta hai, false ho to poori baat sunta hai.
     */
    fun startListening(keywordMode: Boolean, listener: Listener) {
        if (listening) return
        Log.d(TAG, "RaeesCoreTap: startListening keyword=$keywordMode")
        if (!NativeSupport.isNativeSupported) {
            // x86_64: listen thread mein Recognizer() bhi native lib
            // mangta hai — SIGILL se process marta hai. Is liye sunna
            // shuru hi na karo, Urdu message do, HUD zinda rahe.
            Log.d(TAG, "x86_64 par native Vosk skip, onError bhej raha hun")
            listener.onError("Offline model is device par nahi chal sakta")
            return
        }
        if (!loadModel()) {
            Log.d(TAG, "RaeesCoreTap: loadModel false, onError bhej raha hun")
            listener.onError("Offline model nahi hai")
            return
        }
        Log.d(TAG, "RaeesCoreTap: loadModel ok, listen thread shuru")
        listening = true
        if (!keywordMode) {
            try {
                vadHelper?.reset()
            } catch (e: Exception) {
            }
        }
        listenThread = Thread {
            var recognizer: Recognizer? = null
            var recorder: AudioRecord? = null
            try {
                val currentModel = model ?: return@Thread
                recognizer = if (keywordMode) {
                    Recognizer(currentModel, SAMPLE_RATE.toFloat(), "[\"raees\", \"[unk]\"]")
                } else {
                    Recognizer(currentModel, SAMPLE_RATE.toFloat())
                }
                recognizer.setWords(true)
                recognizer.setPartialWords(true)
                val bufferSize = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize * 2
                )
                recorder.startRecording()
                val buffer = ShortArray(4096)
                while (listening) {
                    val n = recorder.read(buffer, 0, buffer.size)
                    if (n <= 0) continue
                    var level = 0f
                    for (i in 0 until n) {
                        val v = kotlin.math.abs(buffer[i].toInt()) / 32768f
                        if (v > level) level = v
                    }
                    if (recognizer.acceptWaveForm(buffer, n)) {
                        val text = JSONObject(recognizer.result).optString("text", "").trim()
                        if (text.isNotEmpty()) {
                            listener.onFinal(text)
                            if (!keywordMode) break
                        }
                    } else {
                        val partial = JSONObject(recognizer.partialResult).optString("partial", "").trim()
                        if (partial.isNotEmpty()) listener.onPartial(partial, level)
                    }
                    // Stage 2 VAD (sirf full mode me): khamoshi par sunna
                    // khud ruk jaye, Vosk ka final result le kar.
                    if (!keywordMode) {
                        when (vadHelper?.onAudio(buffer, n)) {
                            VadHelper.Result.ENDPOINT -> {
                                val text = try {
                                    JSONObject(recognizer.finalResult).optString("text", "").trim()
                                } catch (e: Exception) {
                                    ""
                                }
                                listener.onFinal(text)
                                break
                            }
                            VadHelper.Result.NO_SPEECH_TIMEOUT -> {
                                listener.onError("Kuch suna nahi gaya")
                                break
                            }
                            else -> {}
                        }
                    }
                }
            } catch (e: Throwable) {
                // Recognizer banana ya acceptWaveform bhi native lib mangta
                // hai; x86_64 emulator par lib nahi, is liye Error bhi aa
                // sakta hai (Exception nahi). Throwable pakro, warna
                // listen thread ka uncaught Error poora process maar deta hai.
                Log.e(TAG, "Listen failed: ${e.message}")
                listener.onError(e.message ?: "Mic error")
            } finally {
                try { recorder?.stop() } catch (e: Exception) { }
                try { recorder?.release() } catch (e: Exception) { }
                recognizer?.close()
                listening = false
            }
        }
        listenThread?.start()
    }

    fun stopListening() {
        listening = false
        listenThread?.join(1000)
        listenThread = null
    }
}
