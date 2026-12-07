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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Lesson notifications: "lesson in 5 minutes", and after the last lesson of the day a list of the
 * unfinished after-school tasks with their deadlines.
 */
class NotifyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Notify.ACTION -> {
                if (intent.getBooleanExtra("after", false)) {
                    Notify.showAfterSchool(context)
                } else {
                    val subject = intent.getStringExtra("subject").orEmpty()
                    val time = intent.getStringExtra("time").orEmpty()
                    Notify.show(context, subject, time)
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
    }
}

object Notify {
    const val ACTION = "com.byfilipp.widget.NOTIFY_LESSON"
    private const val CHANNEL = "lessons"
    private const val LEAD_MS = 5 * 60_000L
    private const val AFTER_DELAY_MS = 60_000L

    /** Finds the next lesson start more than 5 minutes ahead and sets the alarm for 5 minutes before it. */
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

        for (k in 0..7) {
            val d: LocalDate = today.plusDays(k.toLong())
            val ls = sched[d.dayOfWeek.value].orEmpty()
            val bells = bellsByDay[d.dayOfWeek.value].orEmpty()
            for (i in 0 until minOf(ls.size, bells.size)) {
                val start = d.atStartOfDay(zone).plusMinutes(bells[i].start.toLong()).toInstant().toEpochMilli()
                if (start - LEAD_MS > nowMs) {
                    val hm = String.format("%02d:%02d", bells[i].start / 60, bells[i].start % 60)
                    val piNext = pendingIntent(ctx, ls[i].subject, hm)
                    val trigger = start - LEAD_MS
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, piNext)
                    } else {
                        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, piNext)
                    }
                    return
                }
            }
        }
        am.cancel(pi)
    }

    /**
     * After the last lesson of the next day that has lessons (today if it is not over yet):
     * one alarm, one minute after the last bell. Replaces any earlier one.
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
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pi)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pi)
                }
                return
            }
        }
        am.cancel(pi)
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

    private fun channel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Уроки и задачи", NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
    }

    fun show(ctx: Context, subject: String, time: String) {
        channel(ctx)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_nav_bell)
            .setContentTitle("Через 5 минут: $subject")
            .setContentText("Начало в $time")
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(time.hashCode(), n)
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
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_nav_bell)
            .setContentTitle("После школы: осталось ${tasks.size}")
            .setContentText(tasks.first().text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines))
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(4242, n)
    }
}
