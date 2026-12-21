package com.gorditaancha.radar.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class V07Test {
    // lunes 21/12/2026 15:00 en Argentina
    private val now = Calendar.getInstance(DropTime.TZ).apply { set(2026, 11, 21, 15, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

    private fun at(y: Int, mo: Int, d: Int, h: Int, m: Int = 0) =
        Calendar.getInstance(DropTime.TZ).apply { set(y, mo - 1, d, h, m, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

    @Test fun detectaDrops() {
        assertTrue(DropTime.isDrop("🔥 DROP hoy 20hs"))
        assertTrue(DropTime.isDrop("Preventa abierta"))
        assertTrue(DropTime.isDrop("mañana dropeamos todo"))
        assertFalse(DropTime.isDrop("vendo jean JNCO"))
    }

    @Test fun leeDiaYHora() {
        assertEquals(DropWhen(at(2026, 12, 21, 20), true), DropTime.parse("DROP HOY 20HS 🔥", now))
        assertEquals(DropWhen(at(2026, 12, 22, 21, 30), true), DropTime.parse("Drop mañana a las 21:30", now))
        assertEquals(DropWhen(at(2026, 12, 27, 18), true), DropTime.parse("drop el domingo 18 hs", now))
        assertEquals(DropWhen(at(2026, 12, 26, 18), true), DropTime.parse("drop el sábado 18 hs", now))
        assertEquals(DropWhen(at(2026, 12, 23, 20), true), DropTime.parse("Preventa 23/12 20:00", now))
        assertEquals(DropWhen(at(2026, 12, 24, 19), true), DropTime.parse("drop el 24 de diciembre a las 19", now))
        assertEquals(DropWhen(at(2026, 12, 21, 21), true), DropTime.parse("drop 9pm", now))
        assertEquals(DropWhen(at(2027, 1, 3, 10), false), DropTime.parse("drop 3/1", now))
    }

    @Test fun soloHoraQueYaPasoEsManana() {
        assertEquals(DropWhen(at(2026, 12, 22, 11), true), DropTime.parse("drop 11hs", now))
    }

    @Test fun sinDiaNiHora() {
        assertNull(DropTime.parse("DROP ya disponible talle 34", now))
        assertNull(DropTime.parse("drop jean 42 x 105", now))
    }

    @Test fun rafagas() {
        val b = BurstTracker()
        var r = 0 to 0
        repeat(6) { r = b.add("Ventas", now + it * 30_000L, it % 2 == 0) }
        assertEquals(6 to 3, r)
        assertTrue(BurstTracker.isDropping(r.first, r.second, announced = true))
        assertFalse(BurstTracker.isDropping(r.first, r.second, announced = false))
        // 11 minutos después se vacía
        assertEquals(1 to 0, b.add("Ventas", now + 20 * 60_000L, false))
    }
}
