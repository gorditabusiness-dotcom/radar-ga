package com.gorditaancha.radar.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Sistema de diseño de Radar GA: negro profundo, cromado y dorado.
 * Tipografías: Michroma (marca y etiquetas) y League Spartan (títulos y números).
 * Todo armado por código para no depender de librerías externas.
 */
object Ui {
    // --- paleta ---
    val BG = Color.parseColor("#0A0A0C")
    val SURFACE = Color.parseColor("#141418")
    val SURFACE_2 = Color.parseColor("#1C1C22")
    val BORDER = Color.parseColor("#2A2A32")
    val CARD = SURFACE
    val TEXT = Color.parseColor("#F1F1F3")
    val MUTED = Color.parseColor("#8E8E98")
    val FAINT = Color.parseColor("#5A5A64")
    val GOLD = Color.parseColor("#D8B65C")
    val GOLD_DEEP = Color.parseColor("#9C7A2A")
    val CHROME = Color.parseColor("#D9DDE3")
    val CHROME_DARK = Color.parseColor("#7D838C")
    val RED = Color.parseColor("#FF4D57")
    val ORANGE = Color.parseColor("#FF9F1C")
    val YELLOW = Color.parseColor("#E8D257")
    val GREEN = Color.parseColor("#3DDC97")

    // --- tipografías ---
    private var michroma: Typeface? = null
    private val spartan = HashMap<Int, Typeface>()

    /** Michroma: la letra "de marca", ancha y dosmilera. Para logo y etiquetas. */
    fun display(ctx: Context): Typeface = michroma ?: runCatching {
        Typeface.createFromAsset(ctx.assets, "fonts/Michroma-Regular.ttf")
    }.getOrDefault(Typeface.DEFAULT_BOLD).also { michroma = it }

    /** League Spartan con el peso pedido (100 a 900). Para títulos y números grandes. */
    fun spartan(ctx: Context, weight: Int = 700): Typeface = spartan.getOrPut(weight) {
        runCatching {
            Typeface.Builder(ctx.assets, "fonts/LeagueSpartan-VF.ttf")
                .setFontVariationSettings("'wght' $weight").build()
        }.getOrDefault(Typeface.DEFAULT_BOLD)
    }

    fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
    fun dpf(ctx: Context, v: Float) = v * ctx.resources.displayMetrics.density

    fun alpha(color: Int, a: Float) = Color.argb((a * 255).toInt(), Color.red(color), Color.green(color), Color.blue(color))

    // --- pantalla ---

    /** Pinta barras del sistema del color de fondo y pone el contenido. */
    fun screen(a: Activity, content: View) {
        a.window.statusBarColor = BG
        a.window.navigationBarColor = BG
        a.setContentView(content)
    }

