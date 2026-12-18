package com.gorditaancha.radar.ui

import android.app.Activity
import android.os.Bundle
import android.widget.EditText
import android.widget.Toast
import com.gorditaancha.radar.data.RadarDb
import com.gorditaancha.radar.engine.Category
import com.gorditaancha.radar.service.Radar

/** Editar palabras clave: una por renglón, por categoría. */
class KeywordsActivity : Activity() {

    private val fields = linkedMapOf<Category, EditText>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = RadarDb.get(this)
        val root = Ui.column(this)
        root.addView(Ui.title(this, "PALABRAS CLAVE"))
        root.addView(Ui.text(this, "Una palabra o frase por renglón. No hace falta poner tildes ni mayúsculas: " +
            "\"Liquidación\" y \"liquidacion\" son lo mismo. Los plurales simples se detectan solos.", 13f, Ui.MUTED))
        for (cat in Category.entries) {
            val card = Ui.card(this)
            val pts = if (cat.points > 0) "+${cat.points} pts" else "descarta el mensaje"
            card.addView(Ui.text(this, "${cat.label}  ·  $pts", 15f, if (cat == Category.NEGATIVE) Ui.RED else Ui.GOLD, true))
            card.addView(Ui.text(this, cat.help, 12f, Ui.MUTED))
            val et = Ui.input(this, db.keywords(cat).joinToString("\n"), multiline = true)
            fields[cat] = et
            card.addView(et)
            root.addView(card)
        }
        root.addView(Ui.button(this, "Guardar cambios", true) { save() })
        setContentView(Ui.scroll(this, root))
    }

    private fun save() {
        val db = RadarDb.get(this)
        fields.forEach { (cat, et) -> db.replaceKeywords(cat, et.text.toString().split('\n')) }
        Radar.reload()
        Toast.makeText(this, "Guardado", Toast.LENGTH_SHORT).show()
        finish()
    }
}
