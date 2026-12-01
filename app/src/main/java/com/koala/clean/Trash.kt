package com.koala.clean

import java.io.File

/** Un élément mis à la corbeille. */
class TrashItem(val id: String, val orig: String, val size: Long, val at: Long, val dir: Boolean) {
    val name: String get() = orig.substringAfterLast('/')
    fun left(now: Long = System.currentTimeMillis()): Int = (((at + Trash.KEEP) - now) / DAY).toInt().coerceAtLeast(0)
}

/**
 * Corbeille de Koalaclean : les fichiers sont simplement déplacés (instantané, même disque)
 * dans un dossier caché, puis supprimés pour de bon après [KEEP].
 */
class Trash(val dir: File) {
    private val files = File(dir, "files")
    private val index = File(dir, "index.txt")
    var items: List<TrashItem> = emptyList()
        private set

    init { load() }

    val total: Long get() = items.sumOf { it.size }

    private fun load() {
        items = runCatching {
            if (!index.exists()) emptyList()
            else index.readLines().mapNotNull { l ->
                val p = l.split(SEP)
                if (p.size < 5) null else TrashItem(p[0], p[1], p[2].toLongOrNull() ?: 0L, p[3].toLongOrNull() ?: 0L, p[4] == "1")
            }.filter { File(files, it.id).exists() }
        }.getOrDefault(emptyList())
    }

    private fun save() {
        dir.mkdirs()
        File(dir, ".nomedia").let { if (!it.exists()) runCatching { it.createNewFile() } }
        val tmp = File(dir, "index.tmp")
        tmp.writeText(items.joinToString("") { "${it.id}$SEP${it.orig}$SEP${it.size}$SEP${it.at}$SEP${if (it.dir) 1 else 0}\n" })
        if (!tmp.renameTo(index)) { index.delete(); tmp.renameTo(index) }
    }

    /** Déplace les chemins dans la corbeille ; renvoie ceux réellement déplacés et leur taille. */
    fun put(paths: Collection<String>, now: Long = System.currentTimeMillis()): Pair<Set<String>, Long> {
        files.mkdirs()
        val done = HashSet<String>()
        var size = 0L
        val added = ArrayList<TrashItem>()
        var n = 0
        for (p in paths) {
            val f = File(p)
            if (!f.exists()) { done += p; continue }
            val isDir = f.isDirectory
            val s = if (isDir) f.walkBottomUp().filter { it.isFile }.sumOf { it.length() } else f.length()
            val id = "${now}_${n++}"
            if (f.renameTo(File(files, id))) {
                done += p; size += s
                added += TrashItem(id, p, s, now, isDir)
            }
        }
        if (added.isNotEmpty()) { items = items + added; save() }
        return done to size
    }

    /** Remet les éléments à leur place (avec « (restauré) » si le nom est pris). Renvoie le nombre restauré. */
    fun restore(ids: Collection<String>): Int {
        var ok = 0
        val back = HashSet<String>()
        for (it in items.filter { it.id in ids }) {
            var target = File(it.orig)
            if (target.exists()) {
                val base = target.name.substringBeforeLast('.', target.name)
                val ext = target.name.substringAfterLast('.', "").let { e -> if (e.isEmpty() || it.dir) "" else ".$e" }
                val stem = if (it.dir) target.name else base
                var i = 1
                do { target = File(target.parentFile, "$stem (restauré${if (i > 1) " $i" else ""})$ext"); i++ } while (target.exists())
            }
            target.parentFile?.mkdirs()
            if (File(files, it.id).renameTo(target)) { ok++; back += it.id }
        }
        if (back.isNotEmpty()) { items = items.filter { it.id !in back }; save() }
        return ok
    }

    /** Supprime définitivement ; renvoie la place libérée. */
    fun purge(ids: Collection<String>): Long {
        var freed = 0L
        val gone = HashSet<String>()
        for (it in items.filter { it.id in ids }) {
            val f = File(files, it.id)
            if (f.deleteRecursively() || !f.exists()) { freed += it.size; gone += it.id }
        }
        if (gone.isNotEmpty()) { items = items.filter { it.id !in gone }; save() }
        return freed
    }

    /** Vidage automatique de ce qui a dépassé le délai. */
    fun purgeOld(now: Long = System.currentTimeMillis()): Long = purge(items.filter { now - it.at >= KEEP }.map { it.id })

    companion object {
        const val NAME = ".Koalaclean-corbeille"
        const val KEEP = 7 * DAY
        private const val SEP = "\u0001"
    }
}
