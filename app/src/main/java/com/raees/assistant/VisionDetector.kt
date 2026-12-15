package com.raees.assistant

import android.graphics.Bitmap
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.objects.DetectedObject
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.ObjectDetector
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.TimeUnit

/**
 * Vision v0.2.0 Step 1: offline detection engine (ML Kit).
 *
 * Faisla — ML Kit, MediaPipe nahi (Step 1 report mein poori wajah):
 * ML Kit ke teeno detectors (object, face, text) ke models aur
 * native libs Google Play Services se aate hain, har ABI ke liye
 * sahi wale (x86_64 emulator ke liye x86_64 wale). Is se Step 1
 * wala Houdini/SIGILL khatra nahi hai (Vosk lesson: bundled ARM
 * .so x86_64 emulator par crash karta hai, aur abiFilters sirf
 * arm64 + armeabi pack karte hain). MediaPipe ka AAR bhi bundled
 * native libs lata hai jo abiFilters se arm-only rehte, is liye
 * emulator par wo bhi unavailable hota — faida nahi. ML Kit ka
 * model pehli dafa download hota hai, us ke baad poora offline
 * hai, photo phone se bahar nahi jati.
 *
 * - Object detection: ML Kit default model (STREAM_MODE live,
 *   SINGLE_IMAGE_MODE photo). Labels coarse hote hain (Home good,
 *   Food, Place...), Urdu map neeche hai, unknown label English
 *   mein wesa hi rehta hai (guess nahi).
 * - Face detection: sirf gin ta hai (faces=N), naam kisi ka nahi
 *   (hard rule: naam sirf trusted circle ka, Step 3 mein).
 * - Text (OCR): ML Kit Latin recognizer. Poora OCR/scene Step 2
 *   mein aayega; Step 1 mein rasta aur availability verify hoti hai.
 *
 * Honest fallback: Play Services ya model na ho to detector
 * throw karta hai. analyse() aik dafa 8 second ruk kar retry
 * karta hai (pehli dafa model download ho raha hota hai), phir
 * bhi na chale to ran=false aur reason saaf likhta hai — fake
 * marker kabhi nahi. Emulator par camera-back none hai, is liye
 * live frame test front camera se hota hai (VisionActivity).
 *
 * Fix round 6 (10 Dec 2026, round 5 saboot): upar wala "ML Kit
 * ke models Play Services se per-ABI aate hain, is liye Houdini /
 * SIGILL khatra nahi" wala dawa object detection ke liye GALAT
 * nikla — ML Kit object-detection 17.0.1 ka native MediaPipe code
 * (vkp-mediapipe thread) x86_64 emulator par pehli inference par
 * deterministic SIGSEGV deta hai (round 5: 16 analyse starts, 16
 * SIGSEGV, fault addr 0x1ffffffff8, 0 completions). Ye hang nahi,
 * crash hai — in-process watchdog is se nahi bach sakta (process
 * ke sath mar jata hai). Is liye analyseOnce() x86_64 par object
 * detector chalata hi nahi (NativeSupport.isX86, marker "vision
 * object skipped x86_64") aur face + text se aage barhta hai, taake
 * OCR/scene/PointAsk/online ask ki plumbing emulator par verify ho
 * sake. Asal arm64 phone par object detection wese hi chalta hai.
 * enableClassification() band nahi kiya — round 5 log mein
 * classifier init kaamyab hua ("Succeeded in initializing
 * classifier"), crash us ke baad pehli inference par aaya, aur
 * labels ke baghair asal phone par sab kuch "cheez" ho jata.
 *
 * analyse() kabhi main thread par nahi chalana: Tasks.await
 * block karta hai. Hook aur VisionActivity dono background
 * thread par chalate hain.
 */
object VisionDetector {

    private const val TAG = "RaeesVision"
    private const val AWAIT_SECONDS = 10L
    private const val RETRY_WAIT_MS = 10000L
    private const val MAX_SIDE_PX = 1280
    private const val MAX_TEXT_CHARS = 500

