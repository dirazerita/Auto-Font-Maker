package com.jodmdia.autofontmaker.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Huruf yang ditandai pengguna pada gambar. */
data class GlyphSpec(
    val id: Long,
    val char: Char?,
    val rect: IRect,
    val descender: Boolean,
    val line: Int,
)

data class VectorSettings(
    /** Ketebalan dalam piksel gambar kerja: positif = menebal, negatif = menipis. */
    val thickness: Float = 0f,
    /** 0..2, lihat [TraceSettings.smoothing]. */
    val smoothing: Float = 1f,
    /** 0..10, buang bintik dan tutup lubang kecil. */
    val cleanup: Float = 2f,
)

data class FontSettings(
    val familyName: String = "Font Saya",
    val capHeight: Int = 700,
    val sideBearing: Int = 40,
    val letterSpacing: Int = 0,
    val spaceWidth: Int = 280,
    /** Kalau hanya ada huruf besar (atau kecil), pakai juga untuk pasangannya. */
    val fillMissingCase: Boolean = true,
)

/** Hasil lacak satu huruf, koordinat piksel gambar kerja (y ke bawah). */
class TracedGlyph(val spec: GlyphSpec, val contours: List<Contour>) {
    val minX: Double; val minY: Double; val maxX: Double; val maxY: Double
    val isEmpty: Boolean get() = contours.isEmpty()

    init {
        var x0 = Double.MAX_VALUE; var y0 = Double.MAX_VALUE; var x1 = -Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
        for (c in contours) for (p in Tracer.sample(c.points)) {
            x0 = min(x0, p[0]); y0 = min(y0, p[1]); x1 = max(x1, p[0]); y1 = max(y1, p[1])
        }
        if (contours.isEmpty()) { x0 = 0.0; y0 = 0.0; x1 = 0.0; y1 = 0.0 }
        minX = x0; minY = y0; maxX = x1; maxY = y1
    }

    val inkWidth get() = maxX - minX
    val inkHeight get() = maxY - minY
}

object FontBuilder {
    /** Lacak satu kotak huruf menjadi kontur vektor. */
    fun trace(mask: BitMask, spec: GlyphSpec, s: VectorSettings): TracedGlyph {
        val r = spec.rect.normalized().clamp(mask.width, mask.height)
        if (r.isEmpty) return TracedGlyph(spec, emptyList())
        val pad = ceil(abs(s.thickness)).toInt() + 2
        var crop = mask.crop(r, pad)
        if (s.thickness > 0f) crop = crop.dilate(s.thickness) else if (s.thickness < 0f) crop = crop.erode(-s.thickness)
        if (s.cleanup > 0f) {
            val h = (crop.inkBounds()?.height ?: r.height).toFloat()
            val a = (s.cleanup * h / 100f).let { (it * it).roundToInt() }
            crop = Components.cleanup(crop, max(2, a), max(2, a))
        }
        val contours = Tracer.trace(crop, TraceSettings(s.smoothing)).map { c ->
            Contour(c.points.map { CurvePoint(it.x + r.left - pad, it.y + r.top - pad, it.onCurve) })
        }
        return TracedGlyph(spec, contours)
    }

