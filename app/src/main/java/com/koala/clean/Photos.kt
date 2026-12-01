package com.koala.clean

import java.io.File

/** Empreinte d'une photo : ressemblance (dHash), netteté et luminosité. */
class PhotoInfo(val item: FileItem, val hash: Long, val sharp: Double, val bright: Double)

enum class Flaw(val label: String) { Dark("Très sombre"), Blurry("Floue"), Flat("Presque unie") }

class PhotoResult(
    val photos: List<PhotoInfo>,
    /** Séries de photos qui se ressemblent, triées par place récupérable ; la plus nette en premier. */
    val similar: List<List<PhotoInfo>>,
    /** Photos probablement ratées, avec la raison. */
    val bad: List<Pair<PhotoInfo, Flaw>>,
    val at: Long = System.currentTimeMillis(),
) {
    fun without(deleted: Set<String>): PhotoResult = PhotoResult(
        photos.filter { it.item.path !in deleted },
        similar.map { s -> s.filter { it.item.path !in deleted } }.filter { it.size > 1 },
        bad.filter { it.first.item.path !in deleted },
        at,
    )

    val similarGain: Long get() = similar.sumOf { s -> s.drop(1).sumOf { it.item.size } }
    val similarCount: Int get() = similar.sumOf { it.size - 1 }
}

/** Calculs purs (testables sans téléphone) sur des images en niveaux de gris. */
object PhotoMath {
    /** dHash 64 bits sur une image 9×8 en niveaux de gris (ligne par ligne). */
    fun dHash(g9x8: IntArray): Long {
        var h = 0L
        for (y in 0 until 8) for (x in 0 until 8) {
            h = h shl 1
            if (g9x8[y * 9 + x] > g9x8[y * 9 + x + 1]) h = h or 1L
        }
        return h
    }

    fun distance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** Netteté : variance du laplacien (faible = flou ou uni). */
    fun sharpness(g: IntArray, w: Int, h: Int): Double {
        var n = 0; var sum = 0.0; var sq = 0.0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val l = (4 * g[i] - g[i - 1] - g[i + 1] - g[i - w] - g[i + w]).toDouble()
            sum += l; sq += l * l; n++
        }
        if (n == 0) return 0.0
        val m = sum / n
        return sq / n - m * m
    }

    fun mean(g: IntArray): Double = if (g.isEmpty()) 0.0 else g.sumOf { it.toLong() }.toDouble() / g.size

    fun spread(g: IntArray): Double {
        val m = mean(g)
        return Math.sqrt(g.sumOf { (it - m) * (it - m) } / g.size.coerceAtLeast(1))
    }

    /** Redimensionne (moyenne par zones) une image grise. */
    fun resize(g: IntArray, w: Int, h: Int, nw: Int, nh: Int): IntArray {
        val out = IntArray(nw * nh)
        for (y in 0 until nh) for (x in 0 until nw) {
            val x0 = x * w / nw; val x1 = maxOf(x0 + 1, (x + 1) * w / nw)
            val y0 = y * h / nh; val y1 = maxOf(y0 + 1, (y + 1) * h / nh)
            var s = 0L; var c = 0
            for (yy in y0 until y1) for (xx in x0 until x1) { s += g[yy * w + xx]; c++ }
            out[y * nw + x] = (s / c).toInt()
        }
        return out
    }

    /** Empreinte complète d'une image grise w×h. */
    fun measure(item: FileItem, g: IntArray, w: Int, h: Int): PhotoInfo =
        PhotoInfo(item, dHash(resize(g, w, h, 9, 8)), sharpness(g, w, h), mean(g))

    /**
     * Séries : photos prises à moins de [window] d'écart et dont les empreintes diffèrent de [maxDist] bits au plus.
     */
    fun similar(photos: List<PhotoInfo>, maxDist: Int = 10, window: Long = 2 * 3600_000L): List<List<PhotoInfo>> {
        val p = photos.sortedBy { it.item.modified }
        val parent = IntArray(p.size) { it }
        fun find(i: Int): Int { var x = i; while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }; return x }
        for (i in p.indices) {
            var j = i + 1
            while (j < p.size && p[j].item.modified - p[i].item.modified <= window) {
                if (distance(p[i].hash, p[j].hash) <= maxDist) parent[find(j)] = find(i)
                j++
            }
        }
        return p.indices.groupBy { find(it) }.values.filter { it.size > 1 }
            .map { ids -> ids.map { p[it] }.sortedByDescending { it.sharp } }
            .sortedByDescending { s -> s.drop(1).sumOf { it.item.size } }
    }

    /** Photos ratées : très sombres, presque unies, ou nettement plus floues que les autres. */
    fun bad(photos: List<PhotoInfo>): List<Pair<PhotoInfo, Flaw>> {
        if (photos.isEmpty()) return emptyList()
        val med = photos.map { it.sharp }.sorted()[photos.size / 2]
        val blurLimit = minOf(40.0, med * 0.15)
        return photos.mapNotNull { ph ->
            when {
                ph.bright < 14 -> ph to Flaw.Dark
                ph.sharp < 4 -> ph to Flaw.Flat
                ph.sharp < blurLimit -> ph to Flaw.Blurry
                else -> null
            }
        }.sortedBy { it.first.sharp }
    }
}

