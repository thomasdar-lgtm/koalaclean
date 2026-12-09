package com.koala.clean

/** Consommation d'une appli ou d'un service (mAh depuis la dernière charge complète). */
class PowerItem(
    val uid: Int,
    val total: Double,
    val fg: Double = 0.0,
    val bg: Double = 0.0,
    val fgs: Double = 0.0,
    val cached: Double = 0.0,
    /** Détail par source (écran, processeur, réseau…), en mAh. */
    val parts: Map<String, Double> = emptyMap(),
)

class WakeLock(val uid: Int, val name: String, val ms: Long, val count: Int)

/** Activité d'une appli hors consommation : réveils, réseau. */
class UidActivity(val wakeups: Int = 0, val mobileBytes: Long = 0, val wifiBytes: Long = 0)

class BatteryReport(
    val capacity: Double = 0.0,
    val computedDrain: Double = 0.0,
    val actualDrain: String? = null,
    /** Durée sur batterie depuis la dernière charge complète. */
    val onBatteryMs: Long = 0,
    val screenOnDrain: Double = 0.0,
    val screenOffDrain: Double = 0.0,
    /** Consommation totale par source. */
    val global: Map<String, Double> = emptyMap(),
    /** Durée d'utilisation par source (écran allumé, GPS actif…). */
    val globalMs: Map<String, Long> = emptyMap(),
    val items: List<PowerItem> = emptyList(),
    val wakelocks: List<WakeLock> = emptyList(),
    val activity: Map<Int, UidActivity> = emptyMap(),
) {
    val totalApps: Double get() = items.sumOf { it.total }
    val ok: Boolean get() = items.isNotEmpty()
}

/** Lecture de `dumpsys batterystats` (pur, testable sans téléphone). */
object BatteryParse {
    /** « u0a123 » → 10123, « 1000 » → 1000, « u10a5 » → 1010005. */
    fun uid(s: String): Int? {
        Regex("^u(\\d+)a(\\d+)$").matchEntire(s)?.let { m -> return m.groupValues[1].toInt() * 100000 + 10000 + m.groupValues[2].toInt() }
        Regex("^u(\\d+)i(\\d+)$").matchEntire(s)?.let { m -> return m.groupValues[1].toInt() * 100000 + 99000 + m.groupValues[2].toInt() }
        Regex("^u(\\d+)s(\\d+)$").matchEntire(s)?.let { m -> return m.groupValues[1].toInt() * 100000 + m.groupValues[2].toInt() }
        return s.toIntOrNull()
    }

    /** « 1h 2m 3s 4ms » → millisecondes. */
    fun duration(s: String): Long {
        var ms = 0L
        Regex("(\\d+)(d|h|ms|m|s)\\b").findAll(s).forEach { m ->
            val n = m.groupValues[1].toLong()
            ms += when (m.groupValues[2]) { "d" -> n * 86_400_000; "h" -> n * 3_600_000; "m" -> n * 60_000; "s" -> n * 1000; else -> n }
        }
        return ms
    }

    /** « 1.23MB » → octets. */
    fun bytes(n: String, unit: String): Long {
        val v = n.replace(",", ".").toDoubleOrNull() ?: return 0
        return (v * when (unit.uppercase()) { "KB" -> 1024.0; "MB" -> 1048576.0; "GB" -> 1073741824.0; else -> 1.0 }).toLong()
    }

    // « UID u0a123: 12.3 … » (majuscules : « Uid … packets » est une autre section)
    private val UID_LINE = Regex("^\\s*UID (\\S+): ([\\d.]+)(.*)$")
    // « cpu=2.71 » oui, « cpu:fg=1.24 » non (détail par état déjà compté)
    private val PAIR = Regex("(?<![:\\w])([a-z][a-z_0-9]*)=([\\d.]+)")
    private val STATE = Regex("\\b(fg|bg|fgs|cached): ([\\d.]+)")
    private val GLOBAL = Regex("^\\s+([a-z][a-z_ ]*?): ([\\d.]+) apps: ([\\d.]+)")
    private val CAP = Regex("Capacity: ([\\d.]+)")
    private val COMPUTED = Regex("Computed drain: ([\\d.]+)")
    private val ACTUAL = Regex("actual drain: ([\\d.\\-]+)")
    private val WL = Regex("^\\s*Wake lock (\\S+) (.+?): ((?:\\d+(?:d|h|ms|m|s) ?)+)\\((\\d+) times\\)")
    private val UID_HEADER = Regex("^  (u\\d+[asi]\\d+|\\d+):\\s*$")
    private val WAKEUP = Regex("^\\s+Wakeup alarm .+: (\\d+) times")
    private val NET = Regex("^\\s+(Mobile|Wi-Fi) network: ([\\d.,]+)\\s*(B|KB|MB|GB) received, ([\\d.,]+)\\s*(B|KB|MB|GB) sent")

