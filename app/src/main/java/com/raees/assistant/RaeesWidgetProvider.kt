package com.raees.assistant

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Raees home screen widget: waqt, aaj ki tareekh, agla routine aur
 * mic button. Tap karne par Raees khulta hai aur sunna shuru karta hai.
 *
 * Lock screen note: Android 5.0 ke baad third-party apps lock screen
 * par widget nahi laga sakti. Lock screen par Raees ki maujoodgi
 * notification se hoti hai (VoiceService ki notification lock screen
 * par dikhti hai, visibility public hai).
 */
class RaeesWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) updateWidget(context, manager, id)
    }

    private fun updateWidget(context: Context, manager: AppWidgetManager, id: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_raees)
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val dateFmt = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
        val now = Date()
        views.setTextViewText(R.id.widgetTime, timeFmt.format(now))
        views.setTextViewText(R.id.widgetDate, dateFmt.format(now))
        views.setTextViewText(R.id.widgetBrand, Branding.brandText(context))
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val routine = if (hour < 12) "Agla: Subah briefing 07:00" else "Agla: Raat plan 21:00"
        views.setTextViewText(R.id.widgetRoutine, routine)
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra("auto_listen", true)
        }
        val pending = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widgetRoot, pending)
        views.setOnClickPendingIntent(R.id.widgetMic, pending)
        manager.updateAppWidget(id, views)
    }
}
