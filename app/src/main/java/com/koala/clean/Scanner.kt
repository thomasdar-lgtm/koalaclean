package com.koala.clean

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/** Grandes familles de fichiers, pour la répartition du stockage. */
enum class Cat(val label: String, val g: G, val color: Long) {
    Images("Images", G.Photo, 0xFFFFD23F),
    Videos("Vidéos", G.Video, 0xFFE63946),
    Audio("Audio", G.Music, 0xFFB9A6FF),
    Docs("Documents", G.Doc, 0xFF6FD3FF),
    Apk("Fichiers APK", G.Android, 0xFF8BD450),
    Archives("Archives", G.Archive, 0xFFFF8A3D),
    Other("Autres", G.Box, 0xFF8C9AB8),
}

private val EXT = mapOf(
    Cat.Images to setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "dng", "raw", "tif", "tiff"),
    Cat.Videos to setOf("mp4", "mkv", "mov", "avi", "3gp", "webm", "m4v", "ts", "wmv", "flv"),
    Cat.Audio to setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac", "amr", "wma", "mid"),
    Cat.Docs to setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "odt", "ods", "csv", "epub", "rtf"),
    Cat.Apk to setOf("apk", "apks", "xapk", "apkm"),
    Cat.Archives to setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso", "img", "bin"),
)

fun catOf(name: String): Cat {
    val e = name.substringAfterLast('.', "").lowercase()
    if (e.isEmpty()) return Cat.Other
    return EXT.entries.firstOrNull { e in it.value }?.key ?: Cat.Other
}

class FileItem(val path: String, val size: Long, val modified: Long) {
    val name: String get() = path.substringAfterLast('/')
    val cat: Cat get() = catOf(name)
    val parent: String get() = path.substringBeforeLast('/')
}

/** Les différents nettoyages proposés. */
enum class Group(val title: String, val sub: String, val g: G, val dirs: Boolean = false) {
    Dupes("Doublons", "Fichiers identiques en plusieurs exemplaires", G.Copy),
    Big("Gros fichiers", "Fichiers de plus de 50 Mo", G.Archive),
    Downloads("Vieux téléchargements", "Dans Download depuis plus de 3 mois", G.Download),
    Apks("Fichiers APK", "Installateurs d'applis qui traînent", G.Android),
    Chats("Médias de messageries", "WhatsApp, Telegram, Messenger, Discord…", G.Chat),
    Screens("Captures d'écran", "Captures et enregistrements d'écran", G.Phone),
    Trashes("Corbeilles cachées", "Corbeilles de la Galerie, de Mes fichiers et d'autres applis : ces fichiers sont déjà « supprimés » mais occupent encore la place", G.Trash),
    Leftovers("Restes d'applis désinstallées", "Dossiers laissés par des applis qui ne sont plus sur le téléphone", G.Apps, dirs = true),
    Old("Fichiers oubliés", "Plus de 10 Mo, pas touchés depuis plus d'un an (hors photos et vidéos de l'appareil photo)", G.Clock),
    Junk("Fichiers inutiles", "Miniatures, journaux, fichiers temporaires", G.Trash),
    Empty("Dossiers vides", "Dossiers qui ne contiennent rien", G.Box, dirs = true),
}

