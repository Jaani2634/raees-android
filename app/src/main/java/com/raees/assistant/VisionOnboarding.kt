package com.raees.assistant

import android.content.Context

/**
 * Vision v0.2.0 Step 5: Vision onboarding ka state (plan
 * Section 4 — onboarding 3 steps ki hogi).
 *
 * 3 steps: (1) camera permission, (2) trusted circle,
 * (3) pehla test. Pehli dafa Vision kholo to onboarding
 * dikhti hai, phir seedha Vision screen. Done flag
 * SharedPreferences mein hai (aik user, aik flag).
 *
 * Step 6 ki OnboardingFlow (naam/zubaan/kaam) se alag hai:
 * wo poori app ki onboarding hai, ye sirf Vision ki hai.
 * trustedCount VisionFace se aata hai (Step 3 ka trusted
 * circle) — file parhne ka kaam activity background thread
 * par karti hai, yahan sirf wrapper hai.
 */
object VisionOnboarding {

    private const val PREFS = "raees_vision_onboarding"
    private const val KEY_DONE = "done"
    private const val KEY_TEST_OK = "test_ok"
    private const val KEY_TEST_LINE = "test_line"

    /** 3 steps, order wahi jo plan mein hai. */
    val STEPS = listOf("camera", "circle", "test")

    /** Step number se naam (1=camera, 2=circle, 3=test). */
    fun stepName(step: Int): String =
        STEPS.getOrNull(step - 1) ?: "camera"

    /** Onboarding ho chuki hai ya nahi. */
    fun isDone(context: Context): Boolean {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_DONE, false)
        } catch (e: Exception) {
            false
        }
    }

    /** Onboarding mukammal karo (test pass hone par). */
    fun markDone(context: Context) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_DONE, true).apply()
        } catch (e: Exception) {
        }
    }

    /** Test ke liye flag saaf karo (hook "onboardreset"). */
    fun resetForTest(context: Context) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_DONE, false)
                .remove(KEY_TEST_OK).remove(KEY_TEST_LINE).apply()
        } catch (e: Exception) {
        }
    }

    /**
     * Fix round 4: pehle test ka natija save karo. 2 GB emulator
     * par test ke dauran process mar sakta hai; natija save ho to
     * dobara khulne par step 3 se hi SHURU KARO chalta hai.
     */
    fun saveTestResult(context: Context, ok: Boolean, line: String) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_TEST_OK, ok)
                .putString(KEY_TEST_LINE, line).apply()
        } catch (e: Exception) {
        }
    }

    /** Save hua test natija (ok=null matlab test abhi chala hi nahi). */
    fun testResult(context: Context): Pair<Boolean?, String> {
        return try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!prefs.contains(KEY_TEST_OK)) {
                Pair(null, "")
            } else {
                Pair(
                    prefs.getBoolean(KEY_TEST_OK, false),
                    prefs.getString(KEY_TEST_LINE, "") ?: ""
                )
            }
        } catch (e: Exception) {
            Pair(null, "")
        }
    }

    /** Trusted circle mein kitne naam hain (Step 3). */
    fun trustedCount(context: Context): Int {
        return try {
            VisionFace.enrolledNames(context).size
        } catch (e: Exception) {
            0
        }
    }
}
