package com.jodmdia.autofontmaker.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Titik kontur. onCurve = false berarti titik kendali kurva kuadratik (gaya TrueType). */
data class CurvePoint(val x: Double, val y: Double, val onCurve: Boolean)

/** Satu jalur tertutup. Koordinat piksel, sumbu y ke bawah. */
data class Contour(val points: List<CurvePoint>) {
    /** Luas bertanda dari poligon titik-titiknya (perkiraan kasar, cukup untuk arah). */
    fun signedArea(): Double {
        var a = 0.0
        for (i in points.indices) {
            val p = points[i]; val q = points[(i + 1) % points.size]
            a += p.x * q.y - q.x * p.y
        }
        return a / 2
    }
}

data class TraceSettings(
    /** 0 = kaku/tajam, 1 = normal, 2 = sangat halus. */
    val smoothing: Float = 1f,
)

/**
 * Pelacak vektor buatan sendiri (bukan turunan potrace):
 * 1) ikuti tepi piksel menjadi jalur tertutup, 2) ambil titik tengah tiap sisi piksel
 * supaya tangga piksel hilang, 3) sederhanakan dengan Douglas-Peucker,
 * 4) tentukan sudut tajam vs lengkung, 5) jadikan kurva kuadratik.
 *
 * Arah hasil: dalam koordinat layar (y ke bawah), kontur luar berlawanan arah jarum jam
 * dan lubang searah jarum jam. Setelah sumbu y dibalik (koordinat font) kontur luar
 * menjadi searah jarum jam, sesuai aturan TrueType.
 */
object Tracer {
    private val DX = intArrayOf(1, 0, -1, 0)
    private val DY = intArrayOf(0, 1, 0, -1)
    private const val RIGHT = 0
    private const val DOWN = 1
    private const val LEFT = 2
    private const val UP = 3

    /** Jalur tepi piksel mentah (titik sudut piksel, bilangan bulat). */
    fun pixelLoops(mask: BitMask): List<List<IntArray>> {
        val w = mask.width; val h = mask.height
        val vw = w + 1
        // out[v*4 + dir] = ada sisi keluar dari titik v ke arah dir
        val out = BooleanArray(vw * (h + 1) * 4)
        fun v(x: Int, y: Int) = y * vw + x
        var edges = 0
        for (y in 0 until h) for (x in 0 until w) {
            if (!mask[x, y]) continue
            if (!mask[x, y - 1]) { out[v(x + 1, y) * 4 + LEFT] = true; edges++ }
            if (!mask[x - 1, y]) { out[v(x, y) * 4 + DOWN] = true; edges++ }
            if (!mask[x, y + 1]) { out[v(x, y + 1) * 4 + RIGHT] = true; edges++ }
            if (!mask[x + 1, y]) { out[v(x + 1, y + 1) * 4 + UP] = true; edges++ }
        }
        val loops = ArrayList<List<IntArray>>()
        if (edges == 0) return loops
        for (start in 0 until out.size) {
            if (!out[start]) continue
            val loop = ArrayList<IntArray>()
            var vert = start / 4
            var dir = start % 4
            while (true) {
                out[vert * 4 + dir] = false
                loop += intArrayOf(vert % vw, vert / vw)
                val nx = vert % vw + DX[dir]; val ny = vert / vw + DY[dir]
                vert = v(nx, ny)
                // Utamakan belok kanan (tinta di kiri) -> tinta diagonal dianggap tersambung (8-tetangga).
                val right = (dir + 1) % 4; val left = (dir + 3) % 4
                dir = when {
                    out[vert * 4 + right] -> right
                    out[vert * 4 + dir] -> dir
                    out[vert * 4 + left] -> left
                    else -> -1
                }
                if (dir < 0) break
            }
            if (loop.size >= 4) loops += loop
        }
        return loops
    }

    fun trace(mask: BitMask, settings: TraceSettings = TraceSettings()): List<Contour> {
        val bounds = mask.inkBounds() ?: return emptyList()
        val size = max(bounds.width, bounds.height).toDouble()
        val s = settings.smoothing.toDouble().coerceIn(0.0, 2.0)
        val unit = max(1.0, size / 220.0)
        val fit = CurveFitter(
            tolerance = unit * (0.35 + 0.4 * s),
            cornerAngle = 52.0 + 18.0 * s,
            cornerSpan = max(3, (size * 0.022).roundToInt()),
            smoothPasses = (unit * (1.0 + 2.5 * s)).roundToInt().coerceAtLeast(1),
            quadTolerance = unit * 0.2,
        )
        val result = ArrayList<Contour>()
        for (loop in pixelLoops(mask)) {
            val n = loop.size
            // Titik tengah sisi piksel: tangga piksel menjadi garis 45 derajat.
            val pts = Array(n) { i ->
                val a = loop[i]; val b = loop[(i + 1) % n]
                doubleArrayOf((a[0] + b[0]) / 2.0, (a[1] + b[1]) / 2.0)
            }
            if (abs(polyArea(pts)) < unit * unit * 3) continue
            val c = fit.fitClosed(pts)
            if (c.size >= 3) result += Contour(c)
        }
        return result
    }

    private fun polyArea(p: Array<DoubleArray>): Double {
        var a = 0.0
        for (i in p.indices) { val u = p[i]; val v = p[(i + 1) % p.size]; a += u[0] * v[1] - v[0] * u[1] }
        return a / 2
    }

    /** Titik-titik sampel di sepanjang kontur (untuk kotak pembatas yang akurat). */
    fun sample(points: List<CurvePoint>, steps: Int = 6): List<DoubleArray> {
        val n = points.size
        if (n == 0) return emptyList()
        val out = ArrayList<DoubleArray>()
        fun mid(a: CurvePoint, b: CurvePoint) = CurvePoint((a.x + b.x) / 2, (a.y + b.y) / 2, true)
        // Mulai dari titik on-curve (atau titik tengah tersirat).
        val start = points.indexOfFirst { it.onCurve }
        val seq = if (start >= 0) (0..n).map { points[(start + it) % n] }
        else listOf(mid(points[0], points[1])) + (1..n).map { points[it % n] } + listOf(mid(points[0], points[1]))
        var cur = seq[0]
        out += doubleArrayOf(cur.x, cur.y)
        var i = 1
        while (i < seq.size) {
            val q = seq[i]
            if (q.onCurve) { out += doubleArrayOf(q.x, q.y); cur = q; i++; continue }
            val nx = seq.getOrNull(i + 1) ?: seq[0]
            val end = if (nx.onCurve) nx else mid(q, nx)
            for (k in 1..steps) {
                val tt = k.toDouble() / steps
                out += doubleArrayOf(
                    (1 - tt) * (1 - tt) * cur.x + 2 * (1 - tt) * tt * q.x + tt * tt * end.x,
                    (1 - tt) * (1 - tt) * cur.y + 2 * (1 - tt) * tt * q.y + tt * tt * end.y,
                )
            }
            cur = end
            i += if (nx.onCurve) 2 else 1
        }
        return out
    }

}
