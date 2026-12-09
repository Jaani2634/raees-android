package com.raees.assistant

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.YuvImage
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Vision v0.2.0 Step 1: Vision screen (plan Section 4).
 *
 * Full-screen camera, beech mein scanning line, upar cyan Vision
 * Eye reactor (pulse jab dekh raha ho), neeche bara mic button,
 * side par 3 modes (Dekho / Parho / Pehchano), object boxes ki
 * jagah Urdu label + confidence percent result mein (overlay
 * boxes Step 5 mein aayenge; Step 1 mein result text mein).
 * Dark background, cyan + amber, gold eye accent.
 *
 * Hard rules (plan Section 7, VisionRules):
 * - Camera sirf yahan on hota hai: onResume mein bind, onPause
 *   mein unbind. Background mein kabhi nahi. Activity band ho to
 *   camera band.
 * - Video save nahi hoti. Photo sirf Save button par save hoti
 *   hai (user kahe to).
 * - Face sirf gin ta hai, naam kisi ka nahi. Guess nahi, samajh
 *   na aaye to "Samajh nahi aaya, dobara dikhao."
 *
 * Camera: CameraX. Pehle back camera, na mile to front camera
 * (emulator `-camera-back none` par chalta hai, is liye fallback
 * lazmi hai). Dono na hon to honest message, crash nahi.
 * Frame analysis har 1 second mein aik frame (plan Section 2),
 * background executor par. Step 2: mic ab asal mein bolta hai
 * (Piper Fasih, na chale to system TTS) — mode ke hisab se scene
 * line ya OCR text. PARHO mode mein Save button OCR text save
 * karta hai (history), baaki modes mein photo save hoti hai.
 *
 * Sirf test hook se khulti hai (manifest exported=false),
 * launcher/home button Step 5 polish mein.
 */
class VisionActivity : AppCompatActivity() {
    /** Royal-aware palette: Royal mein gold/black, warna Hybrid cyan/gold. */
    private val palette get() = RoyalTheme.palette(this)

    private lateinit var previewView: PreviewView
    private lateinit var eyeView: VisionEyeView
    private lateinit var overlayView: VisionOverlayView
    private lateinit var scanningLine: View
    private lateinit var modeLabelView: TextView
    private lateinit var resultView: TextView
    private lateinit var cameraExecutor: ExecutorService

    companion object {
        /**
         * Step 5: aakhri frame ke overlay ki haalat (test hook
         * "overlay" ke liye). VisionActivity ke andar update
         * hoti hai, hook sirf parhta hai.
         */
        @Volatile var lastOverlayBoxes = 0
        @Volatile var lastOverlayW = 0
        @Volatile var lastOverlayH = 0
    }

