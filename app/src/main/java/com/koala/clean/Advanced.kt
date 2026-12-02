package com.koala.clean

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Carte « Mode avancé » de l'accueil : état de Shizuku et actions. */
@Composable
fun ShizukuCard(app: AppState) {
    var guide by remember { mutableStateOf(false) }
    CardBox {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(Yellow.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) { Glyph(G.Gear, Yellow, 22.dp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Mode avancé", fontWeight = FontWeight.Black, fontSize = 17.sp)
                    Text(
                        when (app.shz) {
                            Shz.Missing -> "Nécessite l'appli Shizuku"
                            Shz.Stopped -> "Shizuku n'est pas démarré"
                            Shz.NeedPerm -> "Shizuku attend ton autorisation"
                            Shz.Ready -> "Actif"
                        },
                        color = if (app.shz == Shz.Ready) Green else Muted, fontSize = 13.sp,
                    )
                }
                Text("Aide", Modifier.clip(RoundedCornerShape(10.dp)).clickable { guide = true }.padding(8.dp), color = Yellow, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            when (app.shz) {
                Shz.Missing -> {
                    Text("Shizuku donne à Koalaclean les droits nécessaires pour vider tous les caches, explorer les données cachées des applis et désactiver les applis système.", color = Soft, fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    Pill("Installer Shizuku", primary = true, glyph = G.Download) { Shell.openStore(app.ctx) }
                }
                Shz.Stopped -> {
                    Text("Shizuku doit être démarré par le débogage sans fil (à refaire après chaque redémarrage du téléphone).", color = Soft, fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Pill("Ouvrir Shizuku", primary = true, glyph = G.Open) { Shell.openApp(app.ctx) }
                        Pill("Comment faire", glyph = G.Info) { guide = true }
                    }
                }
                Shz.NeedPerm -> Pill("Autoriser Koalaclean", primary = true, glyph = G.Shield) { Shell.request() }
                Shz.Ready -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdvRow(G.Trash, "Vider le cache de toutes les applis", "Sans risque : les applis le recréent au besoin") { app.trimCaches() }
                    AdvRow(G.Folder, "Données cachées des applis", "Android/data et Android/obb : restes d'applis, gros fichiers") { app.screen = Screen.Hidden }
                    AdvRow(G.Apps, "Applis système inutiles", "Sélection commentée, à désactiver en un appui") { app.screen = Screen.Bloat }
                }
            }
        }
    }
    if (guide) ShizukuGuide { guide = false }
}

@Composable
fun AdvRow(g: G, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CardHi).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(g, Yellow, 22.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(sub, color = Muted, fontSize = 12.sp)
        }
        Glyph(G.Right, Muted, 16.dp)
    }
}

@Composable
fun ShizukuGuide(onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    KDialog("Démarrer Shizuku", onDismiss = onClose, buttons = {
        Pill("Options développeur") { Shell.openDevOptions(ctx) }
        Pill("OK", primary = true, onClick = onClose)
    }) {
        val steps = listOf(
            "Une seule fois : Paramètres → À propos du téléphone → Informations sur le logiciel → appuie 7 fois sur « Numéro de version ».",
            "Le téléphone doit être connecté en Wi-Fi.",
            "Ouvre Shizuku → « Démarrer par le débogage sans fil » → « Appairage ». Une notification apparaît.",
            "Va dans Options de développement → Débogage sans fil (active-le) → « Associer l'appareil avec un code ». Tape le code dans la notification de Shizuku.",
            "Dans Shizuku, appuie sur « Démarrer ». C'est prêt : reviens dans Koalaclean et autorise-le.",
            "Après un redémarrage du téléphone : rouvre Shizuku et appuie juste sur « Démarrer » (Wi-Fi allumé).",
        )
        steps.forEachIndexed { i, s ->
            Row(Modifier.padding(vertical = 5.dp)) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(Yellow), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", color = Navy, fontWeight = FontWeight.Black, fontSize = 13.sp)
                }
                Spacer(Modifier.width(10.dp))
                Text(s, color = Soft, fontSize = 14.sp)
            }
        }
    }
}

// ───────────── Données cachées (Android/data, Android/obb) ─────────────

fun appLabel(app: AppState, pkg: String): String? = app.apps?.firstOrNull { it.pkg == pkg }?.label

