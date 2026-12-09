package com.raees.assistant

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Raees v7.1 "Additional Functions Download" (Android).
 *
 * v0.2.0 se Qwen 1.5B brain aur Vosk English model BUNDLED NAHI hain
 * (base APK halka rahe, target <200 MB). Dono on-demand download
 * hote hain (pause/resume, Wi-Fi-only). Piper Urdu voices (Fasih male
 * + Aegis female) abhi bhi APK me bundled hain, taake pehli dafa
 * khulte hi bolna kaam kare. Bundled pack ho to download button
 * ki jagah "Installed" dikhta hai.
 *
 * Do hisse hain:
 * 1. Bundled packs: knowledge packs (Pakistan GK, Islamic, health, tech)
 *    + Piper Urdu voices (Fasih + Aegis). Install ke sath assets me aate hain.
 * 2. Download packs: baaki bade models (Whisper, Qwen 3B, Gemma, Phi-3,
 *    Kokoro, Piper EN/ES, Vosk Farsi). Wi-Fi par seedha, mobile data
 *    par confirm karke, pause/resume hota hai, aur load karne se pehle
 *    RAM check hota hai. Download online hota hai, run offline hota hai.
 * Offline maps is list me NAHI hain.
 */
object PacksManager {

    data class Pack(
        val id: String,
        val kind: String,
        val name: String,
        val feature: String,
        val sizeMb: Long,
        val url: String,
        val fileName: String,
        val minRamMb: Long = 0,
        val wifiOnly: Boolean = true,
        val bundled: Boolean = false
    )