class ScanResult(
    val root: String,
    val files: List<FileItem>,
    /** Taille cumulée de chaque dossier (chemin absolu → octets). */
    val dirSize: Map<String, Long>,
    /** Sous-dossiers directs de chaque dossier. */
    val children: Map<String, List<String>>,
    val emptyDirs: List<String>,
    /** Doublons : chaque liste contient au moins 2 fichiers identiques, le plus ancien en premier. */
    val dupes: List<List<FileItem>>,
    val at: Long = System.currentTimeMillis(),
    /** Analyse complète : doublons vérifiés octet par octet, même les gros fichiers. */
    val full: Boolean = false,
    /** Dossiers protégés : jamais proposés au nettoyage. */
    val prot: Set<String> = emptySet(),
) {
    fun isProtected(p: String) = prot.any { p == it || p.startsWith("$it/") }

    /** Vrai si supprimer ce chemin toucherait un dossier protégé (lui-même, dedans, ou l'un de ses parents). */
    fun touchesProtected(p: String) = isProtected(p) || prot.any { it.startsWith("$p/") }

    /** Vue de nettoyage : sans les fichiers des dossiers protégés (un exemplaire protégé d'un doublon reste comme « gardé »). */
    fun protect(dirs: Set<String>): ScanResult {
        if (dirs.isEmpty() && prot.isEmpty()) return this
        val v = ScanResult(root, files, dirSize, children, emptyDirs, dupes, at, full, dirs)
        return ScanResult(
            root, files.filter { !v.isProtected(it.path) }, dirSize, children, emptyDirs.filter { !v.touchesProtected(it) },
            dupes.map { d -> val (p, u) = d.partition { v.isProtected(it.path) }; p.take(1) + u }.filter { it.size > 1 },
            at, full, dirs,
        )
    }

    val total: Long get() = dirSize[root] ?: 0L
    val byCat: Map<Cat, Long> by lazy { files.groupBy { it.cat }.mapValues { e -> e.value.sumOf { it.size } } }

    fun items(g: Group, now: Long = System.currentTimeMillis()): List<FileItem> = when (g) {
        Group.Dupes -> dupes.flatten()
        Group.Big -> files.filter { it.size >= BIG }.sortedByDescending { it.size }
        Group.Downloads -> files.filter { inDir(it.path, "Download") && now - it.modified > 90 * DAY }.sortedByDescending { it.size }
        Group.Apks -> files.filter { it.cat == Cat.Apk }.sortedByDescending { it.size }
        Group.Chats -> files.filter { isChat(it.path) }.sortedByDescending { it.size }
        Group.Screens -> files.filter { isScreen(it.path) }.sortedByDescending { it.modified }
        Group.Trashes -> files.filter { isTrash(it.path) }.sortedByDescending { it.size }
        Group.Old -> files.filter {
            it.size >= 10L * 1024 * 1024 && now - it.modified > 365 * DAY && !inDir(it.path, "DCIM") && !isTrash(it.path) && !isJunk(it.path)
        }.sortedByDescending { it.size }
        Group.Junk -> files.filter { isJunk(it.path) }.sortedByDescending { it.size }
        Group.Empty, Group.Leftovers -> emptyList()
    }

    /** Pour les groupes de dossiers : la liste des dossiers concernés. */
    fun dirs(g: Group, installed: Set<String> = emptySet()): List<String> = when (g) {
        Group.Empty -> emptyDirs
        Group.Leftovers -> leftovers(installed)
        else -> emptyList()
    }

    /**
     * Dossiers d'applis absentes : Android/media/<appli> et dossiers à la racine nommés comme une appli.
     * Sans liste d'applis installées (pas encore chargée), on ne propose rien.
     */
    fun leftovers(installed: Set<String>): List<String> {
        if (installed.isEmpty()) return emptyList()
        val media = children["$root/Android/media"].orEmpty()
        val top = children[root].orEmpty().filter { PKG.matches(it.substringAfterLast('/')) }
        return (media + top).filter { it.substringAfterLast('/') !in installed && !touchesProtected(it) }.sortedByDescending { dirSize[it] ?: 0L }
    }

    /** Taille récupérable d'un groupe (pour les doublons : tout sauf un exemplaire). */
    fun gain(g: Group, installed: Set<String> = emptySet()): Long = when {
        g == Group.Dupes -> dupes.sumOf { d -> d.drop(1).sumOf { it.size } }
        g.dirs -> dirs(g, installed).sumOf { dirSize[it] ?: 0L }
        else -> items(g).sumOf { it.size }
    }

    fun count(g: Group, installed: Set<String> = emptySet()): Int = when {
        g == Group.Dupes -> dupes.sumOf { it.size - 1 }
        g.dirs -> dirs(g, installed).size
        else -> items(g).size
    }

    val byParent: Map<String, List<FileItem>> by lazy { files.groupBy { it.parent } }

    /** Copie du résultat sans les fichiers et dossiers supprimés (évite de tout réanalyser). */
    fun without(deleted: Set<String>): ScanResult {
        if (deleted.isEmpty()) return this
        val dirs = deleted.filter { it in dirSize }
        fun under(p: String) = p in deleted || dirs.any { p.startsWith("$it/") }
        val gone = files.filter { under(it.path) }
        val ds = dirSize.toMutableMap()
        for (f in gone) {
            var d = f.parent
            while (d.length >= root.length) {
                ds[d] = ((ds[d] ?: 0L) - f.size).coerceAtLeast(0L)
                if (d == root) break
                d = d.substringBeforeLast('/')
            }
        }
        val goneSet = gone.mapTo(HashSet()) { it.path }
        return ScanResult(
            root = root,
            files = files.filter { it.path !in goneSet },
            dirSize = ds.filterKeys { !under(it) },
            children = children.filterKeys { !under(it) }.mapValues { e -> e.value.filter { !under(it) } },
            emptyDirs = emptyDirs.filter { !under(it) },
            dupes = dupes.map { d -> d.filter { it.path !in goneSet } }.filter { it.size > 1 },
            at = at,
            full = full,
            prot = prot,
        )
    }

    companion object {
        const val BIG = 50L * 1024 * 1024

        fun inDir(path: String, dir: String) = path.contains("/$dir/", ignoreCase = true)

        private val CHAT = listOf(
            "/WhatsApp/Media/", "/WhatsApp Business/Media/", "/Telegram/", "/Pictures/Messenger/",
            "/Movies/Messenger/", "/Pictures/Discord/", "/Signal/", "/DCIM/Snapchat/", "/Pictures/Instagram/",
        )
        fun isChat(p: String) = CHAT.any { p.contains(it, ignoreCase = true) } && !p.endsWith("/.nomedia")

        private val PKG = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

        fun isTrash(p: String): Boolean {
            val l = p.lowercase()
            return l.contains("/android/.trash/") || l.contains("/.trash/") || l.contains("/.trashbin/") || l.contains("/.recycle") ||
                l.substringAfterLast('/').startsWith(".trashed-")
        }

        fun isScreen(p: String) = p.contains("/Screenshots/", ignoreCase = true) || p.contains("/Screen recordings/", ignoreCase = true)

        fun isJunk(p: String): Boolean {
            val n = p.substringAfterLast('/').lowercase()
            return p.contains("/.thumbnails/", ignoreCase = true) || n.endsWith(".log") || n.endsWith(".tmp") ||
                n.endsWith(".temp") || n.endsWith(".bak") || n == "thumbs.db" || n == ".ds_store"
        }
    }
}

