package com.raees.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Friday voice phrase pack (Qwen3-TTS voice clone, English only).
 *
 * Bundled wavs assets/tts/friday_pack/ me hain, manifest
 * friday_pack.json me hai (key, file, text). Jawab ka text manifest
 * wale text se exact match kare (normalised: lowercase, punctuation
 * aur extra spaces nikaal kar) to wahi wav bajti hai, warna false
 * milta hai aur caller Piper fallback leta hai.
 *
 * 32 wavs bundled hain (friday_01..friday_32, Qwen3-TTS clone,
 * Colab T4 se generate). Missing file par kabhi crash ya error
 * loop nahi: play() seedha false deta hai aur caller Piper
 * fallback leta hai.
 *
 * Playback MediaPlayer se hai (Piper/Neural wale AudioTrack raste
 * se nahi, kyunke ye tayyar wav hai, PCM generate nahi karna).
 * .wav files noCompress hain (app/build.gradle.kts), is liye
 * openFd() chalta hai; phir bhi stream-copy fallback hai, taake
 * compressed asset par bhi baj jaye. Har play VoiceManager lock
 * leta hai ("friday-pack"), taake Piper/Neural/system awaz ke sath
 * overlap na ho. Callbacks background thread par aate hain, jaise
 * PiperTtsEngine aur NeuralTtsEngine me hota hai.
 */
object FridayVoicePack {
    private const val TAG = "RaeesFridayPack"
    private const val OWNER = "friday-pack"
    const val MANIFEST_ASSET = "tts/friday_pack/friday_pack.json"
    const val PACK_DIR = "tts/friday_pack"

    data class Phrase(val key: String, val file: String, val text: String)

    // Chhote alias: user ke aik lafz wale jawab bhi pack phrase se mil jayein.
    private val ALIASES = mapOf(
        "yes" to "yes_sir",
        "hi" to "hello",
        "hey" to "hello",
        "ok" to "of_course",
        "okay" to "of_course"
    )

    @Volatile
    private var cachedManifest: List<Phrase>? = null

    private val playerLock = Any()

    @Volatile
    private var player: MediaPlayer? = null

    @Volatile
    private var stopRequested = false

    // Har play() ka apna token: stop() ke baad purane play ke callbacks
    // (pack done / onDone / onError) dab jayein, taake rokne ke baad na
    // "pack done" aaye na Piper fallback bole. Naya play naya token
    // leta hai, is liye us ke callbacks aam tareeqe se chalte hain.
    // (Run #220: stop dabane par hello poori baj gayi - marker aaya,
    // done bhi aaya. Iski aik wajah test ki timing thi, doosri ye ke
    // stop ke baad bhi purane play ka onError Piper fallback chala
    // sakta tha. Token dono raste band karta hai.)
    private var playGeneration = 0L
    private var stoppedGeneration = 0L

    /** Manifest parho (aik dafa, phir cache). Parse fail ho to khali list. */
    fun loadManifest(context: Context): List<Phrase> {
        cachedManifest?.let { return it }
        val phrases = ArrayList<Phrase>()
        try {
            val json = context.assets.open(MANIFEST_ASSET).bufferedReader().use { it.readText() }
            val arr = JSONObject(json).optJSONArray("phrases") ?: return emptyList<Phrase>().also { cachedManifest = it }
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("key", "").trim()
                val file = obj.optString("file", "").trim()
                val text = obj.optString("text", "").trim()
                if (key.isNotEmpty() && file.isNotEmpty() && text.isNotEmpty()) {
                    phrases.add(Phrase(key, file, text))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "manifest load failed: ${e.message}")
            return emptyList()
        }
        cachedManifest = phrases
        return phrases
    }

