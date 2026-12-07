package com.byfilipp.widget

import android.content.Context

/**
 * Notes per lesson (subject), for example "контрольная 12 декабря". Stored on the phone as
 * "subject|note" lines. A note is shown on the widget next to the lesson with that subject.
 */
object Notes {
    private const val PREFS = "notes"
    private const val KEY = "items"

    fun load(ctx: Context): Map<String, String> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "").orEmpty()
            .lines()
            .filter { it.contains('|') }
            .associate { it.substringBefore('|').trim() to it.substringAfter('|').trim() }
            .filterValues { it.isNotEmpty() }

    fun save(ctx: Context, notes: Map<String, String>) {
        val text = notes
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .map { "${it.key.trim()}|${it.value.replace('\n', ' ').trim()}" }
            .joinToString("\n")
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, text).apply()
    }

    /** The note of the lesson whose title (icon + subject) contains the subject name, or null. */
    fun forTitle(notes: Map<String, String>, title: String): String? =
        notes.entries.firstOrNull { title.contains(it.key, ignoreCase = true) }?.value
}
