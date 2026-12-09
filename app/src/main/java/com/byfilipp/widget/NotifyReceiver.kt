package com.byfilipp.widget

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Notifications: "lesson starts soon", the end of a chosen lesson, the morning list of tasks, the list
 * of unfinished after-school tasks, task reminders (a day before, an hour before, at the deadline, and
 * then every hour for a day while the task is not done), and the weekly summary on Sunday at 20:00.
 * The settings are in the "Сигналы" tab and are saved automatically.
 */
class NotifyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Notify.ACTION -> {
                when {
                    intent.getBooleanExtra("weekly", false) -> Notify.showWeekly(context)
                    intent.getBooleanExtra("alarmtest", false) -> Notify.showAlarmTest(context)
                    intent.getBooleanExtra("after", false) -> Notify.showAfterSchool(context)
                    intent.getBooleanExtra("morning", false) -> Notify.showMorning(context)
                    intent.hasExtra("endlesson") -> Notify.showEndLesson(
                        context,
                        intent.getIntExtra("endlesson", 0),
                        intent.getStringExtra("subject").orEmpty(),
                    )
                    intent.hasExtra("task") -> Notify.showTaskDue(
                        context,
                        intent.getStringExtra("task").orEmpty(),
                        intent.getStringExtra("kind").orEmpty(),
                    )
                    else -> Notify.show(
                        context,
                        intent.getStringExtra("subject").orEmpty(),
                        intent.getStringExtra("time").orEmpty(),
                    )
                }
                reschedule(context)
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> reschedule(context)
        }
    }

    private fun reschedule(context: Context) {
        val store = Store(context)
        val now = System.currentTimeMillis()
        Notify.schedule(context, store.schedule(), store.bells(), now)
        Notify.scheduleAfterSchool(context, store.schedule(), store.bells(), now)
        Notify.scheduleTaskDue(context, now)
    }
}

object Notify {
    const val ACTION = "com.byfilipp.widget.NOTIFY_LESSON"

    // A new channel id with high importance: Android does not change the importance of an existing channel,
    // so the old "lessons" channel (default importance, no pop-up) is left behind.
    private const val CHANNEL = "signals_high"
    private const val AFTER_DELAY_MS = 60_000L
    private const val DAY_MS = 24 * 60 * 60_000L
    private const val HOUR_MS = 60 * 60_000L
    private const val MORNING_LEAD_MS = 40 * 60_000L

    /** Notification settings, saved from the Info tab and the "Сигналы" tab. */
    fun prefs(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)
    fun lessonOn(ctx: Context) = prefs(ctx).getBoolean("notify_lesson", true)
    fun afterOn(ctx: Context) = prefs(ctx).getBoolean("notify_after", true)
    fun morningOn(ctx: Context) = prefs(ctx).getBoolean("notify_morning", true)
    fun leadMinutes(ctx: Context) = prefs(ctx).getInt("notify_lead", 5).coerceIn(0, 30)

    /** The number of the lesson whose end gets a notification (1..9), or 0 when off. */
    fun endLessonNo(ctx: Context) = prefs(ctx).getInt("notify_end_lesson", 0).coerceIn(0, 9)

    /** Task reminders, each on by default: a day before, an hour before, at the deadline, then hourly. */
    fun taskDayOn(ctx: Context) = prefs(ctx).getBoolean("task_day", true)
    fun taskHourOn(ctx: Context) = prefs(ctx).getBoolean("task_hour", true)
    fun taskDeadlineOn(ctx: Context) = prefs(ctx).getBoolean("task_deadline", true)
    fun taskRepeatOn(ctx: Context) = prefs(ctx).getBoolean("task_repeat", true)