    fun build(traced: List<TracedGlyph>, s: FontSettings): FontData {
        val used = HashSet<Char>()
        val items = traced.filter { it.spec.char != null && !it.isEmpty && used.add(it.spec.char!!) }

        val nonDesc = items.filter { !it.spec.descender }
        val capLike = nonDesc.filter { it.spec.char!!.isUpperCase() || it.spec.char!!.isDigit() }
        val refHeight = median(
            (capLike.ifEmpty { nonDesc }.ifEmpty { items }).map { it.inkHeight.toFloat() }
        ).toDouble().coerceAtLeast(1.0)
        // Tiap baris yang punya huruf kapital/angka dinormalkan sendiri: lembar dengan angka besar dan
        // huruf kecil di baris lain tetap menghasilkan tinggi kapital yang sama. Baris tanpa huruf
        // kapital (mis. hanya a-z) memakai skala umum supaya tinggi-x tetap sebanding.
        val lineRef = capLike.groupBy { it.spec.line }
            .mapValues { (_, g) -> median(g.map { it.inkHeight.toFloat() }).toDouble().coerceAtLeast(1.0) }
        fun scaleOf(line: Int) = s.capHeight / (lineRef[line] ?: refHeight)

        val lineBase = nonDesc.groupBy { it.spec.line }.mapValues { (_, g) -> median(g.map { it.maxY.toFloat() }).toDouble() }

        val glyphs = ArrayList<FontGlyph>()
        glyphs += notdef(s.capHeight)
        glyphs += FontGlyph("space", listOf(0x20), s.spaceWidth + s.letterSpacing, emptyList())

        val chars = items.map { it.spec.char!! }.toSet()
        for (g in items) {
            val c = g.spec.char!!
            val scale = scaleOf(g.spec.line)
            val baseline = if (!g.spec.descender) g.maxY else lineBase[g.spec.line] ?: (g.minY + (lineRef[g.spec.line] ?: refHeight))
            val contours = g.contours.mapNotNull { con ->
                val pts = ArrayList<FPoint>()
                for (p in con.points) {
                    val fp = FPoint(
                        ((p.x - g.minX) * scale).roundToInt() + s.sideBearing,
                        ((baseline - p.y) * scale).roundToInt(),
                        p.onCurve,
                    )
                    if (pts.isEmpty() || pts.last().x != fp.x || pts.last().y != fp.y) pts += fp
                }
                while (pts.size > 1 && pts.first().x == pts.last().x && pts.first().y == pts.last().y) pts.removeAt(pts.size - 1)
                if (pts.size >= 3) pts else null
            }
            if (contours.isEmpty()) continue
            val advance = (g.inkWidth * scale).roundToInt() + 2 * s.sideBearing + s.letterSpacing
            val cps = mutableListOf(c.code)
            if (s.fillMissingCase) {
                val other = when {
                    c.isUpperCase() -> c.lowercaseChar()
                    c.isLowerCase() -> c.uppercaseChar()
                    else -> c
                }
                if (other != c && other !in chars) cps += other.code
            }
            glyphs += FontGlyph(GlyphNames.forCodepoint(c.code), cps, max(advance, 1), contours, g.spec.id)
        }

        var yMax = s.capHeight; var yMin = 0
        for (g in glyphs) g.pointBounds()?.let { yMax = max(yMax, it[3]); yMin = min(yMin, it[1]) }
        val xHeightGlyphs = items.filter { it.spec.char!! in "xvwzuonmrsaec" }
        val xHeight = if (xHeightGlyphs.isNotEmpty())
            median(xHeightGlyphs.map { (it.inkHeight * scaleOf(it.spec.line)).toFloat() }).roundToInt()
        else (s.capHeight * 0.72).roundToInt()

        val info = FontInfo(
            familyName = s.familyName.trim().ifEmpty { "Font Saya" },
            ascender = max(yMax, (s.capHeight * 1.15).roundToInt()),
            descender = min(yMin, -(s.capHeight * 0.3).roundToInt()),
            capHeight = s.capHeight,
            xHeight = xHeight,
        )
        return FontData(info, glyphs)
    }

    private fun notdef(cap: Int): FontGlyph {
        val w = (cap * 0.6).roundToInt(); val t = max(20, cap / 14)
        val outer = listOf(FPoint(50, 0, true), FPoint(50, cap, true), FPoint(50 + w, cap, true), FPoint(50 + w, 0, true))
        val inner = listOf(FPoint(50 + t, t, true), FPoint(50 + w - t, t, true), FPoint(50 + w - t, cap - t, true), FPoint(50 + t, cap - t, true))
        return FontGlyph(".notdef", emptyList(), w + 100, listOf(outer, inner))
    }
}
