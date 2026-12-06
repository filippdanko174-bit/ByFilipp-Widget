package com.byfilipp.widget

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.color.MaterialColors

/**
 * Floating glass capsule navigation: labels with icons, and a round highlight behind the
 * selected item that slides to the next item with a small overshoot.
 * The glass is an approximation: a translucent fill, a soft highlight and a thin edge.
 */
class FloatingNav(
    ctx: Context,
    labels: List<String>,
    icons: List<Int>,
    private val onSelect: (Int) -> Unit,
) : FrameLayout(ctx) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    private val capsule = FrameLayout(ctx)
    private val indicator = View(ctx)
    private val row = LinearLayout(ctx)
    private val items = ArrayList<LinearLayout>()
    private val texts = ArrayList<TextView>()
    private val images = ArrayList<ImageView>()
    private val count = labels.size
    private var current = 0
    private var itemW = 0
    private val pad = dp(6)

    private fun color(attr: Int, fallback: Int) = MaterialColors.getColor(ctx, attr, fallback)

    init {
        // Glass capsule: translucent fill, thin light edge.
        val glass = GradientDrawable()
        glass.cornerRadius = dp(32).toFloat()
        glass.setColor(Color.argb(150, 255, 255, 255))
        glass.setStroke(dp(1), Color.argb(110, 255, 255, 255))
        capsule.background = glass
        capsule.setPadding(pad, pad, pad, pad)
        addView(capsule, LayoutParams(MATCH, WRAP))

        // Round highlight behind the selected item.
        val hl = GradientDrawable()
        hl.cornerRadius = dp(28).toFloat()
        hl.setColor(color(com.google.android.material.R.attr.colorPrimaryContainer, 0xFFEADDFF.toInt()))
        indicator.background = hl
        capsule.addView(indicator, LayoutParams(0, dp(56), Gravity.START or Gravity.CENTER_VERTICAL))

        row.orientation = LinearLayout.HORIZONTAL
        capsule.addView(row, LayoutParams(MATCH, WRAP))

        val active = color(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt())
        val idle = color(com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())
        for (i in 0 until count) {
            val item = LinearLayout(ctx)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER
            item.setPadding(0, dp(6), 0, dp(6))
            val img = ImageView(ctx)
            img.setImageResource(icons[i])
            img.setColorFilter(idle)
            item.addView(img, LinearLayout.LayoutParams(dp(24), dp(24)))
            val tv = TextView(ctx)
            tv.text = labels[i]
            tv.textSize = 12f
            tv.setTextColor(idle)
            tv.gravity = Gravity.CENTER
            item.addView(tv)
            item.setOnClickListener { select(i, true) }
            row.addView(item, LinearLayout.LayoutParams(0, dp(64), 1f))
            items.add(item)
            texts.add(tv)
            images.add(img)
        }
        paint(0, active, idle)

        // Size the highlight once the capsule has its real width.
        viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                if (capsule.width == 0) return
                viewTreeObserver.removeOnGlobalLayoutListener(this)
                itemW = (capsule.width - pad * 2) / count
                indicator.layoutParams = FrameLayout.LayoutParams(itemW, dp(56), Gravity.START or Gravity.CENTER_VERTICAL)
                indicator.translationX = (pad + current * itemW).toFloat()
            }
        })
    }

    private fun paint(index: Int, active: Int, idle: Int) {
        for (i in 0 until count) {
            val c = if (i == index) active else idle
            texts[i].setTextColor(c)
            images[i].setColorFilter(c)
        }
    }

    /** Moves the highlight to [index]; [animate] slides it with a small overshoot. */
    fun select(index: Int, animate: Boolean) {
        if (index !in 0 until count || index == current && itemW != 0) {
            onSelect(index)
            return
        }
        current = index
        val active = color(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt())
        val idle = color(com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())
        paint(index, active, idle)
        val target = (pad + index * itemW).toFloat()
        if (animate && itemW != 0) {
            ObjectAnimator.ofFloat(indicator, "translationX", indicator.translationX, target).apply {
                duration = 380
                interpolator = OvershootInterpolator(0.8f)
                start()
            }
        } else {
            indicator.translationX = target
        }
        onSelect(index)
    }

    private fun color(attr: Int, fallback: Int) = MaterialColors.getColor(context, attr, fallback)

    companion object {
        private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
