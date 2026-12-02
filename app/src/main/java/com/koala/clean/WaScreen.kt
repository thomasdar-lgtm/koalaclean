package com.koala.clean

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun WaScreen(app: AppState) {
    val v = app.view ?: return
    val cats = remember(v) { Whats.categorize(v.files) }
    val total = cats.values.sumOf { l -> l.sumOf { it.size } }
    Column(Modifier.fillMaxSize()) {
        TopBar(app, "WhatsApp en détail", "${plural(cats.values.sumOf { it.size }, "fichier")} · ${fmtSize(total)}")
        if (cats.isEmpty()) Empty("Aucun média WhatsApp", "Rien à trier ici.", Modifier.weight(1f))
        else LazyColumn(Modifier.weight(1f)) {
            item {
                Text(
                    "Les médias reçus et envoyés restent sur le téléphone même après avoir supprimé les discussions. Ce que tu supprimes ici passe par la corbeille Koalaclean.",
                    Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), color = Muted, fontSize = 13.sp,
                )
            }
            items(WaCat.entries.filter { (cats[it]?.size ?: 0) > 0 }.sortedByDescending { c -> cats[c]!!.sumOf { it.size } }, key = { it.name }) { c ->
                val l = cats[c]!!
                PhotoRow(c.g, c.label, plural(l.size, "fichier"), l.sumOf { it.size }) { app.screen = Screen.WaList(c) }
            }
        }
    }
}

@Composable
fun WaListScreen(app: AppState, c: WaCat) {
    val v = app.view ?: return
    val all = remember(v, c) { Whats.categorize(v.files)[c].orEmpty() }
    var age by remember { mutableStateOf(0) }
    var sel by remember { mutableStateOf(setOf<String>()) }
    val list = Whats.olderThan(all, age)
    val alive = list.mapTo(HashSet()) { it.path }
    val current = sel.filter { it in alive }.toSet()
    val bytes = list.filter { it.path in current }.sumOf { it.size }
    val everything = alive.isNotEmpty() && current.size == alive.size

    Column(Modifier.fillMaxSize()) {
        TopBar(app, c.label, "${plural(list.size, "fichier")} · ${fmtSize(list.sumOf { it.size })}") {
            if (list.isNotEmpty()) Text(
                if (everything) "Aucun" else "Tout", Modifier.clip(RoundedCornerShape(12.dp)).clickable { sel = if (everything) emptySet() else alive }.padding(10.dp),
                color = Yellow, fontWeight = FontWeight.Bold,
            )
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Tout", 30 to "+ 1 mois", 90 to "+ 3 mois", 180 to "+ 6 mois", 365 to "+ 1 an").forEach { (d, l) ->
                Chip(l, age == d) { age = d }
            }
        }
        if (list.isEmpty()) Empty("Rien ici", "Aucun fichier pour ce filtre.", Modifier.weight(1f))
        else if (c.grid) LazyColumn(Modifier.weight(1f)) {
            items(list.chunked(3), key = { it[0].path }) { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { f ->
                        PhotoTile(app, f, f.path in current, ago(f.modified), Modifier.weight(1f)) {
                            sel = if (f.path in current) current - f.path else current + f.path
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        } else LazyColumn(Modifier.weight(1f)) {
            items(list, key = { it.path }) { f ->
                FileRow(app, f, f.path in current) { sel = if (f.path in current) current - f.path else current + f.path }
            }
        }
        DeleteBar(app, current, bytes, "fichier") { sel = emptySet() }
    }
}
