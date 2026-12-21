package com.gorditaancha.radar.engine

import com.gorditaancha.radar.service.Watchdog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pruebas de lo nuevo en v0.3: Spotter, fragmento para buscar en el chat y perro guardián. */
class V03Test {

    private val detector = Detector(DefaultKeywords.all() + listOf(
        Keyword(Category.SPOTTER, "drop"), Keyword(Category.SPOTTER, "preventa"), Keyword(Category.SPOTTER, "von dutch")))

    @Test fun spotterSolaEsAltaYMarcaSpotter() {
        val a = detector.analyze("Mañana drop nuevo a las 20hs")
        assertEquals(Priority.ALTA, a.priority)
        assertTrue(a.spotter)
        assertTrue(a.detectedSummary().startsWith("Drop"))
    }

    @Test fun spotterTambienConErrorDeTipeo() {
        val a = detector.analyze("gorra von dutsh original")
        assertTrue(a.spotter)
    }

    @Test fun spotterRespetaExclusiones() {
        val a = detector.analyze("busco preventa de alguien")
        assertFalse(a.isOpportunity)
        assertFalse(a.spotter)
    }

    @Test fun sinSpotterNoMarca() {
        val a = detector.analyze("Vendo JNCO original talle 34")
        assertFalse(a.spotter)
        assertEquals(Priority.ALTA, a.priority)
    }

    @Test fun fragmentoArrancaEnLaPalabraDetectada() {
        assertEquals("JNCO originales, talle", Snippet.forSearch("Liquido dos baggy JNCO originales, talle 34.", "Jnco + Baggy + Liquido"))
        assertEquals("Hola gente tengo", Snippet.forSearch("Hola gente tengo cosas", "Zzz"))
        assertEquals("", Snippet.forSearch("   ", "Jnco"))
    }

    @Test fun guardianDetectaProblemas() {
        val now = 1_000_000_000_000L
        assertEquals("SIN_ACCESO", Watchdog.diagnose(false, false, now, now, 12))
        assertEquals("DESCONECTADO", Watchdog.diagnose(true, false, now, now, 12))
        assertEquals("SILENCIO", Watchdog.diagnose(true, true, now - 7 * 3_600_000L, now, 15))
        assertNull(Watchdog.diagnose(true, true, now - 7 * 3_600_000L, now, 4)) // de madrugada es normal
        assertNull(Watchdog.diagnose(true, true, now - 3_600_000L, now, 15))
    }

    @Test fun reenviosConEmojisDistintosCuentanComoElMismo() {
        fun h(t: String) = Text.hash(Text.normalize(t))
        assertEquals(h("🔥 Vendo JNCO baggy talle 34!!"), h("vendo jnco   baggy talle 34 🔥🔥"))
        assertTrue(h("Vendo JNCO baggy talle 34") != h("Vendo JNCO baggy talle 36"))
    }
}