/** Progression de l'analyse, pour l'affichage. */
class Progress(val files: Int, val bytes: Long, val step: String)

object Scanner {
    /** Dossiers qu'on ne parcourt pas : inaccessibles ou réservés aux applis. */
    private val SKIP = setOf("Android/data", "Android/obb", Trash.NAME)

    fun scan(root: File, full: Boolean = false, onProgress: (Progress) -> Unit = {}): ScanResult {
        val rootPath = root.absolutePath.trimEnd('/')
        val files = ArrayList<FileItem>(20000)
        val dirSize = HashMap<String, Long>()
        val children = HashMap<String, MutableList<String>>()
        val empty = ArrayList<String>()
        val emptyHash = HashSet<String>()
        var bytes = 0L
        var lastTick = 0L

        // Parcours en profondeur ; renvoie la taille du dossier
        fun walk(dir: File, path: String): Long {
            val list = dir.listFiles() ?: return 0L
            var size = 0L
            var content = 0
            val subs = ArrayList<String>()
            for (f in list) {
                val p = "$path/${f.name}"
                if (java.nio.file.Files.isSymbolicLink(f.toPath())) continue
                if (f.isDirectory) {
                    val rel = p.removePrefix("$rootPath/")
                    if (rel in SKIP) { content++; continue }
                    subs += p
                    size += walk(f, p)
                    if (p !in emptyHash) content++
                } else {
                    val l = f.length()
                    files += FileItem(p, l, f.lastModified())
                    size += l; bytes += l; content++
                    val now = System.nanoTime()
                    if (now - lastTick > 80_000_000L) { lastTick = now; onProgress(Progress(files.size, bytes, path.removePrefix(rootPath).ifEmpty { "/" })) }
                }
            }
            dirSize[path] = size
            children[path] = subs
            if (content == 0 && path != rootPath) { empty += path; emptyHash += path }
            return size
        }
        walk(root, rootPath)
        onProgress(Progress(files.size, bytes, "Recherche des doublons…"))
        val dupes = findDupes(files, quickLimit = if (full) Long.MAX_VALUE else QUICK_LIMIT) { done, total -> onProgress(Progress(files.size, bytes, "Doublons : $done / $total")) }
        // Un dossier qui ne contient que des dossiers vides est lui-même vide : on ne garde que le plus haut
        val emptySet = empty.toSet()
        val topEmpty = empty.filter { e -> emptySet.none { o -> o != e && e.startsWith("$o/") } }
        return ScanResult(rootPath, files, dirSize, children, topEmpty.sorted(), dupes, full = full)
    }

