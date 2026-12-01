package com.koala.clean

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Vignette carrée sélectionnable (grille de photos). */
@Composable
fun PhotoTile(app: AppState, f: FileItem, selected: Boolean, badge: String?, modifier: Modifier, warn: Boolean = false, onToggle: () -> Unit) {
    Box(
        modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp))
            .border(3.dp, if (selected) Red else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle),
    ) {
        BoxThumb(f)
        Box(Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(Navy.copy(alpha = 0.55f))) { Check(selected) }
        if (badge != null) Text(
            badge, Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(8.dp)).background(if (warn) Orange else Green).padding(horizontal = 6.dp, vertical = 2.dp),
            color = Navy, fontSize = 11.sp, fontWeight = FontWeight.Black,
        )
        Box(
            Modifier.align(Alignment.BottomEnd).padding(6.dp).size(28.dp).clip(CircleShape).background(Navy.copy(alpha = 0.7f)).clickable { open(app, f.path) },
            contentAlignment = Alignment.Center,
        ) { Glyph(G.Search, androidx.compose.ui.graphics.Color.White, 16.dp) }
        Text(
            fmtSize(f.size), Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(8.dp)).background(Navy.copy(alpha = 0.7f)).padding(horizontal = 6.dp, vertical = 2.dp),
            color = androidx.compose.ui.graphics.Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        )
    }
}

/** Vignette qui remplit sa boîte. */
@Composable
fun BoxThumb(f: FileItem) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        Thumb(f, maxWidth.value.toInt())
    }
}

@Composable
fun SimilarScreen(app: AppState) {
    val ph = app.photos ?: return
    val sets = ph.similar
    var sel by remember { mutableStateOf(setOf<String>()) }
    val alive = sets.flatten().mapTo(HashSet()) { it.item.path }
    val current = sel.filter { it in alive }.toSet()
    val bytes = sets.flatten().filter { it.item.path in current }.sumOf { it.item.size }

    fun toggle(s: List<PhotoInfo>, p: String) {
        sel = if (p in current) current - p
        else if (s.all { it.item.path == p || it.item.path in current }) { app.msg("Garde au moins une photo de la série"); current }
        else current + p
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(app, "Photos similaires", "${plural(sets.size, "série")} · ${fmtSize(ph.similarGain)} récupérables") {
            if (sets.isNotEmpty()) Text(
                "Auto", Modifier.clip(RoundedCornerShape(12.dp)).clickable { sel = sets.flatMap { s -> s.drop(1).map { it.item.path } }.toSet() }.padding(10.dp),
                color = Yellow, fontWeight = FontWeight.Bold,
            )
        }
        if (sets.isEmpty()) Empty("Aucune série", "Pas de photos similaires à trier.", Modifier.weight(1f))
        else LazyColumn(Modifier.weight(1f)) {
            item {
                Text(
                    "Photos prises à peu d'intervalle qui se ressemblent. La plus nette est marquée ; « Auto » sélectionne toutes les autres.",
                    Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), color = Muted, fontSize = 13.sp,
                )
            }
            sets.forEachIndexed { i, s ->
                item(key = "s$i") {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${s.size} photos · ${fmtDate(s.minOf { it.item.modified })}", color = Yellow, fontSize = 13.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                            Text(
                                "Garder la plus nette",
                                Modifier.clip(RoundedCornerShape(10.dp)).clickable { sel = current - s[0].item.path + s.drop(1).map { it.item.path } }.padding(6.dp),
                                color = Soft, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.size(6.dp))
                        s.chunked(3).forEach { row ->
                            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { p ->
                                    PhotoTile(app, p.item, p.item.path in current, if (p === s[0]) "Plus nette" else null, Modifier.weight(1f)) { toggle(s, p.item.path) }
                                }
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
        DeleteBar(app, current, bytes, "photo") { sel = emptySet() }
    }
}

@Composable
fun BadScreen(app: AppState) {
    val ph = app.photos ?: return
    val list = ph.bad
    var sel by remember { mutableStateOf(setOf<String>()) }
    val alive = list.mapTo(HashSet()) { it.first.item.path }
    val current = sel.filter { it in alive }.toSet()
    val bytes = list.filter { it.first.item.path in current }.sumOf { it.first.item.size }
    val all = alive.isNotEmpty() && current.size == alive.size
    Column(Modifier.fillMaxSize()) {
        TopBar(app, "Photos ratées", "${plural(list.size, "photo")} · ${fmtSize(list.sumOf { it.first.item.size })}") {
            if (list.isNotEmpty()) Text(
                if (all) "Aucun" else "Tout", Modifier.clip(RoundedCornerShape(12.dp)).clickable { sel = if (all) emptySet() else alive }.padding(10.dp),
                color = Yellow, fontWeight = FontWeight.Bold,
            )
        }
        if (list.isEmpty()) Empty("Aucune photo ratée", "Toutes tes photos ont l'air correctes.", Modifier.weight(1f))
        else LazyColumn(Modifier.weight(1f)) {
            item {
                Text(
                    "Photos de l'appareil photo très sombres, presque unies (prises dans la poche) ou nettement plus floues que les autres. Vérifie avant de supprimer.",
                    Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), color = Muted, fontSize = 13.sp,
                )
            }
            items(list.chunked(3), key = { it[0].first.item.path }) { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (p, flaw) ->
                        PhotoTile(app, p.item, p.item.path in current, flaw.label, Modifier.weight(1f), warn = true) {
                            sel = if (p.item.path in current) current - p.item.path else current + p.item.path
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        DeleteBar(app, current, bytes, "photo") { sel = emptySet() }
    }
}
