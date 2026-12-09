package com.byfilipp.widget

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/**
 * Creates a custom style: a name, four colours with a live preview, the corner radius, and a picture
 * for each state of the widget. Opened from the app icon's long-press menu ("Создать стиль").
 * Nothing is kept unless "Сохранить стиль" is pressed; pictures of a cancelled style are removed.
 */
class StyleEditorActivity : AppCompatActivity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private lateinit var store: Store
    private val styleId = "c${System.currentTimeMillis()}"
    private var saved = false

    private lateinit var nameField: TextInputLayout
    private lateinit var bgField: TextInputLayout
    private lateinit var fgField: TextInputLayout
    private lateinit var fg2Field: TextInputLayout
    private lateinit var accentField: TextInputLayout
    private var radius = 2

    private val previews = HashMap<String, ImageView>()
    private var pendingKey = ""
    private lateinit var previewBox: LinearLayout
    private lateinit var previewLesson: TextView
    private lateinit var previewSub: TextView
    private lateinit var previewBar: View

    /** Opens the gallery; the chosen picture goes to the state that was asked for. */
    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val key = pendingKey
        pendingKey = ""
        if (uri != null && key.isNotEmpty()) onPicked(key, uri)
    }

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun themeColor(attr: Int, fallback: Int): Int = MaterialColors.getColor(this, attr, fallback)

    private fun primary() = themeColor(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt())
    private fun container() =
        themeColor(com.google.android.material.R.attr.colorSurfaceContainer, 0xFFF3EDF7.toInt())
    private fun variant() =
        themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)

        val scroll = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(px(16), px(40), px(16), px(24))
        scroll.addView(col, ViewGroup.LayoutParams(MATCH, WRAP))

        val title = TextView(this).apply {
            text = "Свой стиль"
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(primary())
            setPadding(px(8), 0, 0, px(8))
        }
        col.addView(title)

        // Name, colours, radius.
        val look = cardText(col, "Цвета и форма")
        nameField = field("Название", "Мой стиль")
        bgField = field("Фон", "#FAF9F5")
        fgField = field("Основной текст", "#141413")
        fg2Field = field("Второй текст", "#5E5D59")
        accentField = field("Акцент (полоска, заголовок)", "#D97757")
        for (f in listOf(nameField, bgField, fgField, fg2Field, accentField)) {
            look.addView(f, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(8) })
        }
        buildPreview(look)
        for (f in listOf(bgField, fgField, fg2Field, accentField)) {
            f.editText?.doAfterTextChanged { updatePreview() }
        }
        caption(look, "Скругление углов")
        look.addView(radiusRow(), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(6) })

        // A picture for each state.
        val pics = cardText(col, "Картинки")
        pics.addView(hintText("Картинка показывается на виджете в этом состоянии. Если не выбрать, " +
            "будет стандартный краб."))
        for ((key, label) in CustomImages.states) {
            pics.addView(pictureRow(key, label), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(10) })
        }

        // Buttons.
        val save = MaterialButton(this).apply {
            text = "Сохранить стиль"
            cornerRadius = px(28)
            setOnClickListener { saveStyle() }
        }
        col.addView(save, LinearLayout.LayoutParams(MATCH, px(56)).apply { topMargin = px(16) })
        val cancel = MaterialButton(this).apply {
            text = "Отмена"
            cornerRadius = px(28)
            setOnClickListener { finish() }
        }
        col.addView(cancel, LinearLayout.LayoutParams(MATCH, px(52)).apply { topMargin = px(8) })

        val frame = FrameLayout(this)
        frame.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(frame)
        updatePreview()
    }

    /** Leaving without saving removes the pictures that were already chosen. */
    override fun onDestroy() {
        if (!saved && isFinishing) CustomImages.deleteStyle(this, styleId)
        super.onDestroy()
    }

    private fun field(hintText: String, value: String): TextInputLayout {
        val til = TextInputLayout(this)
        til.hint = hintText
        val r = px(16).toFloat()
        til.setBoxCornerRadii(r, r, r, r)
        val et = TextInputEditText(til.context)
        et.setText(value)
        til.addView(et)
        return til
    }

    private fun fieldText(til: TextInputLayout): String = til.editText?.text?.toString().orEmpty().trim()

    private fun cardText(parent: LinearLayout, titleText: String): LinearLayout {
        val mc = MaterialCardView(this)
        mc.radius = px(28).toFloat()
        mc.cardElevation = 0f
        mc.strokeWidth = 0
        mc.setCardBackgroundColor(container())
        mc.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(12) }
        val inner = LinearLayout(this)
        inner.orientation = LinearLayout.VERTICAL
        inner.setPadding(px(20), px(18), px(20), px(20))
        inner.addView(TextView(this).apply {
            text = titleText
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(primary())
            setPadding(0, 0, 0, px(8))
        })
        mc.addView(inner, ViewGroup.LayoutParams(MATCH, WRAP))
        parent.addView(mc)
        return inner
    }

    private fun caption(parent: LinearLayout, text: String) {
        parent.addView(TextView(this).apply {
            this.text = text
            textSize = 14f
            setTextColor(variant())
            setPadding(0, px(12), 0, px(2))
        })
    }

    private fun hintText(text: String) = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(variant())
        setPadding(0, 0, 0, px(4))
    }

    /** A small sample of the style: how the background, texts and accent look together. */
    private fun buildPreview(parent: LinearLayout) {
        previewBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(14), px(16), px(14))
        }
        previewBar = View(this)
        previewLesson = TextView(this).apply { textSize = 22f; typeface = Typeface.DEFAULT_BOLD }
        previewSub = TextView(this).apply { textSize = 14f }
        previewBox.addView(previewBar, LinearLayout.LayoutParams(px(56), px(6)))
        previewBox.addView(previewLesson, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = px(8) })
        previewBox.addView(previewSub, LinearLayout.LayoutParams(WRAP, WRAP))
        parent.addView(previewBox, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(12) })
    }

    /** Repaints the sample with the colours typed in. Unknown colours keep the last good ones. */
    private fun updatePreview() {
        val bg = Styles.parseColor(fieldText(bgField)) ?: 0xFFFAF9F5.toInt()
        val fg = Styles.parseColor(fieldText(fgField)) ?: 0xFF141413.toInt()
        val fg2 = Styles.parseColor(fieldText(fg2Field)) ?: 0xFF5E5D59.toInt()
        val ac = Styles.parseColor(fieldText(accentField)) ?: 0xFFD97757.toInt()
        val r = when (radius) { 0 -> 8f; 1 -> 16f; else -> 28f }
        previewBox.background = GradientDrawable().apply { setColor(bg); cornerRadius = px(r.toInt()).toFloat() }
        previewBar.setBackgroundColor(ac)
        previewLesson.setTextColor(fg)
        previewLesson.text = "Урок 3 · Физика"
        previewSub.setTextColor(fg2)
        previewSub.text = "09:00–09:45 · Иванова А."
    }

    /** Three radius choices, shown as a segmented row. */
    private fun radiusRow(): MaterialButtonToggleGroup {
        val g = MaterialButtonToggleGroup(this)
        g.isSingleSelection = true
        g.isSelectionRequired = true
        val labels = listOf("Малый", "Средний", "Большой")
        val ids = labels.map { label ->
            MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                id = View.generateViewId()
                text = label
                g.addView(this, LinearLayout.LayoutParams(0, WRAP, 1f))
            }.id
        }
        g.check(ids[radius])
        g.addOnButtonCheckedListener { _, id, checked ->
            if (checked) {
                radius = ids.indexOf(id).coerceAtLeast(0)
                updatePreview()
            }
        }
        return g
    }

    /** One state: its name, a small preview of the picture, and buttons to choose or remove it. */
    private fun pictureRow(key: String, label: String): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val pic = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.argb(30, 0, 0, 0))
        }
        CustomImages.load(this, styleId, key)?.let { pic.setImageBitmap(it) }
        previews[key] = pic
        row.addView(pic, LinearLayout.LayoutParams(px(64), px(64)).apply { marginEnd = px(12) })

        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply {
            text = label
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
        })
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val choose = MaterialButton(this).apply {
            text = "Выбрать"
            cornerRadius = px(20)
            setOnClickListener {
                pendingKey = key
                picker.launch("image/*")
            }
        }
        val remove = MaterialButton(this).apply {
            text = "Убрать"
            cornerRadius = px(20)
            setOnClickListener {
                CustomImages.remove(this@StyleEditorActivity, styleId, key)
                pic.setImageDrawable(null)
            }
        }
        buttons.addView(choose, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = px(6) })
        buttons.addView(remove, LinearLayout.LayoutParams(0, WRAP, 1f))
        texts.addView(buttons)
        row.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
        return row
    }

    private fun onPicked(key: String, uri: android.net.Uri) {
        val bmp = CustomImages.decodeScaled(this, uri)
        if (bmp == null) {
            Toast.makeText(this, "Не удалось открыть картинку", Toast.LENGTH_LONG).show()
            return
        }
        CustomImages.save(this, styleId, key, bmp)
        previews[key]?.setImageBitmap(bmp)
    }

    private fun saveStyle() {
        val bg = Styles.parseColor(fieldText(bgField))
        val fg = Styles.parseColor(fieldText(fgField))
        val fg2 = Styles.parseColor(fieldText(fg2Field))
        val ac = Styles.parseColor(fieldText(accentField))
        if (bg == null || fg == null || fg2 == null || ac == null) {
            Toast.makeText(this, "Цвет указан неверно. Пример: #D97757", Toast.LENGTH_LONG).show()
            return
        }
        val name = fieldText(nameField).ifEmpty { "Мой стиль" }
        val style = WidgetStyle(styleId, name, Palette(bg, fg, fg2, ac), null, radius, custom = true)
        store.saveCustomStyles(store.customStyles() + style)
        ScheduleWidget.updateAll(this)
        saved = true
        Toast.makeText(this, "Стиль «$name» сохранён", Toast.LENGTH_LONG).show()
        finish()
    }
}
