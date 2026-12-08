package com.koala.clean

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun Header(app: AppState, title: String? = null) {
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var prot by remember { mutableStateOf(false) }
    if (prot) ProtectedDialog(app) { prot = false }
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (title == null) Logo(24) else Text(title, fontWeight = FontWeight.Black, fontSize = 24.sp)
        Spacer(Modifier.weight(1f))
        IconBtn(G.More) { menu = true }
    }
    if (menu) ActionSheet(
        "Koalaclean ${BuildConfig.VERSION_NAME}",
        listOf(
            SheetItem(G.Update, "Rechercher une mise à jour") {
                scope.launch {
                    val r = runCatching { Updater.check() }
                    r.onSuccess { app.upd.info = it; if (it == null) app.msg("Koalaclean ${BuildConfig.VERSION_NAME} est à jour") }
                    r.onFailure { app.msg("Pas de connexion pour vérifier les mises à jour") }
                }
            },
            SheetItem(G.Lock, "Dossiers protégés (${app.protectedDirs.size})") { prot = true },
            SheetItem(G.Shield, "Autorisations") {
                if (!app.hasFiles) Sys.askFiles(app.ctx) else if (!app.hasUsage) Sys.askUsage(app.ctx)
                else app.msg("Toutes les autorisations sont accordées")
            },
        ),
    ) { menu = false }
}

@Composable
fun Section(text: String) {
    Text(text.uppercase(), Modifier.padding(start = 22.dp, top = 18.dp, bottom = 8.dp), color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
}

@Composable
fun CardBox(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Box(
        modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card)
            .border(1.dp, Line, RoundedCornerShape(20.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(16.dp)
    ) { content() }
}

/** Carte d'autorisation manquante. */
@Composable
fun PermCard(title: String, text: String, button: String, onClick: () -> Unit) {
    CardBox {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(Yellow.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) { Glyph(G.Shield, Yellow, 22.dp) }
                Spacer(Modifier.width(12.dp))
                Text(title, fontWeight = FontWeight.Black, fontSize = 17.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text(text, color = Soft, fontSize = 14.sp)
            Spacer(Modifier.height(12.dp))
            Pill(button, primary = true, onClick = onClick)
        }
    }
}

@Composable
fun SpaceRing(used: Float, modifier: Modifier = Modifier, color: Color? = null) {
    Canvas(modifier) {
        val w = 14.dp.toPx()
        val tl = Offset(w / 2, w / 2)
        val sz = Size(size.width - w, size.height - w)
        drawArc(Line, 0f, 360f, false, tl, sz, style = Stroke(w))
        drawArc(color ?: if (used > 0.9f) Red else Yellow, -90f, 360f * used.coerceIn(0f, 1f), false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
    }
}

@Composable
fun HomeScreen(app: AppState) {
    val scan = app.scan
    val sp = app.space
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Header(app)

        // Espace du téléphone
        if (sp != null) CardBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val ratio = sp.used.toFloat() / sp.total.coerceAtLeast(1)
                Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                    SpaceRing(ratio, Modifier.fillMaxSize())
                    Text("${(ratio * 100).toInt()} %", fontWeight = FontWeight.Black, fontSize = 24.sp)
                }
                Spacer(Modifier.width(18.dp))
                Column {
                    Text(fmtSize(sp.free), color = Green, fontWeight = FontWeight.Black, fontSize = 26.sp)
                    Text("libres", color = Soft, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("${fmtSize(sp.used)} utilisés", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("sur ${fmtSize(sp.total)}", color = Muted, fontSize = 14.sp)
                }
            }
        }

        HistoryCard(app)

        if (!app.hasFiles) PermCard(
            "Accès aux fichiers",
            "Pour analyser tout le stockage et supprimer ce qui ne sert plus, Koalaclean a besoin de l'accès à tous les fichiers. Rien ne quitte le téléphone.",
            "Autoriser",
        ) { Sys.askFiles(app.ctx) }

        // Analyse
        val p = app.progress
        when {
            p != null -> CardBox {
                Column {
                    Text("Analyse en cours…", fontWeight = FontWeight.Black, fontSize = 17.sp)
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = Yellow, trackColor = Line)
                    Spacer(Modifier.height(10.dp))
                    Text("${p.files} fichiers · ${fmtSize(p.bytes)}", color = Soft, fontSize = 14.sp)
                    Text(p.step, color = Muted, fontSize = 13.sp, maxLines = 1)
                }
            }
            scan == null && app.hasFiles -> CardBox {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Glyph(G.Search, Yellow, 40.dp)
                    Spacer(Modifier.height(10.dp))
                    Text("Lance une analyse pour voir ce qui prend de la place", color = Soft, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(14.dp))
                    Pill("Analyser le téléphone", primary = true, glyph = G.Search) { app.askScan = true }
                }
            }
            scan != null -> Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Analyse ${if (scan.full) "complète" else "rapide"} ${ago(scan.at)} · ${plural(scan.files.size, "fichier")}", color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Pill("Relancer", glyph = G.Update) { app.askScan = true }
            }
        }

        if (app.trashItems.isNotEmpty()) {
            Section("Corbeille")
            BinRow(app)
        }

        if (scan != null) {
            Section("Répartition")
            CardBox { Breakdown(app, scan) }

            Section("À nettoyer")
            val inst = app.installed
            val v = app.view ?: scan
            Group.entries.forEach { g ->
                val n = v.count(g, inst)
                if (n > 0) GroupRow(g, n, v.gain(g, inst)) { app.screen = Screen.Items(g) }
            }
            PhotoRows(app)
            VideoRow(app, v)
            val wa = remember(v) { v.files.filter { Whats.catOf(it.path) != null } }
            if (wa.isNotEmpty()) PhotoRow(G.Chat, "WhatsApp en détail", "Vocaux, vidéos, envoyés, statuts… ${plural(wa.size, "fichier")}", wa.sumOf { it.size }) { app.screen = Screen.Wa }
            if (app.protectedDirs.isNotEmpty()) Row(Modifier.padding(horizontal = 22.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(G.Lock, Green, 16.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    "${plural(app.protectedDirs.size, "dossier protégé", "dossiers protégés")} exclu${if (app.protectedDirs.size > 1) "s" else ""} du nettoyage",
                    color = Muted, fontSize = 13.sp,
                )
            }
            if (Group.entries.all { v.count(it, inst) == 0 } && app.photos?.let { it.similar.isEmpty() && it.bad.isEmpty() } != false && app.photoProgress == null) CardBox {
                Text("Rien à nettoyer, le téléphone est propre", color = Soft)
            }
        }

        if (app.hasFiles) {
            Section("Mode avancé")
            ShizukuCard(app)
        }
    }
}