    // Fix round 5: analyse() ka hard overall timeout. Andruni
    // worst case ~110s hai (3 tries x 30s + 2x10s waits), lekin
    // round 4 mein warm-up 300s mein bhi return nahi hui — koi
    // uncapped jagah (getClient / model download / Tasks.await ke
    // bahar) atki thi. Is se zyada waqt lage to watchdog "vision
    // analyse stuck" marker ke sath honest ran=false wapas karta
    // hai, taake caller (hook / activity) aage barh sake.
    private const val ANALYSE_TOTAL_TIMEOUT_MS = 150_000L

    data class VisionObject(
        val labelUrdu: String,
        val labelEn: String,
        val confidence: Float,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    )

    data class VisionResult(
        val objects: List<VisionObject>,
        val faces: Int,
        val text: String,
        val ran: Boolean,
        val reason: String
    )

    /** ML Kit object labels (coarse categories) ka Urdu map. */
    private val URDU_LABELS = mapOf(
        "Home good" to "ghar ki cheez",
        "Fashion good" to "kapre",
        "Food" to "khana",
        "Place" to "jagah",
        "Plant" to "poda"
    )

    private fun urduLabel(english: String): String =
        URDU_LABELS[english] ?: english

    @Volatile
    private var objectDetector: ObjectDetector? = null

    @Volatile
    private var faceDetector: FaceDetector? = null

    @Volatile
    private var textRecognizer: TextRecognizer? = null

    // Fix round 5: analyse() kis phase par hai (stuck marker ke
    // liye): start / client-object / object / client-face / face /
    // client-text / text / done. Kaunsa detector ya getClient atka,
    // ye logcat se pata chalta hai.
    @Volatile
    private var lastPhase = "start"

    private fun phase(name: String) {
        lastPhase = name
        Log.d(TAG, "vision analyse phase=$name")
    }

    // Fix round 6: x86_64 emulator par ML Kit object detection
    // deterministic SIGSEGV deta hai (round 5: 16/16, pehli
    // inference par, vkp-mediapipe thread). Wahan object detector
    // chalana hi nahi — face + text se aage barho. Asal arm64
    // phone par isX86 false hai, wahan object detection wese hi
    // chalta hai (NativeSupport ka primary-ABI guard, Vosk/Sherpa
    // wala hi pattern).
    private fun skipObjectDetection(): Boolean = NativeSupport.isX86

    @Synchronized
    private fun objectClient(): ObjectDetector {
        return objectDetector ?: ObjectDetection.getClient(
            ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
                .enableMultipleObjects()
                .enableClassification()
                .build()
        ).also { objectDetector = it }
    }

