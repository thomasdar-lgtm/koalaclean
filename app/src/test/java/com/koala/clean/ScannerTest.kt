package com.koala.clean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ScannerTest {
    private fun scan(): ScanResult {
        val root = Demo.build(Files.createTempDirectory("kc").toFile())
        return Scanner.scan(root)
    }

    @Test fun totals() {
        val s = scan()
        assertEquals(s.files.sumOf { it.size }, s.total)
        assertEquals(s.dirSize[s.root + "/DCIM"], s.files.filter { it.path.contains("/DCIM/") }.sumOf { it.size })
        assertTrue(s.byCat[Cat.Videos]!! > s.byCat[Cat.Images]!!)
    }

    @Test fun dupes() {
        val s = scan()
        assertEquals(2, s.dupes.size)
        val jpg = s.dupes.first { it[0].name.endsWith(".jpg") }
        assertEquals(3, jpg.size)
        // Le plus ancien est gardé en premier
        assertTrue(jpg[0].path.endsWith("Pictures/Lot-dracaufeu.jpg"))
        assertEquals(6 * Demo.MB + 300 * 1024, s.gain(Group.Dupes))
        assertEquals(3, s.count(Group.Dupes))
    }

    @Test fun groups() {
        val s = scan()
        assertEquals(setOf("VID_20260714_183011.mp4", "VID_20261102_120501.mp4", "roms-pack.zip", "VID-20261003-WA0007.mp4", "pack.bin"), s.items(Group.Big).map { it.name }.toSet())
        assertEquals(setOf("Azahar-2125.apk", "Koalants.apk"), s.items(Group.Apks).map { it.name }.toSet())
        assertEquals(setOf("Azahar-2125.apk", "roms-pack.zip", "billet-train.pdf"), s.items(Group.Downloads).map { it.name }.toSet())
        assertEquals(8, s.items(Group.Chats).size)
        assertEquals(2, s.items(Group.Screens).size)
        assertEquals(setOf("1732551.jpg", "sync.log"), s.items(Group.Junk).map { it.name }.toSet())
        assertEquals(setOf("1764012345678", ".trashed-1765000000-IMG_4512.jpg"), s.items(Group.Trashes).map { it.name }.toSet())
        assertEquals(listOf("pack.bin"), s.items(Group.Old).map { it.name })
        // Sans liste d'applis : rien ; avec : seuls les dossiers d'applis absentes
        assertEquals(0, s.count(Group.Leftovers))
        val inst = setOf("com.whatsapp", "com.koala.clean")
        assertEquals(listOf(s.root + "/Android/media/com.ancienne.appli", s.root + "/com.autre.appli"), s.dirs(Group.Leftovers, inst))
        assertEquals(141 * Demo.MB, s.gain(Group.Leftovers, inst))
        // Seuls les dossiers vides les plus hauts sont listés (Movies ne contient qu un dossier vide)
        assertEquals(listOf(s.root + "/Movies", s.root + "/Old"), s.emptyDirs)
    }

    @Test fun deleteAndUpdate() {
        val s = scan()
        val big = s.items(Group.Big).first()
        val dir = s.root + "/Android/media"
        val (done, freed) = Scanner.delete(listOf(big.path, dir, s.root + "/Old"))
        assertEquals(3, done.size)
        assertTrue(freed > big.size)
        assertFalse(File(big.path).exists())
        val n = s.without(done)
        assertEquals(n.files.sumOf { it.size }, n.total)
        assertEquals(0, n.count(Group.Chats))
        assertFalse(n.dirSize.containsKey("$dir/com.whatsapp"))
        assertEquals(listOf(s.root + "/Movies"), n.emptyDirs)
        // Un fichier du doublon supprimé : le groupe disparaît s'il ne reste qu'un exemplaire
        val pdf = n.dupes.first { it[0].name.endsWith(".pdf") }
        val m = n.without(setOf(pdf[1].path))
        assertEquals(1, m.dupes.size)
    }

    @Test fun categories() {
        assertEquals(Cat.Images, catOf("a.HEIC"))
        assertEquals(Cat.Apk, catOf("b.xapk"))
        assertEquals(Cat.Other, catOf("noext"))
    }

    @Test fun quickVsFull() {
        val root = Files.createTempDirectory("kq").toFile()
        Demo.file(root, "a.mp4", 70 * Demo.MB, 1, "same")
        Demo.file(root, "b.mp4", 70 * Demo.MB, 2, "same")
        // Différence cachée hors des extraits lus par l'analyse rapide
        java.io.RandomAccessFile(File(root, "b.mp4"), "rw").use { it.seek(10 * Demo.MB); it.write(42) }
        assertEquals(1, Scanner.scan(root).dupes.size)
        val full = Scanner.scan(root, full = true)
        assertTrue(full.full)
        assertEquals(0, full.dupes.size)
    }

    @Test fun protectedDirs() {
        val s = scan()
        val pics = s.root + "/Pictures"
        val v = s.protect(setOf(pics, s.root + "/Movies"))
        // Le doublon protégé passe en tête (gardé), les autres copies restent proposées
        val jpg = v.dupes.first { it[0].name.endsWith(".jpg") }
        assertEquals(s.root + "/Pictures/Lot-dracaufeu.jpg", jpg[0].path)
        assertEquals(2, jpg.size)
        assertTrue(v.items(Group.Trashes).none { it.path.startsWith(pics) })
        assertEquals(listOf(s.root + "/Old"), v.emptyDirs)
        assertTrue(v.touchesProtected(s.root))
        assertFalse(v.touchesProtected(s.root + "/Download"))
        assertTrue(v.isProtected("$pics/x.jpg"))
    }
}
