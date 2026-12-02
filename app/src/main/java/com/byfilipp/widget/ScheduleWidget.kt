package com.byfilipp.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews

class ScheduleWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        refresh(context, mgr, ids)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TICK,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            ACTION_EXACT_STATE -> updateAll(context)
        }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        Store(context).deleteCfg(ids)
    }

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(tickIntent(context))
    }

    companion object {
        const val ACTION_TICK = "com.byfilipp.widget.TICK"
        private const val ACTION_EXACT_STATE =
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"

        fun updateAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, ScheduleWidget::class.java))
            refresh(ctx, mgr, ids)
        }

        private fun refresh(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            val store = Store(ctx)
            val sched = store.schedule()
            val bells = store.bells()
            val now = System.currentTimeMillis()
            var next = Long.MAX_VALUE
            for (id in ids) {
                val cfg = store.loadCfg(id)
                val m = Planner.build(ctx, now, cfg, sched, bells)
                mgr.updateAppWidget(id, render(ctx, id, cfg, m, now))
                next = minOf(next, m.refreshAt)
            }
            scheduleTick(ctx, next)
        }

        private fun tickIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
            ctx, 0,
            Intent(ctx, ScheduleWidget::class.java).setAction(ACTION_TICK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun scheduleTick(ctx: Context, at: Long) {
            val am = ctx.getSystemService(AlarmManager::class.java)
            val whenMs = at + 500
            val pi = tickIntent(ctx)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, pi)
            }
        }

        private fun render(ctx: Context, id: Int, cfg: WidgetCfg, m: Model, nowMs: Long): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget)
            val dark = cfg.theme == 0
            // Material You (Android 12+): background, text and accent from the wallpaper palette.
            // Older versions, or with dynamic colors off, use fixed colors and the chosen accent.
            val sys = cfg.dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val bgRgb: Int
            val fg: Int
            val fg2: Int
            val accent: Int
            if (sys) {
                bgRgb = ctx.getColor(
                    if (dark) android.R.color.system_neutral1_900 else android.R.color.system_neutral1_50,
                ) and 0xFFFFFF
                fg = ctx.getColor(if (dark) android.R.color.system_neutral1_50 else android.R.color.system_neutral1_900)
                fg2 = ctx.getColor(if (dark) android.R.color.system_neutral2_300 else android.R.color.system_neutral2_700)
                accent = ctx.getColor(if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
            } else {
                bgRgb = if (dark) 0x1C1C1E else 0xFFFFFF
                fg = if (dark) 0xFFFFFFFF.toInt() else 0xFF111111.toInt()
                fg2 = if (dark) 0xFFB8B8BE.toInt() else 0xFF555560.toInt()
                accent = Accents.colors[cfg.accent]
            }

            rv.setInt(R.id.bg, "setColorFilter", 0xFF000000.toInt() or bgRgb)
            rv.setInt(R.id.bg, "setImageAlpha", cfg.alpha * 255 / 100)

            fun text(viewId: Int, s: String, color: Int, baseSp: Float) {
                rv.setTextViewText(viewId, s)
                rv.setTextColor(viewId, color)
                rv.setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, baseSp * cfg.scale / 100f)
            }

            text(R.id.header, m.header, fg2, 12f)
            text(R.id.gear, "⚙", fg2, 14f)
            rv.setViewVisibility(R.id.headRow, if (cfg.header) View.VISIBLE else View.GONE)
            text(R.id.label, m.label.uppercase(), accent, 12f)
            text(R.id.title, m.title, fg, 22f)
            text(R.id.sub, m.sub, fg2, 13f)
            rv.setViewVisibility(R.id.sub, if (m.sub.isEmpty()) View.GONE else View.VISIBLE)

            if (m.cdEnd != null && cfg.countdown) {
                rv.setViewVisibility(R.id.cdRow, View.VISIBLE)
                text(R.id.cdLabel, m.cdLabel.orEmpty(), fg2, 13f)
                rv.setTextColor(R.id.cd, accent)
                rv.setTextViewTextSize(R.id.cd, TypedValue.COMPLEX_UNIT_SP, 13f * cfg.scale / 100f)
                rv.setChronometerCountDown(R.id.cd, true)
                rv.setChronometer(R.id.cd, SystemClock.elapsedRealtime() + (m.cdEnd - nowMs), null, true)
            } else {
                rv.setViewVisibility(R.id.cdRow, View.GONE)
            }

            val rowIds = intArrayOf(R.id.r1, R.id.r2, R.id.r3, R.id.r4, R.id.r5)
            for (i in rowIds.indices) {
                if (i < m.rows.size) {
                    rv.setViewVisibility(rowIds[i], View.VISIBLE)
                    text(rowIds[i], m.rows[i], fg, 13f)
                } else {
                    rv.setViewVisibility(rowIds[i], View.GONE)
                }
            }

            val open = PendingIntent.getActivity(
                ctx, id,
                Intent(ctx, SettingsActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            rv.setOnClickPendingIntent(R.id.root, open)
            return rv
        }
    }
}
