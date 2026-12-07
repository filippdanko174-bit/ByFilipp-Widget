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
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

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
            ACTION_TICK, ACTION_MINUTE,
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
        val am = context.getSystemService(AlarmManager::class.java)
        am.cancel(tickIntent(context))
        am.cancel(minuteIntent(context))
    }

    companion object {
        const val ACTION_TICK = "com.byfilipp.widget.TICK"
        const val ACTION_MINUTE = "com.byfilipp.widget.MINUTE"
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
            var countdownActive = false
            for (id in ids) {
                val cfg = store.loadCfg(id)
                val m = Planner.build(ctx, now, cfg, sched, bells)
                mgr.updateAppWidget(id, render(ctx, mgr, id, cfg, m, now, styles))
                next = minOf(next, m.refreshAt)
                val end = m.cdEnd
                if (end != null && end > now && cfg.countdown) countdownActive = true
            }
            scheduleTick(ctx, next)
            // While a countdown is shown, the text is refreshed once a minute (no alarm-clock icon).
            if (countdownActive) scheduleMinute(ctx, now + 60_000L) else ctx.getSystemService(AlarmManager::class.java).cancel(minuteIntent(ctx))
            // Notifications follow the schedule and the tasks: after school, and an hour before deadlines.
            Notify.scheduleAfterSchool(ctx, sched, bells, now)
            Notify.scheduleTaskDue(ctx, now)
        }

        private fun tickIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
            ctx, 0,
            Intent(ctx, ScheduleWidget::class.java).setAction(ACTION_TICK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun minuteIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
            ctx, 80,
            Intent(ctx, ScheduleWidget::class.java).setAction(ACTION_MINUTE),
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

        /** The minute refresh for the countdown: a plain alarm, so no icon appears in the status bar. */
        private fun scheduleMinute(ctx: Context, at: Long) {
            val am = ctx.getSystemService(AlarmManager::class.java)
            val pi = minuteIntent(ctx)
            try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                }
            } catch (e: SecurityException) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        }

        /**
         * The time left as text, rounded down to whole minutes: "12 мин", "1:05", "меньше минуты".
         * Never negative: an expired countdown is not shown at all.
         */
        private fun leftText(leftMs: Long): String {
            val minutes = leftMs / 60_000L
            return when {
                leftMs < 60_000L -> "меньше минуты"
                minutes < 60 -> "$minutes мин"
                else -> "${minutes / 60}:${String.format("%02d", minutes % 60)}"
            }
        }

        /** Accent color of the style (in both themes), with a fallback when the style has none. */
        private fun accentOf(ctx: Context, style: WidgetStyle, dark: Boolean): Int {
            val pal = if (dark) (style.dark ?: style.light) else style.light
            if (pal != null) return pal.accent
            // Material You: the wallpaper accent on Android 12+.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                return ctx.getColor(if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
            }
            return 0xFF4C8DFF.toInt()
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

        /** Night is from 22:00 to 07:00: the widget darkens, during the day it is brighter. */
        private fun isNight(): Boolean {
            val h = LocalTime.now().hour
            return h >= 22 || h < 7
        }

        /** After the last lesson of the day, or when there are no lessons: the reminders section is shown. */
        private fun isAfterSchool(label: String): Boolean {
            val l = label.lowercase()
            return l.contains("окончен") || l.contains("нет") || l.contains("пуст")
        }

        /** Strikes a text through with a combining line after every character. */
        private fun strike(s: String): String = s.map { "$it\u0336" }.joinToString("")

        /**
         * One reminder line: a box (☐ / ☑), the text (struck through when done), and the deadline:
         * "до чт 12:33", or "просрочено" when it has passed and the task is not done.
         */
        private fun reminderLine(t: Task, nowMs: Long): String {
            val box = if (t.done) "☑" else "☐"
            val body = if (t.done) strike(t.text) else t.text
            val d = t.deadline(nowMs)
            val tail = when {
                t.done || d == null -> ""
                d < nowMs -> " · просрочено"
                else -> " · " + Reminders.label(d)
            }
            return "$box $body$tail"
        }

        /**
         * Pose of the crab, from the state shown in the label and the lesson name in the title.
         * Monday before the first lesson: the crab holds flowers ("new week").
         * During a lesson the crab holds an item of that subject:
         * PE: whistle; chemistry, biology: flask; literature, history, Russian, English: book;
         * geography: globe; math (algebra, geometry, probability and statistics): set square;
         * informatics: keyboard; music: note; art: paintbrush; technology and labour: hammer;
         * life safety: gas mask; social studies: building; "Russia - my horizons" and
         * "Conversations about what matters": flag.
         * Any other lesson: the arms-up pose.
         * A break: leaning on the widget; before the first lesson: sitting;
         * the day is over or there are no lessons: waving; otherwise the standing pose.
         */
        private fun crabPose(label: String, title: String, monday: Boolean): Int {
            val l = label.lowercase()
            val t = title.lowercase()
            return when {
                (l.contains("дальше") || l.contains("next")) && monday -> R.drawable.art_crab_flowers
                l.contains("сейчас") || l.contains("now") -> when {
                    t.contains("физкульт") || t.contains("физра") -> R.drawable.art_crab_pe
                    t.contains("хим") || t.contains("биолог") -> R.drawable.art_crab_chem
                    t.contains("литер") || t.contains("истор") || t.contains("русск") ||
                        t.contains("англ") || t.contains("иностр") -> R.drawable.art_crab_book
                    t.contains("геогр") -> R.drawable.art_crab_globe
                    t.contains("алгебр") || t.contains("геометр") || t.contains("матем") ||
                        t.contains("вероят") || t.contains("статист") || t.contains("вис") ->
                        R.drawable.art_crab_math
                    t.contains("информ") -> R.drawable.art_crab_keyboard
                    t.contains("музык") -> R.drawable.art_crab_music
                    t.contains("изобраз") || t.contains("изо") -> R.drawable.art_crab_brush
                    t.contains("труд") || t.contains("технолог") -> R.drawable.art_crab_hammer
                    t.contains("обж") || t.contains("безопасн") -> R.drawable.art_crab_gasmask
                    t.contains("обществ") -> R.drawable.art_crab_building
                    t.contains("россия") || t.contains("горизонт") || t.contains("разговор") ->
                        R.drawable.art_crab_flag
                    else -> R.drawable.art_crab_study
                }
                l.contains("перемен") || l.contains("break") -> R.drawable.art_crab_lean
                l.contains("дальше") || l.contains("next") -> R.drawable.art_crab_rest
                l.contains("окончен") || l.contains("нет") || l.contains("пуст") -> R.drawable.art_crab_wave
                else -> R.drawable.art_burst
            }
        }

        /**
         * Bright gradient background, Duolingo-style: the accent color, lighter at the top and
         * a little deeper at the bottom, with a soft highlight in the corner. At night it is darker.
         * The corner size follows the style's radius.
         */
        private fun gradientBackground(accent: Int, radius: Int, night: Boolean): Bitmap {
            val size = 256
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val top = if (night) mix(accent, 0x000000, 0.30f) else mix(accent, 0xFFFFFF, 0.25f)
            val bottom = if (night) mix(accent, 0x000000, 0.55f) else mix(accent, 0x000000, 0.05f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, 0f, size.toFloat(), top, bottom, Shader.TileMode.CLAMP)
            val r = when (radius) {
                0 -> size * 0.05f
                1 -> size * 0.09f
                else -> size * 0.13f
            }
            canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), r, r, paint)
            // A soft highlight in the top-right corner: weaker at night.
            val glow = Paint(Paint.ANTI_ALIAS_FLAG)
            glow.shader = LinearGradient(
                size.toFloat(), 0f, size * 0.35f, size * 0.55f,
                if (night) 0x22FFFFFF else 0x44FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), r, r, glow)
            return bmp
        }

        private fun render(
            ctx: Context, mgr: AppWidgetManager, id: Int, cfg: WidgetCfg, m0: Model, nowMs: Long,
            customStyles: List<WidgetStyle>,
        ): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget)
            val style = Styles.find(cfg.style, customStyles)
            val dark = cfg.theme == 0
            val accent = accentOf(ctx, style, dark)
            // Text on the bright background: white or dark, whichever reads better.
            val fg = contrastText(accent)
            val fg2 = mix(fg, accent, 0.25f)

            // Monday before the first lesson: a "new week" line instead of the usual one.
            val monday = LocalDate.now().dayOfWeek == DayOfWeek.MONDAY
            val startingWeek = monday && (m0.label.lowercase().contains("дальше") ||
                m0.label.lowercase().contains("next"))
            val m = if (startingWeek) m0.copy(sub = "Новая неделя, держись") else m0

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

            // Bright by day, darker at night, drawn as a bitmap. The opacity slider sets the whole
            // widget's opacity: 100% is solid, lower values let the wallpaper show through.
            rv.setImageViewBitmap(R.id.bg, gradientBackground(accent, style.radius, isNight()))
            rv.setInt(R.id.bg, "setImageAlpha", cfg.alpha.coerceIn(0, 100) * 255 / 100)

            // Picture layer. The crab (style "Claude") is drawn in its own colour layer, without any
            // tint, so its colours show. Other patterns go to the tinted layer as a faint texture.
            // Both follow the opacity slider.
            val crab = style.art == 1
            val crabRes = if (crab) crabPose(m.label, m.title, monday) else 0
            val patternRes = when (style.art) {
                2 -> R.drawable.art_dots
                else -> 0
            }
            if (crab) {
                rv.setImageViewResource(R.id.artColor, crabRes)
                rv.setInt(R.id.artColor, "setImageAlpha", cfg.alpha.coerceIn(0, 100) * 255 / 100)
                rv.setViewVisibility(R.id.artColor, View.VISIBLE)
                rv.setViewVisibility(R.id.art, View.GONE)
            } else {
                rv.setViewVisibility(R.id.artColor, View.GONE)
                if (patternRes != 0) {
                    rv.setImageViewResource(R.id.art, patternRes)
                    rv.setInt(R.id.art, "setColorFilter", fg)
                    rv.setInt(R.id.art, "setImageAlpha", 50 * cfg.alpha.coerceIn(0, 100) / 100 * 255 / 100)
                    rv.setViewVisibility(R.id.art, View.VISIBLE)
                } else {
                    rv.setViewVisibility(R.id.art, View.GONE)
                }
            }

            fun text(viewId: Int, s: String, color: Int, baseSp: Float) {
                rv.setTextViewText(viewId, s)
                rv.setTextColor(viewId, color)
                rv.setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, baseSp * cfg.scale / 100f)
            }

            text(R.id.header, m.header, fg2, if (tiny) 9f else if (small) 10f else 12f)
            text(R.id.gear, "⚙", fg2, if (small) 11f else 14f)
            rv.setViewVisibility(R.id.headRow, if (showHeader) View.VISIBLE else View.GONE)

            // The label is a light chip ("СЕЙЧАС · 3/8") with accent-colored text.
            text(R.id.label, m.label.uppercase(), accent, if (tiny) 9f else if (small) 10f else if (large) 14f else 12f)
            rv.setInt(R.id.label, "setBackgroundColor", fg)
            val chipPad = (6 * density).toInt()
            rv.setViewPadding(R.id.label, chipPad, (2 * density).toInt(), chipPad, (2 * density).toInt())

            text(R.id.title, m.title, fg, if (tiny) 13f else if (small) 16f else if (large) 30f else 24f)

            // The lesson note, if there is one for this subject, replaces the time and teacher line.
            val note = Notes.forTitle(Notes.load(ctx), m.title)
            val subText = if (note != null) "📝 $note" else m.sub
            text(R.id.sub, subText, fg2, if (small) 11f else 13f)
            rv.setViewVisibility(R.id.sub, if (subText.isEmpty() || tiny) View.GONE else View.VISIBLE)

            // Countdown: plain text, rounded down to minutes, refreshed once a minute. It is never
            // negative: an expired countdown is simply not shown.
            val cdEnd = m.cdEnd
            if (cdEnd != null && cdEnd > nowMs && cfg.countdown) {
                rv.setViewVisibility(R.id.cdRow, View.VISIBLE)
                val cdSp = if (tiny) 10f else if (small) 11f else 13f
                text(R.id.cdLabel, "${m.cdLabel.orEmpty()} ${leftText(cdEnd - nowMs)}", fg2, cdSp)
                rv.setViewVisibility(R.id.cd, View.GONE)
            } else {
                rv.setViewVisibility(R.id.cdRow, View.GONE)
            }

            // After-school reminders: shown after the last lesson; a "Задачи done/total" counter,
            // unfinished ones first; tapping opens the editor.
            val tasks = Reminders.loadTasks(ctx)
            if (isAfterSchool(m.label) && tasks.isNotEmpty() && !tiny) {
                val doneCount = tasks.count { it.done }
                val shown = tasks.sortedBy { it.done }.take(3).joinToString("\n") { reminderLine(it, nowMs) }
                text(
                    R.id.reminders,
                    "📌 Задачи $doneCount/${tasks.size}\n$shown",
                    fg,
                    if (small) 11f else 13f,
                )
                rv.setViewVisibility(R.id.reminders, View.VISIBLE)
                val edit = PendingIntent.getActivity(
                    ctx, id + 1000, Intent(ctx, ReminderActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                rv.setOnClickPendingIntent(R.id.reminders, edit)
            } else {
                rv.setViewVisibility(R.id.reminders, View.GONE)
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
