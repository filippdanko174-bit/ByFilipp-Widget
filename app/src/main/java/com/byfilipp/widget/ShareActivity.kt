package com.byfilipp.widget

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/**
 * Opened from the app icon's long-press menu ("Расписание"). It draws the week's schedule picture,
 * saves it in the cache folder and opens the system share sheet. It has no screen of its own.
 */
class ShareActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val bmp: Bitmap = ScheduleImage.render(this)
            val dir = File(cacheDir, "share").apply { mkdirs() }
            val file = File(dir, "schedule.png")
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND)
                .setType("image/png")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(send, "Поделиться расписанием"))
        } catch (e: Exception) {
            Toast.makeText(this, "Не удалось сделать картинку: ${e.message}", Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