    /** Barra superior de las pantallas secundarias: flecha para volver + título. */
    fun topBar(a: Activity, title: String, subtitle: String? = null): View {
        val bar = row(a).apply { setPadding(0, 0, 0, dp(a, 14)) }
        bar.addView(iconButton(a, "‹", 26f) { a.finish() })
        val col = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(a, 12), 0, 0, 0)
        }
        col.addView(chromeText(a, title, 18f))
        if (subtitle != null) col.addView(text(a, subtitle, 12f, MUTED))
        bar.addView(col)
        return bar
    }

    fun column(ctx: Context, pad: Int = 18) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(ctx, pad), dp(ctx, pad), dp(ctx, pad), dp(ctx, pad))
    }

    fun row(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    fun scroll(ctx: Context, child: View) = ScrollView(ctx).apply {
        setBackgroundColor(BG); isVerticalScrollBarEnabled = false; addView(child)
    }

    fun spacer(ctx: Context, h: Int) = View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, dp(ctx, h)) }
    fun grow(ctx: Context) = View(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }

    // --- texto ---

    fun text(ctx: Context, s: CharSequence, size: Float = 15f, color: Int = TEXT, bold: Boolean = false) = TextView(ctx).apply {
        text = s; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setLineSpacing(0f, 1.18f)
    }

    /** Texto con brillo cromado (degradé vertical plateado). */
    fun chromeText(ctx: Context, s: String, size: Float, font: Typeface = display(ctx)) = ChromeTextView(ctx).apply {
        text = s; textSize = size; typeface = font; letterSpacing = 0.08f
        setTextColor(CHROME)
    }

    /** Etiqueta chica en mayúsculas espaciadas (estilo panel de instrumentos). */
    fun label(ctx: Context, s: String, color: Int = MUTED, size: Float = 9.5f) = TextView(ctx).apply {
        text = s.uppercase(); textSize = size; setTextColor(color); typeface = display(ctx); letterSpacing = 0.18f
    }

    fun title(ctx: Context, s: String) = chromeText(ctx, s, 20f).apply { setPadding(0, 0, 0, dp(ctx, 10)) }

    fun sectionTitle(ctx: Context, s: String) = label(ctx, s, MUTED, 10f).apply {
        setPadding(dp(ctx, 2), dp(ctx, 18), 0, dp(ctx, 10))
    }

    // --- superficies ---

    fun rounded(color: Int, radius: Float, stroke: Int? = null, strokeW: Int = 2) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius; if (stroke != null) setStroke(strokeW, stroke)
    }

    fun gradient(colors: IntArray, radius: Float, orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TL_BR) =
        GradientDrawable(orientation, colors).apply { cornerRadius = radius }

    /** Agrega el efecto de "onda" al tocar, respetando la forma. */
    fun ripple(content: Drawable, radius: Float, color: Int = alpha(GOLD, 0.22f)) =
        RippleDrawable(ColorStateList.valueOf(color), content, rounded(Color.WHITE, radius))

    fun card(ctx: Context, pad: Int = 16) = column(ctx, pad).apply {
        background = rounded(SURFACE, dpf(ctx, 18f), BORDER, 1)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(ctx, 12) }
    }

    fun clickable(v: View, radius: Float, onClick: () -> Unit) {
        val bg = v.background ?: rounded(Color.TRANSPARENT, radius)
        v.background = ripple(bg, radius)
        v.isClickable = true
        press(v, 0.975f)
        v.setOnClickListener { onClick() }
    }

    /** Al tocar, el botón se hunde un poquito y vuelve con rebote (solo anima escala: barato). */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    fun press(v: View, scale: Float = 0.94f) {
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN ->
                    view.animate().scaleX(scale).scaleY(scale).setDuration(90).setInterpolator(DecelerateInterpolator()).start()
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(android.view.animation.OvershootInterpolator(3.2f)).start()
            }
            false
        }
    }

    /** Monto que cuenta hasta el valor nuevo ("$ 12.345"). */
    fun countMoney(tv: TextView, to: Double, fmt: (Double) -> String) {
        val from = (tv.getTag(R_MONEY) as? Double) ?: to
        tv.setTag(R_MONEY, to)
        if (Math.abs(from - to) < 0.5) { tv.text = fmt(to); return }
        (tv.getTag(R_ANIM) as? android.animation.ValueAnimator)?.cancel()
        android.animation.ValueAnimator.ofFloat(from.toFloat(), to.toFloat()).apply {
            duration = 280; interpolator = DecelerateInterpolator()
            addUpdateListener { tv.text = fmt((it.animatedValue as Float).toDouble()) }
            tv.setTag(R_ANIM, this); start()
        }
    }
    private val R_MONEY = 0x7f0f0001
    private val R_ANIM = 0x7f0f0002

    // --- botones ---

    fun button(ctx: Context, label: String, primary: Boolean = false, onClick: () -> Unit) = Button(ctx).apply {
        text = label; isAllCaps = false; textSize = 14f; stateListAnimator = null
        typeface = spartan(ctx, 600); letterSpacing = 0.02f
        minHeight = dp(ctx, 44); minimumHeight = dp(ctx, 44)
        val r = dpf(ctx, 22f)
        if (primary) {
            setTextColor(BG)
            background = ripple(gradient(intArrayOf(Color.parseColor("#F0D58A"), GOLD, GOLD_DEEP), r,
                GradientDrawable.Orientation.TOP_BOTTOM), r, alpha(Color.WHITE, 0.35f))
        } else {
            setTextColor(TEXT)
            background = ripple(rounded(SURFACE_2, r, BORDER, 2), r)
        }
        setPadding(dp(ctx, 18), dp(ctx, 8), dp(ctx, 18), dp(ctx, 8))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { rightMargin = dp(ctx, 8); bottomMargin = dp(ctx, 8) }
        press(this)
        setOnClickListener { if (primary) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); onClick() }
    }

    /** Botón ancho (ocupa toda la fila). */
    fun wideButton(ctx: Context, label: String, primary: Boolean = false, onClick: () -> Unit) = button(ctx, label, primary, onClick).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 50)).apply { bottomMargin = dp(ctx, 10) }
        textSize = 15f
    }

    fun iconButton(ctx: Context, glyph: String, size: Float = 18f, onClick: () -> Unit) = TextView(ctx).apply {
        text = glyph; textSize = size; setTextColor(CHROME); gravity = Gravity.CENTER
        includeFontPadding = false
        val s = dp(ctx, 42)
        layoutParams = LinearLayout.LayoutParams(s, s)
        background = ripple(rounded(SURFACE, s / 2f, BORDER, 2), s / 2f)
        press(this, 0.88f)
        setOnClickListener { onClick() }
    }

    /** Etiqueta tipo "píldora": prioridad, estado, palabra detectada. */
    fun chip(ctx: Context, s: String, color: Int, filled: Boolean = false, size: Float = 10.5f) = TextView(ctx).apply {
        text = s; textSize = size; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        typeface = spartan(ctx, 600); letterSpacing = 0.04f
        setTextColor(if (filled) BG else color)
        background = if (filled) rounded(color, dpf(ctx, 20f)) else rounded(alpha(color, 0.10f), dpf(ctx, 20f), alpha(color, 0.45f), 2)
        setPadding(dp(ctx, 9), dp(ctx, 3), dp(ctx, 9), dp(ctx, 3))
    }

    /** Chip seleccionable para filtros. */
    fun filterChip(ctx: Context, s: String, selected: Boolean, onClick: () -> Unit) = TextView(ctx).apply {
        text = s; textSize = 13f; typeface = spartan(ctx, if (selected) 700 else 500)
        setTextColor(if (selected) BG else TEXT)
        val r = dpf(ctx, 18f)
        background = ripple(if (selected) rounded(CHROME, r) else rounded(SURFACE, r, BORDER, 2), r)
        setPadding(dp(ctx, 14), dp(ctx, 7), dp(ctx, 14), dp(ctx, 7))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { rightMargin = dp(ctx, 8) }
        press(this, 0.92f)
        setOnClickListener { onClick() }
    }

    fun input(ctx: Context, value: String, hint: String = "", multiline: Boolean = false, number: Boolean = false) = EditText(ctx).apply {
        setText(value); this.hint = hint; setTextColor(TEXT); setHintTextColor(FAINT); textSize = 15f
        background = rounded(Color.parseColor("#101014"), dpf(ctx, 14f), BORDER, 2)
        setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12))
        inputType = when {
            number -> InputType.TYPE_CLASS_NUMBER
            multiline -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        if (multiline) { minLines = 3; gravity = Gravity.TOP or Gravity.START }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(ctx, 10) }
    }

    /** Foto con bordes redondeados. */
    fun photo(ctx: Context, bmp: android.graphics.Bitmap, heightDp: Int, radiusDp: Float = 14f) = android.widget.ImageView(ctx).apply {
        setImageBitmap(bmp); scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
        background = rounded(SURFACE_2, dpf(ctx, radiusDp))
        outlineProvider = android.view.ViewOutlineProvider.BACKGROUND; clipToOutline = true
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, heightDp))
    }

    fun wrapRow(ctx: Context, vararg views: View) = row(ctx).apply { views.forEach { addView(it) } }

    // --- prioridad ---

    fun priorityColor(p: String) = when (p) { "ALTA" -> RED; "MEDIA" -> ORANGE; else -> YELLOW }

    fun statusLabel(s: String) = when (s) {
        "INTERESA" -> "ME INTERESA"; "REVISADA" -> "VISTA"; "DESCARTADA" -> "DESCARTADA"; else -> "NUEVA"
    }

    fun statusColor(s: String) = when (s) { "INTERESA" -> GREEN; "DESCARTADA" -> FAINT; "REVISADA" -> MUTED; else -> GOLD }

    // --- tiempo ---

    /** "ahora", "hace 5 min", "hace 2 h", "ayer 18:40", "12/12 18:40". */
    fun ago(t: Long, now: Long = System.currentTimeMillis()): String {
        if (t <= 0) return "nunca"
        val d = now - t
        if (d < 60_000) return "ahora"
        if (d < 3_600_000) return "hace ${d / 60_000} min"
        val today = Calendar.getInstance().apply {
            timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val hm = SimpleDateFormat("HH:mm", Locale("es", "AR")).format(Date(t))
        return when {
            t >= today && d < 6 * 3_600_000 -> "hace ${d / 3_600_000} h"
            t >= today -> "hoy $hm"
            t >= today - 86_400_000 -> "ayer $hm"
            else -> SimpleDateFormat("dd/MM HH:mm", Locale("es", "AR")).format(Date(t))
        }
    }

    /** Número que cuenta hasta el valor nuevo, con un rebote chiquito. */
    fun countTo(tv: TextView, from: Int, to: Int) {
        tv.text = from.toString()
        android.animation.ValueAnimator.ofInt(from, to).apply {
            duration = 500; interpolator = DecelerateInterpolator()
            addUpdateListener { tv.text = (it.animatedValue as Int).toString() }
            start()
        }
        tv.scaleX = 1.25f; tv.scaleY = 1.25f
        tv.animate().scaleX(1f).scaleY(1f).setDuration(450).setInterpolator(android.view.animation.OvershootInterpolator(3f)).start()
    }

    /** Respiración suave (para íconos con algo pendiente). */
    fun breathe(v: View) {
        android.animation.ObjectAnimator.ofFloat(v, View.ALPHA, 1f, 0.35f).apply {
            duration = 1100; repeatMode = android.animation.ValueAnimator.REVERSE
            repeatCount = android.animation.ValueAnimator.INFINITE; start()
        }.also { stopOnDetach(v, it) }
    }

    /** Las animaciones infinitas se frenan cuando la vista sale de pantalla (para no gastar batería). */
    private fun stopOnDetach(v: View, a: android.animation.Animator) {
        v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) { if (!a.isStarted) a.start() }
            override fun onViewDetachedFromWindow(view: View) { a.cancel() }
        })
    }

    /** Latido (para llamar la atención cuando algo anda mal). */
    fun pulse(v: View) {
        android.animation.AnimatorSet().apply {
            playTogether(
                android.animation.ObjectAnimator.ofFloat(v, View.SCALE_X, 1f, 1.025f).apply {
                    repeatMode = android.animation.ValueAnimator.REVERSE; repeatCount = android.animation.ValueAnimator.INFINITE },
                android.animation.ObjectAnimator.ofFloat(v, View.SCALE_Y, 1f, 1.025f).apply {
                    repeatMode = android.animation.ValueAnimator.REVERSE; repeatCount = android.animation.ValueAnimator.INFINITE })
            duration = 700; start()
        }.also { stopOnDetach(v, it) }
    }

    /** Aparece creciendo con rebote. */
    fun popIn(v: View) {
        v.scaleX = 0.4f; v.scaleY = 0.4f; v.alpha = 0f
        v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(420)
            .setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).start()
    }

    /** Entrada suave de una vista (aparece subiendo un poquito). */
    fun enter(v: View, index: Int) {
        v.alpha = 0f; v.translationY = dpf(v.context, 14f)
        v.animate().alpha(if (v.tag == "dim") 0.45f else 1f).translationY(0f)
            .setStartDelay((index.coerceAtMost(8) * 35).toLong()).setDuration(260)
            .setInterpolator(DecelerateInterpolator()).start()
    }
}

