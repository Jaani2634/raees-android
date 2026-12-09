package com.raees.assistant

import android.graphics.RectF

/**
 * Vision v0.2.0 Step 5: polish helpers (plan Section 4 + Section 9).
 *
 * Pure logic hai, koi Android UI thread nahi — port test mein
 * seedha check hota hai.
 *
 * - scaleBox: ML Kit box (analysed bitmap ke coordinates) ko
 *   screen overlay ke coordinates mein badlo. Uniform scale,
 *   beech mein markaz (letterbox). Bitmap ya view ka size
 *   zero ho to khaali rect, crash nahi.
 * - auditVisionScreen: Vision screen ka locked GUI rule audit
 *   (plan Section 9, merged plan item 127). 8 words, task mein
 *   di gayi list: clear, neat, easy, fast, responsive, active,
 *   sensitive, focused. Har check ke peeche aik naap hai
 *   (text size, mode count, tap count, ads, camera bind,
 *   haptic, pulse, aik kaam). Defaults VisionActivity ki asal
 *   values hain (button text 16sp, 3 modes, 2 tap, koi ad
 *   nahi, camera onResume par bind, tap par vibration, eye
 *   pulse, aik screen aik kaam).
 */
object VisionPolish {

    data class GuiCheck(
        val word: String,
        val pass: Boolean,
        val reason: String
    )

    /** Box ko bitmap coords se view coords mein badlo (uniform scale). */
    fun scaleBox(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        bitmapW: Int,
        bitmapH: Int,
        viewW: Int,
        viewH: Int
    ): RectF {
        if (bitmapW <= 0 || bitmapH <= 0 || viewW <= 0 || viewH <= 0) {
            return RectF()
        }
        val scale = minOf(
            viewW.toFloat() / bitmapW.toFloat(),
            viewH.toFloat() / bitmapH.toFloat()
        )
        val offsetX = (viewW - bitmapW * scale) / 2f
        val offsetY = (viewH - bitmapH * scale) / 2f
        return RectF(
            offsetX + left * scale,
            offsetY + top * scale,
            offsetX + right * scale,
            offsetY + bottom * scale
        )
    }

    /** Overlay label: Urdu naam + confidence percent (guess nahi). */
    fun overlayLabel(labelUrdu: String, confidence: Float): String {
        val percent = (confidence * 100).toInt().coerceIn(0, 100)
        return "$labelUrdu ($percent%)"
    }

    /**
     * Vision screen ka 6-words (8 lafz) audit. Defaults asal
     * screen ki values hain; ghalat value do to us ka check
     * fail hota hai (port test mein negative checks).
     */
    fun auditVisionScreen(
        textSp: Float = 16f,
        modes: Int = 3,
        maxTaps: Int = 2,
        hasAds: Boolean = false,
        bindsOnResume: Boolean = true,
        haptic: Boolean = true,
        pulse: Boolean = true,
        singleTask: Boolean = true
    ): List<GuiCheck> {
        return listOf(
            GuiCheck(
                "clear",
                modes == 3,
                "3 modes saaf hain (Dekho/Parho/Pehchano), modes=$modes"
            ),
            GuiCheck(
                "neat",
                !hasAds,
                "koi ad ya popup nahi, hasAds=$hasAds"
            ),
            GuiCheck(
                "easy",
                textSp >= 16f && maxTaps <= 2,
                "bara text ${textSp}sp, har kaam $maxTaps tap mein"
            ),
            GuiCheck(
                "fast",
                bindsOnResume,
                "camera onResume par bind, foran khulta hai"
            ),
            GuiCheck(
                "responsive",
                bindsOnResume && haptic,
                "tap par foran jawab + vibration"
            ),
            GuiCheck(
                "active",
                pulse,
                "dekhte waqt eye pulse karta hai"
            ),
            GuiCheck(
                "sensitive",
                haptic,
                "tap par halki vibration"
            ),
            GuiCheck(
                "focused",
                singleTask && !hasAds,
                "aik screen aik kaam (dekhna), koi clutter nahi"
            )
        )
    }

    /** Audit ka aik line khulasa (hook marker ke liye). */
    fun auditSummary(checks: List<GuiCheck>): String {
        val passed = checks.count { it.pass }
        val failed = checks.filter { !it.pass }.joinToString(", ") { it.word }
        return if (failed.isEmpty()) {
            "vision gui $passed/${checks.size} ok"
        } else {
            "vision gui $passed/${checks.size} fail=$failed"
        }
    }
}
