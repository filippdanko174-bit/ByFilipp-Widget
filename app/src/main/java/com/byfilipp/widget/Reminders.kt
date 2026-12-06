package com.byfilipp.widget

import android.content.Context

/** After-school reminders: one task per line, kept on the phone in their own preferences. */
object Reminders {
    private const val PREFS = "reminders"
    private const val KEY = "items"

    fun load(ctx: Context): List<String> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "").orEmpty()
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun save(ctx: Context, items: List<String>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, items.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n"))
            .apply()
    }
}
