package com.byfilipp.widget

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/**
 * First launch: a short setup in five steps (welcome, schedule, bell times, permissions, widget).
 * The schedule is entered as a table: one row per lesson, with its subject and teacher, for each day.
 * After it is finished, the app opens its settings. Every step can be left empty and changed later.
 */
class OnboardingActivity : AppCompatActivity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private val steps = 5

    private lateinit var store: Store
    private lateinit var content: FrameLayout
    private lateinit var progress: TextView
    private lateinit var back: MaterialButton
    private lateinit var next: MaterialButton
    private var step = 0

    // Schedule table: for each day (Monday..Saturday) its rows, each row is a subject field and a teacher field.
    // Created in onCreate: views can only be made once the activity exists.
    private val dayKeys = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    private val dayNames = listOf("Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота")
    private val dayRows = Array(6) { mutableListOf<Pair<EditText, EditText>>() }
    private lateinit var dayBoxes: Array<LinearLayout>

    private var bellsField: TextInputEditText? = null
    private var permStatus: TextView? = null

    private val prefs by lazy { getSharedPreferences("ui", MODE_PRIVATE) }

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun color(attr: Int, fallback: Int) = MaterialColors.getColor(this, attr, fallback)

    private fun primary() = color(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt())
    private fun onSurface() = color(com.google.android.material.R.attr.colorOnSurface, 0xFF1C1B1F.toInt())
    private fun variant() = color(com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())
    private fun container() = color(com.google.android.material.R.attr.colorSurfaceContainer, 0xFFF3EDF7.toInt())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Already set up: go straight to the settings.
        if (prefs.getBoolean("onboarded", false)) {
            openSettings()
            return
        }
        store = Store(this)
        dayBoxes = Array(6) { LinearLayout(this) }
        buildFrame()
        show(0)
    }

    private fun buildFrame() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(px(24), px(40), px(24), px(24))

        progress = TextView(this).apply {
            textSize = 14f
            setTextColor(variant())
        }
        root.addView(progress)

        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        back = pill("Назад", filled = false)
        back.setOnClickListener { show(step - 1) }
        next = pill("Дальше", filled = true)
        next.setOnClickListener { onNext() }
        bar.addView(back, LinearLayout.LayoutParams(0, px(56), 1f).apply { marginEnd = px(8) })
        bar.addView(next, LinearLayout.LayoutParams(0, px(56), 1f))
        root.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(12) })

        setContentView(root)
    }

    private fun show(index: Int) {
        step = index
        content.removeAllViews()
        val page = when (index) {
            0 -> welcomePage()
            1 -> schedulePage()
            2 -> bellsPage()
            3 -> permissionsPage()
            else -> widgetPage()
        }
        val sv = ScrollView(this)
        sv.addView(page, ViewGroup.LayoutParams(MATCH, WRAP))
        content.addView(sv, FrameLayout.LayoutParams(MATCH, MATCH))

        progress.text = "Шаг ${index + 1} из $steps"
        back.visibility = if (index == 0) View.INVISIBLE else View.VISIBLE
        next.text = if (index == steps - 1) "Готово" else "Дальше"
    }

    /** Go forward: the schedule and the bell times are checked before moving on. */
    private fun onNext() {
        when (step) {
            1 -> if (!saveSchedule()) return
            2 -> if (!saveBells()) return
        }
        if (step == steps - 1) finishSetup() else show(step + 1)
    }

    /** Reads the table into the schedule text the rest of the app understands, then checks it. */
    private fun saveSchedule(): Boolean {
        val sb = StringBuilder()
        var lessons = 0
        for (d in 0..5) {
            sb.append("# ").append(dayKeys[d]).append('\n')
            for ((subjField, teacherField) in dayRows[d]) {
                val subject = subjField.text.toString().trim()
                if (subject.isEmpty()) continue
                val teacher = teacherField.text.toString().trim()
                sb.append(if (teacher.isEmpty()) subject else "$subject | $teacher").append('\n')
                lessons++
            }
        }
        if (lessons == 0) return true // skipped: the schedule can be added later in the settings
        val text = sb.toString()
        return try {
            Parse.schedule(text)
            store.scheduleText = text
            true
        } catch (e: IllegalArgumentException) {
            Toast.makeText(this, e.message ?: "Расписание не распознано", Toast.LENGTH_LONG).show()
            false
        }
    }

    private fun saveBells(): Boolean {
        val text = bellsField?.text?.toString().orEmpty().trim()
        if (text.isEmpty()) return true // keeps the current bell times
        return try {
            Parse.bellsMap(text)
            store.bellsText = text
            true
        } catch (e: IllegalArgumentException) {
            Toast.makeText(this, e.message ?: "Звонки не распознаны", Toast.LENGTH_LONG).show()
            false
        }
    }

    private fun finishSetup() {
        prefs.edit().putBoolean("onboarded", true).apply()
        ScheduleWidget.updateAll(this)
        openSettings()
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
        finish()
    }

    // ---------- Steps ----------

    private fun welcomePage(): LinearLayout = column {
        addView(title("Привет!"))
        addView(text("ByFilipp Widget покажет расписание на экране телефона, текущий урок и обратный отсчёт, " +
            "напомнит о задачах и уроках."))
        addView(text("Настроим за пару минут. Всё, что не заполнишь сейчас, можно поменять потом в настройках."))
    }

    /** The schedule as a table: a block per day, a row per lesson with a subject and a teacher. */
    private fun schedulePage(): LinearLayout = column {
        addView(title("Расписание"))
        addView(text("Заполни таблицу: для каждого дня добавь уроки. Предмет обязателен, учитель нет. " +
            "Пустые строки пропускаются."))
        val existing = try {
            Parse.schedule(store.scheduleText)
        } catch (e: IllegalArgumentException) {
            emptyMap()
        }
        for (d in 0..5) {
            dayRows[d].clear()
            dayBoxes[d] = LinearLayout(this@OnboardingActivity).apply { orientation = LinearLayout.VERTICAL }
            val lessons = existing[d + 1].orEmpty()
            for (l in lessons) addLessonRow(d, l.subject, l.teacher)
            addView(dayCard(d))
        }
    }

    private fun dayCard(d: Int): LinearLayout {
        val card = LinearLayout(this@OnboardingActivity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(14), px(12), px(14), px(14))
            background = GradientDrawable().apply {
                cornerRadius = px(24).toFloat()
                setColor(container())
            }
        }
        card.addView(TextView(this@OnboardingActivity).apply {
            text = dayNames[d]
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(primary())
            setPadding(px(4), 0, 0, px(6))
        })
        // A header row: the lesson number, then the two columns.
        val head = LinearLayout(this@OnboardingActivity).apply { orientation = LinearLayout.HORIZONTAL }
        head.addView(columnLabel("№", 0.12f))
        head.addView(columnLabel("Предмет", 0.5f))
        head.addView(columnLabel("Учитель", 0.38f))
        card.addView(head)
        card.addView(dayBoxes[d])
        card.addView(MaterialButton(this@OnboardingActivity).apply {
            text = "+ урок"
            cornerRadius = px(20)
            setOnClickListener { addLessonRow(d, "", "") }
        }, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = px(6) })
        return card.also { lp ->
            lp.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(12) }
        }
    }

    private fun columnLabel(t: String, weight: Float) = TextView(this@OnboardingActivity).apply {
        text = t
        textSize = 12f
        setTextColor(variant())
        setPadding(px(4), 0, px(4), px(2))
        layoutParams = LinearLayout.LayoutParams(0, WRAP, weight)
    }

    /** One lesson row: the number, the subject and the teacher fields, and a delete button. */
    private fun addLessonRow(d: Int, subject: String, teacher: String) {
        val row = LinearLayout(this@OnboardingActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(3), 0, px(3))
        }
        val num = TextView(this@OnboardingActivity).apply {
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(primary())
            gravity = Gravity.CENTER
        }
        row.addView(num, LinearLayout.LayoutParams(0, WRAP, 0.12f))

        val subj = cell("Предмет", subject)
        row.addView(subj, LinearLayout.LayoutParams(0, WRAP, 0.5f).apply { marginEnd = px(4) })
        val teach = cell("Учитель", teacher)
        row.addView(teach, LinearLayout.LayoutParams(0, WRAP, 0.38f).apply { marginEnd = px(2) })

        val del = MaterialButton(this@OnboardingActivity).apply {
            text = "✕"
            backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            setTextColor(primary())
            minWidth = 0
            minimumWidth = 0
            setPadding(px(4), 0, px(4), 0)
        }
        row.addView(del, LinearLayout.LayoutParams(WRAP, WRAP))

        val entry = Pair(subj.editText!!, teach.editText!!)
        dayRows[d].add(entry)
        del.setOnClickListener {
            dayRows[d].remove(entry)
            dayBoxes[d].removeView(row)
            renumber(d)
        }
        dayBoxes[d].addView(row)
        renumber(d)
    }

    /** Numbers the rows of a day again, after one is added or removed. */
    private fun renumber(d: Int) {
        val box = dayBoxes[d]
        for (i in 0 until box.childCount) {
            val row = box.getChildAt(i) as LinearLayout
            (row.getChildAt(0) as TextView).text = "${i + 1}"
        }
    }

    /** A compact input: a rounded box with a small hint, no full-width labels. */
    private fun cell(hintText: String, value: String): TextInputLayout {
        val til = TextInputLayout(this@OnboardingActivity).apply {
            hint = hintText
            val r = px(12).toFloat()
            setBoxCornerRadii(r, r, r, r)
            boxStrokeWidth = px(1)
        }
        val et = TextInputEditText(til.context).apply {
            setText(value)
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine(true)
        }
        til.addView(et)
        return til
    }

    private fun bellsPage(): LinearLayout = column {
        addView(title("Звонки"))
        addView(text("Время уроков. Для каждого дня строка с временем начала и конца урока через дефис: " +
            "08:00-08:45. Блоки дней: # Mon (понедельник), # Tue-Fri (вторник–пятница), # Sat (суббота)."))
        val til = TextInputLayout(this@OnboardingActivity).apply { hint = "Звонки" }
        val r = px(16).toFloat()
        til.setBoxCornerRadii(r, r, r, r)
        val et = TextInputEditText(til.context).apply {
            setText(store.bellsText)
            minLines = 8
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        til.addView(et)
        bellsField = et
        addView(til)
        addView(text("Уже стоит стандартное расписание звонков: можно оставить как есть."))
    }

    private fun permissionsPage(): LinearLayout = column {
        addView(title("Разрешения"))
        addView(text("Чтобы уведомления приходили вовремя, нужно разрешить несколько вещей."))
        addView(button("Разрешить уведомления") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            } else {
                openAppSettings()
            }
            refreshPermStatus()
        })
        addView(button("Точные будильники") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            } else {
                openAppSettings()
            }
        })
        addView(button("Батарея: без ограничений") { openAppSettings() })
        addView(text("Батарею выстав «Без ограничений», а автозапуск приложения — включён. " +
            "Иначе на некоторых телефонах уведомления задерживаются."))
        val status = text("")
        permStatus = status
        addView(status)
        refreshPermStatus()
    }

    private fun widgetPage(): LinearLayout = column {
        addView(title("Виджет"))
        addView(text("Теперь добавь виджет на экран:"))
        addView(text("1. Нажми и держи пустое место на рабочем столе.\n" +
            "2. Выбери «Виджеты» и найди ByFilipp Widget.\n" +
            "3. Перетащи его на экран. Размер 2×2 или больше."))
        addView(text("Виджет покажет текущий урок. Нажатие на него открывает настройки."))
        addView(text("Долгое нажатие на иконку приложения даёт пункт «Поделиться расписанием»."))
    }

    private fun refreshPermStatus() {
        val notif = if (NotificationManagerCompat.from(this).areNotificationsEnabled()) "разрешены" else "выключены"
        val exact = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        ) "разрешены" else "выключены"
        permStatus?.text = "Уведомления: $notif\nТочные будильники: $exact"
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    // ---------- Building blocks ----------

    private fun column(build: LinearLayout.() -> Unit): LinearLayout {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(0, px(8), 0, px(16))
        col.build()
        return col
    }

    private fun title(t: String) = TextView(this).apply {
        text = t
        textSize = 30f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(onSurface())
        setPadding(0, px(8), 0, px(16))
    }

    private fun text(t: String) = TextView(this).apply {
        text = t
        textSize = 16f
        setTextColor(variant())
        setPadding(0, px(6), 0, px(10))
    }

    private fun button(label: String, onClick: () -> Unit) = pill(label, filled = false).apply {
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(MATCH, px(52)).apply { topMargin = px(8) }
    }

    private fun pill(label: String, filled: Boolean) = MaterialButton(this).apply {
        text = label
        cornerRadius = px(28)
        if (filled) {
            backgroundTintList = ColorStateList.valueOf(primary())
            setTextColor(Color.WHITE)
        } else {
            backgroundTintList = ColorStateList.valueOf(color(com.google.android.material.R.attr.colorSecondaryContainer, 0xFFE8DEF8.toInt()))
            setTextColor(color(com.google.android.material.R.attr.colorOnSecondaryContainer, 0xFF1D192B.toInt()))
        }
    }
}
