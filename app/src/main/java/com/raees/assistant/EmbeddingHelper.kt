package com.raees.assistant

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.Normalizer

/**
 * Stage 2 Step 3 (v0.1.8): RAG embeddings, MiniLM se.
 *
 * Model: paraphrase-multilingual-MiniLM-L12-v2 (Apache 2.0),
 * q8 ONNX build, 50+ languages, Urdu bhi, 384-dim output.
 * Source: huggingface.co/shahidha/paraphrase-multilingual-MiniLM-L12-v2
 * (verify hua: model.onnx 118 MB, tokenizer.json 17.1 MB).
 * Model APK mein bundle NAHI hota — PacksManager se alag download
 * hota hai (packs "minilm-multilingual" aur "minilm-tokenizer",
 * WiFi-only, Range resume). Model na ho to embed() null deta hai
 * aur MemoryStore keyword recall fallback istemal karta hai.
 *
 * Tokenizer: model Unigram (SentencePiece) hai, WordPiece nahi —
 * tokenizer.json se verify hua (model type "Unigram", vocab list
 * 250,002 entries, <s>=0, <pad>=1, </s>=2, <unk>=3). Is liye
 * WordPiece nahi, Metaspace pre-tokenizer + Unigram Viterbi hai.
 * Vocab ko pehli dafa tokenizer.json se scan kar ke compact
 * binary cache (tokenizer-vocab.bin) mein likha jata hai, taake
 * agli dafa tez load ho; poori 17 MB JSON ko org.json se parse
 * karna phone par slow aur memory-bhari hota, is liye hand scanner
 * hai. Scan fail ho to embeddings band, keyword fallback chale.
 *
 * ONNX Runtime Java API onnxruntime-android 1.24.3 ke asal AAR se
 * verify hua (javap): OrtEnvironment.getEnvironment(),
 * createSession(String, SessionOptions), session.run(Map),
 * OnnxTensor.createTensor(env, Object), getFloatBuffer().
 *
 * Saare calls synchronous hain: hamesha background thread se
 * call karo. Pehli dafa vocab load aur session create mein
 * chand second lag sakte hain.
 */
object EmbeddingHelper {

    const val DIM = 384
    const val MAX_TOKENS = 128

    private const val TAG = "RaeesEmbed"

    const val MODEL_URL =
        "https://huggingface.co/shahidha/paraphrase-multilingual-MiniLM-L12-v2/resolve/main/model.onnx"
    const val TOKENIZER_URL =
        "https://huggingface.co/shahidha/paraphrase-multilingual-MiniLM-L12-v2/resolve/main/tokenizer.json"

    private const val UNK_ID = 3
    private const val BOS_ID = 0
    private const val EOS_ID = 2
    private const val MAX_PIECE_LEN = 32

    private data class VocabEntry(val id: Int, val score: Float)

    @Volatile
    private var cachedVocab: Map<String, VocabEntry>? = null

    @Volatile
    private var ortSession: OrtSession? = null

    @Volatile
    private var sessionFailed = false

    fun modelFile(context: Context): File {
        val pack = PacksManager.PACKS.find { it.id == "minilm-multilingual" }
        if (pack != null) return PacksManager.packFile(context, pack)
        return File(context.getExternalFilesDir(null), "packs/embedding/model.onnx")
    }

    fun tokenizerFile(context: Context): File {
        val pack = PacksManager.PACKS.find { it.id == "minilm-tokenizer" }
        if (pack != null) return PacksManager.packFile(context, pack)
        return File(context.getExternalFilesDir(null), "packs/embedding/tokenizer.json")
    }

    private fun vocabCacheFile(context: Context): File {
        return File(tokenizerFile(context).parentFile, "tokenizer-vocab.bin")
    }

    /** Dono files maujood hon aur size theek ho to model tayyar hai. */
    fun modelReady(context: Context): Boolean {
        return try {
            val model = modelFile(context)
            val tok = tokenizerFile(context)
            model.exists() && model.length() > 50_000_000L &&
                tok.exists() && tok.length() > 1_000_000L
        } catch (e: Exception) {
            false
        }
    }

