package com.raees.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.TimeUnit

/**
 * Vision v0.2.0 Step 5: Vision onboarding, 3 steps
 * (plan Section 4).
 *
 * Step 1 — camera permission: Vision dekhne ke liye camera
 * chahiye. Ijazat na ho to button se mango; mil jaye to
 * Aage. Step 2 — trusted circle: sirf trusted logon ke
 * naam bataye jayenge, baqi ko sirf insan kaha jayega;
 * trusted count Step 3 ke VisionFace se aata hai.
 * Step 3 — pehla test: camera maujood hai ya nahi aur
 * detection chalti hai ya nahi, background thread par;
 * test theek ho to Shuru karo — done flag lagta hai aur
 * VisionActivity khulti hai.
 *
 * Locked GUI rule: aik screen aik kaam (onboarding), bara
 * text, har step par aik bara button, 2 tap mein aage, koi
 * clutter nahi. Sirf test hook se aur VisionActivity ke
 * gate se khulti hai (manifest exported=false).
 *
 * Hard rules (plan Section 7): camera sirf Vision mode
 * mein; photo save sirf user kahe to; face data phone par.
 */
class VisionOnboardingActivity : AppCompatActivity() {

    companion object {
        // Fix round 5: pehle test ka apna timeout. Analyse emulator
        // par kabhi return nahi hoti (round 4), is liye test worker
        // thread + join se bounded waqt mein mukammal hota hai.
        private const val TEST_TIMEOUT_MS = 150_000L
    }

    private lateinit var root: LinearLayout
    private lateinit var statusView: TextView
    private var step = 1
    private var cameraOk = false
    private var testOk: Boolean? = null
    private var testLine = ""

    @Volatile
    private var testRunning = false

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun bigButton(label: String, color: Int, onTap: () -> Unit): Button {
        val button = Button(this).apply {
            text = label
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@VisionOnboardingActivity, color)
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
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(view)
        return view
    }

    private fun bodyText(label: String): TextView {
        val view = TextView(this).apply {
            text = label
            setTextColor(HybridTheme.TEXT)
            textSize = 16f
            setPadding(0, dp(8), 0, dp(8))
        }
        FontHelper.applyTo(view)
        return view
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d("RaeesVision", "vision onboarding shown step=1")
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(HybridTheme.BG)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        scroll.addView(root)
        setContentView(scroll)
        refreshCameraState()
        buildStep()
    }