@Composable
fun Breakdown(app: AppState, scan: ScanResult) {
    val sp = app.space
    val appsTotal = app.apps?.sumOf { it.total } ?: 0L
    val parts = buildList {
        Cat.entries.forEach { c -> val v = scan.byCat[c] ?: 0L; if (v > 0) add(Triple(c.label, v, Color(c.color))) }
        if (appsTotal > 0) add(Triple("Applis et leurs données", appsTotal, Green))
        val bin = app.trashItems.sumOf { it.size }
        if (bin > 0) add(Triple("Corbeille Koalaclean", bin, Color(0xFFFF6FAE)))
        if (sp != null) {
            val rest = sp.used - scan.total - appsTotal - bin
            if (rest > 0) add(Triple("Système et autres", rest, Line))
        }
    }.sortedByDescending { it.second }
    val sum = parts.sumOf { it.second }.coerceAtLeast(1)
    Column {
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
            parts.forEach { (_, v, c) -> val w = v.toFloat() / sum; if (w > 0.004f) Box(Modifier.weight(w).fillMaxSize().background(c)) }
        }
        Spacer(Modifier.height(12.dp))
        parts.forEach { (label, v, c) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(c))
                Spacer(Modifier.width(10.dp))
                Text(label, color = Soft, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text(fmtSize(v), fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
        if (!app.hasUsage) {
            Spacer(Modifier.height(6.dp))
            Text("La place des applis apparaîtra après avoir autorisé l'accès aux données d'utilisation (onglet Applis).", color = Muted, fontSize = 13.sp)
        }
    }
}

@Composable
fun GroupRow(g: Group, n: Int, gain: Long, onClick: () -> Unit) {
    CardBox(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(CardHi), contentAlignment = Alignment.Center) { Glyph(g.g, Yellow, 24.dp) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(g.title, fontWeight = FontWeight.Black, fontSize = 16.sp)
                Text(
                    if (g.dirs) plural(n, "dossier") else if (g == Group.Dupes) "${plural(n, "copie")} en trop" else plural(n, "fichier"),
                    color = Muted, fontSize = 13.sp,
                )
            }
            if (gain > 0) Text(fmtSize(gain), color = Yellow, fontWeight = FontWeight.Black, fontSize = 16.sp)
            Spacer(Modifier.width(6.dp))
            Glyph(G.Right, Muted, 18.dp)
        }
    }
}

