package com.gorditaancha.radar.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.gorditaancha.radar.data.ComprasDb
import com.gorditaancha.radar.data.ComprasPrefs
import com.gorditaancha.radar.data.Paquete
import com.gorditaancha.radar.data.Prenda
import com.gorditaancha.radar.engine.CalcInput
import com.gorditaancha.radar.engine.Pasante
import com.gorditaancha.radar.engine.Profit
import com.gorditaancha.radar.ui.ComprasUi.value

/**
 * Calculadora en 3 pasos: ① qué compraste (prenda por prenda), ② cómo viaja (guía, pasante, envío),
 * ③ cuánto ganás (y qué pasa si la tenés que rebajar). Arriba, el total siempre a la vista.
 */
class CalcActivity : Activity() {

    private inner class Row(val view: LinearLayout, val descr: EditText, val bs: EditText, val venta: EditText,
                            val ars: TextView, val out: TextView, val num: TextView)

    private lateinit var prefs: ComprasPrefs
    private lateinit var db: ComprasDb
    private val rows = mutableListOf<Row>()
    private lateinit var rowsBox: LinearLayout
    private lateinit var heroTotal: TextView
    private lateinit var heroSub: TextView
    private lateinit var shipSummary: TextView
    private lateinit var shipForm: LinearLayout
    private lateinit var pasanteBox: LinearLayout
    private lateinit var resultBox: LinearLayout
    private lateinit var maxOut: TextView
    private lateinit var guia: EditText
    private lateinit var envio: EditText
    private lateinit var manual: EditText
    private lateinit var maxVenta: EditText

    /** Modo lote: cantidad + precio total, sin cargar prenda por prenda. */
    private var loteMode = false
    private var lotePorUnidad = false
    private lateinit var modeRow: FlowLayout
    private lateinit var addBtn: View
    private lateinit var loteBox: LinearLayout
    private lateinit var loteDescr: EditText
    private lateinit var loteQty: EditText
    private lateinit var loteBs: EditText
    private lateinit var loteVenta: EditText
    private lateinit var loteOut: TextView
    private lateinit var lotePriceLbl: TextView

    private class Item(val descr: String, val bs: Double, val venta: Double)

    private var rate = 0.0065
    private var pasante: Pasante? = null
    private var manualEnBs = true
    private var rebaja = 15
    private var objetivo = 100

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = ComprasPrefs(this); db = ComprasDb.get(this)
        rate = prefs.rate; rebaja = prefs.rebaja1; objetivo = prefs.objetivoPct.toInt()
        val pasantes = db.pasantes()
        pasante = pasantes.firstOrNull { it.id == prefs.lastPasante } ?: pasantes.firstOrNull()

        val root = Ui.column(this, 18)
        Ui.screen(this, Ui.scroll(this, root))
        root.addView(Ui.topBar(this, "CALCULADORA", "Cuánto te sale de verdad y cuánto ganás"))
        root.addView(hero())

        // ① prendas
        root.addView(step("1", "¿Qué compraste?", "Una fila por prenda. Escribí el precio en Bs."))
        loteMode = intent.getBooleanExtra("lote", false)
        modeRow = FlowLayout(this).apply { setPadding(0, 0, 0, Ui.dp(context, 10)) }
        root.addView(modeRow)
        rowsBox = Ui.column(this, 0); root.addView(rowsBox)
        addRow(intent.getDoubleExtra("bs", 0.0).takeIf { it > 0 && !loteMode }, intent.getStringExtra("descr")?.let { shortDescr(it) }, animate = false)
        addBtn = addButton(); root.addView(addBtn)
        root.addView(loteCard())
        renderMode()

        // ② envío
        root.addView(step("2", "¿Cómo viaja?", "Guía, pasante y envío se reparten entre las prendas."))
        root.addView(shipCard(pasantes))

        // ③ ganancia
        root.addView(step("3", "¿Cuánto ganás?", "Poné a cuánto pensás vender cada una (arriba, en cada fila)."))
        resultBox = Ui.column(this, 0); root.addView(resultBox)
        root.addView(maxCard())

