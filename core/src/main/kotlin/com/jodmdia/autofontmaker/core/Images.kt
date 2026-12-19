package com.jodmdia.autofontmaker.core

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Kotak integer dengan batas kanan/bawah eksklusif. */
data class IRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val area: Int get() = width * height
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val isEmpty: Boolean get() = width <= 0 || height <= 0

    fun union(o: IRect) = IRect(min(left, o.left), min(top, o.top), max(right, o.right), max(bottom, o.bottom))
    fun inflate(d: Int) = IRect(left - d, top - d, right + d, bottom + d)
    fun clamp(w: Int, h: Int) = IRect(left.coerceIn(0, w), top.coerceIn(0, h), right.coerceIn(0, w), bottom.coerceIn(0, h))
    fun normalized() = IRect(min(left, right), min(top, bottom), max(left, right), max(top, bottom))
    fun contains(x: Float, y: Float) = x >= left && x < right && y >= top && y < bottom
    fun xOverlap(o: IRect) = max(0, min(right, o.right) - max(left, o.left))
    fun yOverlap(o: IRect) = max(0, min(bottom, o.bottom) - max(top, o.top))
    fun yGap(o: IRect) = max(0, max(top, o.top) - min(bottom, o.bottom))
}

/** Gambar ARGB mentah (hasil decode PNG/JPG/WEBP/SVG). */
class RasterImage(val width: Int, val height: Int, val argb: IntArray) {
    init {
        require(width > 0 && height > 0) { "Ukuran gambar tidak valid" }
        require(argb.size == width * height) { "Data piksel tidak cocok dengan ukuran" }
    }
}

/** Gambar abu-abu 0..255, nilai kecil = gelap. Transparansi dianggap putih. */
class GrayImage(val width: Int, val height: Int, val v: FloatArray) {
    operator fun get(x: Int, y: Int): Float = v[y * width + x]

    /** Ubah ukuran: bilinear untuk memperbesar, rata-rata area untuk memperkecil. */
    fun scaled(factor: Float): GrayImage {
        if (factor == 1f) return this
        val nw = max(1, (width * factor).toInt())
        val nh = max(1, (height * factor).toInt())
        val out = FloatArray(nw * nh)
        val sx = width.toFloat() / nw
        val sy = height.toFloat() / nh
        if (factor >= 1f) {
            for (y in 0 until nh) {
                val fy = ((y + 0.5f) * sy - 0.5f).coerceIn(0f, (height - 1).toFloat())
                val y0 = floor(fy).toInt(); val y1 = min(y0 + 1, height - 1); val ty = fy - y0
                for (x in 0 until nw) {
                    val fx = ((x + 0.5f) * sx - 0.5f).coerceIn(0f, (width - 1).toFloat())
                    val x0 = floor(fx).toInt(); val x1 = min(x0 + 1, width - 1); val tx = fx - x0
                    val a = this[x0, y0] * (1 - tx) + this[x1, y0] * tx
                    val b = this[x0, y1] * (1 - tx) + this[x1, y1] * tx
                    out[y * nw + x] = a * (1 - ty) + b * ty
                }
            }
        } else {
            for (y in 0 until nh) {
                val ys = (y * sy).toInt(); val ye = min(height, max(ys + 1, ((y + 1) * sy).toInt()))
                for (x in 0 until nw) {
                    val xs = (x * sx).toInt(); val xe = min(width, max(xs + 1, ((x + 1) * sx).toInt()))
                    var sum = 0f; var n = 0
                    for (yy in ys until ye) for (xx in xs until xe) { sum += v[yy * width + xx]; n++ }
                    out[y * nw + x] = sum / n
                }
            }
        }
        return GrayImage(nw, nh, out)
    }

