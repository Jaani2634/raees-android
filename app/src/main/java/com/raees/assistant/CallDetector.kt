package com.raees.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import java.lang.SecurityException

/**
 * Call detection (Step 3, v0.1.9, Full Plan feature 39, calls research
 * section 10.3).
 *
 * Incoming call aaye to Raees ko pata chale: kis ki call hai (number
 * ya naam), call ki state (ringing, off-hook, idle) track ho, aur
 * missed call par record bane (Stage 4 mein auto text reply isi par
 * banega). Call ki audio ya recording kabhi save nahi hoti, sirf
 * metadata aur summary text (plan section 3.4).
 *
 * Phone numbers log mein kabhi poori nahi likhte: sirf naam aur
 * number ke aakhri 2 digits (maskNumber). Test hook (TestHookReceiver
 * cmd=call, sirf debug build) se emulator mein incoming call simulate
 * hoti hai, wahi state machine chalti hai jo asal call par chalti hai.
 */
class CallDetector private constructor(private val appContext: Context) {

    interface Listener {
        fun onIncomingCall(number: String, name: String?)
        fun onCallEnded(number: String, name: String?, durationSec: Long, missed: Boolean)
    }

    companion object {
        private const val TAG = "RaeesCallDetector"

        @Volatile
        private var instance: CallDetector? = null

        fun get(context: Context): CallDetector {
            return instance ?: synchronized(this) {
                instance ?: CallDetector(context.applicationContext).also { instance = it }
            }
        }

        /** Number ka naam dhoondo (contacts se), permission na ho to null. */
        fun lookupContactName(context: Context, number: String): String? {
            if (number.isBlank()) return null
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_CONTACTS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return null
            }
            var cursor: android.database.Cursor? = null
            try {
                cursor = context.contentResolver.query(
                    Uri.withAppendedPath(
                        ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                        Uri.encode(number)
                    ),
                    arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                    null, null, null
                )
                if (cursor != null && cursor.moveToFirst()) {
                    return cursor.getString(0)
                }
            } catch (e: Exception) {
                Log.e(TAG, "contact lookup failed: ${e.message}")
            } finally {
                cursor?.close()
            }
            return null
        }

        /** Log ke liye number mask karo: sirf aakhri 2 digits. */
        fun maskNumber(number: String): String {
            if (number.isBlank()) return "(unknown)"
            return "..." + number.takeLast(2)
        }
    }

    private val telephonyManager: TelephonyManager =
        appContext.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager

    private var listener: Listener? = null

    private var ringingNumber: String? = null
    private var ringingName: String? = null
    private var ringingSince: Long = 0L
    private var offhookSince: Long = 0L
    private var answered: Boolean = false
    private var listening: Boolean = false

    fun setListener(l: Listener?) {
        listener = l
    }

    /** Call state sunna shuru karo. Permission na ho to false, crash nahi. */
    @Suppress("DEPRECATION")
    fun start(): Boolean {
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_PHONE_STATE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.d(TAG, "READ_PHONE_STATE nahi hai, detection band hai")
            return false
        }
        return try {
            telephonyManager.listen(phoneListener, PhoneStateListener.LISTEN_CALL_STATE)
            listening = true
            Log.d(TAG, "listening started")
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "listen failed: ${e.message}")
            false
        }
    }

    @Suppress("DEPRECATION")
    fun stop() {
        try {
            telephonyManager.listen(phoneListener, PhoneStateListener.LISTEN_NONE)
        } catch (e: Exception) {
            Log.e(TAG, "stop failed: ${e.message}")
        }
        listening = false
    }

    fun isListening(): Boolean = listening

    /**
     * Test hook (sirf debug build, TestHookReceiver cmd=call): asal
     * call jesi hi state machine chalao, taake emulator mein item 51
     * test ho sake. state: ringing, offhook, idle.
     */
    fun simulate(state: String, number: String, name: String?) {
        when (state.lowercase()) {
            "ringing" -> handleState(TelephonyManager.CALL_STATE_RINGING, number, name)
            "offhook" -> handleState(TelephonyManager.CALL_STATE_OFFHOOK, number, name)
            "idle" -> handleState(TelephonyManager.CALL_STATE_IDLE, number, name)
            else -> Log.d(TAG, "simulate: unknown state=$state")
        }
    }

    private val phoneListener = object : PhoneStateListener() {
        override fun onCallStateChanged(state: Int, incomingNumber: String?) {
            handleState(state, incomingNumber.orEmpty(), null)
        }
    }

    private fun handleState(state: Int, number: String, nameOverride: String?) {
        val now = System.currentTimeMillis()
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                ringingNumber = number
                ringingName = nameOverride?.takeIf { it.isNotBlank() }
                    ?: lookupContactName(appContext, number)
                ringingSince = now
                answered = false
                offhookSince = 0L
                val shown = ringingName ?: "Unknown number"
                Log.d(TAG, "incoming call $shown (${maskNumber(number)})")
                listener?.onIncomingCall(number, ringingName)
            }
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (ringingNumber != null) {
                    answered = true
                    offhookSince = now
                    Log.d(TAG, "call answered (${maskNumber(ringingNumber.orEmpty())})")
                }
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                val num = ringingNumber ?: return
                val name = ringingName
                if (answered && offhookSince > 0L) {
                    val durationSec = ((now - offhookSince) / 1000L).coerceAtLeast(0L)
                    Log.d(TAG, "call ended ${name ?: maskNumber(num)} duration=${durationSec}s")
                    recordCall(num, name, "in", durationSec, "")
                    listener?.onCallEnded(num, name, durationSec, false)
                } else if (ringingSince > 0L) {
                    Log.d(TAG, "missed call ${name ?: maskNumber(num)}")
                    recordCall(num, name, "missed", 0L, "")
                    listener?.onCallEnded(num, name, 0L, true)
                }
                ringingNumber = null
                ringingName = null
                ringingSince = 0L
                offhookSince = 0L
                answered = false
            }
        }
    }

    /** Outgoing call ka record (DialerActivity se, call lagate waqt). */
    fun recordOutgoing(number: String, name: String?) {
        recordCall(number, name, "out", 0L, "")
    }

    private fun recordCall(
        number: String,
        name: String?,
        direction: String,
        durationSec: Long,
        summary: String
    ) {
        Thread {
            try {
                val db = RaeesDatabase.get(appContext)
                val id = db.callRecordDao().insert(
                    CallRecordEntity(
                        number = number,
                        name = name.orEmpty(),
                        direction = direction,
                        time = System.currentTimeMillis(),
                        durationSec = durationSec,
                        summary = summary
                    )
                )
                if (direction == "missed") {
                    Log.d(TAG, "missed call recorded id=$id")
                }
            } catch (e: Exception) {
                Log.e(TAG, "record call failed: ${e.message}")
            }
        }.start()
    }

    /** Aakhri calls (background thread se hi call karo, Room main thread par mana hai). */
    fun recent(limit: Int): List<CallRecordEntity> {
        return RaeesDatabase.get(appContext).callRecordDao().recent(limit)
    }
}
