package com.raees.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Gol DIALER (Step 3, v0.1.9, Full Plan feature 39).
 *
 * Number ring: 12 gol buttons (1-9, *, 0, #) dairay mein, beech mein
 * number display, neeche bara Call button aur backspace. Recent calls
 * aur contacts ki list bhi hai, tap par number bhar jata hai.
 *
 * Raees ko default dialer nahi banana, sirf apna dialer UI dena hai:
 * CALL_PHONE mile to seedha call (ACTION_CALL), na mile to system
 * dialer khulta hai (ACTION_DIAL). Outgoing call ka record
 * CallDetector likhta hai.
 *
 * GUI rule Section 12: aik screen aik kaam (sirf dialer), bara text,
 * 2 tap mein call (number + Call button), koi deep menu nahi, tap par
 * halki vibration (HapticHelper).
 */
class DialerActivity : AppCompatActivity() {

    companion object {
        private const val REQUEST_CALL_PERMISSIONS = 301
        private const val MAX_NUMBER_LENGTH = 15
    }

    private var number = ""
    private lateinit var numberDisplay: TextView
    private lateinit var permissionNotice: TextView
    private lateinit var permissionButton: Button
    private lateinit var recentContainer: LinearLayout
    private lateinit var contactsContainer: LinearLayout

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = ScrollView(this).apply {
            setBackgroundColor(HybridTheme.BG)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        root.addView(column)
        setContentView(root)

        val title = TextView(this).apply {
            text = getString(R.string.dialer_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(title)
        column.addView(title)

        numberDisplay = TextView(this).apply {
            text = getString(R.string.dialer_number_hint)
            setTextColor(HybridTheme.GOLD)
            textSize = 28f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(16))
            background = HybridTheme.glassPanel(this@DialerActivity, HybridTheme.CYAN)
        }
        FontHelper.applyTo(numberDisplay)
        val displayParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        displayParams.setMargins(0, dp(12), 0, dp(8))
        column.addView(numberDisplay, displayParams)

        val ring = buildRing()
        val ringParams = LinearLayout.LayoutParams(dp(340), dp(340))
        ringParams.gravity = Gravity.CENTER_HORIZONTAL
        ringParams.setMargins(0, dp(4), 0, dp(8))
        column.addView(ring, ringParams)

        val callRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val callButton = Button(this).apply {
            text = getString(R.string.dialer_call)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(HybridTheme.GOLD)
            }
            setTextColor(HybridTheme.BG)
            setOnClickListener {
                HapticHelper.confirm(this)
                placeCall()
            }
        }
        FontHelper.applyTo(callButton)
        val callParams = LinearLayout.LayoutParams(0, dp(64), 2f)
        callParams.setMargins(0, 0, dp(8), 0)
        callRow.addView(callButton, callParams)

        val backButton = Button(this).apply {
            text = getString(R.string.dialer_delete)
            textSize = 16f
            background = HybridTheme.glassPanel(this@DialerActivity, HybridTheme.CYAN)
            setTextColor(HybridTheme.CYAN)
            setOnClickListener {
                HapticHelper.tap(this)
                deleteLastDigit()
            }
            setOnLongClickListener {
                HapticHelper.longPress(this)
                number = ""
                updateDisplay()
                true
            }
        }
        FontHelper.applyTo(backButton)
        val backParams = LinearLayout.LayoutParams(0, dp(64), 1f)
        callRow.addView(backButton, backParams)
        column.addView(callRow)

        permissionNotice = TextView(this).apply {
            text = getString(R.string.dialer_permission_text)
            setTextColor(HybridTheme.AMBER)
            textSize = 14f
            visibility = ViewGroup.GONE
            setPadding(0, dp(12), 0, dp(4))
        }
        FontHelper.applyTo(permissionNotice)
        column.addView(permissionNotice)

        permissionButton = Button(this).apply {
            text = getString(R.string.dialer_permission_button)
            textSize = 15f
            background = HybridTheme.glassPanel(this@DialerActivity, HybridTheme.AMBER)
            setTextColor(HybridTheme.AMBER)
            visibility = ViewGroup.GONE
            setOnClickListener {
                HapticHelper.tap(this)
                requestCallPermissions()
            }
        }
        FontHelper.applyTo(permissionButton)
        column.addView(permissionButton)

        val recentHeader = TextView(this).apply {
            text = getString(R.string.dialer_recent)
            setTextColor(HybridTheme.CYAN)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(8))
        }
        FontHelper.applyTo(recentHeader)
        column.addView(recentHeader)

        recentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(recentContainer)

        val contactsHeader = TextView(this).apply {
            text = getString(R.string.dialer_contacts)
            setTextColor(HybridTheme.CYAN)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(8))
        }
        FontHelper.applyTo(contactsHeader)
        column.addView(contactsHeader)

        contactsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(contactsContainer)

        val prefill = intent.getStringExtra("number").orEmpty()
        if (prefill.isNotBlank()) setNumber(prefill)
        updatePermissionNotice()
        loadRecentCalls()
        loadContacts()
    }

    /**
     * Gol number ring: 12 buttons dairay mein. Angle upar se shuru
     * (12 baje), har button 30 degree aage, clockwise. Button asal
     * View hain (canvas nahi), taake dump mein text mile aur test
     * script un par tap kar sake.
     */
    private fun buildRing(): FrameLayout {
        val ring = FrameLayout(this)
        val digits = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
        val center = 170.0
        val radius = 120.0
        val size = 64
        for ((index, digit) in digits.withIndex()) {
            val angle = Math.toRadians(-90.0 + index * 30.0)
            val x = (center + radius * cos(angle)).toInt() - size / 2
            val y = (center + radius * sin(angle)).toInt() - size / 2
            val btn = Button(this).apply {
                text = digit
                textSize = 20f
                setTypeface(null, Typeface.BOLD)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(HybridTheme.PANEL)
                    setStroke(dp(2), HybridTheme.CYAN)
                }
                setTextColor(HybridTheme.TEXT)
                setOnClickListener {
                    HapticHelper.tap(this)
                    appendDigit(digit)
                }
            }
            FontHelper.applyTo(btn)
            val params = FrameLayout.LayoutParams(dp(size), dp(size))
            params.leftMargin = dp(x)
            params.topMargin = dp(y)
            ring.addView(btn, params)
        }
        return ring
    }

    private fun appendDigit(digit: String) {
        if (number.length >= MAX_NUMBER_LENGTH) return
        number += digit
        updateDisplay()
    }

    private fun deleteLastDigit() {
        if (number.isNotEmpty()) {
            number = number.dropLast(1)
            updateDisplay()
        }
    }

    private fun setNumber(value: String) {
        number = value.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
            .take(MAX_NUMBER_LENGTH)
        updateDisplay()
    }

    private fun updateDisplay() {
        numberDisplay.text = if (number.isEmpty()) {
            getString(R.string.dialer_number_hint)
        } else {
            number
        }
    }

    private fun placeCall() {
        if (number.isBlank()) {
            Toast.makeText(this, R.string.dialer_no_number, Toast.LENGTH_SHORT).show()
            return
        }
        val uri = Uri.parse("tel:$number")
        try {
            if (hasPermission(Manifest.permission.CALL_PHONE)) {
                android.util.Log.d("RaeesDialer", "call button, direct call intent")
                CallDetector.get(this).recordOutgoing(number, lookupName(number))
                startActivity(Intent(Intent.ACTION_CALL, uri))
            } else {
                android.util.Log.d("RaeesDialer", "call button, system dialer intent")
                startActivity(Intent(Intent.ACTION_DIAL, uri))
            }
        } catch (e: Exception) {
            android.util.Log.e("RaeesDialer", "call failed: ${e.message}")
            Toast.makeText(this, R.string.dialer_call_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun updatePermissionNotice() {
        val missing = !hasPermission(Manifest.permission.CALL_PHONE) ||
            !hasPermission(Manifest.permission.READ_CALL_LOG) ||
            !hasPermission(Manifest.permission.READ_CONTACTS)
        permissionNotice.visibility = if (missing) ViewGroup.VISIBLE else ViewGroup.GONE
        permissionButton.visibility = if (missing) ViewGroup.VISIBLE else ViewGroup.GONE
    }

    private fun requestCallPermissions() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(
                Manifest.permission.CALL_PHONE,
                Manifest.permission.READ_CALL_LOG,
                Manifest.permission.READ_CONTACTS
            ),
            REQUEST_CALL_PERMISSIONS
        )
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CALL_PERMISSIONS) {
            updatePermissionNotice()
            loadRecentCalls()
            loadContacts()
        }
    }

    private fun lookupName(number: String): String? {
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return null
        return CallDetector.lookupContactName(this, number)
    }

    private fun loadRecentCalls() {
        recentContainer.removeAllViews()
        if (!hasPermission(Manifest.permission.READ_CALL_LOG)) {
            recentContainer.addView(noticeRow(getString(R.string.dialer_permission_text)))
            return
        }
        val rows = queryRecentCalls()
        if (rows.isEmpty()) {
            recentContainer.addView(noticeRow(getString(R.string.dialer_no_recent)))
            return
        }
        for (row in rows) {
            recentContainer.addView(recentRow(row))
        }
    }

    private fun queryRecentCalls(): List<RecentCall> {
        val out = ArrayList<RecentCall>()
        var cursor: Cursor? = null
        try {
            cursor = contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.DATE,
                    CallLog.Calls.DURATION,
                    CallLog.Calls.TYPE
                ),
                null, null,
                // Step 7 (v0.1.9): sortOrder mein LIMIT nahi chalta,
                // provider "Invalid token LIMIT" se fail hota tha (run
                // #113 se). Sirf DATE DESC sort karo, pehle 10 rows
                // neeche loop mein lo.
                CallLog.Calls.DATE + " DESC"
            )
            while (cursor != null && cursor.moveToNext()) {
                if (out.size >= 10) break
                val num = cursor.getString(0).orEmpty()
                val name = cursor.getString(1).orEmpty()
                val date = cursor.getLong(2)
                val duration = cursor.getLong(3)
                val type = cursor.getInt(4)
                out.add(RecentCall(num, name, date, duration, type))
            }
        } catch (e: Exception) {
            android.util.Log.e("RaeesDialer", "recent calls failed: ${e.message}")
        } finally {
            cursor?.close()
        }
        return out
    }

    private fun recentRow(call: RecentCall): LinearLayout {
        val label = if (call.name.isNotBlank()) call.name else call.number
        val dateText = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault())
            .format(Date(call.date))
        val durationText = if (call.durationSec > 0) {
            ", ${call.durationSec / 60}m ${call.durationSec % 60}s"
        } else {
            ""
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = HybridTheme.glassPanel(this@DialerActivity, HybridTheme.CYAN)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(0, 0, 0, dp(8))
            layoutParams = params
            setOnClickListener {
                HapticHelper.tap(this)
                setNumber(call.number)
            }
        }
        val nameTv = TextView(this).apply {
            text = label
            setTextColor(
                if (call.type == CallLog.Calls.MISSED_TYPE) HybridTheme.AMBER
                else HybridTheme.TEXT
            )
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(nameTv)
        row.addView(nameTv)
        val metaTv = TextView(this).apply {
            text = "$dateText$durationText"
            setTextColor(HybridTheme.TEXT_DIM)
            textSize = 12f
            setPadding(0, dp(2), 0, 0)
        }
        FontHelper.applyTo(metaTv)
        row.addView(metaTv)
        return row
    }

    private fun loadContacts() {
        contactsContainer.removeAllViews()
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) {
            contactsContainer.addView(noticeRow(getString(R.string.dialer_permission_text)))
            return
        }
        val rows = queryContacts()
        if (rows.isEmpty()) {
            contactsContainer.addView(noticeRow(getString(R.string.dialer_no_contacts)))
            return
        }
        for ((name, num) in rows) {
            contactsContainer.addView(contactRow(name, num))
        }
    }

    private fun queryContacts(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        var cursor: Cursor? = null
        try {
            cursor = contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                ContactsContract.CommonDataKinds.Phone.HAS_PHONE_NUMBER + " = 1",
                null,
                // Step 7 (v0.1.9): sortOrder mein LIMIT nahi chalta
                // (recent calls wala hi bug). Pehle 10 neeche loop mein lo.
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            )
            while (cursor != null && cursor.moveToNext()) {
                if (out.size >= 10) break
                val name = cursor.getString(0).orEmpty()
                val num = cursor.getString(1).orEmpty()
                if (name.isNotBlank() && num.isNotBlank()) out.add(name to num)
            }
        } catch (e: Exception) {
            android.util.Log.e("RaeesDialer", "contacts failed: ${e.message}")
        } finally {
            cursor?.close()
        }
        return out
    }

    private fun contactRow(name: String, num: String): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = HybridTheme.glassPanel(this@DialerActivity, HybridTheme.GOLD)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(0, 0, 0, dp(8))
            layoutParams = params
            setOnClickListener {
                HapticHelper.tap(this)
                setNumber(num)
            }
        }
        val nameTv = TextView(this).apply {
            text = name
            setTextColor(HybridTheme.TEXT)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(nameTv)
        row.addView(nameTv)
        val numTv = TextView(this).apply {
            text = num
            setTextColor(HybridTheme.TEXT_DIM)
            textSize = 13f
            setPadding(0, dp(2), 0, 0)
        }
        FontHelper.applyTo(numTv)
        row.addView(numTv)
        return row
    }

    private fun noticeRow(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(HybridTheme.TEXT_DIM)
            textSize = 14f
            setPadding(0, dp(4), 0, dp(4))
        }.also { FontHelper.applyTo(it) }
    }

    private data class RecentCall(
        val number: String,
        val name: String,
        val date: Long,
        val durationSec: Long,
        val type: Int
    )
}
