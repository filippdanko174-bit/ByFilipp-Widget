package com.byfilipp.widget

import android.graphics.Color

class Palette(val bg: Int, val fg: Int, val fg2: Int, val accent: Int)

/**
 * A widget look. [light] == null means Material You (colors come from the wallpaper on Android 12+).
 * [radius]: 0 small, 1 medium, 2 large corners.
 * [art]: 0 none, 1 Claude Code crab, 2 dots pattern (drawn in the accent color on the widget).
 */
class WidgetStyle(
    val id: String,
    val name: String,
    val light: Palette?,
    val dark: Palette?,
    val radius: Int,
    val art: Int = 0,
    val custom: Boolean = false,
)

object Styles {
    const val MATERIAL = "material"

    private fun p(bg: Long, fg: Long, fg2: Long, accent: Long) =
        Palette(bg.toInt(), fg.toInt(), fg2.toInt(), accent.toInt())

    val builtin: List<WidgetStyle> = listOf(
        WidgetStyle(MATERIAL, "Material You", null, null, 2),
        // Warm cream / terracotta with the Claude Code crab, like the Claude app.
        WidgetStyle(
            "claude", "Claude",
            p(0xFFFAF9F5, 0xFF141413, 0xFF5E5D59, 0xFFD97757),
            p(0xFF262624, 0xFFFAF9F5, 0xFFC2C0B6, 0xFFD97757),
            2, art = 1,
        ),
        WidgetStyle(
            "ocean", "Ocean",
            p(0xFFEAF4FB, 0xFF0B2A3C, 0xFF4A6B80, 0xFF1F8FD6),
            p(0xFF0E1F2B, 0xFFE6F2FA, 0xFF9DB8C9, 0xFF5CB8F0),
            2, art = 2,
        ),
        WidgetStyle(
            "forest", "Forest",
            p(0xFFEDF3EA, 0xFF1C2B1A, 0xFF5A6D55, 0xFF3E8E41),
            p(0xFF141F14, 0xFFE3EEDF, 0xFFA3B59E, 0xFF6CC070),
            1, art = 2,
        ),
        WidgetStyle(
            "sunset", "Sunset",
            p(0xFFFFF1E8, 0xFF3A1D12, 0xFF84594A, 0xFFF2682A),
            p(0xFF2A1812, 0xFFFFEDE3, 0xFFD1A592, 0xFFFF8A50),
            2, art = 2,
        ),
        WidgetStyle(
            "mono", "Mono",
            p(0xFFFFFFFF, 0xFF111111, 0xFF666666, 0xFF111111),
            p(0xFF000000, 0xFFFFFFFF, 0xFF9E9E9E, 0xFFFFFFFF),
            0,
        ),
    )

    fun all(custom: List<WidgetStyle>): List<WidgetStyle> = builtin + custom

    fun find(id: String, custom: List<WidgetStyle>): WidgetStyle =
        all(custom).firstOrNull { it.id == id } ?: builtin[0]

    /** "#RRGGBB" or "RRGGBB" to an opaque ARGB int, or null if it is not a valid color. */
    fun parseColor(text: String): Int? {
        val t = text.trim().let { if (it.startsWith("#")) it else "#$it" }
        if (t.length != 7) return null
        return try { Color.parseColor(t) } catch (e: IllegalArgumentException) { null }
    }

    private fun hex(c: Int): String = String.format("%08X", c)

    fun encode(s: WidgetStyle): String {
        val pal = s.light ?: return ""
        return listOf(
            s.id, s.name.replace("|", " ").replace("\n", " "),
            hex(pal.bg), hex(pal.fg), hex(pal.fg2), hex(pal.accent), s.radius.toString(),
        ).joinToString("|")
    }

    fun decode(line: String): WidgetStyle? {
        if (line.isBlank()) return null
        return try {
            val p = line.split("|")
            if (p.size != 7) return null
            fun c(i: Int) = java.lang.Long.parseLong(p[i], 16).toInt()
            WidgetStyle(
                p[0], p[1], Palette(c(2), c(3), c(4), c(5)), null,
                p[6].toInt().coerceIn(0, 2), art = 0, custom = true,
            )
        } catch (e: NumberFormatException) {
            null
        }
    }
}
