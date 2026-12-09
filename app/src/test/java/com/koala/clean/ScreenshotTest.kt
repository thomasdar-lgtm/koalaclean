package com.koala.clean

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Captures de contrôle des écrans (téléphone type S25), avec un faux stockage. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
class ScreenshotTest {
    /** Démarre le moteur graphique natif sur le fil principal, avant tout chargement d'image en arrière-plan. */
    @org.junit.Before fun warmup() {
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).let { b -> Canvas(b).drawColor(0); b.recycle() }
        // Décodeurs d'images démarrés ici aussi (les miniatures sont ensuite chargées en arrière-plan)
        val png = java.io.ByteArrayOutputStream().also { o -> Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, o) }.toByteArray()
        android.graphics.BitmapFactory.decodeByteArray(png, 0, png.size)
        runCatching { android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(png))) }
        val f = File.createTempFile("warmup", ".jpg").apply { writeBytes(png) }
        runCatching { android.media.ThumbnailUtils.createImageThumbnail(f, android.util.Size(4, 4), null) }
    }

    private val scan: ScanResult by lazy {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Scanner.scan(Demo.build(File(ctx.cacheDir, "phone")))
    }

    private fun demoApps(): List<AppItem> {
        val now = System.currentTimeMillis()
        val mb = Demo.MB
        return listOf(
            AppItem("com.whatsapp", "WhatsApp", false, 180 * mb, 3900 * mb, 420 * mb, now - 900 * DAY, now - 1000),
            AppItem("com.vinted", "Vinted", false, 160 * mb, 720 * mb, 310 * mb, now - 500 * DAY, now - DAY),
            AppItem("com.google.android.aicore", "AICore", true, 3380 * mb, 12 * mb, 0, now - 300 * DAY, 0),
            AppItem("com.samsung.android.visionmodel", "Vision Model", true, 2100 * mb, 4 * mb, 0, now - 300 * DAY, 0),
            AppItem("com.samsung.android.bixby.agent", "Bixby Voice", true, 310 * mb, 60 * mb, 12 * mb, now - 300 * DAY, 0, enabled = false),
            AppItem("com.samsung.android.arzone", "AR Zone", true, 95 * mb, 2 * mb, 0, now - 300 * DAY, 0),
            AppItem("com.samsung.android.app.spage", "Samsung Free", true, 60 * mb, 25 * mb, 0, now - 300 * DAY, 0),
            AppItem("com.sec.android.app.sbrowser", "Samsung Internet", true, 280 * mb, 40 * mb, 0, now - 300 * DAY, 0),
            AppItem("com.lime3ds", "Azahar", false, 60 * mb, 2600 * mb, 40 * mb, now - 200 * DAY, now - 95 * DAY),
            AppItem("fr.sncf.connect", "SNCF Connect", false, 140 * mb, 210 * mb, 95 * mb, now - 400 * DAY, now - 130 * DAY),
            AppItem("com.instagram.android", "Instagram", false, 250 * mb, 1100 * mb, 640 * mb, now - 700 * DAY, now - 3 * DAY),
        )
    }

    private fun shoot(name: String, setup: (AppState) -> Unit) {
        MainActivity.shared = null
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        ctx.getSharedPreferences("koalaclean", 0).edit().clear().commit()
        val sc: ActivityScenario<MainActivity> = ActivityScenario.launch(MainActivity::class.java)
        sc.onActivity { a ->
            val app = a.app
            app.frozen = true
            app.hasFiles = true; app.hasUsage = true
            app.space = Space(256L * 1024 * Demo.MB, 41L * 1024 * Demo.MB)
            app.apps = demoApps()
            setup(app)
        }
        // L'écran est recréé : sa première image part directement de l'état de démo (gardé hors de l'écran)
        sc.recreate()
        repeat(20) {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(50)
        }
        sc.onActivity { a ->
            val v = a.window.decorView
            val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            v.draw(c)
            // Fenêtre de dialogue éventuelle, dessinée par-dessus et centrée
            org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.let { d ->
                c.drawColor(0x99000000.toInt())
                c.save(); c.translate((v.width - d.width) / 2f, (v.height - d.height) / 2f); d.draw(c); c.restore()
            }
            val dir = File("build/shots").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        sc.close()
    }

    @Test fun accueilVide() = shoot("1-accueil-avant") { it.hasFiles = false }

    @Test fun accueil() = shoot("2-accueil") { it.scan = scan }

    @Test fun analyse() = shoot("3-analyse") { it.progress = Progress(18342, 52L * 1024 * Demo.MB, "/DCIM/Camera") }

    @Test fun doublons() = shoot("4-doublons") { it.scan = scan; it.screen = Screen.Items(Group.Dupes) }

    @Test fun gros() = shoot("5-gros-fichiers") { it.scan = scan; it.screen = Screen.Items(Group.Big) }

    @Test fun dossiers() = shoot("6-dossiers") { it.scan = scan; it.tab = Tab.Folders }

    @Test fun sousDossier() = shoot("7-dcim") { it.scan = scan; it.screen = Screen.Folder(scan.root + "/DCIM") }

    @Test fun choix() = shoot("10-choix-analyse") { it.scan = scan; it.askScan = true }

    private fun bin(): List<TrashItem> {
        val now = System.currentTimeMillis()
        return listOf(
            TrashItem("1", "/storage/emulated/0/Download/roms-pack.zip", 2300 * Demo.MB, now - 6 * DAY - 3600000, false),
            TrashItem("2", "/storage/emulated/0/DCIM/Camera/VID_20260714_183011.mp4", 1450 * Demo.MB, now - 2 * DAY, false),
            TrashItem("3", "/storage/emulated/0/Old", 0, now - 3600000, true),
        )
    }

    @Test fun corbeille() = shoot("11-corbeille") { it.trashItems = bin(); it.screen = Screen.Bin }

    @Test fun accueilCorbeille() = shoot("12-accueil-corbeille") { it.trashItems = bin(); it.scan = scan }

    @Test fun restes() = shoot("13-restes-applis") { it.scan = scan; it.screen = Screen.Items(Group.Leftovers) }

    @Test fun corbeillesCachees() = shoot("14-corbeilles-cachees") { it.scan = scan; it.screen = Screen.Items(Group.Trashes) }

    @Test fun accueilBas() = shoot("15-accueil-groupes") { it.scan = scan; it.space = null }

    @Test fun protege() = shoot("16-dossiers-proteges") {
        it.scan = scan; it.tab = Tab.Folders
        it.setProtected(scan.root + "/Pictures", true); it.setProtected(scan.root + "/DCIM", true)
    }

    @Test fun doublonsProteges() = shoot("17-doublons-proteges") {
        it.scan = scan; it.setProtected(scan.root + "/Pictures", true); it.screen = Screen.Items(Group.Dupes)
    }

    private fun photos(s: ScanResult): PhotoResult {
        val imgs = s.files.filter { it.cat == Cat.Images }
        fun pi(f: FileItem, sharp: Double, bright: Double = 120.0) = PhotoInfo(f, f.path.hashCode().toLong(), sharp, bright)
        val cam = imgs.filter { it.path.contains("/Camera/") || it.path.contains("/Pictures/") }
        val set1 = cam.take(3).mapIndexed { i, f -> pi(f, 300.0 - i * 80) }
        val set2 = imgs.filter { it.path.contains("Screenshots") }.map { pi(it, 200.0) }
        val bad = listOf(pi(cam.last(), 2.0, 8.0) to Flaw.Dark, pi(imgs.first { it.name.startsWith("IMG-") }, 9.0) to Flaw.Blurry)
        return PhotoResult(set1 + set2, listOf(set1, set2), bad)
    }

    @Test fun similaires() = shoot("18-photos-similaires") { it.scan = scan; it.photos = photos(scan); it.screen = Screen.Similar }

    @Test fun ratees() = shoot("19-photos-ratees") { it.scan = scan; it.photos = photos(scan); it.screen = Screen.Bad }

    @Test fun accueilPhotos() = shoot("20-accueil-photos") { it.scan = scan; it.space = null; it.photoProgress = 1240 to 5310 }

    @Test fun evolution() = shoot("21-evolution") {
        val g = 1024L * 1024 * 1024; val now = System.currentTimeMillis()
        var h = emptyList<Point>()
        for (d in 29 downTo 0) h = History.add(h, (205 + (29 - d) / 3) * g + (if (d in 3..5) 4 * g else 0), 238 * g, now - d * DAY)
        it.history = h
    }

    @Test fun oublies() = shoot("22-fichiers-oublies") { it.scan = scan; it.screen = Screen.Items(Group.Old) }

    @Test fun videos() = shoot("23-videos") {
        it.scan = scan
        it.videos = VideoMath.candidates(scan).map { f ->
            val k4 = f.size > 1000 * Demo.MB
            VideoInfo(f, if (k4) 125_000 else 64_000, if (k4) 3840 else 1920, if (k4) 2160 else 1080, f.size * 8000 / 64_000)
        }
        it.screen = Screen.Videos
    }

    @Test fun compression() = shoot("24-compression") { it.scan = scan; it.compressing = CompressState(2, 3, "VID_20260714_183011.mp4", 47) }

    @Test fun avanceAbsent() = shoot("25-mode-avance-absent") { it.scan = scan; it.space = null; it.history = emptyList() ; it.shz = Shz.Missing; it.screen = Screen.Home }

    @Test fun avancePret() = shoot("26-mode-avance-pret") { it.shz = Shz.Ready; it.hasFiles = true }

    @Test fun cachees() = shoot("27-donnees-cachees") {
        it.shz = Shz.Ready
        val d = HiddenMath.DATA
        it.hidden = listOf(
            DataDir("com.netflix.mediaclient", "$d/com.netflix.mediaclient", 2_550_000_000, false),
            DataDir("com.ancien.jeu", "${HiddenMath.OBB}/com.ancien.jeu", 1_900_000_000, true),
            DataDir("com.whatsapp", "$d/com.whatsapp", 310_000_000, false),
            DataDir("com.vinted", "$d/com.vinted", 95_000_000, false),
            DataDir("com.vieille.appli", "$d/com.vieille.appli", 48_000_000, false),
        )
        it.screen = Screen.Hidden
    }

    @Test fun cacheesAppli() = shoot("28-donnees-appli") { it.shz = Shz.Ready; it.screen = Screen.HiddenApp(HiddenMath.DATA + "/com.whatsapp") }

    @Test fun applisSysteme() = shoot("29-applis-systeme") { it.tab = Tab.Apps; it.showSystem = true; it.shz = Shz.Ready }

    @Test fun inutiles() = shoot("30-applis-inutiles") { it.shz = Shz.Ready; it.screen = Screen.Bloat }

    @Test fun desactivation() = shoot("31-desactivation") {
        it.shz = Shz.Ready; it.screen = Screen.Bloat
        it.askDisable = it.apps!!.filter { a -> a.label == "AICore" || a.label == "Vision Model" }
    }

    @Test fun whatsapp() = shoot("32-whatsapp") { it.scan = scan; it.screen = Screen.Wa }

    @Test fun whatsappListe() = shoot("33-whatsapp-statuts") { it.scan = scan; it.screen = Screen.WaList(WaCat.Videos) }

    @Test fun widget() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val parent = android.widget.FrameLayout(ctx)
        val v = SpaceWidget.views(ctx, Space(256L * 1024 * Demo.MB, 41L * 1024 * Demo.MB)).apply(ctx, parent)
        val d = ctx.resources.displayMetrics.density
        val w = (320 * d).toInt(); val h = (90 * d).toInt()
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w + 40, h + 40, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(0xFF6A7FA8.toInt()); c.translate(20f, 20f); v.draw(c)
        val dir = File("build/shots").apply { mkdirs() }
        File(dir, "34-widget.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun battery(a: AppState) {
        a.demoLive = LiveBattery(64, false, null, -412, 31.4, 3912, android.os.BatteryManager.BATTERY_HEALTH_GOOD, 395, 2510)
        a.batteryHealth = 96 to 395
        a.demoUids = mapOf(10234 to listOf("com.whatsapp"), 10301 to listOf("com.instagram.android"))
        a.battery = BatteryParse.parse(BatterySample.text)
        a.screenTime = listOf("com.whatsapp" to 3_900_000L, "com.vinted" to 2_400_000L, "com.instagram.android" to 1_300_000L)
        a.tab = Tab.Battery
    }

    @Test fun batterieSansShizuku() = shoot("35-batterie-base") { battery(it); it.battery = null; it.batteryHealth = null; it.shz = Shz.Stopped }

    @Test fun batterie() = shoot("36-batterie") { battery(it); it.shz = Shz.Ready }

    @Test fun batterieDetail() = shoot("37-batterie-appli") { battery(it); it.shz = Shz.Ready; it.screen = Screen.Power(10301) }

    @Test fun diagnostic() = shoot("38-diagnostic") { battery(it); it.shz = Shz.Ready; it.demoLive = null; it.batteryHealth = null }

    @Test fun applis() = shoot("8-applis") { it.tab = Tab.Apps }

    @Test fun inutilisees() = shoot("9-applis-perm") { it.hasUsage = false; it.tab = Tab.Apps }
}
