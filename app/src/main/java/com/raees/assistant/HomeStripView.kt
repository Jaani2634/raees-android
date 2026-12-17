package com.raees.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Upar ki strip (Stage 3 Step 1, Full Plan feature 37).
 *
 * Home ke upar aik strip: waqt, tareekh, mosam aur battery. Mosam par
 * tap karo to mosam ki detail khule, battery par tap karo to battery
 * setting khule. Waqt TextClock se khud update hota hai, tareekh har
 * 30 second mein update hoti hai, battery system broadcast se aati hai,
 * mosam LauncherActivity se set hota hai (Open-Meteo, pehle se hai).
 */
class HomeStripView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    /** Mosam par tap par detail dikhao. */
    var onWeatherClick: (() -> Unit)? = null

    /** Battery par tap par battery setting kholo. */
    var onBatteryClick: (() -> Unit)? = null

    private val dateText: TextView
    private val weatherText: TextView
    private val weatherIcon: ImageView
    private val batteryText: TextView
    private val batteryState: TextView

    private val dateHandler = Handler(Looper.getMainLooper())
    private val dateUpdater = object : Runnable {
        override fun run() {
            updateDate()
            dateHandler.postDelayed(this, 30000L)
        }
    }

    private var batteryReceiverOn = false

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        // Styled theme (Royal/Arc): palette frame; warna sci-fi frame.
        val palette = RoyalTheme.palette(context)
        if (RoyalTheme.isStyled(context)) {
            background = RoyalTheme.glassPanel(context, palette.accent)
        } else {
            setBackgroundResource(R.drawable.frame_scifi)
        }
        setPadding(16, 12, 16, 12)

        val styled = RoyalTheme.isStyled(context)
        val cyan = if (styled) palette.accent
            else ContextCompat.getColor(context, R.color.jarvis_cyan)
        val amber = if (styled) palette.accent2
            else ContextCompat.getColor(context, R.color.jarvis_amber)
        val dim = if (styled) palette.textDim
            else ContextCompat.getColor(context, R.color.jarvis_text_dim)

        fun section(label: String): LinearLayout {
            val box = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
            }
            val labelView = TextView(context).apply {
                text = label
                textSize = 11f
                setTextColor(amber)
                gravity = Gravity.CENTER
            }
            box.addView(labelView)
            return box
        }

        fun valueText(bold: Boolean = false): TextView {
            return TextView(context).apply {
                textSize = 15f
                setTextColor(cyan)
                gravity = Gravity.CENTER
                FontHelper.applyTo(this, bold)
            }
        }

        // Waqt: TextClock khud update hota hai.
        val timeBox = section("TIME")
        val clock = TextClock(context).apply {
            format12Hour = "hh:mm a"
            format24Hour = "HH:mm"
            textSize = 18f
            setTextColor(cyan)
            gravity = Gravity.CENTER
            FontHelper.applyTo(this)
        }
        timeBox.addView(clock)
        addView(timeBox)

        // Tareekh.
        val dateBox = section("DATE")
        dateText = valueText().apply { textSize = 13f; setTextColor(dim) }
        dateBox.addView(dateText)
        addView(dateBox)

        // Mosam: icon + text, tap par detail.
        val weatherBox = section("WEATHER")
        weatherIcon = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(36, 36)
            setImageResource(R.drawable.ic_weather_sun)
            setColorFilter(cyan)
            visibility = GONE
        }
        weatherBox.addView(weatherIcon)
        weatherText = valueText().apply {
            textSize = 13f
            text = context.getString(R.string.launcher_weather_loading)
        }
        weatherBox.addView(weatherText)
        weatherBox.setOnClickListener { onWeatherClick?.invoke() }
        addView(weatherBox)

        // Battery: percent + charging.
        val batteryBox = section("BATTERY")
        batteryText = valueText(true)
        batteryBox.addView(batteryText)
        batteryState = TextView(context).apply {
            textSize = 11f
            setTextColor(dim)
            gravity = Gravity.CENTER
            visibility = GONE
        }
        batteryBox.addView(batteryState)
        batteryBox.setOnClickListener { onBatteryClick?.invoke() }
        addView(batteryBox)

        updateDate()
    }

    // NOTE: batteryReceiver init ke BAAD aata hai, kyun ke us ka
    // onReceive batteryText/batteryState parhta hai, jo init mein assign
    // hote hain. Pehle ye init se pehle tha, is liye Kotlin ke
    // definite-assignment rule se compile fail hota tha
    // ("Variable 'batteryText' must be initialized").
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_BATTERY_CHANGED) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
            batteryText.text = if (percent >= 0) "$percent%" else "--"
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            batteryState.text = if (charging) "Charging" else ""
            batteryState.visibility = if (charging) VISIBLE else GONE
        }
    }

    /** Mosam set karo (LauncherActivity se, Open-Meteo ke baad). */
    fun setWeather(text: String, iconRes: Int) {
        weatherText.text = text
        weatherIcon.setImageResource(iconRes)
        weatherIcon.visibility = VISIBLE
    }

    private fun updateDate() {
        val fmt = SimpleDateFormat(
            context.getString(R.string.date_format), Locale.getDefault()
        )
        dateText.text = fmt.format(Date())
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        dateHandler.post(dateUpdater)
        if (!batteryReceiverOn) {
            context.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            batteryReceiverOn = true
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        dateHandler.removeCallbacks(dateUpdater)
        if (batteryReceiverOn) {
            try {
                context.unregisterReceiver(batteryReceiver)
            } catch (e: Exception) {
            }
            batteryReceiverOn = false
        }
    }
}
