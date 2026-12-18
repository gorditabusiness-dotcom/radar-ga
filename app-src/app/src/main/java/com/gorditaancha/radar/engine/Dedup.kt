package com.gorditaancha.radar.engine

/** Dónde guarda el deduplicador lo que ya vio. En la app es la base de datos; en las pruebas, memoria. */
interface SeenStore {
    /** true si la clave ya estaba; si no estaba, la guarda con la hora dada. */
    fun checkAndPut(key: String, now: Long, windowMs: Long): Boolean
}

class MemorySeenStore : SeenStore {
    private val map = HashMap<String, Long>()
    override fun checkAndPut(key: String, now: Long, windowMs: Long): Boolean {
        val prev = map[key]
        if (prev != null && now - prev < windowMs) return true
        map[key] = now
        return false
    }
}

enum class DedupResult { NEW, DUPLICATE, COOLDOWN }

/**
 * Evita alertas repetidas.
 *
 * WhatsApp vuelve a publicar la misma notificación cada vez que llega un mensaje
 * nuevo al grupo (con todos los anteriores adentro), así que sin esto cada mensaje
 * se procesaría varias veces.
 *
 *  - DUPLICATE: el mismo texto en el mismo grupo dentro de la ventana (por defecto 24 h).
 *  - COOLDOWN: misma persona, mismo grupo y misma marca/prenda principal dentro del
 *    período de espera (por defecto 30 min). Se guarda pero no vuelve a sonar.
 */
class Deduper(
    private val store: SeenStore,
    var duplicateWindowMs: Long = 24 * 60 * 60 * 1000L,
    var cooldownMs: Long = 30 * 60 * 1000L,
) {
    fun check(group: String, sender: String?, text: String, topTerm: String, now: Long): DedupResult {
        val norm = Text.normalize(text)
        if (store.checkAndPut("d:" + Text.hash("$group|$norm"), now, duplicateWindowMs)) return DedupResult.DUPLICATE
        if (topTerm.isNotBlank() && store.checkAndPut("c:" + Text.hash("$group|${sender ?: ""}|$topTerm"), now, cooldownMs))
            return DedupResult.COOLDOWN
        return DedupResult.NEW
    }
}

/**
 * Interpreta los títulos de notificación de versiones de WhatsApp que no usan
 * el formato de "conversación": "Juan @ Ventas Mayoristas" o "Ventas Mayoristas: Juan".
 */
object TitleParser {
    private val COUNT_SUFFIX = Regex("\\s*\\(\\d+\\s+\\p{L}+\\)\\s*$")

    fun cleanGroup(title: String): String = COUNT_SUFFIX.replace(title, "").trim()

    /** Devuelve (grupo, remitente) o null si no parece un grupo. */
    fun parse(title: String): Pair<String, String>? {
        val t = cleanGroup(title)
        val at = t.indexOf(" @ ")
        if (at > 0) return t.substring(at + 3).trim() to t.substring(0, at).trim()
        val colon = t.lastIndexOf(": ")
        if (colon > 0) return t.substring(0, colon).trim() to t.substring(colon + 2).trim()
        return null
    }
}
