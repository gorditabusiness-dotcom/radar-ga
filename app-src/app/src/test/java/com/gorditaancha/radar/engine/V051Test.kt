package com.gorditaancha.radar.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V051Test {
    private val t0 = 1_000_000_000L
    private val min = 60_000L

    @Test fun guardaYLeeMensajesDeSeguido() {
        var raw: String? = null
        raw = FollowUps.add(raw, FollowUp(t0 + min, "talle 34\nperfecto estado"))
        raw = FollowUps.add(raw, FollowUp(t0 + 2 * min, "precio 45 mil\tcon envío"))
        val l = FollowUps.parse(raw)
        assertEquals(2, l.size)
        assertEquals("talle 34\nperfecto estado", l[0].text)
        assertEquals("precio 45 mil con envío", l[1].text)
        assertEquals(t0 + 2 * min, FollowUps.lastActivity(t0, raw))
    }

    @Test fun ventanaSeEstiraConCadaMensaje() {
        val raw = FollowUps.add(null, FollowUp(t0 + 15 * min, "foto"))
        // 30 min después del spotter, pero 15 después del último mensaje: entra
        assertTrue(FollowUps.belongs(t0, "Vendo von dutch", raw, t0 + 30 * min, "tengo otra"))
        // 40 min de silencio: ya es otra cosa
        assertFalse(FollowUps.belongs(t0, "Vendo von dutch", raw, t0 + 56 * min, "tengo otra"))
        // el mismo texto del spotter (notificación repetida) no se cuelga
        assertFalse(FollowUps.belongs(t0, "Vendo von dutch", null, t0 + min, "Vendo Von Dutch"))
    }

    @Test fun guardaComoMaximo30() {
        var raw: String? = null
        repeat(40) { raw = FollowUps.add(raw, FollowUp(t0 + it, "m$it")) }
        val l = FollowUps.parse(raw)
        assertEquals(30, l.size)
        assertEquals("m39", l.last().text)
    }
}
