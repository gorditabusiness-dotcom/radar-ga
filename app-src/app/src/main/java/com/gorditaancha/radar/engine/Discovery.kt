package com.gorditaancha.radar.engine

/**
 * Detección de marcas o términos nuevos.
 *
 * Mira los mensajes que ya parecen de venta de ropa y busca palabras que
 * podrían ser marcas que todavía no cargaste:
 *  - palabras escritas con mayúscula ("vendo buzo Nautica")
 *  - la palabra que viene justo después de una prenda ("campera alpha", "jean levis")
 *
 * No modifica nada: solo devuelve candidatos. La app los cuenta y, cuando uno
 * aparece en varios mensajes distintos, te lo sugiere para aprobar o descartar.
 */
object Discovery {

    private val STOP = setOf(
        // castellano común
        "a", "al", "algo", "alguien", "ante", "aca", "ahi", "asi", "bien", "buen", "buena", "buenas", "buenos",
        "con", "como", "cual", "de", "del", "desde", "dia", "dias", "donde", "el", "ella", "en", "entre", "es",
        "esa", "ese", "eso", "esta", "este", "esto", "estan", "hay", "hola", "hoy", "la", "las", "le", "les",
        "lo", "los", "mas", "me", "mi", "mis", "muy", "nada", "ni", "no", "nos", "o", "para", "pero", "por",
        "porque", "que", "se", "si", "sin", "sobre", "solo", "son", "su", "sus", "tambien", "te", "todo",
        "todos", "tu", "un", "una", "uno", "unos", "unas", "y", "ya", "yo", "gente", "grupo", "chicos", "chicas",
        "gracias", "saludos", "manana", "semana", "ahora", "nuevo", "nueva", "nuevos", "nuevas", "usado", "usada",
        "estado", "excelente", "impecable", "perfecto", "perfecta", "detalle", "detalles", "foto", "fotos",
        "video", "privado", "priv", "md", "dm", "info", "envio", "envios", "retiro", "zona", "caba", "gba",
        "capital", "provincia", "mercado", "pago", "transferencia", "efectivo", "cuotas", "sena", "talle",
        "talles", "medida", "medidas", "color", "colores", "negro", "negra", "blanco", "blanca", "azul", "rojo",
        "roja", "gris", "verde", "celeste", "rosa", "beige", "marron", "bordo", "hombre", "mujer", "unisex",
        "nino", "nina", "kids", "s", "m", "l", "xs", "xl", "xxl", "xxxl", "u", "x", "c", "pack", "par",
        "manga", "larga", "corta", "tiro", "alto", "bajo", "recto", "chupin", "slim", "fit", "regular",
        "mil", "lucas", "pesos", "precio", "precios", "valor", "consultar", "consulten", "escribir", "escribime",
        "interesados", "interesa", "disponible", "vendo", "venta", "liquido", "remato", "tengo", "quedaron",
        "original", "originales", "importado", "importada", "importados", "vintage", "lindo", "linda", "lindos",
        "hermoso", "hermosa", "tela", "algodon", "cuero", "eco", "sintetico", "jean", "jeans"
    )

    private val CAP_WORD = Regex("\\b([A-Z][A-Za-z0-9&'-]{2,}(?:\\s+[A-Z][A-Za-z0-9&'-]{2,})?)\\b")

    /**
     * @param raw texto original (se necesita para ver mayúsculas)
     * @param analysis resultado del detector para ese mismo mensaje
     * @param known términos ya cargados (normalizados)
     */
    fun candidates(raw: String, analysis: Analysis, known: Set<String>): Set<String> {
        val cats = analysis.matches.map { it.category }.toSet()
        val looksLikeClothesSale = (Category.GARMENT in cats || Category.GARMENT_HOT in cats) &&
            (Category.INTENT in cats || Category.QUANTITY in cats || Category.CONTEXT in cats) &&
            Category.NEGATIVE !in cats
        if (!looksLikeClothesSale) return emptySet()

        val out = mutableSetOf<String>()

        // 1) Palabras con mayúscula que no están al principio de una oración
        val sentenceStarts = Regex("(^|[.!?\\n]\\s*)([A-ZÁÉÍÓÚÑ][a-záéíóúñ]+)").findAll(raw).map { it.groupValues[2] }.toSet()
        val upperShouting = raw.count { it.isUpperCase() } > raw.count { it.isLowerCase() } // mensaje todo en mayúsculas
        if (!upperShouting) {
            for (m in CAP_WORD.findAll(raw)) {
                val w = m.groupValues[1]
                if (w in sentenceStarts) continue
                add(out, Text.normalize(w), known)
            }
        }
        // 2) La palabra después de una prenda: "buzo nautica", "campera alpha industries"
        val norm = Text.normalize(raw)
        val tokens = Text.tokens(norm)
        val garmentTerms = analysis.matches
            .filter { it.category == Category.GARMENT || it.category == Category.GARMENT_HOT }
            .map { Text.normalize(it.found) }
        for (g in garmentTerms) {
            val gTokens = g.split(' ')
            for (i in 0..tokens.size - gTokens.size - 1) {
                if (tokens.subList(i, i + gTokens.size) == gTokens) {
                    add(out, tokens[i + gTokens.size], known)
                }
            }
        }
        return out
    }

    private fun add(out: MutableSet<String>, term: String, known: Set<String>) {
        val t = term.trim()
        if (t.length < 3 || t.length > 30) return
        if (t.any { it.isDigit() } && t.all { it.isDigit() || it == '.' }) return
        val words = t.split(' ')
        if (words.all { it in STOP }) return
        if (t in known || words.all { it in known || it in STOP }) return
        // plural de algo conocido ("buzos")
        if (t.endsWith("s") && (t.dropLast(1) in known || t.dropLast(2) in known)) return
        out += t
    }
}
