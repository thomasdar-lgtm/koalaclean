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

/** Une appli installée avec sa place occupée. */
class AppItem(
    val pkg: String,
    val label: String,
    val system: Boolean,
    val appBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long,
    val installed: Long,
    /** Dernière utilisation connue (0 = jamais vue par Android). */
    val lastUsed: Long,
    val enabled: Boolean = true,
) {
    val total: Long get() = appBytes + dataBytes
}

class Space(val total: Long, val free: Long) { val used: Long get() = total - free }

object Sys {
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