    /** Finds the next lesson start ahead of time and sets the alarm for the lead time before it. */
    fun schedule(
        ctx: Context,
        sched: Map<Int, List<Lesson>>,
        bellsByDay: Map<Int, List<Slot>>,
        nowMs: Long,
    ) {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = pendingIntent(ctx, null, null)
        if (!lessonOn(ctx)) {
            am.cancel(pi)
            return
        }
        val lead = leadMinutes(ctx) * 60_000L

        for (k in 0..7) {
            val d: LocalDate = today.plusDays(k.toLong())
            val ls = sched[d.dayOfWeek.value].orEmpty()
            val bells = bellsByDay[d.dayOfWeek.value].orEmpty()
            for (i in 0 until minOf(ls.size, bells.size)) {
                val start = d.atStartOfDay(zone).plusMinutes(bells[i].start.toLong()).toInstant().toEpochMilli()
                if (start - lead > nowMs) {
                    val hm = String.format("%02d:%02d", bells[i].start / 60, bells[i].start % 60)
                    setAlarm(am, start - lead, pendingIntent(ctx, ls[i].subject, hm))
                    return
                }
            }
        }
        am.cancel(pi)
    }

    /**
     * Before the first lesson of the nearest day that has lessons: 40 minutes ahead, the list of the
     * day's unfinished tasks. Only the next one is scheduled; after it fires, the next one is set.
     */
    fun scheduleMorning(
        ctx: Context,
        sched: Map<Int, List<Lesson>>,
        bellsByDay: Map<Int, List<Slot>>,
        nowMs: Long,
    ) {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = morningIntent(ctx)
        if (!morningOn(ctx)) {
            am.cancel(pi)
            return
        }
        for (k in 0..7) {
            val d = today.plusDays(k.toLong())
            val ls = sched[d.dayOfWeek.value].orEmpty()
            val bells = bellsByDay[d.dayOfWeek.value].orEmpty()
            if (minOf(ls.size, bells.size) == 0) continue
            val first = d.atStartOfDay(zone).plusMinutes(bells[0].start.toLong()).toInstant().toEpochMilli()
            val at = first - MORNING_LEAD_MS
            if (at > nowMs) {
                setAlarm(am, at, pi)
                return
            }
        }
        am.cancel(pi)
    }

    /** The moment of the next end of the chosen lesson, or null when it is off or not in the schedule. */
    fun nextEndLessonAt(
        ctx: Context,
        sched: Map<Int, List<Lesson>>,
        bellsByDay: Map<Int, List<Slot>>,
        nowMs: Long,
    ): Long? {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val no = endLessonNo(ctx)
        if (no == 0) return null
        for (k in 0..7) {
            val d = today.plusDays(k.toLong())
            val ls = sched[d.dayOfWeek.value].orEmpty()
            val bells = bellsByDay[d.dayOfWeek.value].orEmpty()
            if (minOf(ls.size, bells.size) < no) continue
            val end = d.atStartOfDay(zone).plusMinutes(bells[no - 1].end.toLong()).toInstant().toEpochMilli()
            if (end > nowMs) return end
        }
        return null
    }

    /**
     * The end of the chosen lesson (for example the 8th): the nearest day that has that lesson, at its
     * end time. It is set as an alarm clock, the same way as the widget's own lesson change, so the
     * system fires it on time even in power saving. Only the next one is scheduled.
     */
    fun scheduleEndLesson(
        ctx: Context,
        sched: Map<Int, List<Lesson>>,
        bellsByDay: Map<Int, List<Slot>>,
        nowMs: Long,
    ) {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val am = ctx.getSystemService(AlarmManager::class.java)
        val no = endLessonNo(ctx)
        if (no == 0) {
            am.cancel(endLessonIntent(ctx, 0, ""))
            return
        }
        for (k in 0..7) {
            val d = today.plusDays(k.toLong())
            val ls = sched[d.dayOfWeek.value].orEmpty()
            val bells = bellsByDay[d.dayOfWeek.value].orEmpty()
            if (minOf(ls.size, bells.size) < no) continue
            val end = d.atStartOfDay(zone).plusMinutes(bells[no - 1].end.toLong()).toInstant().toEpochMilli()
            if (end > nowMs) {
                setAlarmClock(am, end, endLessonIntent(ctx, no, ls[no - 1].subject), ctx)
                return
            }
        }
        am.cancel(endLessonIntent(ctx, 0, ""))
    }

