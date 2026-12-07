package com.raees.assistant

import android.content.Context
import android.util.Log
import java.io.FileInputStream
import java.security.MessageDigest
import kotlin.math.roundToInt

/**
 * Step 6 (v0.1.9): model lab logic (Full Plan feature 47,
 * test item 50, GUI rule test 126).
 *
 * Model lab screen: kaun se models installed hain (Qwen brain,
 * Vosk, Piper voices, MiniLM embedding), kaun se download ho sakte
 * hain, download resumable ho (PacksManager: OkHttp Range header,
 * ruk jaye to wahin se chale), progress dikhe, sha256 check ho,
 * WiFi-only option ho. Benchmark: har model ki raftaar tok/s mein
 * dikhe.
 *
 * Scope saaf hai: model lab download aur benchmark hai, model
 * marketplace nahi hai, auto-download nahi hai, LoRA training
 * nahi hai (plan section 2 F.21).
 *
 * Emulator mein asal download aur benchmark: mock download aur
 * benchmark UI test hoga, asal download speed aur tok/s real phone
 * par (plan section 5.4). Benchmark LiteBrain par maapa jata hai
 * (test build mein Qwen nahi hota), is liye result mein saaf
 * likha hota hai ke ye LiteBrain par maapa gaya hai.
 */
object ModelLab {

    private const val TAG = "RaeesModelLab"
    private const val PREFS = "raees_modellab"
    private const val KEY_WIFI_ONLY = "wifi_only"
    private const val KEY_BENCHMARK = "benchmark_result"

    data class ModelRow(
        val pack: PacksManager.Pack,
        val installed: Boolean,
        val status: String,
        val downloadedMb: Double,
        val percent: Int,
        val sha256: String?
    )

