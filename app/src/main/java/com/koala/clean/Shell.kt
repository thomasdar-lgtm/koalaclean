package com.koala.clean

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import rikka.shizuku.Shizuku

enum class Shz { Missing, Stopped, NeedPerm, Ready }

/** Commandes avec les droits « shell » d'Android, via Shizuku. */
object Shell {
    const val PKG = "moe.shizuku.privileged.api"

    fun state(ctx: Context): Shz = runCatching {
        when {
            !Sys.isInstalled(ctx, PKG) && !Shizuku.pingBinder() -> Shz.Missing
            !Shizuku.pingBinder() -> Shz.Stopped
            Shizuku.isPreV11() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> Shz.NeedPerm
            else -> Shz.Ready
        }
    }.getOrDefault(Shz.Missing)

    fun request() = runCatching { Shizuku.requestPermission(42) }

    fun openStore(ctx: Context) {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PKG")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }.onFailure {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$PKG")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openApp(ctx: Context) {
        ctx.packageManager.getLaunchIntentForPackage(PKG)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun openDevOptions(ctx: Context) {
        runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { ctx.startActivity(Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Lance une commande et renvoie (code de sortie, sortie standard). */
    fun run(cmd: String): Pair<Int, String> {
        // Shizuku.newProcess n'est plus public dans l'API 13 : on y accède directement
        val m = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
        m.isAccessible = true
        val p = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
        val err = StringBuilder()
        val t = Thread { runCatching { err.append(p.errorStream.bufferedReader().readText()) } }.apply { start() }
        val out = p.inputStream.bufferedReader().readText()
        val code = p.waitFor()
        t.join(2000)
        return code to out
    }

    // ───── Actions ─────

    /** Vide le cache de toutes les applis (Android supprime les caches jusqu'à atteindre l'espace demandé). */
    fun trimCaches() = run("pm trim-caches 999999999999999")

    fun dataDirs(): List<DataDir> =
        HiddenMath.dataDirs(run("du -sk ${HiddenMath.DATA}/* ${HiddenMath.OBB}/* 2>/dev/null").second)

    fun subDirs(dir: String): List<Pair<String, Long>> = HiddenMath.subDirs(run("du -k -d 1 ${HiddenMath.q(dir)} 2>/dev/null").second, dir)

    fun bigFiles(dir: String, minKb: Int = 2048): List<DataFile> =
        HiddenMath.parseStat(run("find ${HiddenMath.q(dir)} -type f -size +${minKb}k -exec stat -c '%s|%Y|%n' {} + 2>/dev/null").second)

    /** Suppression définitive, limitée aux dossiers de données d'applis. Renvoie les chemins supprimés. */
    fun delete(paths: Collection<String>): Set<String> {
        val ok = paths.filter { HiddenMath.deletable(it) }
        if (ok.isEmpty()) return emptySet()
        ok.chunked(40).forEach { c -> run("rm -rf ${c.joinToString(" ") { HiddenMath.q(it) }}") }
        val still = run(ok.joinToString("; ") { "[ -e ${HiddenMath.q(it)} ] && echo ${HiddenMath.q(it)}" }).second.lines().map { it.trim() }.toSet()
        return ok.filter { it !in still }.toSet()
    }

    /** Vide le contenu d'un dossier sans supprimer le dossier lui-même. */
    fun emptyDir(dir: String): Boolean {
        if (!HiddenMath.deletable(dir)) return false
        return run("find ${HiddenMath.q(dir)} -mindepth 1 -delete").first == 0
    }

    // ───── Batterie ─────

    /** Statistiques de consommation depuis la dernière charge complète (sans l'historique détaillé). */
    fun batteryStats(): String {
        val cut = "sed -n '/Statistics since last charge/,\$p'"
        val a = run("dumpsys batterystats --charged 2>/dev/null | $cut").second
        return if (a.contains("Estimated power use") || a.length > 2000) a else run("dumpsys batterystats 2>/dev/null | $cut").second
    }

    fun batteryHealth(): String = run("dumpsys battery 2>/dev/null; echo \"cycle count: \$(cat /sys/class/power_supply/battery/battery_cycle 2>/dev/null)\"").second

    fun resetBatteryStats() = run("dumpsys batterystats --reset").first == 0

    /** Applis exemptées de l'optimisation de la batterie par l'utilisateur. */
    fun idleWhitelist(): Set<String> = run("dumpsys deviceidle whitelist").second.lines()
        .mapNotNull { l -> l.trim().split(',').takeIf { it.size >= 2 && it[0] == "user" }?.get(1) }.toSet()

    fun unwhitelist(pkg: String) = PKG_RE.matches(pkg) && run("cmd deviceidle whitelist -$pkg").first == 0

    fun bgRestricted(pkg: String): Boolean = PKG_RE.matches(pkg) && run("cmd appops get $pkg RUN_ANY_IN_BACKGROUND").second.contains("ignore")

    fun restrictBg(pkg: String, on: Boolean) = PKG_RE.matches(pkg) && run("cmd appops set $pkg RUN_ANY_IN_BACKGROUND ${if (on) "ignore" else "allow"}").first == 0

    fun forceStop(pkg: String) = PKG_RE.matches(pkg) && run("am force-stop $pkg").first == 0

    private val PKG_RE = Regex("^[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+$")

    fun disable(pkg: String) = PKG_RE.matches(pkg) && run("pm disable-user --user 0 $pkg").first == 0

    /**
     * Désactive en libérant la place : données effacées et mises à jour retirées (version d'usine gardée),
     * puis désactivation. Les deux premières étapes peuvent échouer sans gravité (appli jamais mise à jour…).
     */
    fun disableAndFree(pkg: String): Boolean {
        if (!PKG_RE.matches(pkg)) return false
        run("pm clear $pkg")
        run("pm uninstall-system-updates $pkg")
        return disable(pkg)
    }
    fun enable(pkg: String) = PKG_RE.matches(pkg) && run("pm enable $pkg").first == 0
}