/** Mémoire des empreintes déjà calculées (une nouvelle analyse ne recalcule que les nouvelles photos). */
class PhotoCache(private val file: File) {
    private val map = HashMap<String, Triple<Long, Double, Double>>()

    init {
        runCatching {
            if (file.exists()) file.forEachLine { l ->
                val p = l.split('\t')
                if (p.size == 4) map[p[0]] = Triple(p[1].toLong(), p[2].toDouble(), p[3].toDouble())
            }
        }
    }

    private fun key(f: FileItem) = "${f.path}|${f.size}|${f.modified}"

    fun get(f: FileItem): PhotoInfo? = map[key(f)]?.let { PhotoInfo(f, it.first, it.second, it.third) }

    fun save(all: List<PhotoInfo>) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(all.joinToString("") { "${key(it.item)}\t${it.hash}\t${it.sharp}\t${it.bright}\n" })
        }
    }
}

object Photos {
    /** Photos concernées : appareil photo et images enregistrées, hors miniatures, corbeilles et captures. */
    fun candidates(scan: ScanResult): List<FileItem> = scan.files.filter {
        it.cat == Cat.Images && it.size >= 50 * 1024 && !ScanResult.isJunk(it.path) && !ScanResult.isTrash(it.path) &&
            !ScanResult.isScreen(it.path) && !it.name.startsWith(".") &&
            (ScanResult.inDir(it.path, "DCIM") || ScanResult.inDir(it.path, "Pictures"))
    }

    fun analyse(
        files: List<FileItem>,
        cache: PhotoCache,
        decode: (FileItem) -> PhotoInfo?,
        threads: Int = 4,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): PhotoResult {
        val out = java.util.concurrent.ConcurrentLinkedQueue<PhotoInfo>()
        val done = java.util.concurrent.atomic.AtomicInteger()
        val pool = java.util.concurrent.Executors.newFixedThreadPool(threads)
        try {
            files.map { f ->
                pool.submit {
                    val info = cache.get(f) ?: runCatching { decode(f) }.getOrNull()
                    if (info != null) out += info
                    val n = done.incrementAndGet()
                    if (n % 25 == 0 || n == files.size) onProgress(n, files.size)
                }
            }.forEach { it.get() }
        } finally { pool.shutdown() }
        val all = out.toList()
        cache.save(all)
        val camera = all.filter { ScanResult.inDir(it.item.path, "DCIM") }
        return PhotoResult(all, PhotoMath.similar(all), PhotoMath.bad(camera))
    }
}
