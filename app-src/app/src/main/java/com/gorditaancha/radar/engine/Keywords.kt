package com.gorditaancha.radar.engine

/**
 * Categorías de palabras clave. Cada una suma puntos distintos.
 * Los puntos se pueden ajustar acá sin tocar el resto del motor.
 */
enum class Category(val label: String, val points: Int, val help: String) {
    SPOTTER("Spotter", 80, "Lo que más te importa. Siempre es ALTA y suena con su propio sonido."),
    ARCHIVE("Diseñadores / archive", 55, "Marcas de diseñador. Una sola mención ya vale una alerta."),
    BRAND("Marcas Y2K / 2000s", 42, "Las marcas del universo dosmilero que buscás."),
    GARMENT_HOT("Prendas estrella", 20, "Las prendas que más te interesan (baggy, carpenter...)."),
    GARMENT("Prendas", 10, "Cualquier prenda. Suma poco sola, pero da contexto."),
    CONTEXT("Contexto / época", 12, "Palabras que sugieren pieza interesante: 2000s, importado, ancho..."),
    INTENT("Intención de venta", 15, "Palabras de venta: vendo, liquido, remato, me quedaron..."),
    QUANTITY("Lotes / cantidad", 20, "Señales de volumen: lote, fardo, por mayor..."),
    NEGATIVE("Exclusiones", -45, "Si aparece, el mensaje se descarta (busco, compro, réplica...).");

    companion object {
        fun fromName(n: String): Category? = entries.firstOrNull { it.name == n }
    }
}

data class Keyword(val category: Category, val term: String)

/** Lista inicial. Desde la app se pueden agregar, editar y borrar. */
object DefaultKeywords {

    val ARCHIVE = listOf(
        "dior homme", "dior", "christian dior", "saint laurent", "roberto cavalli", "cavalli", "just cavalli", "ysl", "number nine", "number (n)ine", "margiela",
        "maison margiela", "rick owens", "helmut lang", "raf simons", "jean paul gaultier",
        "vivienne westwood", "comme des garcons", "yohji yamamoto", "issey miyake",
        "undercover", "hysteric glamour", "dolce gabbana", "dsquared", "prada", "gucci",
        "versace", "moschino", "diesel", "miss sixty", "kenzo"
    )

    val BRAND = listOf(
        "jnco", "southpole", "ecko", "ecko unltd", "pelle pelle", "plpl", "sean john", "robins jean", "robins jeans", "robin jeans", "robin jean", "robins", "avirex",
        "ed hardy", "affliction", "true religion", "juicy couture", "evisu",
        "christian audigier", "karl kani", "tommy hilfiger", "tommy jeans", "la martina",
        "von dutch", "rocawear", "phat farm", "fubu", "akademiks", "enyce", "baby phat",
        "girbaud", "marithe francois girbaud", "lrg", "g-unit", "apple bottoms", "coogi",
        "nautica", "polo sport", "fila", "kappa", "starter", "dickies", "carhartt",
        "levis silvertab", "silvertab", "airwalk", "dc shoes", "etnies", "quiksilver",
        "billabong", "mossimo", "no fear", "bad boy", "everlast", "tapout", "rusty",
        "bensimon", "kosiuko", "ona saez", "wanama", "47 street", "ay not dead"
    )

    val GARMENT_HOT = listOf(
        "baggy", "carpenter", "wide leg", "cargo", "jorts", "bermuda de jean", "bermudas de jean",
        "varsity", "jersey", "trucker", "puffer", "track jacket", "chupin no"
    )

    val GARMENT = listOf(
        "jean", "jeans", "denim", "bermuda", "campera", "chaqueta", "buzo", "hoodie",
        "canguro", "remera", "camisa", "pantalon", "joggin", "jogger", "musculosa",
        "chaleco", "gorra", "cinturon", "rinonera", "short", "pollera", "vestido",
        "conjunto", "piloto", "rompeviento", "polar", "sweater", "cardigan"
    )

    val CONTEXT = listOf(
        "de los 2000", "dos mil", "dosmilero", "dosmilera", "y2k", "2000s", "90s", "noventoso",
        "vintage", "archive", "original", "originales", "importado", "importados", "importada", "importadas",
        "americano", "americanos", "americana", "americanas", "ropa americana", "ropa usa", "de usa", "yankee", "ancho", "anchos", "ancha", "anchas", "grande", "grandes", "oversize",
        "xxl", "xl", "talle grande", "rareza", "unico", "de coleccion", "bordado", "estampado"
    )

    val INTENT = listOf(
        "vendo", "venta", "disponible", "disponibles", "liquido", "liquidacion", "remato",
        "remate", "oportunidad", "urgente", "permuto", "me quedaron", "me quedo", "tengo",
        "ofrezco", "saldo", "precio", "consultar", "a la venta", "sale", "lo dejo", "los dejo",
        "por si interesa", "interesados", "promo", "oferta", "barato", "regalado",
        "drop", "dropcito", "actualizacion", "nuevo ingreso", "ingreso"
    )

    val QUANTITY = listOf(
        "lote", "lotes", "fardo", "fardos", "bulto", "por mayor", "mayorista", "por cantidad",
        "precio por cantidad", "docena", "kilo", "kilos", "x kilo", "surtido", "stock"
    )

    val NEGATIVE = listOf(
        "busco", "compro", "quien tiene", "alguien tiene", "necesito", "replica", "replicas",
        "imitacion", "trucho", "truchos", "1.1", "aaa", "reventa china", "ya vendido", "vendido"
    )

    fun all(): List<Keyword> =
        ARCHIVE.map { Keyword(Category.ARCHIVE, it) } +
            BRAND.map { Keyword(Category.BRAND, it) } +
            GARMENT_HOT.map { Keyword(Category.GARMENT_HOT, it) } +
            GARMENT.map { Keyword(Category.GARMENT, it) } +
            CONTEXT.map { Keyword(Category.CONTEXT, it) } +
            INTENT.map { Keyword(Category.INTENT, it) } +
            QUANTITY.map { Keyword(Category.QUANTITY, it) } +
            NEGATIVE.map { Keyword(Category.NEGATIVE, it) }
}

/**
 * Aplica una actualización remota de palabras respetando los cambios locales:
 * saca lo que se quitó de las reglas, suma lo que se agregó y deja todo lo demás como estaba.
 */
fun mergeRemote(current: Set<String>, oldRemote: Set<String>, newRemote: Set<String>): Set<String> =
    (current - (oldRemote - newRemote)) + (newRemote - oldRemote)