    /** Reply text normalise karo: lowercase, punctuation aur extra spaces nikaalo. */
    fun normalize(text: String): String {
        return text.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /** Reply se pack phrase dhoondo: pehle exact text match, phir alias. */
    fun findPhrase(context: Context, replyText: String): Phrase? {
        val phrases = loadManifest(context)
        if (phrases.isEmpty()) return null
        val norm = normalize(replyText)
        if (norm.isEmpty()) return null
        phrases.firstOrNull { normalize(it.text) == norm }?.let { return it }
        val aliasKey = ALIASES[norm] ?: return null
        return phrases.firstOrNull { it.key == aliasKey }
    }

    /**
     * Pack phrase bajao. true = playback shuru ho raha hai (onStart /
     * onDone baad me aayenge), false = koi match nahi ya file missing
     * hai, caller fori fallback le. MediaPlayer ki koi amplitude nahi
     * hoti, is liye onAmplitude aik dafa 0.5f se call hoti hai, taake
     * waveform zinda lage.
     */
    fun play(
        context: Context,
        replyText: String,
        onAmplitude: (Float) -> Unit,
        onStart: () -> Unit,
        onDone: () -> Unit,
        onError: () -> Unit
    ): Boolean {
        val phrase = findPhrase(context, replyText) ?: return false
        val assetPath = "$PACK_DIR/${phrase.file}"
        // File maujood hai ya nahi: missing file par lock liye baghair false.
        try {
            context.assets.open(assetPath).use { }
        } catch (e: Exception) {
            Log.d(TAG, "pack file missing, skip: ${phrase.file}")
            return false
        }
        val gen = VoiceManager.acquire(OWNER) { stop() }
        stopRequested = false
        // Is play ka token: stop() aakhri token ko "stopped" mark karta
        // hai; is token wale callbacks phir dab jate hain.
        val myPlayGen = synchronized(playerLock) {
            playGeneration += 1
            playGeneration
        }
        val appContext = context.applicationContext
        Thread {
            var mp: MediaPlayer? = null
            try {
                mp = MediaPlayer()
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                var sourceSet = false
                try {
                    val afd = appContext.assets.openFd(assetPath)
                    try {
                        mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                        sourceSet = true
                    } finally {
                        try { afd.close() } catch (e: Exception) { }
                    }
                } catch (e: Exception) {
                    Log.d(TAG, "openFd failed, stream-copy fallback: ${e.message}")
                }
                if (!sourceSet) {
                    // Compressed asset fallback: cache file me copy karke bajao.
                    val tmpDir = File(appContext.cacheDir, "friday_pack").apply { mkdirs() }
                    val tmpFile = File(tmpDir, phrase.file)
                    appContext.assets.open(assetPath).use { input ->
                        FileOutputStream(tmpFile).use { out ->
                            val buf = ByteArray(32768)
                            var n: Int
                            while (input.read(buf).also { n = it } != -1) out.write(buf, 0, n)
                        }
                    }
                    mp.setDataSource(tmpFile.absolutePath)
                }
                mp.setOnCompletionListener {
                    // Stop ke baad completion aaye to "pack done" mat
                    // likho aur onDone mat bulao - rokna matlab khamoshi.
                    // (Emulator par stop+release ke baad bhi completion
                    // aa sakta hai; token us ko bhi rokta hai.)
                    val wasStopped = synchronized(playerLock) { myPlayGen <= stoppedGeneration }
                    releasePlayer(mp)
                    if (VoiceManager.isCurrent(gen)) {
                        VoiceManager.release(gen)
                        if (!wasStopped) {
                            Log.d(TAG, "pack done: ${phrase.file}")
                            onDone()
                        } else {
                            Log.d(TAG, "pack done suppressed: stopped play")
                        }
                    } else {
                        VoiceManager.release(gen)
                    }
                }
                mp.setOnErrorListener { _, _, _ ->
                    val wasStopped = synchronized(playerLock) { myPlayGen <= stoppedGeneration }
                    releasePlayer(mp)
                    if (VoiceManager.isCurrent(gen)) {
                        VoiceManager.release(gen)
                        if (!wasStopped) onError()
                    } else {
                        VoiceManager.release(gen)
                    }
                    true
                }
                synchronized(playerLock) {
                    if (stopRequested || !VoiceManager.isCurrent(gen)) {
                        try { mp.release() } catch (e: Exception) { }
                        VoiceManager.release(gen)
                        return@Thread
                    }
                    player = mp
                }
                mp.prepare()
                if (stopRequested || !VoiceManager.isCurrent(gen)) {
                    releasePlayer(mp)
                    VoiceManager.release(gen)
                    return@Thread
                }
                onAmplitude(0.5f)
                onStart()
                Log.d(TAG, "pack playing: ${phrase.file}")
                mp.start()
            } catch (e: Exception) {
                Log.e(TAG, "pack play failed: ${e.message}")
                releasePlayer(mp)
                val wasStopped = synchronized(playerLock) { myPlayGen <= stoppedGeneration }
                if (VoiceManager.isCurrent(gen)) {
                    VoiceManager.release(gen)
                    // Stop ki wajah se fail hua ho to onError mat bulao:
                    // warna Piper fallback wahi jumla bol deta hai jo
                    // user ne abhi roka tha (stop ke baad bhi awaz).
                    if (!wasStopped) onError()
                } else {
                    VoiceManager.release(gen)
                }
            }
        }.start()
        return true
    }

    private fun releasePlayer(mp: MediaPlayer?) {
        if (mp == null) return
        synchronized(playerLock) {
            if (player === mp) player = null
        }
        try { mp.stop() } catch (e: Exception) { }
        try { mp.release() } catch (e: Exception) { }
    }

    /** Bajna band karo (naya jawab aate hi, ya stop button se). */
    fun stop() {
        stopRequested = true
        val mp: MediaPlayer?
        synchronized(playerLock) {
            // Is waqt tak ka aakhri play "stopped" - us ke callbacks
            // (pack done / onDone / onError) ab dab jayenge.
            stoppedGeneration = playGeneration
            mp = player
            player = null
        }
        if (mp != null) {
            // Marker sirf tab jab waqai kuch baj raha tha aur ruka:
            // khaali stop par "pack stopped" likhna test ko dhoka deta
            // hai (run #220: marker aaya, hello phir bhi poori baji).
            Log.d(TAG, "pack stopped")
            try { mp.stop() } catch (e: Exception) { }
            try { mp.release() } catch (e: Exception) { }
        } else {
            Log.d(TAG, "pack stop: nothing playing")
        }
    }
}
