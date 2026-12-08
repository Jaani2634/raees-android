package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import android.util.Log
import java.io.File

/**
 * Step 14 (v0.1.9, merged plan Step 14: final polish): har feature
 * ka voice check, performance aur battery check, stability check,
 * backup verify (Stage 4 + Stage 5 ki nayi tables) aur release prep.
 *
 * - Voice check: 12 features jin ka voice rasta hai, har aik par
 *   verdict (TTS ya STT, kaun sa engine). Emulator par Vosk x86_64
 *   par band hai (Step 1 se, native skip) aur Whisper setup nahi
 *   hota, is liye STT features wahan "emulator limit" kehte hain,
 *   fake "sun liya" nahi. TTS par system fallback hamesha hai.
 * - Performance: Runtime memory (free/total/max) aur battery
 *   percent + charging (sticky broadcast se, koi permission nahi).
 * - Stability: crash-logs folder mein kitni crash files hain, aur
 *   aakhri crash kab ki hai. Koi crash file na ho to saaf kaho.
 * - Backup verify: BackupHelper.exportData chalao aur nayi keys
 *   gino (macros, smart_home_devices, earning_entries,
 *   voiceprints, user_adapters, language_packs,
 *   community_routines, agent_runs, privacy).
 * - Release prep: BuildConfig se versionCode/versionName aur file
 *   ka naam Raees-v0.1.9.apk.
 *
 * Log markers: "step14 voice checked features=", "step14 perf ",
 * "step14 stability crashes=", "step14 backup keys=",
 * "step14 release versionCode=".
 */
object FinalPolish {

    private const val TAG = "RaeesStep14"

    /** Aik feature ka voice verdict: naam, engine, awaz hai ya nahi. */
    data class VoiceVerdict(
        val name: String,
        val engine: String,
        val hasVoice: Boolean,
        val note: String
    )

    /** Voice wale 12 features: naam aur kaun sa engine (TTS ya STT). */
    private fun voiceFeatures(): List<Pair<String, String>> = listOf(
        "HUD mic" to "STT",
        "Voice route simple command" to "STT",
        "Call prototype sunna" to "STT",
        "Interview sawal sunna" to "STT",
        "Voice note transcribe" to "STT",
        "Routine suggestion sunao" to "TTS",
        "Video copilot draft sunao" to "TTS",
        "Shop copilot summary sunao" to "TTS",
        "Din shuru briefing sunao" to "TTS",
        "Modes confirm sunao" to "TTS",
        "WhatsApp draft sunao" to "TTS",
        "Earning aur Privacy summary sunao" to "TTS"
    )

    /**
     * Har feature ka voice check karo. TTS par Piper voice file ho
     * to "Piper", warna system TTS fallback (emulator par bhi hai).
     * STT par Vosk usable ho to "Vosk", Whisper ready ho to
     * "Whisper", warna emulator limit (x86 par Vosk band, Whisper
     * setup nahi) — fake sunna nahi dikhaya jata.
     */
    fun voiceCheck(context: Context): List<VoiceVerdict> {
        val piperVoice = try {
            PiperTtsEngine.getVoiceChoice(context)
        } catch (e: Exception) {
            ""
        }
        val piperReady = piperVoice.isNotBlank() && try {
            PiperTtsEngine.voiceDir(context, piperVoice).exists()
        } catch (e: Exception) {
            false
        }
        val voskUsable = try {
            VoskHelper(context).isVoskUsable()
        } catch (e: Exception) {
            false
        }
        val whisperReady = try {
            WhisperStt.status(context) == WhisperStt.Status.READY
        } catch (e: Exception) {
            false
        }
        val ttsEngine = if (piperReady) "Piper" else "system TTS fallback"
        val sttEngine = when {
            voskUsable -> "Vosk"
            whisperReady -> "Whisper"
            else -> "koi STT nahi"
        }
        val out = mutableListOf<VoiceVerdict>()
        for ((name, kind) in voiceFeatures()) {
            if (kind == "TTS") {
                out.add(VoiceVerdict(name, ttsEngine, true, "bol kar sunaya ja sakta hai"))
            } else {
                val ok = voskUsable || whisperReady
                val note = if (ok) {
                    "sun kar pehchana ja sakta hai"
                } else {
                    "emulator limit: Vosk x86 par band, Whisper setup nahi"
                }
                out.add(VoiceVerdict(name, sttEngine, ok, note))
            }
        }
        val voiceCount = out.count { it.hasVoice }
        Log.d(TAG, "step14 voice checked features=${out.size} voice=$voiceCount tts=$ttsEngine vosk=$voskUsable whisper=$whisperReady")
        return out
    }

