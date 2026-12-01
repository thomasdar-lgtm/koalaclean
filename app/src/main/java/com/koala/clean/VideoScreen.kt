package com.koala.clean

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

fun quality(v: VideoInfo): String {
    val s = v.shortSide
    val q = when { s >= 2000 -> "4K"; s >= 1000 -> "1080p"; s >= 700 -> "720p"; else -> "${s}p" }
    val min = v.durationMs / 60000; val sec = (v.durationMs / 1000) % 60
    return "$q · ${min}:${"%02d".format(sec)}"
}

@Composable
fun VideoScreen(app: AppState) {
    LaunchedEffect(Unit) { if (app.videos == null) app.probeVideos() }
    var to1080 by remember { mutableStateOf(false) }
    var sel by remember { mutableStateOf(setOf<String>()) }
    var confirm by remember { mutableStateOf(false) }
    var drop by remember { mutableStateOf(false) }
    val infos = app.videos
    val list = infos?.filter { VideoMath.worth(it, to1080) }?.sortedByDescending { VideoMath.gain(it, to1080) }.orEmpty()
    val current = sel.filter { p -> list.any { it.item.path == p } }.toSet()
    val chosen = list.filter { it.item.path in current }
    val gain = chosen.sumOf { VideoMath.gain(it, to1080) }
    val all = list.isNotEmpty() && current.size == list.size

    Column(Modifier.fillMaxSize()) {
        TopBar(app, "Vidéos à compresser", if (infos == null) "Examen des vidéos…" else "${plural(list.size, "vidéo")} · ≈ ${fmtSize(list.sumOf { VideoMath.gain(it, to1080) })} à gagner") {
            if (list.isNotEmpty()) Text(
                if (all) "Aucun" else "Tout", Modifier.clip(RoundedCornerShape(12.dp)).clickable { sel = if (all) emptySet() else list.map { it.item.path }.toSet() }.padding(10.dp),
                color = Yellow, fontWeight = FontWeight.Bold,
            )
        }
        when {
            infos == null -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Yellow) }
            else -> LazyColumn(Modifier.weight(1f)) {
                item {
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        Text(
                            "Réencodage en H.265 : même définition, qualité quasi identique, environ deux fois moins de place. La date de la vidéo est conservée.",
                            color = Muted, fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { to1080 = !to1080 }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Check(to1080)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Réduire les vidéos 4K en 1080p", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text("Gain beaucoup plus important ; parfait pour regarder sur le téléphone ou la TV", color = Muted, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
                if (list.isEmpty()) item {
                    Text("Rien à compresser : tes vidéos sont déjà bien optimisées.", Modifier.padding(20.dp), color = Soft, fontSize = 15.sp)
                }
                items(list, key = { it.item.path }) { v ->
                    Row(
                        Modifier.fillMaxWidth().clickable { sel = if (v.item.path in current) current - v.item.path else current + v.item.path }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Check(v.item.path in current)
                        Spacer(Modifier.width(12.dp))
                        Thumb(v.item) { open(app, v.item.path) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(v.item.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${quality(v)} · ${rel(app, v.item.parent)}", color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(fmtSize(v.item.size), color = Soft, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("→ ${fmtSize(VideoMath.estimate(v, to1080))}", color = Green, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        if (current.isNotEmpty()) Box(Modifier.fillMaxWidth().background(Navy2).padding(horizontal = 16.dp, vertical = 10.dp)) {
            Pill("Compresser ${current.size} · ≈ ${fmtSize(gain)} gagnés", Modifier.fillMaxWidth(), primary = true, glyph = G.Compress) { confirm = true }
        }
    }
    if (confirm) KDialog(
        "Compresser ${plural(chosen.size, "vidéo")} ?",
        onDismiss = { confirm = false },
        buttons = {
            Pill("Annuler") { confirm = false }
            Pill("Compresser", primary = true) { confirm = false; app.compress(chosen, to1080, drop); sel = emptySet() }
        },
    ) {
        Text(
            "Environ ${fmtSize(gain)} gagnés. Compter quelques secondes à une minute par vidéo ; garde le téléphone allumé avec l'appli ouverte.\n\n" +
                "Chaque résultat est vérifié (durée identique, fichier plus petit) avant de remplacer l'original. Sinon, l'original reste tel quel.",
            color = Soft, fontSize = 15.sp,
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { drop = !drop }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Check(drop)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Supprimer les originaux", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    if (drop) "La place est libérée tout de suite, sans retour possible" else "Sinon ils restent 7 jours dans la corbeille Koalaclean (place libérée ensuite)",
                    color = Muted, fontSize = 12.sp,
                )
            }
        }
    }
}

/** Fenêtre de progression de la compression. */
@Composable
fun CompressOverlay(app: AppState, s: CompressState) {
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Column(
            Modifier.clip(RoundedCornerShape(22.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(22.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Compression ${s.index} / ${s.total}", fontWeight = FontWeight.Black, fontSize = 18.sp)
            Spacer(Modifier.height(6.dp))
            Text(s.name, color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(14.dp))
            Text("${s.percent} %", color = Yellow, fontWeight = FontWeight.Black, fontSize = 28.sp)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.width(220.dp), color = Yellow, trackColor = Line)
            Spacer(Modifier.height(18.dp))
            Pill("Arrêter", danger = true) { app.cancelCompress() }
        }
    }
}
