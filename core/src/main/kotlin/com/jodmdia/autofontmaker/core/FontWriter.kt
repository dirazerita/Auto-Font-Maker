package com.jodmdia.autofontmaker.core

import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Penulis biner big-endian sederhana. */
internal class Bytes {
    private val out = ByteArrayOutputStream()
    val size: Int get() = out.size()
    fun u8(v: Int) = apply { out.write(v and 0xFF) }
    fun u16(v: Int) = apply { u8(v shr 8); u8(v) }
    fun i16(v: Int) = u16(v)
    fun u32(v: Long) = apply { u16((v shr 16).toInt()); u16(v.toInt()) }
    fun u32(v: Int) = u32(v.toLong() and 0xFFFFFFFFL)
    fun i64(v: Long) = apply { u32(v ushr 32); u32(v and 0xFFFFFFFFL) }
    fun tag(t: String) = apply { require(t.length == 4); t.forEach { u8(it.code) } }
    fun bytes(b: ByteArray) = apply { out.write(b) }
    fun pad4() = apply { while (size % 4 != 0) u8(0) }
    fun toByteArray(): ByteArray = out.toByteArray()
}

/** Penulis file font .TTF (kurva kuadratik, tabel glyf) dan .OTF (CFF, kurva kubik). */
object FontWriter {
    // Detik dari 1904-01-01 ke 1970-01-01.
    private const val MAC_EPOCH_OFFSET = 2082844800L

    fun writeTtf(font: FontData, timestampMillis: Long = System.currentTimeMillis()): ByteArray {
        val glyf = Bytes()
        val loca = ArrayList<Int>()
        var maxPoints = 0; var maxContours = 0
        for (g in font.glyphs) {
            loca += glyf.size
            if (g.contours.isNotEmpty()) {
                glyf.bytes(encodeSimpleGlyph(g))
                glyf.pad4()
                maxPoints = max(maxPoints, g.contours.sumOf { it.size })
                maxContours = max(maxContours, g.contours.size)
            }
        }
        loca += glyf.size
        val locaB = Bytes().apply { loca.forEach { u32(it) } }
        val maxp = Bytes().apply {
            u32(0x00010000); u16(font.glyphs.size); u16(maxPoints); u16(maxContours)
            u16(0); u16(0); u16(2); u16(0); u16(0); u16(0); u16(0); u16(0); u16(0); u16(0); u16(0)
        }
        val metrics = glyphMetrics(font) { it.pointBounds() }
        val tables = sortedMapOf(
            "OS/2" to os2(font, metrics),
            "cmap" to cmap(font),
            "glyf" to glyf.toByteArray(),
            "head" to head(font, metrics, indexToLocLong = true, timestampMillis),
            "hhea" to hhea(font, metrics),
            "hmtx" to hmtx(font, metrics),
            "loca" to locaB.toByteArray(),
            "maxp" to maxp.toByteArray(),
            "name" to name(font),
            "post" to post(font, withNames = true),
        )
        return assemble(0x00010000, tables)
    }

    fun writeOtf(font: FontData, timestampMillis: Long = System.currentTimeMillis()): ByteArray {
        val metrics = glyphMetrics(font) { curveBounds(it) }
        val maxp = Bytes().apply { u32(0x00005000); u16(font.glyphs.size) }
        val tables = sortedMapOf(
            "CFF " to CffWriter.write(font, metrics),
            "OS/2" to os2(font, metrics),
            "cmap" to cmap(font),
            "head" to head(font, metrics, indexToLocLong = false, timestampMillis),
            "hhea" to hhea(font, metrics),
            "hmtx" to hmtx(font, metrics),
            "maxp" to maxp.toByteArray(),
            "name" to name(font),
            "post" to post(font, withNames = false),
        )
        return assemble(0x4F54544F, tables) // 'OTTO'
    }

    // ---------------------------------------------------------------- metrik

    internal class Metrics(
        /** Per glif: xMin, yMin, xMax, yMax, atau null kalau kosong. */
        val bounds: List<IntArray?>,
    ) {
        val xMin = bounds.filterNotNull().minOfOrNull { it[0] } ?: 0
        val yMin = bounds.filterNotNull().minOfOrNull { it[1] } ?: 0
        val xMax = bounds.filterNotNull().maxOfOrNull { it[2] } ?: 0
        val yMax = bounds.filterNotNull().maxOfOrNull { it[3] } ?: 0
        fun lsb(i: Int) = bounds[i]?.get(0) ?: 0
    }

    private fun glyphMetrics(font: FontData, f: (FontGlyph) -> IntArray?) = Metrics(font.glyphs.map(f))