    private var cameraProvider: ProcessCameraProvider? = null
    private var scanAnimator: ObjectAnimator? = null
    private var currentMode: VisionMode = VisionMode.current
    private var lastFrameAt = 0L
    private var cameraBound = false
    private var lastResult: VisionDetector.VisionResult? = null

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun bigButton(label: String, color: Int, onTap: () -> Unit): Button {
        val button = Button(this).apply {
            text = label
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@VisionActivity, color)
            setTextColor(color)
            setOnClickListener {
                HapticHelper.confirm(this)
                onTap()
            }
        }
        FontHelper.applyTo(button)
        return button
    }

    private fun sectionLabel(label: String): TextView {
        val view = TextView(this).apply {
            text = label
            setTextColor(palette.text)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(view)
        return view
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // cameraExecutor pehle banao: gate se finish() ho to bhi
        // onDestroy mein shutdown() chale (lateinit crash nahi).
        cameraExecutor = Executors.newSingleThreadExecutor()
        // Step 5 (Vision v0.2.0): pehli dafa Vision kholo to
        // 3-step onboarding dikhe (camera permission, trusted
        // circle, pehla test), phir seedha Vision screen.
        // Test hook "open" pehle hi onboarding done kar deta
        // hai, is liye purane script steps wese hi chalte hain.
        if (!VisionOnboarding.isDone(this)) {
            val intent = Intent(this, VisionOnboardingActivity::class.java)
            startActivity(intent)
            finish()
            return
        }
        Log.d("RaeesVision", "vision screen khuli")

        val root = FrameLayout(this).apply {
            setBackgroundColor(palette.bg)
        }

        previewView = PreviewView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(previewView)

        // Step 5 (Vision v0.2.0): AR overlay — object boxes par
        // Urdu label + confidence. Preview ke upar, UI chrome
        // ke neeche. Har frame ke baad analyseFrame update
        // karta hai; camera band ho to clear hota hai.
        overlayView = VisionOverlayView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(overlayView)

        scanningLine = View(this).apply {
            setBackgroundColor(HybridTheme.CYAN)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(4)
            )
            visibility = View.INVISIBLE
        }
        root.addView(scanningLine)

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16), dp(16), dp(16), 0)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        eyeView = VisionEyeView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
        }
        topRow.addView(eyeView)
        val headingView = TextView(this).apply {
            text = getString(R.string.vision_title)
            setTextColor(palette.accent2)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(12), dp(16), 0, 0)
        }
        FontHelper.applyTo(headingView)
        topRow.addView(headingView)
        root.addView(topRow)

        val bottomColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(16))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }
        modeLabelView = sectionLabel(getString(R.string.vision_mode_dekho))
        bottomColumn.addView(modeLabelView)

        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        for (mode in VisionMode.values()) {
            val modeButton = bigButton(mode.urduName, palette.accent) {
                setMode(mode)
            }
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            params.setMargins(dp(4), dp(8), dp(4), dp(8))
            modeButton.layoutParams = params
            modeRow.addView(modeButton)
        }
        bottomColumn.addView(modeRow)

        bottomColumn.addView(bigButton(getString(R.string.vision_mic), HybridTheme.GOLD) {
            val line = spokenLineForMode()
            if (line.isBlank()) {
                resultView.text = getString(R.string.vision2_no_text)
                Log.d("RaeesVision", "vision mic speak skipped notext")
                return@bigButton
            }
            resultView.text = getString(R.string.vision2_speaking)
            VisionOcr.speakText(this, line) { ok, engine ->
                runOnUiThread {
                    resultView.text = if (ok) line else getString(R.string.vision2_speak_failed)
                }
                Log.d(
                    "RaeesVision",
                    if (ok) "vision mic speak ok engine=$engine" else "vision mic speak failed"
                )
            }
        })

        // Step 4 (Vision v0.2.0): online vision + memory. Aik row,
        // 3 buttons: Online switch (ijazat, default band), Online
        // poocho (mushkil sawal server se), Kal kya dekha (Vision
        // Memory se kal ki yaadein). Locked GUI rule: aik row aik
        // kaam (online + yaad), bara text, 2 tap mein kaam.
        val onlineRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        var onlineButton: Button? = null
        val onlineOnAtStart = VisionOnline.isOnlineAllowed(this)
        onlineButton = bigButton(
            if (onlineOnAtStart) getString(R.string.vision4_online_on)
            else getString(R.string.vision4_online_off),
            palette.accent
        ) {
            val nowOn = !VisionOnline.isOnlineAllowed(this)
            VisionOnline.setOnlineAllowed(this, nowOn)
            onlineButton?.text = if (nowOn) {
                getString(R.string.vision4_online_on)
            } else {
                getString(R.string.vision4_online_off)
            }
            resultView.text = if (nowOn) {
                getString(R.string.vision4_online_on_hint)
            } else {
                getString(R.string.vision4_online_off_hint)
            }
        }
        onlineButton.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )
        onlineRow.addView(onlineButton)
        val onlineAskButton = bigButton(getString(R.string.vision4_online_ask), palette.accent) {
            val frame = VisionPhoto.lastBitmap
            if (frame == null) {
                resultView.text = getString(R.string.vision_no_frame)
                return@bigButton
            }
            resultView.text = getString(R.string.vision4_online_asking)
            Thread {
                val offlineLine = lastResult?.let { VisionScene.describe(it) }.orEmpty()
                VisionOnline.askOnline(this, frame, "", offlineLine, true) { onlineResult ->
                    runOnUiThread {
                        resultView.text = if (onlineResult.ok) {
                            onlineResult.answer
                        } else {
                            onlineResult.reason
                        }
                    }
                }
            }.start()
        }
        onlineAskButton.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )
        onlineRow.addView(onlineAskButton)
        val recallButton = bigButton(getString(R.string.vision4_recall), HybridTheme.GOLD) {
            resultView.text = getString(R.string.vision4_recall_running)
            Thread {
                val line = VisionMemory.yesterdayLine(
                    this, ServerSync.currentUserId(this), System.currentTimeMillis()
                )
                runOnUiThread { resultView.text = line }
                Log.d("RaeesVision", "vision memory recall shown")
            }.start()
        }
        recallButton.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )
        onlineRow.addView(recallButton)
        bottomColumn.addView(onlineRow)

        val resultScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(120)
            )
        }
        resultView = TextView(this).apply {
            text = getString(R.string.vision_running)
            setTextColor(palette.text)
            textSize = 16f
        }
        FontHelper.applyTo(resultView)
        resultScroll.addView(resultView)
        bottomColumn.addView(resultScroll)

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val saveButton = bigButton(getString(R.string.vision_save), palette.accent) {
            if (currentMode == VisionMode.PARHO) {
                val ocrText = lastResult?.let { VisionOcr.readText(it) }.orEmpty()
                if (ocrText.isBlank()) {
                    resultView.text = getString(R.string.vision2_no_text)
                    return@bigButton
                }
                Thread {
                    val saved = VisionOcr.saveText(
                        this, ServerSync.currentUserId(this), ocrText, "camera"
                    )
                    runOnUiThread {
                        resultView.text = if (saved) {
                            getString(R.string.vision2_ocr_saved)
                        } else {
                            getString(R.string.vision_photo_not_saved)
                        }
                    }
                }.start()
                return@bigButton
            }
            val frame = VisionPhoto.lastBitmap
            if (frame == null) {
                resultView.text = getString(R.string.vision_no_frame)
                return@bigButton
            }
            val saved = VisionPhoto.savePhotoOnRequest(this, frame)
            resultView.text = if (saved != null) {
                getString(R.string.vision_photo_saved)
            } else {
                getString(R.string.vision_photo_not_saved)
            }
        }
        saveButton.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )
        actionRow.addView(saveButton)
        val closeButton = bigButton(getString(R.string.vision_close), HybridTheme.GOLD) {
            finish()
        }
        closeButton.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )
        actionRow.addView(closeButton)
        bottomColumn.addView(actionRow)

        root.addView(bottomColumn)
        setContentView(root)
    }

    private fun setMode(mode: VisionMode) {
        currentMode = mode
        VisionMode.current = mode
        modeLabelView.text = when (mode) {
            VisionMode.DEKHO -> getString(R.string.vision_mode_dekho)
            VisionMode.PARHO -> getString(R.string.vision_mode_parho)
            VisionMode.PEHCHANO -> getString(R.string.vision_mode_pehchano)
        }
        Log.d("RaeesVision", "vision mode set mode=${mode.name}")
    }

    override fun onResume() {
        super.onResume()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            resultView.text = getString(R.string.vision_no_permission)
            Log.d("RaeesVision", "vision camera no permission")
            return
        }
        bindCamera()
    }

    override fun onPause() {
        super.onPause()
        unbindCamera()
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        VisionDetector.release()
    }

    private fun bindCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                cameraProvider = provider
                val hasBack = provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                val hasFront = provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                Log.d("RaeesVision", "vision camera available back=$hasBack front=$hasFront")
                val selector = when {
                    hasBack -> CameraSelector.DEFAULT_BACK_CAMERA
                    hasFront -> CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> {
                        resultView.text = getString(R.string.vision_no_camera)
                        Log.d("RaeesVision", "vision camera unavailable back=false front=false")
                        return@addListener
                    }
                }
                val which = if (hasBack) "back" else "front"
                val preview = Preview.Builder().build().apply {
                    setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .apply {
                        setAnalyzer(cameraExecutor) { imageProxy ->
                            analyseFrame(imageProxy)
                        }
                    }
                provider.unbindAll()
                provider.bindToLifecycle(this, selector, preview, analysis)
                cameraBound = true
                eyeView.setScanning(true)
                startScanLine()
                Log.d("RaeesVision", "vision camera bound which=$which")
            } catch (e: Exception) {
                Log.d("RaeesVision", "vision camera bind failed reason=${e.message}")
                resultView.text = getString(R.string.vision_no_camera)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun unbindCamera() {
        scanAnimator?.cancel()
        scanAnimator = null
        scanningLine.visibility = View.INVISIBLE
        eyeView.setScanning(false)
        try {
            overlayView.clear()
        } catch (ignored: Exception) {
        }
        lastOverlayBoxes = 0
        lastOverlayW = 0
        lastOverlayH = 0
        try {
            cameraProvider?.unbindAll()
        } catch (ignored: Exception) {
        }
        cameraBound = false
        Log.d("RaeesVision", "vision camera off")
    }

    private fun startScanLine() {
        scanningLine.visibility = View.VISIBLE
        scanningLine.post {
            val travel = (previewView.height - dp(4)).coerceAtLeast(0).toFloat()
            scanAnimator = ObjectAnimator.ofFloat(scanningLine, "translationY", 0f, travel).apply {
                duration = 2400L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                start()
            }
        }
    }

    /** Har 1 second mein aik frame analyse karo (plan Section 2). */
    private fun analyseFrame(imageProxy: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            if (now - lastFrameAt < 1000L) return
            lastFrameAt = now
            val bitmap = imageProxyToBitmap(imageProxy) ?: return
            val result = VisionPhoto.analyseBitmap(bitmap, "camera", currentMode)
            val line = formatResult(result)
            runOnUiThread {
                resultView.text = line
                // Step 5: overlay boxes update karo (bitmap size ke
                // sath, taake scaling sahi ho).
                overlayView.setResult(
                    result.objects, result.faces, bitmap.width, bitmap.height
                )
                lastOverlayBoxes = result.objects.size
                lastOverlayW = bitmap.width
                lastOverlayH = bitmap.height
            }
            Log.d(
                "RaeesVision",
                "vision frame ok objects=${result.objects.size} faces=${result.faces} " +
                    "textLen=${result.text.length} mode=${currentMode.name} ran=${result.ran}"
            )
        } catch (e: Exception) {
            Log.d("RaeesVision", "vision frame failed reason=${e.message}")
        } finally {
            try { imageProxy.close() } catch (ignored: Exception) {}
        }
    }

    /** ImageProxy (YUV) se Bitmap banao, rotation ke sath. */
    private fun imageProxyToBitmap(imageProxy: ImageProxy): Bitmap? {
        return try {
            val image = imageProxy.image ?: return null
            val yBuffer = image.planes[0].buffer
            val uBuffer = image.planes[1].buffer
            val vBuffer = image.planes[2].buffer
            val ySize = yBuffer.remaining()
            val uSize = uBuffer.remaining()
            val vSize = vBuffer.remaining()
            val nv21 = ByteArray(ySize + uSize + vSize)
            yBuffer.get(nv21, 0, ySize)
            vBuffer.get(nv21, ySize, vSize)
            uBuffer.get(nv21, ySize + vSize, uSize)
            val yuvImage = YuvImage(
                nv21, ImageFormat.NV21, image.width, image.height, null
            )
            val stream = ByteArrayOutputStream()
            yuvImage.compressToJpeg(Rect(0, 0, image.width, image.height), 85, stream)
            val bytes = stream.toByteArray()
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val rotation = imageProxy.imageInfo.rotationDegrees
            if (rotation == 0) {
                decoded
            } else {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            }
        } catch (e: Exception) {
            Log.d("RaeesVision", "vision frame convert failed reason=${e.message}")
            null
        }
    }

    /** Mic ke liye bolne wali line (mode ke hisab se, Step 2). */
    private fun spokenLineForMode(): String {
        val result = lastResult ?: return ""
        return when (currentMode) {
            VisionMode.PARHO -> VisionOcr.readText(result)
            VisionMode.PEHCHANO -> facesLine(result)
            VisionMode.DEKHO -> VisionScene.describe(result)
        }
    }

    /** Pehchano mode ki line: chehre aur cheezein. */
    private fun facesLine(result: VisionDetector.VisionResult): String {
        if (!result.ran) return VisionRules.NOT_UNDERSTOOD
        val parts = StringBuilder()
        if (result.faces > 0) {
            parts.append("Chehre: ${result.faces}\n")
        }
        // Step 3 (Vision v0.2.0): trusted pehchan ki aakhri line
        // (naam + score, ya stranger ke liye "insan") aur emotion
        // yahan dikhti hai. lastLine sirf Step 3 code set karta
        // hai; na ho to kuch nahi badalta (Step 1 jesa hi).
        VisionFace.lastLine?.let { parts.append(it).append("\n") }
        if (result.objects.isNotEmpty()) {
            val labels = result.objects.joinToString(", ") { obj ->
                "${obj.labelUrdu} (${(obj.confidence * 100).toInt()}%)"
            }
            parts.append("Dekha: ").append(labels)
        }
        val line = parts.toString().trim()
        return line.ifBlank { VisionRules.NOT_UNDERSTOOD }
    }

    /** Result ko mode ke hisab se Urdu mein dikhao (Step 2). */
    private fun formatResult(result: VisionDetector.VisionResult): String {
        lastResult = result
        if (!result.ran) return VisionRules.NOT_UNDERSTOOD
        return when (currentMode) {
            VisionMode.PARHO -> {
                val ocrText = VisionOcr.readText(result)
                if (ocrText.isBlank()) getString(R.string.vision2_no_text)
                else "Likha hai:\n$ocrText"
            }
            VisionMode.DEKHO -> VisionScene.describe(result)
            VisionMode.PEHCHANO -> facesLine(result)
        }
    }
}
