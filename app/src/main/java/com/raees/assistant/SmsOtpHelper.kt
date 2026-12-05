package com.raees.assistant

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status

/**
 * Step 6 (v0.1.8): SMS User Consent API se OTP parhna.
 *
 * - Is mein SMS permission nahi chahiye. OTP aane par system dialog
 *   aata hai, user har dafa khud Allow karta hai — yehi confirm-first
 *   rule hai. Allow ke baad hi OTP parha jata hai.
 * - API real AAR (play-services-auth-api-phone 18.0.2) se javap se
 *   verify ki hai: SmsRetriever.getClient(Activity/Context),
 *   startSmsUserConsent(String?), SMS_RETRIEVED_ACTION,
 *   EXTRA_STATUS, EXTRA_CONSENT_INTENT, EXTRA_SMS_MESSAGE.
 * - OTP kabhi save nahi hota: na DB mein, na learning data mein, na
 *   chat history mein. Sirf us waqt ke callback mein milta hai, aur
 *   caller (MainActivity) usay sirf clipboard mein copy karta hai.
 * - Consent ka waqt 5 minute hai: is ke baad dobara startListening
 *   karna hota hai. MainActivity onCreate aur onResume par dobara
 *   shuru karta hai; user "OTP suno" keh kar bhi dobara shuru kar
 *   sakta hai (is ke liye koi router route nahi, sirf re-arm hai).
 */
object SmsOtpHelper {

    /** startActivityForResult ka request code (consent dialog ke liye). */
    const val REQUEST_OTP_CONSENT = 9002

    private var receiver: BroadcastReceiver? = null

    /**
     * Sunna shuru karo (5 minute ke liye). Pehle se chal raha ho to
     * dobara register nahi hota. Play Services na ho to false.
     */
    fun startListening(activity: Activity): Boolean {
        if (receiver != null) {
            Log.d("RaeesSmsOtp", "already listening")
            return true
        }
        val filter = IntentFilter(SmsRetriever.SMS_RETRIEVED_ACTION)
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != SmsRetriever.SMS_RETRIEVED_ACTION) return
                val status = intent.getParcelableExtra<Status>(SmsRetriever.EXTRA_STATUS)
                    ?: return
                if (status.statusCode != CommonStatusCodes.SUCCESS) return
                val consent = intent.getParcelableExtra<Intent>(SmsRetriever.EXTRA_CONSENT_INTENT)
                    ?: return
                // Step 7: logcat saboot — OTP khud yahan kabhi log nahi
                // hota, sirf ye ke consent dialog khul raha hai.
                Log.d("RaeesSmsOtp", "SMS received, starting consent dialog")
                try {
                    activity.startActivityForResult(consent, REQUEST_OTP_CONSENT)
                } catch (e: Exception) {
                    Log.d("RaeesSmsOtp", "consent start failed: ${e.message}")
                }
            }
        }
        return try {
            ContextCompat.registerReceiver(
                activity, r, filter, ContextCompat.RECEIVER_EXPORTED
            )
            receiver = r
            Log.d("RaeesSmsOtp", "listening started (5 min consent window)")
            true
        } catch (e: Exception) {
            Log.d("RaeesSmsOtp", "listening failed: ${e.message}")
            false
        }
    }

    /** Sunna band karo (receiver unregister). */
    fun stopListening(context: Context) {
        val r = receiver ?: return
        receiver = null
        try {
            context.unregisterReceiver(r)
        } catch (e: Exception) {
        }
    }

    /**
     * Consent dialog ka natija: Allow hua to SMS se OTP nikaalo.
     * Result OK na ho ya OTP na mile to null — OTP kahin save nahi
     * hota, sirf yahan se wapas milta hai.
     */
    fun handleActivityResult(requestCode: Int, resultCode: Int, data: Intent?): String? {
        if (requestCode != REQUEST_OTP_CONSENT) return null
        if (resultCode != Activity.RESULT_OK) return null
        val message = data?.getStringExtra(SmsRetriever.EXTRA_SMS_MESSAGE)
            ?: return null
        return extractOtp(message)
    }

    /**
     * SMS se OTP nikaalo: 4 se 8 digit ka number. 6 digit ko pehle
     * tarjeeh hai (aam OTP), phir 4 digit, phir pehla number.
     * Lookaround (?<!\d)...(?!\d) is liye hai taake phone number
     * (10-11 digit) ka tukra OTP na ban jaye — poora lamba number
     * match hi nahi hota, sirf alag khara number milta hai.
     */
    fun extractOtp(message: String?): String? {
        if (message.isNullOrBlank()) return null
        val digits = Regex("(?<!\\d)\\d{4,8}(?!\\d)").findAll(message).map { it.value }.toList()
        if (digits.isEmpty()) return null
        return digits.firstOrNull { it.length == 6 }
            ?: digits.firstOrNull { it.length == 4 }
            ?: digits.first()
    }
}
