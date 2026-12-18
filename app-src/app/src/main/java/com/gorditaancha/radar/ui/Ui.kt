package com.gorditaancha.radar.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Estilo de la app: negro, cromado y dorado. Layouts armados por código para no depender de librerías. */
object Ui {
    val BG = Color.parseColor("#0E0E10")
    val CARD = Color.parseColor("#1A1A1F")
    val TEXT = Color.parseColor("#EDEDED")
    val MUTED = Color.parseColor("#9A9AA2")
    val GOLD = Color.parseColor("#C9A94A")
    val CHROME = Color.parseColor("#C8CCD2")
    val RED = Color.parseColor("#E5484D")
    val ORANGE = Color.parseColor("#F5A524")
    val YELLOW = Color.parseColor("#D8C24A")

    fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun column(ctx: Context, pad: Int = 16) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(ctx, pad), dp(ctx, pad), dp(ctx, pad), dp(ctx, pad))
    }

    fun row(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    fun scroll(ctx: Context, child: View) = ScrollView(ctx).apply { setBackgroundColor(BG); addView(child) }

    fun text(ctx: Context, s: CharSequence, size: Float = 15f, color: Int = TEXT, bold: Boolean = false) = TextView(ctx).apply {
        text = s; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setLineSpacing(0f, 1.15f)
    }

    fun title(ctx: Context, s: String) = text(ctx, s, 22f, CHROME, true).apply {
        letterSpacing = 0.06f; setPadding(0, 0, 0, dp(ctx, 8))
    }

    fun rounded(color: Int, radius: Float, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius; if (stroke != null) setStroke(2, stroke)
    }

    fun card(ctx: Context) = column(ctx, 14).apply {
        background = rounded(CARD, dp(ctx, 14).toFloat())
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(ctx, 10) }
    }

    fun button(ctx: Context, label: String, primary: Boolean = false, onClick: () -> Unit) = Button(ctx).apply {
        text = label; isAllCaps = false; textSize = 14f
        setTextColor(if (primary) BG else TEXT)
        background = rounded(if (primary) GOLD else CARD, dp(ctx, 22).toFloat(), if (primary) null else Color.parseColor("#33343A"))
        setPadding(dp(ctx, 14), dp(ctx, 6), dp(ctx, 14), dp(ctx, 6))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { rightMargin = dp(ctx, 8); bottomMargin = dp(ctx, 8) }
        setOnClickListener { onClick() }
    }

    fun input(ctx: Context, value: String, hint: String = "", multiline: Boolean = false, number: Boolean = false) = EditText(ctx).apply {
        setText(value); this.hint = hint; setTextColor(TEXT); setHintTextColor(MUTED); textSize = 14f
        background = rounded(Color.parseColor("#141418"), dp(ctx, 10).toFloat(), Color.parseColor("#33343A"))
        setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10))
        inputType = when {
            number -> InputType.TYPE_CLASS_NUMBER
            multiline -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        if (multiline) { minLines = 3; gravity = Gravity.TOP or Gravity.START }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(ctx, 10) }
    }

    fun wrapRow(ctx: Context, vararg views: View) = row(ctx).apply {
        views.forEach { addView(it) }
    }

    fun priorityColor(p: String) = when (p) { "ALTA" -> RED; "MEDIA" -> ORANGE; else -> YELLOW }
}
