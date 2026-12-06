package com.byfilipp.widget

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/** Editor for the after-school reminders shown on the widget: one task per line. */
class ReminderActivity : AppCompatActivity() {

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(px(20), px(24), px(20), px(20))

        val title = TextView(this)
        title.text = "Напоминания после школы"
        title.textSize = 22f
        title.typeface = Typeface.DEFAULT_BOLD
        col.addView(title)

        val hint = TextView(this)
        hint.text = "Что нужно сделать или исправить. Одна задача в строке. " +
            "На виджете показываются после уроков."
        hint.textSize = 14f
        hint.setTextColor(Color.GRAY)
        hint.setPadding(0, px(6), 0, px(12))
        col.addView(hint)

        val field = EditText(this)
        field.setText(Reminders.load(this).joinToString("\n"))
        field.minLines = 8
        field.gravity = Gravity.TOP
        field.hint = "Например: сделать математику стр. 45"
        field.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        col.addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val save = Button(this)
        save.text = "Сохранить"
        save.setOnClickListener {
            Reminders.save(this, field.text.toString().lines())
            ScheduleWidget.updateAll(this)
            Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show()
            finish()
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = px(14)
        col.addView(save, lp)

        setContentView(col)
    }
}
