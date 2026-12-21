package com.gorditaancha.radar.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import com.gorditaancha.radar.data.ComprasDb
import com.gorditaancha.radar.data.ComprasPrefs
import com.gorditaancha.radar.data.Paquete
import com.gorditaancha.radar.data.Prenda
import com.gorditaancha.radar.engine.CalcInput
import com.gorditaancha.radar.engine.Pasante
import com.gorditaancha.radar.engine.Profit
import com.gorditaancha.radar.ui.ComprasUi.value

/**
 * Calculadora del pilchero: precio en Bs -> costo real en pesos (con guía, pasante y envío repartidos),
 * ganancia al precio que pensás vender, qué queda si la rebajás, precio piso y hasta cuánto pagar.
 */
class CalcActivity : Activity() {

    private lateinit var prefs: ComprasPrefs
    private lateinit var db: ComprasDb
    private lateinit var resultBox: LinearLayout
    private lateinit var maxBox: LinearLayout
    private lateinit var pasanteBox: LinearLayout
    private lateinit var oneBs: android.widget.TextView

    private lateinit var bs: EditText
    private lateinit var prendas: EditText
    private lateinit var guia: EditText
    private lateinit var envio: EditText
    private lateinit var venta: EditText
    private lateinit var r1: EditText
    private lateinit var r2: EditText
    private lateinit var comision: EditText
    private lateinit var extra: EditText
    private lateinit var objetivo: EditText
    private lateinit var manual: EditText

    private var rate = 0.0065
    /** null = monto a mano */
    private var pasante: Pasante? = null
    private var manualEnBs = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = ComprasPrefs(this); db = ComprasDb.get(this)
        rate = prefs.rate
        val pasantes = db.pasantes()
        pasante = pasantes.firstOrNull { it.id == prefs.lastPasante } ?: pasantes.firstOrNull()

        val root = Ui.column(this, 18)
        Ui.screen(this, Ui.scroll(this, root))
        root.addView(Ui.topBar(this, "CALCULADORA", "Cuánto te sale de verdad y cuánto ganás"))
        intent.getStringExtra("descr")?.let { d ->
            root.addView(Ui.card(this).apply {
                addView(Ui.label(context, "Del mensaje"))
                addView(Ui.text(context, d, 13.5f, Ui.MUTED).apply { maxLines = 4; setPadding(0, Ui.dp(context, 6), 0, 0) })
            })
        }

        // --- compra ---
        bs = ComprasUi.num(this, intent.getDoubleExtra("bs", 0.0).takeIf { it > 0 }, "ej. 150").apply { textSize = 22f }
        prendas = ComprasUi.num(this, intent.getIntExtra("prendas", 1).toDouble(), "1")
        root.addView(Ui.card(this).apply {
            addView(Ui.label(context, "La compra", Ui.GOLD))
            addView(Ui.spacer(context, 10))
            addView(ComprasUi.pair(context,
                ComprasUi.field(context, "Precio de la prenda (Bs)", bs, 1.6f),
                ComprasUi.field(context, "Prendas en el paquete", prendas, 1f, last = true)))
            addView(Ui.text(context, "La guía, el pasante y el envío se reparten entre todas las prendas del paquete.", 12f, Ui.FAINT))
        })

        // --- cambio ---
        oneBs = Ui.text(this, "", 12.5f, Ui.MUTED)
        root.addView(Ui.card(this).apply {
            addView(Ui.row(context).apply {
                addView(Ui.label(context, "Cambio  (Bs ÷ cambio = pesos)", Ui.GOLD)); addView(Ui.grow(context)); addView(oneBs)
            })
            addView(Ui.spacer(context, 10))
            addView(ComprasUi.rateChips(context, { rate }) { rate = it; prefs.rate = it; update() })
        })

        // --- costos del paquete ---
        guia = ComprasUi.num(this, prefs.guiaBs, "20")
        envio = ComprasUi.num(this, null, "0")
        manual = ComprasUi.num(this, null, "monto")
        pasanteBox = Ui.column(this, 0)
        root.addView(Ui.card(this).apply {
            addView(Ui.label(context, "Costos del paquete", Ui.GOLD))
            addView(Ui.spacer(context, 10))
            addView(ComprasUi.pair(context,
                ComprasUi.field(context, "Guía (Bs)", guia, 1f),
                ComprasUi.field(context, "Envío en Argentina ($)", envio, 1f, last = true)))
            addView(Ui.label(context, "Pasante").apply { setPadding(Ui.dp(context, 4), 0, 0, Ui.dp(context, 6)) })
            addView(pasanteBox)
        })
        renderPasante(pasantes)

