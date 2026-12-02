package com.byfilipp.widget

data class Lesson(val subject: String, val teacher: String)

/** Minutes since midnight. */
data class Slot(val start: Int, val end: Int)

object Defaults {
    // Source: diary screenshot, week 30.11-06.12. Assumed to repeat weekly.
    // Names were read off a small screenshot: verify spelling in the in-app editor.
    const val SCHEDULE = """# Mon
Курс ВУД: «Разговоры о важном» | Креуц Л. В.
История | Шиян Е. К.
Физическая культура | Хохряков А. Ю.
Биология | Бикаева Н. Ю.
Русский язык | Минибаева С. Д.
Иностранный (английский) язык | Дюина Е. А.
Алгебра | Амарова Е. Ю.
# Tue
Физика | Жукова Н. А.
Информатика | Злобин А. И.
Иностранный (английский) язык | Дюина Е. А.
Геометрия | Амарова Е. Ю.
Русский язык | Минибаева С. Д.
Физическая культура | Хохряков А. Ю.
Вероятность и статистика | Амарова Е. Ю.
# Wed
Изобразительное искусство | Майзик А. А.
География | Чиж М. А.
Русский язык | Минибаева С. Д.
Информатика | Злобин А. И.
Иностранный (английский) язык | Дюина Е. А.
Алгебра | Амарова Е. Ю.
Литература | Минибаева С. Д.
# Thu
Курс ВУД: «Россия – мои горизонты» | Креуц Л. В.
Физическая культура (модуль "Спорт") | Хохряков А. Ю.
Геометрия | Амарова Е. Ю.
Литература | Минибаева С. Д.
Русский язык | Минибаева С. Д.
Физика | Жукова Н. А.
История | Шиян Е. К.
# Fri
Труд (технология) | Пушкарев А. В.
Труд (технология) | Пушкарев А. В.
История | Шиян Е. К.
Музыка | Волынкина О. В.
География | Чиж М. А.
Алгебра | Амарова Е. Ю.
# Sat
Курс ВУД: Мир визуально-пространственных искусств | Ускова С. Э.
Курс ВУД: Профориентация. Профпробы. | Додюк К. Е.
Курс ВУД: Трудные вопросы физики | Жукова Н. А.
Избранные вопросы математики | Амарова Е. Ю.
"""

    // PLACEHOLDER bell times: the screenshot has no times. Replace with the real school bells.
    const val BELLS = """# PLACEHOLDER: replace with your school's real bell times
08:30-09:15
09:30-10:15
10:30-11:15
11:30-12:15
12:30-13:15
13:30-14:15
14:25-15:10
"""
}

object Parse {
    private val dayKeys = mapOf(
        "mon" to 1, "пн" to 1, "tue" to 2, "вт" to 2, "wed" to 3, "ср" to 3,
        "thu" to 4, "чт" to 4, "fri" to 5, "пт" to 5, "sat" to 6, "сб" to 6,
        "sun" to 7, "вс" to 7,
    )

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

    fun bells(text: String): List<Slot> {
        val re = Regex("""(\d{1,2}):(\d{2})\s*[-–]\s*(\d{1,2}):(\d{2})""")
        val out = mutableListOf<Slot>()
        text.lines().forEachIndexed { i, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val m = re.matchEntire(line) ?: throw IllegalArgumentException("Line ${i + 1}: expected HH:MM-HH:MM")
            val (a, b, c, d) = m.destructured
            val s = a.toInt() * 60 + b.toInt()
            val e = c.toInt() * 60 + d.toInt()
            require(e > s) { "Line ${i + 1}: end must be after start" }
            require(out.isEmpty() || s >= out.last().end) { "Line ${i + 1}: overlaps previous lesson" }
            out.add(Slot(s, e))
        }
        require(out.isNotEmpty()) { "No bell times" }
        return out
    }
}
