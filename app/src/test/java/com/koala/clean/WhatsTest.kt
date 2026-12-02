package com.koala.clean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WhatsTest {
    @Test fun categories() {
        val w = "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media"
        assertEquals(WaCat.Photos, Whats.catOf("$w/WhatsApp Images/IMG-1.jpg"))
        assertEquals(WaCat.Photos, Whats.catOf("$w/WhatsApp Images/Private/IMG-2.jpg"))
        assertEquals(WaCat.Sent, Whats.catOf("$w/WhatsApp Video/Sent/VID-1.mp4"))
        assertEquals(WaCat.Videos, Whats.catOf("$w/WhatsApp Video/VID-2.mp4"))
        assertEquals(WaCat.VideoNotes, Whats.catOf("$w/WhatsApp Video Notes/x.mp4"))
        assertEquals(WaCat.Voice, Whats.catOf("$w/WhatsApp Voice Notes/202648/PTT.opus"))
        assertEquals(WaCat.Statuses, Whats.catOf("$w/.Statuses/s.jpg"))
        assertEquals(WaCat.Stickers, Whats.catOf("/x/WhatsApp Business/Media/WhatsApp Business Stickers/s.webp"))
        assertNull(Whats.catOf("$w/WhatsApp Images/.nomedia"))
        assertNull(Whats.catOf("/storage/emulated/0/DCIM/Camera/a.jpg"))
        val now = 1_765_000_000_000L
        val f = listOf(FileItem("$w/WhatsApp Images/a.jpg", 10, now - 100 * DAY), FileItem("$w/WhatsApp Images/b.jpg", 20, now - 10 * DAY))
        assertEquals(listOf("b.jpg", "a.jpg"), Whats.categorize(f)[WaCat.Photos]!!.map { it.name })
        assertEquals(listOf("a.jpg"), Whats.olderThan(f, 90, now).map { it.name })
        assertEquals(2, Whats.olderThan(f, 0, now).size)
    }
}
