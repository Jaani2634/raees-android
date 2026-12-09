package com.raees.assistant

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/**
 * Bundled packs (v0.1.7, item K): recommended packs APK ke sath aate
 * hain, app pehli dafa khulte hi bina download ke istemal karti hai.
 *
 * Assets me kya hai (v0.2.0):
 * - tts/vits-piper-ur_PK-fasih-medium.zip (~64 MB): Fasih .onnx +
 *   tokens.txt + espeak-ng-data (dono voices ke liye shared).
 * - tts/ur_PK-aegis_female-medium.onnx (~62 MB): Aegis female voice.
 *   NOTE: asal file mein sherpa-onnx ko chahiye wali ONNX metadata
 *   nahi thi (n_speakers/language/comment), is liye constructor abort
 *   karta tha. Metadata fasih jaisi daal kar fix ki gayi hai
 *   (verify: sherpa-onnx 1.13.3 se synthesis PASS).
 * - tts/ur_PK-aegis_female-medium.tokens.txt: Aegis ke 161 tokens
 *   (fasih wale hi, ids 0-160 aik jaise). 5 diphthongs (aI, aU, oI,
 *   eI, oU) nikaal diye: sherpa ka ReadTokens sirf single-codepoint
 *   symbol leta hai, aur Urdu espeak voice ye diphthongs kabhi nahi deta.
 * - transliteration/transliteration-dict.json (738 entries).
 *
 * v0.2.0 on-demand (APK me NAHI hain):
 * - Vosk English model (~40 MB): pehle assets/vosk me bundled tha,
 *   ab PacksManager/VoskHelper se WiFi par download hota hai.
 * - Brain model (Qwen 1.5B, ~1.1 GB): kabhi repo me commit nahi hua;
 *   pehle build waqt GitHub Actions use download karke assets/llama
 *   me daalta tha (build-apk.yml). Ab wo download bhi band hai, model
 *   sirf on-demand aata hai (PacksManager, ModelLab screen se).
 *
 * Fallback: asset na ho to purana download rasta chalta hai
 * (VoskHelper.downloadModel, PacksManager).
 * Kabhi crash nahi, sirf false wapas.
 */
object BundledPacks {
    private const val TAG = "RaeesBundled"

    const val VOSK_ASSET = "vosk/vosk-model-small-en-us-0.15.zip"
    const val FASIH_ASSET = "tts/vits-piper-ur_PK-fasih-medium.zip"
    const val AEGIS_ONNX_ASSET = "tts/ur_PK-aegis_female-medium.onnx"
    const val AEGIS_TOKENS_ASSET = "tts/ur_PK-aegis_female-medium.tokens.txt"
    const val BRAIN_ASSET = "llama/qwen2.5-1.5b-instruct-q4_k_m.gguf"

