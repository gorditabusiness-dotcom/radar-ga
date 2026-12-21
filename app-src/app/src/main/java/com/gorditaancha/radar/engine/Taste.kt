package com.gorditaancha.radar.engine

/**
 * Tus gustos: lo que el radar aprende de tus botones.
 *
 *  - "Hablarle" (querés comprar) suma 2 a cada palabra y al vendedor.
 *  - "Me interesa" suma 1.
 *  - "Descartar" resta 1.
 *
 * El efecto es chico a propósito: como mucho ±8 puntos sobre el puntaje.
 * Sirve para desempatar y ordenar, no para cambiar tus reglas.
 */
data class Feedback(val likes: Int, val dislikes: Int)

object Taste {
    const val MAX_UP = 8
    const val MAX_DOWN = -8

    fun termPoints(f: Feedback) = (2 * f.likes - 2 * f.dislikes).coerceIn(-4, 4)
    fun sellerPoints(f: Feedback) = (2 * f.likes - 2 * f.dislikes).coerceIn(-4, 4)

    /** Devuelve los puntos extra y el motivo para mostrar ("Tus gustos: +6 (jnco, vendedor Mica)"). */
    fun bonus(terms: List<String>, sender: String?, lookup: (String) -> Feedback?): Pair<Int, String?> {
        val parts = mutableListOf<Pair<String, Int>>()
        for (t in terms) lookup("t:$t")?.let { termPoints(it) }?.takeIf { it != 0 }?.let { parts += t to it }
        if (!sender.isNullOrBlank()) lookup("s:$sender")?.let { sellerPoints(it) }?.takeIf { it != 0 }?.let { parts += "vendedor $sender" to it }
        if (parts.isEmpty()) return 0 to null
        val total = parts.sumOf { it.second }.coerceIn(MAX_DOWN, MAX_UP)
        if (total == 0) return 0 to null
        val sign = if (total > 0) "+" else ""
        return total to "Tus gustos: $sign$total (${parts.joinToString { it.first }})"
    }
}

/** Saca un número de WhatsApp usable en wa.me a partir de lo que trae la notificación o un contacto. */
object Phone {
    private val JID = Regex("^(\\d{8,15})@(s\\.whatsapp\\.net|c\\.us)")

    fun extract(name: String?, key: String?, uri: String?): String? {
        uri?.takeIf { it.startsWith("tel:") }?.let { normalize(it.removePrefix("tel:"))?.let { n -> return n } }
        key?.let { JID.find(it)?.groupValues?.get(1)?.let { n -> return n } }
        name?.let { if (it.trim().matches(Regex("^\\+?[\\d\\s().-]{8,}$"))) normalize(it)?.let { n -> return n } }
        return null
    }

    /** Pasa a formato internacional (Argentina por defecto): "11 2345-6789" -> "5491123456789". */
    fun normalize(raw: String): String? {
        var d = raw.filter { it.isDigit() }
        val intl = raw.trim().startsWith("+") || d.startsWith("00")
        if (d.startsWith("00")) d = d.drop(2)
        if (!intl) {
            if (d.startsWith("0")) d = d.drop(1)
            // celular argentino viejo: 11 15 2345 6789 -> 11 2345 6789
            if (d.length == 12 && d.substring(2, 4) == "15") d = d.take(2) + d.drop(4)
            if (d.length == 10) d = "549$d"
        }
        if (d.startsWith("54") && !d.startsWith("549") && d.length == 12) d = "549" + d.drop(2)
        return d.takeIf { it.length in 10..15 }
    }
}
