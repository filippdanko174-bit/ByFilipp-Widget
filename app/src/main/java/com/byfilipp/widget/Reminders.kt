package com.byfilipp.widget

import android.content.Context
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One after-school task: done or not, its text, and an optional deadline parsed from the text. */
data class Task(val done: Boolean, val text: String) {
    /** Deadline in epoch millis, or null when the text has no "до ..." part. */
    fun deadline(nowMs: Long): Long? = Reminders.due(text, nowMs)
}

/**
 * After-school reminders, one task per line. A line may start with "[x] " (done) or "[ ] " (not done).
 * Deadlines are written inside the text: "до пятницы", "до 14:00", "до 12:33 среды".
 */
object Reminders {
    private const val PREFS = "reminders"
    private const val KEY = "items"

    private val weekdays = listOf(
        "понедельник" to 1, "вторник" to 2, "сред" to 3, "четверг" to 4,
        "пятниц" to 5, "суббот" to 6, "воскресен" to 7,
    )

    /** Raw lines, with their "[x]" / "[ ]" marks: the text the settings screen edits. */
    fun load(ctx: Context): List<String> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "").orEmpty()
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    /** Saves raw lines (the settings screen). Marks are kept as they are written. */
    fun save(ctx: Context, lines: List<String>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, lines.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n"))
            .apply()
    }

    fun loadTasks(ctx: Context): List<Task> = load(ctx).map { parse(it) }

    fun saveTasks(ctx: Context, tasks: List<Task>) =
        save(ctx, tasks.filter { it.text.isNotBlank() }.map { format(it) })

    fun parse(line: String): Task {
        val l = line.trim()
        return when {
            l.startsWith("[x]", ignoreCase = true) -> Task(true, l.substring(3).trim())
            l.startsWith("[ ]") -> Task(false, l.substring(3).trim())
            else -> Task(false, l)
        }
    }

    fun format(t: Task): String = (if (t.done) "[x] " else "[ ] ") + t.text.trim()

    /**
     * Deadline from the text, in the phone's time zone:
     * "до 14:00" = the next 14:00; "до 12:33 среды" = the next Wednesday at 12:33;
     * "до пятницы" = the end of the next Friday. Null when there is no deadline.
     */
    fun due(text: String, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val t = text.lowercase(Locale.ROOT)
        val idx = t.indexOf("до ")
        if (idx < 0) return null
        val tail = t.substring(idx + 3)
        val time = Regex("""(\d{1,2}):(\d{2})""").find(tail)
        val dow = weekdays.firstOrNull { tail.contains(it.first) }?.second
        if (time == null && dow == null) return null

        val now = Instant.ofEpochMilli(nowMs).atZone(zone)
        val hour = time?.groupValues?.get(1)?.toInt()?.coerceIn(0, 23) ?: 23
        val minute = time?.groupValues?.get(2)?.toInt()?.coerceIn(0, 59) ?: 59
        var date = now.toLocalDate()
        if (dow != null) {
            date = date.plusDays(((dow - date.dayOfWeek.value + 7) % 7).toLong())
        }
        var dt = date.atTime(hour, minute).atZone(zone)
        if (dt.toInstant().toEpochMilli() < nowMs) {
            dt = dt.plusDays(if (dow != null) 7 else 1)
        }
        return dt.toInstant().toEpochMilli()
    }

    /** Short label for a deadline, like "до чт 12:33". */
    fun label(deadlineMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "до " + Instant.ofEpochMilli(deadlineMs).atZone(zone)
            .format(DateTimeFormatter.ofPattern("EE HH:mm", Locale("ru")))
}
