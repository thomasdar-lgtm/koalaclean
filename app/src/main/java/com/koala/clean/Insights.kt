package com.koala.clean

import java.util.Locale

enum class Level(val label: String) { Ok("Normal"), Watch("À surveiller"), Bad("Anormal") }

/** Geste proposé avec un constat. */
enum class Act(val label: String) { OpenApp("Voir l'appli"), Restrict("Restreindre"), Optimize("Réactiver l'optimisation"), Uninstall("Désinstaller"), Settings("Réglages batterie") }

class Insight(
    val level: Level,
    val title: String,
    val text: String,
    val tip: String? = null,
    val uid: Int? = null,
    val pkg: String? = null,
    val act: Act? = null,
)

/** Ce que l'analyse sait de chaque appli (nom, paquet, dernière ouverture). */
class AppFacts(val name: String, val pkg: String?, val lastUsed: Long = 0, val system: Boolean = false)

class Diagnosis(val score: Int, val insights: List<Insight>, val autonomyH: Double?, val remainingH: Double?) {
    val verdict: String get() = when { score >= 85 -> "Très bon"; score >= 65 -> "Correct"; score >= 45 -> "À améliorer"; else -> "Mauvais" }
}

/** Règles d'analyse de la batterie (pures, testables sans téléphone). */
object Insights {
    private fun f1(v: Double) = String.format(Locale.FRENCH, "%.1f", v)
    private fun pct(v: Double) = String.format(Locale.FRENCH, "%.0f %%", v)

