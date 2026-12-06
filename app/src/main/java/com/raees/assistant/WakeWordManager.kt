package com.raees.assistant

import android.content.Context
import android.util.Log
import com.rementia.openwakeword.lib.model.DetectionMode
import com.rementia.openwakeword.lib.WakeWordEngine
import com.rementia.openwakeword.lib.model.WakeWordModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

/**
 * Stage 2 (v0.1.8) Wake word manager: "Hey Raees" bolo to Raees jaag jaye,
 * bina button dabaye.
 *
 * Do raste hain, pehla jo mile wo chalta hai:
 * 1. openWakeWord (behtar accuracy): custom "Raees" model, Colab se train
 *    hoga (user ke audio samples se). Teen ONNX files chahiye:
 *    raees.onnx, melspectrogram.onnx, embedding_model.onnx. Ye files
 *    filesDir/wakeword/ me hon ya assets me. Jab tak teenon nahi,
 *    rasta 2 chalta hai.
 * 2. Vosk keyword mode fallback (pehle se kaam karta hai): chhota English
 *    model "raees" sunta hai.
 *
 * Note: openWakeWord engine apne shared models (melspectrogram.onnx aur
 * embedding_model.onnx) assets se dhoondta hai. Agar wo sirf filesDir me
 * hon to engine fail ho sakta hai, tab bhi Vosk fallback chalta hai, app
 * kabhi crash nahi karta. Model files ka download PacksManager me agle
 * step me judenga.
 */
class WakeWordManager(private val context: Context) {

    companion object {
        private const val TAG = "RaeesWakeWord"
        const val MODEL_DIR_NAME = "wakeword"
        const val RAEES_MODEL_NAME = "raees.onnx"
        const val MEL_MODEL_NAME = "melspectrogram.onnx"
        const val EMBEDDING_MODEL_NAME = "embedding_model.onnx"
        private const val WAKE_THRESHOLD = 0.5f
        private const val COOLDOWN_MS = 3000L

        fun modelDir(context: Context): File =
            File(context.filesDir, MODEL_DIR_NAME)

        private fun fileModelPath(context: Context, name: String): String? {
            val file = File(modelDir(context), name)
            return if (file.exists()) file.absolutePath else null
        }

        private fun assetModelExists(context: Context, path: String): Boolean {
            return try {
                context.assets.open(path).close()
                true
            } catch (e: Exception) {
                false
            }
        }

        private fun modelAvailable(context: Context, name: String): Boolean {
            if (fileModelPath(context, name) != null) return true
            if (assetModelExists(context, "$MODEL_DIR_NAME/$name")) return true
            return assetModelExists(context, name)
        }

        /** Teenon openWakeWord files hon to hi openWakeWord chalega. */
        fun openWakeWordReady(context: Context): Boolean {
            if (!NativeSupport.isNativeSupported) {
                // x86_64: WakeWordEngine ONNX Runtime native lib mangta
                // hai (arm-only) — SIGILL se bachne ke liye kabhi na chalao.
                return false
            }
            return modelAvailable(context, RAEES_MODEL_NAME) &&
                modelAvailable(context, MEL_MODEL_NAME) &&
                modelAvailable(context, EMBEDDING_MODEL_NAME)
        }
    }

    private val appContext: Context = context.applicationContext
    private var engine: WakeWordEngine? = null
    private var vosk: VoskHelper? = null
    private var scope: CoroutineScope? = null
    private var running = false
    private var fallbackStarted = false

    /** Wake word sunna mumkin hai ya nahi (koi aik rasta ho). */
    fun canListen(): Boolean {
        return openWakeWordReady(appContext) || VoskHelper(appContext).isVoskUsable()
    }

    fun isRunning(): Boolean = running

    /**
     * Sunna shuru karo. Wake word mile to onWake aik dafa chalta hai,
     * phir sunna band ho jata hai (caller dobara start kare).
     */
    fun start(onWake: () -> Unit) {
        if (running) return
        running = true
        fallbackStarted = false
        if (openWakeWordReady(appContext)) {
            try {
                val modelPath = fileModelPath(appContext, RAEES_MODEL_NAME)
                    ?: "$MODEL_DIR_NAME/$RAEES_MODEL_NAME"
                val models = listOf(
                    WakeWordModel("Raees", modelPath, threshold = WAKE_THRESHOLD)
                )
                engine = WakeWordEngine(
                    context = appContext,
                    models = models,
                    detectionMode = DetectionMode.SINGLE_BEST,
                    detectionCooldownMs = COOLDOWN_MS
                )
                engine?.start()
                scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
                scope?.launch {
                    try {
                        engine?.detections?.collect { detection ->
                            Log.d(TAG, "Wake word detected: ${detection.model.name} score=${detection.score}")
                            if (running) {
                                running = false
                                onWake()
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Wake word flow failed, Vosk fallback: ${e.message}")
                        if (running) startVoskFallback(onWake)
                    }
                }
                Log.d(TAG, "openWakeWord listening started")
                return
            } catch (e: Exception) {
                Log.e(TAG, "openWakeWord start failed, Vosk fallback: ${e.message}")
                releaseEngine()
            }
        }
        startVoskFallback(onWake)
    }

    private fun startVoskFallback(onWake: () -> Unit) {
        if (fallbackStarted) return
        fallbackStarted = true
        val helper = VoskHelper(appContext)
        if (!helper.isVoskUsable()) {
            Log.e(TAG, "Vosk model bhi nahi hai, wake word sunna mumkin nahi")
            running = false
            return
        }
        vosk = helper
        helper.startListening(true, object : VoskHelper.Listener {
            override fun onPartial(text: String, level: Float) {}
            override fun onFinal(text: String) {
                if (text.lowercase().contains("raees")) {
                    running = false
                    onWake()
                }
            }

            override fun onError(message: String) {
                running = false
            }
        })
        Log.d(TAG, "Vosk keyword fallback listening started")
    }

    fun stop() {
        running = false
        releaseEngine()
        try {
            vosk?.stopListening()
        } catch (e: Exception) {
        }
        vosk = null
        try {
            scope?.cancel()
        } catch (e: Exception) {
        }
        scope = null
    }

    private fun releaseEngine() {
        try {
            engine?.stop()
        } catch (e: Exception) {
        }
        try {
            engine?.release()
        } catch (e: Exception) {
        }
        engine = null
    }
}
