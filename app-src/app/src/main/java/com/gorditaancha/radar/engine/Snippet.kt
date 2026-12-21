package com.gorditaancha.radar.engine

/**
 * Arma un pedacito del mensaje para buscarlo dentro del chat de WhatsApp.
 * WhatsApp no permite abrir un mensaje puntual desde otra app, así que la app
 * copia este fragmento: en el chat tocás ⋮ > Buscar, pegás, y te lleva al mensaje.
 */
object Snippet {
    fun forSearch(text: String, detected: String): String {
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return ""
        val first = detected.split("+").map { Text.normalize(it).split(' ').first() }.firstOrNull { it.length >= 3 }
        var start = if (first == null) -1 else words.indexOfFirst { Text.normalize(it).contains(first) }
        if (start < 0) start = 0
        // 3 palabras alcanzan para encontrarlo y casi nunca repiten otro mensaje
        return words.drop(start).take(3).joinToString(" ").trim().take(60)
    }
}