    companion object {
        fun from(img: RasterImage): GrayImage {
            val out = FloatArray(img.width * img.height)
            for (i in out.indices) {
                val c = img.argb[i]
                val a = (c ushr 24 and 0xFF) / 255f
                val r = (c shr 16 and 0xFF).toFloat()
                val g = (c shr 8 and 0xFF).toFloat()
                val b = (c and 0xFF).toFloat()
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                out[i] = lum * a + 255f * (1 - a)
            }
            return GrayImage(img.width, img.height, out)
        }
    }
}

/** Bitmap hitam-putih. `true` = tinta (bagian huruf). */
class BitMask(val width: Int, val height: Int, val bits: BooleanArray = BooleanArray(width * height)) {
    operator fun get(x: Int, y: Int): Boolean =
        x in 0 until width && y in 0 until height && bits[y * width + x]

    operator fun set(x: Int, y: Int, value: Boolean) {
        bits[y * width + x] = value
    }

    fun count(): Int = bits.count { it }

    fun copy() = BitMask(width, height, bits.copyOf())

    fun inverted() = BitMask(width, height, BooleanArray(bits.size) { !bits[it] })

    /** Potong area [r] dan tambahkan bingkai kosong selebar [pad]. */
    fun crop(r: IRect, pad: Int = 0): BitMask {
        val w = r.width + pad * 2
        val h = r.height + pad * 2
        val out = BitMask(max(1, w), max(1, h))
        for (y in 0 until r.height) for (x in 0 until r.width) {
            if (this[r.left + x, r.top + y]) out[x + pad, y + pad] = true
        }
        return out
    }

    /** Kotak pembatas semua tinta, atau null kalau kosong. */
    fun inkBounds(): IRect? {
        var l = width; var t = height; var r = -1; var b = -1
        for (y in 0 until height) for (x in 0 until width) if (bits[y * width + x]) {
            if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y
        }
        return if (r < 0) null else IRect(l, t, r + 1, b + 1)
    }

    /** Menebalkan tinta sejauh [radius] piksel (jarak Euclid). */
    fun dilate(radius: Float): BitMask {
        if (radius <= 0f) return copy()
        val d = squaredDistanceTo(true)
        val r2 = radius * radius
        return BitMask(width, height, BooleanArray(bits.size) { d[it] <= r2 })
    }

    /** Menipiskan tinta sejauh [radius] piksel (jarak Euclid). */
    fun erode(radius: Float): BitMask {
        if (radius <= 0f) return copy()
        val d = squaredDistanceTo(false)
        val r2 = radius * radius
        return BitMask(width, height, BooleanArray(bits.size) { d[it] > r2 })
    }

    /**
     * Transformasi jarak Euclid kuadrat (Felzenszwalb & Huttenlocher):
     * jarak tiap piksel ke piksel terdekat yang nilainya [target].
     * Di luar gambar dianggap bukan tinta.
     */
    fun squaredDistanceTo(target: Boolean): FloatArray {
        // Di luar gambar dianggap bukan tinta (berguna saat menipiskan).
        val inf = 1e20
        val n = max(width, height) + 2
        val f = DoubleArray(n); val dOut = DoubleArray(n); val vIdx = IntArray(n); val z = DoubleArray(n + 1)
        val grid = DoubleArray(width * height) { if (bits[it] == target) 0.0 else inf }
        fun edt1d(len: Int) {
            var k = 0
            vIdx[0] = 0; z[0] = Double.NEGATIVE_INFINITY; z[1] = Double.POSITIVE_INFINITY
            for (q in 1 until len) {
                var p = vIdx[k]
                var s = ((f[q] + q.toDouble() * q) - (f[p] + p.toDouble() * p)) / (2.0 * q - 2.0 * p)
                while (s <= z[k]) {
                    k--
                    p = vIdx[k]
                    s = ((f[q] + q.toDouble() * q) - (f[p] + p.toDouble() * p)) / (2.0 * q - 2.0 * p)
                }
                k++
                vIdx[k] = q; z[k] = s; z[k + 1] = Double.POSITIVE_INFINITY
            }
            k = 0
            for (q in 0 until len) {
                while (z[k + 1] < q) k++
                val p = vIdx[k]
                dOut[q] = (q - p).toDouble() * (q - p) + f[p]
            }
        }
        val pad = if (target) 0 else 1
        // Kolom
        for (x in 0 until width) {
            val len = height + 2 * pad
            for (i in 0 until len) {
                val y = i - pad
                f[i] = if (y < 0 || y >= height) 0.0 else grid[y * width + x]
            }
            edt1d(len)
            for (y in 0 until height) grid[y * width + x] = dOut[y + pad]
        }
        // Baris
        for (y in 0 until height) {
            val len = width + 2 * pad
            for (i in 0 until len) {
                val x = i - pad
                f[i] = if (x < 0 || x >= width) 0.0 else grid[y * width + x]
            }
            edt1d(len)
            for (x in 0 until width) grid[y * width + x] = dOut[x + pad]
        }
        return FloatArray(grid.size) { grid[it].toFloat() }
    }