    /** Kotak pembatas sebenarnya dari kurva kuadratik (dipakai CFF). */
    internal fun curveBounds(g: FontGlyph): IntArray? {
        if (g.contours.isEmpty()) return null
        var x0 = Double.MAX_VALUE; var y0 = Double.MAX_VALUE; var x1 = -Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
        fun add(x: Double, y: Double) { x0 = min(x0, x); y0 = min(y0, y); x1 = max(x1, x); y1 = max(y1, y) }
        for (seg in g.contours.flatMap { quadSegments(it) }) {
            add(seg.x0, seg.y0); add(seg.x2, seg.y2)
            if (seg.isCurve) {
                for (axis in 0..1) {
                    val a = if (axis == 0) seg.x0 else seg.y0
                    val b = if (axis == 0) seg.x1 else seg.y1
                    val c = if (axis == 0) seg.x2 else seg.y2
                    val den = a - 2 * b + c
                    if (den != 0.0) {
                        val t = (a - b) / den
                        if (t > 0 && t < 1) {
                            val x = (1 - t) * (1 - t) * seg.x0 + 2 * (1 - t) * t * seg.x1 + t * t * seg.x2
                            val y = (1 - t) * (1 - t) * seg.y0 + 2 * (1 - t) * t * seg.y1 + t * t * seg.y2
                            add(x, y)
                        }
                    }
                }
            }
        }
        return intArrayOf(kotlin.math.floor(x0).toInt(), kotlin.math.floor(y0).toInt(), kotlin.math.ceil(x1).toInt(), kotlin.math.ceil(y1).toInt())
    }

    /** Segmen garis/kuadratik dari kontur gaya TrueType (titik tengah tersirat diisi). */
    class QSeg(val x0: Double, val y0: Double, val x1: Double, val y1: Double, val x2: Double, val y2: Double, val isCurve: Boolean)

    fun quadSegments(contour: List<FPoint>): List<QSeg> {
        val n = contour.size
        if (n < 2) return emptyList()
        val startIdx = contour.indexOfFirst { it.on }
        val pts: List<DoubleArray>
        val on: List<Boolean>
        if (startIdx >= 0) {
            pts = (0 until n).map { contour[(startIdx + it) % n].let { p -> doubleArrayOf(p.x.toDouble(), p.y.toDouble()) } }
            on = (0 until n).map { contour[(startIdx + it) % n].on }
        } else {
            val a = contour[0]; val b = contour[1]
            val mid = doubleArrayOf((a.x + b.x) / 2.0, (a.y + b.y) / 2.0)
            pts = listOf(mid) + (1..n).map { contour[it % n].let { p -> doubleArrayOf(p.x.toDouble(), p.y.toDouble()) } }
            on = listOf(true) + (1..n).map { false }
        }
        val segs = ArrayList<QSeg>()
        var cur = pts[0]
        var i = 1
        val m = pts.size
        while (i <= m) {
            val p = pts[i % m]; val pOn = on[i % m]
            if (pOn) {
                segs += QSeg(cur[0], cur[1], 0.0, 0.0, p[0], p[1], false)
                cur = p; i++
            } else {
                val nIdx = (i + 1) % m
                val nxt = pts[nIdx]
                val end = if (on[nIdx]) nxt else doubleArrayOf((p[0] + nxt[0]) / 2, (p[1] + nxt[1]) / 2)
                segs += QSeg(cur[0], cur[1], p[0], p[1], end[0], end[1], true)
                cur = end
                i += if (on[nIdx]) 2 else 1
            }
        }
        return segs.filter { !(it.x0 == it.x2 && it.y0 == it.y2 && !it.isCurve) }
    }

    // ---------------------------------------------------------------- glyf

    private fun encodeSimpleGlyph(g: FontGlyph): ByteArray {
        val b = g.pointBounds()!!
        val out = Bytes()
        out.i16(g.contours.size); out.i16(b[0]); out.i16(b[1]); out.i16(b[2]); out.i16(b[3])
        var end = -1
        for (c in g.contours) { end += c.size; out.u16(end) }
        out.u16(0) // tanpa instruksi hinting
        val flags = Bytes(); val xs = Bytes(); val ys = Bytes()
        var px = 0; var py = 0
        for (c in g.contours) for (p in c) {
            var f = if (p.on) 0x01 else 0
            val dx = p.x - px; val dy = p.y - py
            when {
                dx == 0 -> f = f or 0x10
                dx in -255..255 -> { f = f or 0x02; if (dx > 0) f = f or 0x10; xs.u8(kotlin.math.abs(dx)) }
                else -> xs.i16(dx)
            }
            when {
                dy == 0 -> f = f or 0x20
                dy in -255..255 -> { f = f or 0x04; if (dy > 0) f = f or 0x20; ys.u8(kotlin.math.abs(dy)) }
                else -> ys.i16(dy)
            }
            flags.u8(f)
            px = p.x; py = p.y
        }
        out.bytes(flags.toByteArray()); out.bytes(xs.toByteArray()); out.bytes(ys.toByteArray())
        return out.toByteArray()
    }

