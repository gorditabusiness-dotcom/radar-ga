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
