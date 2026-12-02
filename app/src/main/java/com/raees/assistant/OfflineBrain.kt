package com.raees.assistant

import android.content.Context
import android.os.StatFs
import android.util.Log
import net.ladenthin.llama.InferenceParameters
import net.ladenthin.llama.LlamaModel
import net.ladenthin.llama.ModelParameters
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Offline smart brain: phone par hi chhota LLM.
 *
 * Model: Qwen2.5-1.5B-Instruct Q4_K_M GGUF, lagbhag 1 GB, llama.cpp
 * Android (net.ladenthin:llama-android) se chalta hai. Model APK me
 * bundle nahi hai, pehli dafa app ke andar se download hota hai,
 * progress dikhta hai. Lite mode me LLM load nahi hota, sirf LiteBrain
 * chalta hai, jo budget phone par halka hai.
 *
 * REAL LIMITS, chhupaye nahi:
 * - Model ~1 GB download, 6 GB RAM par behtar chalega.
 * - Budget phone par jawab slow honge (kuch second se 30 second tak).
 * - Lambi baat me context chhota hai, model chhota jawab dega.
 * - Pehli dafa model load hone me 10-20 second lag sakte hain.
 * - Urdu samajhta hai lekin Roman Urdu par English se behtar nahi,
 *   is liye chhote aur saaf jawab deta hai.
 */
object OfflineBrain {

    const val MODEL_URL =
        "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf"
    const val MODEL_FILE_NAME = "qwen2.5-1.5b-instruct-q4_k_m.gguf"
    const val MODEL_SIZE_MB = 988
    private const val TAG = "RaeesBrain"

    private var llamaModel: LlamaModel? = null
    private var loading = false

    fun modelDir(context: Context): File = File(context.filesDir, "llm")

    fun modelFile(context: Context): File = File(modelDir(context), MODEL_FILE_NAME)

    fun modelExists(context: Context): Boolean {
        val file = modelFile(context)
        return file.exists() && file.length() > 500_000_000L
    }

    fun isLiteMode(context: Context): Boolean {
        val prefs = context.getSharedPreferences("raees_launcher", Context.MODE_PRIVATE)
        return prefs.getBoolean("llm_lite", false)
    }

    fun setLiteMode(context: Context, lite: Boolean) {
        context.getSharedPreferences("raees_launcher", Context.MODE_PRIVATE)
            .edit().putBoolean("llm_lite", lite).apply()
        if (lite) unload()
    }

    fun hasEnoughSpace(context: Context): Boolean {
        return try {
            val stat = StatFs(context.filesDir.absolutePath)
            val freeBytes = stat.availableBytes
            freeBytes > 1_400_000_000L
        } catch (e: Exception) {
            false
        }
    }