@Composable
fun NeedScan(app: AppState, what: String) {
    Column(Modifier.fillMaxSize()) {
        Header(app, what)
        if (!app.hasFiles) PermCard("Accès aux fichiers", "Autorise l'accès à tous les fichiers pour explorer le stockage.", "Autoriser") { Sys.askFiles(app.ctx) }
        else Empty("Pas encore d'analyse", "Lance une analyse pour explorer les dossiers par taille.", Modifier.weight(1f)) {
            if (app.progress == null) Pill("Analyser le téléphone", primary = true, glyph = G.Search) { app.askScan = true }
            else Text("Analyse en cours… ${app.progress?.files ?: 0} fichiers", color = Soft)
        }
    }
}

/** Choix entre analyse rapide et complète. */
@Composable
fun ScanChoice(app: AppState) {
    KDialog("Quelle analyse ?", onDismiss = { app.askScan = false }, buttons = { Pill("Annuler") { app.askScan = false } }) {
        ScanOption(G.Sparkle, "Analyse rapide", "Quelques secondes. Les doublons de plus de 64 Mo sont comparés sur des extraits (début, milieu, fin).") {
            app.askScan = false; app.startScan(false)
        }
        Spacer(Modifier.height(10.dp))
        ScanOption(G.Shield, "Analyse complète", "Plus longue s'il y a beaucoup de vidéos. Tous les doublons sont vérifiés octet par octet.") {
            app.askScan = false; app.startScan(true)
        }
    }
}

@Composable
fun ScanOption(g: G, title: String, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardHi).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(g, Yellow, 26.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Black, fontSize = 16.sp)
            Text(text, color = Soft, fontSize = 13.sp)
        }
    }
}

@Composable
fun BinRow(app: AppState) {
    val items = app.trashItems
    CardBox(onClick = { app.screen = Screen.Bin }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(CardHi), contentAlignment = Alignment.Center) { Glyph(G.Trash, Orange, 24.dp) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Corbeille", fontWeight = FontWeight.Black, fontSize = 16.sp)
                Text("${plural(items.size, "élément")} · vidée après 7 jours", color = Muted, fontSize = 13.sp)
            }
            Text(fmtSize(items.sumOf { it.size }), color = Orange, fontWeight = FontWeight.Black, fontSize = 16.sp)
            Spacer(Modifier.width(6.dp))
            Glyph(G.Right, Muted, 18.dp)
        }
    }
}

@Composable
fun ProtectedDialog(app: AppState, onClose: () -> Unit) {
    KDialog("Dossiers protégés", onDismiss = onClose, buttons = { Pill("Fermer", primary = true, onClick = onClose) }) {
        if (app.protectedDirs.isEmpty()) Text(
            "Aucun pour l'instant. Dans l'onglet Dossiers, appuie sur ⋮ à côté d'un dossier puis « Protéger » : son contenu ne sera plus jamais proposé au nettoyage.",
            color = Soft, fontSize = 15.sp,
        )
        app.protectedDirs.sorted().forEach { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(G.Lock, Yellow, 20.dp)
                Spacer(Modifier.width(10.dp))
                Text(rel(app, p), color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                IconBtn(G.Close, Muted, 36) { app.setProtected(p, false) }
            }
        }
    }
}

