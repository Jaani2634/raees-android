package com.raees.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SmsManager
import android.util.Log
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Step 8 (v0.1.9, plan Section 2 G.25, test 64-66): missed-call
 * auto text reply + call-back reminder + call summary.
 *
 * - Missed call aaye to: allowlist (trusted circle, koi bhi level)
 *   par auto text SMS jata hai; ajnabi par sirf draft banta hai,
 *   SMS kabhi nahi jata.
 * - Har missed call par call-back reminder (TodoStore, 30 minute
 *   baad) aur call summary banti hai: kis ne call ki, kab, kitni
 *   der, kya hua (auto text gaya ya draft bana).
 * - Call ki audio ya recording kabhi save nahi hoti, sirf metadata
 *   aur summary text (plan section 3.4).
 * - Emulator mein SIM nahi hota, is liye SmsManager fail ho sakta
 *   hai: fail ho to draft save hota hai aur status mein saaf likha
 *   hota hai (failed_no_sim), koi jhoota "sent" nahi. Asal send
 *   real phone par hoga.
 * - Dedupe hai: aik hi number ki aik hi minute mein dobara call
 *   aaye to do dafa text nahi jata (listener + test hook dono se
 *   aane par bhi).
 * - Sab DB kaam background thread par hota hai (Room main thread
 *   par mana hai). Number log mein kabhi poora nahi likhte, sirf
 *   naam aur aakhri 2 digits (CallDetector.maskNumber).
 */
object MissedCallHandler {

    private const val TAG = "RaeesMissedCall"

    /** Aik hi number par dobara action se pehle itna waqt (60 second). */
    private const val DEDUPE_WINDOW_MS = 60_000L

    /**
     * Missed call handle karo. Kisi bhi thread se call karo, andar
     * background thread par chalta hai.
     */
    fun onMissedCall(context: Context, number: String, name: String?) {
        Thread {
            try {
                val appContext = context.applicationContext
                val now = System.currentTimeMillis()
                val shown = name?.takeIf { it.isNotBlank() }
                    ?: CallDetector.maskNumber(number)
                // Dedupe: aik hi minute mein isi number par pehle hi
                // action ho gaya ho to dobara kuch nahi karo.
                try {
                    val recent = RaeesDatabase.get(appContext)
                        .missedCallActionDao().recentFor(number, now - DEDUPE_WINDOW_MS)
                    if (recent != null) {
                        Log.d(TAG, "MISSED-DEDUP: $shown par abhi action ho chuka hai")
                        return@Thread
                    }
                } catch (e: Exception) {
                }
                val level = TrustedCircle.levelFor(appContext, name.orEmpty(), number)
                val timeText = SimpleDateFormat("hh:mm a", Locale.US).format(Date(now))
                if (level != null) {
                    // Allowlist: auto text SMS.
                    val text = appContext.getString(R.string.missed_auto_text)
                    val status = trySendSms(appContext, number, text)
                    val actionId = try {
                        RaeesDatabase.get(appContext).missedCallActionDao().insert(
                            MissedCallActionEntity(
                                number = number,
                                name = name.orEmpty(),
                                time = now,
                                action = "auto_text",
                                status = status,
                                text = text
                            )
                        )
                    } catch (e: Exception) {
                        -1L
                    }
                    Log.d(TAG, "MISSED-AUTO-TEXT: $shown status=$status action=$actionId")
                    if (status == "sent") {
                        Log.d(TAG, "MISSED-SMS-OK: $shown ko auto text gaya")
                    } else {
                        Log.d(TAG, "MISSED-SMS-NO-SIM: $shown ko SMS nahi gaya, draft save hai")
                    }
                    val summary = "Missed call $timeText par, auto text " +
                        if (status == "sent") "bhej diya" else "nahi gaya (SIM nahi), draft save hai"
                    updateCallSummary(appContext, number, summary)
                } else {
                    // Ajnabi: sirf draft, SMS kabhi nahi.
                    val text = appContext.getString(R.string.missed_auto_text)
                    val actionId = try {
                        RaeesDatabase.get(appContext).missedCallActionDao().insert(
                            MissedCallActionEntity(
                                number = number,
                                name = name.orEmpty(),
                                time = now,
                                action = "draft",
                                status = "draft",
                                text = text
                            )
                        )
                    } catch (e: Exception) {
                        -1L
                    }
                    Log.d(TAG, "MISSED-DRAFT-OK: $shown ajnabi hai, sirf draft action=$actionId")
                    val summary = "Missed call $timeText par, ajnabi hai, sirf draft bana"
                    updateCallSummary(appContext, number, summary)
                }
                // Call-back reminder (30 minute baad).
                val reminderText = "${name?.takeIf { it.isNotBlank() } ?: number} " +
                    appContext.getString(R.string.missed_reminder)
                TodoStore.add(
                    appContext,
                    reminderText,
                    now + 30L * 60 * 1000,
                    "missed_call"
                ) { id, scheduled ->
                    Log.d(TAG, "MISSED-REMINDER-OK id=$id scheduled=$scheduled")
                }
                Log.d(TAG, "MISSED-SUMMARY-OK: $shown")
            } catch (e: Exception) {
                Log.d(TAG, "MISSED-HANDLE failed: ${e.message}")
            }
        }.start()
    }