    /**
     * After the last lesson of the next day that has lessons (today if it is not over yet):
     * one alarm, one minute after the last bell. Replaces any earlier one. Also sets the morning alarm,
     * the end-of-lesson alarm and the weekly summary.
     */
    fun scheduleAfterSchool(
        ctx: Context,
        sched: Map<Int, List<Lesson>>,
        bellsByDay: Map<Int, List<Slot>>,
        nowMs: Long,
    ) {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = afterIntent(ctx)
        scheduleMorning(ctx, sched, bellsByDay, nowMs)
        scheduleEndLesson(ctx, sched, bellsByDay, nowMs)
        scheduleWeekly(ctx, nowMs)
        if (!afterOn(ctx)) {
            am.cancel(pi)
            return
        }
        for (k in 0..7) {
            val d = today.plusDays(k.toLong())
            val n = minOf(
                sched[d.dayOfWeek.value].orEmpty().size,
                bellsByDay[d.dayOfWeek.value].orEmpty().size,
            )
            if (n == 0) continue
            val bells = bellsByDay[d.dayOfWeek.value].orEmpty()
            val end = d.atStartOfDay(zone).plusMinutes(bells[n - 1].end.toLong()).toInstant().toEpochMilli() +
                AFTER_DELAY_MS
            if (end > nowMs) {
                setAlarm(am, end, pi)
                return
            }
        }
        am.cancel(pi)
    }

    /** The weekly summary: the next Sunday at 20:00. Always on. */
    fun scheduleWeekly(ctx: Context, nowMs: Long) {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val am = ctx.getSystemService(AlarmManager::class.java)
        for (k in 0..7) {
            val d = today.plusDays(k.toLong())
            if (d.dayOfWeek != DayOfWeek.SUNDAY) continue
            val at = d.atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
            if (at > nowMs) {
                setAlarm(am, at, weeklyIntent(ctx))
                return
            }
        }
    }

    /** Sets an alarm that shows the "alarm test" notification after [delayMs] milliseconds. */
    fun scheduleAlarmTest(ctx: Context, delayMs: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        setAlarm(am, System.currentTimeMillis() + delayMs, alarmTestIntent(ctx))
    }

    /**
     * Task reminders for every unfinished task with a deadline:
     * - before the deadline: a day before ("day"), an hour before ("hour"), at the deadline ("deadline");
     * - after the deadline: every hour from the deadline for a day ("repeat"), while the task is not done.
     * Only the earliest future moment is scheduled; after it fires, the next one is set.
     */
    fun scheduleTaskDue(ctx: Context, nowMs: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = taskIntent(ctx, "", "")
        val tasks = Reminders.loadTasks(ctx).filter { !it.done && it.text.isNotBlank() }
        var best: Triple<Long, String, String>? = null
        fun consider(at: Long, text: String, kind: String) {
            if (at > nowMs && (best == null || at < best!!.first)) best = Triple(at, text, kind)
        }
        for (t in tasks) {
            val d = t.deadline(nowMs) ?: continue
            if (d >= nowMs) {
                if (taskDayOn(ctx)) consider(d - DAY_MS, t.text, "day")
                if (taskHourOn(ctx)) consider(d - HOUR_MS, t.text, "hour")
                if (taskDeadlineOn(ctx)) consider(d, t.text, "deadline")
            } else if (taskRepeatOn(ctx) && nowMs - d < DAY_MS) {
                // The next full hour after the deadline, counted from the deadline itself.
                val k = (nowMs - d) / HOUR_MS + 1
                consider(d + k * HOUR_MS, t.text, "repeat")
            }
        }
        val b = best
        if (b == null) {
            am.cancel(pi)
            return
        }
        setAlarm(am, b.first, taskIntent(ctx, b.second, b.third))
    }

