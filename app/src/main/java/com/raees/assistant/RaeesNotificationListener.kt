package com.raees.assistant

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Notification access: phone ki notifications parhna.
 * User khud Settings me "Notification access" me Raees on karta hai.
 * Aakhri 10 notifications save hoti hain, sirf phone me, kahin nahi bhejti.
 * Voice command "notifications parho" in ko bol kar sunata hai.
 */
class RaeesNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val extras = notification.extras
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val text = extras.getCharSequence("android.text")?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        NotificationStore.add(
            NotificationStore.Item(
                packageName = sbn.packageName,
                title = title,
                text = text,
                time = sbn.postTime
            )
        )
        // v0.1.7 badges: har app ka unread count.
        if (sbn.packageName != packageName) {
            NotificationStore.incrementCount(sbn.packageName)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        NotificationStore.removeByKey(key)
        if (sbn.packageName != packageName) {
            NotificationStore.decrementCount(sbn.packageName)
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        // Dobara connect ho to counts dobara banao (boot par 0 se shuru).
        try {
            for (sbn in activeNotifications ?: emptyArray()) {
                if (sbn.packageName != packageName) {
                    NotificationStore.setCount(sbn.packageName, NotificationStore.count(sbn.packageName) + 1)
                }
            }
        } catch (e: Exception) {
        }
    }
}

object NotificationStore {
    data class Item(
        val packageName: String,
        val title: String,
        val text: String,
        val time: Long,
        val key: String = "$packageName-$time"
    )

    private val items = mutableListOf<Item>()
    private const val MAX_ITEMS = 10

    // v0.1.7 badges: package -> unread count. Sirf is session ke liye,
    // boot par 0 se shuru hota hai. Raees ki apni notifications count nahi.
    private val counts = HashMap<String, Int>()

    @Synchronized
    fun incrementCount(packageName: String) {
        counts[packageName] = (counts[packageName] ?: 0) + 1
    }

    @Synchronized
    fun decrementCount(packageName: String) {
        val cur = (counts[packageName] ?: 0) - 1
        if (cur <= 0) counts.remove(packageName) else counts[packageName] = cur
    }

    @Synchronized
    fun setCount(packageName: String, count: Int) {
        if (count <= 0) counts.remove(packageName) else counts[packageName] = count
    }

    @Synchronized
    fun count(packageName: String): Int = counts[packageName] ?: 0

    @Synchronized
    fun clearCount(packageName: String) {
        counts.remove(packageName)
    }

    @Synchronized
    fun add(item: Item) {
        items.removeAll { it.key == item.key }
        items.add(0, item)
        while (items.size > MAX_ITEMS) items.removeLast()
    }

    @Synchronized
    fun removeByKey(key: String) {
        items.removeAll { it.key == key }
    }

    @Synchronized
    fun latest(count: Int = 3): List<Item> = items.take(count)
}
