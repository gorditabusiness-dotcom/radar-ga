package com.gorditaancha.radar.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.4: números de vendedores y gustos. */
class V04Test {

    @Test fun numerosDeWhatsApp() {
        assertEquals("5491123456789", Phone.extract(null, "5491123456789@s.whatsapp.net", null))
        assertEquals("5491123456789", Phone.extract("+54 9 11 2345-6789", null, null))
        assertEquals("5491123456789", Phone.extract(null, null, "tel:+5491123456789"))
        assertEquals("5491123456789", Phone.normalize("011 15 2345-6789"))
        assertEquals("5491123456789", Phone.normalize("11 2345 6789"))
        assertEquals("5493514567890", Phone.normalize("351 456-7890"))
        assertEquals("5491123456789", Phone.normalize("+54 11 2345 6789"))
        assertNull(Phone.extract("Mica Pilchas", "abc", "content://com.android.contacts/1"))
    }

    @Test fun gustosSumanPocoYConTope() {
        val db = mapOf("t:jnco" to Feedback(5, 0), "t:baggy" to Feedback(3, 0), "s:Mica" to Feedback(4, 0), "t:tommy" to Feedback(0, 3))
        val (up, why) = Taste.bonus(listOf("jnco", "baggy"), "Mica") { db[it] }
        assertEquals(Taste.MAX_UP, up)
        assertTrue(why!!.contains("jnco"))
        val (down, _) = Taste.bonus(listOf("tommy"), "Otro") { db[it] }
        assertEquals(-4, down)
        assertEquals(0, Taste.bonus(listOf("evisu"), null) { db[it] }.first)
    }

    @Test fun bonusNoConvierteEnOportunidadAlgoIrrelevante() {
        val det = Detector(DefaultKeywords.all())
        val a = det.analyze("hola gente buen dia")
        assertEquals(Priority.NINGUNA, det.withBonus(a, 8, "x").priority)
        val b = det.analyze("Vendo jeans importados")
        val boosted = det.withBonus(b, 8, "Tus gustos: +8")
        assertEquals(b.score + 8, boosted.score)
        assertTrue(boosted.reasons.last().startsWith("Tus gustos"))
    }

    @Test fun ajusteManualSubeYBaja() {
        val msg = "Vendo jean JNCO talle 34"
        val base = Detector(DefaultKeywords.all()).analyze(msg)
        val up = Detector(DefaultKeywords.all(), weights = mapOf("jnco" to 20)).analyze(msg)
        val down = Detector(DefaultKeywords.all(), weights = mapOf("jnco" to -40)).analyze(msg)
        assertEquals(base.score + 20, up.score)
        assertEquals(base.score - 40, down.score)
        assertTrue(down.priority.ordinal > base.priority.ordinal)
        assertTrue(up.reasons.any { it.startsWith("Tu ajuste") })
    }

    @Test fun reaccionesYVendidosNoAvisan() {
        val det = Detector(DefaultKeywords.all())
        assertEquals(Priority.NINGUNA, det.analyze("Reaccionó con 👍 a: \"Vendo JNCO original talle 34\"").priority)
        assertEquals(Priority.NINGUNA, det.analyze("Reacted ❤️ to: \"Vendo JNCO original talle 34\"").priority)
        assertEquals(Priority.NINGUNA, det.analyze("❌ VENDIDO ❌ jean JNCO talle 34").priority)
        assertEquals(Priority.NINGUNA, det.analyze("Baggy Evisu vendida, gracias").priority)
        // las cruces solas ya no excluyen: "❌ NO PERMUTO ❌" es una publicación real
        assertTrue(det.analyze("❌ NO PERMUTO ❌ Vendo JNCO original talle 34").isOpportunity)
        assertTrue(det.analyze("Vendo JNCO original talle 34").isOpportunity)
    }
}
