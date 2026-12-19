package com.jodmdia.autofontmaker.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pengaturan konversi gambar ke hitam-putih. */
data class ImageSettings(
    /** Faktor skala resolusi sebelum diproses (0.25..4). */
    val scale: Float = 1f,
    /** Ambang batas manual 0..255; null = otomatis (Otsu). */
    val threshold: Int? = null,
    /** Balik warna hasil hitam-putih. */
    val invert: Boolean = false,
    /** Deteksi otomatis gambar dengan tulisan terang di latar gelap. */
    val autoInvert: Boolean = true,
    /** Batas ukuran sisi terpanjang setelah diskala, supaya memori tetap aman. */
    val maxSide: Int = 4200,
)

class ProcessedImage(
    val mask: BitMask,
    val threshold: Int,
    val inverted: Boolean,
    /** Faktor skala yang benar-benar dipakai (bisa lebih kecil dari permintaan karena batas ukuran). */
    val scale: Float,
)

object Binarizer {
    /** Ambang batas Otsu dari histogram abu-abu. */
    fun otsu(gray: GrayImage): Int {
        val hist = IntArray(256)
        for (v in gray.v) hist[v.roundToInt().coerceIn(0, 255)]++
        val total = gray.v.size.toDouble()
        var sumAll = 0.0
        for (i in 0..255) sumAll += i * hist[i].toDouble()
        var sumB = 0.0; var wB = 0.0; var best = -1.0; var bestT = 128
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0.0) continue
            val wF = total - wB
            if (wF == 0.0) break
            sumB += t * hist[t].toDouble()
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val between = wB * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; bestT = t }
        }
        return bestT + 1
    }

    fun binarize(gray: GrayImage, threshold: Int): BitMask =
        BitMask(gray.width, gray.height, BooleanArray(gray.v.size) { gray.v[it] < threshold })

    /** Hapus area tinta raksasa yang menyentuh tepi (bingkai/latar foto). */
    fun removeFrame(mask: BitMask): BitMask {
        val lab = Components.label(mask, ink = true)
        val frame = BooleanArray(lab.components.size) {
            val c = lab.components[it]
            c.touchesBorder && (c.bounds.width > mask.width * 0.6f || c.bounds.height > mask.height * 0.6f)
        }
        if (frame.none { it }) return mask
        val out = mask.copy()
        for (i in out.bits.indices) { val id = lab.labels[i]; if (id >= 0 && frame[id]) out.bits[i] = false }
        return out
    }

    /** Luas komponen tinta terbesar dibanding luas gambar. */
    fun largestFraction(mask: BitMask): Float {
        val c = Components.label(mask, ink = true).components
        return (c.maxOfOrNull { it.area } ?: 0).toFloat() / (mask.width * mask.height)
    }

    /** Jumlah komponen yang ukurannya wajar untuk sebuah huruf. */
    fun letterLikeCount(mask: BitMask): Int =
        Components.label(mask, ink = true).components.count {
            it.area >= 6 && it.bounds.width < mask.width / 2 && it.bounds.height < mask.height / 2
        }

    fun process(image: RasterImage, s: ImageSettings): ProcessedImage {
        var gray = GrayImage.from(image)
        var scale = s.scale.coerceIn(0.1f, 6f)
        val longest = max(image.width, image.height)
        if (longest * scale > s.maxSide) scale = s.maxSide.toFloat() / longest
        gray = gray.scaled(scale)
        val t = s.threshold ?: otsu(gray)
        val raw = binarize(gray, t)
        val normal = removeFrame(raw)
        var inverted = false
        var mask = normal
        if (s.autoInvert) {
            // Pilih versi yang menghasilkan lebih banyak bentuk seukuran huruf
            // (tulisan gelap di kertas terang, atau tulisan terang di latar gelap).
            val alt = removeFrame(raw.inverted())
            // Kalau salah satu versi punya "tinta" raksasa, itu sebenarnya kertas: pilih versi lainnya.
            val normalIsPaper = largestFraction(normal) > 0.25f
            val altIsPaper = largestFraction(alt) > 0.25f
            val useAlt = when {
                normalIsPaper && !altIsPaper -> true
                altIsPaper && !normalIsPaper -> false
                else -> letterLikeCount(alt) > letterLikeCount(normal)
            }
            if (useAlt) { mask = alt; inverted = true }
        }
        if (s.invert) {
            mask = if (inverted) normal else removeFrame(raw.inverted())
            inverted = !inverted
        }
        return ProcessedImage(mask, t, inverted, scale)
    }
}