    /** Asset maujood hai ya nahi (test build me brain asset nahi hota). */
    fun assetExists(context: Context, assetPath: String): Boolean {
        return try {
            context.assets.open(assetPath).use { true }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Pehli dafa khulte hi bundled packs background mein tayyar karo.
     * MainActivity aur LauncherActivity ke onCreate se chalta hai.
     * UI thread kabhi block nahi hota (41 MB Vosk + 64 MB Fasih zip
     * nikalna main thread par ANR de sakta hai, is liye yahan Thread hai).
     * Idempotent hai: jo pehle se tayyar hai use dobara nahi nikaalta.
     */
    fun prepareAllInBackground(context: Context) {
        Thread {
            try {
                ensureVosk(context)
                ensureTts(context, PiperTtsEngine.VOICE_FASIH)
                ensureTts(context, PiperTtsEngine.VOICE_AEGIS)
            } catch (e: Exception) {
                Log.e(TAG, "Bundled prepare failed: ${e.message}")
            }
        }.start()
    }

    // ---------- Vosk ----------

    /** Vosk model tayyar hai: pehle se extracted ho, asset se nikle, ya PacksManager download se. */
    fun ensureVosk(context: Context): Boolean {
        return try {
            val helper = VoskHelper(context)
            if (helper.modelExists()) return true
            if (assetExists(context, VOSK_ASSET)) {
                context.assets.open(VOSK_ASSET).use { input ->
                    unzipStream(input, context.filesDir)
                }
                return helper.modelExists()
            }
            ensureVoskFromDownload(context)
        } catch (e: Exception) {
            Log.e(TAG, "Bundled Vosk extract failed: ${e.message}")
            false
        }
    }

    /**
     * v0.2.0 on-demand: Vosk zip PacksManager se download ho to use
     * filesDir me nikalo (VoskHelper wahin dhoondta hai). Packs screen
     * se download ke baad agle start par khud nikal aata hai.
     */
    fun ensureVoskFromDownload(context: Context): Boolean {
        return try {
            val helper = VoskHelper(context)
            if (helper.modelExists()) return true
            val pack = PacksManager.PACKS.firstOrNull { it.id == "vosk-en" } ?: return false
            val zip = PacksManager.packFile(context, pack)
            if (!zip.exists() || zip.length() <= 0) return false
            java.io.FileInputStream(zip).use { input ->
                unzipStream(input, context.filesDir)
            }
            helper.modelExists()
        } catch (e: Exception) {
            Log.e(TAG, "Vosk download extract failed: ${e.message}")
            false
        }
    }

    // ---------- Piper TTS ----------

    /**
     * Voice ke files tayyar karo. Fasih zip me espeak-ng-data bhi hai,
     * jo Aegis bhi istemal karti hai (shared data dir).
     */
    fun ensureTts(context: Context, voice: String): Boolean {
        return try {
            val voiceDir = File(context.filesDir, "tts/$voice")
            val modelName = if (voice == PiperTtsEngine.VOICE_AEGIS) {
                "ur_PK-aegis_female-medium.onnx"
            } else {
                "ur_PK-fasih-medium.onnx"
            }
            val tokensName = if (voice == PiperTtsEngine.VOICE_AEGIS) {
                "ur_PK-aegis_female-medium.tokens.txt"
            } else {
                "tokens.txt"
            }
            val espeakDir = File(context.filesDir, "tts/fasih/espeak-ng-data")
            if (!espeakDir.exists()) {
                // espeak-ng-data sirf Fasih zip me hai, dono voices ke liye.
                if (!assetExists(context, FASIH_ASSET)) return false
                val fasihDir = File(context.filesDir, "tts/fasih")
                context.assets.open(FASIH_ASSET).use { input ->
                    unzipStream(input, fasihDir)
                }
            }
            if (voice == PiperTtsEngine.VOICE_AEGIS) {
                if (!File(voiceDir, modelName).exists()) {
                    if (!assetExists(context, AEGIS_ONNX_ASSET)) return false
                    voiceDir.mkdirs()
                    copyAsset(context, AEGIS_ONNX_ASSET, File(voiceDir, modelName))
                }
                if (!File(voiceDir, tokensName).exists()) {
                    if (!assetExists(context, AEGIS_TOKENS_ASSET)) return false
                    voiceDir.mkdirs()
                    copyAsset(context, AEGIS_TOKENS_ASSET, File(voiceDir, tokensName))
                }
            }
            val files = ttsFiles(context, voice)
            files != null && File(files.first).exists() &&
                File(files.second).exists() && File(files.third).exists()
        } catch (e: Exception) {
            Log.e(TAG, "Bundled TTS extract failed: ${e.message}")
            false
        }
    }

    /** Voice ki files: model, tokens, espeak data dir (absolute paths). */
    fun ttsFiles(context: Context, voice: String): Triple<String, String, String>? {
        val voiceDir = File(context.filesDir, "tts/$voice")
        val modelName = if (voice == PiperTtsEngine.VOICE_AEGIS) {
            "ur_PK-aegis_female-medium.onnx"
        } else {
            "ur_PK-fasih-medium.onnx"
        }
        val tokensName = if (voice == PiperTtsEngine.VOICE_AEGIS) {
            "ur_PK-aegis_female-medium.tokens.txt"
        } else {
            "tokens.txt"
        }
        return Triple(
            File(voiceDir, modelName).absolutePath,
            File(voiceDir, tokensName).absolutePath,
            File(context.filesDir, "tts/fasih/espeak-ng-data").absolutePath
        )
    }

    // ---------- Helpers ----------

    private fun copyAsset(context: Context, assetPath: String, dest: File) {
        dest.parentFile?.mkdirs()
        context.assets.open(assetPath).use { input ->
            FileOutputStream(dest).use { out ->
                val buf = ByteArray(32768)
                var n: Int
                while (input.read(buf).also { n = it } != -1) out.write(buf, 0, n)
            }
        }
    }

    private fun unzipStream(input: java.io.InputStream, targetDir: File) {
        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                // Zip slip se bachao: entry hamesha target ke andar rahe.
                val outFile = File(targetDir, entry.name)
                if (!outFile.canonicalPath.startsWith(targetDir.canonicalPath)) {
                    zis.closeEntry()
                    entry = zis.nextEntry
                    continue
                }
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
}