    /** Model download karta hai, progress 0..100. WiFi par karein. */
    fun downloadModel(context: Context, onProgress: (Int) -> Unit, onDone: (Boolean) -> Unit) {
        Thread {
            try {
                if (!hasEnoughSpace(context)) {
                    onDone(false)
                    return@Thread
                }
                val dir = modelDir(context)
                if (!dir.exists()) dir.mkdirs()
                val client = OkHttpClient.Builder()
                    .connectTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(300, TimeUnit.SECONDS)
                    .build()
                val req = Request.Builder().url(MODEL_URL).build()
                client.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) {
                        onDone(false)
                        return@Thread
                    }
                    val body = response.body ?: run { onDone(false); return@Thread }
                    val total = body.contentLength()
                    val tmpFile = File(dir, "$MODEL_FILE_NAME.tmp")
                    var readSoFar = 0L
                    FileOutputStream(tmpFile).use { out ->
                        body.byteStream().use { input ->
                            val buf = ByteArray(32768)
                            var n: Int
                            while (input.read(buf).also { n = it } != -1) {
                                out.write(buf, 0, n)
                                readSoFar += n
                                if (total > 0) onProgress(((readSoFar * 100) / total).toInt())
                            }
                        }
                    }
                    tmpFile.renameTo(modelFile(context))
                    onProgress(100)
                    onDone(modelExists(context))
                }
            } catch (e: Exception) {
                Log.e(TAG, "LLM download failed: ${e.message}")
                onDone(false)
            }
        }.start()
    }

    data class BrainReply(val text: String, val emotion: EmotionEngine.Emotion, val fromLlm: Boolean)

    /**
     * Jawab deta hai: pehle LLM agar model hai aur lite mode nahi,
     * warna LiteBrain. History chhoti rakhi jati hai, taake context
     * chhota rahe aur jawab tez aaye.
     */
    fun generateReply(
        context: Context,
        userText: String,
        history: List<Pair<String, String>>,
        onResult: (BrainReply) -> Unit
    ) {
        Thread {
            val emotion = EmotionEngine.detect(userText)
            if (!modelExists(context) || isLiteMode(context)) {
                val lite = LiteBrain.reply(context, userText, history)
                onResult(BrainReply(lite, EmotionEngine.detect(lite), false))
                return@Thread
            }
            try {
                val model = loadModel(context)
                if (model == null) {
                    val lite = LiteBrain.reply(context, userText, history)
                    onResult(BrainReply(lite, EmotionEngine.detect(lite), false))
                    return@Thread
                }
                val prompt = buildChatMlPrompt(userText, history)
                val infer = InferenceParameters(prompt)
                    .withTemperature(0.7f)
                    .withNPredict(128)
                    .withStopStrings("<|im_end|>")
                var reply = model.complete(infer).trim()
                if (reply.length > 500) reply = reply.substring(0, 500)
                if (reply.isBlank()) {
                    reply = LiteBrain.reply(context, userText, history)
                    onResult(BrainReply(reply, EmotionEngine.detect(reply), false))
                } else {
                    onResult(BrainReply(reply, EmotionEngine.detect(reply), true))
                }
            } catch (e: Exception) {
                Log.e(TAG, "LLM generate failed: ${e.message}")
                val lite = LiteBrain.reply(context, userText, history)
                onResult(BrainReply(lite, EmotionEngine.detect(lite), false))
            }
        }.start()
    }

    @Synchronized
    private fun loadModel(context: Context): LlamaModel? {
        if (llamaModel != null) return llamaModel
        if (loading) return null
        loading = true
        return try {
            val params = ModelParameters()
                .setModel(modelFile(context).absolutePath)
                .setGpuLayers(0)
            val model = LlamaModel(params)
            llamaModel = model
            model
        } catch (e: Exception) {
            Log.e(TAG, "LLM load failed: ${e.message}")
            null
        } finally {
            loading = false
        }
    }

    @Synchronized
    fun unload() {
        try {
            llamaModel?.close()
        } catch (e: Exception) {
        }
        llamaModel = null
    }

    private fun buildChatMlPrompt(userText: String, history: List<Pair<String, String>>): String {
        val sb = StringBuilder()
        sb.append("<|im_start|>system\n")
        sb.append("You are Raees, a friendly personal assistant. Reply briefly, in Roman Urdu, maximum 3 short sentences. Be helpful and human.\n")
        sb.append("<|im_end|>\n")
        val recent = history.takeLast(4)
        for ((who, text) in recent) {
            val role = if (who == "Aap") "user" else "assistant"
            sb.append("<|im_start|>$role\n$text<|im_end|>\n")
        }
        sb.append("<|im_start|>user\n$userText<|im_end|>\n")
        sb.append("<|im_start|>assistant\n")
        return sb.toString()
    }
}

/**
 * LiteBrain: bina LLM ke offline jawab. Templates + memory + waqt.
 * Halka hai, har phone par tez chalta hai, aur LLM na ho to yehi
 * offline brain hai.
 */
object LiteBrain {
    fun reply(context: Context, userText: String, history: List<Pair<String, String>>): String {
        val lower = userText.lowercase().trim()
        return when {
            lower.contains("salam") || lower.contains("hello") || lower.contains("aoa") ->
                "Walaikum salam! Main Raees hun, tayyar hun. Kya karun aapke liye?"
            lower.contains("tum kaun") || lower.contains("who are you") ->
                "Main Raees hun, aapka apna assistant, Junaid Nazeer ke liye banaya gaya."
            lower.contains("time") || lower.contains("waqt") -> {
                val now = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault())
                    .format(java.util.Date())
                "Abhi $now baj rahe hain."
            }
            lower.contains("idea") || lower.contains("video") ->
                IdeaEngine.todayIdeaText(context)
            lower.contains("shukriya") || lower.contains("thanks") ->
                "Koi baat nahi, khushi hui madad karke."
            lower.contains("kaisa") || lower.contains("kaise ho") ->
                "Main theek hun, sab systems nominal hain. Aap kaise hain?"
            else ->
                "Samajh gaya. Offline hun is liye chhota jawab de raha hun: $userText par main aapki madad kar sakta hun, bataein kya karun?"
        }
    }
}
