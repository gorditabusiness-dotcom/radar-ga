package com.gorditaancha.radar.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fase 6: pruebas con mensajes que simulan grupos reales de compra/venta.
 * Cada mensaje tiene lo que ESPERAMOS que haga el radar:
 *   A = tiene que avisar (MEDIA o ALTA)
 *   H = tiene que avisar como ALTA
 *   B = puede quedar en BAJA o avisar (no cuenta como error)
 *   N = no tiene que avisar
 */
class DetectorTest {

    private val detector = Detector(DefaultKeywords.all())

    private val samples = listOf(
        // --- los 4 ejemplos del pedido ---
        "H" to "Vendo JNCO original talle 34",
        "A" to "Liquido unos baggy americanos",
        "A" to "Me quedaron unos pantalones anchos de los 2000",
        "A" to "Tengo unos jeans importados, bastante grandes, por si interesa",
        // --- marcas claras ---
        "H" to "LIQUIDO campera Avirex de cuero talle XL, $45.000",
        "H" to "Remera Ed Hardy original, impecable. Consultar precio",
        "H" to "Vendo buzo Southpole bordado talle L 25 mil",
        "H" to "jean true religion talle 32 disponible",
        "H" to "Tengo un lote de 10 remeras Affliction, precio por cantidad",
        "A" to "Ecko Unltd hoodie talle XXL",
        "H" to "Campera Sean John puffer disponible, la dejo 60 lucas",
        "H" to "Vendo Dior Homme jean slim 2006 talle 30",
        "A" to "Rick Owens drkshdw",
        "H" to "Remato pantalón Evisu con la gaviota pintada, 34",
        "H" to "Juicy Couture conjunto de plush, talle S, $30000",
        "H" to "Vendo jersey Karl Kani original",
        // --- marcas mal escritas ---
        "H" to "vendo remera afliction talle L",
        "H" to "jean true religon talle 34 impecable vendo",
        "A" to "Buzo ed hardi talle M disponible",
        // --- sin marca, por contexto ---
        "A" to "Me quedó un carpenter re ancho, de los 90s",
        "A" to "Liquido bermudas de jean anchas, todas importadas",
        "A" to "Fardo de ropa americana, 45 kilos, jeans y buzos surtidos",
        "A" to "Lote de cargo y baggy por mayor, consultar",
        "B" to "Vendo remeras lisas por mayor",
        "B" to "Tengo camperas de invierno disponibles",
        // --- ruido que NO tiene que avisar ---
        "N" to "Buen día grupo! Cómo andan?",
        "N" to "Alguien sabe si mañana abren la feria?",
        "N" to "Busco JNCO talle 32, pago bien",
        "N" to "Compro lotes de ropa americana",
        "N" to "Quién tiene buzos Ecko para vender?",
        "N" to "Remeras Affliction réplica 1.1 calidad AAA",
        "N" to "Vendido, gracias a todos",
        "N" to "Les dejo el alias para transferir",
        "N" to "Tengo hambre jaja",
        "N" to "Hoy no llego al punto de encuentro, perdón",
        "N" to "Vendo zapatillas Nike Air Max 42",
        "N" to "Vendo celular Samsung A10 impecable",
        "N" to "Feliz cumple Juli!!",
        "N" to "Precio del envío a Córdoba?",
        "N" to "Vendo heladera en buen estado, urgente",
        "N" to "Pasen por mi perfil, subí historias nuevas",
        "N" to "Ya está el link del grupo nuevo",
    )

