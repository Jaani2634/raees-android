package com.raees.assistant

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat

/**
 * Notification access: phone ki notifications parhna.
 * User khud Settings me "Notification access" me Raees on karta hai.
 * Aakhri 10 notifications save hoti hain, sirf phone me, kahin nahi bhejti.
 * Voice command "notifications parho" in ko bol kar sunata hai.
 */
class RaeesNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        // v0.1.7 fix round 3: badge count har notification par, chahe
        // title/text khaali ho. Khaali title/text ka guard sirf history
        // list (NotificationStore.add) ke liye hai, count ke liye nahi.
        // v0.1.7 fix round 5: apne package ki notifications bhi count
        // hoti hain (pehle `sbn.packageName != packageName` ki wajah se
        // nahi hoti thi, is liye BadgeTestActivity se post ki hui
        // notification par bhi badge nahi banta tha). Sirf ongoing
        // (foreground service jesi persistent) notifications count
        // nahi, warna VoiceService ki hamesha wali notification Raees
        // icon par mustaqil badge laga deti. System dots ka bhi yehi
        // rule hai: ongoing notification par dot nahi banta.
        if (!isOngoing(notification)) {
            NotificationStore.incrementCount(sbn.packageName)
        }
        val extras = notification.extras
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val text = extras.getCharSequence("android.text")?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        val item = NotificationStore.Item(
            packageName = sbn.packageName,
            title = title,
            text = text,
            time = sbn.postTime
        )
        NotificationStore.add(item)
        // v0.1.8 Step 6: messaging app ka text message ho to draft
        // banao (confirm-first: draft sirf tayyar hota hai, send
        // user ke Approve ke baad hi hota hai). Reply action
        // (RemoteInput) bhi saath rakho, taake approve par bheja
        // ja sake. Voice note aur OTP wale message DraftStore khud
        // chhanta hai.
        // Step 8 (v0.1.9): WhatsApp ka message ho to WhatsAppReplyService
        // faisla kare (allowlist par auto send, warna sirf draft).
        // Baqi messaging apps pehle jese DraftStore se draft banayein.
        val target = findReplyTarget(notification)
        if (sbn.packageName in WhatsAppReplyService.WHATSAPP_PACKAGES) {
            WhatsAppReplyService.onWhatsAppMessage(this, item, target)
        } else {
            DraftStore.captureIncoming(this, item, target)
        }
    }

    /**
     * Notification ka reply action dhoondo (RemoteInput wala).
     * Pehle seedhe actions mein, phir WearableExtender mein
     * (WhatsApp ka reply action kabhi wahan hota hai).
     */
    private fun findReplyTarget(notification: Notification): DraftStore.ReplyTarget? {
        val actions = notification.actions ?: emptyArray()
        for (action in actions) {
            val inputs = action.remoteInputs ?: continue
            val input = inputs.firstOrNull() ?: continue
            val pi = action.actionIntent ?: continue
            return DraftStore.ReplyTarget(pi, input)
        }
        try {
            val wearable = NotificationCompat.WearableExtender(notification)
            for (action in wearable.actions) {
                val inputs = action.remoteInputs ?: continue
                val input = inputs.firstOrNull() ?: continue
                val pi = action.actionIntent ?: continue
                // WearableExtender ka action androidx ka hai, is liye
                // input androidx.core.app.RemoteInput hai — ReplyTarget
                // ko android.app.RemoteInput chahiye, sirf resultKey
                // se dobara banao.
                val androidInput = android.app.RemoteInput.Builder(input.resultKey).build()
                return DraftStore.ReplyTarget(pi, androidInput)
            }
        } catch (e: Exception) {
        }
        return null
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        NotificationStore.removeByKey(key)
        // Jo notification count hui thi, usi ka count kam karo:
        // ongoing wali kabhi count nahi hui thi, is liye us ki
        // decrement bhi nahi.
        val notification = sbn.notification ?: return
        if (!isOngoing(notification)) {
            NotificationStore.decrementCount(sbn.packageName)
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        // Dobara connect ho to counts dobara banao (boot par 0 se shuru).
        // Ongoing notifications is mein bhi nahi gini jati (upar dekho).
        try {
            for (sbn in activeNotifications ?: emptyArray()) {
                val n = sbn.notification ?: continue
                if (!isOngoing(n)) {
                    NotificationStore.setCount(sbn.packageName, NotificationStore.count(sbn.packageName) + 1)
                }
            }
        } catch (e: Exception) {
        }
    }

    /** Ongoing notification (foreground service jesi persistent status). */
    private fun isOngoing(notification: Notification): Boolean {
        val flags = notification.flags
        return (flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
    }
}

object NotificationStore {
    data class Item(
        val packageName: String,
        val title: String,
        val text: String,
        val time: Long,
        val key: String = "$packageName-$time",
        // v0.1.8 Step 6: reply action (RemoteInput) — sirf memory
        // mein hai, taake draft approve par reply bheja ja sake.
        val replyTarget: DraftStore.ReplyTarget? = null
    )

    private val items = mutableListOf<Item>()
    private const val MAX_ITEMS = 10

    // v0.1.7 badges: package -> unread count. Sirf is session ke liye,
    // boot par 0 se shuru hota hai. Apne package ki notifications bhi
    // count hoti hain (round 5 se), sirf ongoing (foreground service
    // jesi persistent) notifications count nahi hoti.
    private val counts = HashMap<String, Int>()

    // v0.1.7 fix round 2: launcher ko live batana ke count badla, taake
    // grid dobara bane baghair onResume ka wait kiye badge dikh jaye.
    private val changeListeners = mutableSetOf<() -> Unit>()

    @Synchronized
    fun addChangeListener(listener: () -> Unit) {
        changeListeners.add(listener)
    }

    @Synchronized
    fun removeChangeListener(listener: () -> Unit) {
        changeListeners.remove(listener)
    }

    private fun notifyChanged() {
        val copy: List<() -> Unit>
        synchronized(this) { copy = changeListeners.toList() }
        copy.forEach { try { it() } catch (e: Exception) { } }
    }

    @Synchronized
    fun incrementCount(packageName: String) {
        counts[packageName] = (counts[packageName] ?: 0) + 1
        notifyChanged()
    }

    @Synchronized
    fun decrementCount(packageName: String) {
        val cur = (counts[packageName] ?: 0) - 1
        if (cur <= 0) counts.remove(packageName) else counts[packageName] = cur
        notifyChanged()
    }

    @Synchronized
    fun setCount(packageName: String, count: Int) {
        if (count <= 0) counts.remove(packageName) else counts[packageName] = count
        notifyChanged()
    }

    @Synchronized
    fun count(packageName: String): Int = counts[packageName] ?: 0

    @Synchronized
    fun clearCount(packageName: String) {
        counts.remove(packageName)
        notifyChanged()
    }

    @Synchronized
    fun add(item: Item) {
        items.removeAll { it.key == item.key }
        items.add(0, item)
        while (items.size > MAX_ITEMS) items.removeAt(items.size - 1)
    }

    @Synchronized
    fun removeByKey(key: String) {
        items.removeAll { it.key == key }
    }

    @Synchronized
    fun latest(count: Int = 3): List<Item> = items.take(count)
}
