package com.gorditaancha.radar.engine

enum class Priority(val label: String, val emoji: String) {
    ALTA("ALTA", "🔴"), MEDIA("MEDIA", "🟠"), BAJA("BAJA", "🟡"), NINGUNA("—", "");
}

data class Match(val category: Category, val term: String, val found: String, val fuzzy: Boolean = false)

data class Analysis(
    val score: Int,
    val priority: Priority,
    val matches: List<Match>,
    val reasons: List<String>,
    val price: String?,
    /** Coincidió con una palabra de Spotter: va siempre como ALTA y con su sonido propio. */
    val spotter: Boolean = false,
    /** Pasó la "puerta de entrada" (marca, o prenda + señal de venta) y no tiene exclusiones. */
    val relevant: Boolean = false,
) {
    /** Palabras clave que coincidieron (sin exclusiones), para aprender de tus gustos. */
    fun terms(): List<String> = matches.filter { it.category != Category.NEGATIVE }.map { it.term }.distinct()

    val isOpportunity get() = priority != Priority.NINGUNA

    /** "JNCO + Baggy + Liquido": lo que se muestra como "Detectado". */
    fun detectedSummary(): String =
        matches.filter { it.category != Category.NEGATIVE }
            .sortedBy { it.category.ordinal }
            .map { it.term.replaceFirstChar { c -> c.uppercase() } }
            .distinct().take(5).joinToString(" + ")

    /** La palabra más fuerte: sirve para el período de espera entre alertas. */
    fun topTerm(): String = matches.filter { it.category != Category.NEGATIVE }
        .minByOrNull { it.category.ordinal }?.term ?: ""
}

data class Thresholds(val alta: Int = 65, val media: Int = 40, val baja: Int = 25)

/**
 * El motor de detección. Recibe un mensaje y devuelve un puntaje con sus motivos.
 * Es Kotlin puro (no depende de Android) para poder probarlo en la computadora.
 */
/**
 * @param weights ajustes manuales por palabra (de los botones ▲ ▼): puntos que se suman o restan
 *                cuando esa palabra aparece. No cambian si el mensaje pasa la "puerta de entrada".
 */
