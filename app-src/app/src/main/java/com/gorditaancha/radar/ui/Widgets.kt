package com.gorditaancha.radar.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.View
import android.view.ViewGroup
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * El radar animado de la pantalla principal.
 * Cada punto es una oportunidad de las últimas 24 h, con el color de su prioridad:
 * las más nuevas brillan más. Cuando el radar está en pausa o sin acceso, se queda quieto.
 */
class RadarView(ctx: Context) : View(ctx) {

    data class Blip(val angle: Float, val radius: Float, val color: Int, val strength: Float)

    var blips: List<Blip> = emptyList()
        set(v) { field = v; invalidate() }

    /** Color principal del barrido: dorado si está activo, naranja en pausa, rojo sin acceso. */
    var tint: Int = Ui.GOLD
        set(v) { field = v; sweepShader = null; invalidate() }

    var running: Boolean = true
        set(v) { field = v; invalidate() }

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sweep = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 3f; strokeCap = Paint.Cap.ROUND }
    private var sweepShader: SweepGradient? = null
    private val m = Matrix()
    private var start = System.currentTimeMillis()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) w else MeasureSpec.getSize(heightMeasureSpec)
        val s = min(w, h)
        setMeasuredDimension(s, s)
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val r = min(cx, cy) - 4f
        if (r <= 0) return

        // fondo: vidrio oscuro con un leve brillo central
        fill.shader = RadialGradient(cx, cy, r, intArrayOf(Ui.alpha(tint, 0.10f), Color.parseColor("#0C0C0F")),
            null, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, fill)
        fill.shader = null

        // anillos y cruz
        ring.color = Ui.alpha(Ui.CHROME, 0.16f)
        for (i in 1..3) c.drawCircle(cx, cy, r * i / 3f, ring)
        c.drawLine(cx - r, cy, cx + r, cy, ring)
        c.drawLine(cx, cy - r, cx, cy + r, ring)
        ring.color = Ui.alpha(Ui.CHROME, 0.45f)
        c.drawCircle(cx, cy, r, ring)

        // barrido giratorio
        val t = (System.currentTimeMillis() - start) / 1000f
        val deg = if (running) (t * 90f) % 360f else 300f
        val sh = sweepShader ?: SweepGradient(cx, cy,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Ui.alpha(tint, 0.05f), Ui.alpha(tint, 0.55f)),
            floatArrayOf(0f, 0.70f, 0.85f, 1f)).also { sweepShader = it }
        m.setRotate(deg, cx, cy)
        sh.setLocalMatrix(m)
        sweep.shader = sh
        if (running) c.drawCircle(cx, cy, r, sweep)
        val rad = Math.toRadians(deg.toDouble())
        line.color = Ui.alpha(tint, if (running) 0.95f else 0.35f)
        c.drawLine(cx, cy, cx + (r * cos(rad)).toFloat(), cy + (r * sin(rad)).toFloat(), line)

        // puntos (oportunidades)
        for (b in blips) {
            val a = Math.toRadians(b.angle.toDouble())
            val x = cx + (r * b.radius * cos(a)).toFloat()
            val y = cy + (r * b.radius * sin(a)).toFloat()
            // brillan más justo después de que pasa el barrido
            var diff = (deg - b.angle) % 360f; if (diff < 0) diff += 360f
            val glow = if (running) (1f - diff / 360f) else 0.5f
            fill.color = Ui.alpha(b.color, (0.15f + 0.35f * glow) * b.strength)
            c.drawCircle(x, y, 9f + 7f * glow, fill)
            fill.color = Ui.alpha(b.color, 0.55f + 0.45f * b.strength)
            c.drawCircle(x, y, 6f, fill)
        }

        // centro
        fill.color = tint
        c.drawCircle(cx, cy, 5f, fill)

        if (running && isAttachedToWindow) postInvalidateOnAnimation()
    }
}

/** Contenedor que acomoda sus hijos en renglones (como las etiquetas de una web). */
class FlowLayout(ctx: Context, private val hGap: Int = Ui.dp(ctx, 6), private val vGap: Int = Ui.dp(ctx, 6)) : ViewGroup(ctx) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxW = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        var x = 0; var y = 0; var lineH = 0
        for (i in 0 until childCount) {
            val ch = getChildAt(i)
            if (ch.visibility == GONE) continue
            measureChild(ch, MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED)
            if (x > 0 && x + ch.measuredWidth > maxW) { x = 0; y += lineH + vGap; lineH = 0 }
            x += ch.measuredWidth + hGap
            lineH = maxOf(lineH, ch.measuredHeight)
        }
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), y + lineH + paddingTop + paddingBottom)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxW = r - l - paddingLeft - paddingRight
        var x = 0; var y = 0; var lineH = 0
        for (i in 0 until childCount) {
            val ch = getChildAt(i)
            if (ch.visibility == GONE) continue
            if (x > 0 && x + ch.measuredWidth > maxW) { x = 0; y += lineH + vGap; lineH = 0 }
            ch.layout(paddingLeft + x, paddingTop + y, paddingLeft + x + ch.measuredWidth, paddingTop + y + ch.measuredHeight)
            x += ch.measuredWidth + hGap
            lineH = maxOf(lineH, ch.measuredHeight)
        }
    }

    override fun generateDefaultLayoutParams() = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
}

/**
 * Tarjeta que se puede deslizar: hacia la izquierda descarta, hacia la derecha abre.
 * Debajo se ve qué va a pasar (rojo "Descartar" / dorado "Abrir"). Un toque normal sigue funcionando.
 */
