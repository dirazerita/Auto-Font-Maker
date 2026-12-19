package com.jodmdia.autofontmaker.core

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pencocokan kurva untuk jalur tertutup hasil lacak piksel.
 *
 * Langkah: cari sudut tajam, haluskan titik di antara sudut, cocokkan kurva Bezier kubik
 * dengan metode kuadrat terkecil (algoritme umum dari "Graphics Gems", Schneider 1990),
 * lalu ubah tiap kubik menjadi satu atau beberapa kuadratik supaya cocok untuk TrueType.
 */
internal class CurveFitter(
    private val tolerance: Double,
    private val cornerAngle: Double,
    private val cornerSpan: Int,
    private val smoothPasses: Int,
    private val quadTolerance: Double,
) {
    private class V(val x: Double, val y: Double) {
        operator fun plus(o: V) = V(x + o.x, y + o.y)
        operator fun minus(o: V) = V(x - o.x, y - o.y)
        operator fun times(k: Double) = V(x * k, y * k)
        operator fun unaryMinus() = V(-x, -y)
        fun dot(o: V) = x * o.x + y * o.y
        fun len() = sqrt(x * x + y * y)
        fun norm(): V { val l = len(); return if (l < 1e-12) V(0.0, 0.0) else V(x / l, y / l) }
        fun d2(o: V) = (x - o.x) * (x - o.x) + (y - o.y) * (y - o.y)
    }

    private sealed interface Seg
    private class Line(val end: V) : Seg
    private class Cubic(val p0: V, val c1: V, val c2: V, val p3: V) : Seg

    fun fitClosed(input: Array<DoubleArray>): List<CurvePoint> {
        val n = input.size
        if (n < 4) return input.map { CurvePoint(it[0], it[1], true) }
        val p = Array(n) { V(input[it][0], input[it][1]) }
        fun at(i: Int) = p[((i % n) + n) % n]

        // 1) Sudut tajam.
        val k = min(cornerSpan, n / 4).coerceAtLeast(1)
        val angle = DoubleArray(n) { i -> turn(at(i - k), at(i), at(i + k)) }
        val corners = ArrayList<Int>()
        for (i in 0 until n) {
            if (angle[i] <= cornerAngle) continue
            var isMax = true
            for (j in -k..k) {
                if (j == 0) continue
                val o = ((i + j) % n + n) % n
                if (angle[o] > angle[i] || (angle[o] == angle[i] && o < i)) { isMax = false; break }
            }
            if (isMax) corners += i
        }
        // Pertajam posisi sudut: titik potong garis masuk dan garis keluar.
        val sharp = p.copyOf()
        for (i in corners) {
            val a0 = at(i - k); val a1 = at(i - max(1, k / 3))
            val b0 = at(i + max(1, k / 3)); val b1 = at(i + k)
            intersect(a0, a1, b0, b1)?.let { if (it.d2(p[i]) <= 4.0 * max(1.0, tolerance * tolerance)) sharp[i] = it }
        }

        // 2) Penghalusan [1 2 1]/4, sudut tetap di tempat.
        val isCorner = BooleanArray(n).also { arr -> corners.forEach { arr[it] = true } }
        var cur = sharp
        repeat(smoothPasses) {
            val next = cur.copyOf()
            for (i in 0 until n) {
                if (isCorner[i]) continue
                val a = cur[(i - 1 + n) % n]; val b = cur[i]; val c = cur[(i + 1) % n]
                next[i] = V((a.x + 2 * b.x + c.x) / 4, (a.y + 2 * b.y + c.y) / 4)
            }
            cur = next
        }
        val q = cur

        // 3) Titik jangkar: sudut, plus titik bantu supaya jalur tanpa sudut tetap bisa dipecah.
        val anchors = corners.toMutableList()
        if (anchors.isEmpty()) anchors += listOf(0, n / 4, n / 2, 3 * n / 4)
        else if (anchors.size == 1) anchors += (anchors[0] + n / 2) % n
        anchors.sort()
        val anchorIsCorner = anchors.map { isCorner[it] }

        // Garis singgung dari jendela lebar supaya tidak terpengaruh tangga piksel.
        fun centerTangent(i: Int): V = (q[(i + k) % n] - q[((i - k) % n + n) % n]).norm()

        val segs = ArrayList<Seg>()
        for (ai in anchors.indices) {
            val a = anchors[ai]
            val b = anchors[(ai + 1) % anchors.size]
            val len = ((b - a) % n + n) % n
            val run = (0..(if (len == 0) n else len)).map { q[(a + it) % n] }
            if (run.size <= 2) { segs += Line(run.last()); continue }
            val m = min(k, run.size - 1)
            val t1 = if (anchorIsCorner[ai]) (run[m] - run[0]).norm() else centerTangent(a)
            val t2 = if (anchorIsCorner[(ai + 1) % anchors.size]) (run[run.size - 1 - m] - run.last()).norm() else -centerTangent(b)
            if (maxChordDist(run) <= tolerance) { segs += Line(run.last()); continue }
            val out = ArrayList<Cubic>()
            fitCubic(run, 0, run.size - 1, t1, t2, out, 0)
            segs += out
        }

        // 4) Keluarkan titik gaya TrueType.
        val pts = ArrayList<CurvePoint>()
        val start = q[anchors[0]]
        pts += CurvePoint(start.x, start.y, true)
        for (sg in segs) when (sg) {
            is Line -> pts += CurvePoint(sg.end.x, sg.end.y, true)
            is Cubic -> for ((ctrl, end) in toQuadratics(sg)) {
                pts += CurvePoint(ctrl.x, ctrl.y, false)
                pts += CurvePoint(end.x, end.y, true)
            }
        }
        // Titik terakhir sama dengan titik awal.
        val last = pts.last()
        if (abs(last.x - start.x) < 1e-6 && abs(last.y - start.y) < 1e-6 && last.onCurve) pts.removeAt(pts.size - 1)
        return pts
    }

    private fun turn(a: V, b: V, c: V): Double {
        val u = b - a; val v = c - b
        val lu = u.len(); val lv = v.len()
        if (lu < 1e-9 || lv < 1e-9) return 0.0
        return Math.toDegrees(acos((u.dot(v) / (lu * lv)).coerceIn(-1.0, 1.0)))
    }

    private fun intersect(a0: V, a1: V, b0: V, b1: V): V? {
        val r = a1 - a0; val s = b1 - b0
        val den = r.x * s.y - r.y * s.x
        if (abs(den) < 1e-9) return null
        val t = ((b0.x - a0.x) * s.y - (b0.y - a0.y) * s.x) / den
        return a0 + r * t
    }

    private fun maxChordDist(run: List<V>): Double {
        val a = run.first(); val b = run.last()
        val d = b - a; val l = d.len()
        var m = 0.0
        for (p in run) {
            val v = p - a
            val dist = if (l < 1e-9) v.len() else abs(v.x * d.y - v.y * d.x) / l
            m = max(m, dist)
        }
        return m
    }

    // ------------------------------------------------------------ Bezier kubik

    private fun bez(b: Cubic, t: Double): V {
        val mt = 1 - t
        return b.p0 * (mt * mt * mt) + b.c1 * (3 * mt * mt * t) + b.c2 * (3 * mt * t * t) + b.p3 * (t * t * t)
    }

    private fun fitCubic(d: List<V>, first: Int, last: Int, t1: V, t2: V, out: MutableList<Cubic>, depth: Int) {
        val dist = (d[last] - d[first]).len()
        if (last - first < 2 || depth > 14) {
            out += Cubic(d[first], d[first] + t1 * (dist / 3), d[last] + t2 * (dist / 3), d[last]); return
        }
        var u = chordParams(d, first, last)
        var b = generate(d, first, last, u, t1, t2)
        var (err, split) = maxError(d, first, last, b, u)
        val tol2 = tolerance * tolerance
        if (err < tol2) { out += b; return }
        if (err < tol2 * 16) {
            repeat(5) {
                u = reparam(d, first, last, u, b)
                b = generate(d, first, last, u, t1, t2)
                val e = maxError(d, first, last, b, u)
                err = e.first; split = e.second
                if (err < tol2) { out += b; return }
            }
        }
        split = split.coerceIn(first + 1, last - 1)
        val w = min(3, min(split - first, last - split))
        var center = (d[split - w] - d[split + w]).norm()
        if (center.len() < 1e-9) center = (d[split - 1] - d[split]).norm()
        fitCubic(d, first, split, t1, center, out, depth + 1)
        fitCubic(d, split, last, -center, t2, out, depth + 1)
    }

    private fun chordParams(d: List<V>, first: Int, last: Int): DoubleArray {
        val u = DoubleArray(last - first + 1)
        for (i in first + 1..last) u[i - first] = u[i - first - 1] + (d[i] - d[i - 1]).len()
        val total = u.last()
        if (total > 0) for (i in u.indices) u[i] /= total
        return u
    }

    private fun generate(d: List<V>, first: Int, last: Int, u: DoubleArray, t1: V, t2: V): Cubic {
        var c00 = 0.0; var c01 = 0.0; var c11 = 0.0; var x0 = 0.0; var x1 = 0.0
        val p0 = d[first]; val p3 = d[last]
        for (i in u.indices) {
            val t = u[i]; val mt = 1 - t
            val b0 = mt * mt * mt; val b1 = 3 * mt * mt * t; val b2 = 3 * mt * t * t; val b3 = t * t * t
            val a0 = t1 * b1; val a1 = t2 * b2
            c00 += a0.dot(a0); c01 += a0.dot(a1); c11 += a1.dot(a1)
            val tmp = d[first + i] - (p0 * (b0 + b1) + p3 * (b2 + b3))
            x0 += a0.dot(tmp); x1 += a1.dot(tmp)
        }
        val det = c00 * c11 - c01 * c01
        var al = if (abs(det) < 1e-12) 0.0 else (x0 * c11 - x1 * c01) / det
        var ar = if (abs(det) < 1e-12) 0.0 else (c00 * x1 - c01 * x0) / det
        val segLen = (p3 - p0).len()
        val eps = 1e-6 * segLen
        if (al < eps || ar < eps || al > segLen * 2.5 || ar > segLen * 2.5) { al = segLen / 3; ar = segLen / 3 }
        return Cubic(p0, p0 + t1 * al, p3 + t2 * ar, p3)
    }

    private fun maxError(d: List<V>, first: Int, last: Int, b: Cubic, u: DoubleArray): Pair<Double, Int> {
        var maxD = 0.0; var split = (first + last) / 2
        for (i in first + 1 until last) {
            val e = bez(b, u[i - first]).d2(d[i])
            if (e >= maxD) { maxD = e; split = i }
        }
        return maxD to split
    }

    private fun reparam(d: List<V>, first: Int, last: Int, u: DoubleArray, b: Cubic): DoubleArray {
        val d1 = arrayOf((b.c1 - b.p0) * 3.0, (b.c2 - b.c1) * 3.0, (b.p3 - b.c2) * 3.0)
        val d2 = arrayOf((d1[1] - d1[0]) * 2.0, (d1[2] - d1[1]) * 2.0)
        return DoubleArray(u.size) { i ->
            val t = u[i]; val mt = 1 - t
            val qv = bez(b, t)
            val q1 = d1[0] * (mt * mt) + d1[1] * (2 * mt * t) + d1[2] * (t * t)
            val q2 = d2[0] * mt + d2[1] * t
            val diff = qv - d[first + i]
            val num = diff.dot(q1)
            val den = q1.dot(q1) + diff.dot(q2)
            if (abs(den) < 1e-12) t else (t - num / den).coerceIn(0.0, 1.0)
        }
    }

    // ------------------------------------------------------------ kubik -> kuadratik

    private fun split(b: Cubic, t: Double): Pair<Cubic, Cubic> {
        fun lerp(a: V, c: V) = a + (c - a) * t
        val ab = lerp(b.p0, b.c1); val bc = lerp(b.c1, b.c2); val cd = lerp(b.c2, b.p3)
        val abc = lerp(ab, bc); val bcd = lerp(bc, cd); val m = lerp(abc, bcd)
        return Cubic(b.p0, ab, abc, m) to Cubic(m, bcd, cd, b.p3)
    }

    /**
     * Titik kendali kuadratik untuk satu potongan kubik. Diutamakan titik potong kedua garis
     * singgung ujung, supaya sambungan antarkurva tetap mulus (tanpa tekukan).
     */
    private fun quadControl(c: Cubic): V {
        val approx = (c.c1 + c.c2) * 0.75 - (c.p0 + c.p3) * 0.25
        val t0 = if ((c.c1 - c.p0).len() > 1e-9) c.c1 else c.c2
        val t3 = if ((c.p3 - c.c2).len() > 1e-9) c.c2 else c.c1
        val x = intersect(c.p0, t0, t3, c.p3) ?: return approx
        val chord = (c.p3 - c.p0).len()
        // Titik potong harus berada di depan kedua ujung dan tidak terlalu jauh.
        val ok = (x - c.p0).dot(t0 - c.p0) > 0 && (c.p3 - x).dot(c.p3 - t3) > 0 && x.d2(approx) <= chord * chord * 0.25
        return if (ok) x else approx
    }

    private fun toQuadratics(b: Cubic): List<Pair<V, V>> {
        for (pieces in 1..8) {
            val parts = ArrayList<Cubic>()
            var rest = b
            for (k in pieces downTo 2) {
                val (l, r) = split(rest, 1.0 / k)
                parts += l; rest = r
            }
            parts += rest
            var ok = true
            val res = ArrayList<Pair<V, V>>()
            for (c in parts) {
                val ctrl = quadControl(c)
                for (t in doubleArrayOf(0.2, 0.4, 0.5, 0.6, 0.8)) {
                    val mt = 1 - t
                    val qp = c.p0 * (mt * mt) + ctrl * (2 * mt * t) + c.p3 * (t * t)
                    if (qp.d2(bez(c, t)) > quadTolerance * quadTolerance) { ok = false; break }
                }
                if (!ok) break
                res += ctrl to c.p3
            }
            if (ok) return res
        }
        // Terlalu rumit: pecah 8 dan terima saja.
        val res = ArrayList<Pair<V, V>>()
        var rest = b
        for (k in 8 downTo 1) {
            val (l, r) = if (k > 1) split(rest, 1.0 / k) else rest to rest
            res += quadControl(l) to l.p3
            rest = r
        }
        return res
    }
}
