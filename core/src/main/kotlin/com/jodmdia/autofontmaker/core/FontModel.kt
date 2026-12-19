package com.jodmdia.autofontmaker.core

import kotlin.math.max
import kotlin.math.min

/** Titik dalam satuan font (y ke atas). on = di atas kurva, !on = titik kendali kuadratik. */
data class FPoint(val x: Int, val y: Int, val on: Boolean)

data class FontGlyph(
    val name: String,
    val codepoints: List<Int>,
    val advance: Int,
    /** Kontur gaya TrueType: kontur luar searah jarum jam (y ke atas). */
    val contours: List<List<FPoint>>,
    /** Id [GlyphSpec] asal glif ini (untuk antarmuka), -1 kalau bukan dari gambar. */
    val sourceId: Long = -1,
) {
    /** Kotak pembatas semua titik (aturan tabel glyf). */
    fun pointBounds(): IntArray? {
        if (contours.isEmpty()) return null
        var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = Int.MIN_VALUE; var y1 = Int.MIN_VALUE
        for (c in contours) for (p in c) { x0 = min(x0, p.x); y0 = min(y0, p.y); x1 = max(x1, p.x); y1 = max(y1, p.y) }
        return intArrayOf(x0, y0, x1, y1)
    }
}

data class FontInfo(
    val familyName: String,
    val styleName: String = "Regular",
    val version: String = "1.000",
    val unitsPerEm: Int = 1000,
    val ascender: Int = 800,
    val descender: Int = -200,
    val lineGap: Int = 0,
    val capHeight: Int = 700,
    val xHeight: Int = 500,
    val copyright: String = "",
    val vendor: String = "AFMK",
) {
    /** Nama PostScript: hanya ASCII aman, tanpa spasi, maksimal 63 karakter. */
    val postScriptName: String
        get() {
            val base = (familyName.filter { it.code in 33..126 && it !in "[](){}<>/% " }.ifEmpty { "AutoFont" }) +
                "-" + styleName.filter { it.code in 33..126 && it !in "[](){}<>/% " }.ifEmpty { "Regular" }
            return base.take(63)
        }
    val fullName: String get() = if (styleName == "Regular") familyName else "$familyName $styleName"
}

class FontData(val info: FontInfo, val glyphs: List<FontGlyph>) {
    init {
        require(glyphs.isNotEmpty() && glyphs[0].name == ".notdef") { "Glif pertama harus .notdef" }
    }

    /** Peta codepoint -> indeks glif. */
    fun cmap(): Map<Int, Int> {
        val m = sortedMapOf<Int, Int>()
        glyphs.forEachIndexed { gid, g -> g.codepoints.forEach { cp -> if (cp !in m) m[cp] = gid } }
        return m
    }
}

object GlyphNames {
    private val ascii = mapOf(
        ' ' to "space", '!' to "exclam", '"' to "quotedbl", '#' to "numbersign", '$' to "dollar",
        '%' to "percent", '&' to "ampersand", '(' to "parenleft", ')' to "parenright", '*' to "asterisk",
        '+' to "plus", ',' to "comma", '-' to "hyphen", '.' to "period", '/' to "slash",
        '0' to "zero", '1' to "one", '2' to "two", '3' to "three", '4' to "four", '5' to "five",
        '6' to "six", '7' to "seven", '8' to "eight", '9' to "nine", ':' to "colon", ';' to "semicolon",
        '<' to "less", '=' to "equal", '>' to "greater", '?' to "question", '@' to "at",
        '[' to "bracketleft", '\\' to "backslash", ']' to "bracketright", '^' to "asciicircum",
        '_' to "underscore", '{' to "braceleft", '|' to "bar", '}' to "braceright", '~' to "asciitilde",
    )

    fun forCodepoint(cp: Int): String {
        val c = cp.toChar()
        if (cp < 0x10000) {
            if (c in 'A'..'Z' || c in 'a'..'z') return c.toString()
            ascii[c]?.let { return it }
        }
        return if (cp <= 0xFFFF) "uni%04X".format(cp) else "u%05X".format(cp)
    }
}
