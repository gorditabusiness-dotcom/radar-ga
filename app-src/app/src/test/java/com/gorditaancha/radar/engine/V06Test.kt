package com.gorditaancha.radar.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V06Test {
    @Test fun tramosDelPasante() {
        val p = Pasante(name = "Juan", p1 = 30.0, p2 = 50.0, p3 = 0.0, p4 = 120.0, n2 = 5, n3 = 20)
        assertEquals(30.0, p.fee(1), 0.0)
        assertEquals(50.0, p.fee(5), 0.0)
        assertEquals(50.0, p.fee(12), 0.0) // tramo 3 vacío -> usa el anterior
        assertEquals(120.0, p.fee(25), 0.0)
    }

    @Test fun costoRealYGanancia() {
        // 100 Bs a 0,0065 = 15.385; guía 20 Bs + pasante 30 Bs = 50 Bs = 7.692 repartido en 2 prendas
        val i = CalcInput(bs = 100.0, prendas = 2, rate = 0.0065, guiaBs = 20.0, pasante = 30.0, venta = 40000.0)
        val r = Profit.calc(i)
        assertEquals(15384.6, r.prendaArs, 1.0)
        assertEquals(3846.2, r.compartidoArs, 1.0)
        assertEquals(19230.8, r.costoArs, 1.0)
        assertEquals(20769.2, r.ganancia, 1.0)
        assertEquals(108, r.margenPct)
        // 15% menos: 34.000 - 19.231
        assertEquals(14769.2, r.escenarios.first { it.rebajaPct == 15 }.ganancia, 1.0)
        assertEquals(19230.8, r.piso, 1.0)
    }

    @Test fun comisionYPasanteEnPesos() {
        val r = Profit.calc(CalcInput(bs = 65.0, rate = 0.0065, guiaBs = 0.0, pasante = 5000.0, pasanteEnBs = false,
            venta = 30000.0, comisionPct = 10.0))
        assertEquals(15000.0, r.costoArs, 0.5)
        assertEquals(12000.0, r.ganancia, 0.5) // 30.000 - 10% - 15.000
        assertEquals(16666.7, r.piso, 1.0)
    }

    @Test fun hastaCuantoPagar() {
        val i = CalcInput(bs = 0.0, rate = 0.0065, guiaBs = 20.0, venta = 40000.0)
        val max = Profit.maxBs(i, 100.0)
        // para ganar 100%, el costo total puede ser 20.000; la guía ya come 3.077 -> 16.923 * 0,0065 = 110 Bs
        assertEquals(110.0, max, 0.5)
        val check = Profit.calc(i.copy(bs = max))
        assertEquals(100, check.margenPct)
    }

    @Test fun leePreciosEnBolivianos() {
        assertEquals(150.0, Profit.parseBs("Jean JNCO 150 bs talle 34")!!, 0.0)
        assertEquals(80.0, Profit.parseBs("Precio Bs. 80 c/u")!!, 0.0)
        assertEquals(120.5, Profit.parseBs("120,5bob")!!, 0.0)
        assertNull(Profit.parseBs("Vendo baggy talle 34 a 45 mil"))
        assertEquals(0.0065, Profit.num("0,0065")!!, 0.0)
        assertEquals(1500.0, Profit.num("1.500")!!, 0.0)
        assertTrue(Profit.oneBs(0.0065).contains("154"))
    }
}
