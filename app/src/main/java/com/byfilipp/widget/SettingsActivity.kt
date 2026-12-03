package com.byfilipp.widget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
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
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.navigation.NavigationBarView
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/**
 * Material 3 settings screen: edge-to-edge, soft drop shapes, tonal cards, pill buttons and a
 * floating bottom navigation. Schedule is edited as a table: rows are lesson numbers, columns are days.
 * Launched without a widget id it edits the defaults (id 0).
 */
class SettingsActivity : AppCompatActivity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private lateinit var store: Store
    private lateinit var styleHolder: LinearLayout
    private var selectedStyle = Styles.MATERIAL
    private val styleIds = HashMap<Int, String>()

    // Schedule table: one row per lesson number, six day columns (Mon..Sat).
    private val tableRows = mutableListOf<LinearLayout>()
    private val tableCells = mutableListOf<Array<TextInputEditText>>()
    private lateinit var tableBox: LinearLayout

    private val dayKeys = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    private val dayTitles = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб")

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
    private fun primaryContainer() =
        themeColor(com.google.android.material.R.attr.colorPrimaryContainer, 0xFFEADDFF.toInt())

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

    private fun hint(parent: LinearLayout, text: String) {
        val t = TextView(this)
        t.text = text
        t.textSize = 13f
        t.setTextColor(variant())
        t.setPadding(0, px(4), 0, px(4))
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
    private fun choice(parent: LinearLayout, labels: List<String>, selected: Int): Choice {
        val g = MaterialButtonToggleGroup(this)
        g.isSingleSelection = true
        g.isSelectionRequired = true
        val ids = ArrayList<Int>()
        for (l in labels) {
            val b = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
            b.id = View.generateViewId()
            b.text = l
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

    private fun textField(hintText: String, value: String, multiline: Boolean = false): TextInputLayout {
        val til = TextInputLayout(this)
        til.hint = hintText
        val r = px(16).toFloat()
        til.setBoxCornerRadii(r, r, r, r)
        val et = TextInputEditText(til.context)
        et.setText(value)
        if (multiline) {
            et.minLines = 6
            et.gravity = Gravity.TOP
            et.inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        } else {
            et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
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

    /** Rebuilds the row of style chips (built-in + custom), keeping [selectedStyle] checked. */
    private fun rebuildStyles() {
        styleHolder.removeAllViews()
        styleIds.clear()
        val all = Styles.all(store.customStyles())
        if (all.none { it.id == selectedStyle }) selectedStyle = Styles.MATERIAL
        val g = MaterialButtonToggleGroup(this)
        g.isSingleSelection = true
        g.isSelectionRequired = true
        for (s in all) {
            val b = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
            b.id = View.generateViewId()
            b.text = s.name
            s.light?.let { b.setTextColor(it.accent) }
            g.addView(b, LinearLayout.LayoutParams(WRAP, WRAP))
            styleIds[b.id] = s.id
        }
        val cur = styleIds.entries.first { it.value == selectedStyle }.key
        g.check(cur)
        g.addOnButtonCheckedListener { _, id, checked ->
            if (checked) selectedStyle = styleIds[id] ?: Styles.MATERIAL
        }
        styleHolder.addView(g)
    }

    private fun showStyleDialog() {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(px(24), px(8), px(24), 0)
        val name = textField(getString(R.string.s_style_name), "")
        val bg = textField(getString(R.string.s_style_bg), "#FAF9F5")
        val fg = textField(getString(R.string.s_style_text), "#141413")
        val fg2 = textField(getString(R.string.s_style_text2), "#5E5D59")
        val ac = textField(getString(R.string.s_style_accent), "#D97757")
        for (f in listOf(name, bg, fg, fg2, ac)) {
            val lp = LinearLayout.LayoutParams(MATCH, WRAP)
            lp.topMargin = px(8)
            col.addView(f, lp)
        }
        caption(col, R.string.s_style_radius)
        val radius = choice(
            col,
            listOf(getString(R.string.s_radius_s), getString(R.string.s_radius_m), getString(R.string.s_radius_l)),
            2,
        )
        val sv = ScrollView(this)
        sv.addView(col)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.s_style_new)
            .setView(sv)
            .setPositiveButton(R.string.s_apply) { _, _ ->
                val cb = Styles.parseColor(fieldText(bg))
                val cf = Styles.parseColor(fieldText(fg))
                val cf2 = Styles.parseColor(fieldText(fg2))
                val ca = Styles.parseColor(fieldText(ac))
                if (cb == null || cf == null || cf2 == null || ca == null) {
                    Toast.makeText(this, R.string.s_style_bad, Toast.LENGTH_LONG).show()
                } else {
                    val title = fieldText(name).ifEmpty { "Custom" }
                    val st = WidgetStyle(
                        "c${System.currentTimeMillis()}", title, Palette(cb, cf, cf2, ca), null,
                        radius.selected, custom = true,
                    )
                    store.saveCustomStyles(store.customStyles() + st)
                    selectedStyle = st.id
                    rebuildStyles()
                }
            }
            .setNegativeButton(R.string.s_cancel, null)
            .show()
    }

    private fun deleteSelectedStyle() {
        val list = store.customStyles()
        if (list.none { it.id == selectedStyle }) {
            Toast.makeText(this, R.string.s_style_builtin, Toast.LENGTH_SHORT).show()
            return
        }
        store.saveCustomStyles(list.filter { it.id != selectedStyle })
        selectedStyle = Styles.MATERIAL
        rebuildStyles()
    }

    // ---------- Schedule table ----------

    /** Adds one lesson row with six day cells, filled from [texts] (one per day column). */
    private fun addTableRow(texts: List<String>) {
        val n = tableRows.size + 1
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, px(3), 0, px(3))
        val num = TextView(this)
        num.text = "$n"
        num.textSize = 14f
        num.typeface = Typeface.DEFAULT_BOLD
        num.setTextColor(primary())
        num.gravity = Gravity.CENTER
        row.addView(num, LinearLayout.LayoutParams(px(28), WRAP))
        val cells = Array(6) { d ->
            val til = TextInputLayout(this)
            val r = px(10).toFloat()
            til.setBoxCornerRadii(r, r, r, r)
            val et = TextInputEditText(til.context)
            et.setText(texts.getOrElse(d) { "" })
            et.hint = "Предмет | Учитель"
            et.textSize = 13f
            et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            til.addView(et)
            row.addView(til, LinearLayout.LayoutParams(px(150), WRAP))
            et
        }
        tableBox.addView(row)
        tableRows.add(row)
        tableCells.add(cells)
    }

    private fun clearTable() {
        tableBox.removeAllViews()
        tableRows.clear()
        tableCells.clear()
    }

    /** Fills the table from schedule text: row i = i-th lesson of every day. */
    private fun loadTable(text: String) {
        clearTable()
        val sched = Parse.schedule(text)
        val count = (0..5).maxOf { sched[it + 1]?.size ?: 0 }
        for (i in 0 until count) {
            val texts = (0..5).map { d ->
                val l = sched[d + 1]?.getOrNull(i)
                when {
                    l == null -> ""
                    l.teacher.isEmpty() -> l.subject
                    else -> "${l.subject} | ${l.teacher}"
                }
            }
            addTableRow(texts)
        }
    }

    /** Table to schedule text. Empty cells become "—" so lesson numbers stay aligned with bell times. */
    private fun tableToText(): String {
        val sb = StringBuilder()
        for (d in 0..5) {
            sb.append("# ").append(dayKeys[d]).append('\n')
            for (cells in tableCells) {
                val t = cells[d].text?.toString().orEmpty().trim()
                sb.append(if (t.isEmpty()) "—" else t).append('\n')
            }
        }
        return sb.toString()
    }

    private fun showImportDialog() {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(px(24), px(8), px(24), 0)
        val hintView = TextView(this)
        hintView.setText(R.string.s_import_hint)
        hintView.textSize = 14f
        hintView.setTextColor(variant())
        col.addView(hintView)

        var pasted = ""
        val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
        if (clip != null && clip.itemCount > 0) {
            pasted = clip.getItemAt(0).coerceToText(this)?.toString().orEmpty()
        }
        val til = textField("", if (pasted.contains("понедельник", ignoreCase = true)) pasted else "", true)
        val lp = LinearLayout.LayoutParams(MATCH, WRAP)
        lp.topMargin = px(10)
        col.addView(til, lp)
        val sv = ScrollView(this)
        sv.addView(col)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.s_import_title)
            .setView(sv)
            .setPositiveButton(R.string.s_apply) { _, _ ->
                try {
                    val out = Importer.fromDiary(til.editText?.text?.toString().orEmpty())
                    loadTable(out)
                    val n = out.lines().count { it.contains(" | ") }
                    Toast.makeText(this, getString(R.string.s_import_ok, n), Toast.LENGTH_LONG).show()
                } catch (e: IllegalArgumentException) {
                    Toast.makeText(this, e.message, Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(R.string.s_cancel, null)
            .show()
    }

    /**
     * Numbered bell rows for one group of days. Each row: "Урок N", start, end, delete.
     * Row validity is checked on save; the wrong row gets an error message under it.
     */
    private inner class BellSection(parent: LinearLayout, titleRes: Int, initial: List<Slot>) {
        val rows = mutableListOf<Pair<TextInputLayout, TextInputLayout>>()
        private val box = LinearLayout(this@SettingsActivity)
        private val labels = mutableListOf<TextView>()

        init {
            val c = card(parent, titleRes, R.drawable.ic_nav_bell)
            hint(c, "Формат ЧЧ:ММ, например 08:30. Конец урока должен быть позже начала.")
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
            labels.forEachIndexed { i, t -> t.text = "Урок ${i + 1}" }
        }

        fun addRow(start: String, end: String) {
            val col = LinearLayout(this@SettingsActivity)
            col.orientation = LinearLayout.VERTICAL
            col.setPadding(0, px(4), 0, px(6))

            val top = LinearLayout(this@SettingsActivity)
            top.orientation = LinearLayout.HORIZONTAL
            top.gravity = Gravity.CENTER_VERTICAL
            val label = TextView(this@SettingsActivity)
            label.textSize = 14f
            label.typeface = Typeface.DEFAULT_BOLD
            label.setTextColor(primary())
            labels.add(label)
            val del = MaterialButton(this@SettingsActivity)
            del.text = "✕"
            del.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            del.setTextColor(primary())
            top.addView(label, LinearLayout.LayoutParams(0, WRAP, 1f))
            top.addView(del)
            col.addView(top)

            val times = LinearLayout(this@SettingsActivity)
            times.orientation = LinearLayout.HORIZONTAL
            val s = textField(getString(R.string.s_bells_start), start)
            val e = textField(getString(R.string.s_bells_end), end)
            val lpf = LinearLayout.LayoutParams(0, WRAP, 1f)
            lpf.marginEnd = px(6)
            times.addView(s, lpf)
            times.addView(e, LinearLayout.LayoutParams(0, WRAP, 1f))
            col.addView(times)

            del.setOnClickListener {
                rows.removeAll { it.first === s }
                labels.remove(label)
                box.removeView(col)
                renumber()
            }
            box.addView(col)
            rows.add(s to e)
            renumber()
        }

        private fun addNext() {
            val last = rows.lastOrNull()?.second?.let { fieldText(it) }.orEmpty()
            val lm = last.split(":").mapNotNull { it.trim().toIntOrNull() }
            val start = if (lm.size == 2) (lm[0] * 60 + lm[1] + 15) % (24 * 60) else 8 * 60
            addRow(hm(start), hm((start + 40) % (24 * 60)))
        }

        /** Returns the bells as "HH:MM-HH:MM" lines, or an error naming the wrong lesson. */
        fun collect(dayName: String): Pair<String?, String> {
            val out = StringBuilder()
            var prevEnd = -1
            for ((i, pair) in rows.withIndex()) {
                val sRaw = fieldText(pair.first)
                val eRaw = fieldText(pair.second)
                val s = parseHm(sRaw)
                val e = parseHm(eRaw)
                pair.first.error = null
                pair.second.error = null
                if (s == null) {
                    pair.first.error = "ЧЧ:ММ"
                    return null to "$dayName, урок ${i + 1}: неверное начало «$sRaw»"
                }
                if (e == null) {
                    pair.second.error = "ЧЧ:ММ"
                    return null to "$dayName, урок ${i + 1}: неверный конец «$eRaw»"
                }
                if (e <= s) {
                    pair.second.error = "позже начала"
                    return null to "$dayName, урок ${i + 1}: конец раньше или равен началу"
                }
                if (prevEnd > s) {
                    pair.first.error = "пересекается"
                    return null to "$dayName, урок ${i + 1}: начинается до конца предыдущего"
                }
                prevEnd = e
                out.append(sRaw).append('-').append(eRaw).append('\n')
            }
            return out.toString() to ""
        }

        private fun parseHm(t: String): Int? {
            val m = Regex("""(\d{1,2}):(\d{2})""").matchEntire(t) ?: return null
            val h = m.groupValues[1].toInt()
            val mi = m.groupValues[2].toInt()
            if (h > 23 || mi > 59) return null
            return h * 60 + mi
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Edge-to-edge: no colored strip at the top, the drop shapes reach under the status bar.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !night

        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        val hasWidget = widgetId != AppWidgetManager.INVALID_APPWIDGET_ID
        if (hasWidget) {
            setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        }

        store = Store(this)
        val cfg = store.loadCfg(if (hasWidget) widgetId else 0)
        selectedStyle = cfg.style

        val outer = FrameLayout(this)
        val blobs = BlobView(this)
        blobs.color = ColorUtils.setAlphaComponent(primaryContainer(), 150)
        outer.addView(blobs, FrameLayout.LayoutParams(MATCH, MATCH))

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        outer.addView(root, FrameLayout.LayoutParams(MATCH, MATCH))
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, b.top, 0, b.bottom)
            insets
        }

        val title = TextView(this)
        title.setText(R.string.s_app_title)
        title.textSize = 30f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setPadding(px(24), px(20), px(24), px(8))
        root.addView(title)

        val frame = FrameLayout(this)
        root.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // Page 0: style, look and content
        val (p0, c0) = page()
        val styleCard = card(c0, R.string.s_style, R.drawable.ic_nav_palette)
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        styleHolder = LinearLayout(this)
        hs.addView(styleHolder)
        styleCard.addView(hs, LinearLayout.LayoutParams(MATCH, WRAP))
        rebuildStyles()
        val styleButtons = LinearLayout(this)
        styleButtons.orientation = LinearLayout.HORIZONTAL
        val newStyle = pill(R.string.s_style_new, false)
        val delStyle = pill(R.string.s_style_del, false)
        newStyle.setOnClickListener { showStyleDialog() }
        delStyle.setOnClickListener { deleteSelectedStyle() }
        val lb = LinearLayout.LayoutParams(0, WRAP, 1f)
        lb.marginEnd = px(6)
        styleButtons.addView(newStyle, lb)
        styleButtons.addView(delStyle, LinearLayout.LayoutParams(0, WRAP, 1f))
        val lsb = LinearLayout.LayoutParams(MATCH, WRAP)
        lsb.topMargin = px(10)
        styleCard.addView(styleButtons, lsb)

        val look = card(c0, R.string.s_appearance, R.drawable.ic_nav_widget)
        caption(look, R.string.s_theme)
        val themeCh = choice(look, listOf(getString(R.string.theme_dark), getString(R.string.theme_light)), cfg.theme)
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

        // Page 2: schedule as a table (rows = lesson numbers, columns = days)
        val (p2, c2) = page()
        val sched = card(c2, R.string.s_schedule_title, R.drawable.ic_nav_calendar)
        hint(sched, "Строки — номера уроков, колонки — дни недели. Пустая ячейка — «—».")

        val headRow = LinearLayout(this)
        headRow.orientation = LinearLayout.HORIZONTAL
        headRow.setPadding(0, px(6), 0, px(2))
        val blank = TextView(this)
        headRow.addView(blank, LinearLayout.LayoutParams(px(28), WRAP))
        for (t in dayTitles) {
            val h = TextView(this)
            h.text = t
            h.textSize = 14f
            h.typeface = Typeface.DEFAULT_BOLD
            h.setTextColor(variant())
            h.gravity = Gravity.CENTER
            headRow.addView(h, LinearLayout.LayoutParams(px(150), WRAP))
        }
        val tableScroll = HorizontalScrollView(this)
        tableScroll.isHorizontalScrollBarEnabled = true
        val tableCol = LinearLayout(this)
        tableCol.orientation = LinearLayout.VERTICAL
        tableCol.addView(headRow)
        tableBox = LinearLayout(this)
        tableBox.orientation = LinearLayout.VERTICAL
        tableCol.addView(tableBox)
        tableScroll.addView(tableCol)
        sched.addView(tableScroll, LinearLayout.LayoutParams(MATCH, WRAP))
        loadTable(store.scheduleText)

        val tableBtns = LinearLayout(this)
        tableBtns.orientation = LinearLayout.HORIZONTAL
        val addRowBtn = pill(R.string.s_add_row, false)
        val delRowBtn = pill(R.string.s_del_row, false)
        addRowBtn.setOnClickListener { addTableRow(List(6) { "" }) }
        delRowBtn.setOnClickListener {
            if (tableRows.isNotEmpty()) {
                tableBox.removeView(tableRows.removeAt(tableRows.size - 1))
                tableCells.removeAt(tableCells.size - 1)
            }
        }
        val lbt = LinearLayout.LayoutParams(0, WRAP, 1f)
        lbt.marginEnd = px(6)
        tableBtns.addView(addRowBtn, lbt)
        tableBtns.addView(delRowBtn, LinearLayout.LayoutParams(0, WRAP, 1f))
        val ltb = LinearLayout.LayoutParams(MATCH, WRAP)
        ltb.topMargin = px(10)
        sched.addView(tableBtns, ltb)

        val importBtn = pill(R.string.s_import, false)
        importBtn.setOnClickListener { showImportDialog() }
        val lpi = LinearLayout.LayoutParams(MATCH, WRAP)
        lpi.topMargin = px(8)
        sched.addView(importBtn, lpi)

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

        // Palette tab on the right edge: jumps to the style card.
        val tab = MaterialCardView(this)
        tab.radius = px(20).toFloat()
        tab.cardElevation = px(2).toFloat()
        tab.setCardBackgroundColor(primaryContainer())
        val tabIcon = ImageView(this)
        tabIcon.setImageResource(R.drawable.ic_nav_palette)
        tabIcon.setColorFilter(primary())
        tabIcon.setPadding(px(10), px(10), px(10), px(10))
        tab.addView(tabIcon, FrameLayout.LayoutParams(px(44), px(56)))
        tab.setOnClickListener {
            nav.selectedItemId = 1
            p0.smoothScrollTo(0, 0)
        }
        val tabLp = FrameLayout.LayoutParams(px(44), px(56), Gravity.END or Gravity.CENTER_VERTICAL)
        outer.addView(tab, tabLp)

        save.setOnClickListener {
            // Validate every section; on the first error jump to the page and show the message.
            val (mon, e1) = monSec.collect("Понедельник")
            val (tf, e2) = tfSec.collect("Вторник–пятница")
            val (sat, e3) = satSec.collect("Суббота")
            val err = listOf(e1, e2, e3).firstOrNull { it.isNotEmpty() }
            if (err != null) {
                nav.selectedItemId = 2
                Toast.makeText(this, err, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val bellsText = "# Mon\n${mon.orEmpty()}# Tue-Fri\n${tf.orEmpty()}# Sat\n${sat.orEmpty()}"
            val schedText = tableToText()
            try {
                Parse.schedule(schedText)
                Parse.bellsMap(bellsText)
            } catch (e: IllegalArgumentException) {
                nav.selectedItemId = 3
                Toast.makeText(this, e.message, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            store.scheduleText = schedText
            store.bellsText = bellsText
            store.saveCfg(
                if (hasWidget) widgetId else 0,
                WidgetCfg(
                    theme = themeCh.selected,
                    alpha = alphaSl.value.toInt(),
                    scale = scaleSl.value.toInt(),
                    style = selectedStyle,
                    teacher = teacherSw.isChecked,
                    times = timesSw.isChecked,
                    upcoming = upCh.selected,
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

        setContentView(outer)
    }
}