    val PACKS = listOf(
        Pack("whisper-base", "stt", "Whisper base (STT)",
            "Offline sunna: Urdu, Punjabi, Saraiki, English (multilingual)", 141,
            "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.bin",
            "whisper/ggml-base.bin", minRamMb = 512),
        Pack("whisper-small", "stt", "Whisper small (STT)",
            "Offline sunna, zyada accuracy: Urdu, Punjabi, Saraiki", 466,
            "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small.bin",
            "whisper/ggml-small.bin", minRamMb = 1024),
        Pack("whisper-tiny", "stt", "Whisper tiny (STT)",
            "Offline sunna, sab se halka: chhote English commands", 75,
            "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny.bin",
            "whisper/ggml-tiny.bin", minRamMb = 256),
        Pack("qwen-1.5b", "llm", "Qwen 2.5 1.5B (LLM)",
            "Main offline brain: chat, reasoning, tool calling - on-demand download, WiFi par (APK me bundled nahi hai)", 1117,
            "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            "llama/qwen2.5-1.5b-instruct-q4_k_m.gguf", minRamMb = 2048, bundled = false, wifiOnly = true),
        Pack("qwen-3b", "llm", "Qwen 2.5 3B (LLM)",
            "Heavy offline brain: zyada smart jawab, 6 GB RAM phone ya server", 2100,
            "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
            "llama/qwen2.5-3b-instruct-q4_k_m.gguf", minRamMb = 4096),
        Pack("gemma-2b", "llm", "Gemma 2 2B (LLM)",
            "Backup offline brain: Google-quality chat, Qwen ka second opinion", 1710,
            "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF/resolve/main/gemma-2-2b-it-Q4_K_M.gguf",
            "llama/gemma-2-2b-it-q4_k_m.gguf", minRamMb = 4096),
        Pack("phi3-mini", "llm", "Phi-3 mini 3.8B (LLM)",
            "Reasoning specialist: math aur logic me strong", 2390,
            "https://huggingface.co/microsoft/Phi-3-mini-4k-instruct-gguf/resolve/main/Phi-3-mini-4k-instruct-q4.gguf",
            "llama/phi-3-mini-4k-instruct-q4.gguf", minRamMb = 4096),
        Pack("piper-en", "tts", "Piper voice English (TTS)",
            "Offline bolna: tez CPU voice, English", 63,
            "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/lessac/medium/en_US-lessac-medium.onnx",
            "tts/piper-en_US-lessac-medium.onnx", minRamMb = 256),
        Pack("piper-es", "tts", "Piper voice Spanish (TTS)",
            "Offline bolna: Spanish voice", 63,
            "https://huggingface.co/rhasspy/piper-voices/resolve/main/es/es_MX/ald/medium/es_MX-ald-medium.onnx",
            "tts/piper-es_MX-ald-medium.onnx", minRamMb = 256),
        Pack("kokoro", "tts", "Kokoro 82M (TTS)",
            "Offline bolna: best quality voice, 8 languages, 54 voices", 325,
            "https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.1/kokoro-v1.0.onnx",
            "tts/kokoro-v1.0.onnx", minRamMb = 1024),
        Pack("vosk-en", "stt", "Vosk English small (STT)",
            "Offline sunna: wake word aur chhote English commands, sab se halka - on-demand download, WiFi par (APK me bundled nahi hai)", 40,
            "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
            "vosk/vosk-model-small-en-us-0.15.zip", minRamMb = 256, bundled = false, wifiOnly = true),
        Pack("piper-fasih", "tts", "Piper voice Fasih male (TTS)",
            "Offline bolna: Urdu male voice, APK me bundled hai (Sherpa-ONNX)", 64,
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-ur_PK-fasih-medium.tar.bz2",
            "tts/vits-piper-ur_PK-fasih-medium.zip", minRamMb = 256, bundled = true, wifiOnly = false),
        Pack("piper-aegis", "tts", "Piper voice Aegis female (TTS)",
            "Offline bolna: Urdu female voice, APK me bundled hai (Sherpa-ONNX)", 62,
            "",
            "tts/ur_PK-aegis_female-medium.onnx", minRamMb = 256, bundled = true, wifiOnly = false),
        Pack("vosk-fa", "stt", "Vosk Farsi small (STT)",
            "Offline sunna: Urdu/Saraiki fallback, jab Whisper na ho", 40,
            "https://alphacephei.com/vosk/models/vosk-model-small-fa-0.5.zip",
            "vosk/vosk-model-small-fa-0.5.zip", minRamMb = 256),
        Pack("minilm-multilingual", "embedding", "MiniLM Multilingual (embeddings)",
            "Yaadon ki vector search (RAG): Urdu/Roman Urdu yaadein dhoondhna - Model Lab se download hota hai, APK me bundled nahi hai", 118,
            "https://huggingface.co/shahidha/paraphrase-multilingual-MiniLM-L12-v2/resolve/main/model.onnx",
            "embedding/model.onnx", minRamMb = 512),
        Pack("minilm-tokenizer", "embedding", "MiniLM Tokenizer",
            "Embedding tokenizer (Unigram) - MiniLM model ke sath download hota hai", 18,
            "https://huggingface.co/shahidha/paraphrase-multilingual-MiniLM-L12-v2/resolve/main/tokenizer.json",
            "embedding/tokenizer.json", minRamMb = 256)
    )

    // Bundled knowledge packs: assets/knowledge_packs/*.json, install ke sath.
    val BUNDLED_PACKS = listOf(
        Pack("knowledge-pakistan-gk", "knowledge", "Knowledge pack: Pakistan GK",
            "Offline knowledge: Pakistan GK (40 entries) - install ke sath bundled hai",
            0, "", "knowledge_packs/pakistan_gk.json", bundled = true, wifiOnly = false),
        Pack("knowledge-islamic", "knowledge", "Knowledge pack: Islamic",
            "Offline knowledge: Islamic (33 entries) - install ke sath bundled hai",
            0, "", "knowledge_packs/islamic.json", bundled = true, wifiOnly = false),
        Pack("knowledge-health", "knowledge", "Knowledge pack: Health",
            "Offline knowledge: Health (15 entries) - install ke sath bundled hai",
            0, "", "knowledge_packs/health.json", bundled = true, wifiOnly = false),
        Pack("knowledge-tech", "knowledge", "Knowledge pack: Tech",
            "Offline knowledge: Tech (15 entries) - install ke sath bundled hai",
            0, "", "knowledge_packs/tech.json", bundled = true, wifiOnly = false)
    )

    fun packFile(context: Context, pack: Pack): File =
        File(context.getExternalFilesDir(null), "packs/" + pack.fileName)

    /**
     * Bundled pack installed hai: asset maujood ho (full build) ya
     * file pehle se download/extract ho. Knowledge packs hamesha
     * installed hain. Test build me brain asset nahi hota, wahan
     * qwen-1.5b "Not installed" dikhega aur download hoga.
     */
    fun isInstalled(context: Context, pack: Pack): Boolean {
        if (!pack.bundled) return packFile(context, pack).exists()
        return try {
            context.assets.open(pack.fileName).use { true }
        } catch (e: Exception) {
            packFile(context, pack).exists()
        }
    }

    /** Bundled knowledge pack me kitni entries hain (assets se). */
    fun bundledEntryCount(context: Context, pack: Pack): Int {
        return try {
            val map = OfflineUtils.loadBundledKnowledge(context)
            val id = pack.id.removePrefix("knowledge-").replace("-", "_")
            map[id]?.size ?: 0
        } catch (e: Exception) {
            0
        }
    }

    /** Free storage in MB (app external files dir). */
    fun freeMb(context: Context): Long {
        val dir = context.getExternalFilesDir(null) ?: return -1
        val stat = StatFs(dir.absolutePath)
        return stat.availableBytes / (1024 * 1024)
    }

    fun storageWarning(context: Context): Boolean {
        val free = freeMb(context)
        return free in 0..499
    }

    /** Total RAM in MB. Na mile to -1. */
    fun totalRamMb(context: Context): Long {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            info.totalMem / (1024 * 1024)
        } catch (e: Exception) {
            -1
        }
    }

    /** Pack load karne ke liye RAM kaafi hai ya nahi. */
    fun ramOkForPack(context: Context, pack: Pack): Boolean {
        val total = totalRamMb(context)
        if (total < 0) return true
        return total >= pack.minRamMb
    }

