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
    data object Bin : Screen
    data object Similar : Screen
    data object Bad : Screen
    data object Videos : Screen
    data object Hidden : Screen
    data class HiddenApp(val path: String) : Screen
    data object Bloat : Screen
    data object Wa : Screen
    data class Power(val uid: Int) : Screen
    data class WaList(val cat: WaCat) : Screen
}

enum class Tab(val label: String, val g: G) { Clean("Nettoyage", G.Sparkle), Folders("Dossiers", G.Folder), Apps("Applis", G.Apps), Battery("Batterie", G.Battery) }

class AppState(val ctx: Context, val scope: CoroutineScope) {
    val upd = UpdateState()
    var screen by mutableStateOf<Screen>(Screen.Home)
    var tab by mutableStateOf(Tab.Clean)

    var hasFiles by mutableStateOf(false)
    var hasUsage by mutableStateOf(false)
    private var spaceState by mutableStateOf<Space?>(null)
    /** Espace du téléphone ; chaque mise à jour rafraîchit aussi le widget d'accueil. */
    var space: Space?
        get() = spaceState
        set(v) {
            spaceState = v
            if (v != null && !frozen) runCatching { SpaceWidget.refresh(ctx, v) }
        }

    var scan by mutableStateOf<ScanResult?>(null)

    private val prefs = ctx.getSharedPreferences("koalaclean", Context.MODE_PRIVATE)
    var protectedDirs by mutableStateOf(prefs.getStringSet("protected", emptySet())!!.toSet())
        private set

    fun setProtected(path: String, on: Boolean) {
        protectedDirs = if (on) protectedDirs + path else protectedDirs - path
        prefs.edit().putStringSet("protected", protectedDirs).apply()
        msg(if (on) "Dossier protégé : il ne sera plus proposé au nettoyage" else "Ce dossier n'est plus protégé")
    }

    var history by mutableStateOf(History.parse(prefs.getString("history", null)))

    /** Relevé du jour de l'espace utilisé. */
    private fun record(sp: Space?) {
        if (sp == null || sp.total <= 0) return
        history = History.add(history, sp.used, sp.total)
        prefs.edit().putString("history", History.format(history)).apply()
    }

    private var viewKey: Pair<ScanResult?, Set<String>>? = null
    private var viewCache: ScanResult? = null

    /** Résultat d'analyse sans les dossiers protégés, pour les suggestions de nettoyage. */
    val view: ScanResult?
        get() {
            val k = scan to protectedDirs
            if (k != viewKey) { viewKey = k; viewCache = scan?.protect(protectedDirs) }
            return viewCache
        }

    fun isProtected(p: String) = protectedDirs.any { p == it || p.startsWith("$it/") }
    fun touchesProtected(p: String) = isProtected(p) || protectedDirs.any { it.startsWith("$p/") }
    var progress by mutableStateOf<Progress?>(null)

    // ───── Mode avancé (Shizuku) ─────
    var shz by mutableStateOf(Shz.Missing)
    var hidden by mutableStateOf<List<DataDir>?>(null)
    var hiddenLoading by mutableStateOf(false)
    var askDisable by mutableStateOf<List<AppItem>?>(null)

    // ───── Batterie ─────
    var battery by mutableStateOf<BatteryReport?>(null)
    var batteryRaw: String? = null
    var batteryLoading by mutableStateOf(false)
    var batteryHealth by mutableStateOf<Pair<Int?, Int?>?>(null)
    var idleWhite by mutableStateOf<Set<String>>(emptySet())
    var screenTime by mutableStateOf<List<Pair<String, Long>>?>(null)
    private val uidNames = HashMap<Int, Pair<String, String?>>()

    var demoLive: LiveBattery? = null

    fun loadBattery() {
        if (batteryLoading || frozen) return
        batteryLoading = true
        scope.launch {
            if (shz == Shz.Ready) {
                val r = runCatching {
                    withContext(Dispatchers.IO) {
                        val raw = Shell.batteryStats()
                        Triple(raw, BatteryParse.parse(raw), BatteryParse.health(Shell.batteryHealth())) to Shell.idleWhitelist()
                    }
                }
                r.onSuccess { (t, w) -> batteryRaw = t.first; battery = t.second; batteryHealth = t.third; idleWhite = w }
                    .onFailure { msg("Lecture impossible : ${it.message ?: "Shizuku indisponible"}") }
            }
            screenTime = withContext(Dispatchers.IO) { Sys.screenTime(ctx) }
            batteryLoading = false
        }
    }