/** Kotak karakter hasil deteksi (koordinat piksel gambar yang sudah diproses). */
data class DetectedBox(val rect: IRect, val line: Int)

object Segmenter {
    /**
     * Cari kotak tiap karakter, urut seperti membaca (baris atas ke bawah, kiri ke kanan).
     * Potongan kecil (titik i/j, tanda baca) digabung ke karakter terdekat di atas/bawahnya.
     * [cleanup] 0..10: makin besar makin banyak bintik kecil yang dibuang.
     */
    fun detect(mask: BitMask, cleanup: Float = 2f): List<DetectedBox> {
        val lab = Components.label(mask, ink = true)
        var comps = lab.components.filter { it.area >= 3 }
        if (comps.isEmpty()) return emptyList()
        // Ukuran acuan dari komponen yang cukup besar, supaya bintik noise tidak ikut menentukan.
        val maxArea = comps.maxOf { it.area }
        val big = comps.filter { it.area >= max(9f, maxArea * 0.01f) }
        val medH = median(big.ifEmpty { comps }.map { it.bounds.height.toFloat() })
        val minArea = max(3f, (cleanup * 0.04f * medH).let { it * it }).toInt()
        comps = comps.filter { it.area >= minArea }
        if (comps.isEmpty()) return emptyList()
        val medH2 = median(comps.map { it.bounds.height.toFloat() })

        // Kelompokkan potongan kecil ke potongan besar terdekat.
        val groups = comps.map { it.bounds }.toMutableList()
        val alive = BooleanArray(groups.size) { true }
        val order = comps.indices.sortedBy { comps[it].area }
        // Bentuk yang seluruhnya berada di dalam bentuk lain (mis. garis dalam huruf bergaya outline) digabung.
        for (i in order) {
            val a = groups[i]
            val host = groups.indices.filter { j ->
                j != i && alive[j] && comps[j].area > comps[i].area &&
                    a.left >= groups[j].left - 1 && a.right <= groups[j].right + 1 && a.top >= groups[j].top - 1 && a.bottom <= groups[j].bottom + 1
            }.minByOrNull { groups[it].area }
            if (host != null) { groups[host] = groups[host].union(a); alive[i] = false }
        }
        for (i in order) {
            if (!alive[i]) continue
            val a = groups[i]
            if (a.height >= medH2 * 0.55f) continue
            var best = -1; var bestGap = Int.MAX_VALUE
            for (j in groups.indices) {
                if (j == i || !alive[j]) continue
                val b = groups[j]
                val minW = min(a.width, b.width).coerceAtLeast(1)
                if (a.xOverlap(b) < 0.4f * minW) continue
                val gap = a.yGap(b)
                if (gap > medH2 * 0.5f) continue
                if (gap < bestGap) { bestGap = gap; best = j }
            }
            if (best >= 0) {
                groups[best] = groups[best].union(a)
                alive[i] = false
            }
        }
        val boxes = groups.filterIndexed { i, _ -> alive[i] }

        // Kelompokkan ke baris.
        data class Line(var top: Int, var bottom: Int, val items: MutableList<IRect>)
        val lines = ArrayList<Line>()
        val tall = boxes.filter { it.height >= medH2 * 0.55f }
        for (b in tall.sortedBy { it.top }) {
            val line = lines.firstOrNull { b.centerY >= it.top && b.centerY <= it.bottom }
            if (line == null) lines += Line(b.top, b.bottom, mutableListOf(b))
            else line.items += b
        }
        // Batas baris dari median, supaya satu huruf tinggi tidak melebarkan baris.
        for (l in lines) {
            l.top = median(l.items.map { it.top.toFloat() }).toInt()
            l.bottom = median(l.items.map { it.bottom.toFloat() }).toInt()
        }
        for (b in boxes) {
            if (b.height >= medH2 * 0.55f) continue
            val line = lines.minByOrNull { l ->
                when {
                    b.centerY < l.top -> l.top - b.centerY
                    b.centerY > l.bottom -> b.centerY - l.bottom
                    else -> 0f
                }
            }
            if (line == null) lines += Line(b.top, b.bottom, mutableListOf(b)) else line.items += b
        }
        lines.sortBy { it.top }
        val pad = max(1, (medH2 * 0.03f).roundToInt())
        val result = ArrayList<DetectedBox>()
        lines.forEachIndexed { li, l ->
            for (b in l.items.sortedBy { it.left }) {
                result += DetectedBox(b.inflate(pad).clamp(mask.width, mask.height), li)
            }
        }
        return result
    }
}
