package com.gorditaancha.radar.ui

import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import com.gorditaancha.radar.engine.CalcResult
import com.gorditaancha.radar.engine.Profit

/** Piezas de pantalla que comparten la calculadora y el panel de compras. */
object ComprasUi {

    fun num(ctx: Context, value: Double?, hint: String = ""): EditText =
        Ui.input(ctx, value?.let { fmtNum(it) } ?: "", hint).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789.,")
        }

    fun fmtNum(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString().replace('.', ',')

    fun EditText.value(): Double? = Profit.num(text.toString())

    fun onChange(vararg fields: EditText, f: () -> Unit) = fields.forEach {
        it.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = f()
        })
    }

    /** Campo con su etiqueta arriba; weight > 0 para ponerlo en fila. */
    fun field(ctx: Context, label: String, v: View, weight: Float = 0f, last: Boolean = false): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = if (weight > 0) LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
                .apply { if (!last) rightMargin = Ui.dp(ctx, 10) }
            else LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            addView(Ui.label(ctx, label).apply { setPadding(Ui.dp(ctx, 4), 0, 0, Ui.dp(ctx, 6)) })
            addView(v)
        }

    fun pair(ctx: Context, a: View, b: View) = Ui.row(ctx).apply {
        gravity = Gravity.TOP
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        addView(a); addView(b)
    }

    /** Botones de cambio (0,0055 ... 0,0080) + "otro"; el elegido queda marcado. */
    fun rateChips(ctx: Context, current: () -> Double, onPick: (Double) -> Unit): FlowLayout {
        val flow = FlowLayout(ctx)
        fun render() {
            flow.removeAllViews()
            val cur = current()
            Profit.RATES.forEach { r ->
                flow.addView(Ui.filterChip(ctx, Profit.rate(r), Math.abs(r - cur) < 1e-7) { onPick(r); render() })
            }
            val custom = Profit.RATES.none { Math.abs(it - cur) < 1e-7 }
            flow.addView(Ui.filterChip(ctx, if (custom) "✎ ${Profit.rate(cur)}" else "✎ Otro", custom) {
                val input = num(ctx, cur, "0,0065")
                android.app.AlertDialog.Builder(ctx).setTitle("Cambio (Bs ÷ ?)").setView(LinearLayout(ctx).apply {
                    setPadding(Ui.dp(ctx, 20), Ui.dp(ctx, 8), Ui.dp(ctx, 20), 0); addView(input)
                }).setPositiveButton("Usar") { _, _ -> input.value()?.takeIf { it in 0.0001..1.0 }?.let { onPick(it); render() } }
                    .setNegativeButton("Cancelar", null).show()
            })
        }
        render()
        flow.tag = Runnable { render() }
        return flow
    }

    /** Tarjeta de resultado: costo real, ganancia, escenarios de rebaja y precio piso. */
    fun result(ctx: Context, r: CalcResult, venta: Double, rate: Double): View {
        val c = Ui.card(ctx, 18).apply {
            background = Ui.rounded(Ui.SURFACE_2, Ui.dpf(ctx, 18f), Ui.alpha(Ui.GOLD, 0.45f), 2)
        }
        c.addView(Ui.label(ctx, "Costo real por prenda", Ui.GOLD))
        c.addView(Ui.text(ctx, Profit.ars(r.costoArs), 30f, Ui.TEXT).apply { typeface = Ui.spartan(ctx, 700) })
        c.addView(Ui.text(ctx, "Prenda ${Profit.ars(r.prendaArs)} · guía, pasante y envío ${Profit.ars(r.compartidoArs)}" +
            " · ${Profit.oneBs(rate)}", 12f, Ui.MUTED))
        if (venta > 0) {
            c.addView(Ui.spacer(ctx, 14))
            val color = if (r.ganancia >= 0) Ui.GREEN else Ui.RED
            c.addView(Ui.row(ctx).apply {
                addView(Ui.label(ctx, "Ganancia vendiéndola a ${Profit.ars(venta)}"))
                addView(Ui.grow(ctx))
            })
            c.addView(Ui.row(ctx).apply {
                addView(Ui.text(ctx, Profit.ars(r.ganancia), 26f, color).apply { typeface = Ui.spartan(ctx, 700) })
                addView(Ui.text(ctx, "  ${r.margenPct}% sobre lo que pusiste", 13f, Ui.MUTED))
            })
            r.escenarios.forEach { s ->
                val sc = if (s.ganancia >= 0) Ui.TEXT else Ui.RED
                c.addView(Ui.row(ctx).apply {
                    setPadding(0, Ui.dp(ctx, 8), 0, 0)
                    addView(Ui.chip(ctx, "−${s.rebajaPct}%", Ui.ORANGE, size = 11f))
                    addView(Ui.text(ctx, "  a ${Profit.ars(s.precio)}", 14f, Ui.MUTED))
                    addView(Ui.grow(ctx))
                    addView(Ui.text(ctx, "${Profit.ars(s.ganancia)}  (${s.margenPct}%)", 14f, sc).apply { typeface = Ui.spartan(ctx, 600) })
                })
            }
            c.addView(Ui.row(ctx).apply {
                setPadding(0, Ui.dp(ctx, 12), 0, 0)
                addView(Ui.text(ctx, "Precio piso (debajo perdés)", 13f, Ui.MUTED))
                addView(Ui.grow(ctx))
                addView(Ui.text(ctx, Profit.ars(r.piso), 14f, Ui.RED).apply { typeface = Ui.spartan(ctx, 700) })
            })
        }
        return c
    }
}
