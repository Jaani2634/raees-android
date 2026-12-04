package com.raees.assistant

import android.app.Activity
import android.os.Bundle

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            if (BuildConfig.DEBUG) {
                if (intent.getBooleanExtra("cancel", false)) {
                    NotificationHelper.cancelBadgeTest(this)
                } else {
                    NotificationHelper.showBadgeTest(this)
                }
            }
        } catch (e: Exception) {
        } finally {
            finish()
        }
    }
}
