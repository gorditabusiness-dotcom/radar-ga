package com.gorditaancha.radar.engine

import java.text.Normalizer

/**
 * Herramientas de texto. Todo el motor trabaja sobre texto "normalizado":
 * minúsculas, sin tildes, sin emojis y con los espacios ordenados.
 * Así "Liquidación", "LIQUIDACION" y "liquidacion" son la misma palabra.
 */
object Text {

    private val DIACRITICS = Regex("\\p{Mn}+")
    private val NON_WORD = Regex("[^a-z0-9$()+.,/ ]")
    private val SPACES = Regex("\\s+")
    // "baaaaggy" -> "baaggy": los vendedores estiran letras para llamar la atención
    private val STRETCHED = Regex("([a-z])\\1{2,}")

    fun normalize(input: String): String {
        var s = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
        s = DIACRITICS.replace(s, "")
        s = s.replace('\n', ' ')
        s = NON_WORD.replace(s, " ")
        s = STRETCHED.replace(s) { m -> m.groupValues[1].repeat(2) }
        s = SPACES.replace(s, " ").trim()
        return s
    }

    /** Palabras sueltas (solo letras y números) de un texto ya normalizado. */
    fun tokens(normalized: String): List<String> =
        normalized.split(' ', ',', '.', '/', '(', ')', '+')
            .map { it.trim('$') }
            .filter { it.isNotBlank() }

    /** Distancia de edición: cuántas letras hay que cambiar para pasar de a a b. */
    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    /** Hash corto y estable para deduplicar sin guardar el texto. */
    fun hash(s: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return md.digest(s.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    }
}
