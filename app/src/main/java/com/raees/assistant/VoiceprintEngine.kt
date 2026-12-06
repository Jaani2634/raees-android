package com.raees.assistant

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Voice pehchan: user apni awaz enroll karta hai (3 dafa "Raees" bole),
 * app voiceprint save karti hai aur sensitive kaam se pehle awaz match
 * karti hai.
 *
 * HONEST NOTE, zaroor parhein: ye bank-grade verification NAHI hai.
 * Ye ek simple on-device voiceprint check hai. Awaaz badal sakti hai
 * (sardi, shor, mic), is liye kabhi kabhi owner ki awaz bhi reject ho
 * sakti hai, aur achhi mimic ya recording se dhoka bhi ho sakta hai.
 * Is liye sensitive kaam ke liye PIN backup hamesha rehta hai, aur
 * paise wala kaam is se kabhi allow nahi hota.
 *
 * Tareeqa:
 * 1. Vosk speaker model (vosk-model-spk-0.4, 13 MB) se 128-dim
 *    x-vector nikalta hai, enrollment me 3 samples ka mean save hota
 *    hai, verify me cosine similarity check hoti hai (threshold 0.80).
 * 2. Agar speaker model maujood na ho ya vosk-android me SpeakerModel
 *    class na mile to acoustic fallback chalta hai: pitch, energy,
 *    zero-crossing rate aur spectral centroid. Ye kamzor hai, is liye
 *    us par sirf basic gate lagta hai aur README me saaf likha hai.
 *
 * Voiceprint sirf is phone par encrypted save hota hai, server par
 * kabhi nahi jata, backup me bhi nahi jata.
 */
object VoiceprintEngine {

    private const val TAG = "RaeesVoiceprint"
    private const val SAMPLE_RATE = 16000
    private const val RECORD_MS = 3000
    private const val SPK_MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-spk-0.4.zip"
    private const val SPK_DIR_NAME = "vosk-model-spk-0.4"
    private const val SPK_THRESHOLD = 0.80
    private const val ACOUSTIC_THRESHOLD = 0.25

    private const val PREFS = "raees_voiceprint"
    private const val KEY_MODE = "mode"
    private const val KEY_VECTOR = "vector"
    private const val KEY_ENROLLED = "enrolled"

    sealed class VerifyResult {
        object Match : VerifyResult()
        object NoMatch : VerifyResult()
        object NoModel : VerifyResult()
        object NotEnrolled : VerifyResult()
        data class Error(val message: String) : VerifyResult()
    }

    private fun prefs(context: Context) =
        EncryptedSharedPreferences.create(
            context, PREFS,
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )

