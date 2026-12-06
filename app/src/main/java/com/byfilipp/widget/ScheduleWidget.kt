package com.byfilipp.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews

/**
 * The widget. Five sizes are offered in the widget picker: compact 1x1 ([ScheduleWidgetCompact]),
 * 2x2 ([ScheduleWidget]), tall 2x4 ([ScheduleWidgetTall]), wide 4x2 ([ScheduleWidgetWide]) and
 * 4x4 ([ScheduleWidgetLarge]). They share all the code below and adapt to their own size.
 */
open class ScheduleWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        refresh(context, mgr, ids)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, mgr: AppWidgetManager, appWidgetId: Int, newOptions: Bundle,
    ) {
        refresh(context, mgr, intArrayOf(appWidgetId))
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

        /** Every size of the widget: their ids are all refreshed together. */
        private val providers = listOf(
            ScheduleWidget::class.java,
            ScheduleWidgetCompact::class.java,
            ScheduleWidgetTall::class.java,
            ScheduleWidgetWide::class.java,
            ScheduleWidgetLarge::class.java,
        )

        fun updateAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            for (cls in providers) {
                val ids = mgr.getAppWidgetIds(ComponentName(ctx, cls))
                refresh(ctx, mgr, ids)
            }
        }

        private fun refresh(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            val store = Store(ctx)
            val sched = store.schedule()
            val bells = store.bells()
            val styles = store.customStyles()
            val now = System.currentTimeMillis()
            var next = Long.MAX_VALUE
            for (id in ids) {
                val cfg = store.loadCfg(id)
                val m = Planner.build(ctx, now, cfg, sched, bells)
                mgr.updateAppWidget(id, render(ctx, mgr, id, cfg, m, now, styles))
                next = minOf(next, m.refreshAt)
            }
            scheduleTick(ctx, next)
        }

        private fun tickIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
            ctx, 0,
            Intent(ctx, ScheduleWidget::class.java).setAction(ACTION_TICK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /**
         * Next lesson change. Uses an alarm clock when the system allows it; otherwise (no exact
         * alarm permission on this device) a plain alarm. Never throws, so saving settings cannot crash.
         */
        private fun scheduleTick(ctx: Context, at: Long) {
            val am = ctx.getSystemService(AlarmManager::class.java)
            val whenMs = at + 500
            val pi = tickIntent(ctx)
            try {
                am.setAlarmClock(AlarmManager.AlarmClockInfo(whenMs, pi), pi)
            } catch (e: SecurityException) {
                try {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, pi)
                    } else {
                        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, pi)
                    }
                } catch (e2: SecurityException) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, pi)
                }
            }
        }

        /** Colors as [background RGB, text, secondary text, accent]. */
        private fun colors(ctx: Context, style: WidgetStyle, dark: Boolean): IntArray {
            val pal = if (dark) (style.dark ?: style.light) else style.light
            if (pal != null) return intArrayOf(pal.bg and 0xFFFFFF, pal.fg, pal.fg2, pal.accent)
            // Material You: colors from the wallpaper palette on Android 12+.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                return intArrayOf(
                    ctx.getColor(
                        if (dark) android.R.color.system_neutral1_900 else android.R.color.system_neutral1_50,
                    ) and 0xFFFFFF,
                    ctx.getColor(if (dark) android.R.color.system_neutral1_50 else android.R.color.system_neutral1_900),
                    ctx.getColor(if (dark) android.R.color.system_neutral2_300 else android.R.color.system_neutral2_700),
                    ctx.getColor(if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600),
                )
            }
            return if (dark) {
                intArrayOf(0x1C1C1E, 0xFFFFFFFF.toInt(), 0xFFB8B8BE.toInt(), 0xFF4C8DFF.toInt())
            } else {
                intArrayOf(0xFFFFFF, 0xFF111111.toInt(), 0xFF555560.toInt(), 0xFF4C8DFF.toInt())
            }
        }

        /** Mixes two RGB colors: [t] = 0 gives [a], 1 gives [b]. */
        private fun mix(a: Int, b: Int, t: Float): Int {
            fun ch(shift: Int): Int {
                val x = (a shr shift) and 0xFF
                val y = (b shr shift) and 0xFF
                return (x + (y - x) * t).toInt()
            }
            return 0xFF000000.toInt() or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        /** Text color that reads well on the given background: dark on light, light on dark. */
        private fun contrastText(bg: Int): Int {
            val r = (bg shr 16) and 0xFF
            val g = (bg shr 8) and 0xFF
            val b = bg and 0xFF
            return if (0.299 * r + 0.587 * g + 0.114 * b > 150) 0xFF111111.toInt() else 0xFFFFFFFF.toInt()
        }

        /**
         * Gradient background drawn as a bitmap: lighter at the top, the style color at the bottom,
         * with a soft accent glow in the upper corner. The corner size follows the style's radius.
         */
        private fun gradientBackground(base: Int, accent: Int, radius: Int, dark: Boolean): Bitmap {
            val size = 256
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val top = if (dark) mix(base, 0xFFFFFF, 0.10f) else mix(base, 0xFFFFFF, 0.35f)
            val bottom = if (dark) mix(base, 0x000000, 0.25f) else mix(base, 0x000000, 0.06f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, 0f, size.toFloat(), top, bottom, Shader.TileMode.CLAMP)
            val r = when (radius) {
                0 -> size * 0.05f
                1 -> size * 0.09f
                else -> size * 0.13f
            }
            canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), r, r, paint)
            // A soft accent glow in the top-right corner, like a highlight on a card.
            val glow = Paint(Paint.ANTI_ALIAS_FLAG)
            glow.shader = LinearGradient(
                size.toFloat(), 0f, size * 0.4f, size * 0.5f,
                (accent and 0x00FFFFFF) or 0x66000000, 0x00000000, Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), r, r, glow)
            return bmp
        }

        private fun render(
            ctx: Context, mgr: AppWidgetManager, id: Int, cfg: WidgetCfg, m: Model, nowMs: Long,
            customStyles: List<WidgetStyle>,
        ): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget)
            val style = Styles.find(cfg.style, customStyles)
            val dark = cfg.theme == 0
            val c = colors(ctx, style, dark)
            val bgRgb = c[0]
            val fg = c[1]
            val fg2 = c[2]
            val accent = c[3]

            // Size from the widget's dp size. Small widgets get smaller text and padding,
            // but still show as many next lessons as fit in the height.
            val opts = mgr.getAppWidgetOptions(id)
            val wDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 250)
            val hDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180)
            val tiny = wDp < 120 || hDp < 120
            val small = wDp < 200 || hDp < 200
            val large = wDp >= 250 && hDp >= 250
            val density = ctx.resources.displayMetrics.density
            val pad = ((if (tiny) 6 else if (small) 10 else 18) * density).toInt()
            rv.setViewPadding(R.id.inner, pad, pad, pad, pad)

            // Height left for lesson rows: title block ~70dp when small, ~110dp otherwise; a row ~17dp.
            // The compact 1x1 widget has no room for rows at all.
            val titleBlock = if (small) 70 else 110
            val rowsFit = if (tiny) 0 else ((hDp - titleBlock) / 17).coerceAtLeast(0)
            val showRows = minOf(cfg.upcoming, rowsFit)
            // Very short widgets drop the date row to keep the lessons visible.
            val showHeader = cfg.header && !(small && hDp < 130) && !tiny

            // Gradient background for every style and both themes, drawn as a bitmap.
            rv.setImageViewBitmap(R.id.bg, gradientBackground(bgRgb, accent, style.radius, dark))
            rv.setInt(R.id.bg, "setImageAlpha", cfg.alpha * 255 / 100)

            // Picture layer: a pattern in the accent color, faded with the background opacity.
            val artRes = when (style.art) {
                1 -> R.drawable.art_burst
                2 -> R.drawable.art_dots
                else -> 0
            }
            if (artRes != 0) {
                rv.setImageViewResource(R.id.art, artRes)
                rv.setInt(R.id.art, "setColorFilter", accent)
                rv.setInt(R.id.art, "setImageAlpha", 90 * cfg.alpha / 100)
                rv.setViewVisibility(R.id.art, View.VISIBLE)
            } else {
                rv.setViewVisibility(R.id.art, View.GONE)
            }

            fun text(viewId: Int, s: String, color: Int, baseSp: Float) {
                rv.setTextViewText(viewId, s)
                rv.setTextColor(viewId, color)
                rv.setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, baseSp * cfg.scale / 100f)
            }

            text(R.id.header, m.header, fg2, if (tiny) 9f else if (small) 10f else 12f)
            text(R.id.gear, "⚙", fg2, if (small) 11f else 14f)
            rv.setViewVisibility(R.id.headRow, if (showHeader) View.VISIBLE else View.GONE)

            // The label is a colored chip ("СЕЙЧАС · 3/8") with text that reads on the accent color.
            text(R.id.label, m.label.uppercase(), contrastText(accent), if (tiny) 9f else if (small) 10f else if (large) 14f else 12f)
            rv.setInt(R.id.label, "setBackgroundColor", accent)
            val chipPad = (6 * density).toInt()
            rv.setViewPadding(R.id.label, chipPad, (2 * density).toInt(), chipPad, (2 * density).toInt())

            text(R.id.title, m.title, fg, if (tiny) 13f else if (small) 16f else if (large) 30f else 24f)

            // The encouragement / end-of-day line or the time and teacher line. Hidden on the 1x1 size.
            text(R.id.sub, m.sub, if (small) fg else fg2, if (small) 11f else 13f)
            rv.setViewVisibility(R.id.sub, if (m.sub.isEmpty() || tiny) View.GONE else View.VISIBLE)

            // Countdown: only while the end is in the future, so it never goes below zero.
            val cdEnd = m.cdEnd
            if (cdEnd != null && cdEnd > nowMs && cfg.countdown) {
                rv.setViewVisibility(R.id.cdRow, View.VISIBLE)
                val cdSp = if (tiny) 10f else if (small) 11f else 13f
                text(R.id.cdLabel, m.cdLabel.orEmpty(), fg2, cdSp)
                rv.setTextColor(R.id.cd, accent)
                rv.setTextViewTextSize(R.id.cd, TypedValue.COMPLEX_UNIT_SP, cdSp * cfg.scale / 100f)
                rv.setChronometerCountDown(R.id.cd, true)
                rv.setChronometer(R.id.cd, SystemClock.elapsedRealtime() + (cdEnd - nowMs), null, true)
            } else {
                rv.setViewVisibility(R.id.cdRow, View.GONE)
            }

            val rowIds = intArrayOf(R.id.r1, R.id.r2, R.id.r3, R.id.r4, R.id.r5)
            for (i in rowIds.indices) {
                if (i < m.rows.size && i < showRows) {
                    rv.setViewVisibility(rowIds[i], View.VISIBLE)
                    text(rowIds[i], m.rows[i], fg, if (small) 12f else 13f)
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
