package com.raees.assistant

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.Intent

/**
 * Launcher widgets: AppWidgetHost se widgets lagte hain.
 * User widget picker se khud choose karta hai, koi widget zabardasti nahi lagta.
 * Widget ka data us app ka hota hai, Raees us ko parhta nahi.
 */
class WidgetHelper(private val activity: Activity) {

    companion object {
        const val HOST_ID = 1024
        const val REQ_PICK_WIDGET = 9001
        const val REQ_CONFIGURE_WIDGET = 9002
    }

    private val host = AppWidgetHost(activity, HOST_ID)
    private var pendingWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    fun startListening() = host.startListening()
    fun stopListening() = host.stopListening()

    fun pickWidget(): Intent {
        pendingWidgetId = host.allocateAppWidgetId()
        return Intent(AppWidgetManager.ACTION_APPWIDGET_PICK)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
    }

    fun pendingWidgetId(): Int = pendingWidgetId

    /** Picker se wapas aane par call karein. Null mile to widget nahi bana. */
    fun onWidgetPicked(resultCode: Int, data: Intent?): AppWidgetHostView? {
        if (resultCode != Activity.RESULT_OK) {
            if (pendingWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                host.deleteAppWidgetId(pendingWidgetId)
            }
            pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
            return null
        }
        val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
            ?: pendingWidgetId
        pendingWidgetId = id
        return createView(id)
    }

    fun createView(widgetId: Int): AppWidgetHostView? {
        val info = AppWidgetManager.getInstance(activity).getAppWidgetInfo(widgetId) ?: return null
        return host.createView(activity, widgetId, info)
    }

    fun needsConfigure(widgetId: Int): Intent? {
        val info = AppWidgetManager.getInstance(activity).getAppWidgetInfo(widgetId) ?: return null
        val configure = info.configure ?: return null
        return Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
            .setComponent(configure)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
    }

    fun deleteWidget(widgetId: Int) {
        host.deleteAppWidgetId(widgetId)
    }
}
