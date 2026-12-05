package com.raees.assistant

import android.app.Activity
import android.os.Bundle
import android.util.Log

/**
 * v0.1.7 fix round 5: badge test trigger, sirf debug builds ke liye.
 *
 * Masla: `adb shell cmd notification post` se notification hamesha
 * caller (com.android.shell) ke package par post hoti hai, aur shell ka
 * launcher mein koi icon nahi. Is liye 3 rounds se badge ka visual
 * check kabhi ho hi nahi saka. Is activity se app khud apne package
 * (com.raees.assistant) se notification post karti hai, taake poori
 * chain (listener, NotificationStore, grid badge) asli notification se
 * verify ho. Raees app launcher ki page 2 par hai, is liye badge Raees
 * ke icon par dikhta hai.
 *
 * v0.1.7 fix round 6: Log.d lines, taake Run #56 wali gumshudgi tay
 * ho sake (activity start hui thi, lekin "Badge test" record dumpsys
 * mein nahi mila). Tag "RaeesBadgeTest": onCreate, DEBUG value, post
 * aur cancel har step par log hota hai.
 *
 * Safe kyun hai:
 * - Manifest mein exported=false, koi intent-filter nahi, is liye
 *   launcher mein icon nahi banta aur bahar ki app is ko khol nahi sakti.
 *   Sirf `adb shell am start` se khulti hai (test harness).
 * - onCreate mein pehle BuildConfig.DEBUG check: release build mein
 *   kuch nahi karti, foran finish. Debug APK (sandbox test wala) mein
 *   hi notification post hoti hai.
 * - Sirf aik test notification post karti hai (fixed id 9001, channel
 *   raees_status), ya "cancel" extra mile to us ko hata deti hai.
 *   Koi data nahi parhti, koi network nahi, koi setting nahi badalti.
 * - NoDisplay theme + noHistory + excludeFromRecents: screen par
 *   kuch nahi dikhta, recents mein nahi aati.
 */
class BadgeTestActivity : Activity() {

    companion object {
        private const val TAG = "RaeesBadgeTest"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(TAG, "onCreate: start, DEBUG=" + BuildConfig.DEBUG)
        try {
            if (BuildConfig.DEBUG) {
                if (intent.getBooleanExtra("cancel", false)) {
                    Log.d(TAG, "cancel=true, cancelling badge test notification")
                    NotificationHelper.cancelBadgeTest(this)
                    Log.d(TAG, "cancelBadgeTest done")
                } else if (intent.getBooleanExtra("draft_test", false)) {
                    // v0.1.8 Step 7: draft test seed — emulator mein koi
                    // asli messaging app nahi hoti, is liye listener
                    // tak kabhi WhatsApp notification nahi pohanchti.
                    // Ye seed wahi captureIncoming chalata hai jo
                    // listener chalata hai, sirf aik synthetic WhatsApp
                    // item se (package com.whatsapp, replyTarget null —
                    // is liye Approve par reply nahi jayega, draft
                    // pending hi rahega aur "Notification chali gayi"
                    // note aayega; asal send sirf asli phone par asli
                    // notification se hota hai). Draft ka text
                    // OfflineBrain (LiteBrain) se banta hai.
                    Log.d("RaeesDraftTest", "seeding test draft via captureIncoming")
                    DraftStore.captureIncoming(
                        this,
                        NotificationStore.Item(
                            packageName = "com.whatsapp",
                            title = "Test Ammi",
                            text = "Salam beta, kya haal hai?",
                            time = System.currentTimeMillis()
                        ),
                        null
                    )
                    Log.d("RaeesDraftTest", "captureIncoming called")
                } else {
                    Log.d(TAG, "posting badge test notification")
                    NotificationHelper.showBadgeTest(this)
                    Log.d(TAG, "showBadgeTest returned")
                }
            } else {
                Log.d(TAG, "release build, doing nothing")
            }
        } catch (e: Exception) {
            Log.e(TAG, "BadgeTestActivity failed", e)
        } finally {
            finish()
        }
    }
}
