package com.koala.clean

/** Un relevé quotidien de l'espace utilisé. */
class Point(val day: Long, val used: Long, val total: Long)

/** Historique de l'espace (un point par jour, 120 jours max), stocké sous forme de texte. */
object History {
    const val KEEP = 120

    fun parse(s: String?): List<Point> = s.orEmpty().split(';').mapNotNull { e ->
        val p = e.split(',')
        if (p.size != 3) null else runCatching { Point(p[0].toLong(), p[1].toLong(), p[2].toLong()) }.getOrNull()
    }.sortedBy { it.day }

    fun format(l: List<Point>): String = l.joinToString(";") { "${it.day},${it.used},${it.total}" }

    /** Ajoute ou remplace le relevé du jour. */
    fun add(l: List<Point>, used: Long, total: Long, now: Long = System.currentTimeMillis()): List<Point> {
        val day = now / DAY
        return (l.filter { it.day != day } + Point(day, used, total)).sortedBy { it.day }.takeLast(KEEP)
    }

    /** Évolution de l'espace utilisé sur les [days] derniers jours (null si pas assez de recul). */
    fun delta(l: List<Point>, days: Int, now: Long = System.currentTimeMillis()): Long? {
        val today = l.lastOrNull() ?: return null
        val ref = l.lastOrNull { it.day <= now / DAY - days } ?: l.firstOrNull()?.takeIf { it.day < today.day } ?: return null
        return today.used - ref.used
    }
}
