package com.byfilipp.widget

import android.app.Activity
import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Typeface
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
 * Widget configuration screen. Opened when a widget is added or tapped, and from the launcher.
 * Launched without a widget id it edits the defaults (id 0) used by widgets with no own settings.
 */
class SettingsActivity : Activity() {

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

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

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(16), px(16), px(24))
        }

        fun head(t: Int) = TextView(this).apply {
            setText(t); textSize = 18f; typeface = Typeface.DEFAULT_BOLD
            setPadding(0, px(16), 0, px(4))
        }

        fun cap(t: Int) = TextView(this).apply {
            setText(t); textSize = 14f; setPadding(0, px(10), 0, px(2))
        }

        fun seek(titleRes: Int, min: Int, max: Int, v: Int, suffix: String): SeekBar {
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
            col.addView(tv)
            col.addView(sb)
            return sb
        }

        col.addView(head(R.string.s_widget))

        col.addView(cap(R.string.s_theme))
        val themeSp = Spinner(this)
        themeSp.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            listOf(getString(R.string.theme_dark), getString(R.string.theme_light)),
        )
        themeSp.setSelection(cfg.theme)
        col.addView(themeSp)

        col.addView(cap(R.string.s_accent))
        val accentSp = Spinner(this)
        accentSp.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            resources.getStringArray(R.array.accent_names).toList(),
        )
        accentSp.setSelection(cfg.accent)
        col.addView(accentSp)

        val alphaSb = seek(R.string.s_opacity, 10, 100, cfg.alpha, "%")
        val scaleSb = seek(R.string.s_textsize, 80, 140, cfg.scale, "%")
        val upSb = seek(R.string.s_upcoming, 0, 5, cfg.upcoming, "")

        val teacherSw = Switch(this).apply { setText(R.string.s_teacher); isChecked = cfg.teacher }
        val timesSw = Switch(this).apply { setText(R.string.s_times); isChecked = cfg.times }
        col.addView(teacherSw)
        col.addView(timesSw)

        col.addView(head(R.string.s_data))

        // Bell times: one row per lesson (start and end), starts with the stored list, "+" adds a row.
        col.addView(cap(R.string.s_bells))
        val bellBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(bellBox)
        val rows = mutableListOf<Pair<EditText, EditText>>()

        fun renumber() {
            for (i in 0 until bellBox.childCount) {
                ((bellBox.getChildAt(i) as LinearLayout).getChildAt(0) as TextView).text = "${i + 1}"
            }
        }

        fun addRow(start: String, end: String) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, px(4), 0, px(4))
            }
            val n = TextView(this).apply {
                text = "${rows.size + 1}"
                minWidth = px(28)
                textSize = 14f
            }
            fun time(v: String) = EditText(this).apply {
                setText(v)
                hint = getString(R.string.s_bells_hint)
                inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
                textSize = 14f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val s = time(start)
            val e = time(end)
            val dash = TextView(this).apply { text = "–"; setPadding(px(4), 0, px(4), 0) }
            val del = Button(this).apply {
                setText(R.string.s_del)
                textSize = 12f
                setOnClickListener {
                    rows.removeAll { it.first === s }
                    bellBox.removeView(row)
                    renumber()
                }
            }
            row.addView(n); row.addView(s); row.addView(dash); row.addView(e); row.addView(del)
            bellBox.addView(row)
            rows.add(s to e)
        }

        // Fill from stored bells text ("HH:MM-HH:MM" per line, '#' lines ignored).
        store.bellsText.lines().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains('-') }
            .forEach { line ->
                val p = line.split("-", limit = 2)
                addRow(p[0].trim(), p.getOrElse(1) { "" }.trim())
            }

        val addBtn = Button(this).apply {
            setText(R.string.s_add_lesson)
            setOnClickListener {
                // Next lesson starts 15 min after the last one ends (or 08:30 if none).
                val last = rows.lastOrNull()?.second?.text?.toString().orEmpty()
                val lm = last.split(":").mapNotNull { it.toIntOrNull() }
                val start = if (lm.size == 2) {
                    val t = (lm[0] * 60 + lm[1] + 15) % (24 * 60)
                    String.format("%02d:%02d", t / 60, t % 60)
                } else "08:30"
                val s = start.split(":").map { it.toInt() }
                val end = (s[0] * 60 + s[1] + 45) % (24 * 60)
                addRow(start, String.format("%02d:%02d", end / 60, end % 60))
                renumber()
            }
        }
        col.addView(addBtn)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        ) {
            col.addView(Button(this).apply {
                setText(R.string.s_exact)
                setOnClickListener {
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")),
                    )
                }
            })
        }

        // Schedule text editor (weekly lessons).
        col.addView(cap(R.string.s_schedule))
        val schedEt = EditText(this).apply {
            setText(store.scheduleText)
            typeface = Typeface.MONOSPACE
            textSize = 12f
            gravity = Gravity.TOP
            minLines = 8
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        col.addView(schedEt)

        val save = Button(this)
        save.setText(R.string.s_save)
        save.setOnClickListener {
            val bellsText = rows.joinToString("\n") { (s, e) ->
                "${s.text.toString().trim()}-${e.text.toString().trim()}"
            }
            try {
                Parse.schedule(schedEt.text.toString())
                Parse.bells(bellsText)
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
                ),
            )
            ScheduleWidget.updateAll(this)
            if (hasWidget) {
                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            }
            finish()
        }
        col.addView(save)

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(col)
        })
    }
}
