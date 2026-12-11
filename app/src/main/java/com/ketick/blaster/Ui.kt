package com.ketick.blaster

import android.app.Activity
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Pembantu kecil untuk bina skrin ringkas tanpa fail XML. */
class Form(private val act: Activity) {
    private val pad = (16 * act.resources.displayMetrics.density).toInt()
    val root = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(pad, pad, pad, pad)
    }
    val scroll = ScrollView(act).apply { addView(root) }

    fun <T : View> add(v: T): T {
        root.addView(v, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        return v
    }

    fun head(s: String) = add(TextView(act).apply {
        text = s.uppercase()
        textSize = 13f
        alpha = 0.7f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, pad, 0, pad / 3)
    })

    fun note(s: String) = add(TextView(act).apply { text = s; textSize = 12f })

    fun input(hint: String, multi: Boolean = false, number: Boolean = false) = add(EditText(act).apply {
        this.hint = hint
        inputType = when {
            number -> InputType.TYPE_CLASS_PHONE
            multi -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            else -> InputType.TYPE_CLASS_TEXT
        }
        if (multi) { minLines = 4; gravity = android.view.Gravity.TOP }
    })

    fun button(s: String, onClick: () -> Unit) = add(Button(act).apply {
        text = s
        setOnClickListener { onClick() }
    })
}