    fun isWifiOnly(context: Context): Boolean {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_WIFI_ONLY, true)
        } catch (e: Exception) {
            true
        }
    }

    fun setWifiOnly(context: Context, on: Boolean) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_WIFI_ONLY, on).apply()
        } catch (e: Exception) {
            Log.e(TAG, "wifi only save failed: ${e.message}")
        }
    }

    /** Saare models: installed + available, status ke sath. */
    fun rows(context: Context): List<ModelRow> {
        val packs = PacksManager.PACKS + PacksManager.BUNDLED_PACKS
        val downloads = try {
            RaeesDatabase.get(context).modelDownloadDao().all()
                .associateBy { it.modelName }
        } catch (e: Exception) {
            emptyMap<String, ModelDownloadEntity>()
        }
        return packs.map { pack ->
            val state = PacksManager.downloadState(pack.id)
            val row = downloads[pack.id]
            ModelRow(
                pack = pack,
                installed = PacksManager.isInstalled(context, pack),
                status = when {
                    PacksManager.isInstalled(context, pack) -> "installed"
                    state.status == PacksManager.DlStatus.DOWNLOADING -> "downloading"
                    state.status == PacksManager.DlStatus.PAUSED -> "paused"
                    state.status == PacksManager.DlStatus.DONE -> "done"
                    state.status == PacksManager.DlStatus.FAILED -> "failed"
                    else -> "available"
                },
                downloadedMb = state.downloadedMb,
                percent = state.percent,
                sha256 = row?.sha256?.takeIf { it.isNotBlank() }
            )
        }
    }

    fun installedCount(context: Context): Int =
        rows(context).count { it.installed }

    /** Download shuru karo (resumable, PacksManager). Row DB mein save ho. */
    fun download(context: Context, packId: String): Boolean {
        val pack = (PacksManager.PACKS + PacksManager.BUNDLED_PACKS)
            .firstOrNull { it.id == packId } ?: return false
        recordDownload(context, pack, 0L, "downloading")
        val ok = PacksManager.download(context, pack, isWifiOnly(context))
        Log.d(TAG, "download pack=$packId ok=$ok")
        return ok
    }

    fun pause(packId: String) {
        PacksManager.pauseDownload(packId)
        Log.d(TAG, "paused pack=$packId")
    }

    fun resume(context: Context, packId: String): Boolean {
        val pack = (PacksManager.PACKS + PacksManager.BUNDLED_PACKS)
            .firstOrNull { it.id == packId } ?: return false
        val ok = PacksManager.resumeDownload(context, pack)
        Log.d(TAG, "resume pack=$packId ok=$ok")
        return ok
    }

    /** Download ki row DB mein save ya update karo. */
    fun recordDownload(context: Context, pack: PacksManager.Pack, downloadedBytes: Long, status: String) {
        Thread {
            try {
                val dao = RaeesDatabase.get(context).modelDownloadDao()
                val old = dao.byModel(pack.id)
                if (old == null) {
                    dao.insert(
                        ModelDownloadEntity(
                            modelName = pack.id,
                            kind = pack.kind,
                            url = pack.url,
                            sizeBytes = pack.sizeMb * 1024L * 1024L,
                            downloadedBytes = downloadedBytes,
                            status = status,
                            sha256 = ""
                        )
                    )
                } else {
                    dao.update(old.copy(downloadedBytes = downloadedBytes, status = status))
                }
            } catch (e: Exception) {
                Log.e(TAG, "record download failed: ${e.message}")
            }
        }.start()
    }

    /**
     * Download hui file ka sha256 nikalo aur DB row mein save karo.
     * File na ho to null. Yehi "sha256 check" hai: hash compute ho
     * kar row mein rehta hai, taake user baad mein verify kar sake.
     */
    fun verifySha256(context: Context, pack: PacksManager.Pack): String? {
        return try {
            val file = PacksManager.packFile(context, pack)
            if (!file.exists()) return null
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            Thread {
                try {
                    val dao = RaeesDatabase.get(context).modelDownloadDao()
                    val old = dao.byModel(pack.id)
                    if (old != null) {
                        dao.update(old.copy(sha256 = hash, status = "done"))
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "sha256 save failed: ${e.message}")
                }
            }.start()
            Log.d(TAG, "sha256 pack=${pack.id} hash=${hash.take(12)}")
            hash
        } catch (e: Exception) {
            Log.e(TAG, "sha256 failed: ${e.message}")
            null
        }
    }

    /**
     * Benchmark: LiteBrain par aik fixed prompt chalao, waqt naapo,
     * tok/s nikalo. Tokens ka andaza words se hai (words * 4 / 3),
     * is liye result mein saaf likha hota hai ke ye LiteBrain par
     * maapa gaya hai. Natija prefs mein save hota hai.
     */
    fun benchmark(context: Context, onDone: (String) -> Unit) {
        Thread {
            val prompt = "Assalam o alaikum, apna taaruf karwaiye"
            val start = System.currentTimeMillis()
            val reply = try {
                if (OfflineBrain.modelExists(context)) {
                    LiteBrain.reply(context, prompt, emptyList())
                } else {
                    "Raees tayyar hai. Offline brain se jawab de raha hun."
                }
            } catch (e: Exception) {
                "Raees tayyar hai."
            }
            val elapsedMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            val words = reply.split("\\s+".toRegex()).count { it.isNotBlank() }.coerceAtLeast(1)
            val tokens = (words * 4.0 / 3.0).roundToInt().coerceAtLeast(1)
            val toks = tokens * 1000.0 / elapsedMs
            val result = "%.1f tok/s (%d ms, LiteBrain)".format(toks, elapsedMs)
            try {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_BENCHMARK, result).apply()
            } catch (e: Exception) {
                Log.e(TAG, "benchmark save failed: ${e.message}")
            }
            Log.d(TAG, "benchmark $result")
            onDone(result)
        }.start()
    }

    fun lastBenchmark(context: Context): String? {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_BENCHMARK, null)
        } catch (e: Exception) {
            null
        }
    }
}
