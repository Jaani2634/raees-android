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
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        NotificationStore.removeByKey(key)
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
