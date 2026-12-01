package com.koala.clean

/** Dossier de données d'une appli (Android/data ou Android/obb), lisible seulement via Shizuku. */
class DataDir(val pkg: String, val path: String, val size: Long, val obb: Boolean)

/** Fichier trouvé dans les données d'une appli. */
class DataFile(val path: String, val size: Long, val modified: Long) {
    val name: String get() = path.substringAfterLast('/')
}

/** Lecture des sorties de commandes (pur, testable sans téléphone). */
object HiddenMath {
    const val DATA = "/storage/emulated/0/Android/data"
    const val OBB = "/storage/emulated/0/Android/obb"

    /** Met un chemin entre apostrophes pour le shell. */
    fun q(p: String) = "'" + p.replace("'", "'\\''") + "'"

    /** Sortie de `du -k` : « taille_en_Ko<tab>chemin » par ligne. */
    fun parseDu(out: String): List<Pair<String, Long>> = out.lines().mapNotNull { l ->
        val t = l.trim()
        val i = t.indexOfFirst { it == '\t' || it == ' ' }
        if (i <= 0) null else {
            val kb = t.substring(0, i).toLongOrNull() ?: return@mapNotNull null
            val p = t.substring(i).trim()
            if (p.isEmpty()) null else p to kb * 1024
        }
    }

    /** Dossiers d'applis : un par paquet, data et obb séparés. */
    fun dataDirs(out: String): List<DataDir> = parseDu(out).mapNotNull { (p, s) ->
        val parent = p.substringBeforeLast('/')
        val obb = parent == OBB
        if (parent != DATA && !obb) null else DataDir(p.substringAfterLast('/'), p, s, obb)
    }.sortedByDescending { it.size }

    /** Sortie de `stat -c '%s|%Y|%n'` (taille|date en secondes|chemin). */
    fun parseStat(out: String): List<DataFile> = out.lines().mapNotNull { l ->
        val p = l.split('|', limit = 3)
        if (p.size < 3) null else {
            val s = p[0].trim().toLongOrNull(); val t = p[1].trim().toLongOrNull()
            if (s == null || t == null || p[2].isBlank()) null else DataFile(p[2], s, t * 1000)
        }
    }.sortedByDescending { it.size }

    /** Sous-dossiers directs (ligne du dossier lui-même exclue). */
    fun subDirs(out: String, dir: String): List<Pair<String, Long>> =
        parseDu(out).filter { it.first != dir && it.first.substringBeforeLast('/') == dir }.sortedByDescending { it.second }

    /** Un sous-dossier de cache, sans risque à vider. */
    fun isCache(name: String) = name.lowercase().let { it == "cache" || it == "caches" || it == "code_cache" || it == ".cache" || it == "tmp" || it == "temp" }

    /** Sécurité : on ne supprime que dans Android/data/<appli>/… ou Android/obb/<appli>(/…). */
    fun deletable(p: String): Boolean {
        val n = p.trimEnd('/')
        if (n.contains("/../") || n.endsWith("/..")) return false
        return (n.startsWith("$DATA/") && n.removePrefix("$DATA/").isNotEmpty()) || (n.startsWith("$OBB/") && n.removePrefix("$OBB/").isNotEmpty())
    }
}
