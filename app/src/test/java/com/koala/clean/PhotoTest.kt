package com.koala.clean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PhotoTest {
    private val w = 64
    private val h = 64

    /** Image synthétique : dégradé + motif, décalable et floutable. */
    private fun img(shift: Int = 0, blur: Boolean = false, level: Int = 1): IntArray {
        val g = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            ((x * 3 + y * 2 + shift + (if ((x / 8 + y / 8) % 2 == 0) 60 else 0)) * level).coerceIn(0, 255)
        }
        if (!blur) return g
        val b = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0; var c = 0
            for (dy in -3..3) for (dx in -3..3) { val xx = x + dx; val yy = y + dy; if (xx in 0 until w && yy in 0 until h) { s += g[yy * w + xx]; c++ } }
            b[y * w + x] = s / c
        }
        return b
    }

    private fun item(name: String, t: Long) = FileItem("/s/DCIM/Camera/$name", 3_000_000, t)

    @Test fun similarAndBad() {
        val t = 1_700_000_000_000L
        val a = PhotoMath.measure(item("a.jpg", t), img(), w, h)
        val b = PhotoMath.measure(item("b.jpg", t + 5000), img(shift = 2), w, h)
        val c = PhotoMath.measure(item("c.jpg", t + 9000), img(blur = true), w, h)
        val far = PhotoMath.measure(item("d.jpg", t + 10 * 3600_000L), img(), w, h)
        val dark = PhotoMath.measure(item("e.jpg", t + 20 * 3600_000L), IntArray(w * h) { 5 + it % 3 }, w, h)
        assertTrue(PhotoMath.distance(a.hash, b.hash) <= 10)
        // Même image, trop loin dans le temps : pas dans la même série
        val sets = PhotoMath.similar(listOf(a, b, c, far, dark))
        assertEquals(1, sets.size)
        assertEquals(setOf("a.jpg", "b.jpg", "c.jpg"), sets[0].map { it.item.name }.toSet())
        // La plus nette en premier, la floue en dernier
        assertTrue(sets[0].last().item.name == "c.jpg")
        assertTrue(c.sharp < a.sharp / 3)
        val bad = PhotoMath.bad(listOf(a, b, c, far, dark) + (1..6).map { PhotoMath.measure(item("n$it.jpg", t + it * 7200_000L * 3), img(shift = it * 7), w, h) })
        assertEquals(Flaw.Dark, bad.first { it.first.item.name == "e.jpg" }.second)
        assertTrue(bad.none { it.first.item.name == "a.jpg" })
    }

    @Test fun cacheAndPipeline() {
        val dir = Files.createTempDirectory("kp").toFile()
        val files = (1..5).map { FileItem("/s/DCIM/Camera/p$it.jpg", 1000L + it, 1_700_000_000_000L + it * 1000) }
        val decoded = java.util.concurrent.atomic.AtomicInteger()
        val dec: (FileItem) -> PhotoInfo? = { f -> decoded.incrementAndGet(); PhotoMath.measure(f, img(shift = f.size.toInt() % 3), w, h) }
        val r1 = Photos.analyse(files, PhotoCache(File(dir, "c")), dec, threads = 2)
        assertEquals(5, r1.photos.size)
        assertEquals(5, decoded.get())
        // Deuxième passage : tout vient du cache
        val r2 = Photos.analyse(files, PhotoCache(File(dir, "c")), dec, threads = 2)
        assertEquals(5, decoded.get())
        assertEquals(r1.photos.map { it.hash }.sorted(), r2.photos.map { it.hash }.sorted())
        assertEquals(1, r2.similar.size)
        val gone = r2.without(setOf("/s/DCIM/Camera/p1.jpg", "/s/DCIM/Camera/p2.jpg", "/s/DCIM/Camera/p3.jpg", "/s/DCIM/Camera/p4.jpg"))
        assertEquals(0, gone.similar.size)
    }
}
