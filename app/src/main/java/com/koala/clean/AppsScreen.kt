package com.koala.clean

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class AppSort(val label: String) { Size("Taille"), Unused("Inutilisées"), Cache("Cache"), Name("Nom") }

/** Une appli « oubliée » : pas ouverte depuis 2 mois (ou jamais vue) et installée depuis plus de 2 mois. */
fun AppItem.unused(now: Long = System.currentTimeMillis()): Boolean =
    !system && now - installed > 60 * DAY && (lastUsed == 0L || now - lastUsed > 60 * DAY)

fun sortApps(list: List<AppItem>, sort: AppSort, now: Long = System.currentTimeMillis()): List<AppItem> = when (sort) {
    AppSort.Size -> list.sortedByDescending { it.total }
    AppSort.Cache -> list.sortedByDescending { it.cacheBytes }
    AppSort.Name -> list.sortedBy { it.label.lowercase() }
    AppSort.Unused -> list.filter { it.unused(now) }.sortedByDescending { it.total }
}

@Composable
fun AppIcon(pkg: String, size: Int = 44) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val img by produceState<ImageBitmap?>(null, pkg) { value = withContext(Dispatchers.IO) { Sys.icon(ctx, pkg)?.asImageBitmap() } }
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)).background(CardHi), contentAlignment = Alignment.Center) {
        val i = img
        if (i != null) Image(i, null, Modifier.size(size.dp)) else Glyph(G.Android, Muted, (size * 0.5f).dp)
    }
}

@Composable
fun AppsScreen(app: AppState) {
    var sort by remember { mutableStateOf(AppSort.Size) }
    var menu by remember { mutableStateOf<AppItem?>(null) }
    var disable by remember { mutableStateOf<AppItem?>(null) }
    val all = app.apps
    Column(Modifier.fillMaxSize()) {
        Header(app, "Applis")
        if (!app.hasUsage) {
            PermCard(
                "Accès aux données d'utilisation",
                "Pour connaître la place prise par chaque appli et savoir lesquelles tu n'ouvres plus, autorise Koalaclean dans la liste qui va s'ouvrir.",
                "Autoriser",
            ) { Sys.askUsage(app.ctx) }
        }
        if (all == null) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Yellow) }
            return@Column
        }
        val shown = remember(all, app.showSystem) { all.filter { it.system == app.showSystem } }
        val list = remember(shown, sort) { sortApps(shown, sort) }
        Row(Modifier.padding(horizontal = 20.dp)) {
            Text("${plural(shown.size, if (app.showSystem) "appli système" else "appli", if (app.showSystem) "applis système" else "applis")} · ${fmtSize(shown.sumOf { it.total })}", color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("Cache : ${fmtSize(shown.sumOf { it.cacheBytes })}", color = Muted, fontSize = 13.sp)
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Chip("Mes applis", !app.showSystem, glyph = G.Apps) { app.showSystem = false; if (sort == AppSort.Unused) sort = AppSort.Size }
            Chip("Système", app.showSystem, glyph = G.Gear) { app.showSystem = true; if (sort == AppSort.Unused) sort = AppSort.Size }
            AppSort.entries.filter { !(app.showSystem && it == AppSort.Unused) }.forEach { s -> Chip(s.label, sort == s) { sort = s } }
            if (app.showSystem) Chip("Sélection conseillée", false, glyph = G.Sparkle) { app.screen = Screen.Bloat }
        }
        if (list.isEmpty()) Empty(
            if (sort == AppSort.Unused) "Aucune appli oubliée" else "Aucune appli",
            if (sort == AppSort.Unused) "Toutes tes applis ont servi ces 2 derniers mois." else "",
            Modifier.weight(1f),
        )
        else LazyColumn(Modifier.weight(1f)) {
            items(list, key = { it.pkg }) { a ->
                Row(
                    Modifier.fillMaxWidth().clickable { menu = a }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(a.pkg)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.label, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            buildString {
                                append(if (a.lastUsed > 0) "Ouverte ${ago(a.lastUsed)}" else "Pas ouverte récemment")
                                if (a.cacheBytes >= 1024 * 1024) append(" · cache ${fmtSize(a.cacheBytes)}")
                                if (!a.enabled) append(" · désactivée")
                            },
                            color = if (a.unused()) Orange else Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(if (app.hasUsage) fmtSize(a.total) else "—", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Soft)
                }
            }
        }
    }

    menu?.let { a ->
        ActionSheet(
            "${a.label} · ${fmtSize(a.total)}",
            listOfNotNull(
                SheetItem(G.Trash, "Vider le cache (${fmtSize(a.cacheBytes)})") {
                    app.msg("Dans Stockage, appuie sur « Vider le cache »")
                    Sys.openAppSettings(app.ctx, a.pkg)
                },
                if (!a.system) SheetItem(G.Close, "Désinstaller", danger = true) { Sys.uninstall(app.ctx, a.pkg) } else null,
                if (app.shz == Shz.Ready && !a.enabled) SheetItem(G.Check, "Réactiver (mode avancé)") { app.setEnabled(a, true) }
                else if (app.shz == Shz.Ready) SheetItem(G.Close, "Désactiver (mode avancé)", danger = true) { disable = a }
                else null,
                SheetItem(G.Gear, if (a.system) "Réglages (désactiver, vider…)" else "Réglages de l'appli") { Sys.openAppSettings(app.ctx, a.pkg) },
            ),
        ) { menu = null }
    }
    disable?.let { a -> DisableDialog(app, listOf(a)) { disable = null } }
}

/** Confirmation de désactivation (une ou plusieurs applis), avec l'option « libérer la place ». */
@Composable
fun DisableDialog(app: AppState, list: List<AppItem>, after: () -> Unit = {}, onClose: () -> Unit) {
    var free by remember { mutableStateOf(true) }
    val size = list.sumOf { it.total }
    KDialog(
        if (list.size == 1) "Désactiver ${list[0].label} ?" else "Désactiver ${list.size} applis ?",
        onDismiss = onClose,
        buttons = {
            Pill("Annuler", onClick = onClose)
            Pill("Désactiver", primary = true, danger = true) { onClose(); app.disableApps(list, free, after) }
        },
    ) {
        Text(
            if (list.size == 1) "L'appli s'arrête et disparaît des menus. Tu pourras la réactiver depuis l'onglet Applis à tout moment."
            else "Les applis s'arrêtent et disparaissent des menus. Tu pourras les réactiver depuis l'onglet Applis à tout moment.",
            color = Soft, fontSize = 15.sp,
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { free = !free }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Check(free)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Libérer aussi la place${if (size > 0) " (jusqu'à ${fmtSize(size)})" else ""}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("Retire ses mises à jour et efface ses données. À la réactivation, elle repart de zéro et se remet à jour via le Store.", color = Muted, fontSize = 12.sp)
            }
        }
        if (list.size == 1) {
            Spacer(Modifier.height(8.dp))
            Text("Ne désactive pas une appli dont tu ne connais pas le rôle (clavier, téléphone, SMS, réglages, One UI Home…).", color = Muted, fontSize = 13.sp)
        }
    }
}
