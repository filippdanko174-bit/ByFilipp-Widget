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
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.TimePicker
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Material 3 settings screen. Five sections in the bottom bar: widget, schedule, tasks, notifications and info.
 * Each section is a menu of sub-sections; tapping one opens its page with a back arrow.
 * Tasks and notification settings are saved automatically; the schedule, the bells and the widget look
 * are saved with the "Сохранить" button. Launched without a widget id it edits the defaults (id 0).
 */
class SettingsActivity : AppCompatActivity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private lateinit var store: Store
    private lateinit var styleHolder: LinearLayout
    private var selectedStyle = Styles.MATERIAL
    private val styleIds = HashMap<Int, String>()

    // The five sections of the bottom bar.
    private lateinit var widgetTab: MainTab
    private lateinit var scheduleTab: MainTab
    private lateinit var tasksTab: MainTab
    private lateinit var notifyTab: MainTab
    private lateinit var infoTab: MainTab

    // Widget look and content: read on save.
    private lateinit var themeCh: Choice
    private lateinit var alphaSl: Slider
    private lateinit var scaleSl: Slider
    private lateinit var upCh: Choice
    private lateinit var teacherSw: MaterialSwitch
    private lateinit var timesSw: MaterialSwitch
    private lateinit var headerSw: MaterialSwitch
    private lateinit var cdSw: MaterialSwitch

    // Bell times: Monday, Tuesday to Friday, Saturday. Read on save.
    private lateinit var monSec: BellSection
    private lateinit var tfSec: BellSection
    private lateinit var satSec: BellSection

    // Schedule editor: per day (Mon..Sat) a list of lesson rows.
    private lateinit var dayBoxes: Array<LinearLayout>
    private val dayRowViews = Array(6) { mutableListOf<LinearLayout>() }
    private val dayFields = Array(6) { mutableListOf<TextInputEditText>() }

    // Lesson notes: one field per subject, saved with the main button.
    private val noteFields = LinkedHashMap<String, TextInputLayout>()

    // After-school tasks: each row is its checkbox, its text field and its deadline label.
    private lateinit var reminderBox: LinearLayout
    private val reminderRows = mutableListOf<Triple<CheckBox, EditText, TextView>>()

    // Notification switches and the lead time.
    private lateinit var notifyLessonSw: MaterialSwitch
    private lateinit var notifyAfterSw: MaterialSwitch
    private lateinit var notifyMorningSw: MaterialSwitch
    private lateinit var notifyLeadSl: Slider
    private lateinit var lockScreenSw: MaterialSwitch

    // End-of-lesson signal (0 = off, 1..9 = lesson number) and the task reminders.
    private lateinit var endLessonSlider: Slider
    private lateinit var notifyStatus: TextView
    private lateinit var taskDaySw: MaterialSwitch
    private lateinit var taskHourSw: MaterialSwitch
    private lateinit var taskDeadlineSw: MaterialSwitch
    private lateinit var taskRepeatSw: MaterialSwitch

    // Automatic saving: changes are written a moment after the last one, and when the screen is left.
    private val handler = Handler(Looper.getMainLooper())
    private val autoSaveRunnable = Runnable { doAutoSave() }

    private val dayKeys = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    private val dayNames = listOf("Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота")

    /** Colours offered in the palette next to every colour field of a custom style. */
    private val swatches = listOf(
        "#FAF9F5", "#FFFFFF", "#141413", "#1C1C1E", "#5E5D59",
        "#D97757", "#B85C40", "#4C8DFF", "#66BB6A", "#FFD54F",
        "#BA68C8", "#EF5350",
    )

    private val uiPrefs by lazy { getSharedPreferences("ui", MODE_PRIVATE) }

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
    private fun onPrimary() = themeColor(com.google.android.material.R.attr.colorOnPrimary, 0xFFFFFFFF.toInt())

    /** Big rounded tonal card with an icon + title text, added to [parent]; returns the content column. */
    private fun cardText(parent: LinearLayout, titleText: String, iconRes: Int): LinearLayout {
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
        t.text = titleText
        t.textSize = 18f
        t.typeface = Typeface.DEFAULT_BOLD
        t.setTextColor(primary())
        t.setPadding(px(12), 0, 0, 0)
        head.addView(t)
        inner.addView(head)

        parent.addView(mc)
        return inner
    }

    private fun card(parent: LinearLayout, titleRes: Int, iconRes: Int): LinearLayout =
        cardText(parent, getString(titleRes), iconRes)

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

    /** A switch row with a plain text title. */
    private fun switchRowText(parent: LinearLayout, title: String, checked: Boolean): MaterialSwitch {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, px(6), 0, px(6))
        val t = TextView(this)
        t.text = title
        t.textSize = 16f
        row.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        val sw = MaterialSwitch(this)
        sw.isChecked = checked
        row.addView(sw)
        parent.addView(row)
        return sw
    }

    private fun switchRow(parent: LinearLayout, titleRes: Int, checked: Boolean): MaterialSwitch =
        switchRowText(parent, getString(titleRes), checked)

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

    /**
     * A row of colour swatches under a colour field: tapping one fills the field with its hex code.
     * The swatch that matches the field's current value is outlined.
     */
    private fun paletteRow(parent: LinearLayout, field: TextInputLayout) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, px(6), 0, 0)
        for (hex in swatches) {
            val dot = View(this)
            val g = GradientDrawable()
            g.shape = GradientDrawable.OVAL
            g.setColor(Color.parseColor(hex))
            val current = fieldText(field).equals(hex, ignoreCase = true)
            g.setStroke(if (current) px(3) else px(1), if (current) primary() else variant())
            dot.background = g
            dot.setOnClickListener {
                field.editText?.setText(hex)
                // Repaint the row so the outline follows the new choice.
                (row.parent as? LinearLayout)?.let { p ->
                    p.removeView(row)
                    paletteRow(p, field)
                }
            }
            val lp = LinearLayout.LayoutParams(px(28), px(28))
            lp.marginEnd = px(6)
            row.addView(dot, lp)
        }
        parent.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        })
    }

    // ---------- Sections and their sub-pages ----------

    /** A bottom-bar section: a menu of sub-sections; tapping one opens its page with a back arrow. */
    private inner class MainTab {
        val root = FrameLayout(this@SettingsActivity)
        private val menu = LinearLayout(this@SettingsActivity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(4), px(16), px(16))
        }
        private val menuScroll = ScrollView(this@SettingsActivity).apply {
            addView(menu, ViewGroup.LayoutParams(MATCH, WRAP))
        }
        private val contentFrame = FrameLayout(this@SettingsActivity)
        private val detailTitle = TextView(this@SettingsActivity).apply {
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(onSecondaryContainer())
        }
        private val backBtn = MaterialButton(this@SettingsActivity).apply {
            text = "←"
            cornerRadius = px(28)
            backgroundTintList = ColorStateList.valueOf(secondaryContainer())
            setTextColor(onSecondaryContainer())
            setOnClickListener { close() }
        }
        private val detailWrap = LinearLayout(this@SettingsActivity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(4), px(16), 0)
            visibility = View.GONE
        }

        init {
            val header = LinearLayout(this@SettingsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, px(8), 0, px(8))
            }
            header.addView(backBtn, LinearLayout.LayoutParams(px(52), px(52)))
            header.addView(detailTitle, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = px(12) })
            detailWrap.addView(header)
            detailWrap.addView(contentFrame, LinearLayout.LayoutParams(MATCH, 0, 1f))
            root.addView(menuScroll, FrameLayout.LayoutParams(MATCH, MATCH))
            root.addView(detailWrap, FrameLayout.LayoutParams(MATCH, MATCH))
        }

        /** Adds a sub-section: its page is built right away, so the save button can read every field. */
        fun section(title: String, subtitle: String, build: (LinearLayout) -> Unit) {
            val sv = ScrollView(this@SettingsActivity)
            val col = LinearLayout(this@SettingsActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(px(4), px(4), px(4), px(16))
            }
            sv.addView(col, ViewGroup.LayoutParams(MATCH, WRAP))
            sv.visibility = View.GONE
            contentFrame.addView(sv, FrameLayout.LayoutParams(MATCH, MATCH))
            build(col)
            menu.addView(menuCard(title, subtitle) { open(title, sv) })
        }

        private fun open(title: String, page: View) {
            detailTitle.text = title
            for (i in 0 until contentFrame.childCount) contentFrame.getChildAt(i).visibility = View.GONE
            page.visibility = View.VISIBLE
            menuScroll.visibility = View.GONE
            detailWrap.visibility = View.VISIBLE
        }

        fun isOpen(): Boolean = detailWrap.visibility == View.VISIBLE

        fun close() {
            detailWrap.visibility = View.GONE
            menuScroll.visibility = View.VISIBLE
        }
    }

    /** A tonal card with a title, a short description and an arrow; tapping it opens the sub-section. */
    private fun menuCard(title: String, subtitle: String, onClick: () -> Unit): MaterialCardView {
        val mc = MaterialCardView(this)
        mc.radius = px(28).toFloat()
        mc.cardElevation = 0f
        mc.strokeWidth = 0
        mc.setCardBackgroundColor(container())
        mc.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(12) }
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(px(20), px(18), px(20), px(18))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val t = TextView(this)
        t.text = title
        t.textSize = 18f
        t.typeface = Typeface.DEFAULT_BOLD
        t.setTextColor(primary())
        val s = TextView(this)
        s.text = subtitle
        s.textSize = 14f
        s.setTextColor(variant())
        col.addView(t)
        col.addView(s)
        row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        val arrow = TextView(this)
        arrow.text = "›"
        arrow.textSize = 28f
        arrow.setTextColor(primary())
        row.addView(arrow)
        mc.addView(row)
        mc.setOnClickListener { onClick() }
        return mc
    }

    // ---------- Automatic saving ----------

    /** Writes a change a moment later; repeated changes in between are written once. */
    private fun scheduleAutoSave() {
        handler.removeCallbacks(autoSaveRunnable)
        handler.postDelayed(autoSaveRunnable, 600)
    }

    /**
     * Saves tasks and notification settings, then updates the widgets, the alarms and the lock screen item.
     * The schedule and the bells are not touched here: they are saved only with "Сохранить".
     */
    private fun doAutoSave() {
        if (!::reminderBox.isInitialized) return
        Reminders.saveTasks(this, currentTasks())
        val ed = uiPrefs.edit()
        if (::notifyLessonSw.isInitialized) ed.putBoolean("notify_lesson", notifyLessonSw.isChecked)
        if (::notifyMorningSw.isInitialized) ed.putBoolean("notify_morning", notifyMorningSw.isChecked)
        if (::notifyAfterSw.isInitialized) ed.putBoolean("notify_after", notifyAfterSw.isChecked)
        if (::notifyLeadSl.isInitialized) ed.putInt("notify_lead", notifyLeadSl.value.toInt())
        if (::lockScreenSw.isInitialized) ed.putBoolean("lock_screen", lockScreenSw.isChecked)
        if (::endLessonSlider.isInitialized) ed.putInt("notify_end_lesson", endLessonSlider.value.toInt())
        if (::taskDaySw.isInitialized) ed.putBoolean("task_day", taskDaySw.isChecked)
        if (::taskHourSw.isInitialized) ed.putBoolean("task_hour", taskHourSw.isChecked)
        if (::taskDeadlineSw.isInitialized) ed.putBoolean("task_deadline", taskDeadlineSw.isChecked)
        if (::taskRepeatSw.isInitialized) ed.putBoolean("task_repeat", taskRepeatSw.isChecked)
        ed.apply()
        ScheduleWidget.updateAll(this)
        LockScreen.update(this)
        if (::notifyStatus.isInitialized) notifyStatus.text = notifyStatusText()
    }

    override fun onPause() {
        // Leaving the screen saves whatever is still waiting.
        handler.removeCallbacks(autoSaveRunnable)
        doAutoSave()
        super.onPause()
    }

    /** The back arrow of the phone closes an open sub-page first, and only then leaves the screen. */
    override fun onBackPressed() {
        val open = listOf(widgetTab, scheduleTab, tasksTab, notifyTab, infoTab).firstOrNull { it.isOpen() }
        if (open != null) open.close() else super.onBackPressed()
    }

    // ---------- App theme (palette tab) ----------

    /** Theme choice: system / light / dark, and the wallpaper-colors switch. */
    private fun showThemeDialog() {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(px(24), px(8), px(24), 0)
        val names = arrayOf("Системная", "Светлая", "Тёмная")
        val current = uiPrefs.getInt("app_theme", 0)
        val group = MaterialButtonToggleGroup(this)
        group.isSingleSelection = true
        group.isSelectionRequired = true
        val ids = IntArray(3)
        for (i in 0..2) {
            val b = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
            b.id = View.generateViewId()
            b.text = names[i]
            ids[i] = b.id
            group.addView(b, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        group.check(ids[current.coerceIn(0, 2)])
        col.addView(group)

        val dyn = switchRow(col, R.string.s_dynamic, uiPrefs.getBoolean("dynamic", true))
        dyn.setPadding(0, px(12), 0, 0)

        MaterialAlertDialogBuilder(this)
            .setTitle("Тема")
            .setView(col)
            .setPositiveButton(R.string.s_apply) { _, _ ->
                val sel = ids.indexOf(group.checkedButtonId).coerceAtLeast(0)
                val dynChanged = dyn.isChecked != uiPrefs.getBoolean("dynamic", true)
                uiPrefs.edit().putInt("app_theme", sel).putBoolean("dynamic", dyn.isChecked).apply()
                applyNightMode(sel)
                // Wallpaper colors are read when the app starts, so a restart is needed for that change.
                if (dynChanged) {
                    Toast.makeText(this, "Цвета применятся после перезапуска приложения", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(R.string.s_cancel, null)
            .show()
    }

    private fun applyNightMode(sel: Int) {
        AppCompatDelegate.setDefaultNightMode(
            when (sel) {
                1 -> AppCompatDelegate.MODE_NIGHT_NO
                2 -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            },
        )
    }

    // ---------- Notifications sub-pages ----------

    /** Notification switches and the lead time: lesson alerts, the morning and after-school lists. */
    private fun buildNotifyCard(page: LinearLayout) {
        val notify = cardText(page, "Уведомления", R.drawable.ic_nav_bell)
        val nPrefs = Notify.prefs(this)
        notifyLessonSw = switchRowText(notify, "Перед уроком", nPrefs.getBoolean("notify_lesson", true))
        notifyMorningSw = switchRowText(notify, "Утром: задачи на день", nPrefs.getBoolean("notify_morning", true))
        notifyAfterSw = switchRowText(notify, "После уроков: список задач", nPrefs.getBoolean("notify_after", true))
        for (sw in listOf(notifyLessonSw, notifyMorningSw, notifyAfterSw)) {
            sw.setOnCheckedChangeListener { _, _ -> scheduleAutoSave() }
        }
        val leadTv = TextView(this)
        leadTv.textSize = 15f
        leadTv.setPadding(0, px(12), 0, 0)
        notifyLeadSl = Slider(this)
        notifyLeadSl.valueFrom = 0f
        notifyLeadSl.valueTo = 30f
        notifyLeadSl.stepSize = 1f
        notifyLeadSl.value = nPrefs.getInt("notify_lead", 5).coerceIn(0, 30).toFloat()
        fun upd() { leadTv.text = "За сколько минут до урока: ${notifyLeadSl.value.toInt()}" }
        upd()
        notifyLeadSl.addOnChangeListener { _, _, _ -> upd() }
        notifyLeadSl.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) { scheduleAutoSave() }
        })
        notify.addView(leadTv)
        notify.addView(notifyLeadSl, LinearLayout.LayoutParams(MATCH, WRAP))
        hint(notify, "Утреннее уведомление приходит за 40 минут до первого урока. " +
            "Уведомления приходят, даже когда приложение закрыто. Точное время нужно разрешить в настройках.")
    }

    /** Lock screen: a permanent item with the current lesson and the next task. */
    private fun buildLockCard(page: LinearLayout) {
        val lock = cardText(page, "Экран блокировки", R.drawable.ic_nav_palette)
        lockScreenSw = switchRowText(lock, "Показывать урок и задачу на экране блокировки", uiPrefs.getBoolean("lock_screen", false))
        lockScreenSw.setOnCheckedChangeListener { _, _ -> scheduleAutoSave() }
        hint(lock, "Постоянное уведомление: что сейчас и что дальше. Обновляется каждую минуту. " +
            "Чтобы оно было видно без разблокировки, разреши показ уведомлений на экране блокировки " +
            "в настройках телефона для приложения.")
    }

    // ---------- Info sub-pages: cards like the reference design ----------

    private fun chip(text: String, filled: Boolean): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 14f
        t.typeface = Typeface.DEFAULT_BOLD
        t.setPadding(px(18), px(10), px(18), px(10))
        t.setTextColor(if (filled) onPrimary() else primary())
        val bg = GradientDrawable()
        bg.cornerRadius = px(24).toFloat()
        bg.setColor(if (filled) primary() else Color.TRANSPARENT)
        if (!filled) bg.setStroke(px(1), primary())
        t.background = bg
        return t
    }

    /** Action tile: icon, bold title, subtitle. Opens [onClick]. */
    private fun tile(title: String, subtitle: String, iconRes: Int, onClick: () -> Unit): LinearLayout {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(px(16), px(16), px(16), px(16))
        val bg = GradientDrawable()
        bg.cornerRadius = px(24).toFloat()
        bg.setColor(themeColor(com.google.android.material.R.attr.colorSurface, 0xFFFFFFFF.toInt()))
        col.background = bg
        val ic = ImageView(this)
        ic.setImageResource(iconRes)
        ic.setColorFilter(primary())
        ic.setPadding(px(10), px(10), px(10), px(10))
        val icBg = GradientDrawable()
        icBg.cornerRadius = px(16).toFloat()
        icBg.setColor(primaryContainer())
        ic.background = icBg
        col.addView(ic, LinearLayout.LayoutParams(px(48), px(48)))
        val t = TextView(this)
        t.text = title
        t.textSize = 16f
        t.typeface = Typeface.DEFAULT_BOLD
        t.setPadding(0, px(14), 0, 0)
        col.addView(t)
        val s = TextView(this)
        s.text = subtitle
        s.textSize = 13f
        s.setTextColor(variant())
        col.addView(s)
        col.setOnClickListener { onClick() }
        return col
    }

    private fun openUrl(url: String) {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    private fun appVersion(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
    } catch (e: Exception) {
        "?"
    }

    private fun showReport() {
        val text = "ByFilipp Widget ${appVersion()}\n" +
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "Устройство: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "ABI: ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}"
        MaterialAlertDialogBuilder(this)
            .setTitle("Отчёт")
            .setMessage(text)
            .setPositiveButton("Скопировать") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("report", text))
                Toast.makeText(this, "Скопировано", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.s_cancel, null)
            .show()
    }

    /** "About": the name, links, and the two action tiles. */
    private fun buildInfoHeader(page: LinearLayout) {
        val head = MaterialCardView(this)
        head.radius = px(32).toFloat()
        head.cardElevation = 0f
        head.strokeWidth = 0
        head.setCardBackgroundColor(primaryContainer())
        head.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(12) }
        val hc = LinearLayout(this)
        hc.orientation = LinearLayout.VERTICAL
        hc.setPadding(px(22), px(20), px(22), px(22))
        head.addView(hc, ViewGroup.LayoutParams(MATCH, WRAP))

        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        chips.addView(chip("ByFilipp", true))
        val sp = View(this)
        chips.addView(sp, LinearLayout.LayoutParams(px(8), 1))
        chips.addView(chip("Schedule", false))
        hc.addView(chips)

        val title = TextView(this)
        title.text = "ByFilipp Widget"
        title.textSize = 30f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setTextColor(onSecondaryContainer())
        title.setPadding(0, px(18), 0, 0)
        hc.addView(title)

        val desc = TextView(this)
        desc.text = "Расписание уроков на экране телефона: текущий урок, обратный отсчёт и звонки. " +
            "Работает без интернета, всё хранится на телефоне."
        desc.textSize = 15f
        desc.setTextColor(onSecondaryContainer())
        desc.setPadding(0, px(10), 0, px(16))
        hc.addView(desc)

        val support = pill(R.string.s_import, true)
        support.text = "Исходный код на GitHub"
        support.setOnClickListener { openUrl("https://github.com/filippdanko174-bit/ByFilipp-Widget") }
        hc.addView(support, LinearLayout.LayoutParams(MATCH, px(52)))
        page.addView(head)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val t1 = tile("Поднять вопрос", "Открыть GitHub issue", R.drawable.ic_nav_info) {
            openUrl("https://github.com/filippdanko174-bit/ByFilipp-Widget/issues/new")
        }
        val t2 = tile("Собрать отчёт", "Android, ABI, устройство", R.drawable.ic_nav_widget) { showReport() }
        val l1 = LinearLayout.LayoutParams(0, WRAP, 1f)
        l1.marginEnd = px(8)
        row.addView(t1, l1)
        row.addView(t2, LinearLayout.LayoutParams(0, WRAP, 1f))
        val actions = cardText(page, "Связь", R.drawable.ic_nav_info)
        actions.addView(row)
    }

    /** Help: how to make notifications and alarms work on the phone. */
    private fun buildHelp(page: LinearLayout) {
        val help = cardText(page, "Помощь", R.drawable.ic_nav_calendar)
        body(help, R.string.s_info_howto)
        body(help, R.string.s_info_battery)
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
            help.addView(exact, lp)
        }
    }

    // ---------- Signals: the end of a chosen lesson, the task reminders, the tests, the status ----------

    /** Whether notifications are allowed, exact alarms are allowed, and when the next signal is due. */
    private fun notifyStatusText(): String {
        val notif = if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            "разрешены"
        } else {
            "ВЫКЛЮЧЕНЫ — включи в настройках телефона"
        }
        val exact = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        ) {
            "разрешены"
        } else {
            "выключены — без них уведомления могут приходить с задержкой"
        }
        val now = System.currentTimeMillis()
        val next = Notify.nextEndLessonAt(this, store.schedule(), store.bells(), now)
        val nextText = when {
            Notify.endLessonNo(this) == 0 -> "сигнал выключен"
            next == null -> "в расписании нет урока с этим номером"
            else -> {
                val fmt = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale("ru"))
                Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault()).format(fmt)
            }
        }
        return "Уведомления: $notif\n" +
            "Точные будильники: $exact\n" +
            "Следующий сигнал в конце урока: $nextText"
    }

    private fun buildNotifyPage(page: LinearLayout) {
        val c = cardText(page, "Конец урока и напоминания", R.drawable.ic_nav_bell)
        hint(c, "Сигнал в конце выбранного урока: приходит уведомление «Урок N закончился».")

        val endLabel = TextView(this)
        endLabel.textSize = 16f
        endLabel.setPadding(0, px(12), 0, 0)
        endLessonSlider = Slider(this)
        endLessonSlider.valueFrom = 0f
        endLessonSlider.valueTo = 9f
        endLessonSlider.stepSize = 1f
        endLessonSlider.value = Notify.endLessonNo(this).toFloat()
        fun updEnd() {
            val v = endLessonSlider.value.toInt()
            endLabel.text = if (v == 0) "Сигнал в конце урока: не присылать" else "Сигнал в конце урока: урок $v"
        }
        updEnd()
        endLessonSlider.addOnChangeListener { _, _, _ -> updEnd() }
        endLessonSlider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) { scheduleAutoSave() }
        })
        c.addView(endLabel)
        c.addView(endLessonSlider, LinearLayout.LayoutParams(MATCH, WRAP))

        // Task reminders: which moments to remind about. Each one is saved as soon as it is changed.
        caption(c, R.string.s_upcoming)
        hint(c, "Напоминания о задачах со сроком. Текст уведомления: что сделать и где отметить.")
        taskDaySw = switchRowText(c, "За сутки до срока", Notify.taskDayOn(this))
        taskHourSw = switchRowText(c, "За час до срока", Notify.taskHourOn(this))
        taskDeadlineSw = switchRowText(c, "В момент срока", Notify.taskDeadlineOn(this))
        taskRepeatSw = switchRowText(c, "После срока: каждый час, сутки", Notify.taskRepeatOn(this))
        for (sw in listOf(taskDaySw, taskHourSw, taskDeadlineSw, taskRepeatSw)) {
            sw.setOnCheckedChangeListener { _, _ -> scheduleAutoSave() }
        }

        val test = pill(R.string.s_save, true)
        test.text = "Проверить уведомление"
        test.setOnClickListener {
            Notify.showTest(this)
            notifyStatus.text = notifyStatusText()
        }
        val lpt = LinearLayout.LayoutParams(MATCH, px(52))
        lpt.topMargin = px(12)
        c.addView(test, lpt)

        val alarmTest = pill(R.string.s_save, false)
        alarmTest.text = "Проверить будильник через минуту"
        alarmTest.setOnClickListener {
            Notify.scheduleAlarmTest(this, 60_000L)
            Toast.makeText(this, "Жди уведомление через минуту", Toast.LENGTH_LONG).show()
        }
        val lpa = LinearLayout.LayoutParams(MATCH, px(52))
        lpa.topMargin = px(8)
        c.addView(alarmTest, lpa)

        notifyStatus = TextView(this)
        notifyStatus.textSize = 14f
        notifyStatus.setTextColor(variant())
        notifyStatus.setPadding(0, px(12), 0, 0)
        notifyStatus.text = notifyStatusText()
        c.addView(notifyStatus)
        hint(c, "Если тест не пришёл: разреши уведомления для приложения и отключи экономию батареи для него.")
    }

    // ---------- Tasks: checkboxes, text, deadline by day and time ----------

    /**
     * Deadline picker: a day of the week (or none), an optional time, and a time picker.
     * The result is written at the end of the task text as "до 12:33 среды" (or "до пятницы").
     * The chosen day is also written in words under the day buttons.
     */
    private fun showDeadlineDialog(et: EditText, onDone: () -> Unit) {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(px(20), px(8), px(20), 0)
        hint(col, "День недели")

        val dayLabels = listOf("Нет", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
        val dayFull = listOf("без дня", "понедельник", "вторник", "среда", "четверг", "пятница", "суббота", "воскресенье")
        val dayWords = listOf("", "понедельника", "вторника", "среды", "четверга", "пятницы", "субботы", "воскресенья")

        val chosen = TextView(this)
        chosen.textSize = 15f
        chosen.typeface = Typeface.DEFAULT_BOLD
        chosen.setTextColor(primary())
        chosen.setPadding(0, px(6), 0, px(4))

        val group = MaterialButtonToggleGroup(this)
        group.isSingleSelection = true
        group.isSelectionRequired = true
        val ids = mutableListOf<Int>()
        for (l in dayLabels) {
            val b = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
            b.id = View.generateViewId()
            b.text = l
            // Readable labels: an explicit colour, a small size and no inner padding so all eight fit.
            b.setTextColor(onSecondaryContainer())
            b.textSize = 12f
            b.setPadding(0, 0, 0, 0)
            b.minWidth = 0
            b.minimumWidth = 0
            group.addView(b, LinearLayout.LayoutParams(0, WRAP, 1f))
            ids.add(b.id)
        }
        group.check(ids[0])
        col.addView(group)
        fun showChosen() {
            val i = ids.indexOf(group.checkedButtonId).coerceAtLeast(0)
            chosen.text = "Выбрано: ${dayFull[i]}"
        }
        showChosen()
        group.addOnButtonCheckedListener { _, _, checked -> if (checked) showChosen() }
        col.addView(chosen)

        val useTime = CheckBox(this)
        useTime.text = "Со временем"
        useTime.isChecked = true
        val lpt = LinearLayout.LayoutParams(WRAP, WRAP)
        lpt.topMargin = px(8)
        col.addView(useTime, lpt)

        val tp = TimePicker(this)
        tp.setIs24HourView(true)
        tp.hour = 14
        tp.minute = 0
        col.addView(tp)

        MaterialAlertDialogBuilder(this)
            .setTitle("Срок")
            .setView(col)
            .setPositiveButton(R.string.s_apply) { _, _ ->
                val dayWord = dayWords[ids.indexOf(group.checkedButtonId).coerceAtLeast(0)]
                val time = if (useTime.isChecked) String.format("%02d:%02d", tp.hour, tp.minute) else ""
                val due = when {
                    dayWord.isEmpty() && time.isEmpty() -> ""
                    dayWord.isEmpty() -> "до $time"
                    time.isEmpty() -> "до $dayWord"
                    else -> "до $time $dayWord"
                }
                // Replace an old "до ..." part at the end of the text, then add the new one.
                val base = et.text.toString().replace(Regex("""\s*до\s.*$""", RegexOption.IGNORE_CASE), "").trim()
                et.setText(listOf(base, due).filter { it.isNotEmpty() }.joinToString(" "))
                onDone()
            }
            .setNegativeButton(R.string.s_cancel, null)
            .show()
    }

    /** One after-school task row: checkbox, text, deadline label, "Срок" and delete buttons. */
    private fun addReminderRow(t: Task) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, px(4), 0, px(4))

        val cb = CheckBox(this)
        cb.isChecked = t.done
        row.addView(cb, LinearLayout.LayoutParams(WRAP, WRAP))

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val et = EditText(this)
        et.setText(t.text)
        et.hint = "Например: сделать математику"
        et.textSize = 15f
        col.addView(et, LinearLayout.LayoutParams(MATCH, WRAP))
        val info = TextView(this)
        info.textSize = 13f
        info.setTextColor(variant())
        col.addView(info, LinearLayout.LayoutParams(MATCH, WRAP))
        row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))

        val entry = Triple(cb, et, info)
        fun refreshInfo() {
            val now = System.currentTimeMillis()
            val d = Reminders.due(et.text.toString(), now)
            val overdue = d != null && !cb.isChecked && d < now
            val soon = d != null && !cb.isChecked && !overdue && d - now < 60 * 60_000L
            info.text = when {
                d == null -> ""
                overdue -> "просрочено · " + Reminders.label(d)
                else -> Reminders.label(d)
            }
            // Red when the deadline has passed, amber when less than an hour is left.
            info.setTextColor(
                when {
                    overdue -> Color.RED
                    soon -> Color.parseColor("#F9A825")
                    else -> variant()
                },
            )
        }

        val due = MaterialButton(this)
        due.text = "Срок"
        due.backgroundTintList = ColorStateList.valueOf(secondaryContainer())
        due.setTextColor(onSecondaryContainer())
        due.setOnClickListener { showDeadlineDialog(et) { refreshInfo(); scheduleAutoSave() } }
        row.addView(due)

        val del = MaterialButton(this)
        del.text = "✕"
        del.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        del.setTextColor(primary())
        row.addView(del)

        et.doAfterTextChanged { refreshInfo(); scheduleAutoSave() }
        cb.setOnCheckedChangeListener { _, _ -> refreshInfo(); scheduleAutoSave() }
        del.setOnClickListener {
            reminderRows.remove(entry)
            reminderBox.removeView(row)
            scheduleAutoSave()
        }
        refreshInfo()
        reminderBox.addView(row)
        reminderRows.add(entry)
    }

    /** The tasks as they are on the screen now (unsaved edits included). */
    private fun currentTasks(): List<Task> =
        reminderRows.map { Task(it.first.isChecked, it.second.text.toString().trim()) }.filter { it.text.isNotEmpty() }

    /** Share the tasks as text: the user can save them to a file or any app. */
    private fun exportTasks() {
        val text = currentTasks().joinToString("\n") { Reminders.format(it) }
        if (text.isEmpty()) {
            Toast.makeText(this, "Задач пока нет", Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                "Экспорт задач",
            ),
        )
    }

    /** Paste tasks back (one per line, "[x] " marks the done ones); they replace the list on screen. */
    private fun importTasks() {
        val field = EditText(this)
        field.minLines = 6
        field.gravity = Gravity.TOP
        field.hint = "[ ] сделать математику до пт 12:33"
        val box = LinearLayout(this)
        box.setPadding(px(20), px(8), px(20), 0)
        box.addView(field, LinearLayout.LayoutParams(MATCH, WRAP))
        MaterialAlertDialogBuilder(this)
            .setTitle("Импорт задач")
            .setView(box)
            .setPositiveButton(R.string.s_apply) { _, _ ->
                val tasks = field.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
                    .map { Reminders.parse(it) }
                reminderBox.removeAllViews()
                reminderRows.clear()
                for (t in tasks) addReminderRow(t)
                scheduleAutoSave()
                Toast.makeText(this, "Задач: ${tasks.size}. Сохранено автоматически.", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton(R.string.s_cancel, null)
            .show()
    }

    private fun buildRemindersPage(page: LinearLayout) {
        val card = card(page, R.string.s_nav_reminders, R.drawable.ic_nav_note)
        hint(card, "Отмечай выполненное. Срок выбирай кнопкой «Срок»: день недели и время. " +
            "Задачи сохраняются сами.")

        reminderBox = LinearLayout(this)
        reminderBox.orientation = LinearLayout.VERTICAL
        card.addView(reminderBox)
        for (t in Reminders.loadTasks(this)) addReminderRow(t)

        val add = pill(R.string.s_save, false)
        add.text = "Добавить задачу"
        add.setOnClickListener { addReminderRow(Task(false, "")) }
        val lpa = LinearLayout.LayoutParams(MATCH, WRAP)
        lpa.topMargin = px(10)
        card.addView(add, lpa)

        val io = LinearLayout(this)
        io.orientation = LinearLayout.HORIZONTAL
        val export = pill(R.string.s_save, false)
        export.text = "Экспорт"
        export.setOnClickListener { exportTasks() }
        val import = pill(R.string.s_save, false)
        import.text = "Импорт"
        import.setOnClickListener { importTasks() }
        val lpe = LinearLayout.LayoutParams(0, WRAP, 1f)
        lpe.marginEnd = px(6)
        io.addView(export, lpe)
        io.addView(import, LinearLayout.LayoutParams(0, WRAP, 1f))
        val lpio = LinearLayout.LayoutParams(MATCH, WRAP)
        lpio.topMargin = px(8)
        card.addView(io, lpio)
    }

    // ---------- Styles ----------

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
        col.addView(name, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(8) })
        // Each colour field has its own palette of swatches under it: tap a colour, the field fills itself.
        for (f in listOf(bg, fg, fg2, ac)) {
            col.addView(f, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(8) })
            paletteRow(col, f)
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

    // ---------- Schedule: one card per day ----------

    private fun renumber(d: Int) {
        for ((i, row) in dayRowViews[d].withIndex()) {
            (row.getChildAt(0) as TextView).text = "${i + 1}."
        }
    }

    /** Adds a lesson row ("1.  [Предмет | Учитель]  ✕") to day [d] (0 = Monday). */
    private fun addLesson(d: Int, text: String) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, px(3), 0, px(3))

        val num = TextView(this)
        num.textSize = 15f
        num.typeface = Typeface.DEFAULT_BOLD
        num.setTextColor(primary())
        row.addView(num, LinearLayout.LayoutParams(px(34), WRAP))

        val til = TextInputLayout(this)
        til.hint = "Предмет | Учитель"
        val r = px(14).toFloat()
        til.setBoxCornerRadii(r, r, r, r)
        val et = TextInputEditText(til.context)
        et.setText(text)
        et.textSize = 15f
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        til.addView(et)
        row.addView(til, LinearLayout.LayoutParams(0, WRAP, 1f))

        val del = MaterialButton(this)
        del.text = "✕"
        del.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        del.setTextColor(primary())
        row.addView(del)
        del.setOnClickListener {
            val i = dayRowViews[d].indexOf(row)
            if (i >= 0) {
                dayRowViews[d].removeAt(i)
                dayFields[d].removeAt(i)
                dayBoxes[d].removeView(row)
                renumber(d)
            }
        }

        dayBoxes[d].addView(row)
        dayRowViews[d].add(row)
        dayFields[d].add(et)
        renumber(d)
    }

    /** Fills every day from schedule text. */
    private fun loadSchedule(text: String) {
        val sched = Parse.schedule(text)
        for (d in 0..5) {
            dayBoxes[d].removeAllViews()
            dayRowViews[d].clear()
            dayFields[d].clear()
            for (l in sched[d + 1].orEmpty()) {
                addLesson(d, if (l.teacher.isEmpty()) l.subject else "${l.subject} | ${l.teacher}")
            }
        }
    }

    /** Schedule text from the day cards; empty rows are skipped. */
    private fun scheduleText(): String {
        val sb = StringBuilder()
        for (d in 0..5) {
            sb.append("# ").append(dayKeys[d]).append('\n')
            for (et in dayFields[d]) {
                val t = et.text?.toString().orEmpty().trim()
                if (t.isNotEmpty()) sb.append(t).append('\n')
            }
        }
        return sb.toString()
    }

    /** The card "Заметки к урокам": one note field per subject of the schedule. */
    private fun buildNotesCard(page: LinearLayout, scheduleText: String) {
        val subjects = Parse.schedule(scheduleText).values.flatten().map { it.subject }.distinct()
        if (subjects.isEmpty()) return
        val saved = Notes.load(this)
        val card = cardText(page, "Заметки к урокам", R.drawable.ic_nav_note)
        hint(card, "Заметка появляется на виджете рядом с уроком. Например: контрольная 12 декабря.")
        noteFields.clear()
        for (s in subjects) {
            val til = textField(s, saved[s].orEmpty())
            card.addView(til, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(8) })
            noteFields[s] = til
        }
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
                    loadSchedule(out)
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
        // Apply the chosen app theme before the layout is built.
        applyNightMode(uiPrefs.getInt("app_theme", 0))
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
        dayBoxes = Array(6) {
            val b = LinearLayout(this)
            b.orientation = LinearLayout.VERTICAL
            b
        }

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

        val bellMap = Parse.bellsMap(store.bellsText)

        // Section 1: widget. Sub-sections: style, look, what to show.
        widgetTab = MainTab()
        widgetTab.section("Стиль", "Цвета, форма карточки") { col ->
            val styleCard = card(col, R.string.s_style, R.drawable.ic_nav_palette)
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
        }
        widgetTab.section("Вид", "Тема, прозрачность, размер текста") { col ->
            val look = card(col, R.string.s_appearance, R.drawable.ic_nav_widget)
            caption(look, R.string.s_theme)
            themeCh = choice(look, listOf(getString(R.string.theme_dark), getString(R.string.theme_light)), cfg.theme)
            alphaSl = slider(look, R.string.s_opacity, 10, 100, cfg.alpha, "%")
            scaleSl = slider(look, R.string.s_textsize, 80, 140, cfg.scale, "%")
        }
        widgetTab.section("Что показывать", "Уроков вперёд, учитель, время, заголовок") { col ->
            val content = card(col, R.string.s_content, R.drawable.ic_nav_calendar)
            caption(content, R.string.s_upcoming)
            upCh = choice(content, (0..5).map { it.toString() }, cfg.upcoming)
            teacherSw = switchRow(content, R.string.s_teacher, cfg.teacher)
            timesSw = switchRow(content, R.string.s_times, cfg.times)
            headerSw = switchRow(content, R.string.s_show_header, cfg.header)
            cdSw = switchRow(content, R.string.s_show_cd, cfg.countdown)
        }

        // Section 2: schedule. Sub-sections: bells, lessons by day, notes.
        scheduleTab = MainTab()
        scheduleTab.section("Звонки", "Время уроков по дням") { col ->
            monSec = BellSection(col, R.string.s_bells_mon, bellMap[1].orEmpty())
            tfSec = BellSection(col, R.string.s_bells_tf, bellMap[2].orEmpty())
            satSec = BellSection(col, R.string.s_bells_sat, bellMap[6].orEmpty())
        }
        scheduleTab.section("Расписание по дням", "Уроки, импорт из дневника") { col ->
            val schedInfo = card(col, R.string.s_schedule_title, R.drawable.ic_nav_calendar)
            hint(schedInfo, "Каждый день — свой список уроков. В строке пиши: Предмет | Учитель.")
            val importBtn = pill(R.string.s_import, false)
            importBtn.setOnClickListener { showImportDialog() }
            val lpi = LinearLayout.LayoutParams(MATCH, WRAP)
            lpi.topMargin = px(8)
            schedInfo.addView(importBtn, lpi)
            for (d in 0..5) {
                val dc = cardText(col, dayNames[d], R.drawable.ic_nav_calendar)
                dc.addView(dayBoxes[d])
                val add = pill(R.string.s_add_lesson, false)
                add.setOnClickListener { addLesson(d, "") }
                val lpa = LinearLayout.LayoutParams(MATCH, WRAP)
                lpa.topMargin = px(8)
                dc.addView(add, lpa)
            }
            loadSchedule(store.scheduleText)
        }
        scheduleTab.section("Заметки к урокам", "Видны на виджете рядом с уроком") { col ->
            buildNotesCard(col, store.scheduleText)
        }

        // Section 3: tasks.
        tasksTab = MainTab()
        tasksTab.section("Список задач", "Отметки, сроки, экспорт и импорт") { col ->
            buildRemindersPage(col)
        }

        // Section 4: notifications. Sub-sections: before lessons, end of lesson and reminders, lock screen.
        notifyTab = MainTab()
        notifyTab.section("Перед уроками", "Напоминание до урока, утренний список") { col ->
            buildNotifyCard(col)
        }
        notifyTab.section("Конец урока и напоминания", "Сигнал в конце урока, задачи, проверка") { col ->
            buildNotifyPage(col)
        }
        notifyTab.section("Экран блокировки", "Урок и задача без разблокировки") { col ->
            buildLockCard(col)
        }

        // Section 5: info, always the last. Sub-sections: about, help.
        infoTab = MainTab()
        infoTab.section("О приложении", "Ссылки, отчёт") { col -> buildInfoHeader(col) }
        infoTab.section("Помощь", "Как включить уведомления") { col -> buildHelp(col) }

        val pages = listOf(widgetTab.root, scheduleTab.root, tasksTab.root, notifyTab.root, infoTab.root)
        for (p in pages) {
            frame.addView(p, FrameLayout.LayoutParams(MATCH, MATCH))
        }

        // Bottom: save button + floating navigation capsule (it slides the pages).
        val bottom = LinearLayout(this)
        bottom.orientation = LinearLayout.VERTICAL
        bottom.setPadding(px(16), px(4), px(16), px(16))

        val save = pill(R.string.s_save, true)
        bottom.addView(save, LinearLayout.LayoutParams(MATCH, px(56)))

        val nav = FloatingNav(
            this,
            listOf("Виджет", "Расписание", "Задачи", "Уведомления", "Инфо"),
            listOf(
                R.drawable.ic_nav_widget, R.drawable.ic_nav_calendar, R.drawable.ic_nav_note,
                R.drawable.ic_nav_bell, R.drawable.ic_nav_info,
            ),
        ) { }
        nav.attachPages(pages)
        val navLp = LinearLayout.LayoutParams(MATCH, WRAP)
        navLp.topMargin = px(10)
        bottom.addView(nav, navLp)
        root.addView(bottom)

        // Palette tab on the right edge: opens the app theme choice.
        val tab = MaterialCardView(this)
        tab.radius = px(20).toFloat()
        tab.cardElevation = px(2).toFloat()
        tab.setCardBackgroundColor(primaryContainer())
        val tabIcon = ImageView(this)
        tabIcon.setImageResource(R.drawable.ic_nav_palette)
        tabIcon.setColorFilter(primary())
        tabIcon.setPadding(px(10), px(10), px(10), px(10))
        tab.addView(tabIcon, FrameLayout.LayoutParams(px(44), px(56)))
        tab.setOnClickListener { showThemeDialog() }
        val tabLp = FrameLayout.LayoutParams(px(44), px(56), Gravity.END or Gravity.CENTER_VERTICAL)
        outer.addView(tab, tabLp)

        save.setOnClickListener {
            // Validate every section; on the first error jump to the page and show the message.
            val (mon, e1) = monSec.collect("Понедельник")
            val (tf, e2) = tfSec.collect("Вторник–пятница")
            val (sat, e3) = satSec.collect("Суббота")
            val err = listOf(e1, e2, e3).firstOrNull { it.isNotEmpty() }
            if (err != null) {
                nav.select(1, true)
                Toast.makeText(this, err, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val bellsText = "# Mon\n${mon.orEmpty()}# Tue-Fri\n${tf.orEmpty()}# Sat\n${sat.orEmpty()}"
            val schedText = scheduleText()
            try {
                Parse.schedule(schedText)
                Parse.bellsMap(bellsText)
            } catch (e: IllegalArgumentException) {
                nav.select(1, true)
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
            // Tasks, lesson notes and notification settings are saved too.
            Reminders.saveTasks(this, currentTasks())
            Notes.save(this, noteFields.mapValues { fieldText(it.value) })
            doAutoSave()
            if (hasWidget) {
                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            }
            // Stay on the screen after saving: the user sees the confirmation and can keep editing.
            Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show()
        }

        setContentView(outer)
    }
}
