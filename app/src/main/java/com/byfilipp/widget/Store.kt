package com.byfilipp.widget

import android.content.Context

data class WidgetCfg(
    val theme: Int = 0,          // 0 dark, 1 light
    val alpha: Int = 85,         // background opacity, percent
    val scale: Int = 100,        // text size, percent
    val style: String = Styles.MATERIAL,
    val teacher: Boolean = true,
    val times: Boolean = true,
    val upcoming: Int = 3,       // 0..5
    val header: Boolean = true,  // date row with the gear
    val countdown: Boolean = true,
)

class Store(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    var scheduleText: String
        get() = sp.getString("schedule", Defaults.SCHEDULE) ?: Defaults.SCHEDULE
        set(v) { sp.edit().putString("schedule", v).apply() }

    // Bell times per day group (Mon / Tue-Fri / Sat).
    var bellsText: String
        get() = sp.getString("bells2", Defaults.BELLS) ?: Defaults.BELLS
        set(v) { sp.edit().putString("bells2", v).apply() }

    fun schedule(): Map<Int, List<Lesson>> =
        runCatching { Parse.schedule(scheduleText) }.getOrElse { Parse.schedule(Defaults.SCHEDULE) }

    fun bells(): Map<Int, List<Slot>> =
        runCatching { Parse.bellsMap(bellsText) }.getOrElse { Parse.bellsMap(Defaults.BELLS) }

    fun customStyles(): List<WidgetStyle> =
        (sp.getString("styles", "") ?: "").lines().mapNotNull { Styles.decode(it) }

    fun saveCustomStyles(list: List<WidgetStyle>) {
        sp.edit().putString("styles", list.joinToString("\n") { Styles.encode(it) }).apply()
    }

    /** Per-widget settings; falls back to the defaults saved under id 0, then to built-ins. */
    fun loadCfg(id: Int): WidgetCfg {
        val p = if (sp.contains("w${id}_alpha")) "w$id" else "w0"
        val d = WidgetCfg()
        return WidgetCfg(
            theme = sp.getInt("${p}_theme", d.theme),
            alpha = sp.getInt("${p}_alpha", d.alpha),
            scale = sp.getInt("${p}_scale", d.scale),
            style = sp.getString("${p}_style", d.style) ?: d.style,
            teacher = sp.getBoolean("${p}_teacher", d.teacher),
            times = sp.getBoolean("${p}_times", d.times),
            upcoming = sp.getInt("${p}_upcoming", d.upcoming).coerceIn(0, 5),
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
            .putString("${p}_style", c.style)
            .putBoolean("${p}_teacher", c.teacher)
            .putBoolean("${p}_times", c.times)
            .putInt("${p}_upcoming", c.upcoming)
            .putBoolean("${p}_header", c.header)
            .putBoolean("${p}_countdown", c.countdown)
            .apply()
    }

    fun deleteCfg(ids: IntArray) {
        val e = sp.edit()
        for (id in ids) {
            for (k in listOf(
                "theme", "alpha", "scale", "style", "teacher", "times", "upcoming", "header", "countdown",
            )) {
                e.remove("w${id}_$k")
            }
        }
        e.apply()
    }
}
