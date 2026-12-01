package com.koala.clean

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data class Items(val group: Group) : Screen
    data class Folder(val path: String) : Screen
}

enum class Tab(val label: String, val g: G) { Clean("Nettoyage", G.Sparkle), Folders("Dossiers", G.Folder), Apps("Applis", G.Apps) }

class AppState(val ctx: Context, val scope: CoroutineScope) {
    val upd = UpdateState()
    var screen by mutableStateOf<Screen>(Screen.Home)
    var tab by mutableStateOf(Tab.Clean)

    var hasFiles by mutableStateOf(false)
    var hasUsage by mutableStateOf(false)
    var space by mutableStateOf<Space?>(null)

    var scan by mutableStateOf<ScanResult?>(null)
    var progress by mutableStateOf<Progress?>(null)

    var apps by mutableStateOf<List<AppItem>?>(null)
    var appsLoading by mutableStateOf(false)
    var showSystem by mutableStateOf(false)

    var busy by mutableStateOf<String?>(null)

    /** Tests d'affichage : on fige les données de démonstration. */
    var frozen = false

    fun msg(s: String) = toast(ctx, s)

    /** À chaque retour dans l'appli : les autorisations ont pu changer, une appli a pu être désinstallée. */
    fun refresh() {
        if (frozen) return
        hasFiles = runCatching { Sys.hasFiles() }.getOrDefault(false)
        val usage = runCatching { Sys.hasUsage(ctx) }.getOrDefault(false)
        val newUsage = usage && !hasUsage
        hasUsage = usage
        space = runCatching { Sys.space() }.getOrNull()
        val a = apps
        if (newUsage || a == null) loadApps()
        else {
            val left = a.filter { Sys.isInstalled(ctx, it.pkg) }
            if (left.size != a.size) { apps = left; msg("Appli désinstallée") }
        }
    }

    fun loadApps() {
        if (appsLoading) return
        appsLoading = true
        scope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { Sys.apps(ctx) } }.getOrNull()
            if (!frozen && r != null) apps = r
            appsLoading = false
        }
    }

    var askScan by mutableStateOf(false)

    fun startScan(full: Boolean) {
        if (progress != null) return
        if (!hasFiles) { Sys.askFiles(ctx); return }
        progress = Progress(0, 0, if (full) "Analyse complète…" else "Analyse rapide…")
        scope.launch {
            val r = runCatching {
                withContext(Dispatchers.IO) { Scanner.scan(Sys.root(), full) { p -> scope.launch { if (progress != null) progress = p } } }
            }
            progress = null
            r.onSuccess { scan = it }.onFailure { msg("Analyse impossible : ${it.message ?: it.javaClass.simpleName}") }
            space = runCatching { Sys.space() }.getOrNull()
        }
    }

    fun delete(paths: Collection<String>, after: () -> Unit = {}) {
        if (paths.isEmpty()) return
        busy = "Suppression…"
        scope.launch {
            val (done, freed) = withContext(Dispatchers.IO) { Scanner.delete(paths) }
            Sys.notifyDeleted(ctx, done)
            scan = scan?.without(done)
            space = runCatching { Sys.space() }.getOrNull()
            busy = null
            val failed = paths.size - done.size
            msg(
                buildString {
                    append(if (freed > 0) "${fmtSize(freed)} libérés" else "${plural(done.size, "élément supprimé", "éléments supprimés")}")
                    if (failed > 0) append(" · ${plural(failed, "élément")} impossible${if (failed > 1) "s" else ""} à supprimer")
                }
            )
            after()
        }
    }

    fun back(): Boolean = when (val s = screen) {
        Screen.Home -> false
        is Screen.Items -> { screen = Screen.Home; true }
        is Screen.Folder -> {
            val root = scan?.root
            screen = if (root == null || s.path == root) Screen.Home else Screen.Folder(s.path.substringBeforeLast('/'))
            true
        }
    }
}

class MainActivity : ComponentActivity() {
    /** L'état vit au niveau de l'appli : il survit si Android recrée l'écran (analyse conservée). */
    val app: AppState get() = shared ?: AppState(applicationContext, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)).also { shared = it }

    companion object {
        var shared: AppState? = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent { KoalacleanTheme { App(app) } }
    }

    override fun onResume() {
        super.onResume()
        app.refresh()
    }
}

@Composable
fun App(app: AppState) {
    LaunchedEffect(Unit) { app.upd.info = runCatching { Updater.check() }.getOrNull() }
    BackHandler(enabled = app.screen != Screen.Home) { app.back() }

    Box(Modifier.fillMaxSize().background(BgBrush)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            UpdateBanner(app.upd)
            Box(Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = app.screen,
                    transitionSpec = {
                        if (targetState != Screen.Home) (slideInHorizontally { it / 4 } + fadeIn()) togetherWith fadeOut()
                        else fadeIn() togetherWith (slideOutHorizontally { it / 4 } + fadeOut())
                    },
                    label = "screen",
                ) { s ->
                    when (s) {
                        Screen.Home -> when (app.tab) {
                            Tab.Clean -> HomeScreen(app)
                            Tab.Folders -> FoldersHome(app)
                            Tab.Apps -> AppsScreen(app)
                        }
                        is Screen.Items -> GroupScreen(app, s.group)
                        is Screen.Folder -> FolderScreen(app, s.path)
                    }
                }
            }
            if (app.screen == Screen.Home) TabBar(app)
        }
    }
    app.busy?.let { BusyOverlay(it, null) }
    if (app.askScan) ScanChoice(app)
}

@Composable
fun TabBar(app: AppState) {
    Row(Modifier.fillMaxWidth().background(Navy2).padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        Tab.entries.forEach { t ->
            val sel = app.tab == t
            Column(
                Modifier.weight(1f).clickable { app.tab = t }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Glyph(t.g, if (sel) Yellow else Muted, 24.dp)
                Spacer(Modifier.height(3.dp))
                Text(t.label, color = if (sel) Yellow else Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