/** TextView con relleno cromado: degradé plata con un brillo en el medio. Con [shimmer], un reflejo lo cruza cada tanto. */
class ChromeTextView(ctx: Context) : TextView(ctx) {
    var shimmer = false
    private var base: Shader? = null
    private var shine: LinearGradient? = null
    private val m = android.graphics.Matrix()
    private var startedAt = 0L

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        base = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(Color.parseColor("#FFFFFF"), Color.parseColor("#C9CED6"), Color.parseColor("#7D838C"),
                Color.parseColor("#E6E9ED")),
            floatArrayOf(0f, 0.45f, 0.55f, 1f), Shader.TileMode.CLAMP)
        shine = LinearGradient(0f, 0f, w * 0.35f, h.toFloat(),
            intArrayOf(Color.TRANSPARENT, Color.parseColor("#FFF6D9"), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        paint.shader = base
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        paint.shader = base
        super.onDraw(canvas)
        val s = shine ?: return
        if (!shimmer) return
        if (startedAt == 0L) startedAt = System.currentTimeMillis()
        // un reflejo de 1,2 s cada 4 s
        val t = ((System.currentTimeMillis() - startedAt) % 4000L) / 1200f
        if (t <= 1f) {
            m.setTranslate(-width * 0.4f + t * width * 1.5f, 0f)
            s.setLocalMatrix(m)
            paint.shader = android.graphics.ComposeShader(base!!, s, android.graphics.PorterDuff.Mode.SCREEN)
            super.onDraw(canvas)
            paint.shader = base
        }
        if (isAttachedToWindow) postInvalidateDelayed(if (t <= 1f) 16L else 300L)
    }
}
