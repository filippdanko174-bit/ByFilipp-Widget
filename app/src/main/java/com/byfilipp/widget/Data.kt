package com.byfilipp.widget

data class Lesson(val subject: String, val teacher: String)

/** Minutes since midnight. */
data class Slot(val start: Int, val end: Int)

object Defaults {
    // Schedule is empty: the user imports or types lessons in the settings.
    const val SCHEDULE = ""

    // Bell times from the school's bell schedule 2026-2027 (photo).
    // Monday 8 lessons, Tuesday-Friday 9, Saturday (развития / дистанционное) 4.
    const val BELLS = """# Mon
08:00-08:50
09:00-09:40
09:55-10:35
10:50-11:30
11:50-12:30
12:50-13:30
13:45-14:25
14:35-15:15
# Tue-Fri
08:00-08:40
08:55-09:35
09:50-10:30
10:45-11:25
11:45-12:25
12:45-13:25
13:40-14:20
14:30-15:10
15:20-16:00
# Sat
08:00-08:40
08:55-09:35
09:50-10:30
10:45-11:25
"""
}

object Parse {
    private val dayKeys = mapOf(
        "mon" to 1, "пн" to 1, "tue" to 2, "вт" to 2, "wed" to 3, "ср" to 3,
        "thu" to 4, "чт" to 4, "fri" to 5, "пт" to 5, "sat" to 6, "сб" to 6,
        "sun" to 7, "вс" to 7,
    )

    private val bellRe = Regex("""(\d{1,2}):(\d{2})\s*[-–]\s*(\d{1,2}):(\d{2})""")

    /** A day name ("Mon") or a range ("Tue-Fri") to day numbers, Mon=1 .. Sun=7. Null if not a day. */
    private fun days(raw: String): List<Int>? {
        val key = raw.trim().lowercase().replace("–", "-").replace("—", "-")
        dayKeys[key]?.let { return listOf(it) }
        val parts = key.split("-").map { it.trim() }
        if (parts.size == 2) {
            val a = dayKeys[parts[0]]
            val b = dayKeys[parts[1]]
            if (a != null && b != null && a <= b) return (a..b).toList()
        }
        return null
    }

    /** Day numbers: Mon=1 .. Sun=7 (java.time.DayOfWeek.value). */
    fun schedule(text: String): Map<Int, List<Lesson>> {
        val out = mutableMapOf<Int, MutableList<Lesson>>()
        var day = 0
        text.lines().forEachIndexed { i, raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEachIndexed
            if (line.startsWith("#")) {
                val key = line.removePrefix("#").trim().lowercase()
                day = dayKeys[key] ?: throw IllegalArgumentException("Line ${i + 1}: unknown day \"$key\"")
                out.getOrPut(day) { mutableListOf() }
            } else {
                require(day != 0) { "Line ${i + 1}: lesson before any # Day header" }
                val parts = line.split("|", limit = 2)
                out.getValue(day).add(Lesson(parts[0].trim(), parts.getOrNull(1)?.trim().orEmpty()))
            }
        }
        return out
    }

    private fun slot(line: String, i: Int, prev: List<Slot>): Slot {
        val m = bellRe.matchEntire(line) ?: throw IllegalArgumentException("Line ${i + 1}: expected HH:MM-HH:MM")
        val (a, b, c, d) = m.destructured
        val s = a.toInt() * 60 + b.toInt()
        val e = c.toInt() * 60 + d.toInt()
        require(e > s) { "Line ${i + 1}: end must be after start" }
        require(prev.isEmpty() || s >= prev.last().end) { "Line ${i + 1}: overlaps previous lesson" }
        return Slot(s, e)
    }

    /**
     * Bell times per day. Format: "# Mon" / "# Tue-Fri" / "# Sat" headers, then "HH:MM-HH:MM" per lesson.
     * Empty input gives an empty map (no bells yet). Other '#' lines are comments.
     */
    fun bellsMap(text: String): Map<Int, List<Slot>> {
        val out = mutableMapOf<Int, List<Slot>>()
        var curDays: List<Int>? = null
        var cur = mutableListOf<Slot>()

        fun commit() {
            val cd = curDays
            if (cd != null && cur.isNotEmpty()) {
                for (d in cd) out[d] = cur.toList()
            }
        }

        text.lines().forEachIndexed { i, raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEachIndexed
            if (line.startsWith("#")) {
                val d = days(line.removePrefix("#"))
                if (d != null) {
                    commit()
                    curDays = d
                    cur = mutableListOf()
                }
                return@forEachIndexed
            }
            require(curDays != null) { "Line ${i + 1}: time before any # Day header" }
            cur.add(slot(line, i, cur))
        }
        commit()
        return out
    }
}
