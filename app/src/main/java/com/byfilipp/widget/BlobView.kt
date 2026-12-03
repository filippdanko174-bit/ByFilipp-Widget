package com.byfilipp.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.view.View

/** Soft organic "drop" shapes drawn behind the settings screen, like in the reference design. */
class BlobView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    var color: Int = 0x33AA88FF
        set(v) { field = v; invalidate() }

    private fun blob(cx: Float, cy: Float, r: Float, k: FloatArray): Path {
        val n = k.size
        val pts = Array(n) { i ->
            val a = 2.0 * Math.PI * i / n
            PointF(cx + (r * k[i] * Math.cos(a)).toFloat(), cy + (r * k[i] * Math.sin(a)).toFloat())
        }
        fun mid(a: PointF, b: PointF) = PointF((a.x + b.x) / 2f, (a.y + b.y) / 2f)
        val path = Path()
        val s = mid(pts[n - 1], pts[0])
        path.moveTo(s.x, s.y)
        for (i in 0 until n) {
            val m = mid(pts[i], pts[(i + 1) % n])
            path.quadTo(pts[i].x, pts[i].y, m.x, m.y)
        }
        path.close()
        return path
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        paint.color = color
        canvas.drawPath(blob(0.05f * w, 0.06f * h, 0.55f * w, floatArrayOf(1.0f, 0.8f, 1.1f, 0.9f, 1.0f, 0.85f)), paint)
        paint.alpha = (Color_alpha(color) * 0.7f).toInt()
        canvas.drawPath(blob(1.02f * w, 0.5f * h, 0.42f * w, floatArrayOf(0.9f, 1.1f, 0.8f, 1.0f, 1.1f, 0.85f)), paint)
        paint.alpha = (Color_alpha(color) * 0.5f).toInt()
        canvas.drawPath(blob(0.0f, 0.86f * h, 0.38f * w, floatArrayOf(1.1f, 0.9f, 1.0f, 0.8f, 1.05f, 0.9f)), paint)
    }

    @Suppress("FunctionName")
    private fun Color_alpha(c: Int): Int = (c ushr 24) and 0xFF
}
