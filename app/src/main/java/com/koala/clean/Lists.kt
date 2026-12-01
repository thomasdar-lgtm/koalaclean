package com.koala.clean

import android.media.ThumbnailUtils
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object Thumbs {
    private val cache = LruCache<String, ImageBitmap>(300)
    fun get(path: String): ImageBitmap? = cache.get(path)

    fun load(path: String): ImageBitmap? {
        cache.get(path)?.let { return it }
        val f = File(path)
        val sz = android.util.Size(160, 160)
        val b = runCatching {
            when (catOf(f.name)) {
                Cat.Images -> ThumbnailUtils.createImageThumbnail(f, sz, null)
                Cat.Videos -> ThumbnailUtils.createVideoThumbnail(f, sz, null)
                else -> null
            }
        }.getOrNull() ?: return null
        return b.asImageBitmap().also { cache.put(path, it) }
    }
}

@Composable
fun Thumb(item: FileItem, size: Int = 48, onClick: (() -> Unit)? = null) {
    val cat = item.cat
    val img by produceState(Thumbs.get(item.path), item.path) {
        if (value == null && (cat == Cat.Images || cat == Cat.Videos)) value = withContext(Dispatchers.IO) { Thumbs.load(item.path) }
    }
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)).background(CardHi)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val i = img
        if (i != null) Image(i, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Glyph(cat.g, Color(cat.color), (size * 0.5f).dp)
        if (i != null && cat == Cat.Videos) Box(Modifier.size(18.dp).clip(CircleShape).background(Navy.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
            Glyph(G.Right, Color.White, 12.dp)
        }
    }
}

@Composable
fun Check(on: Boolean) {
    Box(
        Modifier.size(26.dp).clip(CircleShape).background(if (on) Yellow else Color.Transparent)
            .border(2.dp, if (on) Yellow else Line, CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (on) Glyph(G.Check, Navy, 16.dp) }
}

/** Chemin lisible, sans le début « /storage/emulated/0 ». */
fun rel(app: AppState, path: String): String {
    val root = app.scan?.root ?: Sys.root().absolutePath
    return path.removePrefix(root).ifEmpty { "/" }
}

fun open(app: AppState, path: String) {
    runCatching { Sys.openFile(app.ctx, path) }.onFailure { app.msg("Aucune appli pour ouvrir ce fichier") }
}

@Composable
fun TopBar(app: AppState, title: String, sub: String? = null, right: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBtn(G.Back, Color.White) { app.back() }
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Black, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        right()
    }
}

/** Case « supprimer définitivement » des fenêtres de confirmation. */
@Composable
fun PermanentToggle(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onChange(!on) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Check(on)
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Supprimer définitivement", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text("Sans passer par la corbeille : la place est libérée tout de suite", color = Muted, fontSize = 12.sp)
        }
    }
}

fun deleteText(permanent: Boolean, bytes: Long): String =
    if (permanent) (if (bytes > 0) "${fmtSize(bytes)} seront libérés tout de suite. " else "") + "Ce sera irréversible."
    else "Direction la corbeille : tu pourras tout restaurer pendant 7 jours. La place sera libérée quand la corbeille sera vidée."

/** Barre du bas « Supprimer » + confirmation. */
@Composable
fun DeleteBar(app: AppState, paths: Set<String>, bytes: Long, what: String, onDone: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    var permanent by remember { mutableStateOf(false) }
    if (paths.isEmpty()) return
    Box(Modifier.fillMaxWidth().background(Navy2).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Pill(
            "Supprimer ${paths.size}${if (bytes > 0) " · ${fmtSize(bytes)}" else ""}",
            Modifier.fillMaxWidth(), primary = true, danger = true, glyph = G.Trash,
        ) { confirm = true }
    }
    if (confirm) KDialog(
        "Supprimer ${plural(paths.size, what)} ?",
        onDismiss = { confirm = false },
        buttons = {
            Pill("Annuler") { confirm = false }
            Pill("Supprimer", primary = true, danger = true) { confirm = false; app.delete(paths, permanent, onDone) }
        },
    ) {
        Text(deleteText(permanent, bytes), color = Soft, fontSize = 15.sp)
        Spacer(Modifier.height(12.dp))
        PermanentToggle(permanent) { permanent = it }
    }
}