    private fun refreshCameraState() {
        cameraOk = ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun buildStep() {
        root.removeAllViews()
        val headingView = sectionLabel(getString(R.string.vision5_onboard_title))
        root.addView(headingView)
        val stepLabel = bodyText("Step $step / 3: ${VisionOnboarding.stepName(step)}")
        root.addView(stepLabel)
        statusView = bodyText("")
        when (step) {
            1 -> buildCameraStep()
            2 -> buildCircleStep()
            3 -> buildTestStep()
            else -> buildCameraStep()
        }
        root.addView(statusView)
    }

    private fun buildCameraStep() {
        root.addView(sectionLabel(getString(R.string.vision5_onboard_camera)))
        root.addView(bodyText(getString(R.string.vision5_onboard_camera_text)))
        if (cameraOk) {
            statusView.text = getString(R.string.vision5_onboard_camera_ok)
            Log.d("RaeesVision", "vision onboarding camera ok=true")
        } else {
            statusView.text = getString(R.string.vision5_onboard_camera_no)
            root.addView(bigButton(getString(R.string.vision5_onboard_camera_ask), HybridTheme.CYAN) {
                ActivityCompat.requestPermissions(
                    this, arrayOf(Manifest.permission.CAMERA), 91
                )
            })
            Log.d("RaeesVision", "vision onboarding camera ok=false")
        }
        root.addView(bigButton(getString(R.string.vision5_onboard_next), HybridTheme.GOLD) {
            if (!cameraOk) {
                statusView.text = getString(R.string.vision5_onboard_camera_no)
                return@bigButton
            }
            step = 2
            Log.d("RaeesVision", "vision onboarding shown step=2")
            buildStep()
        })
    }

    private fun buildCircleStep() {
        root.addView(sectionLabel(getString(R.string.vision5_onboard_circle)))
        root.addView(bodyText(getString(R.string.vision5_onboard_circle_text)))
        statusView.text = getString(R.string.vision5_onboard_circle)
        Thread {
            val count = VisionOnboarding.trustedCount(this)
            runOnUiThread {
                statusView.text = "Trusted circle: $count naam"
                Log.d("RaeesVision", "vision onboarding circle count=$count")
            }
        }.start()
        root.addView(bigButton(getString(R.string.vision5_onboard_next), HybridTheme.GOLD) {
            step = 3
            Log.d("RaeesVision", "vision onboarding shown step=3")
            buildStep()
        })
        root.addView(bigButton(getString(R.string.vision5_onboard_back), HybridTheme.CYAN) {
            step = 1
            buildStep()
        })
    }

    private fun buildTestStep() {
        // Fix round 4: test ka natija save hua ho (process marne ke
        // baad activity dobara khuli) to use wapas lao, taake SHURU
        // KARO dobara test ke baghair chale.
        if (testOk == null) {
            val saved = VisionOnboarding.testResult(this)
            if (saved.first != null) {
                testOk = saved.first
                testLine = saved.second
            }
        }
        root.addView(sectionLabel(getString(R.string.vision5_onboard_test)))
        root.addView(bodyText(getString(R.string.vision5_onboard_test)))
        val done = testOk
        statusView.text = when {
            done == true -> testLine.ifBlank { getString(R.string.vision5_onboard_test_ok) }
            done == false -> testLine.ifBlank { getString(R.string.vision5_onboard_test_fail) }
            else -> ""
        }
        root.addView(bigButton(getString(R.string.vision5_onboard_test), HybridTheme.CYAN) {
            if (testRunning) {
                Log.d("RaeesVision", "vision onboarding test already running")
                return@bigButton
            }
            statusView.text = getString(R.string.vision5_onboard_test_running)
            runFirstTest()
        })
        root.addView(bigButton(getString(R.string.vision5_onboard_test_skip), HybridTheme.CYAN) {
            // Fix round 6: test skip ka rasta — test kabhi khatam
            // na ho (jaise process crash par round 5 mein hua) to
            // bhi SHURU KARO chale. Test chal raha ho to ruko;
            // warna testOk=false (skip) save kar ke dobara banao,
            // SHURU KARO enabled ho jata hai (testOk != null).
            if (testRunning) {
                statusView.text = getString(R.string.vision5_onboard_test_running)
                return@bigButton
            }
            if (testOk != null) return@bigButton
            testOk = false
            testLine = getString(R.string.vision5_onboard_test_fail) +
                "test skip kiya gaya"
            VisionOnboarding.saveTestResult(this, false, testLine)
            Log.d("RaeesVision", "vision onboarding test skipped by user")
            buildStep()
        })
        root.addView(bigButton(getString(R.string.vision5_onboard_done), HybridTheme.GOLD) {
            // Fix round 5: SHURU KARO test ke MUKAMMAL hone par
            // chalta hai, pass hone par nahi — test fail (jaise
            // emulator par analyse timeout) hone par bhi Vision
            // khulni chahiye; test ka na-khatam hona onboarding ko
            // hamesha ke liye rok deta tha (round 4: "Test chal raha
            // hai..." par atka). Sirf test chal raha ho (testOk ==
            // null) to ruko.
            if (testOk == null) {
                statusView.text = getString(R.string.vision5_onboard_test_running)
                return@bigButton
            }
            VisionOnboarding.markDone(this)
            Log.d("RaeesVision", "vision onboarding done testOk=$testOk")
            val intent = Intent(this, VisionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            finish()
        })
        root.addView(bigButton(getString(R.string.vision5_onboard_back), HybridTheme.CYAN) {
            step = 2
            buildStep()
        })
    }

    /**
     * Pehla test: synthetic bitmap par detection chalti hai ya nahi
     * (ML Kit). Background thread par — analyse() block karta hai,
     * main thread par kabhi nahi. Emulator par model download ki
     * wajah se waqt lag sakta hai (Step 1 wala retry).
     *
     * Fix round 4: pass sirf detection par hai (result.ran), camera
     * par nahi. Emulator par camera hota hi nahi (-camera-back none,
     * "Camera nahi mila"), aur photo/gallery Vision camera ke
     * baghair bhi chalti hai — warna onboarding kabhi pass hi na
     * hoti. Camera ki halat line mein likhi jati hai, gate nahi
     * banti. Natija save hota hai taake process marne par bhi na khoye.
     *
     * Fix round 5: test ka apna timeout hai (worker thread + join
     * TEST_TIMEOUT_MS). Analyse emulator par kabhi return nahi hoti
     * (round 4), is liye test hamesha bounded waqt mein mukammal
     * hota hai — timeout par testOk=false aur reason=timeout, aur
     * SHURU KARO phir bhi kaam karta hai (test ke mukammal hone
     * par). Camera provider ka get() bhi timeout ke sath hai
     * (uncapped block nahi). Dobara tap par test dobara nahi chalta
     * (testRunning guard).
     */
    private fun runFirstTest() {
        if (testRunning) return
        testRunning = true
        Thread {
          // Crash guard (15 Dec 2026 robot run 3): poora test Throwable
          // se ghira hai. ML Kit native load failure jaisi Error pehle
          // Exception wale catch se nikal kar process gira deti thi aur
          // app home par wapas aa jata tha. Ab aisi ghalti bhi failed
          // test result ban kar save hoti hai, process zinda rehta hai
          // aur SHURU KARO kaam karta hai.
          try {
            val providerFuture = ProcessCameraProvider.getInstance(this)
            var hasCamera = false
            try {
                val provider = providerFuture.get(10, TimeUnit.SECONDS)
                hasCamera = provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) ||
                    provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
            } catch (e: Throwable) {
                Log.d("RaeesVision", "vision onboarding test camera failed reason=${e.javaClass.simpleName}: ${e.message}")
            }
            val bitmap = VisionPhoto.syntheticTestBitmap()
            var result: VisionDetector.VisionResult? = null
            val worker = Thread {
                try {
                    result = VisionPhoto.analyseBitmap(bitmap, "onboarding-test")
                } catch (e: Throwable) {
                    Log.d("RaeesVision", "vision onboarding test worker failed reason=${e.javaClass.simpleName}: ${e.message}")
                }
            }.apply {
                name = "vision-onboard-test"
                isDaemon = true
                start()
            }
            val timedOut = try {
                worker.join(TEST_TIMEOUT_MS)
                worker.isAlive
            } catch (e: InterruptedException) {
                true
            }
            val ok = !timedOut && result?.ran == true
            testOk = ok
            testLine = if (ok) {
                getString(R.string.vision5_onboard_test_ok) +
                    " camera=$hasCamera"
            } else {
                val reason = if (timedOut) {
                    "timeout ${TEST_TIMEOUT_MS}ms"
                } else {
                    result?.reason ?: "unknown"
                }
                getString(R.string.vision5_onboard_test_fail) +
                    " camera=$hasCamera ran=${result?.ran} reason=$reason"
            }
            // Fix round 4: natija save karo taake process marne par
            // bhi na khoye; dobara khulne par step 3 se SHURU KARO chale.
            VisionOnboarding.saveTestResult(this, ok, testLine)
            Log.d(
                "RaeesVision",
                "vision onboarding test ok=$ok camera=$hasCamera ran=${result?.ran} " +
                    "objects=${result?.objects?.size ?: 0} faces=${result?.faces ?: 0} timedOut=$timedOut"
            )
            testRunning = false
            runOnUiThread { buildStep() }
          } catch (t: Throwable) {
            // Crash guard: koi bhi Error/Exception test ko process
            // giraye baghair failed result mein badal do.
            Log.d(
                "RaeesVision",
                "vision onboarding test crashed guard reason=${t.javaClass.simpleName}: ${t.message}"
            )
            testOk = false
            testLine = getString(R.string.vision5_onboard_test_fail) +
                " reason=${t.javaClass.simpleName}: ${t.message}"
            try {
                VisionOnboarding.saveTestResult(this, false, testLine)
            } catch (ignored: Throwable) {
                // Save bhi fail ho to kam az kam screen par result dikhe.
            }
            testRunning = false
            runOnUiThread { buildStep() }
          }
        }.start()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 91) {
            refreshCameraState()
            Log.d("RaeesVision", "vision onboarding camera ok=$cameraOk")
            buildStep()
        }
    }
}
