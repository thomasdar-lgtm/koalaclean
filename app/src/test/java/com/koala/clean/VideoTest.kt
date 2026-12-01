package com.koala.clean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoTest {
    private val mb = 1024L * 1024

    private fun v(sizeMb: Long, w: Int, h: Int, sec: Long) = VideoInfo(FileItem("/s/DCIM/Camera/v.mp4", sizeMb * mb, 0), sec * 1000, w, h, sizeMb * mb * 8 / sec)

    @Test fun estimates() {
        // 4K de 2 min à 1,45 Go (≈ 100 Mb/s) : gros gain, encore plus en 1080p
        val k4 = v(1450, 3840, 2160, 120)
        assertTrue(VideoMath.worth(k4, false))
        assertEquals((20_000_000L + 128_000) * 120 / 8, VideoMath.estimate(k4, false))
        assertTrue(VideoMath.gain(k4, true) > VideoMath.gain(k4, false))
        assertEquals(1920 to 1080, VideoMath.outSize(k4, true))
        // Vidéo verticale : le côté court passe à 1080
        assertEquals(1080 to 1920, VideoMath.outSize(v(800, 2160, 3840, 60), true))
        assertEquals(3840 to 2160, VideoMath.outSize(k4, false))
        // Vidéo déjà légère (WhatsApp) : pas la peine
        assertFalse(VideoMath.worth(v(85, 848, 480, 300), false))
        // Contrôle du résultat
        assertTrue(VideoMath.valid(k4, 120_400, 300 * mb))
        assertFalse(VideoMath.valid(k4, 60_000, 300 * mb))
        assertFalse(VideoMath.valid(k4, 120_000, 1500 * mb))
        assertFalse(VideoMath.valid(k4, 120_000, 0))
    }
}