@Composable
fun HiddenScreen(app: AppState) {
    LaunchedEffect(Unit) { if (app.hidden == null) app.loadHidden() }
    val list = app.hidden
    val inst = app.installed
    var sel by remember { mutableStateOf(setOf<String>()) }
    var confirm by remember { mutableStateOf(false) }
    val orphans = list?.filter { inst.isNotEmpty() && it.pkg !in inst }.orEmpty()
    val others = list?.filter { it !in orphans }.orEmpty()
    val current = sel.filter { p -> orphans.any { it.path == p } }.toSet()
    val bytes = orphans.filter { it.path in current }.sumOf { it.size }

    Column(Modifier.fillMaxSize()) {
        TopBar(app, "Données cachées", if (list == null) "Lecture…" else "${plural(list.size, "dossier")} · ${fmtSize(list.sumOf { it.size })}") {
            IconBtn(G.Update, Soft) { app.loadHidden() }
        }
        if (list == null || app.hiddenLoading && list.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Yellow) }
        } else LazyColumn(Modifier.weight(1f)) {
            item {
                Text(
                    "Dossiers Android/data et Android/obb, invisibles sans Shizuku. Touche une appli pour voir ce qu'elle stocke. Pas de corbeille ici : les suppressions sont définitives.",
                    Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), color = Muted, fontSize = 13.sp,
                )
            }
            if (orphans.isNotEmpty()) {
                item {
                    Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("APPLIS DÉSINSTALLÉES · ${fmtSize(orphans.sumOf { it.size })}", color = Orange, fontSize = 13.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                        val all = current.size == orphans.size
                        Text(if (all) "Aucun" else "Tout", Modifier.clip(RoundedCornerShape(10.dp)).clickable { sel = if (all) emptySet() else orphans.map { it.path }.toSet() }.padding(8.dp), color = Yellow, fontWeight = FontWeight.Bold)
                    }
                }
                items(orphans, key = { "o" + it.path }) { d ->
                    DataRow(app, d, null, d.path in current) { sel = if (d.path in current) current - d.path else current + d.path }
                }
            }
            item { Text("APPLIS INSTALLÉES", Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp), color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Black) }
            items(others, key = { it.path }) { d -> DataRow(app, d, appLabel(app, d.pkg), null) { app.screen = Screen.HiddenApp(d.path) } }
        }
        if (current.isNotEmpty()) Box(Modifier.fillMaxWidth().background(Navy2).padding(horizontal = 16.dp, vertical = 10.dp)) {
            Pill("Supprimer ${current.size} · ${fmtSize(bytes)}", Modifier.fillMaxWidth(), primary = true, danger = true, glyph = G.Trash) { confirm = true }
        }
    }
    if (confirm) KDialog(
        "Supprimer ${plural(current.size, "dossier")} ?",
        onDismiss = { confirm = false },
        buttons = {
            Pill("Annuler") { confirm = false }
            Pill("Supprimer", primary = true, danger = true) { confirm = false; app.deleteHidden(current) { sel = emptySet() } }
        },
    ) { Text("${fmtSize(bytes)} de données d'applis qui ne sont plus installées. Suppression définitive.", color = Soft, fontSize = 15.sp) }
}

@Composable
fun DataRow(app: AppState, d: DataDir, label: String?, selected: Boolean?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (selected != null) { Check(selected); Spacer(Modifier.width(12.dp)) }
        if (label != null) AppIcon(d.pkg)
        else Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(CardHi), contentAlignment = Alignment.Center) { Glyph(G.Box, Orange, 22.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label ?: d.pkg, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (d.obb) "Android/obb" else "Android/data") + if (label != null) " · ${d.pkg}" else "", color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(fmtSize(d.size), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Soft)
        if (selected == null) { Spacer(Modifier.width(4.dp)); Glyph(G.Right, Muted, 16.dp) }
    }
}

