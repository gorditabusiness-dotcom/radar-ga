package com.gorditaancha.radar.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import com.gorditaancha.radar.data.ComprasDb
import com.gorditaancha.radar.data.ComprasPrefs
import com.gorditaancha.radar.data.Paquete
import com.gorditaancha.radar.data.totals
import com.gorditaancha.radar.engine.Profit
import com.gorditaancha.radar.ui.ComprasUi.value
import java.util.Calendar

/** Panel de compras del pilchero: paquetes en curso, plata invertida, ganancia estimada y real. */
class ComprasActivity : Activity() {
    private lateinit var root: LinearLayout
    private val db by lazy { ComprasDb.get(this) }
    private val prefs by lazy { ComprasPrefs(this) }
    private var showAll = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = Ui.column(this, 18)
        Ui.screen(this, Ui.scroll(this, root))
    }

    override fun onResume() { super.onResume(); render() }

    private fun render() {
        root.removeAllViews()
        root.addView(Ui.topBar(this, "COMPRAS", "Tu panel de pilchero"))
        val paqs = db.paquetes()
        val monthStart = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis
        val tot = paqs.associate { it.id to db.totals(it, prefs) }
        val month = paqs.map { db.totals(it, prefs, monthStart) }
        val activos = paqs.filter { it.status == "ARMANDO" || it.status == "ENVIADO" || it.status == "PROBLEMA" }

        root.addView(Ui.card(this, 18).apply {
            background = Ui.rounded(Ui.SURFACE_2, Ui.dpf(context, 18f), Ui.alpha(Ui.GOLD, 0.45f), 2)
            addView(Ui.row(context).apply {
                addView(stat("En camino", "${activos.size} paq · ${activos.sumOf { tot[it.id]!!.prendas }} prendas", Ui.TEXT))
                addView(stat("En stock", "${tot.values.sumOf { it.stock }} prendas", Ui.TEXT))
            })
            addView(Ui.spacer(context, 12))
            addView(Ui.row(context).apply {
                addView(stat("Plata en prendas sin vender", Profit.ars(paqs.sumOf { p ->
                    val t = tot[p.id]!!; if (t.prendas == 0) 0.0 else t.invertido * t.stock / t.prendas }), Ui.TEXT))
                addView(stat("Ganancia real del mes", Profit.ars(month.sumOf { it.real }), Ui.GOLD))
            })
            addView(Ui.spacer(context, 12))
            addView(Ui.row(context).apply {
                addView(stat("Vendidas este mes", "${month.sumOf { it.vendidas }}", Ui.TEXT))
                addView(stat("Ganancia estimada total", Profit.ars(tot.values.sumOf { it.estimada }), Ui.GREEN))
            })
        })

        root.addView(Ui.row(this).apply {
            addView(Ui.button(context, "🧮 Calculadora", primary = true) { startActivity(Intent(context, CalcActivity::class.java)) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(context, 52), 1f).apply { rightMargin = Ui.dp(context, 8) } })
            addView(Ui.button(context, "📦 Calcular lote", primary = true) {
                startActivity(Intent(context, CalcActivity::class.java).putExtra("lote", true)) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(context, 52), 1f) })
        })
        root.addView(Ui.row(this).apply {
            addView(Ui.button(context, "＋ Paquete") { newPackage() })
            addView(Ui.button(context, "Pasantes") { startActivity(Intent(context, PasantesActivity::class.java)) })
            addView(Ui.button(context, "Mis costos") { costs() })
        })

        root.addView(Ui.row(this).apply {
            setPadding(0, Ui.dp(context, 8), 0, Ui.dp(context, 10))
            addView(Ui.filterChip(context, "En curso", !showAll) { showAll = false; render() })
            addView(Ui.filterChip(context, "Todos", showAll) { showAll = true; render() })
        })
        val shown = if (showAll) paqs else activos
        if (shown.isEmpty()) root.addView(Ui.card(this, 22).apply {
            addView(Ui.text(context, if (paqs.isEmpty()) "Todavía no hay compras. Usá la calculadora y guardá la prenda en un paquete, " +
                "o tocá ＋ Paquete." else "No hay paquetes en curso.", 14f, Ui.MUTED))
        })
        shown.forEach { p -> root.addView(paqCard(p, tot[p.id]!!)) }
    }

    private fun paqCard(p: Paquete, t: com.gorditaancha.radar.data.PaqTotals) = Ui.card(this).apply {
        val color = when (p.status) { "ARMANDO" -> Ui.CHROME; "ENVIADO" -> Ui.ORANGE; "LLEGO" -> Ui.GREEN; else -> Ui.RED }
        addView(Ui.row(context).apply {
            addView(Ui.text(context, p.label.ifBlank { "Paquete" }, 16f, Ui.TEXT, true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            addView(Ui.chip(context, ComprasDb.statusLabel(p.status), color))
        })
        val who = listOfNotNull("${t.prendas} prendas", db.pasante(p.pasanteId)?.name, p.aNombre.takeIf { it.isNotBlank() }?.let { "a nombre de $it" })
        addView(Ui.text(context, who.joinToString(" · "), 12.5f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 4), 0, 0) })
        addView(Ui.row(context).apply {
            setPadding(0, Ui.dp(context, 10), 0, 0)
            addView(stat("Invertido", Profit.ars(t.invertido), Ui.TEXT))
            addView(stat("Ganancia est.", Profit.ars(t.estimada), if (t.estimada >= 0) Ui.GREEN else Ui.RED))
            addView(stat("Vendidas", "${t.vendidas}/${t.prendas}", Ui.GOLD))
        })
        Ui.clickable(this, Ui.dpf(context, 18f)) { startActivity(Intent(context, PaqueteActivity::class.java).putExtra("id", p.id)) }
    }

    private fun stat(lbl: String, v: String, color: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        addView(Ui.label(context, lbl))
        addView(Ui.text(context, v, 15f, color).apply { typeface = Ui.spartan(context, 700) })
    }

    private fun newPackage() {
        val id = db.savePaquete(Paquete(0, System.currentTimeMillis(),
            "Paquete " + java.text.SimpleDateFormat("dd/MM", java.util.Locale.getDefault()).format(java.util.Date()),
            db.pasantes().firstOrNull { it.id == prefs.lastPasante }?.id ?: db.pasantes().firstOrNull()?.id,
            "", prefs.guiaBs, null, 0.0, prefs.rate, "ARMANDO", ""))
        startActivity(Intent(this, PaqueteActivity::class.java).putExtra("id", id))
    }

    private fun costs() {
        val guia = ComprasUi.num(this, prefs.guiaBs)
        val com = ComprasUi.num(this, prefs.comisionPct)
        val extra = ComprasUi.num(this, prefs.extraArs)
        val r1 = ComprasUi.num(this, prefs.rebaja1.toDouble())
        val r2 = ComprasUi.num(this, prefs.rebaja2.toDouble())
        val obj = ComprasUi.num(this, prefs.objetivoPct)
        AlertDialog.Builder(this).setTitle("Mis costos de siempre").setView(Ui.scroll(this, Ui.column(this, 20).apply {
            addView(ComprasUi.field(context, "Guía de base (Bs)", guia))
            addView(ComprasUi.field(context, "Comisión de venta % (Tienda Nube, tarjeta…)", com))
            addView(ComprasUi.field(context, "Otros costos por prenda ($: bolsa, lavado…)", extra))
            addView(ComprasUi.pair(context, ComprasUi.field(context, "Rebaja 1 %", r1, 1f), ComprasUi.field(context, "Rebaja 2 %", r2, 1f, last = true)))
            addView(ComprasUi.field(context, "Ganancia que buscás %", obj))
        })).setPositiveButton("Guardar") { _, _ ->
            guia.value()?.let { prefs.guiaBs = it }; com.value()?.let { prefs.comisionPct = it }
            extra.value()?.let { prefs.extraArs = it }; r1.value()?.let { prefs.rebaja1 = it.toInt() }
            r2.value()?.let { prefs.rebaja2 = it.toInt() }; obj.value()?.let { prefs.objetivoPct = it }
            render()
        }.setNegativeButton("Cancelar", null).show()
    }
}