    /** Voice check ki aik line mein khulasa (screen par dikhane ke liye). */
    fun voiceSummary(context: Context): String {
        val verdicts = voiceCheck(context)
        val sb = StringBuilder()
        sb.append("Voice check: ${verdicts.count { it.hasVoice }}/${verdicts.size} features par awaz hai.\n")
        for (v in verdicts) {
            sb.append(if (v.hasVoice) "OK: " else "LIMIT: ")
                .append(v.name).append(" (").append(v.engine).append(") - ")
                .append(v.note).append("\n")
        }
        return sb.toString().trim()
    }

    /** Battery percent (sticky broadcast se), na mile to -1. */
    fun batteryPercent(context: Context): Int {
        return try {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val battery = context.registerReceiver(null, filter) ?: return -1
            val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level < 0 || scale <= 0) -1 else (level * 100 / scale)
        } catch (e: Exception) {
            -1
        }
    }

    /**
     * Performance aur battery: memory (MB mein) + battery percent +
     * charging + uptime. Koi permission nahi chahiye.
     */
    fun performanceText(context: Context): String {
        val runtime = Runtime.getRuntime()
        val mb = 1024L * 1024L
        val freeMb = runtime.freeMemory() / mb
        val totalMb = runtime.totalMemory() / mb
        val maxMb = runtime.maxMemory() / mb
        val battery = batteryPercent(context)
        val charging = UserAdapterManager.isCharging(context)
        val uptimeMin = SystemClock.uptimeMillis() / 60000L
        Log.d(TAG, "step14 perf mem_free_mb=$freeMb mem_total_mb=$totalMb mem_max_mb=$maxMb battery_pct=$battery charging=$charging uptime_min=$uptimeMin")
        val batteryLine = if (battery < 0) {
            "Battery: pata nahi chali"
        } else {
            "Battery: $battery% (" + (if (charging) "charging hai" else "charging nahi hai") + ")"
        }
        return "Performance:\nMemory free: $freeMb MB\nMemory total: $totalMb MB\nMemory max: $maxMb MB\n$batteryLine\nUptime: $uptimeMin minute"
    }

    /**
     * Stability: crash-logs folder mein kitni crash files hain aur
     * aakhri crash kab ki hai. Koi file na ho to "koi crash nahi".
     */
    fun stabilityText(context: Context): String {
        val dir = File(context.filesDir, "crash-logs")
        val files = try {
            dir.listFiles()?.sortedBy { it.name } ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
        val count = files.size
        val latest = files.lastOrNull()?.name ?: "koi nahi"
        val alive = true
        Log.d(TAG, "step14 stability crashes=$count latest=$latest alive=$alive")
        return if (count == 0) {
            "Stability: koi crash file nahi hai, app zinda hai."
        } else {
            "Stability: $count crash file(s) hain, aakhri: $latest. App abhi zinda hai."
        }
    }

    /**
     * Backup verify: BackupHelper.exportData chalao aur Stage 4 +
     * Stage 5 ki nayi keys gino. Keys khaali hon to bhi maujood
     * honi chahiye (BackupHelper khaali list bhi likhta hai).
     */
    fun backupCheckText(context: Context): String {
        val json = try {
            BackupHelper.exportData(context)
        } catch (e: Exception) {
            Log.d(TAG, "step14 backup export nahi hua: ${e.message}")
            return "Backup verify nahi hua: export mein masla aaya."
        }
        val keys = listOf(
            "macros", "smart_home_devices", "earning_entries",
            "voiceprints", "user_adapters", "language_packs",
            "community_routines", "agent_runs", "privacy"
        )
        val present = keys.count { json.has(it) }
        val counts = StringBuilder()
        for (key in keys) {
            val arr = json.optJSONArray(key)
            val n = arr?.length() ?: if (json.has(key)) 1 else 0
            counts.append(key).append("=").append(n).append(" ")
        }
        Log.d(TAG, "step14 backup keys=$present/${keys.size} ${counts.toString().trim()}")
        val sb = StringBuilder()
        sb.append("Backup verify: $present/${keys.size} nayi keys maujood hain.\n")
        for (key in keys) {
            val arr = json.optJSONArray(key)
            val n = arr?.length() ?: if (json.has(key)) 1 else 0
            sb.append(key).append(": ").append(n).append("\n")
        }
        return sb.toString().trim()
    }

    /** Release prep: versionCode/versionName aur file ka naam. */
    fun releaseText(): String {
        val code = BuildConfig.VERSION_CODE
        val name = BuildConfig.VERSION_NAME
        val file = "Raees-v0.1.9.apk"
        Log.d(TAG, "step14 release versionCode=$code versionName=$name apk=$file")
        return "Release prep:\nversionCode: $code\nversionName: $name\nFile: $file"
    }
}
