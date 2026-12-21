package com.gorditaancha.radar.engine

import java.text.Normalizer
import java.util.Calendar
import java.util.TimeZone

/** Cuándo es un drop: momento y si el mensaje decía la hora (si no, solo el día). */
data class DropWhen(val at: Long, val hasTime: Boolean)

/**
 * Lee "drop hoy 20hs", "preventa mañana a las 21:30", "drop sábado 18 hs", "drop 23/12 20:00",
 * "el 24 de diciembre a las 19". Devuelve null si el mensaje no dice ni día ni hora.
 */
object DropTime {
    val TZ: TimeZone = TimeZone.getTimeZone("America/Argentina/Buenos_Aires")

    private val DROP = Regex("(?<![a-z])(drop\\w*|preventa\\w*|pre venta|pre-venta|lanzamiento)(?![a-z])")
    fun isDrop(raw: String) = DROP.containsMatchIn(clean(raw))

    private fun clean(raw: String) = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    private val HM = Regex("(?<![\\d/])([01]?\\d|2[0-3])[:.]([0-5]\\d)(?!\\d)\\s*(hs|hrs|h|pm|am)?")
    private val H_SUFFIX = Regex("(?<![\\d/.,:])([01]?\\d|2[0-3])\\s*(hs|hrs|h|pm|am)(?![a-z])")
    private val A_LAS = Regex("a las?\\s+([01]?\\d|2[0-3])(?![\\d/])")
    private val DATE = Regex("(?<![\\d])([0-3]?\\d)[/-]([01]?\\d)(?:[/-](\\d{2,4}))?(?![\\d])")
    private val MONTHS = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private val DAY_MONTH = Regex("(?<![\\d])([0-3]?\\d) de (${MONTHS.joinToString("|")}|setiembre)")
    private val EL_DIA = Regex("(?<![a-z])el (?:dia )?([0-3]?\\d)(?![\\d/:.]|\\s*(hs|h|hrs|pm|am))")
    private val WEEKDAYS = listOf("domingo", "lunes", "martes", "miercoles", "jueves", "viernes", "sabado")
    private val WEEKDAY = Regex("(?<![a-z])(${WEEKDAYS.joinToString("|")})(?![a-z])")
    private val PASADO = Regex("pasado manana")
    private val MANANA = Regex("(?<!la |por la )(?<![a-z])manana(?![a-z])")
    private val HOY = Regex("(?<![a-z])(hoy|esta noche|esta tarde)(?![a-z])")

