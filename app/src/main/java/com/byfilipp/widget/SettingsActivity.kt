package com.byfilipp.widget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.navigation.NavigationBarView
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/**
 * Material 3 settings screen: big rounded tonal cards, pill buttons, floating bottom navigation.
 * Opened when a widget is added or tapped, and from the launcher. Launched without a widget id it
 * edits the defaults (id 0) used by widgets with no own settings.
 */
class SettingsActivity : AppCompatActivity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun hm(m: Int): String = String.format("%02d:%02d", m / 60, m % 60)

    private fun themeColor(attr: Int, fallback: Int): Int = MaterialColors.getColor(this, attr, fallback)

    private fun primary() = themeColor(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt())

    private fun container() =
        themeColor(com.google.android.material.R.attr.colorSurfaceContainer, 0xFFF3EDF7.toInt())

    private fun variant() =
        themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())

    private fun secondaryContainer() =
        themeColor(com.google.android.material.R.attr.colorSecondaryContainer, 0xFFE8DEF8.toInt())

    private fun onSecondaryContainer() =
        themeColor(com.google.android.material.R.attr.colorOnSecondaryContainer, 0xFF1D192B.toInt())

    /** Big rounded tonal card with an icon + title, added to [parent]; returns the content column. */
    private fun card(parent: LinearLayout, titleRes: Int, iconRes: Int): LinearLayout {
        val mc = MaterialCardView(this)
        mc.radius = px(28).toFloat()
        mc.cardElevation = 0f
        mc.strokeWidth = 0
        mc.setCardBackgroundColor(container())
        val lp = LinearLayout.LayoutParams(MATCH, WRAP)
        lp.topMargin = px(12)
        mc.layoutParams = lp

        val inner = LinearLayout(this)
        inner.orientation = LinearLayout.VERTICAL
        inner.setPadding(px(20), px(18), px(20), px(20))
        mc.addView(inner, ViewGroup.LayoutParams(MATCH, WRAP))

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(0, 0, 0, px(8))
        val ic = ImageView(this)
        ic.setImageResource(iconRes)
        ic.setColorFilter(primary())
        head.addView(ic, LinearLayout.LayoutParams(px(24), px(24)))
        val t = TextView(this)
        t.setText(titleRes)
        t.textSize = 18f
        t.typeface = Typeface.DEFAULT_BOLD
        t.setTextColor(primary())
        t.setPadding(px(12), 0, 0, 0)
        head.addView(t)
        inner.addView(head)

        parent.addView(mc)
        return inner
    }

    private fun caption(parent: LinearLayout, textRes: Int) {
        val t = TextView(this)
        t.setText(textRes)
        t.textSize = 14f
        t.setTextColor(variant())
        t.setPadding(0, px(12), 0, px(2))
        parent.addView(t)
    }

    private fun body(parent: LinearLayout, textRes: Int) {
        val t = TextView(this)
        t.setText(textRes)
        t.textSize = 15f
        t.setPadding(0, px(6), 0, px(6))
        parent.addView(t)
    }

    private class Choice(val group: MaterialButtonToggleGroup, val ids: List<Int>) {
        val selected: Int get() = ids.indexOf(group.checkedButtonId).coerceAtLeast(0)
    }

    /** Segmented single-choice row (like the "2 / 4 / 6" selector). */
    private fun choice(parent: LinearLayout, labels: List<String>, selected: Int, colors: List<Int>? = null): Choice {
        val g = MaterialButtonToggleGroup(this)
        g.isSingleSelection = true
        g.isSelectionRequired = true
        val ids = ArrayList<Int>()
        for ((i, l) in labels.withIndex()) {
            val b = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
            b.id = View.generateViewId()
            b.text = l
            if (colors != null) b.setTextColor(colors[i])
            g.addView(b, LinearLayout.LayoutParams(0, WRAP, 1f))
            ids.add(b.id)
        }
        g.check(ids[selected.coerceIn(0, ids.size - 1)])
        val lp = LinearLayout.LayoutParams(MATCH, WRAP)
        lp.topMargin = px(6)
        parent.addView(g, lp)
        return Choice(g, ids)
    }

    private fun switchRow(parent: LinearLayout, titleRes: Int, checked: Boolean): MaterialSwitch {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, px(6), 0, px(6))
        val t = TextView(this)
        t.setText(titleRes)
        t.textSize = 16f
        row.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        val sw = MaterialSwitch(this)
        sw.isChecked = checked
        row.addView(sw)
        parent.addView(row)
        return sw
    }

    private fun slider(parent: LinearLayout, titleRes: Int, from: Int, to: Int, v: Int, suffix: String): Slider {
        val tv = TextView(this)
        tv.textSize = 15f
        tv.setPadding(0, px(12), 0, 0)
        val s = Slider(this)
        s.valueFrom = from.toFloat()
        s.valueTo = to.toFloat()
        s.stepSize = 1f
        s.value = v.coerceIn(from, to).toFloat()
        fun upd() { tv.text = "${getString(titleRes)}: ${s.value.toInt()}$suffix" }
        upd()
        s.addOnChangeListener { _, _, _ -> upd() }
        parent.addView(tv)
        parent.addView(s, LinearLayout.LayoutParams(MATCH, WRAP))
        return s
    }

    /** Pill button: filled (primary) or tonal. */
    private fun pill(textRes: Int, filled: Boolean): MaterialButton {
        val b = MaterialButton(this)
        b.setText(textRes)
        b.cornerRadius = px(28)
        if (!filled) {
            b.backgroundTintList = ColorStateList.valueOf(secondaryContainer())
            b.setTextColor(onSecondaryContainer())
        }
        return b
    }

    private fun timeField(value: String): TextInputLayout {
        val til = TextInputLayout(this)
        til.hint = getString(R.string.s_bells_hint)
        val r = px(16).toFloat()
        til.setBoxCornerRadii(r, r, r, r)
        val et = TextInputEditText(til.context)
        et.setText(value)
        et.inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
        et.textSize = 15f
        til.addView(et)
        return til
    }

    private fun fieldText(til: TextInputLayout): String = til.editText?.text?.toString().orEmpty().trim()

    private fun page(): Pair<ScrollView, LinearLayout> {
        val sv = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(px(16), px(4), px(16), px(16))
        sv.addView(col, ViewGroup.LayoutParams(MATCH, WRAP))
        return sv to col
    }

    /** Editable list of bell times (start/end) for one group of days. */
    private inner class BellSection(parent: LinearLayout, titleRes: Int, initial: List<Slot>) {
        val rows = mutableListOf<Pair<TextInputLayout, TextInputLayout>>()
        private val box = LinearLayout(this@SettingsActivity)

        init {
            val c = card(parent, titleRes, R.drawable.ic_nav_bell)
            box.orientation = LinearLayout.VERTICAL
            c.addView(box)
            for (s in initial) addRow(hm(s.start), hm(s.end))
            val add = pill(R.string.s_add_lesson, false)
            val lp = LinearLayout.LayoutParams(MATCH, WRAP)
            lp.topMargin = px(8)
            c.addView(add, lp)
            add.setOnClickListener { addNext() }
        }

        private fun renumber() {
            for (i in 0 until box.childCount) {
                ((box.getChildAt(i) as LinearLayout).getChildAt(0) as TextView).text = "${i + 1}"
            }
        }

        fun addRow(start: String, end: String) {
            val row = LinearLayout(this@SettingsActivity)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(0, px(4), 0, px(4))
            val n = TextView(this@SettingsActivity)
            n.text = "${rows.size + 1}"
            n.minWidth = px(26)
            n.textSize = 15f
            val s = timeField(start)
            val e = timeField(end)
            val lpf = LinearLayout.LayoutParams(0, WRAP, 1f)
            lpf.marginEnd = px(6)
            val lpe = LinearLayout.LayoutParams(0, WRAP, 1f)
            val del = MaterialButton(this@SettingsActivity)
            del.text = "✕"
            del.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            del.setTextColor(primary())
            del.setOnClickListener {
                rows.removeAll { it.first === s }
                box.removeView(row)
                renumber()
            }
            row.addView(n)
            row.addView(s, lpf)
            row.addView(e, lpe)
            row.addView(del)
            box.addView(row)
            rows.add(s to e)
        }

        /** New row: starts 15 minutes after the last one ends, lasts 40 minutes. */
        private fun addNext() {
            val last = rows.lastOrNull()?.second?.let { fieldText(it) }.orEmpty()
            val lm = last.split(":").mapNotNull { it.trim().toIntOrNull() }
            val start = if (lm.size == 2) (lm[0] * 60 + lm[1] + 15) % (24 * 60) else 8 * 60
            addRow(hm(start), hm((start + 40) % (24 * 60)))
            renumber()
        }

        fun text(): String = rows.joinToString("\n") { (s, e) -> "${fieldText(s)}-${fieldText(e)}" }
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

        val title = TextView(this)
        title.setText(R.string.s_app_title)
        title.textSize = 30f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setPadding(px(24), px(28), px(24), px(8))
        root.addView(title)

        val frame = FrameLayout(this)
        root.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // Page 0: widget look and content
        val (p0, c0) = page()
        val look = card(c0, R.string.s_appearance, R.drawable.ic_nav_widget)
        caption(look, R.string.s_theme)
        val themeCh = choice(look, listOf(getString(R.string.theme_dark), getString(R.string.theme_light)), cfg.theme)
        val dynamicSw = switchRow(look, R.string.s_dynamic, cfg.dynamic)
        caption(look, R.string.s_accent)
        val accentCh = choice(look, List(Accents.colors.size) { "●" }, cfg.accent, Accents.colors.toList())
        val alphaSl = slider(look, R.string.s_opacity, 10, 100, cfg.alpha, "%")
        val scaleSl = slider(look, R.string.s_textsize, 80, 140, cfg.scale, "%")

        val content = card(c0, R.string.s_content, R.drawable.ic_nav_calendar)
        caption(content, R.string.s_upcoming)
        val upCh = choice(content, (0..5).map { it.toString() }, cfg.upcoming)
        val teacherSw = switchRow(content, R.string.s_teacher, cfg.teacher)
        val timesSw = switchRow(content, R.string.s_times, cfg.times)
        val headerSw = switchRow(content, R.string.s_show_header, cfg.header)
        val cdSw = switchRow(content, R.string.s_show_cd, cfg.countdown)

        // Page 1: bell times (Mon, Tue-Fri, Sat)
        val (p1, c1) = page()
        val bellMap = Parse.bellsMap(store.bellsText)
        val monSec = BellSection(c1, R.string.s_bells_mon, bellMap[1].orEmpty())
        val tfSec = BellSection(c1, R.string.s_bells_tf, bellMap[2].orEmpty())
        val satSec = BellSection(c1, R.string.s_bells_sat, bellMap[6].orEmpty())

        // Page 2: schedule text
        val (p2, c2) = page()
        val sched = card(c2, R.string.s_schedule_title, R.drawable.ic_nav_calendar)
        caption(sched, R.string.s_schedule)
        val schedTil = TextInputLayout(this)
        val rr = px(20).toFloat()
        schedTil.setBoxCornerRadii(rr, rr, rr, rr)
        val schedEt = TextInputEditText(schedTil.context)
        schedEt.setText(store.scheduleText)
        schedEt.typeface = Typeface.MONOSPACE
        schedEt.textSize = 12f
        schedEt.gravity = Gravity.TOP
        schedEt.minLines = 10
        schedEt.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        schedTil.addView(schedEt)
        sched.addView(schedTil, LinearLayout.LayoutParams(MATCH, WRAP))

        // Page 3: info
        val (p3, c3) = page()
        val info = card(c3, R.string.s_nav_info, R.drawable.ic_nav_info)
        body(info, R.string.s_info_howto)
        body(info, R.string.s_info_battery)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        ) {
            val exact = pill(R.string.s_exact, false)
            exact.setOnClickListener {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")),
                )
            }
            val lp = LinearLayout.LayoutParams(MATCH, WRAP)
            lp.topMargin = px(8)
            info.addView(exact, lp)
        }

        val pages = listOf(p0, p1, p2, p3)
        for ((i, p) in pages.withIndex()) {
            p.visibility = if (i == 0) View.VISIBLE else View.GONE
            frame.addView(p, FrameLayout.LayoutParams(MATCH, MATCH))
        }

        // Bottom: save button + floating navigation
        val bottom = LinearLayout(this)
        bottom.orientation = LinearLayout.VERTICAL
        bottom.setPadding(px(16), px(4), px(16), px(16))

        val save = pill(R.string.s_save, true)
        bottom.addView(save, LinearLayout.LayoutParams(MATCH, px(56)))

        val navCard = MaterialCardView(this)
        navCard.radius = px(32).toFloat()
        navCard.cardElevation = px(6).toFloat()
        navCard.setCardBackgroundColor(container())
        val nav = BottomNavigationView(this)
        nav.setBackgroundColor(Color.TRANSPARENT)
        nav.labelVisibilityMode = NavigationBarView.LABEL_VISIBILITY_LABELED
        nav.menu.add(Menu.NONE, 1, Menu.NONE, R.string.s_widget).setIcon(R.drawable.ic_nav_widget)
        nav.menu.add(Menu.NONE, 2, Menu.NONE, R.string.s_nav_bells).setIcon(R.drawable.ic_nav_bell)
        nav.menu.add(Menu.NONE, 3, Menu.NONE, R.string.s_schedule_title).setIcon(R.drawable.ic_nav_calendar)
        nav.menu.add(Menu.NONE, 4, Menu.NONE, R.string.s_nav_info).setIcon(R.drawable.ic_nav_info)
        nav.setOnItemSelectedListener { item ->
            for ((i, p) in pages.withIndex()) {
                p.visibility = if (i == item.itemId - 1) View.VISIBLE else View.GONE
            }
            true
        }
        navCard.addView(nav, ViewGroup.LayoutParams(MATCH, WRAP))
        val navLp = LinearLayout.LayoutParams(MATCH, WRAP)
        navLp.topMargin = px(10)
        bottom.addView(navCard, navLp)
        root.addView(bottom)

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
                    theme = themeCh.selected,
                    alpha = alphaSl.value.toInt(),
                    scale = scaleSl.value.toInt(),
                    accent = accentCh.selected,
                    teacher = teacherSw.isChecked,
                    times = timesSw.isChecked,
                    upcoming = upCh.selected,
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

        setContentView(root)
    }
}
