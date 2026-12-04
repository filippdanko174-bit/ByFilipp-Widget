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
 * "Lesson in 5 minutes" notifications. [Notify.schedule] puts one alarm for the next lesson start
 * minus 5 minutes; when it fires, the receiver shows the notification and schedules the next one.
 */
class NotifyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Notify.ACTION -> {
                val subject = intent.getStringExtra("subject").orEmpty()
                val time = intent.getStringExtra("time").orEmpty()
                Notify.show(context, subject, time)
                val store = Store(context)
                Notify.schedule(context, store.schedule(), store.bells(), System.currentTimeMillis())
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val store = Store(context)
                Notify.schedule(context, store.schedule(), store.bells(), System.currentTimeMillis())
            }
        }
    }
}

object Notify {
    const val ACTION = "com.byfilipp.widget.NOTIFY_LESSON"
    private const val CHANNEL = "lessons"
    private const val LEAD_MS = 5 * 60_000L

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

    private fun pendingIntent(ctx: Context, subject: String?, time: String?): PendingIntent {
        val intent = Intent(ctx, NotifyReceiver::class.java).setAction(ACTION)
        if (subject != null) intent.putExtra("subject", subject)
        if (time != null) intent.putExtra("time", time)
        return PendingIntent.getBroadcast(
            ctx, 77, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    fun show(ctx: Context, subject: String, time: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Уроки", NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_nav_bell)
            .setContentTitle("Через 5 минут: $subject")
            .setContentText("Начало в $time")
            .setAutoCancel(true)
            .build()
        nm.notify(time.hashCode(), n)
    }
}
