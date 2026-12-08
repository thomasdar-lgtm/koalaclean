package com.koala.clean

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

/** État instantané de la batterie (sans droits particuliers). */
class LiveBattery(
    val level: Int, val charging: Boolean, val plug: String?, val currentMa: Int,
    val tempC: Double, val voltageMv: Int, val health: Int, val cycles: Int?, val chargeMah: Int?,
) {
    val watts: Double get() = kotlin.math.abs(currentMa) * voltageMv / 1_000_000.0
    val healthLabel: String get() = when (health) {
        android.os.BatteryManager.BATTERY_HEALTH_GOOD -> "Bonne"
        android.os.BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Surchauffe"
        android.os.BatteryManager.BATTERY_HEALTH_DEAD -> "Hors service"
        android.os.BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Surtension"
        android.os.BatteryManager.BATTERY_HEALTH_COLD -> "Trop froide"
        else -> "Inconnue"
    }
}

object Sys {
    fun liveBattery(ctx: Context): LiveBattery? = runCatching {
        val i = ctx.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
        val level = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) * 100 / i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = i.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
        val charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING || status == android.os.BatteryManager.BATTERY_STATUS_FULL
        val plug = when (i.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0)) {
            android.os.BatteryManager.BATTERY_PLUGGED_AC -> "secteur"
            android.os.BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            android.os.BatteryManager.BATTERY_PLUGGED_WIRELESS -> "sans fil"
            else -> null
        }
        // Certains téléphones donnent des µA, d'autres des mA
        val raw = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val ma = if (kotlin.math.abs(raw) > 20_000) raw / 1000 else raw
        val cc = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val cycles = if (android.os.Build.VERSION.SDK_INT >= 34) i.getIntExtra(android.os.BatteryManager.EXTRA_CYCLE_COUNT, -1).takeIf { it >= 0 } else null
        LiveBattery(
            level, charging, plug, ma, i.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0,
            i.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, 0), i.getIntExtra(android.os.BatteryManager.EXTRA_HEALTH, 0),
            cycles, if (cc > 0 && cc != Int.MIN_VALUE) (if (cc > 100_000) cc / 1000 else cc) else null,
        )
    }.getOrNull()

    /** Temps d'écran par appli depuis minuit (sans Shizuku). */
    fun screenTime(ctx: Context): List<Pair<String, Long>> = runCatching {
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val c = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }
        usm.queryAndAggregateUsageStats(c.timeInMillis, System.currentTimeMillis())
            .mapNotNull { (k, v) -> (k to v.totalTimeInForeground).takeIf { it.second > 60_000 } }
            .sortedByDescending { it.second }
    }.getOrDefault(emptyList())

    /** Paquets et nom lisible d'un identifiant d'appli Android. */
    fun uidPackages(ctx: Context, uid: Int): List<String> = runCatching { ctx.packageManager.getPackagesForUid(uid)?.toList() }.getOrNull().orEmpty()

    fun label(ctx: Context, pkg: String): String = runCatching {
        ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    fun root(): File = Environment.getExternalStorageDirectory()

    fun space(): Space {
        val s = StatFs(Environment.getDataDirectory().path)
        return Space(s.totalBytes, s.availableBytes)
    }

    fun hasFiles(): Boolean = Environment.isExternalStorageManager()

    fun hasUsage(ctx: Context): Boolean {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun askFiles(ctx: Context) {
        val i = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }.onFailure { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun askUsage(ctx: Context) {
        val i = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }.onFailure { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Liste des applis avec leur taille (nécessite l'accès aux données d'utilisation pour les tailles). */
    fun apps(ctx: Context): List<AppItem> {
        val pm = ctx.packageManager
        val ssm = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val last = HashMap<String, Long>()
        runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - 2 * 365 * DAY, now).forEach {
                if (it.lastTimeUsed > (last[it.packageName] ?: 0L)) last[it.packageName] = it.lastTimeUsed
            }
        }
        val user = Process.myUserHandle()
        return pm.getInstalledPackages(0).mapNotNull { pi ->
            val ai = pi.applicationInfo ?: return@mapNotNull null
            if (pi.packageName == ctx.packageName) return@mapNotNull null
            val st = runCatching { ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, pi.packageName, user) }.getOrNull()
            AppItem(
                pkg = pi.packageName,
                label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(pi.packageName),
                // Appli fournie avec le téléphone (même si elle a été mise à jour depuis le Store)
                system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                appBytes = st?.appBytes ?: 0L,
                dataBytes = st?.dataBytes ?: 0L,
                cacheBytes = st?.cacheBytes ?: 0L,
                installed = pi.firstInstallTime,
                lastUsed = last[pi.packageName] ?: 0L,
                enabled = ai.enabled,
            )
        }
    }

    /** Empreinte d'une photo, à partir d'une version réduite (rapide, peu de mémoire). */
    fun decodePhoto(f: FileItem): PhotoInfo? {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var s = 1
        while (minOf(o.outWidth, o.outHeight) / (s * 2) >= 256) s *= 2
        val b = android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
        val w = 192; val h = 192
        val sc = Bitmap.createScaledBitmap(b, w, h, true)
        val px = IntArray(w * h)
        sc.getPixels(px, 0, w, 0, 0, w, h)
        if (sc !== b) sc.recycle()
        b.recycle()
        val g = IntArray(w * h) { val c = px[it]; (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000 }
        return PhotoMath.measure(f, g, w, h)
    }

    fun icon(ctx: Context, pkg: String, px: Int = 96): Bitmap? = runCatching {
        val d = ctx.packageManager.getApplicationIcon(pkg)
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, px, px); d.draw(Canvas(b)); b
    }.getOrNull()

    fun openAppSettings(ctx: Context, pkg: String) {
        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    @Suppress("DEPRECATION")
    fun uninstall(ctx: Context, pkg: String) {
        ctx.startActivity(Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun isInstalled(ctx: Context, pkg: String): Boolean =
        runCatching { ctx.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)

    fun mime(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "*/*"

    fun openFile(ctx: Context, path: String) {
        val f = File(path)
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime(f.name))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(Intent.createChooser(i, f.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Prévient la galerie et les autres applis que des fichiers ont disparu. */
    fun notifyDeleted(ctx: Context, paths: Collection<String>) {
        val files = paths.toTypedArray()
        if (files.isNotEmpty()) runCatching { MediaScannerConnection.scanFile(ctx, files, null, null) }
    }
}