    /** Model status: ready, downloading, ya missing (UI aur backup ke liye). */
    fun modelStatus(context: Context): String {
        if (modelReady(context)) return "ready"
        val state = PacksManager.downloadState("minilm-multilingual")
        if (state.status == PacksManager.DlStatus.DOWNLOADING) return "downloading"
        return "missing"
    }

    /**
     * Text ki embedding banao: pehle Roman Urdu se Urdu script
     * (Transliteration), phir tokenize, phir ONNX inference,
     * mean pooling, L2 normalize. Model na ho ya koi error ho
     * to null — caller keyword fallback istemal kare.
     */
    fun embed(context: Context, text: String): FloatArray? {
        if (text.isBlank()) return null
        if (!modelReady(context)) return null
        return try {
            val urdu = try {
                Transliteration.romanToUrdu(context, text)
            } catch (e: Exception) {
                text
            }
            val vocab = getVocab(context) ?: return null
            val session = getSession(context) ?: return null
            var ids = tokenize(urdu, vocab)
            if (ids.isEmpty()) return null
            if (ids.size > MAX_TOKENS - 2) ids = ids.take(MAX_TOKENS - 2)
            val full = ArrayList<Int>(ids.size + 2)
            full.add(BOS_ID)
            full.addAll(ids)
            full.add(EOS_ID)
            val seqLen = full.size
            val inputIds = Array(1) { LongArray(seqLen) { full[it].toLong() } }
            val mask = Array(1) { LongArray(seqLen) { 1L } }
            val types = Array(1) { LongArray(seqLen) { 0L } }
            val env = OrtEnvironment.getEnvironment()
            val inputs = HashMap<String, OnnxTensor>()
            val inputNames = session.inputNames
            if (inputNames.contains("input_ids")) {
                inputs["input_ids"] = OnnxTensor.createTensor(env, inputIds)
            }
            if (inputNames.contains("attention_mask")) {
                inputs["attention_mask"] = OnnxTensor.createTensor(env, mask)
            }
            if (inputNames.contains("token_type_ids")) {
                inputs["token_type_ids"] = OnnxTensor.createTensor(env, types)
            }
            if (inputs.isEmpty()) return null
            val result = session.run(inputs)
            try {
                val outputNames = session.outputNames
                val outName = if (outputNames.contains("last_hidden_state")) {
                    "last_hidden_state"
                } else {
                    outputNames.firstOrNull() ?: return null
                }
                val value = result.get(outName).orElse(null) ?: return null
                val tensor = value as? OnnxTensor ?: return null
                val buf = tensor.floatBuffer
                val hidden = FloatArray(buf.remaining())
                buf.get(hidden)
                if (hidden.size < seqLen * DIM) return null
                meanPool(hidden, seqLen, mask[0])
            } finally {
                try {
                    result.close()
                } catch (e: Exception) {
                }
                for (t in inputs.values) {
                    try {
                        t.close()
                    } catch (e: Exception) {
                    }
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Attention mask se mean pooling, phir L2 normalize. */
    private fun meanPool(hidden: FloatArray, seqLen: Int, mask: LongArray): FloatArray {
        val out = FloatArray(DIM)
        var count = 0f
        for (i in 0 until seqLen) {
            if (mask[i] == 0L) continue
            count += 1f
            for (d in 0 until DIM) {
                out[d] += hidden[i * DIM + d]
            }
        }
        if (count > 0f) {
            for (d in 0 until DIM) out[d] /= count
        }
        var norm = 0.0
        for (d in 0 until DIM) norm += out[d].toDouble() * out[d].toDouble()
        norm = Math.sqrt(norm)
        if (norm > 0.0) {
            for (d in 0 until DIM) out[d] = (out[d] / norm).toFloat()
        }
        return out
    }

    /** Vocab load karo: binary cache pehle, na ho to tokenizer.json scan. */
    @Synchronized
    private fun getVocab(context: Context): Map<String, VocabEntry>? {
        cachedVocab?.let { return it }
        val cache = vocabCacheFile(context)
        if (cache.exists() && cache.length() > 100_000L) {
            val loaded = readVocabCache(cache)
            if (loaded != null && validateVocab(loaded)) {
                cachedVocab = loaded
                return loaded
            }
        }
        val tok = tokenizerFile(context)
        if (!tok.exists()) return null
        val scanned = scanTokenizerJson(tok) ?: return null
        if (!validateVocab(scanned)) return null
        try {
            writeVocabCache(cache, scanned)
        } catch (e: Exception) {
        }
        cachedVocab = scanned
        return scanned
    }

    private fun validateVocab(vocab: Map<String, VocabEntry>): Boolean {
        if (vocab.size < 100_000) return false
        if (vocab["<s>"]?.id != BOS_ID) return false
        if (vocab["<pad>"]?.id != 1) return false
        if (vocab["</s>"]?.id != EOS_ID) return false
        if (vocab["<unk>"]?.id != UNK_ID) return false
        return true
    }

    private fun writeVocabCache(file: File, vocab: Map<String, VocabEntry>) {
        file.parentFile?.mkdirs()
        DataOutputStream(FileOutputStream(file)).use { out ->
            out.writeInt(vocab.size)
            for ((piece, e) in vocab) {
                val bytes = piece.toByteArray(Charsets.UTF_8)
                out.writeInt(bytes.size)
                out.write(bytes)
                out.writeInt(e.id)
                out.writeFloat(e.score)
            }
        }
    }

    private fun readVocabCache(file: File): Map<String, VocabEntry>? {
        return try {
            DataInputStream(FileInputStream(file)).use { input ->
                val count = input.readInt()
                if (count < 100_000 || count > 1_000_000) return null
                val map = LinkedHashMap<String, VocabEntry>(count)
                repeat(count) {
                    val len = input.readInt()
                    if (len < 0 || len > 200) return null
                    val bytes = ByteArray(len)
                    input.readFully(bytes)
                    val piece = String(bytes, Charsets.UTF_8)
                    val id = input.readInt()
                    val score = input.readFloat()
                    map[piece] = VocabEntry(id, score)
                }
                map
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * tokenizer.json se vocab scan karo: "model" ke andar "vocab"
     * array, entries ["piece", score] ki shakal mein. Poori file
     * org.json se parse karna phone par slow aur memory-bhari hai,
     * is liye hand scanner hai. Format badal jaye to null aayega
     * aur embeddings band ho jayenge (keyword fallback chalega).
     */
    private fun scanTokenizerJson(file: File): Map<String, VocabEntry>? {
        return try {
            val json = file.readText()
            val modelIdx = json.indexOf("\"model\"")
            if (modelIdx < 0) return null
            val vocabIdx = json.indexOf("\"vocab\"", modelIdx)
            if (vocabIdx < 0) return null
            var i = json.indexOf('[', vocabIdx)
            if (i < 0) return null
            i++
            val map = LinkedHashMap<String, VocabEntry>()
            var id = 0
            while (i < json.length) {
                while (i < json.length && (json[i] == ' ' || json[i] == '\n' || json[i] == '\r' || json[i] == '\t' || json[i] == ',')) i++
                if (i >= json.length) break
                if (json[i] == ']') break
                if (json[i] != '[') return null
                i++
                while (i < json.length && json[i] != '"') i++
                if (i >= json.length) return null
                val parsed = parseJsonString(json, i) ?: return null
                val piece = parsed.first
                i = parsed.second
                while (i < json.length && (json[i] == ' ' || json[i] == ',')) i++
                var j = i
                while (j < json.length && (json[j].isDigit() || json[j] == '-' || json[j] == '.' || json[j] == 'e' || json[j] == 'E' || json[j] == '+')) j++
                val score = json.substring(i, j).toFloatOrNull() ?: return null
                i = j
                while (i < json.length && json[i] != ']') i++
                if (i >= json.length) return null
                i++
                map[piece] = VocabEntry(id, score)
                id++
            }
            map
        } catch (e: Exception) {
            null
        }
    }

    /** JSON string parse karo (start opening quote par hai). */
    private fun parseJsonString(json: String, start: Int): Pair<String, Int>? {
        var i = start + 1
        val sb = StringBuilder()
        while (i < json.length) {
            val c = json[i]
            when (c) {
                '"' -> return Pair(sb.toString(), i + 1)
                '\\' -> {
                    if (i + 1 >= json.length) return null
                    when (json[i + 1]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (i + 5 >= json.length) return null
                            val code = json.substring(i + 2, i + 6).toIntOrNull(16) ?: return null
                            sb.append(code.toChar())
                            i += 4
                        }
                        else -> return null
                    }
                    i += 2
                }
                else -> {
                    sb.append(c)
                    i++
                }
            }
        }
        return null
    }

    /**
     * Tokenize: NFKC normalize, whitespace split, har lafz ke
     * shuru mein "▁" (Metaspace), phir Unigram Viterbi.
     */
    private fun tokenize(text: String, vocab: Map<String, VocabEntry>): List<Int> {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
        val ids = ArrayList<Int>()
        val words = normalized.split(Regex("\\s+")).filter { it.isNotEmpty() }
        for (word in words) {
            ids.addAll(viterbi("▁" + word, vocab))
        }
        return ids
    }

    /**
     * Unigram Viterbi: sab se uncha score wala rasta chuno.
     * Koi piece na mile to us aik char ke liye <unk> lo.
     */
    private fun viterbi(piece: String, vocab: Map<String, VocabEntry>): List<Int> {
        val n = piece.length
        if (n == 0) return emptyList()
        val best = FloatArray(n + 1) { Float.NEGATIVE_INFINITY }
        val prev = IntArray(n + 1) { -1 }
        val prevId = IntArray(n + 1) { -1 }
        best[0] = 0f
        for (i in 0 until n) {
            if (best[i] == Float.NEGATIVE_INFINITY) continue
            var matched = false
            var j = i + 1
            while (j <= n && j - i <= MAX_PIECE_LEN) {
                val sub = piece.substring(i, j)
                val entry = vocab[sub]
                if (entry != null) {
                    matched = true
                    val score = best[i] + entry.score
                    if (score > best[j]) {
                        best[j] = score
                        prev[j] = i
                        prevId[j] = entry.id
                    }
                }
                j++
            }
            if (!matched) {
                val unkScore = best[i] - 10f
                if (unkScore > best[i + 1]) {
                    best[i + 1] = unkScore
                    prev[i + 1] = i
                    prevId[i + 1] = UNK_ID
                }
            }
        }
        if (best[n] == Float.NEGATIVE_INFINITY) return listOf(UNK_ID)
        val ids = ArrayList<Int>()
        var pos = n
        while (pos > 0) {
            ids.add(0, prevId[pos])
            pos = prev[pos]
        }
        return ids
    }

    /** Lazy ORT session, 2 threads (phone-safe). */
    @Synchronized
    private fun getSession(context: Context): OrtSession? {
        ortSession?.let { return it }
        if (sessionFailed) return null
        if (!NativeSupport.isNativeSupported) {
            // x86_64: ONNX Runtime native lib (arm-only) Houdini se SIGILL
            // de sakti hai; caller keyword fallback le.
            Log.d(TAG, "x86_64 par ONNX Runtime skip, keyword fallback")
            sessionFailed = true
            return null
        }
        return try {
            val env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions()
            opts.setIntraOpNumThreads(2)
            val session = env.createSession(modelFile(context).absolutePath, opts)
            ortSession = session
            session
        } catch (e: Exception) {
            sessionFailed = true
            null
        }
    }
}
