package com.raees.assistant

import android.content.Context
import android.os.StatFs
import android.util.Log
import net.ladenthin.llama.parameters.InferenceParameters
import net.ladenthin.llama.LlamaModel
import net.ladenthin.llama.parameters.ModelParameters
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Offline smart brain: phone par hi chhota LLM.
 *
 * Model: Qwen2.5-1.5B-Instruct Q4_K_M GGUF, lagbhag 1.1 GB, llama.cpp
 * Android (net.ladenthin:llama-android) se chalta hai.
 *
 * v0.1.7 bundle: FULL build me model APK me hota hai (GitHub Actions
 * build waqt HuggingFace se download karke assets/llama me daalta hai,
 * repo me commit nahi hota). Pehli dafa filesDir me copy hota hai,
 * phir load hota hai. TEST build (emulator) me model nahi hota,
 * wahan LiteBrain chalta hai aur in-app download fallback hai.
 *
 * REAL LIMITS, chhupaye nahi:
 * - Model ~1.1 GB, install ke liye phone me ~3 GB khali jagah chahiye.
 * - 6 GB RAM par behtar chalega.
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

    /**
     * Bundled brain model filesDir me copy karo (full build).
     * Model pehle se ho to foran true. Asset na ho (test build) to
     * false, caller download rasta use kare.
     */
    fun ensureBundledModel(context: Context, onProgress: (Int) -> Unit, onDone: (Boolean) -> Unit) {
        if (modelExists(context)) {
            onDone(true)
            return
        }
        if (!BundledPacks.assetExists(context, BundledPacks.BRAIN_ASSET)) {
            onDone(false)
            return
        }
        Thread {
            try {
                if (!hasEnoughSpace(context)) {
                    onDone(false)
                    return@Thread
                }
                val dir = modelDir(context)
                if (!dir.exists()) dir.mkdirs()
                val fd = context.assets.openFd(BundledPacks.BRAIN_ASSET)
                val total = fd.length
                val tmpFile = File(dir, "$MODEL_FILE_NAME.tmp")
                var copied = 0L
                fd.createInputStream().use { input ->
                    FileOutputStream(tmpFile).use { out ->
                        val buf = ByteArray(32768)
                        var n: Int
                        while (input.read(buf).also { n = it } != -1) {
                            out.write(buf, 0, n)
                            copied += n
                            if (total > 0) onProgress(((copied * 100) / total).toInt())
                        }
                    }
                }
                tmpFile.renameTo(modelFile(context))
                onProgress(100)
                onDone(modelExists(context))
            } catch (e: Exception) {
                Log.e(TAG, "Bundled brain copy failed: ${e.message}")
                onDone(false)
            }
        }.start()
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
     *
     * Stage 2: systemPrompt do to wo system message banta hai (AgentLoop
     * tool prompt ke liye istemal karta hai). Na do to purana prompt.
     *
     * Stage 2 Step 3: pehle rulebook flow chalta hai (pending rule ka
     * jawab, "ye mat seekho", "bhool jao"), phir correction se rule
     * propose hota hai, phir yaadein aur active rules system prompt
     * mein judte hain. Memory aur rule flow dono try/catch mein hain,
     * taake ye fail ho to bhi jawab aaye.
     */
    fun generateReply(
        context: Context,
        userText: String,
        history: List<Pair<String, String>>,
        systemPrompt: String? = null,
        onResult: (BrainReply) -> Unit
    ) {
        Thread {
            val emotion = EmotionEngine.detect(userText)

            // Rulebook flow: pending rule ka jawab ya revert command
            // ho to seedha jawab do, LLM ko bulane ki zaroorat nahi.
            handleRuleFlow(context, userText)?.let { direct ->
                val clean = Guardrails.cleanOutput(direct)
                onResult(BrainReply(clean, EmotionEngine.detect(clean), false))
                return@Thread
            }

            // Correction se rule: "hamesha/kabhi" foran active hota
            // hai, pasand wali baat par "yaad rakhun?" poochha jata hai.
            val pendingQuestion = proposeRuleIfCorrection(context, userText)

            // Entity nikalna (mera naam X hai, Ammi/Abu ka zikr).
            MemoryStore.extractEntitiesFromText(context, userText)

            val memoryContext = buildMemoryContext(context, userText)
            val fullSystemPrompt = if (memoryContext.isBlank()) {
                systemPrompt
            } else {
                (systemPrompt ?: "You are Raees, a friendly personal assistant. Reply briefly, in Roman Urdu, maximum 3 short sentences. Be helpful and human.\n") + "\n" + memoryContext
            }

            var reply: String
            var fromLlm = false
            if (!modelExists(context) || isLiteMode(context)) {
                reply = LiteBrain.reply(context, userText, history)
            } else {
                try {
                    val model = loadModel(context)
                    if (model == null) {
                        reply = LiteBrain.reply(context, userText, history)
                    } else {
                        val prompt = buildChatMlPrompt(userText, history, fullSystemPrompt)
                        val infer = InferenceParameters(prompt)
                            .withTemperature(0.7f)
                            .withNPredict(128)
                            .withStopStrings("<|im_end|>")
                        reply = model.complete(infer).trim()
                        if (reply.length > 500) reply = reply.substring(0, 500)
                        if (reply.isBlank()) {
                            reply = LiteBrain.reply(context, userText, history)
                        } else {
                            fromLlm = true
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "LLM generate failed: ${e.message}")
                    reply = LiteBrain.reply(context, userText, history)
                    fromLlm = false
                }
            }

            if (pendingQuestion != null) {
                reply += "\n\nMaine ye note kar liya hai: \"$pendingQuestion\". Kya is ko yaad rakhun? Haan kaho to rulebook mein save kar dunga."
            }
            val clean = Guardrails.cleanOutput(reply)
            onResult(BrainReply(clean, EmotionEngine.detect(clean), fromLlm))
        }.start()
    }

    /**
     * Rulebook flow: pending rule ka jawab ("haan"/"nahi"), aur
     * revert commands ("ye mat seekho", "bhool jao X"). Seedha
     * jawab wapas karo, ya null (koi rule command nahi).
     */
    private fun handleRuleFlow(context: Context, userText: String): String? {
        val lower = userText.lowercase().trim()
        if (lower.startsWith("ye mat seekho")) {
            val ok = Rulebook.forgetLast(context)
            LearningLog.logSignal(
                context, LearningLog.COMMAND, "ye mat seekho",
                "aakhri rule delete", userText
            )
            return if (ok) "Theek hai, aakhri seekhi hui baat bhool gaya."
            else "Bhoolne ke liye koi rule nahi mila."
        }
        if (lower.startsWith("bhool jao")) {
            val topic = userText.substringAfter("bhool jao", "").trim()
            if (topic.isEmpty()) {
                val ok = Rulebook.forgetLast(context)
                return if (ok) "Theek hai, aakhri seekhi hui baat bhool gaya."
                else "Bhoolne ke liye koi rule nahi mila."
            }
            val ok = MemoryStore.forgetTopic(context, topic)
            LearningLog.logSignal(
                context, LearningLog.COMMAND, "bhool jao $topic",
                "topic delete", userText
            )
            return if (ok) "Theek hai, \"$topic\" ke baare mein sab kuch bhool gaya."
            else "Us topic par kuch nahi mila."
        }
        if (Rulebook.awaitingAnswer(context)) {
            if (Rulebook.isApproval(userText)) {
                val rule = Rulebook.approveLatestPending(context)
                if (rule != null) {
                    LearningLog.logSignal(
                        context, LearningLog.APPROVE, "yaad rakhun?",
                        "rule approve", userText
                    )
                    return "Theek hai, yaad rakh liya: ${rule.text}."
                }
            }
            if (Rulebook.isRejection(userText)) {
                Rulebook.rejectLatestPending(context)
                LearningLog.logSignal(
                    context, LearningLog.REJECT, "yaad rakhun?",
                    "rule reject", userText
                )
                return "Theek hai, ye rule nahi rakha."
            }
        }
        return null
    }

    /**
     * User ki correction se rule banao: "hamesha/kabhi" wali baat
     * foran active hoti hai (user ne saaf kaha), pasand wali baat
     * pending hoti hai aur "yaad rakhun?" ka sawal wapas aata hai.
     * Wapas: pending rule ka text ya null.
     */
    private fun proposeRuleIfCorrection(context: Context, userText: String): String? {
        val correction = Rulebook.parseCorrection(userText) ?: return null
        if (correction.first == Rulebook.KIND_ALWAYS ||
            correction.first == Rulebook.KIND_NEVER
        ) {
            Rulebook.addDirectRule(context, correction.second, correction.first)
            LearningLog.logSignal(
                context, LearningLog.COMMAND, "direct rule",
                "rule active", userText
            )
            return null
        }
        val pending = Rulebook.proposeRule(
            context, correction.second, correction.first, "user ne correct kiya"
        )
        if (pending > 0) {
            LearningLog.logSignal(
                context, LearningLog.COMMAND, "correction",
                "rule propose", userText
            )
            return correction.second
        }
        return null
    }

    /** System prompt ke liye yaadein + active rules ka text block. */
    private fun buildMemoryContext(context: Context, userText: String): String {
        return try {
            val memory = MemoryStore.recallForPrompt(context, userText)
            val rules = Rulebook.promptRules(context)
            val parts = listOf(memory, rules).filter { it.isNotBlank() }
            if (parts.isEmpty()) "" else parts.joinToString("\n")
        } catch (e: Exception) {
            ""
        }
    }

    @Synchronized
    private fun loadModel(context: Context): LlamaModel? {
        if (llamaModel != null) return llamaModel
        if (loading) return null
        if (!NativeSupport.isNativeSupported) {
            // x86_64: llama.cpp native libs (arm-only) Houdini se SIGILL
            // de sakti hain; caller LiteBrain fallback le.
            Log.d(TAG, "x86_64 par llama load skip, LiteBrain fallback")
            return null
        }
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

    private fun buildChatMlPrompt(
        userText: String,
        history: List<Pair<String, String>>,
        systemPrompt: String? = null
    ): String {
        val sb = StringBuilder()
        sb.append("<|im_start|>system\n")
        sb.append(systemPrompt ?: "You are Raees, a friendly personal assistant. Reply briefly, in Roman Urdu, maximum 3 short sentences. Be helpful and human.\n")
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
        // v7.1 bundled utilities: calculator, BMI, unit conversion, QR,
        // knowledge packs, weather (online only). Ye sab install ke sath
        // kaam karte hain, download nahi chahiye.
        calcReply(lower)?.let { return it }
        bmiReply(lower)?.let { return it }
        convertReply(lower)?.let { return it }
        qrReply(lower)?.let { return it }
        if (lower.contains("mausam") || lower.contains("weather")) {
            val w = OfflineUtils.weatherNow(context)
            if (w != null) return w.text
            return "Mausam online chahiye, abhi offline hun. Internet aate hi bata dunga."
        }
        // Step 7 (voice-first): LiteBrain mode mein bhi yaadein jawab
        // dein. Pehle memory context sirf Qwen ke system prompt mein
        // jata tha, is liye emulator (LiteBrain) mein "Meri Ammi ka
        // naam kya hai?" ka jawab nahi aata tha. Ab LiteBrain seedha
        // entities se jawab deta hai (keyword recall — vector/RAG ke
        // liye model chahiye, wo Model Lab se alag download hota hai).
        // Fix round 3 (item 25): user ki apni yaad bundled knowledge
        // pack se PEHLE jeete. Pehle knowledge search pehle tha aur
        // "kahan" jesa aam lafz hi Makkah wali entry se mil jata tha
        // (bestScore >= 1), is liye "Mera bhai kahan rehta hai?" par
        // Makkah wala jawab aata tha aur memoryReply tak baat hi nahi
        // pahunchti thi. Memory mein kuch na mile to memoryReply null
        // deta hai aur knowledge rasta wesa hi chalta hai.
        memoryReply(context, lower)?.let { return it }
        OfflineUtils.searchBundledKnowledge(context, lower)?.let { return it }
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

    /**
     * Step 7: LiteBrain mein memory se jawab — "Meri Ammi ka naam kya
     * hai?" ya "Mera bhai kahan rehta hai?" jese sawal. Entity ka notes
     * wahi jumla hota hai jo user ne bataya tha, is liye usi ko jawab
     * bana do. "Mera naam kya hai?" par entity ka naam hi jawab hai
     * (notes "User ka naam" hota hai). Kuch na mile to null — phir
     * generic jawab chalta hai. Sirf background thread se call hota
     * hai (OfflineBrain/AgentLoop ke Thread), is liye DB theek hai.
     */
    private fun memoryReply(context: Context, lower: String): String? {
        val isMemoryQuestion = lower.contains("naam kya hai") ||
            lower.contains("kahan") || lower.contains("kaun") ||
            lower.contains("kis") || lower.contains("kya hai")
        if (!isMemoryQuestion) return null
        val entities = try {
            MemoryStore.recallEntities(context, lower, 3)
        } catch (e: Exception) {
            return null
        }
        if (entities.isEmpty()) return null
        if (lower.contains("mera naam kya hai")) {
            val named = entities.firstOrNull { it.notes == "User ka naam" }
                ?: entities.firstOrNull()
            if (named != null) return "Aapka naam ${named.name} hai."
            return null
        }
        val hit = entities.firstOrNull { entity ->
            // Sirf wahi entity jawab de jo sawal se waqai mutalliq ho:
            // naam sawal mein ho, ya notes ka koi khaas lafz (stopwords
            // "hai", "mera", "mein" waghera ke baghair) sawal mein ho.
            // Is ke baghair "Makkah kahan hai?" jesa knowledge sawal bhi
            // kisi bhi saved entity ka jawab de deta, kyun ke notes mein
            // "hai" har jagah hota hai aur recallEntities us par match
            // kar jata hai.
            entity.notes.isNotBlank() &&
                (lower.contains(entity.name.lowercase()) ||
                    entity.notes.lowercase()
                        .split(Regex("[^a-zA-Z0-9\\u0600-\\u06FF]+"))
                        .any { w ->
                            w.length > 2 && w !in MEMORY_STOPWORDS && lower.contains(w)
                        })
        } ?: return null
        return "Aap ne bataya tha: ${hit.notes}"
    }

    // memoryReply ke liye stopwords (ToolRegistry ke history fallback
    // wale set ke mutabiq, plus Urdu function words). Ye lafz kisi
    // entity ko sawal se mutalliq sabit nahi karte.
    private val MEMORY_STOPWORDS = setOf(
        "hai", "hain", "tha", "thi", "the", "mera", "meri", "mere",
        "mein", "me", "ka", "ki", "ke", "ko", "se", "par", "aur",
        "ya", "ye", "wo", "kya", "kahan", "kaun", "kis", "kab",
        "naam", "batao", "bataein", "yaad", "rakho", "mujhe",
        "bhool", "gaye", "rehne", "hoga", "hogi", "nahi"
    )

    // "25 * 4" ya "calculate 15% of 200" jaisa hisab
    private fun calcReply(lower: String): String? {
        val m = Regex("(?:calculate|hisab|hisaab)?\\s*([0-9.+\\-*/%() ]{3,})").find(lower)
            ?: return null
        val expr = m.groupValues[1].trim()
        if (!expr.any { it.isDigit() } || !expr.any { it in "+-*/%" }) return null
        val v = OfflineUtils.calculate(expr) ?: return null
        val nice = if (v == kotlin.math.floor(v)) v.toLong().toString() else String.format("%.2f", v)
        return "$expr = $nice"
    }

    // "bmi 70 kg 175 cm" ya "mera bmi 70 175"
    private fun bmiReply(lower: String): String? {
        if (!lower.contains("bmi")) return null
        val nums = Regex("[0-9]+(?:\\.[0-9]+)?").findAll(lower).map { it.value.toDouble() }.toList()
        if (nums.size < 2) return "BMI ke liye wazan (kg) aur height (cm) dono likhein, jaise: bmi 70 kg 175 cm"
        val (value, cat) = OfflineUtils.bmi(nums[0], nums[1]) ?: return null
        return "Aapka BMI ${String.format("%.1f", value)} hai - $cat"
    }

    // "10 km in miles" ya "5 kg to pound"
    private fun convertReply(lower: String): String? {
        val m = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*([a-z]+)\\s*(?:in|to|mein|me)\\s*([a-z]+)").find(lower)
            ?: return null
        val value = m.groupValues[1].toDoubleOrNull() ?: return null
        val from = m.groupValues[2]
        val to = m.groupValues[3]
        val out = OfflineUtils.convert(value, from, to) ?: return null
        val nice = if (out == kotlin.math.floor(out)) out.toLong().toString() else String.format("%.2f", out)
        return "$value $from = $nice $to"
    }

    // "qr banao https://..." ya "wifi qr MyWifi secret123"
    private fun qrReply(lower: String): String? {
        if (!lower.contains("qr")) return null
        if (lower.contains("wifi")) {
            val parts = lower.split(" ").filter { it.isNotBlank() }
            val idx = parts.indexOf("wifi")
            if (parts.size > idx + 2) {
                val payload = OfflineUtils.wifiQrPayload(parts[idx + 1], parts[idx + 2])
                val matrix = OfflineUtils.qrMatrixFor(payload)
                    ?: return "WiFi QR ke liye text chhota rakhein (62 bytes se kam)."
                return "WiFi QR tayyar hai (${matrix.size}x${matrix.size}). Screen par QR dikhane ke liye QR view kholein."
            }
            return "WiFi QR ke liye likhein: qr wifi <ssid> <password>"
        }
        val url = Regex("(https?://\\S+|www\\.\\S+)").find(lower)?.value
        if (url != null) {
            val matrix = OfflineUtils.qrMatrixFor(url)
                ?: return "QR ke liye text chhota rakhein (62 bytes se kam)."
            return "QR tayyar hai (${matrix.size}x${matrix.size}) - $url"
        }
        return "QR banane ke liye link ya WiFi naam likhein, jaise: qr banao https://raees.pheonixshop.store/"
    }
}
