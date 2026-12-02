package com.byfilipp.widget

import android.app.Activity
import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Settings screen. Opened when a widget is added or tapped, and from the launcher.
 * Launched without a widget id it edits the defaults (id 0) used by widgets with no own settings.
 * Cards use Material You (wallpaper-based) surface colors on Android 12+.
 */
class SettingsActivity : Activity() {

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun hm(m: Int): String = String.format("%02d:%02d", m / 60, m % 60)

    private fun isDark(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun surface(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return getColor(
                if (isDark()) android.R.color.system_neutral1_800 else android.R.color.system_neutral1_100,
            )
        }
        return if (isDark()) 0xFF2B2B30.toInt() else 0xFFF1F1F5.toInt()
    }

    /** A rounded card (28dp) with an optional title, added to [parent]. */
    private fun card(parent: LinearLayout, titleRes: Int): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(px(18), px(14), px(18), px(18))
        val bg = GradientDrawable()
        bg.setColor(surface())
        bg.cornerRadius = px(28).toFloat()
        c.background = bg
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        )
        lp.topMargin = px(12)
        c.layoutParams = lp
        val t = TextView(this)
        t.setText(titleRes)
        t.textSize = 17f
        t.typeface = Typeface.DEFAULT_BOLD
        t.setPadding(0, 0, 0, px(6))
        c.addView(t)
        parent.addView(c)
        return c
    }

    private fun cap(parent: LinearLayout, textRes: Int) {
        val t = TextView(this)
        t.setText(textRes)
        t.textSize = 14f
        t.setPadding(0, px(10), 0, px(2))
        parent.addView(t)
    }

    private fun seek(parent: LinearLayout, titleRes: Int, min: Int, max: Int, v: Int, suffix: String): SeekBar {
        val tv = TextView(this)
        val sb = SeekBar(this)
        sb.max = max - min
        sb.progress = v - min
        fun upd() { tv.text = "${getString(titleRes)}: ${sb.progress + min}$suffix" }
        upd()
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) = upd()
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        tv.setPadding(0, px(10), 0, 0)
        parent.addView(tv)
        parent.addView(sb)
        return sb
    }

    /** Editable list of bell times (start/end) for one group of days. */
    private inner class BellSection(parent: LinearLayout, titleRes: Int, initial: List<Slot>) {
        val rows = mutableListOf<Pair<EditText, EditText>>()
        private val box = LinearLayout(this@SettingsActivity)

        init {
            val c = card(parent, titleRes)
            box.orientation = LinearLayout.VERTICAL
            c.addView(box)
            for (s in initial) addRow(hm(s.start), hm(s.end))
            val add = Button(this@SettingsActivity)
            add.setText(R.string.s_add_lesson)
            add.setOnClickListener { addNext() }
            c.addView(add)
        }

        private fun renumber() {
            for (i in 0 until box.childCount) {
                ((box.getChildAt(i) as LinearLayout).getChildAt(0) as TextView).text = "${i + 1}"
            }
        }

        private fun timeField(v: String): EditText {
            val e = EditText(this@SettingsActivity)
            e.setText(v)
            e.hint = getString(R.string.s_bells_hint)
            e.inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
            e.textSize = 14f
            e.gravity = Gravity.CENTER
            e.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            return e
        }

        fun addRow(start: String, end: String) {
            val row = LinearLayout(this@SettingsActivity)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(0, px(2), 0, px(2))
            val n = TextView(this@SettingsActivity)
            n.text = "${rows.size + 1}"
            n.minWidth = px(28)
            n.textSize = 14f
            val s = timeField(start)
            val e = timeField(end)
            val dash = TextView(this@SettingsActivity)
            dash.text = "–"
            dash.setPadding(px(4), 0, px(4), 0)
            val del = Button(this@SettingsActivity)
            del.setText(R.string.s_del)
            del.textSize = 12f
            del.setOnClickListener {
                rows.removeAll { it.first === s }
                box.removeView(row)
                renumber()
            }
            row.addView(n); row.addView(s); row.addView(dash); row.addView(e); row.addView(del)
            box.addView(row)
            rows.add(s to e)
        }

        /** New row: starts 15 minutes after the last one ends, lasts 40 minutes. */
        private fun addNext() {
            val last = rows.lastOrNull()?.second?.text?.toString().orEmpty()
            val lm = last.split(":").mapNotNull { it.trim().toIntOrNull() }
            val start = if (lm.size == 2) (lm[0] * 60 + lm[1] + 15) % (24 * 60) else 8 * 60
            addRow(hm(start), hm((start + 40) % (24 * 60)))
            renumber()
        }

        fun text(): String = rows.joinToString("\n") { (s, e) ->
            "${s.text.toString().trim()}-${e.text.toString().trim()}"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        val hasWidget = widgetId != AppWidgetManager.INVALID_APPWIDGET_ID
        if (hasWidget) {
            setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        }

        val store = Store(this)
        val cfg = store.loadCfg(if (hasWidget) widgetId else 0)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(px(16), px(16), px(16), px(32))

        // Appearance
        val look = card(root, R.string.s_appearance)

        cap(look, R.string.s_theme)
        val themeSp = Spinner(this)
        themeSp.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            listOf(getString(R.string.theme_dark), getString(R.string.theme_light)),
        )
        themeSp.setSelection(cfg.theme)
        look.addView(themeSp)

        val dynamicSw = Switch(this)
        dynamicSw.setText(R.string.s_dynamic)
        dynamicSw.isChecked = cfg.dynamic
        dynamicSw.setPadding(0, px(10), 0, px(2))
        look.addView(dynamicSw)

        cap(look, R.string.s_accent)
        val accentSp = Spinner(this)
        accentSp.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            resources.getStringArray(R.array.accent_names).toList(),
        )
        accentSp.setSelection(cfg.accent)
        look.addView(accentSp)

        val alphaSb = seek(look, R.string.s_opacity, 10, 100, cfg.alpha, "%")
        val scaleSb = seek(look, R.string.s_textsize, 80, 140, cfg.scale, "%")

        // Content
        val content = card(root, R.string.s_content)
        val upSb = seek(content, R.string.s_upcoming, 0, 5, cfg.upcoming, "")
        val teacherSw = Switch(this)
        teacherSw.setText(R.string.s_teacher)
        teacherSw.isChecked = cfg.teacher
        teacherSw.setPadding(0, px(10), 0, px(2))
        content.addView(teacherSw)
        val timesSw = Switch(this)
        timesSw.setText(R.string.s_times)
        timesSw.isChecked = cfg.times
        timesSw.setPadding(0, px(10), 0, px(2))
        content.addView(timesSw)
        val headerSw = Switch(this)
        headerSw.setText(R.string.s_show_header)
        headerSw.isChecked = cfg.header
        headerSw.setPadding(0, px(10), 0, px(2))
        content.addView(headerSw)
        val cdSw = Switch(this)
        cdSw.setText(R.string.s_show_cd)
        cdSw.isChecked = cfg.countdown
        cdSw.setPadding(0, px(10), 0, px(2))
        content.addView(cdSw)

        // Bell times: Monday, Tuesday-Friday, Saturday
        val bellMap = Parse.bellsMap(store.bellsText)
        val monSec = BellSection(root, R.string.s_bells_mon, bellMap[1].orEmpty())
        val tfSec = BellSection(root, R.string.s_bells_tf, bellMap[2].orEmpty())
        val satSec = BellSection(root, R.string.s_bells_sat, bellMap[6].orEmpty())

        // Schedule
        val schedCard = card(root, R.string.s_schedule_title)
        cap(schedCard, R.string.s_schedule)
        val schedEt = EditText(this)
        schedEt.setText(store.scheduleText)
        schedEt.typeface = Typeface.MONOSPACE
        schedEt.textSize = 12f
        schedEt.gravity = Gravity.TOP
        schedEt.minLines = 8
        schedEt.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        schedCard.addView(schedEt)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        ) {
            val exact = Button(this)
            exact.setText(R.string.s_exact)
            exact.setOnClickListener {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")),
                )
            }
            root.addView(exact)
        }

        val save = Button(this)
        save.setText(R.string.s_save)
        save.setOnClickListener {
            val bellsText = "# Mon\n${monSec.text()}\n# Tue-Fri\n${tfSec.text()}\n# Sat\n${satSec.text()}\n"
            try {
                Parse.schedule(schedEt.text.toString())
                Parse.bellsMap(bellsText)
            } catch (e: IllegalArgumentException) {
                Toast.makeText(this, e.message, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            store.scheduleText = schedEt.text.toString()
            store.bellsText = bellsText
            store.saveCfg(
                if (hasWidget) widgetId else 0,
                WidgetCfg(
                    theme = themeSp.selectedItemPosition,
                    alpha = alphaSb.progress + 10,
                    scale = scaleSb.progress + 80,
                    accent = accentSp.selectedItemPosition,
                    teacher = teacherSw.isChecked,
                    times = timesSw.isChecked,
                    upcoming = upSb.progress,
                    dynamic = dynamicSw.isChecked,
                    header = headerSw.isChecked,
                    countdown = cdSw.isChecked,
                ),
            )
            ScheduleWidget.updateAll(this)
            if (hasWidget) {
                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            }
            finish()
        }
        root.addView(save)

        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.addView(root)
        setContentView(scroll)
    }
}