        // --- venta ---
        venta = ComprasUi.num(this, null, "ej. 45000").apply { textSize = 20f }
        r1 = ComprasUi.num(this, prefs.rebaja1.toDouble())
        r2 = ComprasUi.num(this, prefs.rebaja2.toDouble())
        comision = ComprasUi.num(this, prefs.comisionPct, "0")
        extra = ComprasUi.num(this, prefs.extraArs, "0")
        root.addView(Ui.card(this).apply {
            addView(Ui.label(context, "La venta", Ui.GOLD))
            addView(Ui.spacer(context, 10))
            addView(ComprasUi.field(context, "Precio estimado de venta ($)", venta))
            addView(ComprasUi.pair(context,
                ComprasUi.field(context, "Si no sale: −%", r1, 1f),
                ComprasUi.field(context, "Y si no: −%", r2, 1f, last = true)))
            addView(ComprasUi.pair(context,
                ComprasUi.field(context, "Comisión venta %", comision, 1f),
                ComprasUi.field(context, "Otros por prenda ($)", extra, 1f, last = true)))
        })

        resultBox = Ui.column(this, 0)
        root.addView(resultBox)

        // --- hasta cuánto pagar ---
        objetivo = ComprasUi.num(this, prefs.objetivoPct, "100")
        maxBox = Ui.column(this, 0)
        root.addView(Ui.card(this).apply {
            addView(Ui.label(context, "¿Hasta cuánto puedo pagar?", Ui.GOLD))
            addView(Ui.spacer(context, 10))
            addView(ComprasUi.field(context, "Quiero ganar (% sobre lo que pongo)", objetivo))
            addView(maxBox)
        })

        root.addView(Ui.wideButton(this, "＋ Guardar en un paquete", primary = true) { saveToPackage() })