    @Synchronized
    private fun faceClient(): FaceDetector {
        return faceDetector ?: FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
                .build()
        ).also { faceDetector = it }
    }

    @Synchronized
    private fun textClient(): TextRecognizer {
        return textRecognizer ?: TextRecognition.getClient(
            TextRecognizerOptions.DEFAULT_OPTIONS
        ).also { textRecognizer = it }
    }

    /** Bara bitmap chhota karo (memory safety, 4 GB phone). */
    private fun downscale(bitmap: Bitmap): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= MAX_SIDE_PX) return bitmap
        val scale = MAX_SIDE_PX.toFloat() / longest.toFloat()
        val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    private class AttemptResult(
        val objects: List<VisionObject>?,
        val faces: Int?,
        val text: String?,
        val reasons: List<String>
    )

    private fun analyseOnce(image: InputImage): AttemptResult {
        val reasons = mutableListOf<String>()
        var objects: List<VisionObject>? = null
        var faces: Int? = null
        var text: String? = null
        var start = System.currentTimeMillis()
        if (skipObjectDetection()) {
            // Fix round 6: x86_64 emulator par ML Kit object
            // detection pehli inference par SIGSEGV se poora
            // process maar deta hai (round 5: 16/16) — chalao hi
            // nahi. Face + text se aage barho. objects null rehta
            // hai (retry sirf face/text ke liye hota hai), reason
            // mein skip likha jata hai taake log mein saaf ho.
            Log.d(
                TAG,
                "vision object skipped x86_64 abi=${NativeSupport.primaryAbi}"
            )
            reasons.add("object: skipped x86_64 (ML Kit object detection SIGSEGV)")
        } else {
            try {
                phase("client-object")
                val objectClientInstance = objectClient()
                phase("object")
                val found = Tasks.await(
                    objectClientInstance.process(image), AWAIT_SECONDS, TimeUnit.SECONDS
                )
                val foundList = found.map { detected: DetectedObject ->
                    val best = detected.labels.maxByOrNull { it.confidence }
                    val labelEn = best?.text ?: "cheez"
                    val box = detected.boundingBox
                    VisionObject(
                        labelUrdu = urduLabel(labelEn),
                        labelEn = labelEn,
                        confidence = best?.confidence ?: 0f,
                        left = box.left,
                        top = box.top,
                        right = box.right,
                        bottom = box.bottom
                    )
                }
                objects = foundList
                Log.d(
                    TAG,
                    "vision detect object ms=${System.currentTimeMillis() - start} " +
                        "ok=true objects=${foundList.size}"
                )
            } catch (e: Throwable) {
                Log.d(
                    TAG,
                    "vision detect object ms=${System.currentTimeMillis() - start} " +
                        "ok=false reason=${e.message}"
                )
                reasons.add("object: ${e.message}")
            }
        }
        start = System.currentTimeMillis()
        try {
            phase("client-face")
            val faceClientInstance = faceClient()
            phase("face")
            val foundFaces = Tasks.await(
                faceClientInstance.process(image), AWAIT_SECONDS, TimeUnit.SECONDS
            )
            faces = foundFaces.size
            Log.d(
                TAG,
                "vision detect face ms=${System.currentTimeMillis() - start} " +
                    "ok=true faces=${foundFaces.size}"
            )
        } catch (e: Throwable) {
            Log.d(
                TAG,
                "vision detect face ms=${System.currentTimeMillis() - start} " +
                    "ok=false reason=${e.message}"
            )
            reasons.add("face: ${e.message}")
        }
        start = System.currentTimeMillis()
        try {
            phase("client-text")
            val textClientInstance = textClient()
            phase("text")
            val foundText = Tasks.await(
                textClientInstance.process(image), AWAIT_SECONDS, TimeUnit.SECONDS
            )
            text = foundText.text.trim().take(MAX_TEXT_CHARS)
            Log.d(
                TAG,
                "vision detect text ms=${System.currentTimeMillis() - start} " +
                    "ok=true textLen=${foundText.text.length}"
            )
        } catch (e: Throwable) {
            Log.d(
                TAG,
                "vision detect text ms=${System.currentTimeMillis() - start} " +
                    "ok=false reason=${e.message}"
            )
            reasons.add("text: ${e.message}")
        }
        return AttemptResult(objects, faces, text, reasons)
    }

    /**
     * Bitmap par object + face + text chalao. Background thread par
     * hi chalana. Pehli koshish mein teeno fail hon to 10 second ruk
     * kar dobara koshish karta hai (zyada se zyada 3 koshish; model
     * download ka waqt). Kam se kam aik detector chale to ran=true;
     * teeno fail hon to ran=false aur reason mein wajah.
     *
     * Fix round 4: shuru mein "vision analyse start", har detector
     * ke liye alag "vision detect object/face/text ms=... ok=..." aur
     * akhir mein "vision detect ... ms=..." — taake slow vs hang aur
     * kaunsa detector slow hai, ye logcat se pata chale. Pehli
     * analyse se pehle warm-up hook (TestHookReceiver "warmup")
     * models download karwata hai.
     *
     * Fix round 5: watchdog — analyse() ka asal kaam worker thread
     * par chalta hai aur caller join(ANALYSE_TOTAL_TIMEOUT_MS) se
     * rukta hai. Andruni worst case ~110s hai, lekin round 4 mein
     * warm-up 300s mein bhi return nahi hui (koi uncapped jagah:
     * getClient / model download). Timeout par "vision analyse
     * stuck phase=<lastPhase>" marker ke sath honest ran=false
     * wapas, taake aik atki hui analyse caller ko hamesha ke liye
     * na roke. Atka hua worker daemon thread hai (process ko zinda
     * nahi rakhta); us ke der se aane wale markers logcat mein
     * phir bhi faida dete hain. analyse() kabhi throw nahi karta.
     */
    fun analyse(bitmap: Bitmap, mode: VisionMode): VisionResult {
        Log.d(
            TAG,
            "vision analyse start mode=${mode.name} w=${bitmap.width} h=${bitmap.height}"
        )
        lastPhase = "start"
        var result: VisionResult? = null
        var workerFailed: String? = null
        val worker = Thread {
            try {
                result = analyseInternal(bitmap, mode)
            } catch (e: Throwable) {
                workerFailed = "${e.javaClass.simpleName}: ${e.message}"
            }
        }.apply {
            name = "vision-analyse"
            isDaemon = true
            start()
        }
        val joined = try {
            worker.join(ANALYSE_TOTAL_TIMEOUT_MS)
            true
        } catch (e: InterruptedException) {
            false
        }
        if (!joined || worker.isAlive) {
            Log.d(
                TAG,
                "vision analyse stuck phase=$lastPhase ms=$ANALYSE_TOTAL_TIMEOUT_MS mode=${mode.name}"
            )
            return VisionResult(
                objects = emptyList(), faces = 0, text = "",
                ran = false,
                reason = "timeout ${ANALYSE_TOTAL_TIMEOUT_MS}ms phase=$lastPhase"
            )
        }
        val done = result
        if (done != null) return done
        Log.d(TAG, "vision analyse worker failed reason=$workerFailed")
        return VisionResult(
            objects = emptyList(), faces = 0, text = "",
            ran = false, reason = "internal error: $workerFailed"
        )
    }

    /** Analyse ka asal kaam (watchdog worker thread par chalta hai). */
    private fun analyseInternal(bitmap: Bitmap, mode: VisionMode): VisionResult {
        val startMs = System.currentTimeMillis()
        val scaled = downscale(bitmap)
        val image = InputImage.fromBitmap(scaled, 0)
        var attempt = analyseOnce(image)
        var tries = 1
        // Pehli dafa model download ho raha hota hai, is liye
        // teeno fail hon to 10 second ruk kar dobara koshish karo
        // (zyada se zyada 3 koshish, kul ~30 second).
        while ((attempt.objects == null && attempt.faces == null && attempt.text == null) && tries < 3) {
            Log.d(TAG, "vision detect retry $tries: pehli koshish fail, 10s ruk kar dobara")
            try {
                Thread.sleep(RETRY_WAIT_MS)
            } catch (ignored: InterruptedException) {
            }
            val next = analyseOnce(image)
            attempt = AttemptResult(
                objects = next.objects ?: attempt.objects,
                faces = next.faces ?: attempt.faces,
                text = next.text ?: attempt.text,
                reasons = attempt.reasons + next.reasons
            )
            tries++
        }
        val ran = attempt.objects != null || attempt.faces != null || attempt.text != null
        val reason = if (ran) {
            val missing = attempt.reasons.joinToString("; ")
            if (missing.isEmpty()) "ok" else "partial: $missing"
        } else {
            attempt.reasons.joinToString("; ").ifBlank { "unknown" }
        }
        val result = VisionResult(
            objects = attempt.objects ?: emptyList(),
            faces = attempt.faces ?: 0,
            text = attempt.text ?: "",
            ran = ran,
            reason = reason
        )
        val elapsedMs = System.currentTimeMillis() - startMs
        Log.d(
            TAG,
            "vision detect mode=${mode.name} objects=${result.objects.size} " +
                "faces=${result.faces} textLen=${result.text.length} ran=${result.ran} reason=${result.reason} ms=$elapsedMs"
        )
        return result
    }

    /** Detectors band karo (VisionActivity onDestroy se). */
    fun release() {
        try { objectDetector?.close() } catch (ignored: Exception) {}
        try { faceDetector?.close() } catch (ignored: Exception) {}
        try { textRecognizer?.close() } catch (ignored: Exception) {}
        objectDetector = null
        faceDetector = null
        textRecognizer = null
    }
}