class SwipeCard(ctx: Context, private val card: View, private val onLeft: () -> Unit, private val onRight: () -> Unit) :
    android.widget.FrameLayout(ctx) {

    private val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private val leftHint: android.widget.TextView
    private val rightHint: android.widget.TextView
    private val under: android.widget.FrameLayout

    init {
        under = android.widget.FrameLayout(ctx).apply { background = Ui.rounded(Ui.SURFACE, Ui.dpf(ctx, 18f)) }
        rightHint = Ui.text(ctx, "Abrir  ›", 14f, Ui.BG).apply {
            typeface = Ui.spartan(ctx, 700); gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(ctx, 24), 0, 0, 0)
        }
        leftHint = Ui.text(ctx, "✕  Descartar", 14f, Ui.TEXT).apply {
            typeface = Ui.spartan(ctx, 700); gravity = android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.END
            setPadding(0, 0, Ui.dp(ctx, 24), 0)
        }
        under.addView(rightHint, LayoutParams(-1, -1))
        under.addView(leftHint, LayoutParams(-1, -1))
        addView(under, LayoutParams(-1, -1))
        val lp = card.layoutParams as? android.widget.LinearLayout.LayoutParams
        layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = lp?.bottomMargin ?: Ui.dp(ctx, 10) }
        (card.layoutParams as? MarginLayoutParams)?.bottomMargin = 0
        addView(card, LayoutParams(-1, -2))
        under.visibility = INVISIBLE
    }

    override fun onInterceptTouchEvent(e: android.view.MotionEvent): Boolean {
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; dragging = false }
            android.view.MotionEvent.ACTION_MOVE -> {
                val dx = e.x - downX; val dy = e.y - downY
                if (!dragging && Math.abs(dx) > slop * 1.5f && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    dragging = true; parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
        }
        return dragging
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        val dx = e.x - downX
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_MOVE -> {
                if (!dragging) return true
                card.translationX = dx
                under.visibility = VISIBLE
                val goingRight = dx > 0
                under.background = Ui.rounded(if (goingRight) Ui.GOLD else Ui.RED, Ui.dpf(context, 18f))
                rightHint.visibility = if (goingRight) VISIBLE else GONE
                leftHint.visibility = if (goingRight) GONE else VISIBLE
                val p = (Math.abs(dx) / (width * 0.33f)).coerceAtMost(1f)
                (if (goingRight) rightHint else leftHint).apply { alpha = 0.4f + 0.6f * p; scaleX = 0.9f + 0.1f * p; scaleY = scaleX }
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                if (!dragging) return false
                dragging = false
                val done = e.actionMasked == android.view.MotionEvent.ACTION_UP && Math.abs(dx) > width * 0.33f
                when {
                    done && dx < 0 -> card.animate().translationX(-width.toFloat()).alpha(0f).setDuration(180).withEndAction { onLeft() }.start()
                    done && dx > 0 -> { snapBack(); onRight() }
                    else -> snapBack()
                }
            }
        }
        return true
    }

    private fun snapBack() {
        card.animate().translationX(0f).setDuration(220)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.4f))
            .withEndAction { under.visibility = INVISIBLE }.start()
    }

    /** Achica la tarjeta hasta desaparecer (después de descartar). */
    fun collapse(end: () -> Unit) {
        val h = height
        val a = android.animation.ValueAnimator.ofInt(h, 0).setDuration(200)
        a.addUpdateListener { layoutParams = layoutParams.apply { height = it.animatedValue as Int } }
        a.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) { end() }
        })
        a.start()
    }
}

/** Renglón para subir o bajar el peso de una palabra: "jnco   ▼  +10  ▲". Se guarda al instante. */
fun tunerRow(ctx: Context, term: String, note: String? = null, onChange: (Int) -> Unit = {}): View {
    val db = com.gorditaancha.radar.data.RadarDb.get(ctx)
    val row = Ui.row(ctx).apply { setPadding(0, Ui.dp(ctx, 6), 0, Ui.dp(ctx, 6)) }
    val col = android.widget.LinearLayout(ctx).apply {
        orientation = android.widget.LinearLayout.VERTICAL
        layoutParams = android.widget.LinearLayout.LayoutParams(0, -2, 1f)
    }
    col.addView(Ui.text(ctx, term, 15.5f, Ui.TEXT).apply { typeface = Ui.spartan(ctx, 600) })
    if (note != null) col.addView(Ui.text(ctx, note, 11.5f, Ui.MUTED))
    row.addView(col)
    val value = Ui.text(ctx, "", 14f, Ui.MUTED).apply {
        typeface = Ui.spartan(ctx, 700); gravity = android.view.Gravity.CENTER
        layoutParams = android.widget.LinearLayout.LayoutParams(Ui.dp(ctx, 52), -2)
    }
    fun show(v: Int) {
        value.text = when { v > 0 -> "+$v"; v < 0 -> "$v"; else -> "0" }
        value.setTextColor(when { v > 0 -> Ui.GREEN; v < 0 -> Ui.RED; else -> Ui.FAINT })
    }
    show(db.weight(term))
    fun btn(glyph: String, color: Int, delta: Int) = Ui.iconButton(ctx, glyph, 13f) {
        val v = db.nudge(term, delta)
        com.gorditaancha.radar.service.Radar.reload()
        show(v); onChange(v)
        value.scaleX = 1.3f; value.scaleY = 1.3f
        value.animate().scaleX(1f).scaleY(1f).setDuration(250).start()
    }.apply {
        setTextColor(color)
        layoutParams = android.widget.LinearLayout.LayoutParams(Ui.dp(ctx, 38), Ui.dp(ctx, 38))
    }
    row.addView(btn("▼", Ui.RED, -10))
    row.addView(value)
    row.addView(btn("▲", Ui.GREEN, 10))
    return row
}