@Composable
fun HiddenAppScreen(app: AppState, path: String) {
    val pkg = path.substringAfterLast('/')
    val scope = rememberCoroutineScope()
    var dirs by remember { mutableStateOf<List<Pair<String, Long>>?>(null) }
    var files by remember { mutableStateOf<List<DataFile>>(emptyList()) }
    var reload by remember { mutableStateOf(0) }
    var sel by remember { mutableStateOf(setOf<String>()) }
    var confirmFiles by remember { mutableStateOf(false) }
    var confirmDir by remember { mutableStateOf<Pair<String, Long>?>(null) }
    LaunchedEffect(reload) {
        if (app.frozen) return@LaunchedEffect
        val r = runCatching { withContext(Dispatchers.IO) { Shell.subDirs(path) to Shell.bigFiles(path) } }
        r.onSuccess { dirs = it.first; files = it.second }.onFailure { app.msg("Lecture impossible : Shizuku est-il démarré ?"); dirs = emptyList() }
    }
    if (app.frozen && dirs == null) { dirs = demoDirs(path); files = demoFiles(path) }
    val current = sel.filter { p -> files.any { it.path == p } }.toSet()
    val bytes = files.filter { it.path in current }.sumOf { it.size }

    Column(Modifier.fillMaxSize()) {
        TopBar(app, appLabel(app, pkg) ?: pkg, (if (path.contains("/obb/")) "Android/obb/" else "Android/data/") + pkg)
        val ds = dirs
        if (ds == null) Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Yellow) }
        else LazyColumn(Modifier.weight(1f)) {
            item { Text("DOSSIERS", Modifier.padding(start = 20.dp, top = 4.dp, bottom = 4.dp), color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Black) }
            if (ds.isEmpty()) item { Text("Aucun sous-dossier", Modifier.padding(horizontal = 20.dp), color = Soft) }
            items(ds, key = { "d" + it.first }) { (p, s) ->
                val name = p.substringAfterLast('/')
                val cache = HiddenMath.isCache(name)
                Row(Modifier.fillMaxWidth().clickable { confirmDir = p to s }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(CardHi), contentAlignment = Alignment.Center) { Glyph(G.Folder, if (cache) Green else Yellow, 22.dp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (cache) "Cache : sans risque à vider" else "Données de l'appli", color = if (cache) Green else Muted, fontSize = 12.sp)
                    }
                    Text(fmtSize(s), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Soft)
                    Spacer(Modifier.width(4.dp))
                    Glyph(G.Trash, Muted, 18.dp)
                }
            }
            item { Text("GROS FICHIERS (PLUS DE 2 MO)", Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp), color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Black) }
            if (files.isEmpty()) item { Text("Aucun", Modifier.padding(horizontal = 20.dp), color = Soft) }
            items(files, key = { "f" + it.path }) { f ->
                Row(
                    Modifier.fillMaxWidth().clickable { sel = if (f.path in current) current - f.path else current + f.path }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Check(f.path in current)
                    Spacer(Modifier.width(12.dp))
                    val c = catOf(f.name)
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(CardHi), contentAlignment = Alignment.Center) { Glyph(c.g, Color(c.color), 22.dp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${f.path.removePrefix(path).substringBeforeLast('/').ifEmpty { "/" }} · ${ago(f.modified)}", color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(fmtSize(f.size), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Soft)
                }
            }
        }
        if (current.isNotEmpty()) Box(Modifier.fillMaxWidth().background(Navy2).padding(horizontal = 16.dp, vertical = 10.dp)) {
            Pill("Supprimer ${current.size} · ${fmtSize(bytes)}", Modifier.fillMaxWidth(), primary = true, danger = true, glyph = G.Trash) { confirmFiles = true }
        }
    }
    if (confirmFiles) KDialog(
        "Supprimer ${plural(current.size, "fichier")} ?",
        onDismiss = { confirmFiles = false },
        buttons = {
            Pill("Annuler") { confirmFiles = false }
            Pill("Supprimer", primary = true, danger = true) {
                confirmFiles = false
                app.deleteHidden(current) { sel = emptySet(); scope.launch { reload++ } }
            }
        },
    ) {
        Text("${fmtSize(bytes)} libérés. Suppression définitive : l'appli pourrait devoir retélécharger ces fichiers (cartes, vidéos hors ligne, ressources de jeu…).", color = Soft, fontSize = 15.sp)
    }
    confirmDir?.let { (p, s) ->
        val cache = HiddenMath.isCache(p.substringAfterLast('/'))
        KDialog(
            "Vider « ${p.substringAfterLast('/')} » ?",
            onDismiss = { confirmDir = null },
            buttons = {
                Pill("Annuler") { confirmDir = null }
                Pill("Vider", primary = true, danger = true) { confirmDir = null; app.emptyHidden(p) { reload++ } }
            },
        ) {
            Text(
                "${fmtSize(s)} libérés. " + if (cache) "C'est un cache : l'appli le recréera si besoin."
                else "Ce ne sont pas des fichiers temporaires : l'appli peut perdre des téléchargements hors ligne, des sauvegardes de jeu ou des réglages.",
                color = Soft, fontSize = 15.sp,
            )
        }
    }
}