    // ---------------------------------------------------------------- tabel umum

    private fun head(font: FontData, m: Metrics, indexToLocLong: Boolean, ts: Long): ByteArray {
        val macTime = ts / 1000 + MAC_EPOCH_OFFSET
        return Bytes().apply {
            u32(0x00010000); u32(0x00010000)
            u32(0) // checkSumAdjustment, diisi belakangan
            u32(0x5F0F3CF5)
            u16(0x000B) // baseline y=0, lsb x=0, ukuran ppem bulat
            u16(font.info.unitsPerEm)
            i64(macTime); i64(macTime)
            i16(m.xMin); i16(m.yMin); i16(m.xMax); i16(m.yMax)
            u16(0); u16(8); i16(2)
            i16(if (indexToLocLong) 1 else 0); i16(0)
        }.toByteArray()
    }

    private fun hhea(font: FontData, m: Metrics): ByteArray {
        var minRsb = Int.MAX_VALUE; var minLsb = Int.MAX_VALUE; var maxExtent = Int.MIN_VALUE
        font.glyphs.forEachIndexed { i, g ->
            val b = m.bounds[i] ?: return@forEachIndexed
            minLsb = min(minLsb, b[0])
            minRsb = min(minRsb, g.advance - b[2])
            maxExtent = max(maxExtent, b[2])
        }
        if (minLsb == Int.MAX_VALUE) { minLsb = 0; minRsb = 0; maxExtent = 0 }
        return Bytes().apply {
            u32(0x00010000)
            i16(font.info.ascender); i16(font.info.descender); i16(font.info.lineGap)
            u16(font.glyphs.maxOf { it.advance })
            i16(minLsb); i16(minRsb); i16(maxExtent)
            i16(1); i16(0); i16(0)
            i16(0); i16(0); i16(0); i16(0)
            i16(0)
            u16(font.glyphs.size)
        }.toByteArray()
    }

    private fun hmtx(font: FontData, m: Metrics) = Bytes().apply {
        font.glyphs.forEachIndexed { i, g -> u16(g.advance); i16(m.lsb(i)) }
    }.toByteArray()

    private fun os2(font: FontData, m: Metrics): ByteArray {
        val info = font.info
        val cps = font.cmap().keys
        val widths = font.glyphs.map { it.advance }.filter { it > 0 }
        val avg = if (widths.isEmpty()) 0 else widths.average().roundToInt()
        val winAscent = max(m.yMax, info.ascender)
        val winDescent = max(-m.yMin, -info.descender)
        var range1 = 0L
        if (cps.any { it in 0x20..0x7E }) range1 = range1 or 1L
        if (cps.any { it in 0xA0..0xFF }) range1 = range1 or 2L
        return Bytes().apply {
            u16(4); i16(avg); u16(400); u16(5); u16(0)
            i16(650); i16(600); i16(0); i16(75)
            i16(650); i16(600); i16(0); i16(350)
            i16(50); i16(info.xHeight / 2 + 30)
            i16(0)
            repeat(10) { u8(0) }
            u32(range1); u32(0); u32(0); u32(0)
            tag(info.vendor.padEnd(4).take(4))
            u16(0x40 or 0x80) // REGULAR + USE_TYPO_METRICS
            u16(cps.minOrNull()?.coerceAtMost(0xFFFF) ?: 0x20)
            u16(cps.maxOrNull()?.coerceAtMost(0xFFFF) ?: 0x20)
            i16(info.ascender); i16(info.descender); i16(info.lineGap)
            u16(winAscent); u16(winDescent)
            u32(1); u32(0)
            i16(info.xHeight); i16(info.capHeight)
            u16(0); u16(0x20); u16(0)
        }.toByteArray()
    }