    @Test
    fun reporteDeDeteccion() {
        var fp = 0; var fn = 0; var weakHigh = 0
        val lines = StringBuilder()
        val t0 = System.nanoTime()
        for ((exp, msg) in samples) {
            val a = detector.analyze(msg)
            val alerts = a.priority == Priority.ALTA || a.priority == Priority.MEDIA
            val ok = when (exp) {
                "H" -> a.priority == Priority.ALTA
                "A" -> alerts
                "B" -> true
                else -> !alerts
            }
            if (!ok) {
                if (exp == "N") fp++ else if (exp == "H" && alerts) weakHigh++ else fn++
            }
            lines.append(String.format("%s %-3s %-6s %3d  %s  [%s]\n",
                if (ok) "✓" else "✗", exp, a.priority.label, a.score, msg, a.detectedSummary()))
        }
        val ms = (System.nanoTime() - t0) / 1_000_000.0
        println(lines)
        println("Mensajes: ${samples.size} | falsos positivos: $fp | no detectados: $fn | " +
            "ALTA que quedaron en MEDIA: $weakHigh | tiempo total: ${"%.1f".format(ms)} ms")
        assertEquals("falsos positivos", 0, fp)
        assertEquals("oportunidades no detectadas", 0, fn)
        assertTrue("demasiadas ALTA subestimadas", weakHigh <= 2)
    }

    @Test
    fun deduplicaRepeticionesDeWhatsApp() {
        val d = Deduper(MemorySeenStore())
        val now = 1_000_000L
        assertEquals(DedupResult.NEW, d.check("Ventas", "Juan", "Vendo JNCO 34", "jnco", now))
        // WhatsApp re-publica la notificación con el mismo mensaje adentro
        assertEquals(DedupResult.DUPLICATE, d.check("Ventas", "Juan", "Vendo JNCO 34", "jnco", now + 5_000))
        assertEquals(DedupResult.DUPLICATE, d.check("Ventas", "Juan", "vendo  jnco 34!!", "jnco", now + 9_000))
        // mismo vendedor insistiendo con la misma marca: no vuelve a sonar
        assertEquals(DedupResult.COOLDOWN, d.check("Ventas", "Juan", "JNCO 34 sigue disponible", "jnco", now + 60_000))
        // otra persona, otra alerta
        assertEquals(DedupResult.NEW, d.check("Ventas", "Ana", "Tengo JNCO 36", "jnco", now + 60_000))
        // pasado el período de espera vuelve a avisar
        assertEquals(DedupResult.NEW, d.check("Ventas", "Juan", "JNCO bajé el precio", "jnco", now + 31 * 60_000))
    }

    @Test
    fun descubreMarcasNuevas() {
        val known = detector.knownTerms
        fun cands(m: String) = Discovery.candidates(m, detector.analyze(m), known)
        assertTrue(cands("Vendo campera Alpha Industries talle L").contains("alpha industries"))
        assertTrue(cands("liquido buzo nautica importado").contains("nautica").not()) // nautica ya está cargada
        assertTrue(cands("tengo buzos stussy importados, consultar").contains("stussy"))
        assertTrue(cands("Hola buen día a todos").isEmpty())
    }

    @Test
    fun entiendeTitulosViejos() {
        assertEquals("Ventas Mayoristas" to "Juan", TitleParser.parse("Juan @ Ventas Mayoristas"))
        assertEquals("Ventas Mayoristas", TitleParser.cleanGroup("Ventas Mayoristas (5 mensajes)"))
    }

    @Test
    fun actualizacionRemotaRespetaCambiosLocales() {
        val current = setOf("jnco", "ecko", "mi marca local")      // "southpole" la borró él a mano
        val old = setOf("jnco", "ecko", "southpole", "fubu")
        val new = setOf("jnco", "southpole", "fubu", "cavalli")     // se saca ecko, se suma cavalli
        assertEquals(setOf("jnco", "mi marca local", "cavalli"), mergeRemote(current, old, new))
    }

    @Test
    fun palabrasNuevasDeIvan() {
        assertEquals(Priority.ALTA, detector.analyze("Drop de camperas Roberto Cavalli originales").priority)
        assertTrue(detector.analyze("Dropcito de PLPL talle XL").isOpportunity)
        assertTrue(detector.analyze("actualización: jeans Robins anchos").isOpportunity)
    }
}
