package com.byfilipp.widget

import android.content.Context

data class WidgetCfg(
    val theme: Int = 0,          // 0 dark, 1 light
    val alpha: Int = 85,         // background opacity, percent
    val scale: Int = 100,        // text size, percent
    val accent: Int = 0,         // index into Accents.colors (used when dynamic colors are off)
    val teacher: Boolean = true,
    val times: Boolean = true,
    val upcoming: Int = 3,       // 0..5
    val dynamic: Boolean = true, // Material You colors from the wallpaper (Android 12+)
    val header: Boolean = true,  // date row with the gear
    val countdown: Boolean = true,
)

object Accents {
    val colors = intArrayOf(
        0xFF4C8DFF.toInt(), 0xFF34C759.toInt(), 0xFFFF9F0A.toInt(),
        0xFFFF4D8D.toInt(), 0xFFAF7BFF.toInt(), 0xFFFF453A.toInt(),
    )
}

class Store(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    var scheduleText: String
        get() = sp.getString("schedule", Defaults.SCHEDULE) ?: Defaults.SCHEDULE
        set(v) { sp.edit().putString("schedule", v).apply() }

    // New key: bell times are now per day group (Mon / Tue-Fri / Sat).
    var bellsText: String
        get() = sp.getString("bells2", Defaults.BELLS) ?: Defaults.BELLS
        set(v) { sp.edit().putString("bells2", v).apply() }

    fun schedule(): Map<Int, List<Lesson>> =
        runCatching { Parse.schedule(scheduleText) }.getOrElse { Parse.schedule(Defaults.SCHEDULE) }

    fun bells(): Map<Int, List<Slot>> =
        runCatching { Parse.bellsMap(bellsText) }.getOrElse { Parse.bellsMap(Defaults.BELLS) }

    /** Per-widget settings; falls back to the defaults saved under id 0, then to built-ins. */
    fun loadCfg(id: Int): WidgetCfg {
        val p = if (sp.contains("w${id}_alpha")) "w$id" else "w0"
        val d = WidgetCfg()
        return WidgetCfg(
            theme = sp.getInt("${p}_theme", d.theme),
            alpha = sp.getInt("${p}_alpha", d.alpha),
            scale = sp.getInt("${p}_scale", d.scale),
            accent = sp.getInt("${p}_accent", d.accent).coerceIn(0, Accents.colors.size - 1),
            teacher = sp.getBoolean("${p}_teacher", d.teacher),
            times = sp.getBoolean("${p}_times", d.times),
            upcoming = sp.getInt("${p}_upcoming", d.upcoming).coerceIn(0, 5),
            dynamic = sp.getBoolean("${p}_dynamic", d.dynamic),
            header = sp.getBoolean("${p}_header", d.header),
            countdown = sp.getBoolean("${p}_countdown", d.countdown),
        )
    }

    fun saveCfg(id: Int, c: WidgetCfg) {
        val p = "w$id"
        sp.edit()
            .putInt("${p}_theme", c.theme)
            .putInt("${p}_alpha", c.alpha)
            .putInt("${p}_scale", c.scale)
            .putInt("${p}_accent", c.accent)
            .putBoolean("${p}_teacher", c.teacher)
            .putBoolean("${p}_times", c.times)
            .putInt("${p}_upcoming", c.upcoming)
            .putBoolean("${p}_dynamic", c.dynamic)
            .putBoolean("${p}_header", c.header)
            .putBoolean("${p}_countdown", c.countdown)
            .apply()
    }

    fun deleteCfg(ids: IntArray) {
        val e = sp.edit()
        for (id in ids) {
            for (k in listOf(
                "theme", "alpha", "scale", "accent", "teacher", "times", "upcoming",
                "dynamic", "header", "countdown",
            )) {
                e.remove("w${id}_$k")
            }
        }
        e.apply()
    }
}