@Composable
fun GroupScreen(app: AppState, g: Group) {
    val scan = app.view ?: return
    val inst = app.installed
    val items = remember(scan, g) { scan.items(g) }
    val dirs = remember(scan, g, inst) { scan.dirs(g, inst) }
    val sets = remember(scan, g) { if (g == Group.Dupes) scan.dupes else emptyList() }
    var sel by remember(g) {
        mutableStateOf(
            when (g) {
                Group.Dupes -> scan.dupes.flatMap { d -> d.drop(1).map { it.path } }.toSet()
                Group.Empty -> dirs.toSet()
                Group.Junk, Group.Trashes -> items.map { it.path }.toSet()
                else -> emptySet()
            }
        )
    }
    // Après une suppression, on retire de la sélection ce qui n'existe plus
    val alive = remember(scan, g, dirs) { if (g.dirs) dirs.toSet() else items.mapTo(HashSet()) { it.path } }
    val current = sel.filter { it in alive }.toSet()
    val bytes = if (g.dirs) current.sumOf { scan.dirSize[it] ?: 0L } else items.filter { it.path in current }.sumOf { it.size }

    fun toggle(p: String) {
        if (p in current) { sel = current - p; return }
        if (app.isProtected(p)) { app.msg("Ce fichier est dans un dossier protégé"); return }
        if (g == Group.Dupes) {
            val set = sets.firstOrNull { d -> d.any { it.path == p } }
            if (set != null && set.all { it.path == p || it.path in current }) { app.msg("Garde au moins un exemplaire"); return }
        }
        sel = current + p
    }

    val all = alive.isNotEmpty() && current.size == alive.size
    val total = if (g.dirs) dirs.sumOf { scan.dirSize[it] ?: 0L } else items.sumOf { it.size }
    Column(Modifier.fillMaxSize()) {
        TopBar(app, g.title, "${plural(alive.size, if (g.dirs) "dossier" else "fichier")}${if (total > 0) " · ${fmtSize(total)}" else ""}") {
            if (g != Group.Dupes && alive.isNotEmpty()) Text(
                if (all) "Aucun" else "Tout",
                Modifier.clip(RoundedCornerShape(12.dp)).clickable { sel = if (all) emptySet() else alive }.padding(10.dp),
                color = Yellow, fontWeight = FontWeight.Bold,
            )
        }
        if (alive.isEmpty()) Empty("C'est propre", "Plus rien dans cette catégorie.", Modifier.weight(1f))
        else LazyColumn(Modifier.weight(1f)) {
            item { Text(g.sub, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), color = Muted, fontSize = 13.sp) }
            when {
                g.dirs -> items(dirs, key = { it }) { p ->
                    Row(Modifier.fillMaxWidth().clickable { toggle(p) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Check(p in current); Spacer(Modifier.width(12.dp))
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(CardHi).clickable { app.screen = Screen.Folder(p) }, contentAlignment = Alignment.Center) {
                            Glyph(if (g == Group.Empty) G.Box else G.Folder, if (g == Group.Empty) Muted else Yellow, 24.dp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.substringAfterLast('/'), fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(rel(app, p.substringBeforeLast('/')), color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        val sz = scan.dirSize[p] ?: 0L
                        if (sz > 0) { Spacer(Modifier.width(8.dp)); Text(fmtSize(sz), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Soft) }
                    }
                }
                g == Group.Dupes -> sets.forEachIndexed { i, set ->
                    item(key = "h$i") {
                        Text(
                            "${set.size} exemplaires · ${fmtSize(set[0].size)} chacun" + if (!scan.full && set[0].size > Scanner.QUICK_LIMIT) " · vérif. rapide" else "",
                            Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp), color = Yellow, fontSize = 13.sp, fontWeight = FontWeight.Black,
                        )
                    }
                    items(set, key = { it.path }) { f -> FileRow(app, f, f.path in current, keep = f.path !in current) { toggle(f.path) } }
                }
                else -> items(items, key = { it.path }) { f -> FileRow(app, f, f.path in current) { toggle(f.path) } }
            }
        }
        DeleteBar(app, current, bytes, if (g.dirs) "dossier" else "fichier") { sel = emptySet() }
    }
}

@Composable
fun FileRow(app: AppState, f: FileItem, selected: Boolean, keep: Boolean = false, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Check(selected)
        Spacer(Modifier.width(12.dp))
        Thumb(f) { open(app, f.path) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(f.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                (if (app.isProtected(f.path)) "Protégé · " else if (keep) "Gardé · " else "") + "${rel(app, f.parent)} · ${ago(f.modified)}",
                color = if (keep) Green else Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(fmtSize(f.size), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Soft)
    }
}

// ───────────── Explorateur de dossiers par taille ─────────────

@Composable
fun FoldersHome(app: AppState) {
    val scan = app.scan
    if (scan == null) NeedScan(app, "Dossiers") else FolderView(app, scan.root, true)
}

@Composable
fun FolderScreen(app: AppState, path: String) {
    if (app.scan == null) return
    FolderView(app, path, false)
}

private sealed interface Entry {
    val path: String
    val size: Long
    data class Dir(override val path: String, override val size: Long) : Entry
    data class Doc(val f: FileItem) : Entry {
        override val path: String get() = f.path
        override val size: Long get() = f.size
    }
}

@Composable
fun FolderView(app: AppState, path: String, isRoot: Boolean) {
    val scan = app.scan ?: return
    val total = scan.dirSize[path] ?: 0L
    val entries = remember(scan, path) {
        val dirs = (scan.children[path] ?: emptyList()).map { Entry.Dir(it, scan.dirSize[it] ?: 0L) }
        val files = (scan.byParent[path] ?: emptyList()).map { Entry.Doc(it) }
        (dirs + files).sortedByDescending { it.size }
    }
    var menu by remember { mutableStateOf<Entry?>(null) }
    var confirm by remember { mutableStateOf<Entry?>(null) }
    var permanent by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        if (isRoot) Header(app, "Dossiers")
        else TopBar(app, path.substringAfterLast('/'), rel(app, path))
        Text("${fmtSize(total)} · ${plural(entries.size, "élément")}", Modifier.padding(start = 20.dp, bottom = 8.dp), color = Muted, fontSize = 13.sp)
        if (entries.isEmpty()) Empty("Dossier vide", "Il n'y a rien ici.", Modifier.weight(1f))
        else LazyColumn(Modifier.weight(1f)) {
            items(entries, key = { it.path }) { e ->
                val ratio = if (total > 0) e.size.toFloat() / total else 0f
                Row(
                    Modifier.fillMaxWidth().clickable {
                        when (e) {
                            is Entry.Dir -> app.screen = Screen.Folder(e.path)
                            is Entry.Doc -> open(app, e.path)
                        }
                    }.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (e) {
                        is Entry.Dir -> Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(CardHi), contentAlignment = Alignment.Center) {
                            if (app.isProtected(e.path)) Glyph(G.Lock, Green, 24.dp) else Glyph(G.Folder, Yellow, 26.dp)
                        }
                        is Entry.Doc -> Thumb(e.f)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(e.path.substringAfterLast('/'), fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Text(fmtSize(e.size), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Soft)
                        }
                        Spacer(Modifier.height(5.dp))
                        Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Line)) {
                            Box(Modifier.fillMaxWidth(ratio.coerceIn(0f, 1f)).fillMaxHeight().background(if (e is Entry.Dir) Yellow else Ice))
                        }
                    }
                    IconBtn(G.More, Muted) { menu = e }
                }
            }
        }
    }

    menu?.let { e ->
        val isDir = e is Entry.Dir
        ActionSheet(
            e.path.substringAfterLast('/'),
            listOfNotNull(
                if (isDir) SheetItem(G.Folder, "Ouvrir le dossier") { app.screen = Screen.Folder(e.path) }
                else SheetItem(G.Open, "Ouvrir le fichier") { open(app, e.path) },
                when {
                    !isDir -> null
                    e.path in app.protectedDirs -> SheetItem(G.Lock, "Ne plus protéger") { app.setProtected(e.path, false) }
                    app.isProtected(e.path) -> null
                    else -> SheetItem(G.Lock, "Protéger ce dossier") { app.setProtected(e.path, true) }
                },
                if (app.touchesProtected(e.path)) null
                else SheetItem(G.Trash, if (isDir) "Supprimer le dossier" else "Supprimer le fichier", danger = true) { confirm = e },
            ),
        ) { menu = null }
    }
    confirm?.let { e ->
        val isDir = e is Entry.Dir
        val important = isDir && rel(app, e.path).trim('/').substringBefore('/') in setOf("DCIM", "Pictures", "Documents", "Android") && rel(app, e.path).count { it == '/' } <= 1
        KDialog(
            if (isDir) "Supprimer ce dossier ?" else "Supprimer ce fichier ?",
            onDismiss = { confirm = null },
            buttons = {
                Pill("Annuler") { confirm = null }
                Pill("Supprimer", primary = true, danger = true) { confirm = null; app.delete(listOf(e.path), permanent) }
            },
        ) {
            Text(rel(app, e.path), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.height(8.dp))
            Text(
                (if (isDir) "Le dossier et tout son contenu (${fmtSize(e.size)}) seront supprimés. " else "") + deleteText(permanent, e.size) +
                    (if (important) "\n\nAttention : c'est un dossier principal du téléphone : vérifie bien qu'il ne contient rien d'important." else ""),
                color = Soft, fontSize = 15.sp,
            )
            Spacer(Modifier.height(12.dp))
            PermanentToggle(permanent) { permanent = it }
        }
    }
}

