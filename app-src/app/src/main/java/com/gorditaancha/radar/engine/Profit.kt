package com.gorditaancha.radar.engine

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Tarifa de un pasante por tramos de cantidad de prendas en el paquete:
 * 1 prenda -> p1, hasta n2 -> p2, hasta n3 -> p3, más -> p4.
 * Un tramo en 0 usa el anterior. enBs = cobra en bolivianos (si no, en pesos).
 */
data class Pasante(
    val id: Long = 0,
    val name: String,
    val enBs: Boolean = true,
    val p1: Double = 0.0,
    val p2: Double = 0.0,
    val p3: Double = 0.0,
    val p4: Double = 0.0,
    val n2: Int = 5,
    val n3: Int = 20,
) {
    fun fee(prendas: Int): Double {
        val tiers = listOf(p1, p2, p3, p4)
        val i = when {
            prendas <= 1 -> 0
            prendas <= n2 -> 1
            prendas <= n3 -> 2
            else -> 3
        }
        return (i downTo 0).map { tiers[it] }.firstOrNull { it > 0 } ?: 0.0
    }

    fun tierLabel(prendas: Int) = when {
        prendas <= 1 -> "1 prenda"
        prendas <= n2 -> "2 a $n2 prendas"
        prendas <= n3 -> "${n2 + 1} a $n3 prendas"
        else -> "lote grande (más de $n3)"
    }
}

/** Todo lo que entra en la cuenta de una prenda. Montos en Bs salvo que diga Ars. */
data class CalcInput(
    val bs: Double,
    /** Cuántas prendas viajan en el mismo paquete (la guía y el pasante se reparten entre ellas). */
    val prendas: Int = 1,
    /** Cambio como lo usa el pilchero: pesos = Bs / rate (ej. 0,0065). */
    val rate: Double = 0.0065,
    val guiaBs: Double = 20.0,
    /** Lo que cobra el pasante por el paquete entero. */
    val pasante: Double = 0.0,
    val pasanteEnBs: Boolean = true,
    /** Envío del paquete dentro de Argentina, en pesos (se reparte). */
    val envioArs: Double = 0.0,
    /** Otros costos por prenda en pesos (bolsa, etiqueta, lavado...). */
    val extraArs: Double = 0.0,
    /** Precio al que pensás venderla, en pesos. */
    val venta: Double = 0.0,
    /** Comisión de venta (Tienda Nube, cobro con tarjeta...), en %. */
    val comisionPct: Double = 0.0,
)

data class Scenario(val rebajaPct: Int, val precio: Double, val ganancia: Double, val margenPct: Int)

data class CalcResult(
    val prendaArs: Double,
    /** Guía + pasante + envío que le toca a esta prenda. */
    val compartidoArs: Double,
    val costoArs: Double,
    val ganancia: Double,
    /** Ganancia sobre lo que pusiste (lo que le importa al pilchero). */
    val margenPct: Int,
    /** Debajo de este precio perdés plata. */
    val piso: Double,
    val escenarios: List<Scenario>,
)

object Profit {
    /** Cambios típicos que ofrece la calculadora como botones. */
    val RATES = listOf(0.0055, 0.0060, 0.0065, 0.0070, 0.0075, 0.0080)

    fun toArs(bs: Double, rate: Double) = if (rate <= 0) 0.0 else bs / rate

    fun calc(i: CalcInput, rebajas: List<Int> = listOf(15, 30)): CalcResult {
        val n = i.prendas.coerceAtLeast(1)
        val prenda = toArs(i.bs, i.rate)
        val pasArs = if (i.pasanteEnBs) toArs(i.pasante, i.rate) else i.pasante
        val shared = (toArs(i.guiaBs, i.rate) + pasArs + i.envioArs) / n
        val costo = prenda + shared + i.extraArs
        val keep = 1 - i.comisionPct.coerceIn(0.0, 90.0) / 100
        fun scenario(pct: Int): Scenario {
            val p = i.venta * (1 - pct / 100.0)
            val g = p * keep - costo
            return Scenario(pct, p, g, pct(g, costo))
        }
        val base = scenario(0)
        return CalcResult(prenda, shared, costo, base.ganancia, base.margenPct, costo / keep,
            rebajas.filter { it in 1..95 }.distinct().sorted().map { scenario(it) })
    }

    /** Hasta cuántos Bs podés pagar la prenda para ganar [objetivoPct]% sobre lo invertido vendiéndola a i.venta. */
    fun maxBs(i: CalcInput, objetivoPct: Double): Double {
        val r = calc(i.copy(bs = 0.0), emptyList())
        val keep = 1 - i.comisionPct.coerceIn(0.0, 90.0) / 100
        val costoMax = i.venta * keep / (1 + objetivoPct / 100)
        return ((costoMax - r.costoArs) * i.rate).coerceAtLeast(0.0)
    }

    private fun pct(g: Double, costo: Double) = if (costo <= 0) 0 else (g / costo * 100).roundToInt()

    private val BS_AFTER = Regex("(?<![\\d.,])(\\d{1,5}(?:[.,]\\d{1,2})?)\\s*(?:bs|bob|bolivianos)(?![a-z])", RegexOption.IGNORE_CASE)
    private val BS_BEFORE = Regex("(?<![a-z])(?:bs|bob)\\.?\\s*(\\d{1,5}(?:[.,]\\d{1,2})?)", RegexOption.IGNORE_CASE)

    /** Busca un precio en bolivianos en el mensaje ("150 bs", "Bs. 80", "120bob"). */
    fun parseBs(text: String): Double? {
        val m = BS_AFTER.find(text) ?: BS_BEFORE.find(text) ?: return null
        return m.groupValues[1].replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    }

    private val AR = Locale("es", "AR")
    fun ars(v: Double): String = "$ " + NumberFormat.getIntegerInstance(AR).format(v.roundToInt())
    fun bs(v: Double): String = (if (v == v.toLong().toDouble()) v.toLong().toString() else String.format(AR, "%.1f", v)) + " Bs"
    fun rate(v: Double): String = String.format(AR, "%.4f", v)
    /** Cuántos pesos vale 1 Bs con ese cambio. */
    fun oneBs(rate: Double): String = "1 Bs = " + ars(toArs(1.0, rate))

    /** Lee números escritos a mano: "0,0065", "1.500", "20". */
    fun num(s: String): Double? {
        val t = s.trim().replace(" ", "").replace("$", "")
        if (t.isEmpty()) return null
        val norm = when {
            t.contains(',') -> t.replace(".", "").replace(',', '.')
            t.count { it == '.' } > 1 -> t.replace(".", "")
            Regex("^\\d{1,3}\\.\\d{3}$").matches(t) -> t.replace(".", "")
            else -> t
        }
        return norm.toDoubleOrNull()
    }
}
