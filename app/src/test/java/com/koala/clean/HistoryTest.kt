package com.koala.clean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistoryTest {
    @Test fun addAndDelta() {
        val g = 1024L * 1024 * 1024
        val now = 1_765_000_000_000L
        var h = emptyList<Point>()
        assertNull(History.delta(h, 7, now))
        for (d in 20 downTo 1) h = History.add(h, (180 - d) * g, 238 * g, now - d * DAY)
        h = History.add(h, 181 * g, 238 * g, now)
        // Même jour : remplacé, pas ajouté
        h = History.add(h, 182 * g, 238 * g, now + 1000)
        assertEquals(21, h.size)
        assertEquals(182 * g - 173 * g, History.delta(h, 7, now))
        val back = History.parse(History.format(h))
        assertEquals(h.map { it.used }, back.map { it.used })
        var big = emptyList<Point>()
        for (d in 0 until 200) big = History.add(big, d.toLong(), 1, now + d * DAY)
        assertEquals(History.KEEP, big.size)
    }
}
