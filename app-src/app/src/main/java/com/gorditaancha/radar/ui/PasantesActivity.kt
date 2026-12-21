package com.gorditaancha.radar.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.widget.LinearLayout
import com.gorditaancha.radar.data.ComprasDb
import com.gorditaancha.radar.engine.Pasante
import com.gorditaancha.radar.engine.Profit
import com.gorditaancha.radar.ui.ComprasUi.value

/** Pasantes y sus tarifas por tramos (1 prenda, hasta 5, hasta 20, lote grande). Los cortes se cambian. */
class PasantesActivity : Activity() {
    private lateinit var root: LinearLayout
    private val db by lazy { ComprasDb.get(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = Ui.column(this, 18)
        Ui.screen(this, Ui.scroll(this, root))
        render()
    }

    private fun render() {
        root.removeAllViews()
        root.addView(Ui.topBar(this, "PASANTES", "Cuánto cobra cada uno según el paquete"))
        val list = db.pasantes()
        if (list.isEmpty()) root.addView(Ui.card(this).apply {
            addView(Ui.text(context, "Cargá tu pasante con lo que cobra por paquete: una prenda sola, hasta 5, " +
                "hasta 20 y lote grande. Los cortes los podés cambiar.", 13.5f, Ui.MUTED))
        })
        list.forEach { p ->
            val c = Ui.card(this)
            c.addView(Ui.row(this).apply {
                addView(Ui.text(context, p.name, 17f, Ui.TEXT, true)); addView(Ui.grow(context))
                addView(Ui.chip(context, if (p.enBs) "cobra en Bs" else "cobra en $", Ui.CHROME))
            })
            val money = { v: Double -> if (v <= 0) "—" else if (p.enBs) Profit.bs(v) else Profit.ars(v) }
            c.addView(Ui.text(this, "1 prenda: ${money(p.p1)}\n2 a ${p.n2}: ${money(p.p2)}\n${p.n2 + 1} a ${p.n3}: ${money(p.p3)}\n" +
                "Más de ${p.n3}: ${money(p.p4)}", 13.5f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 8), 0, 0); setLineSpacing(0f, 1.3f) })
            Ui.clickable(c, Ui.dpf(this, 18f)) { edit(p) }
            root.addView(c)
        }
        root.addView(Ui.wideButton(this, "＋ Agregar pasante", primary = true) { edit(null) })
    }

    private fun edit(p: Pasante?) {
        val name = Ui.input(this, p?.name ?: "", "Nombre")
        var enBs = p?.enBs ?: true
        val p1 = ComprasUi.num(this, p?.p1?.takeIf { it > 0 }, "precio")
        val n2 = ComprasUi.num(this, (p?.n2 ?: 5).toDouble())
        val p2 = ComprasUi.num(this, p?.p2?.takeIf { it > 0 }, "precio")
        val n3 = ComprasUi.num(this, (p?.n3 ?: 20).toDouble())
        val p3 = ComprasUi.num(this, p?.p3?.takeIf { it > 0 }, "precio")
        val p4 = ComprasUi.num(this, p?.p4?.takeIf { it > 0 }, "precio")
        val cur = FlowLayout(this)
        fun renderCur() {
            cur.removeAllViews()
            cur.addView(Ui.filterChip(this, "Cobra en Bs", enBs) { enBs = true; renderCur() })
            cur.addView(Ui.filterChip(this, "Cobra en $", !enBs) { enBs = false; renderCur() })
        }
        renderCur()
        val box = Ui.column(this, 20).apply {
            addView(name); addView(cur); addView(Ui.spacer(context, 10))
            addView(ComprasUi.field(context, "1 prenda sola", p1))
            addView(ComprasUi.pair(context, ComprasUi.field(context, "Hasta (prendas)", n2, 1f), ComprasUi.field(context, "Cobra", p2, 1.4f, last = true)))
            addView(ComprasUi.pair(context, ComprasUi.field(context, "Hasta (prendas)", n3, 1f), ComprasUi.field(context, "Cobra", p3, 1.4f, last = true)))
            addView(ComprasUi.field(context, "Lote grande (más que eso)", p4))
            addView(Ui.text(context, "Si dejás un tramo vacío, usa el anterior.", 12f, Ui.FAINT))
        }
        val d = AlertDialog.Builder(this).setTitle(if (p == null) "Nuevo pasante" else "Editar pasante")
            .setView(Ui.scroll(this, box))
            .setPositiveButton("Guardar") { _, _ ->
                val nm = name.text.toString().trim().ifEmpty { "Pasante" }
                val a = (n2.value() ?: 5.0).toInt().coerceAtLeast(2)
                val b = (n3.value() ?: 20.0).toInt().coerceAtLeast(a + 1)
                db.savePasante(Pasante(p?.id ?: 0, nm, enBs, p1.value() ?: 0.0, p2.value() ?: 0.0, p3.value() ?: 0.0, p4.value() ?: 0.0, a, b))
                render()
            }.setNegativeButton("Cancelar", null)
        if (p != null) d.setNeutralButton("Borrar") { _, _ -> db.deletePasante(p.id); render() }
        d.show()
    }
}