    fun analyse(
        r: BatteryReport,
        facts: (Int) -> AppFacts,
        health: Int? = null,
        cycles: Int? = null,
        tempC: Double? = null,
        remainingMah: Int? = null,
        idleWhite: Set<String> = emptySet(),
        now: Long = System.currentTimeMillis(),
    ): Diagnosis {
        val out = ArrayList<Insight>()
        val h = r.onBatteryMs / 3_600_000.0
        val drain = if (r.computedDrain > 0) r.computedDrain else r.totalApps
        val cap = r.capacity.takeIf { it > 0 }
        val shortWindow = h < 2.0

        if (shortWindow) out += Insight(
            Level.Ok, "Pas encore assez de recul",
            "Le téléphone n'est sur batterie que depuis ${dur(r.onBatteryMs)}. Les chiffres seront plus parlants après quelques heures d'utilisation normale.",
        )

        // ── Veille (écran éteint) ──
        val screenOnMs = r.globalMs["screen"] ?: 0L
        val offH = (r.onBatteryMs - screenOnMs) / 3_600_000.0
        if (r.screenOffDrain > 0 && offH >= 1.0) {
            val rate = r.screenOffDrain / offH
            val pctH = cap?.let { rate * 100 / it }
            // Musique, GPS ou vidéo écran éteint : la « veille » n'en était pas vraiment une
            val activeMs = listOf("audio", "gnss", "video").sumOf { r.globalMs[it] ?: 0L }
            val active = activeMs >= 15 * 60_000
            var lvl = when { rate < 15 -> Level.Ok; rate < 35 -> Level.Watch; else -> Level.Bad }
            if (active && lvl != Level.Ok) lvl = if (lvl == Level.Bad) Level.Watch else Level.Ok
            out += Insight(
                lvl, "Écran éteint : ${rate.toInt()} mA" + (pctH?.let { " (${f1(it)} %/h)" } ?: ""),
                when {
                    rate < 15 -> "Écran éteint, ton téléphone dort bien : moins de 15 mA, c'est ce qu'on attend d'un S25."
                    active -> "C'est élevé pour de la veille, mais une partie vient d'une vraie utilisation écran éteint (musique, GPS ou vidéo pendant ${dur(activeMs)}). Au repos complet, un S25 descend sous 15 mA."
                    lvl == Level.Watch -> "Un peu élevé écran éteint (idéalement moins de 15 mA). Une ou deux applis travaillent probablement en arrière-plan."
                    else -> "Le téléphone ne dort pas vraiment quand l'écran est éteint : il perd beaucoup de batterie sans que tu l'utilises."
                },
                if (rate < 15) null else "Regarde plus bas les applis qui consomment en arrière-plan, empêchent la veille ou réveillent le téléphone.",
            )
        }

        // ── Écran allumé ──
        val onH = screenOnMs / 3_600_000.0
        if (r.screenOnDrain > 0 && onH >= 0.5) {
            val rate = r.screenOnDrain / onH
            val lvl = when { rate < 650 -> Level.Ok; rate < 950 -> Level.Watch; else -> Level.Bad }
            out += Insight(
                lvl, "Écran allumé : ${rate.toInt()} mA en moyenne",
                when (lvl) {
                    Level.Ok -> "Usage classique (réseaux sociaux, vidéos, navigation)."
                    Level.Watch -> "Usage plutôt intensif : jeux, vidéo en luminosité forte, caméra ou GPS."
                    Level.Bad -> "Consommation très forte écran allumé : jeux lourds, luminosité au maximum, ou réseau très faible."
                },
                if (lvl == Level.Ok) null else "Baisse la luminosité ou active la luminosité adaptative, et passe la fluidité de l'écran en « Standard » (60 Hz) quand tu n'en as pas besoin.",
            )
        }

        // ── Sources ──
        val total = r.global.values.sum().takeIf { it > 0 } ?: drain
        fun share(k: String) = (r.global[k] ?: 0.0) * 100 / total.coerceAtLeast(0.001)
        val screen = share("screen")
        if (screen > 0) out += Insight(
            if (screen > 70) Level.Watch else Level.Ok, "L'écran représente ${pct(screen)} de la consommation",
            if (screen > 70) "L'écran est de loin le premier poste. C'est normal si tu l'utilises beaucoup, mais c'est aussi là qu'on gagne le plus."
            else "C'est normal : l'écran est toujours l'un des premiers postes de consommation.",
            if (screen > 50) "Mode sombre, luminosité adaptative, délai de mise en veille de l'écran à 30 s et Always On Display désactivé ou « Toucher pour afficher »." else null,
        )
        val radio = share("mobile_radio")
        if (radio >= 8) out += Insight(
            if (radio >= 18) Level.Bad else Level.Watch, "Réseau mobile : ${pct(radio)} de la consommation",
            "La 4G/5G consomme d'autant plus que la réception est mauvaise. À la maison ou au travail avec une couverture faible, le téléphone pousse son émetteur en continu.",
            "Utilise le Wi-Fi dès que possible, et si la 5G capte mal chez toi, passe en 4G (Paramètres → Connexions → Réseaux mobiles → Mode réseau).",
        )
        val gps = share("gnss")
        if (gps >= 4) {
            val users = r.items.filter { (it.parts["gnss"] ?: 0.0) > 1 }.sortedByDescending { it.parts["gnss"] }.take(3).map { facts(it.uid).name }
            out += Insight(
                if (gps >= 10) Level.Bad else Level.Watch, "GPS : ${pct(gps)} de la consommation",
                "La localisation a beaucoup servi" + (if (users.isNotEmpty()) " (surtout ${users.joinToString(", ")})." else "."),
                "Normal pendant un trajet avec Waze ou Maps. Sinon, mets la localisation sur « Uniquement pendant l'utilisation » pour ces applis.",
            )
        }

        // ── Applis ──
        val tot = r.totalApps.coerceAtLeast(0.001)
        val per24 = if (h > 0) 24 / h else 1.0
        val dataUids = HashSet<Int>()
        // Données mobiles en arrière-plan
        for (p in r.items) {
            val f = facts(p.uid)
            val mob = r.activity[p.uid]?.mobileBytes ?: 0L
            val bg = p.bg + p.fgs + p.cached
            if (f.pkg != null && mob >= 150L * 1048576 && bg > p.fg) dataUids += p.uid
            if (f.pkg != null && mob >= 150L * 1048576 && bg > p.fg) out += Insight(
                if (mob >= 500L * 1048576) Level.Bad else Level.Watch, "${f.name} a téléchargé ${fmtMb(mob)} en 4G/5G",
                "Surtout pendant que tu ne l'utilisais pas. Le réseau mobile est très gourmand : ces téléchargements représentent l'essentiel de ses ${mahS(p.total)}.",
                "Vérifie ses réglages de téléchargement (mises à jour, sauvegardes, vidéos hors ligne) pour les limiter au Wi-Fi.",
                p.uid, f.pkg, Act.OpenApp,
            )
        }
        for (p in r.items) {
            val f = facts(p.uid)
            val s = p.total * 100 / tot
            val bg = p.bg + p.fgs + p.cached
            // Arrière-plan dominant
            if (!shortWindow && s >= 4 && bg >= p.total * 0.5 && bg > 15 && f.pkg != null && !f.system && p.uid !in dataUids) out += Insight(
                if (s >= 10) Level.Bad else Level.Watch, "${f.name} consomme surtout en arrière-plan",
                "${pct(s)} de la batterie, dont ${pct(bg * 100 / p.total)} quand tu ne l'utilises pas (${mahS(bg)}).",
                "Restreins-la en arrière-plan : elle ne fonctionnera que lorsque tu l'ouvres. Évite-le pour les messageries dont tu veux les notifications immédiates.",
                p.uid, f.pkg, Act.Restrict,
            )
            // Appli oubliée qui consomme
            if (f.pkg != null && !f.system && s >= 1.5 && f.lastUsed > 0 && now - f.lastUsed > 30 * DAY) out += Insight(
                Level.Bad, "${f.name} consomme sans être utilisée",
                "Pas ouverte depuis ${(now - f.lastUsed) / DAY} jours, mais ${pct(s)} de la batterie depuis la dernière charge.",
                "Si tu ne t'en sers plus, désinstalle-la ; sinon restreins-la en arrière-plan.",
                p.uid, f.pkg, Act.Uninstall,
            )
            // Exemptée d'optimisation et gourmande
            if (f.pkg != null && f.pkg in idleWhite && s >= 2) out += Insight(
                Level.Watch, "${f.name} échappe à l'optimisation de la batterie",
                "Elle a été exemptée de l'optimisation : Android ne la met jamais en sommeil, et elle consomme ${pct(s)} de la batterie.",
                "Réactive l'optimisation, sauf si elle doit vraiment tourner en permanence (appli de santé, domotique…).",
                p.uid, f.pkg, Act.Optimize,
            )
        }
        // Maintien en éveil (lecture audio exclue : la musique doit garder le téléphone éveillé)
        val audio = Regex("(?i)audiomix|exoplayer|mediaplayer|media_session|audio|playback")
        val wlByUid = r.wakelocks.filter { !audio.containsMatchIn(it.name) }.groupBy { it.uid }.mapValues { e -> e.value.sumOf { it.ms } }
        wlByUid.entries.sortedByDescending { it.value }.take(4).forEach { (uid, ms) ->
            val day = ms * per24
            val f = facts(uid)
            if (day >= 20 * 60_000) out += Insight(
                if (day >= 60 * 60_000) Level.Bad else Level.Watch, "${f.name} empêche la mise en veille",
                "Elle a gardé le téléphone éveillé ${dur(ms)} depuis la dernière charge" + (if (h >= 6 && per24 > 1.2) " (≈ ${dur(day.toLong())} par jour)." else ".") +
                    if (f.pkg == null) " C'est un service d'Android : souvent passager après une mise à jour." else "",
                if (f.pkg == null) "Redémarre le téléphone si ça persiste plus d'un jour." else "Musique ou navigation en cours ? C'est normal. Sinon, restreins-la en arrière-plan.",
                uid, f.pkg, if (f.pkg != null) Act.Restrict else null,
            )
        }
        // Réveils
        r.activity.entries.sortedByDescending { it.value.wakeups }.take(4).forEach { (uid, a) ->
            val day = a.wakeups * per24
            val f = facts(uid)
            // Android se réveille de lui-même régulièrement (détection de mouvement, réseau) : seuils plus hauts
            val sys = f.pkg == null
            val (warn, bad) = if (sys) 600.0 to 1500.0 else 150.0 to 400.0
            if (day >= warn) out += Insight(
                if (day >= bad) Level.Bad else Level.Watch, "${f.name} réveille le téléphone ${a.wakeups} fois",
                "Soit environ ${day.toInt()} réveils par jour. Chaque réveil sort le téléphone de son sommeil profond.",
                "Désactive les actualisations automatiques de l'appli (météo, widgets, synchronisation), ou restreins-la en arrière-plan.",
                uid, f.pkg, if (f.pkg != null) Act.Restrict else null,
            )
        }
        // Services système
        r.items.filter { it.uid % 100000 == 1000 || facts(it.uid).pkg == "com.google.android.gms" }.forEach { p ->
            val s = p.total * 100 / tot
            if (!shortWindow && s >= 15) out += Insight(
                Level.Watch, "${facts(p.uid).name} : ${pct(s)} de la consommation",
                "Les services d'Android sont plus gourmands que d'habitude. Ça arrive juste après une mise à jour ou une restauration (indexation, synchronisation).",
                "Si ça dure plus de 2 jours, redémarre le téléphone.",
                p.uid, null, null,
            )
        }

        // ── Santé ──
        if (health != null) out += Insight(
            when { health >= 90 -> Level.Ok; health >= 80 -> Level.Watch; else -> Level.Bad }, "Santé de la batterie : $health %",
            when {
                health >= 90 -> "La batterie garde l'essentiel de sa capacité d'origine."
                health >= 80 -> "Usure normale après un ou deux ans d'utilisation."
                else -> "La batterie a perdu une bonne partie de sa capacité : un remplacement redonnerait de l'autonomie."
            } + (cycles?.let { " $it cycles de charge." } ?: ""),
            if (health < 95) "Active « Protéger la batterie » (Paramètres → Batterie → Protection de la batterie, mode Maximum à 80 %) pour ralentir l'usure." else null,
            act = if (health < 95) Act.Settings else null,
        )
        if (tempC != null && tempC >= 40) out += Insight(
            Level.Bad, "Batterie chaude : ${f1(tempC)} °C",
            "La chaleur est ce qui use le plus une batterie.",
            "Évite de jouer ou d'utiliser le GPS pendant la charge, retire la coque si elle chauffe, et ne laisse pas le téléphone au soleil.",
        )

        // ── Note et autonomie ──
        val bad = out.count { it.level == Level.Bad }
        val watch = out.count { it.level == Level.Watch }
        val avg = if (h > 0) drain / h else 0.0
        val autonomy = if (avg > 1 && cap != null) cap / avg else null
        // Base : l'autonomie à ce rythme (30 h et plus = 100, 8 h = 30), puis les points relevés
        val base = if (autonomy == null || shortWindow) 100.0 else (30 + (autonomy - 8) / 22 * 70).coerceIn(30.0, 100.0)
        val score = (base - bad * 6 - watch * 3).toInt().coerceIn(5, 100)
        val remaining = if (avg > 1 && remainingMah != null) remainingMah / avg else null
        return Diagnosis(score, out.sortedBy { when (it.level) { Level.Bad -> 0; Level.Watch -> 1; Level.Ok -> 2 } }, autonomy, remaining)
    }

    private fun fmtMb(b: Long) = if (b >= 1073741824L) String.format(Locale.FRENCH, "%.1f Go", b / 1073741824.0) else "${b / 1048576} Mo"

    private fun mahS(v: Double) = if (v >= 10) "${v.toInt()} mAh" else String.format(Locale.FRENCH, "%.1f mAh", v)

    private fun dur(ms: Long): String {
        val m = ms / 60000
        return if (m < 60) "$m min" else "${m / 60} h ${"%02d".format(m % 60)}"
    }
}
