package com.koala.clean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class TrashTest {
    @Test fun putRestorePurge() {
        val root = Demo.build(Files.createTempDirectory("kt").toFile())
        val bin = Trash(File(root, Trash.NAME))
        val a = "${root.path}/Download/roms-pack.zip"
        val b = "${root.path}/DCIM/Screenshots"
        val (done, size) = bin.put(listOf(a, b))
        assertEquals(setOf(a, b), done)
        assertEquals(2300 * Demo.MB + 2 * Demo.MB, size)
        assertFalse(File(a).exists()); assertFalse(File(b).exists())
        // La corbeille n'apparaît pas dans l'analyse
        val s = Scanner.scan(root)
        assertTrue(s.files.none { it.path.contains(Trash.NAME) })
        // Relecture de l'index
        val again = Trash(File(root, Trash.NAME))
        assertEquals(2, again.items.size)
        assertEquals(size, again.total)
        // Restauration avec un nom déjà pris
        File(a).writeText("nouveau")
        val idA = again.items.first { it.orig == a }.id
        assertEquals(1, again.restore(listOf(idA)))
        assertTrue(File("${root.path}/Download/roms-pack (restauré).zip").length() == 2300 * Demo.MB)
        // Purge automatique après 7 jours
        assertEquals(0L, again.purgeOld())
        assertEquals(2 * Demo.MB, again.purgeOld(System.currentTimeMillis() + Trash.KEEP + 1))
        assertEquals(0, again.items.size)
        assertFalse(File(root, "${Trash.NAME}/files").listFiles()!!.any())
    }
}
