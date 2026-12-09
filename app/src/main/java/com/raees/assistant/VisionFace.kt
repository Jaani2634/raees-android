package com.raees.assistant

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

/**
 * Vision v0.2.0 Step 3: face trusted circle + emotion reading.
 *
 * Plan Section 5 step 3, functions 4 aur 6, hard rules Section 7:
 * - Face pehchan sirf trusted circle ki. Junaid aur ghar wale
 *   (Step 8 TrustedCircle allowlist, Level 1 ya 2) — un ka naam
 *   batata hai. Baqi chehron ko sirf "insan" kehta hai, naam nahi.
 * - Emotion reading sirf Junaid ki ijazat se (flag default OFF).
 *   Chehre se mood: khush, thaka hua, pareshan. Rule-based hai,
 *   koi bada emotion model nahi.
 * - Face ka data sirf phone par: template Keystore se encrypt
 *   karke file mein (faceprint_<naam>.enc, VoiceprintManager
 *   wala pattern), server par kabhi nahi jata, koi upload hai
 *   hi nahi.
 * - Face swap kabhi nahi (standing rule). Payment ya OTP camera
 *   ya photo se kabhi nahi. Guess nahi karta.
 *
 * Honest limit (saaf likha hai): ye halka sa landmark template
 * match hai, koi bada face-recognition model nahi. ML Kit face
 * ke 7 landmarks se 8 normalized distances bante hain, un ka
 * mean absolute difference match karta hai. Is liye threshold
 * sakht hai (score 0.95 ya zyada): ghalat naam batana (stranger
 * ko trusted kehna) naam na batane se zyada bura hai. Real
 * phone par alag roshni ya angle par match na bhi ho to saaf
 * kehta hai "insan", guess nahi karta.
 *
 * ML Kit face model pehli dafa download ho sakta hai:
 * detectFaces() aik dafa 10 second ruk kar retry karta hai
 * (VisionDetector wala pattern), phir bhi na chale to ran=false
 * aur reason saaf — fake marker kabhi nahi.
 *
 * Emulator par koi real face nahi hota: enroll/verify ke test
 * synthetic vectors se hote hain (log mein "synthetic" saaf
 * hai), real face ka dawa nahi. Real face ka test real phone
 * par hoga.
 *
 * Thread rule: enroll/verify/detect kabhi main thread par nahi
 * (Tasks.await block karta hai, Room bhi main thread par mana
 * hai). Hook aur VisionActivity dono background thread par
 * chalate hain.
 *
 * Log markers: "faceprint enrolled", "face enroll not trusted",
 * "face match", "face nomatch", "face no templates",
 * "faceprint deleted", "face emotion allowed=",
 * "face emotion off notallowed", "face emotion mood=",
 * "face recognize faces=".
 */
object VisionFace {

    private const val TAG = "RaeesVisionFace"

    /** Match ka threshold: score 0.95 ya zyada (sakht, neeche dekho). */
    const val MATCH_SCORE = 0.95f

    /** Enroll ke liye kam se kam aur zyada se zyada frames. */
    const val MIN_FRAMES = 3
    const val MAX_FRAMES = 5

    private const val PREFS_NAME = "vision_face_prefs"
    private const val KEY_EMOTION_ALLOWED = "emotion_allowed"

    private const val AWAIT_SECONDS = 10L
    private const val RETRY_WAIT_MS = 10000L

    /** Template vector ki lambai (8 normalized distances). */
    const val VECTOR_SIZE = 8

    @Volatile
    private var faceDetector: FaceDetector? = null

    /** Aakhri pehchan ki line (VisionActivity facesLine mein dikhti hai). */
    @Volatile
    var lastLine: String? = null
        private set

    data class FaceMatch(val name: String, val score: Float)

    data class DetectedFace(
        val vector: FloatArray?,
        val smile: Float?,
        val eyeOpenLeft: Float?,
        val eyeOpenRight: Float?
    )

    data class FaceDetectResult(
        val faces: List<DetectedFace>,
        val ran: Boolean,
        val reason: String
    )