@Composable
fun PhotoRows(app: AppState) {
    val pp = app.photoProgress
    val ph = app.photos
    when {
        pp != null -> CardBox {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(G.Photo, Yellow, 22.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Analyse des photos…", fontWeight = FontWeight.Black, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Text("${pp.first} / ${pp.second}", color = Soft, fontSize = 14.sp)
                }
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { if (pp.second > 0) pp.first.toFloat() / pp.second else 0f },
                    modifier = Modifier.fillMaxWidth(), color = Yellow, trackColor = Line,
                )
                Spacer(Modifier.height(6.dp))
                Text("Recherche des photos similaires et ratées. Tu peux déjà nettoyer le reste.", color = Muted, fontSize = 12.sp)
            }
        }
        ph != null -> {
            if (ph.similar.isNotEmpty()) PhotoRow(G.Photo, "Photos similaires", "${plural(ph.similarCount, "photo")} en trop dans ${plural(ph.similar.size, "série")}", ph.similarGain) { app.screen = Screen.Similar }
            if (ph.bad.isNotEmpty()) PhotoRow(G.Close, "Photos ratées", "${plural(ph.bad.size, "photo")} floues, noires ou unies", ph.bad.sumOf { it.first.item.size }) { app.screen = Screen.Bad }
        }
    }
}

@Composable
fun PhotoRow(g: G, title: String, sub: String, gain: Long, onClick: () -> Unit) {
    CardBox(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(CardHi), contentAlignment = Alignment.Center) { Glyph(g, Yellow, 24.dp) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Black, fontSize = 16.sp)
                Text(sub, color = Muted, fontSize = 13.sp)
            }
            if (gain > 0) Text(fmtSize(gain), color = Yellow, fontWeight = FontWeight.Black, fontSize = 16.sp)
            Spacer(Modifier.width(6.dp))
            Glyph(G.Right, Muted, 18.dp)
        }
    }
}

/** Évolution de l'espace utilisé : courbe sur 30 jours et variation sur 7 jours. */
@Composable
fun HistoryCard(app: AppState) {
    val h = app.history.takeLast(30)
    if (h.size < 2) return
    val d7 = History.delta(app.history, 7)
    CardBox {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Évolution", fontWeight = FontWeight.Black, fontSize = 16.sp, modifier = Modifier.weight(1f))
                if (d7 != null) {
                    val up = d7 > 0
                    Text(
                        (if (up) "+" else "−") + fmtSize(kotlin.math.abs(d7)) + " en 7 jours",
                        color = if (up && d7 > 2L * 1024 * 1024 * 1024) Orange else if (up) Soft else Green, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            val min = h.minOf { it.used }; val max = h.maxOf { it.used }
            val span = (max - min).coerceAtLeast(1L shl 28)
            Canvas(Modifier.fillMaxWidth().height(70.dp)) {
                val n = h.size
                val pts = h.mapIndexed { i, p ->
                    Offset(size.width * i / (n - 1).coerceAtLeast(1), size.height - size.height * ((p.used - min).toFloat() / span) * 0.85f - size.height * 0.05f)
                }
                val path = androidx.compose.ui.graphics.Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
                val fill = androidx.compose.ui.graphics.Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
                drawPath(fill, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Yellow.copy(alpha = 0.35f), Yellow.copy(alpha = 0f))))
                drawPath(path, Yellow, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                drawCircle(Yellow, 5.dp.toPx(), pts.last())
            }
            Spacer(Modifier.height(6.dp))
            Row {
                Text(fmtDate(h.first().day * DAY), color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text("Espace utilisé", color = Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun VideoRow(app: AppState, v: ScanResult) {
    val files = remember(v) { VideoMath.candidates(v) }
    if (files.isEmpty()) return
    val infos = app.videos
    val worth = infos?.filter { VideoMath.worth(it, false) }
    if (worth != null && worth.isEmpty()) return
    PhotoRow(
        G.Video, "Vidéos à compresser",
        if (worth == null) "${plural(files.size, "vidéo")} de plus de 50 Mo à examiner" else "${plural(worth.size, "vidéo")} · même qualité, moins de place",
        worth?.sumOf { VideoMath.gain(it, false) } ?: 0L,
    ) { app.screen = Screen.Videos }
}