// ───────────── Corbeille ─────────────

@Composable
fun BinScreen(app: AppState) {
    val items = app.trashItems.sortedByDescending { it.at }
    var sel by remember { mutableStateOf(setOf<String>()) }
    var confirmAll by remember { mutableStateOf(false) }
    val current = sel.filter { id -> items.any { it.id == id } }.toSet()
    Column(Modifier.fillMaxSize()) {
        TopBar(app, "Corbeille", "${plural(items.size, "élément")} · ${fmtSize(items.sumOf { it.size })}") {
            if (items.isNotEmpty()) Text(
                "Vider", Modifier.clip(RoundedCornerShape(12.dp)).clickable { confirmAll = true }.padding(10.dp),
                color = Red, fontWeight = FontWeight.Bold,
            )
        }
        if (items.isEmpty()) Empty("Corbeille vide", "Ce que tu supprimes y reste 7 jours avant de disparaître.", Modifier.weight(1f))
        else LazyColumn(Modifier.weight(1f)) {
            item { Text("Vidée automatiquement après 7 jours", Modifier.padding(start = 20.dp, bottom = 8.dp), color = Muted, fontSize = 13.sp) }
            items(items, key = { it.id }) { t ->
                Row(
                    Modifier.fillMaxWidth().clickable { sel = if (t.id in current) current - t.id else current + t.id }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Check(t.id in current)
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(CardHi), contentAlignment = Alignment.Center) {
                        val c = catOf(t.name)
                        if (t.dir) Glyph(G.Folder, Yellow, 24.dp) else Glyph(c.g, Color(c.color), 24.dp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(rel(app, t.orig.substringBeforeLast('/')), color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val left = t.left()
                        Text(if (left <= 0) "Disparaît aujourd'hui" else "Disparaît dans ${plural(left, "jour")}", color = if (left <= 1) Orange else Muted, fontSize = 12.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(fmtSize(t.size), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Soft)
                }
            }
        }
        if (current.isNotEmpty()) Row(
            Modifier.fillMaxWidth().background(Navy2).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        ) {
            Pill("Restaurer ${current.size}", Modifier.weight(1f), primary = true, glyph = G.Restore) { app.restore(current); sel = emptySet() }
            Pill("Supprimer", Modifier.weight(1f), danger = true, glyph = G.Trash) { app.purge(current); sel = emptySet() }
        }
    }
    if (confirmAll) KDialog(
        "Vider la corbeille ?",
        onDismiss = { confirmAll = false },
        buttons = {
            Pill("Annuler") { confirmAll = false }
            Pill("Vider", primary = true, danger = true) { confirmAll = false; app.purge(items.map { it.id }) }
        },
    ) { Text("${fmtSize(items.sumOf { it.size })} seront libérés. Ce sera irréversible.", color = Soft, fontSize = 15.sp) }
}