    data class RecognizedFace(
        val name: String?,
        val score: Float,
        val emotionKey: String?
    )

    // ---- Pure functions (koi Android API nahi, test karna aasan) ----

    private fun dist(
        a: Pair<Float, Float>,
        b: Pair<Float, Float>
    ): Float {
        val dx = a.first - b.first
        val dy = a.second - b.second
        return sqrt(dx * dx + dy * dy)
    }

    /**
     * 7 landmarks se 8 normalized distances banao. Points ke naam:
     * leftEye, rightEye, nose, leftMouth, rightMouth, leftCheek,
     * rightCheek. Koi point na ho ya width/height 0 ho to null.
     */
    fun vectorFromPoints(
        points: Map<String, Pair<Float, Float>>,
        faceWidth: Float,
        faceHeight: Float
    ): FloatArray? {
        if (faceWidth <= 0f || faceHeight <= 0f) return null
        val leftEye = points["leftEye"] ?: return null
        val rightEye = points["rightEye"] ?: return null
        val nose = points["nose"] ?: return null
        val leftMouth = points["leftMouth"] ?: return null
        val rightMouth = points["rightMouth"] ?: return null
        val leftCheek = points["leftCheek"] ?: return null
        val rightCheek = points["rightCheek"] ?: return null
        val midMouth = Pair(
            (leftMouth.first + rightMouth.first) / 2f,
            (leftMouth.second + rightMouth.second) / 2f
        )
        return floatArrayOf(
            dist(leftEye, rightEye) / faceWidth,
            dist(nose, leftEye) / faceWidth,
            dist(nose, rightEye) / faceWidth,
            dist(leftMouth, rightMouth) / faceWidth,
            dist(leftEye, leftMouth) / faceWidth,
            dist(rightEye, rightMouth) / faceWidth,
            dist(leftCheek, rightCheek) / faceWidth,
            dist(nose, midMouth) / faceHeight
        )
    }

    /** ML Kit Face se template vector banao (landmarks se). */
    fun vectorFromFace(face: Face): FloatArray? {
        val box = face.boundingBox
        if (box.width() <= 0 || box.height() <= 0) return null
        val points = mutableMapOf<String, Pair<Float, Float>>()
        val landmarkTypes = mapOf(
            FaceLandmark.LEFT_EYE to "leftEye",
            FaceLandmark.RIGHT_EYE to "rightEye",
            FaceLandmark.NOSE_BASE to "nose",
            FaceLandmark.MOUTH_LEFT to "leftMouth",
            FaceLandmark.MOUTH_RIGHT to "rightMouth",
            FaceLandmark.LEFT_CHEEK to "leftCheek",
            FaceLandmark.RIGHT_CHEEK to "rightCheek"
        )
        for ((type, key) in landmarkTypes) {
            val mark = face.getLandmark(type) ?: return null
            val pos = mark.position
            points[key] = Pair(pos.x, pos.y)
        }
        return vectorFromPoints(points, box.width().toFloat(), box.height().toFloat())
    }

    /** Do vectors ka mean absolute difference (0 se 1). */
    fun meanAbsDistance(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 1f
        var sum = 0f
        for (i in a.indices) {
            val d = a[i] - b[i]
            sum += if (d < 0f) -d else d
        }
        return sum / a.size
    }

    /** Score 0 se 1: 1 matlab aik jesa, 0 matlab bilkul alag. */
    fun score(a: FloatArray, b: FloatArray): Float =
        (1f - meanAbsDistance(a, b)).coerceIn(0f, 1f)

    /** Score match hai ya nahi (sakht threshold 0.95). */
    fun isMatch(matchScore: Float): Boolean = matchScore >= MATCH_SCORE

    /** Kai frames ka average template banao. */
    fun average(vectors: List<FloatArray>): FloatArray? {
        if (vectors.isEmpty()) return null
        val size = vectors[0].size
        if (vectors.any { it.size != size }) return null
        val out = FloatArray(size)
        for (v in vectors) {
            for (i in v.indices) out[i] += v[i]
        }
        for (i in out.indices) out[i] /= vectors.size.toFloat()
        return out
    }

