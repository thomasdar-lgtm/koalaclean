package com.koala.clean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddenTest {
    @Test fun parsing() {
        val d = HiddenMath.DATA; val o = HiddenMath.OBB
        val du = "1843200\t$d/com.netflix.mediaclient\n512\t$d/com.whatsapp\n2097152\t$o/com.ancien.jeu\nbad line\n12\t/storage/emulated/0/autre\n"
        val dirs = HiddenMath.dataDirs(du)
        assertEquals(listOf("com.ancien.jeu", "com.netflix.mediaclient", "com.whatsapp"), dirs.map { it.pkg })
        assertTrue(dirs[0].obb)
        assertEquals(1843200L * 1024, dirs[1].size)
        val sub = HiddenMath.subDirs("10\t$d/x/cache\n2000\t$d/x/files\n5\t$d/x/files/deep\n2015\t$d/x\n", "$d/x")
        assertEquals(listOf("$d/x/files", "$d/x/cache"), sub.map { it.first })
        val st = HiddenMath.parseStat("820000000|1760000000|$d/x/files/a b.mp4\n12|oops|$d/y\n5000000|1760000001|$d/x/c|d.bin\n")
        assertEquals(listOf("a b.mp4", "c|d.bin"), st.map { it.name })
        assertEquals(1760000000000L, st[0].modified)
    }

    @Test fun safety() {
        val d = HiddenMath.DATA
        assertTrue(HiddenMath.deletable("$d/com.x/cache"))
        assertTrue(HiddenMath.deletable("${HiddenMath.OBB}/com.jeu"))
        assertFalse(HiddenMath.deletable(d))
        assertFalse(HiddenMath.deletable("$d/"))
        assertFalse(HiddenMath.deletable("/storage/emulated/0/DCIM"))
        assertFalse(HiddenMath.deletable("$d/com.x/../../../DCIM"))
        assertEquals("'l'\\''appli'", HiddenMath.q("l'appli"))
        assertTrue(HiddenMath.isCache("cache")); assertFalse(HiddenMath.isCache("files"))
    }
}