    fun parse(text: String): BatteryReport {
        val lines = text.lines()
        var cap = 0.0; var drain = 0.0; var actual: String? = null
        var onBattery = 0L; var on = 0.0; var off = 0.0; var screenOff = 0L; var screenOnMs = 0L
        val global = LinkedHashMap<String, Double>()
        val globalMs = LinkedHashMap<String, Long>()
        val items = LinkedHashMap<Int, PowerItem>()
        val wls = ArrayList<WakeLock>()
        val act = HashMap<Int, UidActivity>()
        var inPower = false
        var inGlobal = false
        var current: Int? = null
        var i = 0
        while (i < lines.size) {
            val l = lines[i]
            val t = l.trim()
            when {
                t.startsWith("Estimated power use") -> { inPower = true; inGlobal = false }
                inPower && t.startsWith("Capacity:") -> {
                    CAP.find(t)?.let { cap = it.groupValues[1].toDouble() }
                    COMPUTED.find(t)?.let { drain = it.groupValues[1].toDouble() }
                    actual = ACTUAL.find(t)?.groupValues?.get(1)
                }
                inPower && t == "Global" -> inGlobal = true
                inPower && UID_LINE.matches(l) -> {
                    inGlobal = false
                    val m = UID_LINE.matchEntire(l)!!
                    val u = uid(m.groupValues[1])
                    // Le détail peut être sur la même ligne ou sur les lignes suivantes plus indentées
                    val sb = StringBuilder(m.groupValues[3])
                    val indent = l.indexOfFirst { !it.isWhitespace() }
                    var j = i + 1
                    while (j < lines.size) {
                        val n = lines[j]
                        if (n.isBlank() || UID_LINE.matches(n)) break
                        if (n.indexOfFirst { !it.isWhitespace() } <= indent) break
                        sb.append(' ').append(n.trim()); j++
                    }
                    i = j - 1
                    if (u != null && u >= 0) {
                        val body = sb.toString()
                        val parts = LinkedHashMap<String, Double>()
                        PAIR.findAll(body).forEach { p -> parts.putIfAbsent(p.groupValues[1], p.groupValues[2].toDouble()) }
                        val st = HashMap<String, Double>()
                        STATE.findAll(body).forEach { p -> st.putIfAbsent(p.groupValues[1], p.groupValues[2].toDouble()) }
                        val prev = items[u]
                        val total = m.groupValues[2].toDouble() + (prev?.total ?: 0.0)
                        items[u] = PowerItem(
                            u, total, st["fg"] ?: 0.0, st["bg"] ?: 0.0, st["fgs"] ?: 0.0, st["cached"] ?: 0.0,
                            if (prev == null) parts else (prev.parts.keys + parts.keys).associateWith { (prev.parts[it] ?: 0.0) + (parts[it] ?: 0.0) },
                        )
                    }
                }
                inPower && inGlobal && GLOBAL.containsMatchIn(l) -> GLOBAL.find(l)!!.let { m ->
                    val k = m.groupValues[1].trim().replace(' ', '_')
                    global.putIfAbsent(k, m.groupValues[2].toDouble())
                    l.substringAfter("duration:", "").takeIf { it.isNotBlank() }?.let { globalMs.putIfAbsent(k, duration(it)) }
                }
                t.startsWith("Time on battery:") && onBattery == 0L -> onBattery = duration(t.substringAfter(":").substringBefore("("))
                t.startsWith("Time on battery screen off:") && screenOff == 0L -> screenOff = duration(t.substringAfter(":").substringBefore("("))
                t.startsWith("Screen on:") && screenOnMs == 0L -> screenOnMs = duration(t.substringAfter(":").substringBefore("("))
                t.startsWith("Screen on discharge:") -> on = t.substringAfter(":").trim().substringBefore(' ').toDoubleOrNull() ?: on
                t.startsWith("Screen off discharge:") -> off = t.substringAfter(":").trim().substringBefore(' ').toDoubleOrNull() ?: off
                WL.containsMatchIn(l) -> WL.find(l)!!.let { m ->
                    val u = uid(m.groupValues[1])
                    if (u != null) wls += WakeLock(u, m.groupValues[2].trim(), duration(m.groupValues[3]), m.groupValues[4].toInt())
                }
                UID_HEADER.matches(l) -> { current = uid(UID_HEADER.matchEntire(l)!!.groupValues[1]); inPower = false }
                current != null && WAKEUP.containsMatchIn(l) -> {
                    val c = current!!
                    val a = act[c] ?: UidActivity()
                    act[c] = UidActivity(a.wakeups + WAKEUP.find(l)!!.groupValues[1].toInt(), a.mobileBytes, a.wifiBytes)
                }
                current != null && NET.containsMatchIn(l) -> {
                    val c = current!!
                    val m = NET.find(l)!!
                    val b = bytes(m.groupValues[2], m.groupValues[3]) + bytes(m.groupValues[4], m.groupValues[5])
                    val a = act[c] ?: UidActivity()
                    act[c] = if (m.groupValues[1] == "Mobile") UidActivity(a.wakeups, a.mobileBytes + b, a.wifiBytes) else UidActivity(a.wakeups, a.mobileBytes, a.wifiBytes + b)
                }
            }
            i++
        }
        // Durée écran allumé : ligne dédiée, sinon temps sur batterie moins temps écran éteint
        if (!globalMs.containsKey("screen")) {
            val sOn = if (screenOnMs > 0) screenOnMs else if (screenOff > 0) onBattery - screenOff else 0L
            if (sOn > 0) globalMs["screen"] = sOn
        }
        return BatteryReport(
            cap, drain, actual, onBattery, on, off, global, globalMs,
            items.values.filter { it.total > 0.0 }.sortedByDescending { it.total },
            wls.sortedByDescending { it.ms },
            act,
        )
    }

