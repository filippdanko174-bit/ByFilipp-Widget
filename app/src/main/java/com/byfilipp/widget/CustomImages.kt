package com.byfilipp.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/**
 * Own pictures of a custom style: one picture per state of the widget (lesson, break, and so on).
 * The pictures are kept in the app's own folder, one PNG per state, so they survive restarts and are
 * removed together with the style. They are scaled down so they fit in a widget update.
 */
object CustomImages {
    /** The states a style can have a picture for, in the order they are shown in the editor. */
    val states: List<Pair<String, String>> = listOf(
        "lesson" to "Урок идёт",
        "break" to "Перемена",
        "before" to "До первого урока",
        "after" to "После уроков",
        "free" to "Нет уроков",
        "monday" to "Понедельник, новая неделя",
    )

    /** Pictures are scaled so that the longer side is at most this many pixels. */
    const val MAX_PX = 256

    private fun dir(ctx: Context, styleId: String): File =
        File(ctx.filesDir, "styles/$styleId").apply { mkdirs() }

    private fun file(ctx: Context, styleId: String, key: String): File =
        File(dir(ctx, styleId), "$key.png")

    fun has(ctx: Context, styleId: String, key: String): Boolean = file(ctx, styleId, key).exists()

    fun load(ctx: Context, styleId: String, key: String): Bitmap? {
        val f = file(ctx, styleId, key)
        return if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
    }

    fun save(ctx: Context, styleId: String, key: String, bmp: Bitmap) {
        FileOutputStream(file(ctx, styleId, key)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    fun remove(ctx: Context, styleId: String, key: String) {
        file(ctx, styleId, key).delete()
    }

    /** Removes all pictures of a style (when the style is deleted or its creation is cancelled). */
    fun deleteStyle(ctx: Context, styleId: String) {
        File(ctx.filesDir, "styles/$styleId").deleteRecursively()
    }

    /**
     * Reads a picture chosen in the gallery and scales it down. Two passes: first the size is read,
     * then the picture is decoded with a sample size that keeps it near [MAX_PX].
     */
    fun decodeScaled(ctx: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_PX && bounds.outHeight / (sample * 2) >= MAX_PX) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }
}