    companion object {
        fun parse(vararg rows: String): BitMask {
            val h = rows.size
            val w = rows.maxOf { it.length }
            val m = BitMask(w, h)
            rows.forEachIndexed { y, row -> row.forEachIndexed { x, c -> if (c == '#' || c == 'X') m[x, y] = true } }
            return m
        }
    }
}

/** Satu komponen tinta yang saling terhubung. */
data class Component(val id: Int, val bounds: IRect, val area: Int, val touchesBorder: Boolean)

class Labeling(val width: Int, val height: Int, val labels: IntArray, val components: List<Component>)

object Components {
    /**
     * Pelabelan komponen terhubung. [ink] = true: label piksel tinta (8-tetangga),
     * false: label area latar (4-tetangga, pasangan yang konsisten untuk lubang huruf).
     */
    fun label(mask: BitMask, ink: Boolean = true): Labeling {
        val w = mask.width; val h = mask.height
        val labels = IntArray(w * h) { -1 }
        val comps = ArrayList<Component>()
        val stack = IntArray(w * h)
        val eight = ink
        for (start in 0 until w * h) {
            if (labels[start] != -1 || mask.bits[start] != ink) continue
            val id = comps.size
            var sp = 0
            stack[sp++] = start
            labels[start] = id
            var l = w; var t = h; var r = -1; var b = -1; var area = 0; var border = false
            while (sp > 0) {
                val p = stack[--sp]
                val x = p % w; val y = p / w
                area++
                if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) border = true
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    if (!eight && dx != 0 && dy != 0) continue
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val q = ny * w + nx
                    if (labels[q] == -1 && mask.bits[q] == ink) {
                        labels[q] = id
                        stack[sp++] = q
                    }
                }
            }
            comps += Component(id, IRect(l, t, r + 1, b + 1), area, border)
        }
        return Labeling(w, h, labels, comps)
    }

    /** Hapus bintik tinta kecil dan tutup lubang kecil (perapian). */
    fun cleanup(mask: BitMask, minSpeckArea: Int, minHoleArea: Int): BitMask {
        val out = mask.copy()
        if (minSpeckArea > 0) {
            val lab = label(out, ink = true)
            val small = BooleanArray(lab.components.size) { lab.components[it].area < minSpeckArea }
            for (i in out.bits.indices) { val id = lab.labels[i]; if (id >= 0 && small[id]) out.bits[i] = false }
        }
        if (minHoleArea > 0) {
            val lab = label(out, ink = false)
            val fill = BooleanArray(lab.components.size) {
                val c = lab.components[it]; !c.touchesBorder && c.area < minHoleArea
            }
            for (i in out.bits.indices) { val id = lab.labels[i]; if (id >= 0 && fill[id]) out.bits[i] = true }
        }
        return out
    }
}

internal fun median(values: List<Float>): Float {
    if (values.isEmpty()) return 0f
    val s = values.sorted()
    return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2f
}

internal fun hypot2(x: Double, y: Double) = sqrt(x * x + y * y)
