package com.koala.clean

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
object Compressor {
    /** Lit durée, dimensions affichées et débit d'une vidéo. */
    fun probe(f: FileItem): VideoInfo? = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.path)
            val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: return null
            var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return null
            var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return null
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
            val br = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: (f.size * 8000 / d.coerceAtLeast(1))
            VideoInfo(f, d, w, h, br)
        } finally { r.release() }
    }.getOrNull()

    fun duration(path: String): Long = runCatching {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(path); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L } finally { r.release() }
    }.getOrDefault(0L)

    /**
     * Réencode une vidéo en H.265 dans un fichier temporaire du même dossier.
     * Renvoie le fichier produit, ou lève une exception. [onProgress] reçoit 0..100.
     */
    suspend fun encode(ctx: Context, v: VideoInfo, to1080: Boolean, onProgress: (Int) -> Unit): File {
        val src = File(v.item.path)
        val out = File(src.parentFile, ".koalaclean-${System.currentTimeMillis()}.mp4")
        val main = Handler(Looper.getMainLooper())
        return suspendCancellableCoroutine { cont ->
            main.post {
                val enc = DefaultEncoderFactory.Builder(ctx)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(VideoMath.outBitrate(v, to1080).toInt()).build())
                    .build()
                lateinit var tr: Transformer
                val poll = object : Runnable {
                    override fun run() {
                        val ph = ProgressHolder()
                        if (tr.getProgress(ph) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(ph.progress)
                        if (cont.isActive) main.postDelayed(this, 400)
                    }
                }
                tr = Transformer.Builder(ctx)
                    .setVideoMimeType(MimeTypes.VIDEO_H265)
                    .setEncoderFactory(enc)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            main.removeCallbacks(poll)
                            if (cont.isActive) cont.resume(out)
                        }

                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                            main.removeCallbacks(poll)
                            out.delete()
                            if (cont.isActive) cont.resumeWith(Result.failure(exportException))
                        }
                    })
                    .build()
                val item = MediaItem.fromUri(Uri.fromFile(src))
                val (ow, oh) = VideoMath.outSize(v, to1080)
                val edited = EditedMediaItem.Builder(item).apply {
                    if (ow != v.width || oh != v.height) setEffects(Effects(listOf(), listOf(Presentation.createForWidthAndHeight(ow, oh, Presentation.LAYOUT_SCALE_TO_FIT))))
                }.build()
                tr.start(edited, out.absolutePath)
                main.postDelayed(poll, 400)
                cont.invokeOnCancellation { main.post { runCatching { tr.cancel() }; main.removeCallbacks(poll); out.delete() } }
            }
        }
    }

    /**
     * Remplace l'original par la version compressée si elle est valable :
     * l'original part dans la corbeille Koalaclean (restaurable 7 jours), la date est conservée.
     * Renvoie la place gagnée, ou null si le résultat a été refusé (original intact).
     */
    fun replace(trash: Trash, v: VideoInfo, out: File): Long? {
        val d = duration(out.path)
        if (!VideoMath.valid(v, d, out.length())) { out.delete(); return null }
        val src = File(v.item.path)
        val newSize = out.length()
        val (moved, _) = trash.put(listOf(src.path))
        if (src.path !in moved) { out.delete(); return null }
        if (!out.renameTo(src)) {
            // Impossible de mettre la nouvelle version en place : on remet l'original
            trash.restore(trash.items.filter { it.orig == src.path }.map { it.id })
            out.delete()
            return null
        }
        src.setLastModified(v.item.modified)
        return v.item.size - newSize
    }
}
