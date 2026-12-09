package com.byfilipp.widget

import android.Manifest
import android.app.AlarmManager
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
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/**
 * First launch: a short setup in five steps (welcome, schedule, bell times, permissions, widget).
 * After it is finished, the app opens its settings. Every step can be left empty and changed later
 * in the settings.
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

    private var scheduleField: TextInputEditText? = null
    private var bellsField: TextInputEditText? = null
    private var permStatus: TextView? = null

    private val prefs by lazy { getSharedPreferences("ui", MODE_PRIVATE) }

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun color(attr: Int, fallback: Int) = MaterialColors.getColor(this, attr, fallback)

    private fun primary() = color(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt())
    private fun onSurface() = color(com.google.android.material.R.attr.colorOnSurface, 0xFF1C1B1F.toInt())
    private fun variant() = color(com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Already set up: go straight to the settings.
        if (prefs.getBoolean("onboarded", false)) {
            openSettings()
            return
        }
        store = Store(this)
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

    private fun saveSchedule(): Boolean {
        val text = scheduleField?.text?.toString().orEmpty().trim()
        if (text.isEmpty()) return true // skipped: the schedule can be added later in the settings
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

    private fun schedulePage(): LinearLayout = column {
        addView(title("Расписание"))
        addView(text("Вставь расписание по дням. Каждый день начинается строкой «# Mon», «# Tue» и так далее " +
            "(Mon — понедельник, Sat — суббота). Уроки пиши по строке: Предмет | Учитель."))
        addView(text("Пример:\n# Mon\nМатематика | Иванова\nФизика | Петров\n# Tue\nИстория | Сидоров"))
        val field = multiline("Расписание", store.scheduleText)
        addView(field.first)
        scheduleField = field.second
        addView(text("Можно пропустить и заполнить позже на вкладке «Расписание»."))
    }

    private fun bellsPage(): LinearLayout = column {
        addView(title("Звонки"))
        addView(text("Время уроков. Для каждого дня строка с временем начала и конца урока через дефис: " +
            "08:00-08:45. Блоки дней: # Mon (понедельник), # Tue-Fri (вторник–пятница), # Sat (суббота)."))
        val field = multiline("Звонки", store.bellsText)
        addView(field.first)
        bellsField = field.second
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
        addView(text("Батарею выставь «Без ограничений», а автозапуск приложения — включён. " +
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

    private fun multiline(hintText: String, value: String): Pair<TextInputLayout, TextInputEditText> {
        val til = TextInputLayout(this)
        til.hint = hintText
        val r = px(16).toFloat()
        til.setBoxCornerRadii(r, r, r, r)
        val et = TextInputEditText(til.context)
        et.setText(value)
        et.minLines = 8
        et.gravity = Gravity.TOP
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        til.addView(et)
        return til to et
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
