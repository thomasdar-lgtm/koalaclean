package com.koala.clean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightsTest {
    private val now = 1_765_000_000_000L
    private fun facts(uid: Int) = when (uid) {
        10234 -> AppFacts("WhatsApp", "com.whatsapp", now - DAY)
        10301 -> AppFacts("Météo", "com.meteo.app", now - 45 * DAY)
        1000 -> AppFacts("Système Android", null, system = true)
        else -> AppFacts("?", null)
    }

    @Test fun sample() {
        val r = BatteryParse.parse(BatterySample.text)
        assertEquals(5L * 3600_000 + 2 * 60_000, r.globalMs["screen"])
        val d = Insights.analyse(r, ::facts, health = 96, cycles = 395, tempC = 31.0, remainingMah = 2510, idleWhite = setOf("com.meteo.app"), now = now)
        val t = d.insights.map { it.title }
        // Veille : 640 mAh sur ~9 h écran éteint ≈ 71 mA → anormal
        val veille = d.insights.first { it.title.startsWith("Consommation en veille") }
        assertEquals(Level.Bad, veille.level)
        assertEquals(Level.Ok, d.insights.first { it.title.startsWith("Écran allumé") }.level)
        assertEquals(Level.Watch, d.insights.first { it.title.startsWith("Réseau mobile") }.level)
        // Météo : arrière-plan, oubliée, exemptée, éveil, réveils
        assertTrue(t.contains("Météo consomme surtout en arrière-plan"))
        assertTrue(t.contains("Météo consomme sans être utilisée"))
        assertTrue(t.contains("Météo échappe à l'optimisation de la batterie"))
        assertEquals(Level.Bad, d.insights.first { it.title == "Météo empêche la mise en veille" }.level)
        assertEquals(Level.Bad, d.insights.first { it.title.startsWith("Météo réveille") }.level)
        assertTrue(t.any { it.startsWith("Système Android :") })
        assertEquals(Level.Ok, d.insights.first { it.title.startsWith("Santé") }.level)
        // WhatsApp : surtout au premier plan → pas de reproche
        assertTrue(t.none { it.startsWith("WhatsApp consomme") })
        // Anormal d'abord, puis à surveiller, puis normal
        val order = d.insights.map { it.level.ordinal }
        assertEquals(order.sortedDescending(), order)
        assertTrue(d.score < 50)
        assertNotNull(d.autonomyH)
        assertEquals(4000.0 / (2050 / (r.onBatteryMs / 3_600_000.0)), d.autonomyH!!, 0.01)
    }

    @Test fun healthyPhone() {
        val r = BatteryReport(capacity = 4000.0, computedDrain = 600.0, onBatteryMs = 10 * 3_600_000L, screenOnDrain = 480.0, screenOffDrain = 90.0,
            global = mapOf("screen" to 300.0, "cpu" to 200.0), globalMs = mapOf("screen" to 2 * 3_600_000L),
            items = listOf(PowerItem(10234, 300.0, fg = 280.0, bg = 20.0)))
        val d = Insights.analyse(r, ::facts, health = 98, now = now)
        assertTrue(d.insights.all { it.level == Level.Ok })
        assertEquals(100, d.score)
        assertEquals("Très bon", d.verdict)
    }
}
