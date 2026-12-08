package com.koala.clean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryTest {


    @Test fun parse() {
        val r = BatteryParse.parse(BatterySample.text)
        assertEquals(4000.0, r.capacity, 0.0)
        assertEquals(2050.0, r.computedDrain, 0.0)
        assertEquals("1960-2000", r.actualDrain)
        assertEquals((14 * 3600 + 3 * 60 + 2) * 1000L + 500, r.onBatteryMs)
        assertEquals(640.0, r.screenOffDrain, 0.0)
        assertEquals(1460.0, r.screenOnDrain, 0.0)
        assertEquals(listOf("screen", "cpu", "mobile_radio", "gnss"), r.global.keys.toList())
        // UID à 0 mAh écarté, tri par consommation
        assertEquals(listOf(10234, 1000, 10301), r.items.map { it.uid })
        val a = r.items[0]
        assertEquals(520.0, a.fg, 0.0); assertEquals(80.0, a.bg, 0.0); assertEquals(20.0, a.fgs, 0.0)
        // Première valeur gardée (pas celle de la ventilation « écran allumé »)
        assertEquals(410.0, a.parts["screen"]!!, 0.0)
        assertEquals(150.0, a.parts["cpu"]!!, 0.0)
        assertEquals(200.0, r.items[1].parts["cpu"]!!, 0.0)
        assertEquals(43.5, r.items[2].bg, 0.0)
        // Wakelocks partiels uniquement, du plus long au plus court
        assertEquals(listOf("*job*/com.meteo.app/.SyncJob", "AudioMix", "NetworkStats"), r.wakelocks.map { it.name })
        assertEquals(154, r.wakelocks[0].count)
        assertEquals(4323000L, r.wakelocks[0].ms)
        assertEquals(248, r.activity[10301]!!.wakeups)
        assertEquals(12, r.activity[10234]!!.wakeups)
        assertTrue(r.activity[10234]!!.mobileBytes > 130L * 1048576)
        assertTrue(r.activity[10234]!!.wifiBytes > 1500L * 1048576)
    }

    @Test fun helpers() {
        assertEquals(10123, BatteryParse.uid("u0a123"))
        assertEquals(1010005, BatteryParse.uid("u10a5"))
        assertEquals(1000, BatteryParse.uid("1000"))
        assertEquals(3_723_004L, BatteryParse.duration("1h 2m 3s 4ms"))
        assertEquals("Système Android", BatteryParse.systemUid(1000))
        assertEquals("Écran", BatteryParse.partName("screen"))
        assertEquals((96 to 395), BatteryParse.health("  mSavedBatteryAsoc: 96\n  mSavedBatteryUsage: 39520\n"))
        assertEquals((null to null), BatteryParse.health("level: 80"))
    }
}

/** Relevé d'exemple (format Android 14+), partagé avec les captures. */
object BatterySample {
    val text = """
Battery History (2% used, 4MB used of 4096KB, 1234 strings using 100KB):
                    0 (14) RESET:TIME: 2026-12-08-08-00-00
Statistics since last charge:
  System starts: 0, currently on battery: true
  Time on battery: 14h 3m 2s 500ms (99.8%) realtime, 6h 1m 0s 3ms (42.8%) uptime
  Discharge: 2100 mAh
  Screen off discharge: 640 mAh
  Screen doze discharge: 12 mAh
  Screen on discharge: 1460 mAh

  Estimated power use (mAh):
    Capacity: 4000, Computed drain: 2050, actual drain: 1960-2000
    Global
      screen: 980 apps: 980 duration: 5h 2m 0s 0ms
      cpu: 520 apps: 500 duration: 6h 1m 0s 3ms
      mobile_radio: 210 apps: 180 duration: 2h 0m 0s 0ms
      gnss: 40 apps: 40 duration: 20m 0s 0ms
    UID u0a234: 620 fg: 520 (3h 1m 0s 0ms) bg: 80 (1h 0m 0s 0ms) fgs: 20 (5m) cached: 0
        screen=410 (3h 1m) cpu=150 (40m 2s) mobile_radio=40 (1h) wifi=20
        (on battery, screen on) screen=400 cpu=100
    UID 1000: 300 ( cpu=200 (2h) wakelock=60 wifi=40 )
    UID u0a99: 0 ( cpu=0 )
    UID u0a301: 45.5 fg: 2 bg: 43.5 ( cpu=30 mobile_radio=10.5 gnss=5 )

  All kernel wake locks:
  Kernel Wake lock PowerManagerService.Display: 4h 2m 0s 0ms (0 times) realtime

  All partial wake locks:
  Wake lock u0a301 *job*/com.meteo.app/.SyncJob: 1h 12m 3s 0ms (154 times) max=60000 actual=4400000 realtime
  Wake lock 1000 NetworkStats: 2m 1s 0ms (60 times) realtime
  Wake lock u0a234 AudioMix: 20m 0s 0ms (3 times) realtime

  u0a234:
    Mobile network: 120.5MB received, 10.2MB sent (packets 1000 received, 900 sent)
    Wi-Fi network: 1.50GB received, 50KB sent (packets 2 received, 3 sent)
    Wakeup alarm *walarm*:com.whatsapp/.Alarm: 12 times
  u0a301:
    Wakeup alarm *walarm*:com.meteo.app.REFRESH: 240 times
    Wakeup alarm *alarm*:com.meteo.app.OTHER: 8 times
""".trimIndent()
}
