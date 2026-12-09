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

/**
 * A permanent notification "what is now and what is next" that Android shows on the lock screen
 * without unlocking. It is updated every minute while it is on. Off by default; the switch is in the
 * "Настройки" tab and is saved automatically.
 */
object LockScreen {
    private const val NOTIF_ID = 4250
    private const val CHANNEL = "lockscreen"
    private const val TICK_MS = 60_000L
    const val ACTION = "com.byfilipp.widget.LOCK_TICK"

    fun enabled(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("lock_screen", false)

    /** Shows or updates the notification and plans the next update; or removes it when off. */
    fun update(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (!enabled(ctx)) {
            nm.cancel(NOTIF_ID)
            am.cancel(tickIntent(ctx))
            return
        }
        val now = System.currentTimeMillis()
        val store = Store(ctx)
        val m = Planner.build(ctx, now, store.loadCfg(0), store.schedule(), store.bells())

        channel(ctx)
        val title = "${m.title} · ${m.label}"
        val line = m.sub.ifEmpty { "Уроки" }
        val body = line + "\n" + nextTaskLine(ctx, now)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_nav_bell)
            .setContentTitle(title)
            .setContentText(line)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
        nm.notify(NOTIF_ID, n)

        // The next update in a minute: the text stays current while a lesson counts down.
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now + TICK_MS, tickIntent(ctx))
    }

    /** The nearest unfinished task with its deadline, or a short note when there is none. */
    private fun nextTaskLine(ctx: Context, now: Long): String {
        val open = Reminders.loadTasks(ctx).filter { !it.done && it.text.isNotBlank() }
        if (open.isEmpty()) return "Задач нет"
        val soonest = open
            .mapNotNull { t -> t.deadline(now)?.let { t to it } }
            .minByOrNull { it.second }
        return if (soonest != null) {
            "Задача: ${soonest.first.text} · ${Reminders.label(soonest.second)}"
        } else {
            "Задача: ${open.first().text}"
        }
    }

    private fun channel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Low importance: the lock screen item stays silent, it is only there to be read.
            val ch = NotificationChannel(CHANNEL, "Экран блокировки", NotificationManager.IMPORTANCE_LOW)
            ch.description = "Текущий урок и ближайшая задача"
            ch.setShowBadge(false)
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun tickIntent(ctx: Context): PendingIntent {
        val intent = Intent(ctx, LockScreenReceiver::class.java).setAction(ACTION)
        return PendingIntent.getBroadcast(
            ctx, 85, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}

/** Updates the lock screen item on its own minute alarm, and after a reboot or an app update. */
class LockScreenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        LockScreen.update(context)
    }
}
