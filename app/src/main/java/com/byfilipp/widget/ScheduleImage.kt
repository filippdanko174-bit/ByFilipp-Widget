package com.byfilipp.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Draws the week's schedule (Monday to Saturday) as one picture, 1080 pixels wide.
 * Each day has its own colour; the header uses the widget's accent. Long names are cut with "…" so
 * nothing runs past the edge. A small "ByFilipp Widget" mark sits in the bottom right corner.
 * Notes and tasks are not included.
 */
object ScheduleImage {
    private const val W = 1080f
    private const val PAD = 56f
    private const val HEAD_H = 230f
    private const val LINE_H = 72f
    private const val DAY_HEAD_H = 84f
    private const val DAY_GAP = 28f
    private const val FOOTER_H = 80f
    private const val NUM_X = PAD + 62f
    private const val TIME_X = PAD + 130f
    private const val SUBJ_X = PAD + 280f
    private const val RIGHT = W - PAD - 28f

    private val dayNames = listOf("Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота")
    private val dayColors = listOf(
        0xFFE8704F.toInt(), // orange
        0xFF3B82F6.toInt(), // blue
        0xFF22A06B.toInt(), // green
        0xFF8B5CF6.toInt(), // purple
        0xFFE11D74.toInt(), // pink
        0xFF0EA5A4.toInt(), // teal
    )

    fun render(ctx: Context): Bitmap {
        val store = Store(ctx)
        val sched = store.schedule()
        val bells = store.bells()
        val cfg = store.loadCfg(0)
        val accent = Styles.find(cfg.style, store.customStyles()).light?.accent ?: 0xFFD97757.toInt()

        var h = HEAD_H + 30f
        for (d in 1..6) {
            val rows = maxOf(sched[d].orEmpty().size, 1)
            h += DAY_HEAD_H + rows * LINE_H + DAY_GAP
        }
        h += FOOTER_H

        val bmp = Bitmap.createBitmap(W.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFFF7F5F0.toInt())

        // Header: the accent band with the title and the week.
        val band = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        c.drawRect(0f, 0f, W, HEAD_H, band)
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 74f
            typeface = Typeface.DEFAULT_BOLD
        }
        c.drawText("Расписание на неделю", PAD, 112f, title)
        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xEEFFFFFF.toInt()
            textSize = 42f
        }
        c.drawText(weekRange(), PAD, 180f, sub)

        val dayTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 50f; typeface = Typeface.DEFAULT_BOLD }
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 34f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF141413.toInt()
            textSize = 40f
            typeface = Typeface.DEFAULT_BOLD
        }
        val subjPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF141413.toInt(); textSize = 42f }
        val teacherPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF5E5D59.toInt()
            textSize = 33f
            textAlign = Paint.Align.RIGHT
        }
        val gray = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF5E5D59.toInt(); textSize = 40f }

        var y = HEAD_H + 30f
        for (d in 1..6) {
            val col = dayColors[d - 1]
            val ls = sched[d].orEmpty()
            val bl = bells[d].orEmpty()
            val rows = maxOf(ls.size, 1)
            val cardH = DAY_HEAD_H + rows * LINE_H + 16f

            // A card with a light tint of the day's colour and a coloured stripe on the left.
            val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(38, Color.red(col), Color.green(col), Color.blue(col)) }
            c.drawRoundRect(RectF(PAD - 16f, y, W - PAD + 16f, y + cardH), 28f, 28f, card)
            val stripe = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col }
            c.drawRoundRect(RectF(PAD - 16f, y, PAD - 4f, y + cardH), 6f, 6f, stripe)

            dayTitle.color = col
            c.drawText(dayNames[d - 1], PAD + 16f, y + 60f, dayTitle)
            var rowY = y + DAY_HEAD_H

            if (ls.isEmpty()) {
                c.drawText("Уроков нет", PAD + 16f, rowY + LINE_H / 2 + 14f, gray)
            } else {
                for ((j, l) in ls.withIndex()) {
                    val mid = rowY + LINE_H / 2
                    // The number in a coloured circle.
                    val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col }
                    c.drawCircle(NUM_X, mid, 26f, dot)
                    c.drawText("${j + 1}", NUM_X, mid + 12f, numPaint)

                    val time = bl.getOrNull(j)?.let { hm(it.start) } ?: ""
                    c.drawText(time, TIME_X, mid + 14f, timePaint)

                    // Teacher on the right, subject in the space between.
                    val teacher = l.teacher
                    var subjRight = RIGHT
                    if (teacher.isNotEmpty()) {
                        val t = fit(teacher, teacherPaint, 260f)
                        c.drawText(t, RIGHT, mid + 12f, teacherPaint)
                        subjRight = RIGHT - teacherPaint.measureText(t) - 24f
                    }
                    val subj = fit(l.subject, subjPaint, subjRight - SUBJ_X)
                    c.drawText(subj, SUBJ_X, mid + 14f, subjPaint)
                    rowY += LINE_H
                }
            }
            y += cardH + DAY_GAP
        }

        // The mark in the bottom right corner.
        val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x99141413.toInt()
            textSize = 34f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.RIGHT
        }
        c.drawText("ByFilipp Widget", W - PAD, h - 30f, mark)
        return bmp
    }

    /** Cuts [text] with "…" so it fits in [maxWidth] pixels with the given paint. */
    private fun fit(text: String, paint: TextPaint, maxWidth: Float): String {
        if (maxWidth <= 0f) return ""
        return TextUtils.ellipsize(text, paint, maxWidth, TextUtils.TruncateAt.END).toString()
    }

    private fun hm(m: Int): String = String.format("%02d:%02d", m / 60, m % 60)

    /** "7–12 декабря": from this week's Monday to Saturday. */
    private fun weekRange(): String {
        val mon: LocalDate = LocalDate.now().with(DayOfWeek.MONDAY)
        val sat = mon.plusDays(5)
        val fmt = DateTimeFormatter.ofPattern("d MMMM", Locale("ru"))
        return "${mon.dayOfMonth}–${sat.format(fmt)}"
    }
}
