package com.koala.clean

import java.io.File
import java.io.RandomAccessFile

/** Faux stockage de téléphone pour les tests (fichiers creux : rapides à créer). */
object Demo {
    const val MB = 1024L * 1024

    fun file(root: File, rel: String, size: Long, daysAgo: Int = 1, tag: String = rel) {
        val f = File(root, rel)
        f.parentFile!!.mkdirs()
        RandomAccessFile(f, "rw").use { r ->
            r.setLength(size)
            r.seek(0); r.write(tag.toByteArray().copyOf(minOf(64, size.toInt().coerceAtLeast(0))))
        }
        f.setLastModified(System.currentTimeMillis() - daysAgo * DAY)
    }

    fun build(root: File): File {
        root.deleteRecursively(); root.mkdirs()
        file(root, "DCIM/Camera/IMG_20260812_101500.jpg", 4 * MB, 110)
        file(root, "DCIM/Camera/IMG_20260812_101502.jpg", 5 * MB, 110)
        file(root, "DCIM/Camera/VID_20260714_183011.mp4", 1450 * MB, 140)
        file(root, "DCIM/Camera/VID_20261102_120501.mp4", 620 * MB, 29)
        file(root, "DCIM/Screenshots/Screenshot_20261120_Vinted.jpg", 1 * MB, 11)
        file(root, "DCIM/Screenshots/Screenshot_20261125_Chrono.jpg", 1 * MB, 6)
        // Doublons : même contenu (même étiquette)
        file(root, "Pictures/Lot-dracaufeu.jpg", 3 * MB, 40, "dup1")
        file(root, "Download/Lot-dracaufeu.jpg", 3 * MB, 20, "dup1")
        file(root, "Pictures/WhatsApp copie/Lot-dracaufeu (1).jpg", 3 * MB, 5, "dup1")
        file(root, "Download/facture-sosh-octobre.pdf", 300 * 1024, 52, "dup2")
        file(root, "Documents/facture-sosh-octobre.pdf", 300 * 1024, 30, "dup2")
        file(root, "Download/Azahar-2125.apk", 48 * MB, 120)
        file(root, "Download/Koalants.apk", 18 * MB, 4)
        file(root, "Download/roms-pack.zip", 2300 * MB, 200)
        file(root, "Download/billet-train.pdf", 400 * 1024, 150)
        file(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/VID-20261003-WA0007.mp4", 85 * MB, 58)
        file(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/IMG-20261128-WA0012.jpg", 2 * MB, 3)
        file(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/PTT-20261129-WA0001.opus", 300 * 1024, 2)
        file(root, "Music/Playlist voiture/Daft Punk - One More Time.mp3", 9 * MB, 300)
        file(root, "DCIM/.thumbnails/1732551.jpg", 900 * 1024, 40)
        file(root, "romstation/logs/sync.log", 2 * MB, 80)
        // Corbeilles cachées
        file(root, "Android/.Trash/com.sec.android.gallery3d/trash/0/1764012345678", 6 * Demo.MB, 12)
        file(root, "Pictures/.trashed-1765000000-IMG_4512.jpg", 3 * Demo.MB + 17, 10)
        // Restes d'applis désinstallées
        file(root, "Android/media/com.ancienne.appli/cache/pack.bin", 140 * Demo.MB, 400)
        file(root, "com.autre.appli/save.dat", 1 * Demo.MB, 500)
        // WhatsApp en détail
        val wa = "Android/media/com.whatsapp/WhatsApp/Media"
        file(root, "$wa/WhatsApp Images/Sent/IMG-20261101-WA0003.jpg", 1 * Demo.MB, 30)
        file(root, "$wa/WhatsApp Voice Notes/202648/PTT-20261125-WA0004.opus", 200 * 1024, 7)
        file(root, "$wa/.Statuses/a1b2c3.mp4", 6 * Demo.MB, 1)
        file(root, "$wa/WhatsApp Stickers/STK-20261010-WA0001.webp", 40 * 1024, 50)
        file(root, "$wa/WhatsApp Documents/Facture.pdf", 500 * 1024, 200)
        File(root, "Movies/Vide").mkdirs()
        File(root, "Old/Sous-dossier/Encore").mkdirs()
        return root
    }
}
