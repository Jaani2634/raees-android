package com.raees.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * App drawer (Step 2, v0.1.9, Full Plan feature 44).
 *
 * Home ki search pill se khulta hai. A-Z sorted saari apps, A-Z
 * index rail (tap par us letter par scroll), search box, mic se
 * voice search (bol kar dhoondho), contacts search (ijazat ho to),
 * aur settings ki chhoti list (theme, themed icons).
 *
 * GUI rule Section 12: aik screen aik task (dhoondho aur kholo),
 * bara text, bara icon, search aik tap mein, koi deep menu nahi.
 * Koi naya layout XML nahi, UI code se banta hai.
 */
class AppDrawerActivity : AppCompatActivity() {
    /** Royal-aware palette: Royal mein gold/black, warna Hybrid cyan/gold. */
    private val palette get() = RoyalTheme.palette(this)

    private lateinit var searchBox: EditText
    private lateinit var appScroll: ScrollView
    private lateinit var appList: LinearLayout
    private lateinit var contactContainer: LinearLayout
    private lateinit var contactHeader: TextView
    private lateinit var indexRail: LinearLayout
    private lateinit var themeRow: TextView
    private lateinit var themedRow: TextView

    private var allApps: List<LauncherActivity.AppInfo> = emptyList()
    private val rowByLetter = HashMap<String, View>()
    private var query = ""

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(palette.bg)
        }
        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(8), dp(16))
        }
        root.addView(main, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        indexRail = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        root.addView(indexRail, LinearLayout.LayoutParams(dp(28), ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)

        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        searchBox = EditText(this).apply {
            hint = getString(R.string.search_pill_hint)
            setTextColor(palette.text)
            setHintTextColor(palette.textDim)
            textSize = 16f
            background = HybridTheme.glassPanel(this@AppDrawerActivity, palette.accent)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        FontHelper.applyTo(searchBox)
        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                query = s?.toString().orEmpty()
                rebuildAppRows()
                refreshContacts()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        val micBtn = Button(this).apply {
            text = "Mic"
            setTextColor(palette.accent2)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@AppDrawerActivity, palette.accent2)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { startVoiceSearch() }
        }
        FontHelper.applyTo(micBtn)
        searchRow.addView(searchBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val micParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        micParams.setMargins(dp(8), 0, 0, 0)
        searchRow.addView(micBtn, micParams)
        main.addView(searchRow)

        contactHeader = TextView(this).apply {
            text = getString(R.string.drawer_contacts)
            setTextColor(palette.accent2)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(12), 0, dp(4))
            visibility = View.GONE
        }
        FontHelper.applyTo(contactHeader)
        main.addView(contactHeader)
        contactContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        main.addView(contactContainer)

        buildSettingsRows(main)

        appScroll = ScrollView(this)
        appList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        appScroll.addView(appList)
        main.addView(
            appScroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )

        loadApps()
    }

    private fun buildSettingsRows(main: LinearLayout) {
        val header = TextView(this).apply {
            text = getString(R.string.drawer_settings)
            setTextColor(palette.accent2)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(12), 0, dp(4))
        }
        FontHelper.applyTo(header)
        main.addView(header)

        themeRow = TextView(this).apply {
            text = themeRowText()
            setTextColor(palette.text)
            textSize = 16f
            background = HybridTheme.glassPanel(this@AppDrawerActivity, palette.accent2)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { showThemePicker() }
        }
        FontHelper.applyTo(themeRow)
        main.addView(themeRow)

        themedRow = TextView(this).apply {
            text = themedRowText()
            setTextColor(palette.text)
            textSize = 16f
            background = HybridTheme.glassPanel(this@AppDrawerActivity, palette.accent2)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener {
                WidgetPolish.setThemedIconsOn(
                    this@AppDrawerActivity,
                    !WidgetPolish.themedIconsOn(this@AppDrawerActivity)
                )
                themedRow.text = themedRowText()
                rebuildAppRows()
            }
        }
        FontHelper.applyTo(themedRow)
        main.addView(themedRow)

        // Step 5 (Vision v0.2.0): Vision entry. Home par sirf
        // 3 bare button hain (Mic/Chat/Settings, locked rule),
        // is liye Vision yahan drawer row se khulta hai — aur
        // floating eye button se kisi bhi screen se.
        val visionRow = TextView(this).apply {
            text = getString(R.string.vision5_drawer)
            setTextColor(palette.text)
            textSize = 16f
            background = HybridTheme.glassPanel(this@AppDrawerActivity, palette.accent)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener {
                startActivity(Intent(this@AppDrawerActivity, VisionActivity::class.java))
            }
        }
        FontHelper.applyTo(visionRow)
        main.addView(visionRow)
    }

    private fun themeRowText(): String {
        val theme = ThemeEngine.themeById(ThemeEngine.currentThemeId(this))
        return "${getString(R.string.theme_title)}: ${getString(theme.labelRes)}"
    }

    private fun themedRowText(): String {
        val state = if (WidgetPolish.themedIconsOn(this)) "On" else "Off"
        return "${getString(R.string.widget_themed_icons)}: $state"
    }

    private fun showThemePicker() {
        val names = ThemeEngine.THEMES.map { getString(it.labelRes) }.toTypedArray()
        val current = ThemeEngine.THEMES
            .indexOfFirst { it.id == ThemeEngine.currentThemeId(this) }
            .coerceAtLeast(0)
        DialogHelper.builder(this)
            .setTitle(getString(R.string.theme_title))
            .setSingleChoiceItems(names, current) { dialog, which ->
                ThemeEngine.applyTheme(this, ThemeEngine.THEMES[which].id)
                Toast.makeText(this, R.string.theme_applied, Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                recreate()
            }
            .show()
    }

    private fun loadApps() {
        Thread {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val infos = pm.queryIntentActivities(intent, 0)
            val hidden = LauncherPrefs.hiddenApps(this@AppDrawerActivity)
            val apps = infos.mapNotNull {
                val pkg = it.activityInfo.packageName
                if (hidden.contains(pkg)) {
                    null
                } else {
                    LauncherActivity.AppInfo(
                        it.loadLabel(pm).toString(),
                        pkg,
                        it.loadIcon(pm),
                        it.activityInfo.name
                    )
                }
            }.sortedBy { it.label.lowercase() }
            runOnUiThread {
                allApps = apps
                rebuildIndexRail()
                rebuildAppRows()
            }
        }.start()
    }

    private fun rebuildAppRows() {
        appList.removeAllViews()
        rowByLetter.clear()
        val q = query.trim().lowercase()
        val shown = if (q.isEmpty()) {
            allApps
        } else {
            allApps.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
        if (shown.isEmpty()) {
            val empty = TextView(this).apply {
                text = getString(R.string.drawer_no_results)
                setTextColor(palette.textDim)
                textSize = 16f
                setPadding(0, dp(16), 0, 0)
            }
            FontHelper.applyTo(empty)
            appList.addView(empty)
            return
        }
        for (app in shown) {
            val letter = app.label.firstOrNull()?.uppercaseChar()?.toString() ?: "#"
            val row = appRow(app)
            row.tag = letter
            if (letter !in rowByLetter) rowByLetter[letter] = row
            appList.addView(row)
        }
    }

    private fun appRow(app: LauncherActivity.AppInfo): View {
        val sizePx = dp(48)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        val icon = ImageView(this).apply {
            setImageDrawable(WidgetPolish.displayIcon(this@AppDrawerActivity, app, sizePx))
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
        }
        val name = TextView(this).apply {
            text = WidgetPolish.displayLabel(this@AppDrawerActivity, app.packageName, app.label)
            setTextColor(palette.text)
            textSize = 16f
            setPadding(dp(12), 0, 0, 0)
            gravity = Gravity.CENTER_VERTICAL
        }
        FontHelper.applyTo(name)
        row.addView(icon)
        row.addView(
            name,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        row.setOnClickListener { launchApp(app) }
        return row
    }

    private fun launchApp(app: LauncherActivity.AppInfo) {
        val intent = packageManager.getLaunchIntentForPackage(app.packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        FolderStore.recordRecent(this, app.packageName)
        // v0.2.0 home redesign: Recommended apps ke liye launch count.
        FolderStore.recordLaunch(this, app.packageName)
        finish()
    }

    private fun rebuildIndexRail() {
        indexRail.removeAllViews()
        val letters = allApps
            .mapNotNull { it.label.firstOrNull()?.uppercaseChar()?.toString() }
            .distinct()
            .sorted()
        for (letter in letters) {
            val tv = TextView(this).apply {
                text = letter
                setTextColor(palette.accent)
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, dp(2), 0, dp(2))
                gravity = Gravity.CENTER
                setOnClickListener { scrollToLetter(letter) }
            }
            indexRail.addView(tv)
        }
    }

    private fun scrollToLetter(letter: String) {
        val row = rowByLetter[letter] ?: return
        appScroll.post { appScroll.smoothScrollTo(0, row.top) }
    }

    private fun startVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ur-PK")
            putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.search_pill_hint))
        }
        try {
            startActivityForResult(intent, REQ_VOICE_SEARCH)
        } catch (e: Exception) {
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VOICE_SEARCH && resultCode == RESULT_OK) {
            val heard = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!heard.isNullOrBlank()) {
                searchBox.setText(heard)
                searchBox.setSelection(heard.length)
            }
        }
    }

    private fun refreshContacts() {
        contactContainer.removeAllViews()
        val q = query.trim()
        if (q.length < 2) {
            contactHeader.visibility = View.GONE
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            contactHeader.visibility = View.VISIBLE
            val row = TextView(this).apply {
                text = getString(R.string.drawer_contacts_permission)
                setTextColor(palette.accent)
                textSize = 15f
                setPadding(dp(4), dp(8), dp(4), dp(8))
                setOnClickListener {
                    ActivityCompat.requestPermissions(
                        this@AppDrawerActivity,
                        arrayOf(Manifest.permission.READ_CONTACTS),
                        REQ_CONTACTS
                    )
                }
            }
            FontHelper.applyTo(row)
            contactContainer.addView(row)
            return
        }
        val results = searchContacts(q)
        if (results.isEmpty()) {
            contactHeader.visibility = View.GONE
            return
        }
        contactHeader.visibility = View.VISIBLE
        for ((name, number) in results) {
            val row = TextView(this).apply {
                text = "$name  •  $number"
                setTextColor(palette.text)
                textSize = 15f
                setPadding(dp(4), dp(8), dp(4), dp(8))
                setOnClickListener { dial(number) }
            }
            FontHelper.applyTo(row)
            contactContainer.addView(row)
        }
    }

    private fun searchContacts(q: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%$q%")
        try {
            contentResolver.query(
                uri, projection, selection, args,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                var count = 0
                while (cursor.moveToNext() && count < 5) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "" else ""
                    val num = if (numIdx >= 0) cursor.getString(numIdx) ?: "" else ""
                    if (name.isNotBlank()) {
                        out.add(name to num)
                        count++
                    }
                }
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun dial(number: String) {
        try {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
        } catch (e: Exception) {
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CONTACTS) refreshContacts()
    }

    companion object {
        private const val REQ_VOICE_SEARCH = 1001
        private const val REQ_CONTACTS = 1002
    }
}