/** Données d'exemple pour les captures de contrôle. */
private fun demoDirs(path: String) = listOf("$path/files" to 1_900_000_000L, "$path/cache" to 640_000_000L, "$path/no_backup" to 12_000_000L)
private fun demoFiles(path: String) = listOf(
    DataFile("$path/files/offline/episode-12.mp4", 820_000_000, System.currentTimeMillis() - 40 * DAY),
    DataFile("$path/files/offline/episode-13.mp4", 790_000_000, System.currentTimeMillis() - 39 * DAY),
    DataFile("$path/cache/exo/9a7f.bin", 120_000_000, System.currentTimeMillis() - 2 * DAY),
)

// ───────────── Applis système déconseillées ─────────────

@Composable
fun BloatScreen(app: AppState) {
    val apps = app.apps
    val found = remember(apps) { BloatList.matches(apps.orEmpty()) }
    var sel by remember { mutableStateOf(setOf<String>()) }
    val current = sel.filter { p -> found.any { it.second.pkg == p } }.toSet()
    val chosen = found.filter { it.second.pkg in current }.map { it.second }
    val safe = found.filter { it.first.safe }
    val other = found.filter { !it.first.safe }

    Column(Modifier.fillMaxSize()) {
        TopBar(app, "Applis système inutiles", "${plural(found.size, "appli trouvée", "applis trouvées")} · ${fmtSize(found.sumOf { it.second.total })}") {
            if (safe.isNotEmpty()) Text(
                "Conseillées", Modifier.clip(RoundedCornerShape(12.dp)).clickable { sel = current + safe.map { it.second.pkg } }.padding(10.dp),
                color = Yellow, fontWeight = FontWeight.Bold,
            )
        }
        if (app.shz != Shz.Ready) ShizukuCard(app)
        if (apps == null) Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Yellow) }
        else if (found.isEmpty()) Empty("Rien à désactiver", "Aucune appli de la sélection n'est active sur ton téléphone.", Modifier.weight(1f))
        else LazyColumn(Modifier.weight(1f)) {
            item {
                Text(
                    "Une sélection d'applis préinstallées dont la plupart des gens n'ont pas besoin. Elles restent réactivables à tout moment depuis l'onglet Applis (filtre Système).",
                    Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), color = Muted, fontSize = 13.sp,
                )
            }
            if (safe.isNotEmpty()) item { Text("SANS RISQUE", Modifier.padding(start = 20.dp, top = 8.dp, bottom = 4.dp), color = Green, fontSize = 13.sp, fontWeight = FontWeight.Black) }
            items(safe, key = { it.second.pkg }) { (b, a) -> BloatRow(b, a, a.pkg in current) { sel = if (a.pkg in current) current - a.pkg else current + a.pkg } }
            if (other.isNotEmpty()) item { Text("SELON TON USAGE", Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp), color = Orange, fontSize = 13.sp, fontWeight = FontWeight.Black) }
            items(other, key = { it.second.pkg }) { (b, a) -> BloatRow(b, a, a.pkg in current) { sel = if (a.pkg in current) current - a.pkg else current + a.pkg } }
        }
        if (current.isNotEmpty() && app.shz == Shz.Ready) Box(Modifier.fillMaxWidth().background(Navy2).padding(horizontal = 16.dp, vertical = 10.dp)) {
            Pill("Désactiver ${current.size} · ${fmtSize(chosen.sumOf { it.total })}", Modifier.fillMaxWidth(), primary = true, danger = true, glyph = G.Close) { app.askDisable = chosen }
        }
    }
    app.askDisable?.let { l -> DisableDialog(app, l, after = { sel = emptySet() }) { app.askDisable = null } }
}

@Composable
fun BloatRow(b: Bloat, a: AppItem, selected: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Check(selected)
        Spacer(Modifier.width(12.dp))
        AppIcon(a.pkg)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(a.label.ifBlank { b.name }, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(b.role, color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(fmtSize(a.total), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Soft)
    }
}