    /** Doublons : même taille, puis même empreinte partielle, puis empreinte complète (jusqu'à `quickLimit`). */
    /** Au-delà, l'analyse rapide compare seulement début, milieu, fin et taille. */
    const val QUICK_LIMIT = 64L * 1024 * 1024

    fun findDupes(files: List<FileItem>, minSize: Long = 10 * 1024, quickLimit: Long = QUICK_LIMIT, onProgress: (Int, Int) -> Unit = { _, _ -> }): List<List<FileItem>> {
        val bySize = files.filter { it.size >= minSize && !ScanResult.isJunk(it.path) && !ScanResult.isTrash(it.path) }.groupBy { it.size }.values.filter { it.size > 1 }
        val total = bySize.sumOf { it.size }
        var done = 0
        val out = ArrayList<List<FileItem>>()
        for (same in bySize) {
            val byQuick = same.groupBy { done++; runCatching { quickHash(File(it.path)) }.getOrNull() }
            onProgress(done, total)
            for ((h, g) in byQuick) {
                if (h == null || g.size < 2) continue
                val confirmed = if (g[0].size <= quickLimit) g.groupBy { runCatching { fullHash(File(it.path)) }.getOrNull() }.filterKeys { it != null }.values
                else listOf(g)
                confirmed.filter { it.size > 1 }.forEach { d -> out += d.sortedWith(compareBy({ it.modified }, { it.path.length })) }
            }
        }
        return out.sortedByDescending { d -> d.drop(1).sumOf { it.size } }
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    fun quickHash(f: File): String {
        val md = MessageDigest.getInstance("MD5")
        val chunk = 64 * 1024
        RandomAccessFile(f, "r").use { r ->
            val len = r.length()
            val buf = ByteArray(chunk)
            val n = r.read(buf, 0, minOf(chunk.toLong(), len).toInt())
            if (n > 0) md.update(buf, 0, n)
            if (len > chunk * 2) {
                r.seek(len / 2); val m = r.read(buf); if (m > 0) md.update(buf, 0, m)
                r.seek(len - chunk); val e = r.read(buf); if (e > 0) md.update(buf, 0, e)
            }
            md.update(len.toString().toByteArray())
        }
        return hex(md.digest())
    }

    fun fullHash(f: File): String {
        val md = MessageDigest.getInstance("MD5")
        f.inputStream().use { i ->
            val buf = ByteArray(256 * 1024)
            while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return hex(md.digest())
    }

    /** Supprime fichiers et dossiers ; renvoie les chemins réellement supprimés et la place libérée. */
    fun delete(paths: Collection<String>): Pair<Set<String>, Long> {
        val done = HashSet<String>()
        var freed = 0L
        for (p in paths) {
            val f = File(p)
            val size = if (f.isFile) f.length() else f.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
            val ok = if (f.isDirectory) f.deleteRecursively() else f.delete()
            if (ok || !f.exists()) { done += p; freed += size }
        }
        return done to freed
    }
}
