package com.byfilipp.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Draws the week's schedule (Monday to Saturday) as one picture, 1080 pixels wide.
 * The colours come from the widget's current style. Notes and tasks are not included.
 */
object ScheduleImage {
    private const val W = 1080
    private const val HEAD_H = 200
    private const val LINE_H = 64
    private const val DAY_H = 70
    private val dayNames = listOf("Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота")

    fun render(ctx: Context): Bitmap {
        val store = Store(ctx)
        val sched = store.schedule()
        val bells = store.bells()
        val cfg = store.loadCfg(0)
        val accent = Styles.find(cfg.style, store.customStyles()).light?.accent ?: 0xFFD97757.toInt()

        // Height depends on how many lessons there are this week.
        var h = HEAD_H + 40
        for (d in 1..6) {
            val n = sched[d].orEmpty().size
            h += DAY_H + (if (n == 0) 1 else n) * LINE_H + 24
        }
        h += 40

        val bmp = Bitmap.createBitmap(W, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFFFAF9F5.toInt())

        val band = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        c.drawRect(0f, 0f, W.toFloat(), HEAD_H.toFloat(), band)

        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 72f
            typeface = Typeface.DEFAULT_BOLD
        }
        c.drawText("Расписание на неделю", 60f, 110f, title)

        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xDDFFFFFF.toInt()
            textSize = 40f
        }
        c.drawText(weekRange(), 60f, 170f, sub)

        val dayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 46f
            typeface = Typeface.DEFAULT_BOLD
        }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF141413.toInt()
            textSize = 40f
        }
        val gray = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF5E5D59.toInt()
            textSize = 34f
        }

        var y = HEAD_H + 40f
        for (d in 1..6) {
            c.drawText(dayNames[d - 1], 60f, y + 46f, dayPaint)
            y += DAY_H
            val ls = sched[d].orEmpty()
            val bl = bells[d].orEmpty()
            if (ls.isEmpty()) {
                c.drawText("Уроков нет", 80f, y + 40f, gray)
                y += LINE_H
            } else {
                for ((j, l) in ls.withIndex()) {
                    val time = bl.getOrNull(j)?.let { hm(it.start) } ?: ""
                    val line = "${j + 1}.  $time   ${l.subject}"
                    c.drawText(line, 80f, y + 40f, text)
                    if (l.teacher.isNotEmpty()) {
                        c.drawText(l.teacher, 80f + text.measureText(line) + 24f, y + 40f, gray)
                    }
                    y += LINE_H
                }
            }
            y += 24f
        }
        return bmp
    }

    private fun hm(m: Int): String = String.format("%02d:%02d", m / 60, m % 60)

    /** "9–14 декабря": from this week's Monday to Saturday. */
    private fun weekRange(): String {
        val mon: LocalDate = LocalDate.now().with(DayOfWeek.MONDAY)
        val sat = mon.plusDays(5)
        val fmt = DateTimeFormatter.ofPattern("d MMMM", Locale("ru"))
        return "${mon.dayOfMonth}–${sat.format(fmt)}"
    }
}
