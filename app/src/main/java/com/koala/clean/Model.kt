package com.koala.clean

/** Une appli installée avec sa place occupée. */
class AppItem(
    val pkg: String,
    val label: String,
    val system: Boolean,
    val appBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long,
    val installed: Long,
    /** Dernière utilisation connue (0 = jamais vue par Android). */
    val lastUsed: Long,
    val enabled: Boolean = true,
) {
    val total: Long get() = appBytes + dataBytes
}

class Space(val total: Long, val free: Long) { val used: Long get() = total - free }