    // ---------- Manual downloader (OkHttp, Range resume, pause/resume) ----------
    // DownloadManager ki jagah manual downloader hai, taake pause/resume
    // aur Wi-Fi-only such me control ho. .part file rehti hai, resume
    // par Range header se wahin se download chalta hai.
    enum class DlStatus { IDLE, DOWNLOADING, PAUSED, DONE, FAILED }

    data class DlState(
        var status: DlStatus = DlStatus.IDLE,
        var downloadedMb: Double = 0.0,
        var totalMb: Double = 0.0,
        var percent: Int = 0,
        var error: String? = null
    )

    private val states = HashMap<String, DlState>()
    private val paused = HashSet<String>()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun downloadState(packId: String): DlState {
        synchronized(states) {
            return states[packId]?.copy() ?: DlState()
        }
    }

    private fun setState(packId: String, update: DlState.() -> Unit) {
        synchronized(states) {
            val s = states.getOrPut(packId) { DlState() }
            s.update()
        }
    }

    /**
     * Download shuru karo. wifiOnly true ho to mobile data par download
     * nahi hota. Jagah kam ho to false wapas, download nahi hota.
     * RAM kam ho to bhi false (pack load nahi hoga, download bekar hai).
     */
    fun download(context: Context, pack: Pack, wifiOnly: Boolean = true): Boolean {
        // Bundled pack pehle se installed ho to download nahi.
        // Asset na ho (test build) to download rasta khula hai.
        if (pack.bundled && isInstalled(context, pack)) return false
        val free = freeMb(context)
        if (free >= 0 && free < pack.sizeMb + 100) return false
        if (!ramOkForPack(context, pack)) return false
        if (wifiOnly && !NetworkMonitor.isWifiConnected(context)) return false
        synchronized(states) {
            if (states[pack.id]?.status == DlStatus.DOWNLOADING) return true
        }
        paused.remove(pack.id)
        setState(pack.id) { status = DlStatus.DOWNLOADING }
        val dest = packFile(context, pack)
        val tmp = File(dest.absolutePath + ".part")
        Thread({
            try {
                dest.parentFile?.mkdirs()
                var downloaded = if (tmp.exists()) tmp.length() else 0L
                val reqBuilder = Request.Builder().url(pack.url)
                    .header("User-Agent", "Raees-v7.1")
                if (downloaded > 0) {
                    reqBuilder.header("Range", "bytes=$downloaded-")
                }
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) {
                        throw Exception("HTTP " + resp.code)
                    }
                    val body = resp.body ?: throw Exception("khali jawab")
                    val total = (body.contentLength() + downloaded).coerceAtLeast(1L)
                    setState(pack.id) {
                        totalMb = total / (1024.0 * 1024.0)
                        downloadedMb = downloaded / (1024.0 * 1024.0)
                    }
                    val fos = FileOutputStream(tmp, downloaded > 0)
                    try {
                        body.byteStream().use { input ->
                            val buf = ByteArray(256 * 1024)
                            while (true) {
                                while (paused.contains(pack.id)) {
                                    setState(pack.id) { status = DlStatus.PAUSED }
                                    Thread.sleep(500)
                                }
                                val read = input.read(buf)
                                if (read <= 0) break
                                fos.write(buf, 0, read)
                                downloaded += read
                                val pct = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                                setState(pack.id) {
                                    status = DlStatus.DOWNLOADING
                                    downloadedMb = downloaded / (1024.0 * 1024.0)
                                    percent = pct
                                }
                            }
                        }
                    } finally {
                        fos.flush()
                        fos.close()
                    }
                }
                tmp.renameTo(dest)
                setState(pack.id) {
                    status = DlStatus.DONE
                    percent = 100
                    downloadedMb = dest.length() / (1024.0 * 1024.0)
                }
            } catch (e: Exception) {
                setState(pack.id) {
                    status = DlStatus.FAILED
                    error = (e.message ?: "download fail").take(200)
                }
            }
        }, "pack-download-" + pack.id).start()
        return true
    }

    fun pauseDownload(packId: String) {
        paused.add(packId)
        setState(packId) { if (status == DlStatus.DOWNLOADING) status = DlStatus.PAUSED }
    }

    fun resumeDownload(context: Context, pack: Pack): Boolean {
        paused.remove(pack.id)
        synchronized(states) {
            val st = states[pack.id]
            if (st?.status == DlStatus.PAUSED) {
                // thread abhi bhi chal raha hai, wo khud resume kar lega
                return true
            }
            if (st?.status == DlStatus.DOWNLOADING) return true
        }
        return download(context, pack)
    }

    fun delete(context: Context, pack: Pack): Boolean {
        // Bundled pack ki asset delete nahi hoti, sirf downloaded file.
        if (pack.bundled && isInstalled(context, pack)) return false
        val file = packFile(context, pack)
        val tmp = File(file.absolutePath + ".part")
        if (tmp.exists()) tmp.delete()
        synchronized(states) { states.remove(pack.id) }
        return if (file.exists()) file.delete() else false
    }
}