    /** Nom français d'une source de consommation. */
    fun partName(k: String): String = when (k) {
        "screen" -> "Écran"
        "cpu" -> "Processeur"
        "wifi" -> "Wi-Fi"
        "mobile_radio" -> "Réseau mobile"
        "gnss" -> "GPS"
        "bluetooth" -> "Bluetooth"
        "camera" -> "Caméra"
        "flashlight" -> "Lampe torche"
        "audio" -> "Audio"
        "video" -> "Vidéo"
        "sensors" -> "Capteurs"
        "wakelock" -> "Maintien en éveil"
        "phone" -> "Appels"
        "idle" -> "Veille"
        "memory" -> "Mémoire"
        "system_services" -> "Services système"
        "ambient_display" -> "Always On Display"
        "reattributed" -> "Réattribué"
        "any" -> "Autre"
        else -> k.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    /** Nom des comptes système connus (pas des applis). */
    fun systemUid(uid: Int): String? = when (uid % 100000) {
        0 -> "Noyau Android"
        1000 -> "Système Android"
        1001 -> "Téléphonie (radio)"
        1002 -> "Bluetooth"
        1010 -> "Wi-Fi"
        1013 -> "Lecture multimédia"
        1041 -> "Audio"
        1046 -> "Codecs multimédia"
        1047 -> "Caméra (service)"
        1068 -> "Réseau"
        2000 -> "Shell (Shizuku, débogage)"
        else -> null
    }

    /** Lignes de `dumpsys battery` (Samsung) : santé et cycles si exposés. */
    fun health(text: String): Pair<Int?, Int?> {
        fun num(key: String) = Regex("$key:\\s*(\\d+)").find(text)?.groupValues?.get(1)?.toIntOrNull()
        val asoc = num("mSavedBatteryAsoc") ?: num("battery_asoc")
        val usage = num("mSavedBatteryUsage")
        val cycles = num("cycle count") ?: num("Cycle count") ?: usage?.let { it / 100 }
        return asoc?.takeIf { it in 1..110 } to cycles
    }
}