    fun resetBattery() {
        scope.launch {
            val ok = runCatching { withContext(Dispatchers.IO) { Shell.resetBatteryStats() } }.getOrDefault(false)
            msg(if (ok) "Compteurs remis à zéro : la mesure repart de maintenant" else "Remise à zéro refusée")
            battery = null; loadBattery()
        }
    }

    /** Envoie le relevé brut d'Android (pour une analyse détaillée). */
    fun shareBatteryRaw() {
        val raw = batteryRaw ?: return msg("Pas encore de relevé")
        runCatching {
            val dir = java.io.File(ctx.cacheDir, "updates").apply { mkdirs() }
            val f = java.io.File(dir, "batterie-${java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.FRENCH).format(java.util.Date())}.txt")
            f.writeText(raw)
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
            val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_STREAM, uri)
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(android.content.Intent.createChooser(i, "Rapport batterie").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { msg("Partage impossible") }
    }

    /** Nom lisible et paquet principal d'un identifiant (appli, service système ou appli partagée). */
    fun uidName(uid: Int): Pair<String, String?> = uidNames.getOrPut(uid) {
        BatteryParse.systemUid(uid)?.let { return@getOrPut it to null }
        val pkgs = if (frozen) demoUids[uid].orEmpty() else Sys.uidPackages(ctx, uid)
        val main = pkgs.firstOrNull() ?: return@getOrPut "Appli inconnue (${uid})" to null
        val label = apps?.firstOrNull { it.pkg == main }?.label ?: if (frozen) main else Sys.label(ctx, main)
        (if (pkgs.size > 1) "$label (+${pkgs.size - 1})" else label) to main
    }

    /** Faits connus sur une appli, pour le diagnostic. */
    fun facts(uid: Int): AppFacts {
        val (name, pkg) = uidName(uid)
        val a = pkg?.let { p -> apps?.firstOrNull { it.pkg == p } }
        return AppFacts(name, pkg, a?.lastUsed ?: 0L, a?.system ?: (pkg == null))
    }

    /** Pour les captures de contrôle. */
    var demoUids: Map<Int, List<String>> = emptyMap()

    fun bgAction(pkg: String, block: () -> Boolean, ok: String, after: () -> Unit = {}) {
        scope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { block() } }.getOrDefault(false)
            msg(if (r) ok else "Action refusée par Android")
            after()
        }
    }

    fun refreshShz() { if (!frozen) shz = Shell.state(ctx) }

    fun trimCaches() {
        busy = "Vidage des caches…"
        scope.launch {
            val before = runCatching { Sys.space().free }.getOrDefault(0L)
            val r = runCatching { withContext(Dispatchers.IO) { Shell.trimCaches() } }
            space = runCatching { Sys.space() }.getOrNull()
            busy = null
            val freed = (space?.free ?: before) - before
            if (r.isFailure) msg("Échec : ${r.exceptionOrNull()?.message ?: "Shizuku indisponible"}")
            else msg(if (freed > 1024 * 1024) "Caches vidés : ${fmtSize(freed)} libérés" else "Caches vidés (ils étaient déjà presque vides)")
            loadApps()
        }
    }

    fun loadHidden() {
        if (hiddenLoading) return
        hiddenLoading = true
        scope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { Shell.dataDirs() } }
            r.onSuccess { hidden = it }.onFailure { msg("Lecture impossible : ${it.message ?: "Shizuku indisponible"}") }
            hiddenLoading = false
        }
    }

    /** Suppression définitive dans les données d'applis. */
    fun deleteHidden(paths: Collection<String>, after: () -> Unit = {}) {
        busy = "Suppression…"
        scope.launch {
            val before = runCatching { Sys.space().free }.getOrDefault(0L)
            val done = runCatching { withContext(Dispatchers.IO) { Shell.delete(paths) } }.getOrDefault(emptySet())
            hidden = hidden?.filter { it.path !in done }
            space = runCatching { Sys.space() }.getOrNull()
            busy = null
            val freed = ((space?.free ?: before) - before).coerceAtLeast(0)
            msg("${plural(done.size, "élément supprimé", "éléments supprimés")}${if (freed > 0) " · ${fmtSize(freed)} libérés" else ""}" +
                if (done.size < paths.size) " · ${paths.size - done.size} impossible(s)" else "")
            after()
        }
    }

    fun emptyHidden(dir: String, after: () -> Unit = {}) {
        busy = "Vidage du dossier…"
        scope.launch {
            val before = runCatching { Sys.space().free }.getOrDefault(0L)
            val ok = runCatching { withContext(Dispatchers.IO) { Shell.emptyDir(dir) } }.getOrDefault(false)
            space = runCatching { Sys.space() }.getOrNull()
            busy = null
            val freed = ((space?.free ?: before) - before).coerceAtLeast(0)
            msg(if (ok) "Dossier vidé${if (freed > 0) " · ${fmtSize(freed)} libérés" else ""}" else "Impossible de vider ce dossier")
            hidden = null
            after()
        }
    }

    /** Désactivation d'une ou plusieurs applis, en libérant leur place si demandé. */
    fun disableApps(list: List<AppItem>, free: Boolean, after: () -> Unit = {}) {
        if (list.isEmpty()) return
        busy = if (list.size > 1) "Désactivation de ${list.size} applis…" else "Désactivation…"
        scope.launch {
            val before = runCatching { Sys.space().free }.getOrDefault(0L)
            var ok = 0
            for (a in list) {
                busy = if (list.size > 1) "Désactivation ${ok + 1} / ${list.size}…" else "Désactivation…"
                val r = runCatching { withContext(Dispatchers.IO) { if (free) Shell.disableAndFree(a.pkg) else Shell.disable(a.pkg) } }.getOrDefault(false)
                if (r) ok++
            }
            space = runCatching { Sys.space() }.getOrNull()
            busy = null
            val freed = ((space?.free ?: before) - before).coerceAtLeast(0)
            msg(
                (if (ok == 0) "Action refusée par Android" else if (list.size == 1) "${list[0].label} désactivée" else "${plural(ok, "appli désactivée", "applis désactivées")}") +
                    (if (freed > 1024 * 1024) " · ${fmtSize(freed)} libérés" else "") +
                    (if (ok in 1 until list.size) " · ${list.size - ok} refusée(s)" else "")
            )
            loadApps()
            after()
        }
    }

    fun setEnabled(a: AppItem, on: Boolean) {
        scope.launch {
            val ok = runCatching { withContext(Dispatchers.IO) { if (on) Shell.enable(a.pkg) else Shell.disable(a.pkg) } }.getOrDefault(false)
            msg(if (!ok) "Action refusée par Android" else if (on) "${a.label} réactivée" else "${a.label} désactivée")
            loadApps()
        }
    }

    var videos by mutableStateOf<List<VideoInfo>?>(null)
    var probing by mutableStateOf(false)
    var compressing by mutableStateOf<CompressState?>(null)
    private var compressJob: kotlinx.coroutines.Job? = null

    /** Lecture des caractéristiques des grosses vidéos (durée, définition, débit). */
    fun probeVideos() {
        val v = view ?: return
        if (probing) return
        probing = true
        scope.launch {
            val files = VideoMath.candidates(v)
            videos = withContext(Dispatchers.IO) { files.mapNotNull { Compressor.probe(it) } }
            probing = false
        }
    }

    /** Compression des vidéos choisies, une par une. */
    fun compress(list: List<VideoInfo>, to1080: Boolean, dropOriginals: Boolean) {
        if (list.isEmpty() || compressing != null) return
        compressJob = scope.launch {
            var gained = 0L; var ok = 0; var refused = 0; var failed = 0
            val done = HashSet<String>()
            for ((i, v) in list.withIndex()) {
                compressing = CompressState(i + 1, list.size, v.item.name, 0)
                val r = runCatching {
                    val out = Compressor.encode(ctx, v, to1080) { p -> compressing = compressing?.copy(percent = p) }
                    withContext(Dispatchers.IO) { Compressor.replace(trash, v, out) }
                }
                if (r.exceptionOrNull() is kotlinx.coroutines.CancellationException) break
                when (val g = r.getOrNull()) {
                    null -> if (r.isSuccess) refused++ else failed++
                    else -> { gained += g; ok++; done += v.item.path }
                }
            }
            if (dropOriginals && done.isNotEmpty()) withContext(Dispatchers.IO) { trash.purge(trash.items.filter { it.orig in done }.map { it.id }) }
            trashItems = trash.items
            videos = videos?.filter { it.item.path !in done }
            scan = scan?.without(done)
            space = runCatching { Sys.space() }.getOrNull()
            Sys.notifyDeleted(ctx, done)
            compressing = null
            msg(
                buildString {
                    append(if (ok > 0) "${plural(ok, "vidéo compressée", "vidéos compressées")} · ${fmtSize(gained)} gagnés" else "Aucune vidéo compressée")
                    if (ok > 0 && !dropOriginals) append(" (originaux dans la corbeille)")
                    if (refused > 0) append(" · ${plural(refused, "résultat refusé", "résultats refusés")}, original gardé")
                    if (failed > 0) append(" · ${plural(failed, "échec")}")
                }
            )
        }
    }

    fun cancelCompress() { compressJob?.cancel(); compressing = null; msg("Compression arrêtée : la vidéo en cours n'a pas été modifiée") }

    var photos by mutableStateOf<PhotoResult?>(null)
    var photoProgress by mutableStateOf<Pair<Int, Int>?>(null)

    /** Analyse des photos (similaires, ratées) ; les empreintes déjà connues sont reprises du cache. */
    fun startPhotos() {
        val v = view ?: return
        if (photoProgress != null) return
        val files = Photos.candidates(v)
        photoProgress = 0 to files.size
        scope.launch {
            val r = runCatching {
                withContext(Dispatchers.IO) {
                    Photos.analyse(files, PhotoCache(java.io.File(ctx.filesDir, "photos.cache")), { Sys.decodePhoto(it) }) { d, t ->
                        scope.launch { if (photoProgress != null) photoProgress = d to t }
                    }
                }
            }
            photoProgress = null
            r.onSuccess { photos = it }.onFailure { msg("Analyse des photos impossible : ${it.message ?: it.javaClass.simpleName}") }
        }
    }

    var apps by mutableStateOf<List<AppItem>?>(null)
    /** Paquets installés (pour repérer les restes d'applis désinstallées). */
    val installed: Set<String> get() = apps?.let { a -> a.mapTo(HashSet()) { it.pkg } + ctx.packageName } ?: emptySet()
    var appsLoading by mutableStateOf(false)
    var showSystem by mutableStateOf(false)

    var busy by mutableStateOf<String?>(null)

    val trash by lazy { Trash(java.io.File(Sys.root(), Trash.NAME)) }
    var trashItems by mutableStateOf<List<TrashItem>>(emptyList())

    /** Tests d'affichage : on fige les données de démonstration. */
    var frozen = false

    fun msg(s: String) = toast(ctx, s)

    /** À chaque retour dans l'appli : les autorisations ont pu changer, une appli a pu être désinstallée. */
    fun refresh() {
        if (frozen) return
        hasFiles = runCatching { Sys.hasFiles() }.getOrDefault(false)
        refreshShz()
        if (hasFiles) scope.launch {
            runCatching { withContext(Dispatchers.IO) { trash.purgeOld() } }
            trashItems = runCatching { trash.items }.getOrDefault(emptyList())
        }
        val usage = runCatching { Sys.hasUsage(ctx) }.getOrDefault(false)
        val newUsage = usage && !hasUsage
        hasUsage = usage
        space = runCatching { Sys.space() }.getOrNull()
        record(space)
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
            r.onSuccess { scan = it; photos = null; videos = null; startPhotos() }.onFailure { msg("Analyse impossible : ${it.message ?: it.javaClass.simpleName}") }
            space = runCatching { Sys.space() }.getOrNull()
        }
    }

    /** Suppression : par défaut vers la corbeille, sinon définitive. */
    fun delete(paths: Collection<String>, permanent: Boolean = false, after: () -> Unit = {}) {
        if (paths.isEmpty()) return
        busy = if (permanent) "Suppression…" else "Mise à la corbeille…"
        scope.launch {
            val (done, size) = withContext(Dispatchers.IO) { if (permanent) Scanner.delete(paths) else trash.put(paths) }
            Sys.notifyDeleted(ctx, done)
            scan = scan?.without(done)
            photos = photos?.without(done)
            trashItems = trash.items
            space = runCatching { Sys.space() }.getOrNull()
            busy = null
            val failed = paths.size - done.size
            msg(
                buildString {
                    if (permanent) append(if (size > 0) "${fmtSize(size)} libérés" else plural(done.size, "élément supprimé", "éléments supprimés"))
                    else append("${plural(done.size, "élément mis", "éléments mis")} à la corbeille")
                    if (failed > 0) append(" · ${plural(failed, "élément")} impossible${if (failed > 1) "s" else ""} à supprimer")
                }
            )
            after()
        }
    }

    fun restore(ids: Collection<String>) {
        busy = "Restauration…"
        scope.launch {
            val n = withContext(Dispatchers.IO) { trash.restore(ids) }
            trashItems = trash.items
            busy = null
            msg("${plural(n, "élément restauré", "éléments restaurés")} · relance une analyse pour les revoir")
        }
    }

    fun purge(ids: Collection<String>) {
        busy = "Suppression définitive…"
        scope.launch {
            val freed = withContext(Dispatchers.IO) { trash.purge(ids) }
            trashItems = trash.items
            space = runCatching { Sys.space() }.getOrNull()
            busy = null
            msg("${fmtSize(freed)} libérés")
        }
    }

    fun back(): Boolean = when (val s = screen) {
        Screen.Home -> false
        is Screen.Items, Screen.Bin, Screen.Similar, Screen.Bad, Screen.Videos, Screen.Hidden, Screen.Bloat, Screen.Wa -> { screen = Screen.Home; true }
        is Screen.WaList -> { screen = Screen.Wa; true }
        is Screen.Power -> { screen = Screen.Home; true }
        is Screen.HiddenApp -> { screen = Screen.Hidden; true }
        is Screen.Folder -> {
            val root = scan?.root
            screen = if (root == null || s.path == root) Screen.Home else Screen.Folder(s.path.substringBeforeLast('/'))
            true
        }
    }
}