    /**
     * SMS bhejo. Permission na ho ya SIM na ho to fail, kabhi crash
     * nahi. "sent" sirf tab jab SmsManager ne bina error liya ho.
     */
    private fun trySendSms(context: Context, number: String, text: String): String {
        if (number.isBlank()) return "failed_no_number"
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.SEND_SMS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.d(TAG, "MISSED-SMS-NO-PERMISSION: SEND_SMS nahi hai")
            return "failed_no_permission"
        }
        return try {
            @Suppress("DEPRECATION")
            val sms = SmsManager.getDefault()
            sms.sendTextMessage(number, null, text, null, null)
            "sent"
        } catch (e: Exception) {
            Log.d(TAG, "MISSED-SMS-FAILED: ${e.message}")
            "failed_no_sim"
        }
    }

    /**
     * Aakhri missed call record ka summary update karo. Record
     * CallDetector wale thread se thora baad mein banta hai, is liye
     * 3 dafa koshish karo (500ms ke farq se).
     */
    private fun updateCallSummary(context: Context, number: String, summary: String) {
        repeat(3) { attempt ->
            try {
                val dao = RaeesDatabase.get(context).callRecordDao()
                val rec = dao.recent(20).firstOrNull {
                    it.direction == "missed" && it.number == number
                }
                if (rec != null) {
                    dao.updateSummary(rec.id, summary)
                    Log.d(TAG, "MISSED-SUMMARY-SAVED id=${rec.id}")
                    return
                }
            } catch (e: Exception) {
            }
            if (attempt < 2) {
                try {
                    Thread.sleep(500L)
                } catch (e: Exception) {
                }
            }
        }
        Log.d(TAG, "MISSED-SUMMARY-NOT-FOUND number=${CallDetector.maskNumber(number)}")
    }

    /** Haal ki missed-call actions (background thread se hi call karo). */
    fun recentActions(context: Context, onResult: (List<MissedCallActionEntity>) -> Unit) {
        Thread {
            val list = try {
                RaeesDatabase.get(context).missedCallActionDao().recent(20)
            } catch (e: Exception) {
                emptyList()
            }
            onResult(list)
        }.start()
    }

    /** Aakhri missed calls (CallRecordEntity, background thread se hi). */
    fun recentMissed(context: Context, onResult: (List<CallRecordEntity>) -> Unit) {
        Thread {
            val list = try {
                RaeesDatabase.get(context).callRecordDao().recent(20)
                    .filter { it.direction == "missed" }
            } catch (e: Exception) {
                emptyList()
            }
            onResult(list)
        }.start()
    }
}