    /**
     * Emotion ka rule-based andaza (ML Kit classification se):
     * smile 0.7 ya zyada ho to khush; dono aankhein aadhi se kam
     * khuli hon to thaka hua; smile bohat kam aur aankhein poori
     * khuli hon to pareshan; warna pata nahi. Ye andaza hai, koi
     * bara emotion model nahi — is liye "pata nahi" bhi aik
     * jawab hai, guess nahi.
     */
    fun emotionFromClassification(
        smile: Float?,
        eyeOpenLeft: Float?,
        eyeOpenRight: Float?
    ): String {
        if (smile != null && smile >= 0.7f) return "khush"
        val eyeAvg = if (eyeOpenLeft != null && eyeOpenRight != null) {
            (eyeOpenLeft + eyeOpenRight) / 2f
        } else {
            null
        }
        if (eyeAvg != null && eyeAvg < 0.35f) return "thaka"
        if (smile != null && smile < 0.2f && eyeAvg != null && eyeAvg > 0.6f) {
            return "pareshan"
        }
        return "unknown"
    }

    /** Emotion key ka Urdu lafz (screen ke liye). */
    fun emotionUrdu(key: String): String = when (key) {
        "khush" -> "khush"
        "thaka" -> "thaka hua"
        "pareshan" -> "pareshan"
        else -> "pata nahi"
    }

    /**
     * Synthetic test vectors (emulator ke liye, log mein saaf
     * hai ke ye synthetic hain, real face nahi):
     * - "base": trusted template ki buniyad.
     * - "near": base se sirf 2% farq (wahi shakhs, doosri photo).
     * - "near2": base se 2% farq, doosri taraf (teesra frame).
     * - "stranger": saaf alag ratios (doosra shakhs).
     * near ka score ~0.99 (match), stranger ka ~0.88 (nomatch).
     */
    fun syntheticVector(kind: String): FloatArray = when (kind) {
        "near" -> floatArrayOf(
            0.3264f, 0.2744f, 0.2856f, 0.441f,
            0.357f, 0.343f, 0.561f, 0.294f
        )
        "near2" -> floatArrayOf(
            0.3136f, 0.2856f, 0.2744f, 0.459f,
            0.343f, 0.357f, 0.539f, 0.306f
        )
        "stranger" -> floatArrayOf(
            0.45f, 0.38f, 0.20f, 0.60f,
            0.50f, 0.25f, 0.70f, 0.18f
        )
        else -> floatArrayOf(
            0.32f, 0.28f, 0.28f, 0.45f,
            0.35f, 0.35f, 0.55f, 0.30f
        )
    }

    // ---- Emotion permission (default OFF, sirf Junaid ki ijazat se) ----