    fun isEnrolled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENROLLED, false)

    fun spkModelDir(context: Context): File = File(context.filesDir, SPK_DIR_NAME)

    fun spkModelExists(context: Context): Boolean {
        val dir = spkModelDir(context)
        return dir.exists() && File(dir, "am").exists()
    }

    /** Vosk SpeakerModel class is build me hai ya nahi, ye check karta hai. */
    fun spkSupported(): Boolean {
        return try {
            Class.forName("org.vosk.SpeakerModel")
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Speaker model (13 MB) download karta hai. */
    fun downloadSpkModel(context: Context, onProgress: (Int) -> Unit, onDone: (Boolean) -> Unit) {
        Thread {
            try {
                val client = okhttp3.OkHttpClient.Builder()
                    .connectTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(120, TimeUnit.SECONDS)
                    .build()
                val req = okhttp3.Request.Builder().url(SPK_MODEL_URL).build()
                client.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) {
                        onDone(false)
                        return@Thread
                    }
                    val body = response.body ?: run { onDone(false); return@Thread }
                    val total = body.contentLength()
                    val tmpZip = File(context.cacheDir, "vosk-spk.zip")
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
                    java.util.zip.ZipInputStream(tmpZip.inputStream()).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            val outFile = File(context.filesDir, entry.name)
                            if (entry.isDirectory) outFile.mkdirs()
                            else {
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
                    tmpZip.delete()
                    onProgress(100)
                    onDone(spkModelExists(context))
                }
            } catch (e: Exception) {
                Log.e(TAG, "Spk download failed: ${e.message}")
                onDone(false)
            }
        }.start()
    }

    /**
     * Enrollment: 3 dafa "Raees" bolein. Har sample ke baad status
     * callback aata hai ("Sample 1 ho gaya..."). Teeno ka mean save hota hai.
     */
    fun enroll(context: Context, onStatus: (String) -> Unit, onDone: (Boolean, String) -> Unit) {
        Thread {
            try {
                val vectors = mutableListOf<FloatArray>()
                val features = mutableListOf<FloatArray>()
                for (i in 1..3) {
                    onStatus("Sample $i: Raees bolein")
                    val pcm = recordSample() ?: run {
                        onDone(false, "Mic se record nahi ho saka")
                        return@Thread
                    }
                    val spk = extractSpkVector(context, pcm)
                    if (spk != null) vectors.add(spk)
                    features.add(acousticFeatures(pcm))
                    onStatus("Sample $i ho gaya")
                }
                if (vectors.isNotEmpty()) {
                    val mean = meanVector(vectors)
                    saveVector(context, "spk", mean)
                    onDone(true, "Awaz enroll ho gayi (speaker model)")
                } else if (features.isNotEmpty()) {
                    val mean = meanVector(features)
                    saveVector(context, "acoustic", mean)
                    onDone(true, "Awaz enroll ho gayi (basic check, speaker model nahi mila)")
                } else {
                    onDone(false, "Awaz save nahi ho saki")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Enroll failed: ${e.message}")
                onDone(false, "Enroll nahi ho saka: ${e.message}")
            }
        }.start()
    }

    /** Aik sample record karke enrolled awaz se match karta hai. */
    fun verify(context: Context, onDone: (VerifyResult) -> Unit) {
        Thread {
            try {
                if (!isEnrolled(context)) {
                    onDone(VerifyResult.NotEnrolled)
                    return@Thread
                }
                val stored = loadVector(context) ?: run {
                    onDone(VerifyResult.NotEnrolled)
                    return@Thread
                }
                val (mode, vector) = stored
                val pcm = recordSample() ?: run {
                    onDone(VerifyResult.Error("Mic se record nahi ho saka"))
                    return@Thread
                }
                if (mode == "spk") {
                    val spk = extractSpkVector(context, pcm)
                    if (spk == null) {
                        onDone(VerifyResult.NoModel)
                        return@Thread
                    }
                    val sim = cosineSimilarity(spk, vector)
                    Log.d(TAG, "Spk similarity=$sim")
                    onDone(if (sim >= SPK_THRESHOLD) VerifyResult.Match else VerifyResult.NoMatch)
                } else {
                    val feat = acousticFeatures(pcm)
                    val dist = euclideanDistance(feat, vector)
                    Log.d(TAG, "Acoustic distance=$dist")
                    onDone(if (dist <= ACOUSTIC_THRESHOLD) VerifyResult.Match else VerifyResult.NoMatch)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Verify failed: ${e.message}")
                onDone(VerifyResult.Error(e.message ?: "Verify nahi ho saka"))
            }
        }.start()
    }

    fun clearEnrollment(context: Context) {
        prefs(context).edit().clear().apply()
    }

    private fun recordSample(): ShortArray? {
        val bufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize * 2
        )
        return try {
            recorder.startRecording()
            val total = SAMPLE_RATE * RECORD_MS / 1000
            val pcm = ShortArray(total)
            var read = 0
            while (read < total) {
                val n = recorder.read(pcm, read, total - read)
                if (n <= 0) break
                read += n
            }
            pcm.copyOf(read)
        } catch (e: Exception) {
            Log.e(TAG, "Record failed: ${e.message}")
            null
        } finally {
            try { recorder.stop() } catch (e: Exception) { }
            try { recorder.release() } catch (e: Exception) { }
        }
    }

    /** Vosk speaker model se 128-dim x-vector nikalta hai. */
    private fun extractSpkVector(context: Context, pcm: ShortArray): FloatArray? {
        if (!spkSupported() || !spkModelExists(context)) return null
        if (!NativeSupport.isNativeSupported) {
            // x86_64: Vosk SpeakerModel native load SIGILL dega; acoustic
            // fallback chale, kabhi Model()/SpeakerModel() na banao.
            Log.d(TAG, "x86_64 par Vosk SpeakerModel skip, acoustic fallback")
            return null
        }
        val helper = VoskHelper(context)
        if (!helper.modelExists()) return null
        return try {
            val model = Model(helper.modelDir().absolutePath)
            val spkModel = org.vosk.SpeakerModel(spkModelDir(context).absolutePath)
            val recognizer = Recognizer(model, SAMPLE_RATE.toFloat(), spkModel)
            try {
                var offset = 0
                while (offset < pcm.size) {
                    val chunk = minOf(4096, pcm.size - offset)
                    recognizer.acceptWaveForm(pcm.copyOfRange(offset, offset + chunk), chunk)
                    offset += chunk
                }
                val result = JSONObject(recognizer.finalResult)
                val arr = result.optJSONArray("spk") ?: return null
                FloatArray(arr.length()) { arr.optDouble(it).toFloat() }
            } finally {
                recognizer.close()
                spkModel.close()
                model.close()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Spk extract failed: ${e.message}")
            null
        }
    }

    /** Simple acoustic features: pitch, energy, zero-crossing, spectral centroid. */
    fun acousticFeatures(pcm: ShortArray): FloatArray {
        val frameSize = 400
        var pitchSum = 0.0
        var pitchCount = 0
        var energySum = 0.0
        var zcrSum = 0.0
        var centroidSum = 0.0
        var frames = 0
        var offset = 0
        while (offset + frameSize <= pcm.size) {
            val frame = pcm.copyOfRange(offset, offset + frameSize)
            var energy = 0.0
            var zcr = 0
            for (i in frame.indices) {
                val v = frame[i] / 32768.0
                energy += v * v
                if (i > 0 && (frame[i] > 0) != (frame[i - 1] > 0)) zcr++
            }
            energy = sqrt(energy / frameSize)
            energySum += energy
            zcrSum += zcr.toDouble() / frameSize
            if (energy > 0.02) {
                val pitch = estimatePitch(frame)
                if (pitch in 80.0..400.0) {
                    pitchSum += pitch
                    pitchCount++
                }
            }
            centroidSum += spectralCentroid(frame)
            frames++
            offset += frameSize
        }
        if (frames == 0) return floatArrayOf(0f, 0f, 0f, 0f)
        val meanPitch = if (pitchCount > 0) pitchSum / pitchCount else 0.0
        return floatArrayOf(
            (meanPitch / 200.0).toFloat(),
            (energySum / frames * 10.0).toFloat(),
            (zcrSum / frames * 10.0).toFloat(),
            (centroidSum / frames / 4000.0).toFloat()
        )
    }

    private fun estimatePitch(frame: ShortArray): Double {
        var bestLag = 0
        var bestCorr = 0.0
        for (lag in 40..200) {
            var corr = 0.0
            for (i in 0 until frame.size - lag) {
                corr += frame[i] * frame[i + lag]
            }
            if (corr > bestCorr) {
                bestCorr = corr
                bestLag = lag
            }
        }
        if (bestLag == 0 || bestCorr <= 0) return 0.0
        return SAMPLE_RATE.toDouble() / bestLag
    }

    private fun spectralCentroid(frame: ShortArray): Double {
        val n = 256
        var magSum = 0.0
        var weightedSum = 0.0
        for (k in 1 until n / 2) {
            var re = 0.0
            var im = 0.0
            for (i in 0 until n) {
                val angle = 2 * Math.PI * k * i / n
                val v = frame[i] / 32768.0
                re += v * kotlin.math.cos(angle)
                im -= v * kotlin.math.sin(angle)
            }
            val mag = sqrt(re * re + im * im)
            magSum += mag
            weightedSum += k * mag
        }
        if (magSum <= 0) return 0.0
        return weightedSum / magSum * SAMPLE_RATE / n
    }

    private fun meanVector(vectors: List<FloatArray>): FloatArray {
        val len = vectors[0].size
        val mean = FloatArray(len)
        for (v in vectors) {
            for (i in 0 until len) mean[i] += v[i] / vectors.size
        }
        return mean
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Double {
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        if (na <= 0 || nb <= 0) return 0.0
        return dot / (sqrt(na) * sqrt(nb))
    }

    private fun euclideanDistance(a: FloatArray, b: FloatArray): Double {
        var sum = 0.0
        for (i in a.indices) {
            val d = a[i] - b[i]
            sum += d * d
        }
        return sqrt(sum)
    }

    private fun saveVector(context: Context, mode: String, vector: FloatArray) {
        val bytes = ByteBuffer.allocate(vector.size * 4)
            .order(ByteOrder.LITTLE_ENDIAN).apply {
                for (f in vector) putFloat(f)
            }.array()
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        prefs(context).edit()
            .putString(KEY_MODE, mode)
            .putString(KEY_VECTOR, encoded)
            .putBoolean(KEY_ENROLLED, true)
            .apply()
    }

    private fun loadVector(context: Context): Pair<String, FloatArray>? {
        val mode = prefs(context).getString(KEY_MODE, null) ?: return null
        val encoded = prefs(context).getString(KEY_VECTOR, null) ?: return null
        return try {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val vector = FloatArray(bytes.size / 4) { buf.float }
            mode to vector
        } catch (e: Exception) {
            null
        }
    }
}