    private fun cmap(font: FontData): ByteArray {
        val map = font.cmap().filterKeys { it in 0..0xFFFE }
        // Segmen: codepoint berurutan dengan glif berurutan.
        data class Seg(val start: Int, var end: Int, val gid: Int)
        val segs = ArrayList<Seg>()
        for ((cp, gid) in map) {
            val last = segs.lastOrNull()
            if (last != null && cp == last.end + 1 && gid == last.gid + (cp - last.start)) last.end = cp
            else segs += Seg(cp, cp, gid)
        }
        segs += Seg(0xFFFF, 0xFFFF, 0)
        val segCount = segs.size
        var p = 1; var es = 0
        while (p * 2 <= segCount) { p *= 2; es++ }
        val searchRange = p * 2
        val sub = Bytes().apply {
            u16(4); u16(16 + segCount * 8); u16(0)
            u16(segCount * 2); u16(searchRange); u16(es); u16(segCount * 2 - searchRange)
            segs.forEach { u16(it.end) }
            u16(0)
            segs.forEach { u16(it.start) }
            segs.forEach { u16(if (it.start == 0xFFFF) 1 else (it.gid - it.start) and 0xFFFF) }
            segs.forEach { u16(0) }
        }.toByteArray()
        return Bytes().apply {
            u16(0); u16(2)
            u16(0); u16(3); u32(20)
            u16(3); u16(1); u32(20)
            bytes(sub)
        }.toByteArray()
    }

    private fun name(font: FontData): ByteArray {
        val info = font.info
        val records = listOf(
            0 to info.copyright.ifEmpty { "Dibuat dengan Auto Font Maker" },
            1 to info.familyName,
            2 to info.styleName,
            3 to "${info.version};${info.vendor};${info.postScriptName}",
            4 to info.fullName,
            5 to "Version ${info.version}",
            6 to info.postScriptName,
        )
        val strings = Bytes()
        val entries = ArrayList<IntArray>()
        for ((id, text) in records) {
            val data = text.toByteArray(Charsets.UTF_16BE)
            entries += intArrayOf(id, data.size, strings.size)
            strings.bytes(data)
        }
        return Bytes().apply {
            u16(0); u16(entries.size); u16(6 + entries.size * 12)
            for (e in entries) { u16(3); u16(1); u16(0x0409); u16(e[0]); u16(e[1]); u16(e[2]) }
            bytes(strings.toByteArray())
        }.toByteArray()
    }

    private fun post(font: FontData, withNames: Boolean): ByteArray = Bytes().apply {
        u32(if (withNames) 0x00020000 else 0x00030000)
        u32(0); i16(-100); i16(50); u32(0); u32(0); u32(0); u32(0); u32(0)
        if (withNames) {
            u16(font.glyphs.size)
            var custom = 0
            val names = ArrayList<String>()
            for (g in font.glyphs) {
                if (g.name == ".notdef") u16(0)
                else { u16(258 + custom); custom++; names += g.name }
            }
            for (n in names) {
                val b = n.toByteArray(Charsets.US_ASCII).take(255)
                u8(b.size); bytes(b.toByteArray())
            }
        }
    }.toByteArray()

    // ---------------------------------------------------------------- perakitan

    private fun checksum(b: ByteArray): Long {
        var sum = 0L
        var i = 0
        while (i < b.size) {
            var w = 0L
            for (k in 0 until 4) w = (w shl 8) or ((if (i + k < b.size) b[i + k].toLong() else 0L) and 0xFF)
            sum = (sum + w) and 0xFFFFFFFFL
            i += 4
        }
        return sum
    }

    private fun assemble(sfntVersion: Int, tables: Map<String, ByteArray>): ByteArray {
        val n = tables.size
        var p = 1; var es = 0
        while (p * 2 <= n) { p *= 2; es++ }
        val searchRange = p * 16
        val headerSize = 12 + 16 * n
        val out = Bytes()
        out.u32(sfntVersion); out.u16(n); out.u16(searchRange); out.u16(es); out.u16(n * 16 - searchRange)
        var offset = headerSize
        val body = Bytes()
        var headOffset = -1
        for ((tag, data) in tables) {
            out.tag(tag); out.u32(checksum(data)); out.u32(offset); out.u32(data.size)
            if (tag == "head") headOffset = offset
            body.bytes(data); body.pad4()
            offset = headerSize + body.size
        }
        out.bytes(body.toByteArray())
        val font = out.toByteArray()
        if (headOffset >= 0) {
            val adj = (0xB1B0AFBAL - checksum(font)) and 0xFFFFFFFFL
            font[headOffset + 8] = (adj shr 24).toByte()
            font[headOffset + 9] = (adj shr 16).toByte()
            font[headOffset + 10] = (adj shr 8).toByte()
            font[headOffset + 11] = adj.toByte()
        }
        return font
    }
}