        root.addView(Ui.spacer(this, 6))
        root.addView(Ui.wideButton(this, "＋ Guardar como paquete", primary = true) { save() })
        root.addView(Ui.text(this, "Tip: comisión de venta y otros gastos por prenda se cargan en Compras › Mis costos.", 12f, Ui.FAINT)
            .apply { setPadding(Ui.dp(context, 4), 0, 0, Ui.dp(context, 24)) })
        update()
    }

    // ---------- arriba: total siempre visible + cambio ----------
    private fun hero(): View {
        val c = Ui.card(this, 18).apply {
            background = Ui.gradient(intArrayOf(Color.parseColor("#2A2416"), Ui.SURFACE_2, Ui.SURFACE), Ui.dpf(context, 22f))
        }
        c.addView(Ui.label(this, "Te sale en total", Ui.GOLD))
        heroTotal = Ui.text(this, Profit.ars(0.0), 34f, Ui.TEXT).apply { typeface = Ui.spartan(context, 700) }
        c.addView(heroTotal)
        heroSub = Ui.text(this, "", 12.5f, Ui.MUTED); c.addView(heroSub)
        c.addView(Ui.spacer(this, 12))
        c.addView(Ui.label(this, "Cambio · Bs ÷ cambio = pesos"))
        c.addView(Ui.spacer(this, 8))
        c.addView(android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(ComprasUi.rateChips(context, { rate }) { rate = it; prefs.rate = it; update() }.apply {
                layoutParams = ViewGroup.LayoutParams(Ui.dp(context, 620), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
        })
        return c
    }

    private fun step(n: String, title: String, hint: String) = Ui.row(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, Ui.dp(context, 14), 0, Ui.dp(context, 10))
        addView(Ui.text(context, n, 14f, Ui.BG).apply {
            gravity = Gravity.CENTER; typeface = Ui.spartan(context, 700)
            background = Ui.rounded(Ui.GOLD, 100f)
            layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 28), Ui.dp(context, 28))
        })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(context, 12), 0, 0, 0)
            addView(Ui.text(context, title, 16.5f, Ui.TEXT, true))
            addView(Ui.text(context, hint, 12f, Ui.MUTED))
        })
    }

    // ---------- ① una fila por prenda ----------
    private fun shortDescr(t: String) = t.lines().firstOrNull { it.isNotBlank() }?.take(40)?.trim()

    private fun addRow(bsValue: Double? = null, descrValue: String? = null, animate: Boolean = true) {
        val card = Ui.card(this, 14)
        val num = Ui.text(this, "", 12f, Ui.BG).apply {
            gravity = Gravity.CENTER; typeface = Ui.spartan(context, 700)
            background = Ui.rounded(Ui.CHROME, 100f)
            layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 24), Ui.dp(context, 24))
        }
        val descr = Ui.input(this, descrValue ?: "", "Qué es (opcional)").apply {
            textSize = 14f; background = null; setPadding(Ui.dp(context, 10), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        lateinit var row: Row
        card.addView(Ui.row(this).apply {
            addView(num); addView(descr)
            addView(Ui.iconButton(context, "✕", 12f) { removeRow(row) }.apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 32), Ui.dp(context, 32)) })
        })
        val bs = ComprasUi.num(this, bsValue, "Bs").apply { textSize = 20f; typeface = Ui.spartan(context, 700) }
        val venta = ComprasUi.num(this, null, "$ venta").apply { textSize = 16f }
        val ars = Ui.text(this, "", 12f, Ui.MUTED).apply { setPadding(Ui.dp(context, 4), 0, 0, 0) }
        card.addView(Ui.spacer(this, 8))
        card.addView(ComprasUi.pair(this,
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = Ui.dp(context, 10) }
                addView(Ui.label(context, "Precio en Bs").apply { setPadding(Ui.dp(context, 4), 0, 0, Ui.dp(context, 6)) })
                addView(bs); addView(ars)
            },
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                addView(Ui.label(context, "La vendo a ($)").apply { setPadding(Ui.dp(context, 4), 0, 0, Ui.dp(context, 6)) })
                addView(venta)
            }))
        val out = Ui.text(this, "", 14f, Ui.TEXT).apply { typeface = Ui.spartan(context, 600); setPadding(Ui.dp(context, 4), Ui.dp(context, 4), 0, 0) }
        card.addView(out)
        row = Row(card, descr, bs, venta, ars, out, num)
        rows += row
        rowsBox.addView(card)
        ComprasUi.onChange(bs, venta) { update() }
        if (animate) { Ui.popIn(card); bs.requestFocus(); update() }
    }

    private fun removeRow(r: Row) {
        if (rows.size == 1) { r.bs.setText(""); r.venta.setText(""); r.descr.setText(""); return }
        r.view.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(160).withEndAction {
            rowsBox.removeView(r.view); rows.remove(r); update()
        }.start()
    }

    private fun addButton() = TextView(this).apply {
        text = "＋  Sumar otra prenda"; textSize = 15f; setTextColor(Ui.GOLD); gravity = Gravity.CENTER
        typeface = Ui.spartan(context, 600)
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = Ui.dpf(context, 16f); setColor(Ui.alpha(Ui.GOLD, 0.06f))
            setStroke(Ui.dp(context, 1) * 2, Ui.alpha(Ui.GOLD, 0.6f), Ui.dpf(context, 8f), Ui.dpf(context, 6f))
        }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, 52)).apply { bottomMargin = Ui.dp(context, 4) }
        Ui.clickable(this, Ui.dpf(context, 16f)) { addRow() }
    }

    // ---------- modo lote ----------
    private fun renderMode() {
        modeRow.removeAllViews()
        modeRow.addView(Ui.filterChip(this, "👕 Prenda por prenda", !loteMode) { loteMode = false; renderMode(); update() })
        modeRow.addView(Ui.filterChip(this, "📦 Lote", loteMode) { loteMode = true; renderMode(); update(); loteQty.requestFocus() })
        rowsBox.visibility = if (loteMode) View.GONE else View.VISIBLE
        addBtn.visibility = rowsBox.visibility
        loteBox.visibility = if (loteMode) View.VISIBLE else View.GONE
        if (loteMode) { loteBox.alpha = 0f; loteBox.animate().alpha(1f).setDuration(180).start() }
    }

    private fun loteCard(): View {
        loteBox = Ui.card(this, 16)
        loteDescr = Ui.input(this, intent.getStringExtra("descr")?.let { shortDescr(it) } ?: "", "Qué es (ej. Polos Ralph Lauren)")
        loteQty = ComprasUi.num(this, null, "6").apply { textSize = 22f; typeface = Ui.spartan(context, 700) }
        loteBs = ComprasUi.num(this, intent.getDoubleExtra("bs", 0.0).takeIf { it > 0 }, "Bs").apply { textSize = 22f; typeface = Ui.spartan(context, 700) }
        loteVenta = ComprasUi.num(this, null, "$ cada una").apply { textSize = 18f }
        lotePriceLbl = Ui.label(this, "Precio total (Bs)").apply { setPadding(Ui.dp(context, 4), 0, 0, Ui.dp(context, 6)) }
        val priceMode = FlowLayout(this)
        fun renderPriceMode() {
            priceMode.removeAllViews()
            priceMode.addView(Ui.filterChip(this, "Total del lote", !lotePorUnidad) { lotePorUnidad = false; renderPriceMode(); update() })
            priceMode.addView(Ui.filterChip(this, "Cada una", lotePorUnidad) { lotePorUnidad = true; renderPriceMode(); update() })
            lotePriceLbl.text = if (lotePorUnidad) "PRECIO DE CADA UNA (BS)" else "PRECIO TOTAL DEL LOTE (BS)"
        }
        loteBox.addView(loteDescr)
        loteBox.addView(ComprasUi.pair(this,
            ComprasUi.field(this, "Cantidad", loteQty, 1f),
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1.6f)
                addView(lotePriceLbl); addView(loteBs)
            }))
        loteBox.addView(priceMode); renderPriceMode()
        loteBox.addView(Ui.spacer(this, 6))
        loteBox.addView(ComprasUi.field(this, "Las vendo a ($ cada una)", loteVenta))
        loteOut = Ui.text(this, "", 15f, Ui.TEXT).apply { typeface = Ui.spartan(context, 600); setLineSpacing(0f, 1.25f) }
        loteBox.addView(loteOut)
        ComprasUi.onChange(loteQty, loteBs, loteVenta) { update() }
        return loteBox
    }

    /** Lo que se calcula: las filas, o el lote repartido en partes iguales. */
    private fun items(): List<Item> {
        if (loteMode) {
            val q = (loteQty.value() ?: 0.0).toInt()
            val bs = loteBs.value() ?: 0.0
            if (q <= 0 || bs <= 0) return emptyList()
            val each = if (lotePorUnidad) bs else bs / q
            val d = loteDescr.text.toString().trim()
            return List(q) { Item(if (d.isEmpty()) "Prenda ${it + 1}" else "$d (${it + 1}/$q)", each, loteVenta.value() ?: 0.0) }
        }
        return rows.mapIndexedNotNull { i, r ->
            val bs = r.bs.value() ?: 0.0
            if (bs <= 0) null else Item(r.descr.text.toString().trim().ifEmpty { "Prenda ${i + 1}" }, bs, r.venta.value() ?: 0.0)
        }
    }

    // ---------- ② envío (resumido; se abre al tocar) ----------
    private fun shipCard(pasantes: List<Pasante>): View {
        val c = Ui.card(this, 16)
        shipSummary = Ui.text(this, "", 14f, Ui.TEXT).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        val arrow = Ui.text(this, "✎", 16f, Ui.GOLD)
        val head = Ui.row(this).apply { addView(Ui.text(context, "📦", 18f).apply { setPadding(0, 0, Ui.dp(context, 10), 0) }); addView(shipSummary); addView(arrow) }
        c.addView(head)
        guia = ComprasUi.num(this, prefs.guiaBs, "20")
        envio = ComprasUi.num(this, null, "0")
        manual = ComprasUi.num(this, null, "monto")
        pasanteBox = Ui.column(this, 0)
        shipForm = Ui.column(this, 0).apply {
            visibility = View.GONE; setPadding(0, Ui.dp(context, 12), 0, 0)
            addView(ComprasUi.pair(context, ComprasUi.field(context, "Guía (Bs)", guia, 1f),
                ComprasUi.field(context, "Envío acá ($)", envio, 1f, last = true)))
            addView(Ui.label(context, "Pasante").apply { setPadding(Ui.dp(context, 4), 0, 0, Ui.dp(context, 6)) })
            addView(pasanteBox)
        }
        c.addView(shipForm)
        Ui.clickable(head, Ui.dpf(this, 12f)) {
            val open = shipForm.visibility != View.VISIBLE
            shipForm.visibility = if (open) View.VISIBLE else View.GONE
            arrow.animate().rotation(if (open) 90f else 0f).setDuration(200).start()
            if (open) { shipForm.alpha = 0f; shipForm.animate().alpha(1f).setDuration(200).start() }
        }
        ComprasUi.onChange(guia, envio, manual) { update() }
        renderPasante(pasantes)
        return c
    }

    private fun renderPasante(list: List<Pasante>) {
        pasanteBox.removeAllViews()
        pasanteBox.addView(FlowLayout(this).apply {
            list.forEach { p -> addView(Ui.filterChip(context, p.name, pasante?.id == p.id) {
                pasante = p; prefs.lastPasante = p.id; renderPasante(list); update() }) }
            addView(Ui.filterChip(context, "✎ A mano", pasante == null) { pasante = null; renderPasante(list); update() })
            addView(Ui.filterChip(context, "＋ Nuevo", false) { startActivity(Intent(context, PasantesActivity::class.java)) })
        })
        if (pasante == null) {
            (manual.parent as? ViewGroup)?.removeView(manual)
            pasanteBox.addView(Ui.spacer(this, 8))
            pasanteBox.addView(ComprasUi.pair(this, ComprasUi.field(this, "Cobra por el paquete", manual, 1.4f),
                ComprasUi.field(this, "En", FlowLayout(this).apply {
                    addView(Ui.filterChip(context, "Bs", manualEnBs) { manualEnBs = true; renderPasante(list); update() })
                    addView(Ui.filterChip(context, "$", !manualEnBs) { manualEnBs = false; renderPasante(list); update() })
                }, 1f, last = true)))
        }
    }

    // ---------- cuentas ----------
    private fun n() = items().size.coerceAtLeast(1)

    private fun base(n: Int): CalcInput {
        val p = pasante
        return CalcInput(bs = 0.0, prendas = n, rate = rate, guiaBs = guia.value() ?: 0.0,
            pasante = p?.fee(n) ?: (manual.value() ?: 0.0), pasanteEnBs = p?.enBs ?: manualEnBs,
            envioArs = envio.value() ?: 0.0, extraArs = prefs.extraArs, comisionPct = prefs.comisionPct)
    }

    private fun update() {
        if (!::resultBox.isInitialized) return
        guia.value()?.let { prefs.guiaBs = it }
        val n = n()
        val b = base(n)
        rows.forEachIndexed { i, r -> r.num.text = "${i + 1}" }

        // ② resumen del envío
        val p = pasante
        val fee = b.pasante
        val feeTxt = if (fee <= 0) "sin pasante" else (if (b.pasanteEnBs) Profit.bs(fee) else Profit.ars(fee))
        shipSummary.text = "Guía ${Profit.bs(b.guiaBs)} · " + (p?.let { "${it.name} (${it.tierLabel(n)}): $feeTxt" } ?: "Pasante: $feeTxt") +
            (if (b.envioArs > 0) " · envío ${Profit.ars(b.envioArs)}" else "")

        // ① cada fila
        var total = 0.0; var ganancia = 0.0; var conVenta = 0; var costoConVenta = 0.0; var ventaTotal = 0.0
        val keep = 1 - prefs.comisionPct / 100
        if (!loteMode) rows.forEach { r ->
            val bs = r.bs.value() ?: 0.0
            if (bs <= 0) { r.ars.text = ""; r.out.text = ""; return@forEach }
            val res = Profit.calc(b.copy(bs = bs, venta = r.venta.value() ?: 0.0), emptyList())
            r.ars.text = "= ${Profit.ars(res.prendaArs)}"
            if ((r.venta.value() ?: 0.0) > 0) {
                r.out.text = "Te sale ${Profit.ars(res.costoArs)} · ${if (res.ganancia >= 0) "ganás" else "perdés"} ${Profit.ars(Math.abs(res.ganancia))} (${res.margenPct}%)"
                r.out.setTextColor(if (res.ganancia >= 0) Ui.GREEN else Ui.RED)
            } else {
                r.out.text = "Te sale ${Profit.ars(res.costoArs)} con todo · piso ${Profit.ars(res.piso)}"
                r.out.setTextColor(Ui.TEXT)
            }
        }
        val its = items()
        its.forEach { it2 ->
            val res = Profit.calc(b.copy(bs = it2.bs, venta = it2.venta), emptyList())
            total += res.costoArs
            if (it2.venta > 0) { conVenta++; ganancia += res.ganancia; costoConVenta += res.costoArs; ventaTotal += it2.venta }
        }
        if (loteMode) {
            if (its.isEmpty()) { loteOut.text = "Poné la cantidad y el precio y te digo cuánto te sale cada una."; loteOut.setTextColor(Ui.MUTED) }
            else {
                val one = Profit.calc(b.copy(bs = its[0].bs, venta = its[0].venta), emptyList())
                val head = "Cada una: ${Profit.bs(its[0].bs)} = ${Profit.ars(one.prendaArs)} · con envío te sale ${Profit.ars(one.costoArs)}"
                loteOut.text = if (its[0].venta > 0)
                    "$head\nGanás ${Profit.ars(one.ganancia)} por prenda (${one.margenPct}%) · ${Profit.ars(one.ganancia * its.size)} el lote"
                else "$head\nPara no perder, vendé cada una a más de ${Profit.ars(one.piso)}"
                loteOut.setTextColor(if (its[0].venta > 0 && one.ganancia < 0) Ui.RED else Ui.TEXT)
            }
        }
        // sin prendas cargadas, igual se ve lo que cuesta el envío
        if (total == 0.0) total = Profit.calc(b, emptyList()).compartidoArs
        Ui.countMoney(heroTotal, total) { Profit.ars(it) }
        heroSub.text = "${its.size} prendas · ${Profit.oneBs(rate)} · cambio ${Profit.rate(rate)}"

        // ③ resultado
        resultBox.removeAllViews()
        if (conVenta == 0) {
            resultBox.addView(Ui.card(this, 16).apply {
                addView(Ui.text(context, "Poné a cuánto vendés cada prenda y te muestro la ganancia y qué pasa si la tenés que rebajar.", 13.5f, Ui.MUTED))
            })
        } else {
            val c = Ui.card(this, 18).apply { background = Ui.rounded(Ui.SURFACE_2, Ui.dpf(context, 18f), Ui.alpha(Ui.GREEN, 0.4f), 2) }
            c.addView(Ui.label(this, if (conVenta == 1) "Ganancia" else "Ganancia de las $conVenta", Ui.GREEN))
            val g = Ui.text(this, "", 30f, if (ganancia >= 0) Ui.GREEN else Ui.RED).apply { typeface = Ui.spartan(context, 700) }
            c.addView(g); g.text = Profit.ars(ganancia)
            c.addView(Ui.text(this, "${pct(ganancia, costoConVenta)}% sobre lo que ponés · vendiendo todo a ${Profit.ars(ventaTotal)}", 12.5f, Ui.MUTED))
            c.addView(Ui.spacer(this, 14))
            c.addView(Ui.label(this, "¿Y si no sale a ese precio?"))
            c.addView(FlowLayout(this).apply {
                setPadding(0, Ui.dp(context, 8), 0, Ui.dp(context, 6))
                listOf(10, 15, 20, 30, 40).forEach { r -> addView(Ui.filterChip(context, "−$r%", rebaja == r) { rebaja = r; prefs.rebaja1 = r; update() }) }
            })
            val rebajada = ventaTotal * (1 - rebaja / 100.0)
            val gR = rebajada * keep - costoConVenta
            c.addView(Ui.row(this).apply {
                addView(Ui.text(context, "Vendiendo a ${Profit.ars(rebajada)}", 14f, Ui.MUTED).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
                addView(Ui.text(context, "${if (gR >= 0) "ganás" else "perdés"} ${Profit.ars(Math.abs(gR))}", 15f, if (gR >= 0) Ui.TEXT else Ui.RED)
                    .apply { typeface = Ui.spartan(context, 700) })
            })
            val maxRebaja = if (ventaTotal > 0) ((1 - costoConVenta / (ventaTotal * keep)) * 100).toInt() else 0
            c.addView(Ui.text(this, if (maxRebaja > 0) "Podés rebajar hasta un $maxRebaja% sin perder plata." else "A ese precio ya perdés plata.",
                12.5f, if (maxRebaja > 0) Ui.FAINT else Ui.RED).apply { setPadding(0, Ui.dp(context, 8), 0, 0) })
            resultBox.addView(c)
        }
        updateMax()
    }

    private fun pct(g: Double, c: Double) = if (c <= 0) 0 else Math.round(g / c * 100).toInt()

    // ---------- ¿hasta cuánto pagar? ----------
    private fun maxCard(): View {
        val c = Ui.card(this, 16)
        c.addView(Ui.row(this).apply {
            addView(Ui.text(context, "🤝", 18f).apply { setPadding(0, 0, Ui.dp(context, 10), 0) })
            addView(Ui.text(context, "¿Hasta cuánto pago?", 15.5f, Ui.TEXT, true))
        })
        c.addView(Ui.text(this, "Para negociar: decime a cuánto la vendés y cuánto querés ganar.", 12.5f, Ui.MUTED)
            .apply { setPadding(0, Ui.dp(context, 4), 0, Ui.dp(context, 10)) })
        maxVenta = ComprasUi.num(this, null, "La vendo a $")
        c.addView(maxVenta)
        c.addView(FlowLayout(this).apply {
            fun render() {
                removeAllViews()
                listOf(50, 80, 100, 150, 200).forEach { o -> addView(Ui.filterChip(context, "+$o%", objetivo == o) {
                    objetivo = o; prefs.objetivoPct = o.toDouble(); render(); updateMax() }) }
            }
            render()
        })
        maxOut = Ui.text(this, "", 22f, Ui.GREEN).apply { typeface = Ui.spartan(context, 700); setPadding(0, Ui.dp(context, 10), 0, 0) }
        c.addView(maxOut)
        ComprasUi.onChange(maxVenta) { updateMax() }
        return c
    }

    private fun updateMax() {
        if (!::maxOut.isInitialized) return
        val v = maxVenta.value() ?: 0.0
        if (v <= 0) { maxOut.text = ""; return }
        // como si fuera una prenda más en el paquete
        val max = Profit.maxBs(base(items().size + 1).copy(venta = v), objetivo.toDouble())
        maxOut.setTextColor(if (max > 0) Ui.GREEN else Ui.RED)
        maxOut.text = if (max > 0) "Pagá hasta ${Profit.bs(Math.floor(max))}" else "A ese precio no llegás a +$objetivo%"
    }

    override fun onResume() {
        super.onResume()
        if (::pasanteBox.isInitialized) {
            val list = db.pasantes()
            pasante = pasante?.let { cur -> list.firstOrNull { it.id == cur.id } } ?: if (prefs.lastPasante == 0L) list.firstOrNull() else null
            renderPasante(list); update()
        }
    }

    // ---------- guardar ----------
    private fun save() {
        val filled = items()
        if (filled.isEmpty()) { Toast.makeText(this, if (loteMode) "Poné la cantidad y el precio del lote" else "Cargá al menos una prenda con su precio en Bs", Toast.LENGTH_SHORT).show(); return }
        val b = base(filled.size)
        val abiertos = db.paquetes().filter { it.status == "ARMANDO" }
        val names = listOf("＋ Paquete nuevo") + abiertos.map { "${it.label}  ·  ${db.prendas(it.id).size} prendas" }
        AlertDialog.Builder(this).setTitle("¿Dónde las guardo?").setItems(names.toTypedArray()) { _, which ->
            val paqId = if (which > 0) abiertos[which - 1].id else db.savePaquete(Paquete(0, System.currentTimeMillis(),
                "Paquete " + java.text.SimpleDateFormat("dd/MM", java.util.Locale.getDefault()).format(java.util.Date()),
                pasante?.id, "", b.guiaBs, if (pasante == null) b.pasante.takeIf { it > 0 } else null, b.envioArs, rate, "ARMANDO", ""))
            filled.forEachIndexed { i, r ->
                db.savePrenda(Prenda(0, paqId, System.currentTimeMillis() + i, r.descr, r.bs, r.venta, "COMPRADA", null, null,
                    intent.getStringExtra("vendedor"), intent.getStringExtra("grupo")))
            }
            Toast.makeText(this, "✓ ${filled.size} prendas guardadas", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, PaqueteActivity::class.java).putExtra("id", paqId))
            finish()
        }.show()
    }
}
