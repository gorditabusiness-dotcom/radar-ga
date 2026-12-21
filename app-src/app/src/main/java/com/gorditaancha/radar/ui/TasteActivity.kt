package com.gorditaancha.radar.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.gorditaancha.radar.data.RadarDb
import com.gorditaancha.radar.data.TasteRow
import com.gorditaancha.radar.engine.Feedback
import com.gorditaancha.radar.engine.Taste

/**
 * "Tus gustos": lo que el radar aprendió de tus botones (Hablarle, Me interesa, Descartar).
 * Muestra qué palabras y vendedores suben o bajan, y cuántos puntos.
 */
class TasteActivity : Activity() {

    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = Ui.column(this, 18)
        Ui.screen(this, Ui.scroll(this, root))
        render()
    }

    private fun render() {
        root.removeAllViews()
        root.addView(Ui.topBar(this, "TUS GUSTOS", "Lo que el radar aprendió de tus botones"))
        val rows = RadarDb.get(this).tasteRows()
        val terms = rows.filter { it.key.startsWith("t:") }
        val sellers = rows.filter { it.key.startsWith("s:") }

        root.addView(Ui.card(this).apply {
            addView(Ui.text(context, "Cómo funciona", 15f, Ui.GOLD, true))
            addView(Ui.text(context, "💬 Hablarle suma 2 · ♡ Me interesa suma 1 · Descartar resta 1.\n" +
                "Con eso cada palabra y cada vendedor suben o bajan hasta 4 puntos, y en total nunca más de " +
                "${Taste.MAX_UP}. Es un empujoncito para ordenar mejor, no cambia tus reglas.", 13f, Ui.MUTED)
                .apply { setPadding(0, Ui.dp(context, 6), 0, 0) })
        })

        if (rows.isEmpty()) {
            root.addView(Ui.card(this, 24).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(Ui.text(context, "♡", 30f, Ui.GOLD).apply { gravity = Gravity.CENTER })
                addView(Ui.text(context, "Todavía no aprendió nada. Usá Hablarle, Me interesa y Descartar en tus oportunidades.",
                    14f, Ui.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 8), 0, 0) })
            })
            return
        }

        section("Lo que más te interesa", terms.filter { it.likes > it.dislikes }.take(30), Ui.GREEN)
        section("Vendedores top", sellers.filter { it.likes > it.dislikes }.take(20), Ui.GOLD)
        section("Lo que solés descartar", terms.filter { it.dislikes > it.likes }.sortedByDescending { it.dislikes - it.likes }.take(30), Ui.RED)
        section("Vendedores que descartás", sellers.filter { it.dislikes > it.likes }.take(20), Ui.RED)

        root.addView(Ui.spacer(this, 8))
        root.addView(Ui.button(this, "Borrar lo aprendido") {
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setMessage("¿Borrar todo lo que aprendió de tus botones? Tus palabras clave no se tocan.")
                .setPositiveButton("Borrar") { _, _ -> RadarDb.get(this).clearTaste(); render() }
                .setNegativeButton("Cancelar", null).show()
        })
    }

    private fun section(title: String, list: List<TasteRow>, color: Int) {
        if (list.isEmpty()) return
        root.addView(Ui.sectionTitle(this, title))
        val card = Ui.card(this, 14)
        list.forEachIndexed { i, r ->
            val pts = if (r.key.startsWith("s:")) Taste.sellerPoints(Feedback(r.likes, r.dislikes)) else Taste.termPoints(Feedback(r.likes, r.dislikes))
            card.addView(Ui.row(this).apply {
                setPadding(0, Ui.dp(context, 8), 0, Ui.dp(context, 8))
                addView(Ui.text(context, r.key.drop(2), 15f, Ui.TEXT).apply {
                    typeface = Ui.spartan(context, 600)
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                })
                addView(Ui.text(context, "♡${r.likes}  ✕${r.dislikes}", 12f, Ui.MUTED).apply { setPadding(0, 0, Ui.dp(context, 10), 0) })
                addView(Ui.chip(context, (if (pts > 0) "+" else "") + pts, color, filled = pts != 0, size = 11f))
            })
            if (i < list.size - 1) card.addView(View(this).apply {
                setBackgroundColor(Ui.BORDER); layoutParams = LinearLayout.LayoutParams(-1, 1)
            })
        }
        root.addView(card)
    }
}
