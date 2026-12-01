package com.koala.clean

/** Caractéristiques d'une vidéo (largeur/hauteur telles qu'affichées, rotation appliquée). */
class VideoInfo(val item: FileItem, val durationMs: Long, val width: Int, val height: Int, val bitrate: Long) {
    val shortSide: Int get() = minOf(width, height)
}

/** Calculs purs de la compression (testables sans téléphone). */
object VideoMath {
    const val AUDIO = 128_000L

    /** Débit visé en H.265 selon la définition (côté court en pixels). */
    fun target(shortSide: Int): Long = when {
        shortSide >= 2000 -> 20_000_000L
        shortSide >= 1000 -> 8_000_000L
        shortSide >= 700 -> 4_000_000L
        else -> 2_000_000L
    }

    /** Côté court après compression (réduction éventuelle en 1080p). */
    fun outShort(v: VideoInfo, to1080: Boolean) = if (to1080 && v.shortSide > 1080) 1080 else v.shortSide

    fun outBitrate(v: VideoInfo, to1080: Boolean) = target(outShort(v, to1080))

    /** Taille estimée après compression. */
    fun estimate(v: VideoInfo, to1080: Boolean): Long = (outBitrate(v, to1080) + AUDIO) * v.durationMs / 8000

    fun gain(v: VideoInfo, to1080: Boolean): Long = (v.item.size - estimate(v, to1080)).coerceAtLeast(0)

    /** Vaut-il la peine de compresser : au moins 20 % et 10 Mo de gagnés. */
    fun worth(v: VideoInfo, to1080: Boolean): Boolean {
        val g = gain(v, to1080)
        return v.durationMs > 1000 && g >= 10L * 1024 * 1024 && g >= v.item.size / 5
    }

    /** Dimensions de sortie (paires, côté court = cible), en gardant les proportions. */
    fun outSize(v: VideoInfo, to1080: Boolean): Pair<Int, Int> {
        val s = outShort(v, to1080)
        if (s == v.shortSide) return v.width to v.height
        val k = s.toDouble() / v.shortSide
        fun even(x: Double) = (Math.round(x / 2) * 2).toInt()
        return even(v.width * k) to even(v.height * k)
    }

    /** Le résultat est-il valable : durée identique (à 1,5 s près) et fichier plus petit. */
    fun valid(orig: VideoInfo, outDurationMs: Long, outSize: Long): Boolean =
        outSize > 0 && outSize < orig.item.size && kotlin.math.abs(outDurationMs - orig.durationMs) <= 1500

    /** Vidéos concernées : MP4 de plus de 50 Mo, hors corbeilles. */
    fun candidates(scan: ScanResult): List<FileItem> = scan.files.filter {
        it.cat == Cat.Videos && it.size >= 50L * 1024 * 1024 && it.name.lowercase().let { n -> n.endsWith(".mp4") || n.endsWith(".m4v") } &&
            !ScanResult.isTrash(it.path) && !it.name.startsWith(".")
    }.sortedByDescending { it.size }
}