        ComprasUi.onChange(bs, prendas, guia, envio, venta, r1, r2, comision, extra, objetivo, manual) { update() }
        update()
    }

    private fun renderPasante(list: List<Pasante>) {
        pasanteBox.removeAllViews()
        val flow = FlowLayout(this)
        list.forEach { p -> flow.addView(Ui.filterChip(this, p.name, pasante?.id == p.id) {
            pasante = p; prefs.lastPasante = p.id; renderPasante(list); update() }) }
        flow.addView(Ui.filterChip(this, "✎ A mano", pasante == null) { pasante = null; renderPasante(list); update() })
        flow.addView(Ui.filterChip(this, "＋ Pasante", false) {
            startActivity(Intent(this, PasantesActivity::class.java)) })
        pasanteBox.addView(flow)
        val p = pasante
        if (p == null) {
            (manual.parent as? android.view.ViewGroup)?.removeView(manual)
            pasanteBox.addView(Ui.spacer(this, 8))
            pasanteBox.addView(ComprasUi.pair(this, ComprasUi.field(this, "Lo que cobra por el paquete", manual, 1.4f),
                ComprasUi.field(this, "En", FlowLayout(this).apply {
                    addView(Ui.filterChip(context, "Bs", manualEnBs) { manualEnBs = true; renderPasante(list); update() })
                    addView(Ui.filterChip(context, "$", !manualEnBs) { manualEnBs = false; renderPasante(list); update() })
                }, 1f, last = true)))
        } else {
            val n = (prendas.value() ?: 1.0).toInt().coerceAtLeast(1)
            val fee = p.fee(n)
            pasanteBox.addView(Ui.text(this, "${p.tierLabel(n)} → " + (if (p.enBs) Profit.bs(fee) else Profit.ars(fee)) +
                (if (fee == 0.0) "  (cargale la tarifa en Pasantes)" else ""), 13f, Ui.MUTED).apply {
                setPadding(Ui.dp(context, 4), Ui.dp(context, 8), 0, 0); tag = "tier"
            })
        }
    }

    private fun input(): CalcInput {
        val n = (prendas.value() ?: 1.0).toInt().coerceAtLeast(1)
        val p = pasante
        return CalcInput(bs = bs.value() ?: 0.0, prendas = n, rate = rate, guiaBs = guia.value() ?: 0.0,
            pasante = p?.fee(n) ?: (manual.value() ?: 0.0), pasanteEnBs = p?.enBs ?: manualEnBs,
            envioArs = envio.value() ?: 0.0, extraArs = extra.value() ?: 0.0, venta = venta.value() ?: 0.0,
            comisionPct = comision.value() ?: 0.0)
    }

    private fun update() {
        oneBs.text = Profit.oneBs(rate)
        guia.value()?.let { prefs.guiaBs = it }
        comision.value()?.let { prefs.comisionPct = it }
        extra.value()?.let { prefs.extraArs = it }
        objetivo.value()?.let { prefs.objetivoPct = it }
        r1.value()?.let { prefs.rebaja1 = it.toInt() }
        r2.value()?.let { prefs.rebaja2 = it.toInt() }
        // el tramo del pasante cambia con la cantidad de prendas
        pasante?.let { p ->
            val n = (prendas.value() ?: 1.0).toInt().coerceAtLeast(1)
            val fee = p.fee(n)
            pasanteBox.findViewWithTag<android.widget.TextView>("tier")?.text =
                "${p.tierLabel(n)} → " + (if (p.enBs) Profit.bs(fee) else Profit.ars(fee))
        }
        val i = input()
        resultBox.removeAllViews()
        if (i.bs > 0) resultBox.addView(ComprasUi.result(this, Profit.calc(i, prefs.rebajas), i.venta, rate))
        maxBox.removeAllViews()
        if (i.venta > 0) {
            val obj = objetivo.value() ?: 100.0
            val max = Profit.maxBs(i, obj)
            maxBox.addView(Ui.text(this, if (max > 0) "Pagá hasta ${Profit.bs(Math.floor(max))}" else "A ese precio no llegás a ese %",
                22f, if (max > 0) Ui.GREEN else Ui.RED).apply { typeface = Ui.spartan(context, 700) })
            maxBox.addView(Ui.text(this, "Vendiéndola a ${Profit.ars(i.venta)} y ganando ${obj.toInt()}% sobre todo lo que ponés.", 12.5f, Ui.MUTED))
        } else maxBox.addView(Ui.text(this, "Poné el precio de venta y te digo el máximo en Bs para negociar.", 12.5f, Ui.FAINT))
    }

    override fun onResume() {
        super.onResume()
        if (::pasanteBox.isInitialized) {
            val list = db.pasantes()
            if (pasante == null && list.isNotEmpty() && prefs.lastPasante == 0L) pasante = list.first()
            pasante = pasante?.let { cur -> list.firstOrNull { it.id == cur.id } }
            renderPasante(list); update()
        }
    }

    private fun saveToPackage() {
        val i = input()
        if (i.bs <= 0) { android.widget.Toast.makeText(this, "Poné el precio en Bs", android.widget.Toast.LENGTH_SHORT).show(); return }
        val descr = Ui.input(this, intent.getStringExtra("descr")?.take(80) ?: "", "Qué es (ej. Jean JNCO 34)")
        val abiertos = db.paquetes().filter { it.status == "ARMANDO" }
        val names = abiertos.map { "${it.label}  ·  ${db.prendas(it.id).size} prendas" } + "＋ Paquete nuevo"
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(context, 20), Ui.dp(context, 8), Ui.dp(context, 20), 0); addView(descr)
        }
        AlertDialog.Builder(this).setTitle("Guardar prenda").setView(box)
            .setPositiveButton("Elegir paquete") { _, _ ->
                AlertDialog.Builder(this).setTitle("¿A qué paquete?").setItems(names.toTypedArray()) { _, which ->
                    val paqId = if (which < abiertos.size) abiertos[which].id else db.savePaquete(Paquete(0, System.currentTimeMillis(),
                        "Paquete " + java.text.SimpleDateFormat("dd/MM", java.util.Locale.getDefault()).format(java.util.Date()),
                        pasante?.id, "", i.guiaBs, if (pasante == null) i.pasante.takeIf { it > 0 } else null, i.envioArs, rate, "ARMANDO", ""))
                    db.savePrenda(Prenda(0, paqId, System.currentTimeMillis(), descr.text.toString().trim().ifEmpty { "Prenda" },
                        i.bs, i.venta, "COMPRADA", null, null, intent.getStringExtra("vendedor"), intent.getStringExtra("grupo")))
                    startActivity(Intent(this, PaqueteActivity::class.java).putExtra("id", paqId))
                    finish()
                }.show()
            }.setNegativeButton("Cancelar", null).show()
    }
}
