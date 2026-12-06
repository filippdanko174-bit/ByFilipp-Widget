package com.byfilipp.widget

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.color.MaterialColors

/**
 * Floating capsule navigation in the theme colors. A round highlight behind the selected item
 * slides to it with a small overshoot, and the pages slide sideways when the selection changes.
 * Attach the pages with [attachPages] (one view per item, in the same order as the labels).
 */
class FloatingNav(
    ctx: Context,
    labels: List<String>,
    icons: List<Int>,
    private val onSelect: (Int) -> Unit,
) : FrameLayout(ctx) {

    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    private val capsule = FrameLayout(ctx)
    private val indicator = View(ctx)
    private val row = LinearLayout(ctx)
    private val texts = ArrayList<TextView>()
    private val images = ArrayList<ImageView>()
    private val count = labels.size
    private var current = 0
    private var itemW = 0
    private val pad = dp(6)
    private var pages: List<View> = emptyList()

    private fun themeColor(attr: Int, fallback: Int): Int = MaterialColors.getColor(context, attr, fallback)

    init {
        // Capsule in the theme: surface color, slightly transparent, with a thin outline.
        val glass = GradientDrawable()
        glass.cornerRadius = dp(32).toFloat()
        val surface = themeColor(com.google.android.material.R.attr.colorSurfaceContainerHigh, 0xFFECE6F0.toInt())
        glass.setColor(setAlpha(surface, 235))
        glass.setStroke(dp(1), themeColor(com.google.android.material.R.attr.colorOutlineVariant, 0x33000000))
        capsule.background = glass
        capsule.setPadding(pad, pad, pad, pad)
        addView(capsule, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Round highlight behind the selected item, in the theme's container color.
        val hl = GradientDrawable()
        hl.cornerRadius = dp(28).toFloat()
        hl.setColor(themeColor(com.google.android.material.R.attr.colorPrimaryContainer, 0xFFEADDFF.toInt()))
        indicator.background = hl
        capsule.addView(indicator, FrameLayout.LayoutParams(0, dp(56), Gravity.START or Gravity.CENTER_VERTICAL))

        row.orientation = LinearLayout.HORIZONTAL
        capsule.addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        for (i in 0 until count) {
            val item = LinearLayout(ctx)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER
            item.setPadding(0, dp(6), 0, dp(6))
            val img = ImageView(ctx)
            img.setImageResource(icons[i])
            item.addView(img, LinearLayout.LayoutParams(dp(24), dp(24)))
            val tv = TextView(ctx)
            tv.text = labels[i]
            tv.textSize = 12f
            tv.gravity = Gravity.CENTER
            item.addView(tv)
            item.setOnClickListener { select(i, true) }
            row.addView(item, LinearLayout.LayoutParams(0, dp(64), 1f))
            texts.add(tv)
            images.add(img)
        }
        paint(0)

        // Size the highlight once the capsule has its real width.
        viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                if (capsule.width == 0) return
                viewTreeObserver.removeOnGlobalLayoutListener(this)
                itemW = (capsule.width - pad * 2) / count
                indicator.layoutParams = FrameLayout.LayoutParams(itemW, dp(56), Gravity.START or Gravity.CENTER_VERTICAL)
                indicator.translationX = (current * itemW).toFloat()
            }
        })
    }

    /** Pages to switch between: one view per item. The first one is shown, the rest are hidden. */
    fun attachPages(list: List<View>) {
        pages = list
        for ((i, p) in list.withIndex()) {
            p.visibility = if (i == current) View.VISIBLE else View.GONE
            p.translationX = 0f
            p.alpha = 1f
        }
    }

    /** Colors the selected item with the primary color, the others with the muted one. */
    private fun paint(index: Int) {
        val active = themeColor(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt())
        val idle = themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())
        for (i in 0 until count) {
            val c = if (i == index) active else idle
            texts[i].setTextColor(c)
            images[i].setColorFilter(c)
        }
    }

    /** Moves the highlight and slides the page to [index]; [animate] turns the motion on. */
    fun select(index: Int, animate: Boolean) {
        if (index !in 0 until count) return
        if (index == current && itemW != 0) {
            onSelect(index)
            return
        }
        val from = current
        current = index
        paint(index)
        moveIndicator(index, animate)
        slidePages(from, index, animate)
        onSelect(index)
    }

    private fun moveIndicator(index: Int, animate: Boolean) {
        // The highlight sits inside the capsule padding already, so the shift is only the item offset.
        val target = (index * itemW).toFloat()
        if (animate && itemW != 0) {
            indicator.animate().cancel()
            indicator.animate().translationX(target).setDuration(380)
                .setInterpolator(OvershootInterpolator(0.8f)).start()
        } else {
            indicator.translationX = target
        }
    }

    /** The old page leaves to one side, the new one comes in from the other side. */
    private fun slidePages(from: Int, to: Int, animate: Boolean) {
        if (pages.isEmpty() || from == to) return
        val out = pages.getOrNull(from) ?: return
        val inn = pages.getOrNull(to) ?: return
        val w = if (out.width > 0) out.width.toFloat() else resources.displayMetrics.widthPixels.toFloat()
        val dir = if (to > from) 1f else -1f
        if (!animate) {
            out.visibility = View.GONE
            inn.visibility = View.VISIBLE
            inn.translationX = 0f
            inn.alpha = 1f
            return
        }
        out.animate().cancel()
        inn.animate().cancel()
        out.animate().translationX(-dir * w).alpha(0f).setDuration(260)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                out.visibility = View.GONE
                out.translationX = 0f
                out.alpha = 1f
            }
            .start()
        inn.translationX = dir * w
        inn.alpha = 0f
        inn.visibility = View.VISIBLE
        inn.animate().translationX(0f).alpha(1f).setDuration(320)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun setAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
}