data class CompressState(val index: Int, val total: Int, val name: String, val percent: Int)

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
        runCatching {
            rikka.shizuku.Shizuku.addBinderReceivedListenerSticky(binderIn)
            rikka.shizuku.Shizuku.addBinderDeadListener(binderOut)
            rikka.shizuku.Shizuku.addRequestPermissionResultListener(permResult)
        }
    }

    private val binderIn = rikka.shizuku.Shizuku.OnBinderReceivedListener { runOnUiThread { app.refreshShz() } }
    private val binderOut = rikka.shizuku.Shizuku.OnBinderDeadListener { runOnUiThread { app.refreshShz() } }
    private val permResult = rikka.shizuku.Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread { app.refreshShz() } }

    override fun onDestroy() {
        runCatching {
            rikka.shizuku.Shizuku.removeBinderReceivedListener(binderIn)
            rikka.shizuku.Shizuku.removeBinderDeadListener(binderOut)
            rikka.shizuku.Shizuku.removeRequestPermissionResultListener(permResult)
        }
        super.onDestroy()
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
                            Tab.Battery -> BatteryScreen(app)
                        }
                        is Screen.Items -> GroupScreen(app, s.group)
                        is Screen.Folder -> FolderScreen(app, s.path)
                        Screen.Bin -> BinScreen(app)
                        Screen.Similar -> SimilarScreen(app)
                        Screen.Bad -> BadScreen(app)
                        Screen.Videos -> VideoScreen(app)
                        Screen.Hidden -> HiddenScreen(app)
                        is Screen.HiddenApp -> HiddenAppScreen(app, s.path)
                        Screen.Bloat -> BloatScreen(app)
                        Screen.Wa -> WaScreen(app)
                        is Screen.WaList -> WaListScreen(app, s.cat)
                        is Screen.Power -> PowerScreen(app, s.uid)
                    }
                }
            }
            if (app.screen == Screen.Home) TabBar(app)
        }
    }
    app.busy?.let { BusyOverlay(it, null) }
    if (app.askScan) ScanChoice(app)
    app.compressing?.let { CompressOverlay(app, it) }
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