    private fun setAlarm(am: AlarmManager, at: Long, pi: PendingIntent) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    /**
     * An alarm clock: the system treats it as the phone's own alarm, so it fires at its time even when
     * power saving would delay an ordinary alarm. The same mechanism the widget uses for lesson changes.
     */
    private fun setAlarmClock(am: AlarmManager, at: Long, pi: PendingIntent, ctx: Context) {
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, pi), pi)
        } catch (e: SecurityException) {
            setAlarm(am, at, pi)
        }
    }

    private fun pendingIntent(ctx: Context, subject: String?, time: String?): PendingIntent {
        val intent = Intent(ctx, NotifyReceiver::class.java).setAction(ACTION)
        if (subject != null) intent.putExtra("subject", subject)
        if (time != null) intent.putExtra("time", time)
        return PendingIntent.getBroadcast(
            ctx, 77, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun afterIntent(ctx: Context): PendingIntent {
        val intent = Intent(ctx, NotifyReceiver::class.java).setAction(ACTION).putExtra("after", true)
        return PendingIntent.getBroadcast(
            ctx, 78, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun morningIntent(ctx: Context): PendingIntent {
        val intent = Intent(ctx, NotifyReceiver::class.java).setAction(ACTION).putExtra("morning", true)
        return PendingIntent.getBroadcast(
            ctx, 81, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun weeklyIntent(ctx: Context): PendingIntent {
        val intent = Intent(ctx, NotifyReceiver::class.java).setAction(ACTION).putExtra("weekly", true)
        return PendingIntent.getBroadcast(
            ctx, 84, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun endLessonIntent(ctx: Context, no: Int, subject: String): PendingIntent {
        val intent = Intent(ctx, NotifyReceiver::class.java).setAction(ACTION)
            .putExtra("endlesson", no)
            .putExtra("subject", subject)
        return PendingIntent.getBroadcast(
            ctx, 82, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun alarmTestIntent(ctx: Context): PendingIntent {
        val intent = Intent(ctx, NotifyReceiver::class.java).setAction(ACTION).putExtra("alarmtest", true)
        return PendingIntent.getBroadcast(
            ctx, 83, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /** kind: "day", "hour", "deadline" or "repeat" — it sets the notification title. */
    private fun taskIntent(ctx: Context, text: String, kind: String): PendingIntent {
        val intent = Intent(ctx, NotifyReceiver::class.java).setAction(ACTION)
            .putExtra("task", text)
            .putExtra("kind", kind)
        return PendingIntent.getBroadcast(
            ctx, 79, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /** High importance: the notification pops up over the screen, makes a sound and vibrates. */
    private fun channel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL, "Сигналы уроков и задач", NotificationManager.IMPORTANCE_HIGH)
            ch.description = "Конец урока, перед уроком, задачи, итоги недели"
            ch.enableVibration(true)
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    /** A notification that pops up (heads-up), with sound and vibration. */
    private fun builder(ctx: Context, title: String, text: String): NotificationCompat.Builder =
        NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_nav_bell)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)

    fun show(ctx: Context, subject: String, time: String) {
        channel(ctx)
        val lead = leadMinutes(ctx)
        val n = builder(
            ctx,
            if (lead == 0) "Начинается: $subject" else "Через $lead мин: $subject",
            "Начало в $time",
        ).build()
        ctx.getSystemService(NotificationManager::class.java).notify(time.hashCode(), n)
    }

    /** At the end of the chosen lesson. */
    fun showEndLesson(ctx: Context, no: Int, subject: String) {
        channel(ctx)
        val n = builder(
            ctx,
            "Урок $no закончился",
            if (subject.isEmpty()) "Перемена" else subject,
        ).build()
        ctx.getSystemService(NotificationManager::class.java).notify(4245, n)
    }

    /** The alarm test from the "Сигналы" tab: the alarm itself fired on time. */
    fun showAlarmTest(ctx: Context) {
        channel(ctx)
        val n = builder(ctx, "Будильник сработал", "Значит будильники приложения работают.").build()
        ctx.getSystemService(NotificationManager::class.java).notify(4247, n)
    }

    /** A test notification, sent from the "Сигналы" tab to check that they arrive. */
    fun showTest(ctx: Context) {
        channel(ctx)
        val n = builder(ctx, "Тест уведомлений", "Если ты это видишь — уведомления работают.").build()
        ctx.getSystemService(NotificationManager::class.java).notify(4246, n)
    }

    /**
     * Sunday evening: how many tasks are done and how many are overdue right now. The summary is about the
     * current state of the list, because tasks do not keep the date they were done.
     */
    fun showWeekly(ctx: Context) {
        channel(ctx)
        val now = System.currentTimeMillis()
        val tasks = Reminders.loadTasks(ctx).filter { it.text.isNotBlank() }
        val total = tasks.size
        val done = tasks.count { it.done }
        val overdue = tasks.count { !it.done && (it.deadline(now)?.let { d -> d < now } ?: false) }
        val body = when {
            total == 0 -> "Задач пока нет. Добавь их в приложении, на вкладке «Задачи»."
            overdue == 0 -> "Выполнено: $done из $total. Просроченных нет, так держать!"
            else -> "Выполнено: $done из $total. Просрочено: $overdue. Отметь задачи в приложении, вкладка «Задачи»."
        }
        val n = builder(ctx, "Итоги недели", body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(4248, n)
    }

    /** Before the first lesson: the day's unfinished tasks, with their deadlines. */
    fun showMorning(ctx: Context) {
        val now = System.currentTimeMillis()
        val tasks = Reminders.loadTasks(ctx).filter { !it.done && it.text.isNotBlank() }
        channel(ctx)
        val title = if (tasks.isEmpty()) "Сегодня без задач" else "Сегодня задач: ${tasks.size}"
        val lines = tasks.take(8).joinToString("\n") { t ->
            val d = t.deadline(now)
            val tail = if (d == null) "" else if (d < now) " — просрочено" else " — ${Reminders.label(d)}"
            "• ${t.text}$tail"
        }
        val body = if (tasks.isEmpty()) "Удачного дня!" else lines
        val n = builder(ctx, title, if (tasks.isEmpty()) "Удачного дня!" else tasks.first().text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(4243, n)
    }

    /**
     * A task reminder. The text says what to do and where to mark it done. Nothing is shown when the task
     * has been marked done in the meantime.
     */
    fun showTaskDue(ctx: Context, text: String, kind: String) {
        if (text.isBlank()) return
        val stillOpen = Reminders.loadTasks(ctx).any { !it.done && it.text == text }
        if (!stillOpen) return
        channel(ctx)
        val now = System.currentTimeMillis()
        val d = Reminders.due(text, now)
        val tail = if (d == null) "" else " · ${Reminders.label(d)}"
        val title = when (kind) {
            "day" -> "Завтра срок"
            "hour" -> "Через час срок"
            "deadline" -> "Срок пришёл"
            else -> "Задача ещё не выполнена"
        }
        val body = "Сделай: $text$tail\nПотом отметь задачу выполненной в приложении (вкладка «Задачи»)."
        val n = builder(ctx, title, body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(text.hashCode() + kind.hashCode(), n)
    }

    /** After-school notification: the unfinished tasks, each with its deadline if it has one. */
    fun showAfterSchool(ctx: Context) {
        val now = System.currentTimeMillis()
        val tasks = Reminders.loadTasks(ctx).filter { !it.done && it.text.isNotBlank() }
        if (tasks.isEmpty()) return
        channel(ctx)
        val lines = tasks.take(6).joinToString("\n") { t ->
            val d = t.deadline(now)
            val tail = if (d == null) "" else if (d < now) " — просрочено" else " — ${Reminders.label(d)}"
            "• ${t.text}$tail"
        }
        val n = builder(ctx, "После школы: осталось ${tasks.size}", tasks.first().text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(4242, n)
    }
}
