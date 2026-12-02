package com.byfilipp.widget

/**
 * Best-effort import of a school diary week page copied as text.
 *
 * Expects day headers ("Понедельник - 30.11") followed by lessons. A lesson is a subject (it may
 * wrap onto several lines) followed by a teacher line like "Шиян Е. К.". Homework, deadlines,
 * grade boxes and attachment names are skipped. The result is in the app's schedule format and
 * should be checked by hand.
 */
object Importer {
    private val dayNames = listOf(
        "понедельник" to "Mon", "вторник" to "Tue", "среда" to "Wed", "четверг" to "Thu",
        "пятница" to "Fri", "суббота" to "Sat", "воскресенье" to "Sun",
    )

    private val teacherRe = Regex("""[А-ЯЁ][а-яё]+(?:-[А-ЯЁ][а-яё]+)?\s+[А-ЯЁ]\.\s?[А-ЯЁ]\.""")
    private val gradeRe = Regex("""[А-ЯЁA-Z]{1,3}\s*\d{1,2}""")
    private val dateRe = Regex("""\d{1,2}\.\d{2}(\.\d{2,4})?.*""")
    private val fileExt = listOf(".docx", ".doc", ".pdf", ".xls", ".xlsx", ".pptx", ".jpg", ".jpeg", ".png", ".zip")

    private fun dayOf(line: String): String? {
        val l = line.lowercase()
        for ((ru, en) in dayNames) if (l.startsWith(ru)) return en
        return null
    }

    private fun isNoise(line: String): Boolean {
        val l = line.lowercase()
        if (l.startsWith("проверка") || l == "расписание") return true
        if (dateRe.matches(line) || gradeRe.matches(line) || line.all { it.isDigit() }) return true
        return fileExt.any { l.contains(it) }
    }

    /** True if [cur] looks like the continuation of the previous wrapped line [prev]. */
    private fun continues(cur: String, prev: String): Boolean =
        cur[0].isLowerCase() || cur.startsWith("(") ||
            prev.endsWith("-") || prev.endsWith(":") || prev.endsWith("(")

    private fun subjectOf(p: List<String>): String {
        if (p.isEmpty()) return ""
        var start = p.size - 1
        while (start > 0 && continues(p[start], p[start - 1])) start--
        // "Курс ВУД: Профориентация. Профпробы." wraps into sentence-like pieces.
        val j = p.indexOfFirst { it.startsWith("Курс ВУД") }
        if (j in 0 until start &&
            p.subList(j, start).all { it.endsWith(":") || it.endsWith(".") || it.startsWith("Курс ВУД") }
        ) {
            start = j
        }
        val sb = StringBuilder()
        for (i in start until p.size) {
            val part = p[i]
            if (sb.isNotEmpty() && !sb.endsWith("-")) sb.append(' ')
            sb.append(part)
        }
        return sb.toString().replace(Regex("""\s+"""), " ").trim()
    }

    /** Returns schedule text in the app format; throws IllegalArgumentException if nothing was found. */
    fun fromDiary(text: String): String {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val out = StringBuilder()
        var day: String? = null
        val pending = ArrayList<String>()
        var count = 0
        for (line in lines) {
            val d = dayOf(line)
            if (d != null) {
                day = d
                pending.clear()
                out.append("# ").append(d).append('\n')
                continue
            }
            if (day == null) continue
            if (isNoise(line)) {
                pending.clear()
                continue
            }
            if (teacherRe.matches(line)) {
                val subject = subjectOf(pending)
                if (subject.isNotEmpty()) {
                    out.append(subject).append(" | ").append(line).append('\n')
                    count++
                }
                pending.clear()
                continue
            }
            pending.add(line)
            if (pending.size > 4) pending.removeAt(0)
        }
        require(count > 0) { "No lessons found in the pasted text" }
        return out.toString()
    }
}
