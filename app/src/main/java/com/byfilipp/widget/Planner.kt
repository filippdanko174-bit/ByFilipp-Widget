package com.byfilipp.widget

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

data class Model(
    val header: String,
    val label: String,
    val title: String,
    val sub: String,
    val cdLabel: String?,
    val cdEnd: Long?,
    val rows: List<String>,
    val refreshAt: Long,
)

object Planner {
    private const val BEFORE = 0
    private const val DURING = 1
    private const val BREAK = 2
    private const val DONE = 3

    fun build(
        ctx: Context,
        nowMs: Long,
        cfg: WidgetCfg,
        sched: Map<Int, List<Lesson>>,
        bellsByDay: Map<Int, List<Slot>>,
    ): Model {
        // Keep the "lesson in 5 minutes" alarm pointing at the next lesson.
        Notify.schedule(ctx, sched, bellsByDay, nowMs)

        val zone = ZoneId.systemDefault()
        val loc = Locale.getDefault()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()

        fun at(d: LocalDate, min: Int): Long =
            d.atStartOfDay(zone).plusMinutes(min.toLong()).toInstant().toEpochMilli()

        fun hm(m: Int): String = String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60)

        val midnight = at(today.plusDays(1), 0)
        // Header: the date, the school-week counter and a short progress strip for the day.
        val weekIdx = minOf(today.dayOfWeek.value, 6)

        val ls = sched[today.dayOfWeek.value].orEmpty()
        val bells = bellsByDay[today.dayOfWeek.value].orEmpty()
        val n = minOf(ls.size, bells.size)

        // How many of today's lessons have already ended.
        val doneToday = (0 until n).count { nowMs >= at(today, bells[it].end) }
        val strip = if (n > 0) " " + progressStrip(doneToday, n) else ""
        val header = today.format(DateTimeFormatter.ofPattern("EEE, d MMM", loc)) +
            " · Неделя $weekIdx/6" + strip

        fun sub(l: Lesson, s: Slot): String = buildString {
            if (cfg.times) append(hm(s.start)).append("–").append(hm(s.end))
            if (cfg.teacher && l.teacher.isNotEmpty()) {
                if (isNotEmpty()) append(" · ")
                append(l.teacher)
            }
        }

        fun rows(ls: List<Lesson>, bells: List<Slot>, from: Int, n: Int): List<String> =
            (from until n).take(cfg.upcoming).map { i ->
                val mark = "${subjectIcon(ls[i].subject)} ${ls[i].subject}"
                if (cfg.times) "${i + 1} · ${hm(bells[i].start)} · $mark" else "${i + 1} · $mark"
            }

        var state = DONE
        var idx = -1
        if (n > 0) {
            if (nowMs < at(today, bells[0].start)) {
                state = BEFORE; idx = 0
            } else {
                for (i in 0 until n) {
                    val s = at(today, bells[i].start)
                    val e = at(today, bells[i].end)
                    if (nowMs in s until e) { state = DURING; idx = i; break }
                    if (i + 1 < n && nowMs >= e && nowMs < at(today, bells[i + 1].start)) {
                        state = BREAK; idx = i + 1; break
                    }
                }
            }
        }

        when (state) {
            DURING -> {
                val end = at(today, bells[idx].end)
                return Model(
                    header, ctx.getString(R.string.lbl_now, idx + 1, n),
                    "${subjectIcon(ls[idx].subject)} ${ls[idx].subject}",
                    encourage(n, doneToday) ?: sub(ls[idx], bells[idx]),
                    ctx.getString(R.string.cd_ends), end,
                    rows(ls, bells, idx + 1, n), minOf(end, midnight),
                )
            }
            BEFORE, BREAK -> {
                val start = at(today, bells[idx].start)
                // Between two lessons it is a break ("Перемена"); before the first lesson it is "Next".
                val label = if (state == BREAK) ctx.getString(R.string.lbl_break, idx + 1, n)
                else ctx.getString(R.string.lbl_next, idx + 1, n)
                return Model(
                    header, label, "${subjectIcon(ls[idx].subject)} ${ls[idx].subject}",
                    encourage(n, doneToday) ?: sub(ls[idx], bells[idx]),
                    ctx.getString(R.string.cd_starts), start,
                    rows(ls, bells, idx + 1, n), minOf(start, midnight),
                )
            }
        }

