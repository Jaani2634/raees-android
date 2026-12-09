package com.raees.assistant

import android.util.Log

/**
 * Vision v0.2.0 Step 2: Point and Ask (plan function 3).
 *
 * Screen ya photo par tap (x, y — bitmap pixels) se object
 * chuno, phir sawal ka jawab do:
 * - "ye kya hai" -> ye hai: label (confidence%) + kis kaam ki hai.
 * - "kis kaam ki hai" -> purpose (neeche map, sirf jaane hue
 *   labels; unknown label par saaf kaho zyada nahi janta).
 * - "is par kya likha hai" -> OCR text (chahe object na mile,
 *   text ho to wohi jawab).
 *
 * Pure logic hai (answerFor), koi Android API nahi — port test
 * mein seedha check hota hai. ask() wrapper log karta hai.
 *
 * Hard rules: guess nahi; point par kuch na ho to NOT_FOUND;
 * strangers ka naam nahi (yahan naam aata hi nahi, Step 3 mein
 * bhi sirf trusted circle); price invent nahi.
 */
object VisionPointAsk {

    private const val TAG = "RaeesVision"
    private const val MAX_TEXT_SHOWN = 120

    /** Point par kuch pehchana nahi gaya. */
    const val NOT_FOUND = "Is jagah par kuch pehchana nahi gaya, dobara dikhao."

    /** Jaane hue labels ka kaam (English label se). */
    private val PURPOSE_EN = mapOf(
        "Home good" to "Ye ghar ke kaam ki cheez hai.",
        "Fashion good" to "Ye pehenne ki cheez hai.",
        "Food" to "Ye khane ki cheez hai.",
        "Place" to "Ye koi jagah hai.",
        "Plant" to "Ye poda hai, ghar ya bahar lagta hai."
    )

    /** Wahi map, Urdu label se (detector Urdu label deta hai). */
    private val PURPOSE_UR = mapOf(
        "ghar ki cheez" to "Ye ghar ke kaam ki cheez hai.",
        "kapre" to "Ye pehenne ki cheez hai.",
        "khana" to "Ye khane ki cheez hai.",
        "jagah" to "Ye koi jagah hai.",
        "poda" to "Ye poda hai, ghar ya bahar lagta hai."
    )

    data class PointAnswer(
        val found: Boolean,
        val labelUrdu: String,
        val labelEn: String,
        val confidence: Float,
        val answer: String
    )

    private fun purposeFor(labelEn: String, labelUrdu: String): String =
        PURPOSE_EN[labelEn] ?: PURPOSE_UR[labelUrdu]
            ?: "Is cheez ke baare mein zyada nahi janta."

    /**
     * Pure function: point + sawal se jawab banao. x, y bitmap
     * pixels mein hain. Koi Android API nahi.
     */
    fun answerFor(
        objects: List<VisionDetector.VisionObject>,
        text: String,
        x: Int,
        y: Int,
        question: String
    ): PointAnswer {
        val cleanText = text.trim()
        val q = question.trim().lowercase()
        val hit = objects
            .filter { x in it.left..it.right && y in it.top..it.bottom }
            .maxByOrNull { it.confidence }
        if (hit == null) {
            if ("likha" in q && cleanText.isNotBlank()) {
                return PointAnswer(
                    found = true,
                    labelUrdu = "text",
                    labelEn = "text",
                    confidence = 0f,
                    answer = "Is par likha hai: ${cleanText.take(MAX_TEXT_SHOWN)}"
                )
            }
            return PointAnswer(
                found = false,
                labelUrdu = "",
                labelEn = "",
                confidence = 0f,
                answer = NOT_FOUND
            )
        }
        val purpose = purposeFor(hit.labelEn, hit.labelUrdu)
        val answer = when {
            "likha" in q -> {
                if (cleanText.isBlank()) {
                    "Is cheez par kuch likha nahi hai."
                } else {
                    "Is par likha hai: ${cleanText.take(MAX_TEXT_SHOWN)}"
                }
            }
            "kaam" in q -> purpose
            else -> "Ye hai: ${hit.labelUrdu} (${(hit.confidence * 100).toInt()}%). $purpose"
        }
        return PointAnswer(
            found = true,
            labelUrdu = hit.labelUrdu,
            labelEn = hit.labelEn,
            confidence = hit.confidence,
            answer = answer
        )
    }

    /** VisionResult par Point and Ask chalao aur log karo. */
    fun ask(
        result: VisionDetector.VisionResult,
        x: Int,
        y: Int,
        question: String
    ): PointAnswer {
        val answer = answerFor(result.objects, result.text, x, y, question)
        if (answer.found) {
            Log.d(
                TAG,
                "vision pointask ok label=${answer.labelEn} x=$x y=$y q=$question answer=${answer.answer.take(120)}"
            )
        } else {
            Log.d(TAG, "vision pointask notfound x=$x y=$y q=$question")
        }
        return answer
    }
}
