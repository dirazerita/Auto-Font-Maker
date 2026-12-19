package com.jodmdia.autofontmaker.core

import kotlin.math.roundToInt

/** Penulis tabel CFF (versi 1) dengan charstring Type 2, untuk file .OTF. */
internal object CffWriter {
    /** String standar CFF untuk SID 0..95 (rentang ASCII). */
    private val STANDARD: Map<String, Int> by lazy {
        val names = listOf(
            ".notdef", "space", "exclam", "quotedbl", "numbersign", "dollar", "percent", "ampersand",
            "quoteright", "parenleft", "parenright", "asterisk", "plus", "comma", "hyphen", "period", "slash",
            "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
            "colon", "semicolon", "less", "equal", "greater", "question", "at",
        ) + ('A'..'Z').map { it.toString() } + listOf(
            "bracketleft", "backslash", "bracketright", "asciicircum", "underscore", "quoteleft",
        ) + ('a'..'z').map { it.toString() } + listOf("braceleft", "bar", "braceright", "asciitilde")
        names.withIndex().associate { it.value to it.index }
    }
    private const val CUSTOM_SID_START = 391

    fun write(font: FontData, m: FontWriter.Metrics): ByteArray {
        val info = font.info
        val custom = ArrayList<String>()
        fun sid(s: String): Int {
            STANDARD[s]?.let { return it }
            val i = custom.indexOf(s)
            if (i >= 0) return CUSTOM_SID_START + i
            custom += s
            return CUSTOM_SID_START + custom.size - 1
        }
        val versionSid = sid(info.version)
        val fullSid = sid(info.fullName.asciiOnly())
        val familySid = sid(info.familyName.asciiOnly())
        val charset = Bytes().apply {
            u8(0)
            font.glyphs.drop(1).forEach { u16(sid(it.name)) }
        }.toByteArray()
        val charStrings = font.glyphs.map { charString(it) }
        val priv = Bytes().apply {
            // BlueValues (delta), defaultWidthX, nominalWidthX
            dictInt(-15); dictInt(15); dictInt(info.capHeight); dictInt(15); u8(6)
            dictInt(0); u8(20)
            dictInt(0); u8(21)
        }.toByteArray()

        val nameIndex = index(listOf(info.postScriptName.toByteArray(Charsets.US_ASCII)))
        val stringIndex = index(custom.map { it.toByteArray(Charsets.US_ASCII) })
        val gsubrIndex = index(emptyList())
        val charStringsIndex = index(charStrings)

        fun topDict(charsetOff: Int, csOff: Int, privSize: Int, privOff: Int) = Bytes().apply {
            dictInt(versionSid); u8(0)
            dictInt(fullSid); u8(2)
            dictInt(familySid); u8(3)
            dictInt(m.xMin); dictInt(m.yMin); dictInt(m.xMax); dictInt(m.yMax); u8(5)
            dictInt32(charsetOff); u8(15)
            dictInt32(csOff); u8(17)
            dictInt32(privSize); dictInt32(privOff); u8(18)
        }.toByteArray()

        val topSize = index(listOf(topDict(0, 0, 0, 0))).size
        val charsetOff = 4 + nameIndex.size + topSize + stringIndex.size + gsubrIndex.size
        val csOff = charsetOff + charset.size
        val privOff = csOff + charStringsIndex.size
        val top = index(listOf(topDict(charsetOff, csOff, priv.size, privOff)))
        check(top.size == topSize)

        return Bytes().apply {
            u8(1); u8(0); u8(4); u8(4)
            bytes(nameIndex); bytes(top); bytes(stringIndex); bytes(gsubrIndex)
            bytes(charset); bytes(charStringsIndex); bytes(priv)
        }.toByteArray()
    }

    private fun String.asciiOnly(): String =
        map { if (it.code in 32..126) it else '_' }.joinToString("").ifEmpty { "Font" }

    private fun index(items: List<ByteArray>): ByteArray {
        val out = Bytes()
        out.u16(items.size)
        if (items.isEmpty()) return out.toByteArray()
        val total = items.sumOf { it.size } + 1
        val offSize = when {
            total < 0x100 -> 1
            total < 0x10000 -> 2
            total < 0x1000000 -> 3
            else -> 4
        }
        out.u8(offSize)
        var off = 1
        fun writeOff(v: Int) { for (k in offSize - 1 downTo 0) out.u8(v shr (8 * k)) }
        writeOff(off)
        for (it in items) { off += it.size; writeOff(off) }
        items.forEach { out.bytes(it) }
        return out.toByteArray()
    }

    private fun Bytes.dictInt(v: Int) {
        when (v) {
            in -107..107 -> u8(v + 139)
            in 108..1131 -> { val w = v - 108; u8((w shr 8) + 247); u8(w) }
            in -1131..-108 -> { val w = -v - 108; u8((w shr 8) + 251); u8(w) }
            in -32768..32767 -> { u8(28); u16(v) }
            else -> dictInt32(v)
        }
    }

    private fun Bytes.dictInt32(v: Int) { u8(29); u32(v) }

    private fun Bytes.csNum(v: Int) {
        when (v) {
            in -107..107 -> u8(v + 139)
            in 108..1131 -> { val w = v - 108; u8((w shr 8) + 247); u8(w) }
            in -1131..-108 -> { val w = -v - 108; u8((w shr 8) + 251); u8(w) }
            else -> { u8(28); u16(v.coerceIn(-32768, 32767)) }
        }
    }

    /**
     * Charstring Type 2. Kontur TrueType (luar searah jarum jam) dibalik arahnya
     * karena CFF memakai kontur luar berlawanan arah jarum jam.
     */
    private fun charString(g: FontGlyph): ByteArray {
        val out = Bytes()
        out.csNum(g.advance) // lebar (nominalWidthX = 0)
        var cx = 0; var cy = 0
        var first = true
        for (contour in g.contours) {
            val segs = FontWriter.quadSegments(contour.asReversed())
            if (segs.isEmpty()) continue
            val sx = segs[0].x0.roundToInt(); val sy = segs[0].y0.roundToInt()
            out.csNum(sx - cx); out.csNum(sy - cy); out.u8(21) // rmoveto
            cx = sx; cy = sy
            first = false
            for (s in segs) {
                val ex = s.x2.roundToInt(); val ey = s.y2.roundToInt()
                if (!s.isCurve) {
                    if (ex == cx && ey == cy) continue
                    out.csNum(ex - cx); out.csNum(ey - cy); out.u8(5) // rlineto
                } else {
                    val c1x = (s.x0 + 2.0 / 3.0 * (s.x1 - s.x0)).roundToInt()
                    val c1y = (s.y0 + 2.0 / 3.0 * (s.y1 - s.y0)).roundToInt()
                    val c2x = (s.x2 + 2.0 / 3.0 * (s.x1 - s.x2)).roundToInt()
                    val c2y = (s.y2 + 2.0 / 3.0 * (s.y1 - s.y2)).roundToInt()
                    out.csNum(c1x - cx); out.csNum(c1y - cy)
                    out.csNum(c2x - c1x); out.csNum(c2y - c1y)
                    out.csNum(ex - c2x); out.csNum(ey - c2y)
                    out.u8(8) // rrcurveto
                }
                cx = ex; cy = ey
            }
        }
        if (first) { /* glif kosong: hanya lebar + endchar */ }
        out.u8(14) // endchar
        return out.toByteArray()
    }
}