    /** Emotion parhna allowed hai ya nahi (default band). */
    fun isEmotionAllowed(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_EMOTION_ALLOWED, false)
    }

    /** Emotion ki ijazat do ya band karo (sirf user khud). */
    fun setEmotionAllowed(context: Context, allowed: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_EMOTION_ALLOWED, allowed).apply()
        Log.d(TAG, "face emotion allowed=$allowed")
    }

    /**
     * Emotion ki Urdu line banao (ijazat ho to), lastLine bhi set
     * karo. Ijazat na ho to null aur "off notallowed" marker.
     */
    fun emotionLine(
        context: Context,
        smile: Float?,
        eyeOpenLeft: Float?,
        eyeOpenRight: Float?
    ): String? {
        if (!isEmotionAllowed(context)) {
            Log.d(TAG, "face emotion off notallowed")
            return null
        }
        val key = emotionFromClassification(smile, eyeOpenLeft, eyeOpenRight)
        Log.d(TAG, "face emotion mood=$key")
        val line = emotionUrdu(key)
        lastLine = line
        return line
    }

    // ---- Faceprint storage (sirf phone par, Keystore encrypted) ----

    /** Naam se faceprint file ka naam. */
    fun fileNameFor(name: String): String {
        val safe = name.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "guest" }
        return "faceprint_$safe.enc"
    }

    private fun faceprintFile(context: Context, name: String): File =
        File(context.filesDir, fileNameFor(name))

    private fun serialize(vector: FloatArray): String =
        vector.joinToString(",") { it.toString() }

    private fun deserialize(saved: String): FloatArray? {
        return try {
            if (saved.isBlank()) return null
            val parts = saved.split(",")
            val out = FloatArray(parts.size)
            for (i in parts.indices) {
                out[i] = parts[i].toFloatOrNull() ?: return null
            }
            if (out.size != VECTOR_SIZE) null else out
        } catch (e: Exception) {
            null
        }
    }

    private fun storedVector(context: Context, name: String): FloatArray? {
        return try {
            val file = faceprintFile(context, name)
            if (!file.exists()) return null
            val encoded = file.readText().trim()
            val plain = KeystoreHelper.decrypt(encoded) ?: return null
            deserialize(String(plain))
        } catch (e: Exception) {
            Log.d(TAG, "faceprint parhna nahi hua: ${e.message}")
            null
        }
    }

    /** Enroll hue naam (files se). */
    fun enrolledNames(context: Context): List<String> {
        return try {
            context.filesDir.listFiles()
                ?.filter { it.name.startsWith("faceprint_") && it.name.endsWith(".enc") }
                ?.map { it.name.removePrefix("faceprint_").removeSuffix(".enc") }
                ?.sorted()
                ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Trusted contact ko ensure karo: allowlist mein na ho to
     * Level 1 family mein jor do (background thread par hi).
     * Pehle se ho to kuch nahi karta. 5 second tak intezar.
     */
    fun ensureTrustedContact(context: Context, name: String, level: Int): Boolean {
        if (TrustedCircle.levelFor(context, name, "") != null) return true
        val latch = CountDownLatch(1)
        var addedId = -1L
        TrustedCircle.addContact(context, name, "", level) { id ->
            addedId = id
            latch.countDown()
        }
        return try {
            latch.await(5, TimeUnit.SECONDS)
            addedId > 0
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Face enroll karo: naam trusted circle mein hona chahiye,
     * warna mana kar do (stranger enroll nahi hota). 3 se 5
     * frames chahiye. Template encrypt karke file mein save hota
     * hai, server par kabhi nahi jata.
     */
    fun enroll(context: Context, name: String, vectors: List<FloatArray>): Boolean {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            Log.d(TAG, "face enroll nahi hua khaali naam")
            return false
        }
        if (TrustedCircle.levelFor(context, cleanName, "") == null) {
            Log.d(TAG, "face enroll not trusted name=$cleanName")
            return false
        }
        if (vectors.size < MIN_FRAMES || vectors.size > MAX_FRAMES) {
            Log.d(TAG, "face enroll nahi hua frames=${vectors.size}")
            return false
        }
        val template = average(vectors) ?: return false
        return try {
            val encoded = KeystoreHelper.encrypt(serialize(template).toByteArray())
            if (encoded == null) {
                Log.d(TAG, "face enroll encrypt nahi hua")
                return false
            }
            faceprintFile(context, cleanName).writeText(encoded)
            Log.d(TAG, "faceprint enrolled name=$cleanName frames=${vectors.size}")
            true
        } catch (e: Exception) {
            Log.d(TAG, "face enroll nahi hua: ${e.message}")
            false
        }
    }

    /**
     * Vector se pehchan karo: enrolled templates se best match.
     * Match ho to naam + score, warna null (stranger ko sirf
     * "insan" kaho, naam nahi). Koi template na ho to bhi null.
     */
    fun verify(context: Context, vector: FloatArray): FaceMatch? {
        val names = enrolledNames(context)
        if (names.isEmpty()) {
            Log.d(TAG, "face no templates")
            lastLine = "insan"
            return null
        }
        var bestName: String? = null
        var bestScore = -1f
        for (candidate in names) {
            val stored = storedVector(context, candidate) ?: continue
            val matchScore = score(stored, vector)
            if (matchScore > bestScore) {
                bestScore = matchScore
                bestName = candidate
            }
        }
        if (bestName == null || bestScore < 0f) {
            Log.d(TAG, "face nomatch best=$bestScore")
            lastLine = "insan"
            return null
        }
        return if (isMatch(bestScore)) {
            Log.d(TAG, "face match name=$bestName score=$bestScore")
            lastLine = "$bestName (${(bestScore * 100).toInt()}%)"
            FaceMatch(bestName, bestScore)
        } else {
            Log.d(TAG, "face nomatch best=$bestScore")
            lastLine = "insan"
            null
        }
    }

    /** Faceprint delete karo (file khatam). */
    fun delete(context: Context, name: String): Boolean {
        return try {
            val gone = faceprintFile(context, name.trim()).delete()
            lastLine = null
            Log.d(TAG, "faceprint deleted name=${name.trim()}")
            gone
        } catch (e: Exception) {
            Log.d(TAG, "faceprint delete nahi hua: ${e.message}")
            false
        }
    }

    // ---- ML Kit face detection (classification + landmarks) ----

    @Synchronized
    private fun faceClient(): FaceDetector {
        return faceDetector ?: FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
                .build()
        ).also { faceDetector = it }
    }

    /**
     * Bitmap par chehre dhoondo (landmarks + smile + aankhein).
     * Background thread par hi chalana. Pehli dafa model download
     * ho raha ho to 10 second ruk kar dobara koshish karta hai
     * (zyada se zyada 3 koshish, VisionDetector wala pattern).
     */
    fun detectFaces(bitmap: Bitmap): FaceDetectResult {
        val image = InputImage.fromBitmap(bitmap, 0)
        var tries = 0
        var lastError = ""
        while (tries < 3) {
            try {
                val found = Tasks.await(
                    faceClient().process(image), AWAIT_SECONDS, TimeUnit.SECONDS
                )
                val faces = found.map { face ->
                    DetectedFace(
                        vector = vectorFromFace(face),
                        smile = face.smilingProbability,
                        eyeOpenLeft = face.leftEyeOpenProbability,
                        eyeOpenRight = face.rightEyeOpenProbability
                    )
                }
                Log.d(TAG, "face detect faces=${faces.size} tries=${tries + 1}")
                return FaceDetectResult(faces, true, "ok")
            } catch (e: Exception) {
                lastError = e.message ?: "unknown"
                Log.d(TAG, "face detect retry $tries: ${e.message}")
                tries++
                if (tries < 3) {
                    try {
                        Thread.sleep(RETRY_WAIT_MS)
                    } catch (ignored: InterruptedException) {
                    }
                }
            }
        }
        return FaceDetectResult(emptyList(), false, lastError.ifBlank { "unknown" })
    }

    /**
     * Bitmap par chehre pehchano: har chehre ka template banao,
     * trusted se match karo, emotion sirf ijazat ho to. Stranger
     * ka naam null rehta hai (sirf "insan").
     */
    fun recognize(context: Context, bitmap: Bitmap): List<RecognizedFace> {
        val detected = detectFaces(bitmap)
        if (!detected.ran) {
            Log.d(TAG, "face recognize unavailable reason=${detected.reason}")
            return emptyList()
        }
        val emotionOn = isEmotionAllowed(context)
        val out = detected.faces.map { found ->
            val match = found.vector?.let { verify(context, it) }
            val emotionKey = if (emotionOn) {
                emotionFromClassification(
                    found.smile, found.eyeOpenLeft, found.eyeOpenRight
                )
            } else {
                null
            }
            RecognizedFace(match?.name, match?.score ?: -1f, emotionKey)
        }
        val matched = out.count { it.name != null }
        Log.d(TAG, "face recognize faces=${out.size} matched=$matched")
        return out
    }

    /** Detectors band karo (VisionActivity onDestroy se). */
    fun release() {
        try { faceDetector?.close() } catch (ignored: Exception) {}
        faceDetector = null
    }
}
