package com.koala.clean

/** Catégories des médias WhatsApp. */
enum class WaCat(val label: String, val g: G, val grid: Boolean = false) {
    Photos("Photos reçues", G.Photo, true),
    Videos("Vidéos reçues", G.Video, true),
    Sent("Envoyés par toi", G.Share, true),
    Voice("Messages vocaux", G.Music),
    VideoNotes("Bulles vidéo", G.Video, true),
    Audio("Audios", G.Music),
    Docs("Documents", G.Doc),
    Gifs("GIF", G.Photo, true),
    Stickers("Stickers", G.Sparkle, true),
    Statuses("Statuts vus", G.Clock, true),
    Other("Autres", G.Box),
}

object Whats {
    private val ROOTS = listOf("/WhatsApp/Media/", "/WhatsApp Business/Media/")

    fun isWa(p: String) = ROOTS.any { p.contains(it, ignoreCase = true) }

    /** Catégorie d'un fichier WhatsApp (null si ce n'est pas un média WhatsApp). */
    fun catOf(p: String): WaCat? {
        val root = ROOTS.firstOrNull { p.contains(it, ignoreCase = true) } ?: return null
        if (p.endsWith("/.nomedia")) return null
        val rest = p.substring(p.indexOf(root, ignoreCase = true) + root.length)
        if (rest.contains("/Sent/", ignoreCase = true)) return WaCat.Sent
        val dir = rest.substringBefore('/').lowercase()
        return when {
            dir == ".statuses" -> WaCat.Statuses
            dir.endsWith("images") -> WaCat.Photos
            dir.endsWith("video notes") -> WaCat.VideoNotes
            dir.endsWith("video") -> WaCat.Videos
            dir.endsWith("voice notes") -> WaCat.Voice
            dir.endsWith("audio") -> WaCat.Audio
            dir.endsWith("documents") -> WaCat.Docs
            dir.endsWith("animated gifs") -> WaCat.Gifs
            dir.endsWith("stickers") -> WaCat.Stickers
            else -> WaCat.Other
        }
    }

    fun categorize(files: List<FileItem>): Map<WaCat, List<FileItem>> =
        files.mapNotNull { f -> catOf(f.path)?.let { it to f } }
            .groupBy({ it.first }, { it.second })
            .mapValues { e -> e.value.sortedByDescending { it.size } }

    /** Filtre d'ancienneté (en jours, 0 = tout). */
    fun olderThan(files: List<FileItem>, days: Int, now: Long = System.currentTimeMillis()) =
        if (days <= 0) files else files.filter { now - it.modified > days * DAY }
}
