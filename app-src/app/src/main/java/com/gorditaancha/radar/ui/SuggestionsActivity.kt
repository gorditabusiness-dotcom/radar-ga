package com.gorditaancha.radar.ui

import android.app.Activity
import android.os.Bundle
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.gorditaancha.radar.alert.Alerts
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
        root = Ui.column(this)
        setContentView(Ui.scroll(this, root))
        render()
    }

    private fun render() {
        root.removeAllViews()
        root.addView(Ui.title(this, "MARCAS NUEVAS"))
        root.addView(Ui.text(this, "Palabras que aparecieron ${RadarDb.SUGGEST_MIN} o más veces en mensajes de venta de ropa " +
            "y que todavía no tenés cargadas. Elegí dónde agregarlas o descartalas.", 13f, Ui.MUTED))
        val list = RadarDb.get(this).suggestions()
        if (list.isEmpty()) root.addView(Ui.text(this, "\nNo hay sugerencias por ahora. Van a ir apareciendo con el uso.", 14f, Ui.MUTED))
        for (s in list) {
            val card = Ui.card(this)
            card.addView(Ui.text(this, s.term, 18f, Ui.CHROME, true))
            card.addView(Ui.text(this, "Visto ${s.count} veces · último ${Alerts.time(s.lastSeen)}", 12f, Ui.MUTED))
            card.addView(Ui.text(this, "Ej.: \"${s.example}\"", 13f))
            fun act(label: String, cat: Category?, primary: Boolean = false) = Ui.button(this, label, primary) {
                RadarDb.get(this).resolveSuggestion(s.term, cat); Radar.reload(); render()
            }
            card.addView(HorizontalScrollView(this).apply {
                addView(Ui.row(this@SuggestionsActivity).apply {
                    addView(act("Marca Y2K", Category.BRAND, true))
                    addView(act("Archive", Category.ARCHIVE))
                    addView(act("Prenda", Category.GARMENT))
                    addView(act("Exclusión", Category.NEGATIVE))
                    addView(act("Descartar", null))
                })
            })
            root.addView(card)
        }
    }
}