class Detector(
    keywords: List<Keyword>,
    private val thresholds: Thresholds = Thresholds(),
    private val weights: Map<String, Int> = emptyMap(),
) {

    private class Compiled(val kw: Keyword, val normalized: String, val regex: Regex, val words: Int)

    private val compiled: List<Compiled> = keywords
        .map { it to Text.normalize(it.term) }
        .filter { it.second.isNotBlank() }
        .distinctBy { it.first.category to it.second }
        .map { (kw, n) ->
            val escaped = Regex.escape(n)
            // admite plurales simples: pantalon -> pantalones, campera -> camperas
            val r = Regex("(?<![a-z0-9])$escaped(s|es)?(?![a-z0-9])")
            Compiled(kw, n, r, n.split(' ').size)
        }

    /** Términos conocidos (para que el descubrimiento no sugiera lo que ya está cargado). */
    val knownTerms: Set<String> = compiled.flatMap { it.normalized.split(' ') + it.normalized }.toSet()

    companion object {
        val CROSS_EMOJIS = listOf("❌", "✖", "🚫", "⛔", "❎", "✖️")
        private val REACTION = Regex("^\\s*(reaccion[oó]|ha reaccionado|reacted|reagiu)(\\s|:|$)", RegexOption.IGNORE_CASE)
        fun isReaction(raw: String) = REACTION.containsMatchIn(raw)
    }

    private val strongIntent = setOf("liquido", "liquidacion", "remato", "remate", "urgente", "oportunidad", "regalado")
    private val priceRegex = Regex("(\\$\\s?\\d[\\d.]*|\\d[\\d.]*\\s?(mil|k|lucas|pesos|usd|dolares|dls))(?![a-z])")

    fun analyze(raw: String): Analysis {
        // Reacciones de WhatsApp ("Reaccionó con ❌ a: «...»") repiten el texto viejo: no son publicaciones nuevas
        if (isReaction(raw)) return Analysis(0, Priority.NINGUNA, emptyList(), listOf("Es una reacción, no un mensaje nuevo"), null)
        // ❌ 🚫 ✖ ⛔ en grupos de venta = vendido / no va
        val crossed = CROSS_EMOJIS.filter { raw.contains(it) }
        if (crossed.isNotEmpty()) return Analysis(0, Priority.NINGUNA, emptyList(),
            listOf("Exclusión: marcado con ${crossed.joinToString("")} (vendido / no va)"), null)
        val text = Text.normalize(raw)
        if (text.isBlank()) return Analysis(0, Priority.NINGUNA, emptyList(), emptyList(), null)
        val matches = mutableListOf<Match>()

        for (c in compiled) {
            val m = c.regex.find(text)
            if (m != null) matches += Match(c.kw.category, c.kw.term, m.value)
        }
        // Marcas mal escritas: "afliction", "true religon", "ed hardi"
        val tokens = Text.tokens(text)
        for (c in compiled) {
            if (c.kw.category != Category.BRAND && c.kw.category != Category.ARCHIVE && c.kw.category != Category.SPOTTER) continue
            if (c.normalized.length < 6) continue // nombres cortos (jnco, fubu) solo exactos
            if (matches.any { it.term == c.kw.term && it.category == c.kw.category }) continue
            val maxDist = if (c.normalized.length >= 10) 2 else 1
            for (i in 0..tokens.size - c.words) {
                val window = tokens.subList(i, i + c.words).joinToString(" ")
                if (window.length >= 4 && Text.levenshtein(window, c.normalized) <= maxDist) {
                    matches += Match(c.kw.category, c.kw.term, window, fuzzy = true); break
                }
            }
        }
        // si "maison margiela" y "margiela" matchean, queda una sola
        val dedupMatches = matches.filterNot { a ->
            matches.any { b -> b !== a && b.category == a.category && b.term.length > a.term.length && b.term.contains(a.term) }
        }

        val by = dedupMatches.groupBy { it.category }
        fun n(c: Category) = by[c]?.size ?: 0
        val reasons = mutableListOf<String>()
        var score = 0

        if (n(Category.SPOTTER) > 0) {
            score += Category.SPOTTER.points + minOf(20, 10 * (n(Category.SPOTTER) - 1))
            reasons += "🎯 Spotter: " + by[Category.SPOTTER]!!.joinToString { it.term }
        }
        if (n(Category.ARCHIVE) > 0) {
            score += Category.ARCHIVE.points + minOf(20, 10 * (n(Category.ARCHIVE) - 1))
            reasons += "Diseñador/archive: " + by[Category.ARCHIVE]!!.joinToString { it.term }
        }
        if (n(Category.BRAND) > 0) {
            val base = if (n(Category.ARCHIVE) > 0) 15 else Category.BRAND.points
            score += base + minOf(16, 8 * (n(Category.BRAND) - 1))
            reasons += "Marca buscada: " + by[Category.BRAND]!!.joinToString { it.term }
        }
        if (n(Category.GARMENT_HOT) > 0) {
            score += Category.GARMENT_HOT.points + minOf(10, 5 * (n(Category.GARMENT_HOT) - 1))
            reasons += "Prenda estrella: " + by[Category.GARMENT_HOT]!!.joinToString { it.term }
        } else if (n(Category.GARMENT) > 0) {
            score += Category.GARMENT.points
            reasons += "Prenda: " + by[Category.GARMENT]!!.joinToString { it.term }
        }
        if (n(Category.CONTEXT) > 0) {
            score += Category.CONTEXT.points * minOf(2, n(Category.CONTEXT))
            reasons += "Contexto: " + by[Category.CONTEXT]!!.joinToString { it.term }
        }
        if (n(Category.INTENT) > 0) {
            score += Category.INTENT.points
            if (by[Category.INTENT]!!.any { Text.normalize(it.term) in strongIntent }) score += 5
            reasons += "Intención de venta: " + by[Category.INTENT]!!.joinToString { it.term }
        }
        if (n(Category.QUANTITY) > 0) {
            score += Category.QUANTITY.points
            reasons += "Volumen/lote: " + by[Category.QUANTITY]!!.joinToString { it.term }
        }
        val price = priceRegex.find(text)?.value
        if (price != null) { score += 5; reasons += "Menciona precio: $price" }
        val tuned = dedupMatches.filter { it.category != Category.NEGATIVE }.map { it.term }.distinct()
            .mapNotNull { t -> weights[t]?.takeIf { it != 0 }?.let { t to it } }
        if (tuned.isNotEmpty()) {
            score += tuned.sumOf { it.second }
            reasons += "Tu ajuste: " + tuned.joinToString { (t, p) -> "$t ${if (p > 0) "+" else ""}$p" }
        }
        if (n(Category.NEGATIVE) > 0) {
            score += Category.NEGATIVE.points * n(Category.NEGATIVE)
            reasons += "Exclusión: " + by[Category.NEGATIVE]!!.joinToString { it.term }
        }
        if (dedupMatches.any { it.fuzzy }) reasons += "Marca escrita distinto: " +
            dedupMatches.filter { it.fuzzy }.joinToString { "\"${it.found}\" ≈ ${it.term}" }

        // Puerta de entrada: o hay una marca, o hay prenda + alguna señal de venta/contexto.
        val hasSpotter = n(Category.SPOTTER) > 0
        val hasBrand = n(Category.ARCHIVE) + n(Category.BRAND) > 0 || hasSpotter
        val hasGarment = n(Category.GARMENT_HOT) + n(Category.GARMENT) > 0
        val hasSignal = n(Category.INTENT) + n(Category.CONTEXT) + n(Category.QUANTITY) > 0
        val relevant = n(Category.NEGATIVE) == 0 && (hasBrand || (hasGarment && hasSignal))

        return Analysis(score, priorityFor(score, relevant, hasSpotter), dedupMatches, reasons, price,
            spotter = hasSpotter && relevant, relevant = relevant)
    }

    private fun priorityFor(score: Int, relevant: Boolean, spotter: Boolean) = when {
        !relevant -> Priority.NINGUNA
        spotter -> Priority.ALTA
        score >= thresholds.alta -> Priority.ALTA
        score >= thresholds.media -> Priority.MEDIA
        score >= thresholds.baja -> Priority.BAJA
        else -> Priority.NINGUNA
    }

    /** Suma (o resta) los puntos de tus gustos y recalcula la prioridad. No convierte en oportunidad algo irrelevante. */
    fun withBonus(a: Analysis, bonus: Int, reason: String?): Analysis {
        if (bonus == 0 || !a.relevant) return a
        val score = a.score + bonus
        return a.copy(score = score, priority = priorityFor(score, a.relevant, a.spotter),
            reasons = a.reasons + listOfNotNull(reason))
    }
}
