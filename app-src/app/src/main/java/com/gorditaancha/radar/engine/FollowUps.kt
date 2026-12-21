package com.gorditaancha.radar.engine

/** Un mensaje que el mismo vendedor mandó después de un Spotter, en el mismo grupo. */
data class FollowUp(val time: Long, val text: String)

/**
 * Mensajes de seguido: cuando alguien cae en Spotter, lo que manda después en el mismo grupo
 * (fotos, precios, "también tengo...") se cuelga de esa tarjeta como vista previa, sin alertas nuevas.
 * Se guardan en una sola columna de texto: una línea por mensaje, "hora<TAB>texto".
 */
object FollowUps {
    /** Cuánto tiempo sin mensajes del vendedor corta el hilo. Cada mensaje nuevo lo estira. */
    const val WINDOW_MS = 20 * 60_000L
    const val MAX = 30
    private const val NL = '\u2028'

    fun parse(raw: String?): List<FollowUp> = raw.orEmpty().split('\n').mapNotNull { line ->
        val tab = line.indexOf('\t')
        if (tab <= 0) null else line.substring(0, tab).toLongOrNull()?.let { FollowUp(it, line.substring(tab + 1).replace(NL, '\n')) }
    }

    fun add(raw: String?, f: FollowUp): String =
        (parse(raw) + f).takeLast(MAX).joinToString("\n") {
            "${it.time}\t" + it.text.take(600).replace('\t', ' ').replace('\n', NL)
        }

    /** Último momento en que el vendedor escribió en este hilo. */
    fun lastActivity(oppTime: Long, raw: String?): Long = maxOf(oppTime, parse(raw).maxOfOrNull { it.time } ?: 0L)

    /** ¿Este mensaje nuevo se cuelga de la tarjeta? (dentro de la ventana y sin repetir texto) */
    fun belongs(oppTime: Long, oppText: String, raw: String?, msgTime: Long, msgText: String): Boolean {
        if (msgTime < oppTime || msgTime - lastActivity(oppTime, raw) > WINDOW_MS) return false
        val n = Text.normalize(msgText)
        if (n == Text.normalize(oppText)) return false
        return parse(raw).none { Text.normalize(it.text) == n && msgTime - it.time < 60_000L }
    }
}