        // DONE: today's lessons are over, or there were none. Show the next school day.
        val todayHadLessons = n > 0
        for (k in 1..7) {
            val d = today.plusDays(k.toLong())
            val l2 = sched[d.dayOfWeek.value].orEmpty()
            val b2 = bellsByDay[d.dayOfWeek.value].orEmpty()
            val n2 = minOf(l2.size, b2.size)
            if (n2 > 0) {
                val dayName = if (k == 1) ctx.getString(R.string.lbl_tomorrow)
                else d.dayOfWeek.getDisplayName(TextStyle.FULL, loc).replaceFirstChar { it.uppercase(loc) }
                val nextTitle = "${subjectIcon(l2[0].subject)} ${l2[0].subject}"
                return if (todayHadLessons) {
                    // Lessons finished today: the end time, the encouragement and the next day.
                    val endLine = "Конец в ${hm(bells[n - 1].end)}"
                    val note = doneNote(today, sched, bellsByDay, doneToday, n)
                    Model(
                        header, ctx.getString(R.string.lbl_done_next, dayName), nextTitle,
                        "$endLine · $note",
                        null, null, rows(l2, b2, 1, n2), midnight,
                    )
                } else {
                    // No lessons today: a calm card with the start of the next lesson.
                    Model(
                        header, "Сегодня нет уроков", nextTitle,
                        "$dayName · первый урок ${hm(b2[0].start)}",
                        null, null, rows(l2, b2, 1, n2), midnight,
                    )
                }
            }
        }
        // Nothing in the schedule at all: point the user to the settings.
        return Model(
            header, "Нет расписания", "Добавь уроки",
            "Открой настройки и заполни расписание и звонки",
            null, null, emptyList(), midnight,
        )
    }

    /** Day progress as five cells: filled for finished lessons, empty for the rest. */
    private fun progressStrip(done: Int, total: Int): String {
        val cells = 5
        val filled = if (total == 0) 0 else (done * cells + total / 2) / total
        return "■".repeat(filled.coerceIn(0, cells)) + "□".repeat(cells - filled.coerceIn(0, cells))
    }

    /** A small symbol for the subject, chosen by its name. Falls back to a book. */
    private fun subjectIcon(subject: String): String {
        val s = subject.lowercase(Locale.ROOT)
        return when {
            s.contains("физкульт") || s.contains("физра") || s.contains("физическ") -> "⚽"
            s.contains("физ") -> "⚡"
            s.contains("хим") -> "🧪"
            s.contains("биолог") -> "🌿"
            s.contains("истор") -> "🏛"
            s.contains("литер") -> "📖"
            s.contains("англ") || s.contains("иностр") -> "🇬🇧"
            s.contains("русск") -> "📝"
            s.contains("геогр") -> "🌍"
            s.contains("алгебр") || s.contains("геометр") || s.contains("матем") || s.contains("вероят") -> "📐"
            s.contains("информ") -> "💻"
            s.contains("музык") -> "🎵"
            s.contains("изобраз") || s.contains("рисов") -> "🎨"
            s.contains("труд") || s.contains("технолог") -> "🔧"
            s.contains("обществ") -> "🤝"
            s.contains("курс") -> "🎓"
            else -> "📘"
        }
    }

    /** Encouragement line while lessons are going on: "Ты продержался 5/7 уроков". */
    private fun encourage(n: Int, done: Int): String? {
        if (n == 0) return null
        return if (done == 0) "Сегодня $n уроков, держись" else "Ты продержался $done/$n уроков"
    }

    /** Line after the last lesson of the day: all lessons of the week, or all lessons of today. */
    private fun doneNote(
        today: LocalDate,
        sched: Map<Int, List<Lesson>>,
        bellsByDay: Map<Int, List<Slot>>,
        doneToday: Int,
        nToday: Int,
    ): String {
        // The week runs Monday..Saturday; count lessons up to today.
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        var weekTotal = 0
        var weekDone = 0
        for (k in 0..5) {
            val d = monday.plusDays(k.toLong())
            val total = minOf(sched[d.dayOfWeek.value].orEmpty().size, bellsByDay[d.dayOfWeek.value].orEmpty().size)
            weekTotal += total
            weekDone += when {
                d.isBefore(today) -> total
                d == today -> doneToday
                else -> 0
            }
        }
        val weekFinished = weekDone == weekTotal && weekTotal > 0
        return if (weekFinished) {
            "Ты продержался всю неделю: $weekDone/$weekTotal"
        } else {
            "Ты продержался все уроки: $doneToday/$nToday"
        }
    }
}
