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
        // Veille : 640 mAh sur ~9 h écran éteint ≈ 71 mA, mais 20 min de GPS → « à surveiller »
        val veille = d.insights.first { it.title.startsWith("Écran éteint") }
        assertEquals(Level.Watch, veille.level)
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
        assertTrue(d.score < 70)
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

    @Test fun realS25() {
        // Relevé réel d'un Galaxy S25 (extrait) : format « Capacity: …, Rated: … », « cpu:fg= », état « cached »
        val txt = """
Statistics since last charge:
  Time on battery: 4h 16m 56s 784ms (100,0%) realtime, 2h 6m 1s 290ms (49,0%) uptime
  Time on battery screen off: 3h 15m 54s 713ms (76,2%) realtime, 1h 4m 59s 224ms (25,3%) uptime
  Screen off discharge: 253 mAh
  Screen on discharge: 385 mAh
  Screen on: 1h 1m 2s 71ms (23,8%) 55x, Interactive: 1h 0m 42s 498ms (23,6%)
  Estimated power use (mAh):
    Capacity: 3900, Rated: 3885, Typical: 4000, Computed drain: 638, actual drain: 638
    Global
    screen: 96.9 apps: 96.9
    cpu: 260 apps: 259 duration: 2h 6m 0s 883ms
    mobile_radio: 235 apps: 233
    audio: 4.76 apps: 4.76 duration: 20m 5s 577ms
      (on battery, screen on)
      screen: 50 apps: 50
  UID u0a416: 138 fg: 23.8 (15m 56s 215ms) bg: 6.18 (1m 41s 279ms) cached: 80.9 (2h 12m 55s 130ms)
      screen=27.2 cpu=2.71 cpu:fg=1.24 cpu:bg=0.0933 mobile_radio=108 mobile_radio:fg=22.6
      (on battery, screen on) screen=27.2 cpu=2.31
  UID -5: 2.23 bg: 2.23
  All partial wake locks:
  Wake lock u0a411 AudioMix: 9m 1s 439ms (0 times) max=1100145 actual=1100145 realtime
  Wake lock u0a532 *job*e//SseKeepaliveWorker: 30m 33s 266ms (6 times) max=538599 realtime
    Uid u0a416: 181 (487 packets over 1m 28s 220ms) 22x
  u0a416:
    Mobile network: 645,80MB received, 3,61MB sent (packets 471366 received, 51940 sent)
"""
        val r = BatteryParse.parse(txt)
        assertEquals(3900.0, r.capacity, 0.0)
        assertEquals(638.0, r.computedDrain, 0.0)
        assertEquals(96.9, r.global["screen"]!!, 0.0)
        assertEquals((3600 + 62) * 1000L + 71, r.globalMs["screen"])
        assertEquals(1, r.items.size)
        val k = r.items[0]
        assertEquals(138.0, k.total, 0.0); assertEquals(80.9, k.cached, 0.0)
        assertEquals(setOf("screen", "cpu", "mobile_radio"), k.parts.keys)
        assertEquals(108.0, k.parts["mobile_radio"]!!, 0.0)
        assertTrue(r.activity[10416]!!.mobileBytes > 649L * 1048576)
        val d = Insights.analyse(r, { AppFacts(if (it == 10416) "KBG" else "Appli", "p$it") }, now = now)
        val t = d.insights.map { it.title }
        assertTrue(t.contains("KBG a téléchargé 649 Mo en 4G/5G"))
        // Pas de doublon « arrière-plan » pour KBG, et la musique n'est pas reprochée
        assertTrue(t.none { it == "KBG consomme surtout en arrière-plan" })
        assertTrue(t.none { it.contains("empêche") && it.startsWith("Appli") && d.insights.first { i -> i.title == it }.uid == 10411 })
        assertTrue(t.any { it.contains("empêche la mise en veille") })
    }
}