    fun parse(raw: String, now: Long): DropWhen? {
        val t = clean(raw)
        // --- hora ---
        var hour = -1; var min = 0
        HM.find(t)?.let { m -> hour = m.groupValues[1].toInt(); min = m.groupValues[2].toInt(); hour = ampm(hour, m.groupValues[3], t) }
        if (hour < 0) H_SUFFIX.find(t)?.let { m -> hour = ampm(m.groupValues[1].toInt(), m.groupValues[2], t) }
        if (hour < 0) A_LAS.find(t)?.let { m -> hour = ampm(m.groupValues[1].toInt(), "", t) }

        // --- día ---
        val cal = Calendar.getInstance(TZ).apply { timeInMillis = now }
        val today = cal.clone() as Calendar
        var dayFound = false
        fun setDay(y: Int, mo: Int, d: Int) { cal.set(y, mo, d); dayFound = true }
        when {
            PASADO.containsMatchIn(t) -> { cal.add(Calendar.DAY_OF_YEAR, 2); dayFound = true }
            MANANA.containsMatchIn(t) -> { cal.add(Calendar.DAY_OF_YEAR, 1); dayFound = true }
            HOY.containsMatchIn(t) -> dayFound = true
            else -> {
                val dm = DAY_MONTH.find(t)
                val dt = DATE.find(t)
                val wd = WEEKDAY.find(t)
                val el = EL_DIA.find(t)
                if (dm != null) {
                    val mo = MONTHS.indexOf(dm.groupValues[2]).let { if (it < 0) 8 else it }
                    setDay(yearFor(today, mo, dm.groupValues[1].toInt()), mo, dm.groupValues[1].toInt())
                } else if (dt != null && dt.groupValues[1].toInt() in 1..31 && dt.groupValues[2].toInt() in 1..12) {
                    val mo = dt.groupValues[2].toInt() - 1
                    setDay(yearFor(today, mo, dt.groupValues[1].toInt()), mo, dt.groupValues[1].toInt())
                } else if (wd != null) {
                    val target = WEEKDAYS.indexOf(wd.groupValues[1]) + 1
                    var add = (target - today.get(Calendar.DAY_OF_WEEK) + 7) % 7
                    // "el sábado" dicho el mismo sábado a la noche ya pasó: el próximo
                    if (add == 0 && hour >= 0 && hour < today.get(Calendar.HOUR_OF_DAY) - 1) add = 7
                    cal.add(Calendar.DAY_OF_YEAR, add); dayFound = true
                } else if (el != null && el.groupValues[1].toInt() in 1..31) {
                    val d = el.groupValues[1].toInt()
                    if (d < today.get(Calendar.DAY_OF_MONTH)) cal.add(Calendar.MONTH, 1)
                    cal.set(Calendar.DAY_OF_MONTH, d); dayFound = true
                }
            }
        }
        if (hour < 0 && !dayFound) return null
        cal.set(Calendar.HOUR_OF_DAY, if (hour >= 0) hour else 10)
        cal.set(Calendar.MINUTE, if (hour >= 0) min else 0)
        cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        // solo la hora y ya pasó hace rato: es mañana
        if (!dayFound && cal.timeInMillis < now - 60 * 60_000L) cal.add(Calendar.DAY_OF_YEAR, 1)
        return DropWhen(cal.timeInMillis, hour >= 0)
    }

    private fun ampm(h: Int, suffix: String, t: String): Int = when {
        suffix == "pm" && h in 1..11 -> h + 12
        suffix == "am" && h == 12 -> 0
        suffix.isEmpty() || suffix.startsWith("h") ->
            if (h in 1..11 && (t.contains("de la noche") || t.contains("de la tarde"))) h + 12 else h
        else -> h
    }

    /** Si la fecha ya pasó este año (hace más de una semana), es del año que viene. */
    private fun yearFor(today: Calendar, month: Int, day: Int): Int {
        val y = today.get(Calendar.YEAR)
        val c = Calendar.getInstance(TZ).apply { set(y, month, day, 23, 59) }
        return if (c.timeInMillis < today.timeInMillis - 7 * 86_400_000L) y + 1 else y
    }
}

/**
 * "Grupo dropeando": cuenta mensajes por grupo en los últimos minutos (en memoria, barato).
 * Avisa si un grupo que anunció drop se pone a mandar seguido, o si cualquier grupo larga una ráfaga de fotos.
 */
class BurstTracker(private val windowMs: Long = 10 * 60_000L) {
    private val msgs = HashMap<String, ArrayDeque<Pair<Long, Boolean>>>()

    /** Registra un mensaje y devuelve (mensajes, fotos) del grupo en la ventana. */
    @Synchronized fun add(group: String, time: Long, image: Boolean): Pair<Int, Int> {
        val q = msgs.getOrPut(group) { ArrayDeque() }
        q.addLast(time to image)
        while (q.isNotEmpty() && q.first().first < time - windowMs) q.removeFirst()
        if (msgs.size > 300) msgs.entries.removeAll { it.value.isEmpty() || it.value.last().first < time - windowMs }
        return q.size to q.count { it.second }
    }

    companion object {
        /** ¿Está dropeando? Con drop anunciado alcanza con 6 mensajes; sin anuncio, 12 mensajes con 4 fotos. */
        fun isDropping(count: Int, images: Int, announced: Boolean) =
            (announced && count >= 6) || (count >= 12 && images >= 4)
    }
}
