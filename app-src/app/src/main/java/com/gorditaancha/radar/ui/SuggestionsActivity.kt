package com.gorditaancha.radar.ui

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import com.gorditaancha.radar.data.RadarDb
import com.gorditaancha.radar.engine.Category
import com.gorditaancha.radar.service.Radar

/**
 * Marcas o términos nuevos que el radar vio repetirse en mensajes de venta.
 * Nada se agrega solo: vos aprobás o descartás.
 */
class SuggestionsActivity : Activity() {

    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = Ui.column(this, 18)
        Ui.screen(this, Ui.scroll(this, root))
        render()
    }

    private fun render() {
        root.removeAllViews()
        root.addView(Ui.topBar(this, "MARCAS NUEVAS", "Lo que el radar vio repetirse y no tenés cargado"))
        root.addView(Ui.text(this, "Aparecieron ${RadarDb.SUGGEST_MIN} o más veces en mensajes de venta de ropa. " +
            "Nada se agrega solo: elegí dónde va o descartala.", 13f, Ui.MUTED).apply { setPadding(0, 0, 0, Ui.dp(context, 14)) })
        val list = RadarDb.get(this).suggestions()
        if (list.isEmpty()) root.addView(Ui.card(this, 24).apply {
            addView(Ui.text(context, "✦", 28f, Ui.FAINT).apply { gravity = android.view.Gravity.CENTER })
            addView(Ui.text(context, "No hay sugerencias por ahora. Van a ir apareciendo con el uso.", 14f, Ui.MUTED)
                .apply { gravity = android.view.Gravity.CENTER })
        })
        for (s in list) {
            val card = Ui.card(this)
            card.addView(Ui.row(this).apply {
                addView(Ui.text(context, s.term, 22f, Ui.TEXT).apply { typeface = Ui.spartan(context, 700) })
                addView(Ui.grow(context))
                addView(Ui.chip(context, "×${s.count}", Ui.GOLD, size = 12f))
            })
            card.addView(Ui.text(this, "Última vez ${Ui.ago(s.lastSeen)}", 12f, Ui.MUTED))
            card.addView(Ui.text(this, "“${s.example}”", 13.5f, Ui.TEXT).apply {
                setPadding(Ui.dp(context, 12), Ui.dp(context, 10), Ui.dp(context, 12), Ui.dp(context, 10))
                background = Ui.rounded(Ui.SURFACE_2, Ui.dpf(context, 12f))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, Ui.dp(context, 10), 0, Ui.dp(context, 12)) }
            })
            fun act(label: String, cat: Category?, primary: Boolean = false) = Ui.button(this, label, primary) {
                RadarDb.get(this).resolveSuggestion(s.term, cat); Radar.reload(); render()
            }
            card.addView(FlowLayout(this).apply {
                addView(act("Marca", Category.BRAND, true))
                addView(act("🎯 Spotter", Category.SPOTTER))
                addView(act("Archive", Category.ARCHIVE))
                addView(act("Prenda", Category.GARMENT))
                addView(act("Exclusión", Category.NEGATIVE))
                addView(act("Descartar", null))
            })
            root.addView(card)
        }
    }
}
