package com.gorditaancha.radar.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import com.gorditaancha.radar.data.ComprasDb
import com.gorditaancha.radar.data.ComprasPrefs
import com.gorditaancha.radar.data.Paquete
import com.gorditaancha.radar.data.Prenda
import com.gorditaancha.radar.engine.Profit
import com.gorditaancha.radar.ui.ComprasUi.value

/** Un paquete: a nombre de quién va, pasante, guía, cambio, estado y sus prendas con costo y ganancia. */
class PaqueteActivity : Activity() {
    private val db by lazy { ComprasDb.get(this) }
    private val prefs by lazy { ComprasPrefs(this) }
    private lateinit var paq: Paquete
    private lateinit var summary: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var statusRow: FlowLayout
    private lateinit var pasRow: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        paq = db.paquete(intent.getLongExtra("id", -1)) ?: run { finish(); return }
        val root = Ui.column(this, 18)
        Ui.screen(this, Ui.scroll(this, root))
        root.addView(Ui.topBar(this, "PAQUETE", "Todo lo que viaja junto"))

        statusRow = FlowLayout(this)
        root.addView(statusRow)
        root.addView(Ui.spacer(this, 10))
        summary = Ui.column(this, 0); root.addView(summary)

        // --- prendas ---
        root.addView(Ui.sectionTitle(this, "Prendas"))
        list = Ui.column(this, 0); root.addView(list)
        root.addView(Ui.row(this).apply {
            addView(Ui.button(context, "＋ Agregar prenda", primary = true) { editPrenda(null) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(context, 50), 1f).apply { rightMargin = Ui.dp(context, 8) } })
            addView(Ui.button(context, "📦 Agregar lote") { addLote() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(context, 50), 1f) })
        })
        root.addView(Ui.spacer(this, 8))

        // --- datos del paquete ---
        val label = Ui.input(this, paq.label, "Nombre del paquete")
        val aNombre = Ui.input(this, paq.aNombre, "A nombre de…")
        val tracking = Ui.input(this, paq.tracking, "Número de guía / seguimiento")
        val guia = ComprasUi.num(this, paq.guiaBs, "20")
        val envio = ComprasUi.num(this, paq.envioArs.takeIf { it > 0 }, "0")
        root.addView(Ui.card(this).apply {
            addView(Ui.label(context, "Datos del paquete", Ui.GOLD)); addView(Ui.spacer(context, 10))
            addView(ComprasUi.field(context, "Nombre", label))
            addView(ComprasUi.field(context, "A nombre de", aNombre))
            addView(ComprasUi.pair(context, ComprasUi.field(context, "Guía (Bs)", guia, 1f),
                ComprasUi.field(context, "Envío en Argentina ($)", envio, 1f, last = true)))
            addView(Ui.text(context, "La guía la corregís cuando te pasan el monto real.", 12f, Ui.FAINT))
            addView(Ui.spacer(context, 8))
            addView(ComprasUi.field(context, "Seguimiento", tracking))
            addView(Ui.label(context, "Cambio").apply { setPadding(Ui.dp(context, 4), 0, 0, Ui.dp(context, 6)) })
            addView(ComprasUi.rateChips(context, { paq.rate }) { save(paq.copy(rate = it)) })
            addView(Ui.spacer(context, 8))
            addView(Ui.label(context, "Pasante").apply { setPadding(Ui.dp(context, 4), 0, 0, Ui.dp(context, 6)) })
            pasRow = Ui.column(context, 0); addView(pasRow)
        })
        ComprasUi.onChange(label, aNombre, tracking, guia, envio) {
            save(paq.copy(label = label.text.toString(), aNombre = aNombre.text.toString(), tracking = tracking.text.toString(),
                guiaBs = guia.value() ?: 0.0, envioArs = envio.value() ?: 0.0))
        }
        root.addView(Ui.button(this, "Borrar paquete") {
            AlertDialog.Builder(this).setMessage("¿Borrar el paquete y sus prendas?")
                .setPositiveButton("Borrar") { _, _ -> db.deletePaquete(paq.id); finish() }.setNegativeButton("No", null).show()
        })
        renderPasante(); refresh()
    }

    private fun save(p: Paquete) { paq = p; db.savePaquete(p); refresh() }

    private fun renderPasante() {
        pasRow.removeAllViews()
        val flow = FlowLayout(this)
        db.pasantes().forEach { p -> flow.addView(Ui.filterChip(this, p.name, paq.pasanteId == p.id && paq.pasanteManual == null) {
            save(paq.copy(pasanteId = p.id, pasanteManual = null)); renderPasante() }) }
        flow.addView(Ui.filterChip(this, if (paq.pasanteManual != null) "✎ ${ComprasUi.fmtNum(paq.pasanteManual!!)}" else "✎ Monto a mano",
            paq.pasanteManual != null) {
            val input = ComprasUi.num(this, paq.pasanteManual, "lo que cobró por el paquete")
            AlertDialog.Builder(this).setTitle("Lo que cobra el pasante").setView(Ui.column(this, 20).apply { addView(input) })
                .setPositiveButton("Usar") { _, _ -> save(paq.copy(pasanteManual = input.value())); renderPasante() }
                .setNeutralButton("Usar tarifa") { _, _ -> save(paq.copy(pasanteManual = null)); renderPasante() }
                .setNegativeButton("Cancelar", null).show()
        })
        pasRow.addView(flow)
        val all = db.prendas(paq.id)
        val (fee, enBs) = db.pasanteFee(paq, all.size)
        val pas = db.pasante(paq.pasanteId)
        pasRow.addView(Ui.text(this, when {
            paq.pasanteManual != null -> "Monto a mano: " + (if (enBs) Profit.bs(fee) else Profit.ars(fee))
            pas != null -> "${pas.tierLabel(all.size)} → " + (if (enBs) Profit.bs(fee) else Profit.ars(fee))
            else -> "Elegí un pasante o poné el monto a mano."
        }, 13f, Ui.MUTED).apply { setPadding(Ui.dp(context, 4), Ui.dp(context, 8), 0, 0) })
    }

    private fun refresh() {
        statusRow.removeAllViews()
        ComprasDb.PAQ_STATUS.forEach { s ->
            statusRow.addView(Ui.filterChip(this, ComprasDb.statusLabel(s), paq.status == s) {
                save(paq.copy(status = s))
                // si llegó el paquete, las prendas compradas pasan a "Llegó"
                if (s == "LLEGO") db.prendas(paq.id).filter { it.estado == "COMPRADA" }.forEach { db.savePrenda(it.copy(estado = "LLEGO")) }
                refresh()
            })
        }
        val all = db.prendas(paq.id)
        val keep = 1 - prefs.comisionPct / 100
        var invertido = 0.0; var estimada = 0.0; var real = 0.0
        list.removeAllViews()
        all.forEach { pr ->
            val i = db.inputFor(pr, paq, all, prefs)
            val r = Profit.calc(i, emptyList())
            val perdida = pr.estado == "NO_LLEGO"
            invertido += if (perdida) r.prendaArs else r.costoArs
            when {
                perdida -> { estimada -= r.prendaArs; real -= r.prendaArs }
                pr.estado == "VENDIDA" -> { estimada += r.ganancia; real += r.ganancia }
                pr.venta > 0 -> estimada += r.ganancia
            }
            list.addView(prendaRow(pr, r.costoArs, if (perdida) -r.prendaArs else if (pr.venta > 0 || pr.vendida != null) r.ganancia else null))
        }
        if (all.isEmpty()) list.addView(Ui.text(this, "Todavía no cargaste prendas en este paquete.", 13.5f, Ui.FAINT)
            .apply { setPadding(0, 0, 0, Ui.dp(context, 10)) })
        val (fee, enBs) = db.pasanteFee(paq, all.size)
        val sharedTotal = Profit.toArs(paq.guiaBs, paq.rate) + (if (enBs) Profit.toArs(fee, paq.rate) else fee) + paq.envioArs
        if (all.none { it.estado != "NO_LLEGO" }) invertido += sharedTotal
        summary.removeAllViews()
        summary.addView(Ui.card(this, 18).apply {
            background = Ui.rounded(Ui.SURFACE_2, Ui.dpf(context, 18f), Ui.alpha(Ui.GOLD, 0.45f), 2)
            addView(Ui.row(context).apply {
                addView(Ui.text(context, paq.label.ifBlank { "Paquete" }, 18f, Ui.TEXT, true)); addView(Ui.grow(context))
                addView(Ui.chip(context, "${all.size} prendas", Ui.GOLD, filled = true))
            })
            val who = listOfNotNull(db.pasante(paq.pasanteId)?.name?.let { "Pasante: $it" }, paq.aNombre.takeIf { it.isNotBlank() }?.let { "A nombre de $it" })
            if (who.isNotEmpty()) addView(Ui.text(context, who.joinToString(" · "), 12.5f, Ui.MUTED))
            addView(Ui.spacer(context, 12))
            addView(Ui.row(context).apply {
                addView(stat("Invertido", Profit.ars(invertido), Ui.TEXT))
                addView(stat("Ganancia estimada", Profit.ars(estimada), if (estimada >= 0) Ui.GREEN else Ui.RED))
                addView(stat("Ganancia real", Profit.ars(real), if (real >= 0) Ui.GOLD else Ui.RED))
            })
            addView(Ui.text(context, "Guía + pasante + envío: ${Profit.ars(sharedTotal)} repartido entre las que llegaron · ${Profit.oneBs(paq.rate)}" +
                (if (keep < 1) " · comisión ${prefs.comisionPct.toInt()}%" else ""), 11.5f, Ui.FAINT).apply { setPadding(0, Ui.dp(context, 10), 0, 0) })
        })
        if (::pasRow.isInitialized) renderPasante()
    }

    private fun stat(lbl: String, v: String, color: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        addView(Ui.label(context, lbl))
        addView(Ui.text(context, v, 15.5f, color).apply { typeface = Ui.spartan(context, 700) })
    }

    private fun prendaRow(pr: Prenda, costo: Double, ganancia: Double?) = Ui.card(this, 14).apply {
        val color = when (pr.estado) { "VENDIDA" -> Ui.GOLD; "LLEGO" -> Ui.GREEN; "NO_LLEGO" -> Ui.RED; else -> Ui.CHROME }
        addView(Ui.row(context).apply {
            addView(Ui.text(context, pr.descr, 15f, Ui.TEXT, true).apply {
                maxLines = 2; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            addView(Ui.chip(context, ComprasDb.statusLabel(pr.estado), color))
        })
        val venta = pr.vendida?.let { "vendida a ${Profit.ars(it)}" } ?: pr.venta.takeIf { it > 0 }?.let { "venta ${Profit.ars(it)}" }
        addView(Ui.text(context, "${Profit.bs(pr.bs)} → costo ${Profit.ars(costo)}" + (venta?.let { " · $it" } ?: ""), 13f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(context, 6), 0, 0) })
        if (ganancia != null) addView(Ui.text(context, (if (pr.estado == "NO_LLEGO") "Perdida " else "Ganancia ") + Profit.ars(ganancia),
            14f, if (ganancia >= 0) Ui.GREEN else Ui.RED).apply { typeface = Ui.spartan(context, 600); setPadding(0, Ui.dp(context, 4), 0, 0) })
        pr.vendedor?.let { v -> addView(Ui.text(context, "De $v" + (pr.grupo?.let { " · $it" } ?: ""), 11.5f, Ui.FAINT)) }
        Ui.clickable(this, Ui.dpf(context, 18f)) { actions(pr) }
    }

    private fun actions(pr: Prenda) {
        val opts = arrayOf("✓ Llegó", "✕ No llegó", "$ La vendí", "✎ Editar", "Borrar")
        AlertDialog.Builder(this).setTitle(pr.descr).setItems(opts) { _, w ->
            when (w) {
                0 -> { db.savePrenda(pr.copy(estado = "LLEGO", vendida = null, vendidaAt = null)); refresh() }
                1 -> { db.savePrenda(pr.copy(estado = "NO_LLEGO", vendida = null, vendidaAt = null)); refresh() }
                2 -> {
                    val input = ComprasUi.num(this, pr.vendida ?: pr.venta.takeIf { it > 0 }, "a cuánto la vendiste")
                    AlertDialog.Builder(this).setTitle("¿A cuánto la vendiste?").setView(Ui.column(this, 20).apply { addView(input) })
                        .setPositiveButton("Guardar") { _, _ ->
                            input.value()?.let { db.savePrenda(pr.copy(estado = "VENDIDA", vendida = it, vendidaAt = System.currentTimeMillis())); refresh() }
                        }.setNegativeButton("Cancelar", null).show()
                }
                3 -> editPrenda(pr)
                4 -> { db.deletePrenda(pr.id); refresh() }
            }
        }.show()
    }

    /** Lote: cantidad + precio total (o de cada una) -> carga todas las prendas de una. */
    private fun addLote() {
        val descr = Ui.input(this, "", "Qué es (ej. Polos Ralph Lauren)")
        val qty: EditText = ComprasUi.num(this, null, "cantidad")
        val bs: EditText = ComprasUi.num(this, null, "precio total del lote (Bs)")
        val venta: EditText = ComprasUi.num(this, null, "las vendo a ($ cada una)")
        var porUnidad = false
        val mode = FlowLayout(this)
        fun renderMode() {
            mode.removeAllViews()
            mode.addView(Ui.filterChip(this, "Total del lote", !porUnidad) { porUnidad = false; bs.hint = "precio total del lote (Bs)"; renderMode() })
            mode.addView(Ui.filterChip(this, "Cada una", porUnidad) { porUnidad = true; bs.hint = "precio de cada una (Bs)"; renderMode() })
        }
        renderMode()
        AlertDialog.Builder(this).setTitle("Agregar lote")
            .setView(Ui.column(this, 20).apply { addView(descr); addView(qty); addView(bs); addView(mode); addView(Ui.spacer(context, 8)); addView(venta) })
            .setPositiveButton("Agregar") { _, _ ->
                val q = (qty.value() ?: 0.0).toInt(); val b = bs.value() ?: 0.0
                if (q <= 0 || b <= 0) return@setPositiveButton
                val each = if (porUnidad) b else b / q
                val d = descr.text.toString().trim().ifEmpty { "Prenda" }
                repeat(q) { i ->
                    db.savePrenda(Prenda(0, paq.id, System.currentTimeMillis() + i, "$d (${i + 1}/$q)", each, venta.value() ?: 0.0,
                        "COMPRADA", null, null, null, null))
                }
                refresh()
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun editPrenda(pr: Prenda?) {
        val descr = Ui.input(this, pr?.descr ?: "", "Qué es (ej. Jean JNCO 34)")
        val bs: EditText = ComprasUi.num(this, pr?.bs, "precio en Bs")
        val venta: EditText = ComprasUi.num(this, pr?.venta?.takeIf { it > 0 }, "precio estimado de venta ($)")
        AlertDialog.Builder(this).setTitle(if (pr == null) "Nueva prenda" else "Editar prenda")
            .setView(Ui.column(this, 20).apply {
                addView(descr); addView(ComprasUi.field(context, "Precio (Bs)", bs)); addView(ComprasUi.field(context, "Venta estimada ($)", venta))
            })
            .setPositiveButton("Guardar") { _, _ ->
                val p = pr ?: Prenda(0, paq.id, System.currentTimeMillis(), "", 0.0, 0.0, "COMPRADA", null, null, null, null)
                db.savePrenda(p.copy(descr = descr.text.toString().trim().ifEmpty { "Prenda" }, bs = bs.value() ?: 0.0, venta = venta.value() ?: 0.0))
                refresh()
            }.setNegativeButton("Cancelar", null).show()
    }

    override fun onResume() { super.onResume(); if (::summary.isInitialized) refresh() }
}
