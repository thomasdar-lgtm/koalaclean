package com.koala.clean

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

fun mah(v: Double): String = when {
    v >= 100 -> String.format(Locale.FRENCH, "%,.0f mAh", v)
    v >= 1 -> String.format(Locale.FRENCH, "%.1f mAh", v)
    else -> String.format(Locale.FRENCH, "%.2f mAh", v)
}

fun dur(ms: Long): String {
    val m = ms / 60000
    return when {
        ms < 60_000 -> "${ms / 1000} s"
        m < 60 -> "$m min"
        else -> "${m / 60} h ${"%02d".format(m % 60)}"
    }
}

private val PART_COLORS = mapOf(
    "screen" to 0xFFFFD23F, "cpu" to 0xFF6FD3FF, "mobile_radio" to 0xFFFF8A3D, "wifi" to 0xFF4FE3C1, "gnss" to 0xFFE63946,
    "bluetooth" to 0xFFB9A6FF, "camera" to 0xFFFF6FAE, "wakelock" to 0xFFFFA94D, "audio" to 0xFF8BD450, "video" to 0xFF9AA6FF,
)

fun partColor(k: String) = Color(PART_COLORS[k] ?: 0xFF8C9AB8)

@Composable
fun Bar(ratio: Float, color: Color, h: Int = 6) {
    Box(Modifier.fillMaxWidth().height(h.dp).clip(RoundedCornerShape(3.dp)).background(Line)) {
        Box(Modifier.fillMaxWidth(ratio.coerceIn(0f, 1f)).fillMaxHeight().background(color))
    }
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier, color: Color = Color.White) {
    Column(modifier) {
        Text(value, color = color, fontWeight = FontWeight.Black, fontSize = 17.sp, maxLines = 1)
        Text(label, color = Muted, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
fun BatteryScreen(app: AppState) {
    var live by remember { mutableStateOf(Sys.liveBattery(app.ctx)) }
    val samples = remember { mutableStateListOf<Int>() }
    var all by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    LaunchedEffect(app.shz) { if (app.battery == null || app.screenTime == null) app.loadBattery() }
    LaunchedEffect(Unit) {
        while (true) {
            if (!app.frozen) Sys.liveBattery(app.ctx)?.let { live = it; samples.add(it.currentMa); if (samples.size > 90) samples.removeAt(0) }
            delay(2000)
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Batterie", fontWeight = FontWeight.Black, fontSize = 24.sp)
            Spacer(Modifier.weight(1f))
            if (app.batteryLoading) CircularProgressIndicator(Modifier.size(20.dp), color = Yellow, strokeWidth = 2.dp)
            IconBtn(G.Update, Soft) { app.loadBattery() }
            IconBtn(G.More) { menu = true }
        }

        // En direct
        val lv = if (app.frozen) app.demoLive ?: live else live
        if (lv != null) CardBox {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                        SpaceRing(lv.level / 100f, Modifier.fillMaxSize(), if (lv.level <= 15) Red else if (lv.charging) Green else Yellow)
                        Text("${lv.level} %", fontWeight = FontWeight.Black, fontSize = 22.sp)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (lv.charging) Glyph(G.Bolt, Green, 18.dp)
                            Text(
                                if (lv.charging) "En charge${lv.plug?.let { " ($it)" } ?: ""}" else "Sur batterie",
                                color = if (lv.charging) Green else Soft, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("${kotlin.math.abs(lv.currentMa)} mA", fontWeight = FontWeight.Black, fontSize = 26.sp)
                        Text(String.format(Locale.FRENCH, "%.1f W · %s", lv.watts, if (lv.charging) "entrant" else "consommés en ce moment"), color = Muted, fontSize = 13.sp)
                    }
                }
                if (samples.size > 2) {
                    Spacer(Modifier.height(10.dp))
                    Spark(samples.map { kotlin.math.abs(it).toFloat() }, if (lv.charging) Green else Yellow)
                }
                Spacer(Modifier.height(12.dp))
                Row {
                    Stat("Température", String.format(Locale.FRENCH, "%.1f °C", lv.tempC), Modifier.weight(1f), if (lv.tempC >= 40) Red else if (lv.tempC >= 36) Orange else Color.White)
                    Stat("Tension", String.format(Locale.FRENCH, "%.2f V", lv.voltageMv / 1000.0), Modifier.weight(1f))
                    Stat("Reste", lv.chargeMah?.let { "$it mAh" } ?: "—", Modifier.weight(1f))
                }
            }
        }

        // Santé
        val h = app.batteryHealth
        val cycles = h?.second ?: lv?.cycles
        val cap = app.battery?.capacity ?: 0.0
        CardBox {
            Row {
                Stat("Santé", h?.first?.let { "$it %" } ?: lv?.healthLabel ?: "—", Modifier.weight(1f), Green)
                Stat("Cycles de charge", cycles?.toString() ?: "—", Modifier.weight(1f))
                Stat("Capacité d'origine", if (cap > 0) "${cap.toInt()} mAh" else "—", Modifier.weight(1f))
            }
        }

        val r = app.battery
        if (app.shz == Shz.Ready && r != null && r.ok) {
            val d = remember(r, h, app.idleWhite, app.apps) {
                Insights.analyse(r, app::facts, h?.first, h?.second ?: lv?.cycles, lv?.tempC, lv?.chargeMah, app.idleWhite)
            }
            DiagnosisCard(app, d)
        }
        if (app.shz != Shz.Ready) {
            Section("Consommation par appli")
            ShizukuCard(app)
            ScreenTimeCard(app)
        } else if (r == null) {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Yellow) }
        } else if (!r.ok) {
            CardBox {
                Column {
                    Text("Relevé illisible", fontWeight = FontWeight.Black, fontSize = 16.sp)
                    Text("Android n'a pas donné le détail attendu. Partage le rapport brut à Claude pour adapter la lecture.", color = Soft, fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    Pill("Partager le rapport brut", primary = true, glyph = G.Share) { app.shareBatteryRaw() }
                }
            }
        } else {
            // Résumé depuis la dernière charge
            Section("Depuis la dernière charge complète")
            CardBox {
                Column {
                    Row {
                        Stat("Sur batterie", dur(r.onBatteryMs), Modifier.weight(1f))
                        Stat("Consommé", mah(if (r.computedDrain > 0) r.computedDrain else r.totalApps), Modifier.weight(1f), Yellow)
                        Stat("Moyenne", if (r.onBatteryMs > 0) "${(r.computedDrain.takeIf { it > 0 } ?: r.totalApps).div(r.onBatteryMs / 3_600_000.0).toInt()} mA" else "—", Modifier.weight(1f))
                    }
                    if (r.screenOnDrain + r.screenOffDrain > 0) {
                        Spacer(Modifier.height(10.dp))
                        Row {
                            Stat("Écran allumé", mah(r.screenOnDrain), Modifier.weight(1f))
                            Stat("Écran éteint", mah(r.screenOffDrain), Modifier.weight(1f), if (r.screenOffDrain > r.screenOnDrain * 0.6) Orange else Color.White)
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            if (r.global.isNotEmpty()) {
                Section("Par source")
                CardBox {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val g = r.global.entries.filter { it.value > 0.05 }.sortedByDescending { it.value }
                        val max = g.maxOfOrNull { it.value } ?: 1.0
                        g.forEach { (k, v) ->
                            Column {
                                Row {
                                    Text(BatteryParse.partName(k), color = Soft, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    Text(mah(v), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                                Spacer(Modifier.height(3.dp))
                                Bar((v / max).toFloat(), partColor(k))
                            }
                        }
                    }
                }
            }

            Section("Applis et services")
            val total = r.totalApps.coerceAtLeast(0.001)
            val shown = if (all) r.items else r.items.take(15)
            CardBox {
                Column {
                    shown.forEach { it -> PowerRow(app, it, total) }
                    if (r.items.size > 15) Text(
                        if (all) "Réduire" else "Tout voir (${r.items.size})",
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { all = !all }.padding(10.dp),
                        color = Yellow, fontWeight = FontWeight.Bold,
                    )
                }
            }

            val wl = r.wakelocks.filter { it.ms >= 60_000 }.take(10)
            if (wl.isNotEmpty()) {
                Section("Empêchent la mise en veille")
                CardBox {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Temps pendant lequel chaque appli a gardé le téléphone éveillé (écran éteint compris).", color = Muted, fontSize = 12.sp)
                        wl.forEach { w ->
                            val (name, _) = app.uidName(w.uid)
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { app.screen = Screen.Power(w.uid) }, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(name, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(w.name, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(dur(w.ms), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (w.ms > 3_600_000) Orange else Color.White)
                                    Text("${w.count} fois", color = Muted, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }

            val wk = r.activity.entries.filter { it.value.wakeups >= 20 }.sortedByDescending { it.value.wakeups }.take(8)
            if (wk.isNotEmpty()) {
                Section("Réveillent le téléphone")
                CardBox {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        wk.forEach { (uid, a) ->
                            val (name, _) = app.uidName(uid)
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { app.screen = Screen.Power(uid) }, verticalAlignment = Alignment.CenterVertically) {
                                Text(name, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${a.wakeups} réveils", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (a.wakeups > 200) Orange else Color.White)
                            }
                        }
                    }
                }
            }
            ScreenTimeCard(app)
        }
    }
    if (menu) ActionSheet(
        "Batterie",
        listOfNotNull(
            SheetItem(G.Update, "Actualiser") { app.loadBattery() },
            if (app.shz == Shz.Ready) SheetItem(G.Restore, "Remettre les compteurs à zéro") { confirmReset = true } else null,
            if (app.batteryRaw != null) SheetItem(G.Share, "Partager le rapport brut") { app.shareBatteryRaw() } else null,
            SheetItem(G.Gear, "Réglages batterie de Samsung") {
                runCatching { app.ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            },
        ),
    ) { menu = false }
    if (confirmReset) KDialog(
        "Remettre à zéro ?",
        onDismiss = { confirmReset = false },
        buttons = {
            Pill("Annuler") { confirmReset = false }
            Pill("Remettre à zéro", primary = true) { confirmReset = false; app.resetBattery() }
        },
    ) {
        Text(
            "Les compteurs de consommation repartent de maintenant : pratique pour mesurer une nuit ou une journée précise. Le détail de la batterie dans les réglages Samsung sera aussi remis à zéro.",
            color = Soft, fontSize = 15.sp,
        )
    }
}

@Composable
fun Spark(values: List<Float>, color: Color) {
    val max = (values.maxOrNull() ?: 1f).coerceAtLeast(1f)
    Canvas(Modifier.fillMaxWidth().height(46.dp)) {
        val n = values.size
        val pts = values.mapIndexed { i, v -> Offset(size.width * i / (n - 1).coerceAtLeast(1), size.height - size.height * (v / max) * 0.9f) }
        val path = androidx.compose.ui.graphics.Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
        drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
fun PowerRow(app: AppState, p: PowerItem, total: Double) {
    val (name, pkg) = app.uidName(p.uid)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { app.screen = Screen.Power(p.uid) }.padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pkg != null) AppIcon(pkg, 40)
        else Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(CardHi), contentAlignment = Alignment.Center) { Glyph(G.Gear, Muted, 20.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(String.format(Locale.FRENCH, "%.1f %%", p.total * 100 / total), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Spacer(Modifier.height(3.dp))
            Bar((p.total / total).toFloat() * 2.5f, if (p.bg + p.fgs + p.cached > p.fg) Orange else Yellow, 5)
            Spacer(Modifier.height(2.dp))
            Text(
                mah(p.total) + if (p.fg + p.bg + p.fgs + p.cached > 0) " · arrière-plan ${((p.bg + p.fgs + p.cached) * 100 / p.total).toInt()} %" else "",
                color = Muted, fontSize = 11.sp,
            )
        }
    }
}

/** Temps d'écran du jour (disponible sans le mode avancé). */
@Composable
fun ScreenTimeCard(app: AppState) {
    val st = app.screenTime ?: return
    if (st.isEmpty()) return
    Section("Temps d'écran aujourd'hui")
    CardBox {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val max = st.first().second.toFloat()
            st.take(10).forEach { (pkg, ms) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(pkg, 32)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row {
                            Text(app.apps?.firstOrNull { it.pkg == pkg }?.label ?: pkg, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(dur(ms), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        Spacer(Modifier.height(3.dp))
                        Bar(ms / max, Ice, 4)
                    }
                }
            }
        }
    }
}

// ───────────── Détail d'une appli ─────────────

@Composable
fun PowerScreen(app: AppState, uid: Int) {
    val r = app.battery
    val p = r?.items?.firstOrNull { it.uid == uid }
    val (name, pkg) = app.uidName(uid)
    var restricted by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(pkg) {
        if (pkg != null && app.shz == Shz.Ready && !app.frozen) restricted = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Shell.bgRestricted(pkg) } }.getOrNull()
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(app, name, pkg ?: "Service système")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            val total = r?.totalApps?.coerceAtLeast(0.001) ?: 1.0
            if (p != null) {
                CardBox {
                    Column {
                        Row {
                            Stat("Consommé", mah(p.total), Modifier.weight(1f), Yellow)
                            Stat("Part du total", String.format(Locale.FRENCH, "%.1f %%", p.total * 100 / total), Modifier.weight(1f))
                        }
                        if (p.fg + p.bg + p.fgs + p.cached > 0) {
                            Spacer(Modifier.height(12.dp))
                            Row {
                                Stat("Premier plan", mah(p.fg), Modifier.weight(1f))
                                Stat("Arrière-plan", mah(p.bg + p.cached), Modifier.weight(1f), if (p.bg + p.cached > p.fg) Orange else Color.White)
                                Stat("Service actif", mah(p.fgs), Modifier.weight(1f))
                            }
                        }
                    }
                }
                val parts = p.parts.entries.filter { it.value > 0.01 }.sortedByDescending { it.value }
                if (parts.isNotEmpty()) {
                    Section("Par source")
                    CardBox {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val max = parts.first().value
                            parts.forEach { (k, v) ->
                                Column {
                                    Row {
                                        Text(BatteryParse.partName(k), color = Soft, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                        Text(mah(v), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Bar((v / max).toFloat(), partColor(k))
                                }
                            }
                        }
                    }
                }
            } else CardBox { Text("Consommation négligeable depuis la dernière charge.", color = Soft) }

            val a = r?.activity?.get(uid)
            val wl = r?.wakelocks?.filter { it.uid == uid }.orEmpty()
            if (a != null || wl.isNotEmpty()) {
                Section("Activité")
                CardBox {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (a != null) Row {
                            Stat("Réveils", a.wakeups.toString(), Modifier.weight(1f), if (a.wakeups > 200) Orange else Color.White)
                            Stat("Données mobiles", fmtSize(a.mobileBytes), Modifier.weight(1f))
                            Stat("Wi-Fi", fmtSize(a.wifiBytes), Modifier.weight(1f))
                        }
                        if (wl.isNotEmpty()) {
                            Text("Maintien en éveil : ${dur(wl.sumOf { it.ms })}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            wl.take(8).forEach { w ->
                                Row {
                                    Text(w.name, color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${dur(w.ms)} · ${w.count}×", color = Soft, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            if (pkg != null) {
                Section("Actions")
                CardBox {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (app.shz == Shz.Ready) {
                            AdvRow(
                                G.Lock,
                                if (restricted == true) "Autoriser l'arrière-plan" else "Restreindre en arrière-plan",
                                if (restricted == true) "Actuellement restreinte : elle ne tourne que quand tu l'ouvres" else "Elle ne pourra plus tourner ni se réveiller quand tu ne l'utilises pas",
                            ) {
                                val on = restricted != true
                                app.bgAction(pkg, { Shell.restrictBg(pkg, on) }, if (on) "$name restreinte en arrière-plan" else "$name autorisée en arrière-plan") { restricted = on }
                            }
                            if (pkg in app.idleWhite) AdvRow(G.Battery, "Réactiver l'optimisation de la batterie", "Cette appli est exemptée : elle peut consommer sans limite en veille") {
                                app.bgAction(pkg, { Shell.unwhitelist(pkg) }, "Optimisation réactivée pour $name") { app.idleWhite = app.idleWhite - pkg }
                            }
                            AdvRow(G.Close, "Forcer l'arrêt", "Arrête l'appli tout de suite (elle peut redémarrer seule)") {
                                app.bgAction(pkg, { Shell.forceStop(pkg) }, "$name arrêtée")
                            }
                        }
                        AdvRow(G.Gear, "Réglages de l'appli", "Batterie, autorisations, notifications") { Sys.openAppSettings(app.ctx, pkg) }
                    }
                }
            }
        }
    }
}

// ───────────── Diagnostic ─────────────

fun levelColor(l: Level) = when (l) { Level.Ok -> Green; Level.Watch -> Orange; Level.Bad -> Red }

@Composable
fun DiagnosisCard(app: AppState, d: Diagnosis) {
    var showOk by remember { mutableStateOf(false) }
    Section("Diagnostic")
    CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val c = when { d.score >= 85 -> Green; d.score >= 65 -> Yellow; d.score >= 45 -> Orange; else -> Red }
            Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                SpaceRing(d.score / 100f, Modifier.fillMaxSize(), c)
                Text("${d.score}", fontWeight = FontWeight.Black, fontSize = 24.sp)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(d.verdict, color = c, fontWeight = FontWeight.Black, fontSize = 20.sp)
                val bad = d.insights.count { it.level == Level.Bad }
                val watch = d.insights.count { it.level == Level.Watch }
                Text(
                    when {
                        bad + watch == 0 -> "Rien d'anormal : ta batterie est bien gérée."
                        else -> listOfNotNull(
                            if (bad > 0) plural(bad, "point anormal", "points anormaux") else null,
                            if (watch > 0) "$watch à surveiller" else null,
                        ).joinToString(" · ")
                    },
                    color = Soft, fontSize = 14.sp,
                )
                d.autonomyH?.let { a ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Autonomie à ce rythme : ${a.toInt()} h" + (d.remainingH?.let { " · reste ≈ ${it.toInt()} h ${"%02d".format(((it - it.toInt()) * 60).toInt())}" } ?: ""),
                        color = Muted, fontSize = 12.sp,
                    )
                }
            }
        }
    }
    val problems = d.insights.filter { it.level != Level.Ok }
    val ok = d.insights.filter { it.level == Level.Ok }
    problems.forEach { InsightCard(app, it) }
    if (ok.isNotEmpty()) {
        Text(
            if (showOk) "Masquer ce qui est normal" else "Ce qui est normal (${ok.size})",
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { showOk = !showOk }.padding(10.dp),
            color = Green, fontWeight = FontWeight.Bold,
        )
        if (showOk) ok.forEach { InsightCard(app, it) }
    }
    HabitsCard()
}

@Composable
fun InsightCard(app: AppState, i: Insight) {
    CardBox {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    i.level.label, Modifier.clip(RoundedCornerShape(8.dp)).background(levelColor(i.level).copy(alpha = 0.18f)).padding(horizontal = 8.dp, vertical = 3.dp),
                    color = levelColor(i.level), fontWeight = FontWeight.Black, fontSize = 12.sp,
                )
                Spacer(Modifier.weight(1f))
                if (i.uid != null) Text(
                    "Détail", Modifier.clip(RoundedCornerShape(8.dp)).clickable { app.screen = Screen.Power(i.uid) }.padding(6.dp),
                    color = Yellow, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(i.title, fontWeight = FontWeight.Black, fontSize = 16.sp)
            Spacer(Modifier.height(4.dp))
            Text(i.text, color = Soft, fontSize = 14.sp)
            i.tip?.let {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardHi).padding(10.dp)) {
                    Glyph(G.Sparkle, Yellow, 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(it, color = Color.White, fontSize = 13.sp)
                }
            }
            val pkg = i.pkg
            val act = i.act
            if (act != null && (pkg != null || act == Act.Settings) && (app.shz == Shz.Ready || act == Act.Uninstall || act == Act.Settings)) {
                Spacer(Modifier.height(10.dp))
                Pill(act.label, primary = true, glyph = when (act) { Act.Restrict -> G.Lock; Act.Optimize -> G.Battery; Act.Uninstall -> G.Trash; else -> G.Gear }) {
                    when (act) {
                        Act.Restrict -> app.bgAction(pkg!!, { Shell.restrictBg(pkg, true) }, "Restreinte en arrière-plan")
                        Act.Optimize -> app.bgAction(pkg!!, { Shell.unwhitelist(pkg) }, "Optimisation réactivée") { app.idleWhite = app.idleWhite - pkg }
                        Act.Uninstall -> Sys.uninstall(app.ctx, pkg!!)
                        Act.OpenApp -> app.screen = Screen.Power(i.uid ?: 0)
                        Act.Settings -> runCatching {
                            app.ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                }
            }
        }
    }
}

/** Bonnes pratiques générales. */
@Composable
fun HabitsCard() {
    var open by remember { mutableStateOf(false) }
    CardBox(onClick = { open = !open }) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Glyph(G.Shield, Green, 20.dp)
                Spacer(Modifier.width(10.dp))
                Text("Bonnes habitudes pour durer", fontWeight = FontWeight.Black, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Glyph(if (open) G.Minus else G.Plus, Muted, 18.dp)
            }
            if (open) {
                Spacer(Modifier.height(8.dp))
                listOf(
                    "Recharge plutôt entre 20 et 80 % : « Protéger la batterie » le fait pour toi.",
                    "La chaleur use la batterie : évite de jouer ou de filmer en chargeant, et le plein soleil.",
                    "Le chargeur rapide est sans danger, mais la charge lente (la nuit) chauffe moins.",
                    "Garde « Batterie adaptative » activée : Android apprend tes habitudes et endort les applis peu utilisées.",
                    "Le mode sombre et la luminosité adaptative font gagner beaucoup sur un écran AMOLED comme celui du S25.",
                    "Mets à jour tes applis : une version buguée peut empêcher la veille.",
                ).forEach { t ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text("•", color = Yellow, fontWeight = FontWeight.Black)
                        Spacer(Modifier.width(8.dp))
                        Text(t, color = Soft, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}
