package com.jodmdia.autofontmaker.core

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Ekspor glif ke SVG: satu file per huruf dan satu lembar ringkasan, dibungkus ZIP. */
object SvgExporter {
    /** Data path SVG (y sudah dibalik ke arah layar) relatif terhadap garis dasar [ascender]. */
    fun pathData(g: FontGlyph, ascender: Int): String {
        val sb = StringBuilder()
        fun x(v: Double) = fmt(v)
        fun y(v: Double) = fmt(ascender - v)
        for (c in g.contours) {
            val segs = FontWriter.quadSegments(c)
            if (segs.isEmpty()) continue
            sb.append('M').append(x(segs[0].x0)).append(' ').append(y(segs[0].y0))
            for (s in segs) {
                if (s.isCurve) sb.append('Q').append(x(s.x1)).append(' ').append(y(s.y1)).append(' ')
                    .append(x(s.x2)).append(' ').append(y(s.y2))
                else sb.append('L').append(x(s.x2)).append(' ').append(y(s.y2))
            }
            sb.append('Z')
        }
        return sb.toString()
    }

    fun glyphSvg(g: FontGlyph, info: FontInfo): String {
        val h = info.ascender - info.descender
        return """<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${g.advance} $h" width="${g.advance}" height="$h">
  <path d="${pathData(g, info.ascender)}" fill="#000000" fill-rule="nonzero"/>
</svg>
"""
    }

    fun sheetSvg(font: FontData): String {
        val info = font.info
        val h = info.ascender - info.descender
        val cell = maxOf(h, font.glyphs.maxOf { it.advance }) + 80
        val glyphs = font.glyphs.filter { it.contours.isNotEmpty() && it.name != ".notdef" }
        val cols = 8
        val rows = (glyphs.size + cols - 1) / cols
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${cols * cell} ${maxOf(1, rows) * cell}">
<rect width="100%" height="100%" fill="#ffffff"/>
""")
        glyphs.forEachIndexed { i, g ->
            val ox = (i % cols) * cell + (cell - g.advance) / 2
            val oy = (i / cols) * cell + 40
            sb.append("""<g transform="translate($ox $oy)"><title>${escape(g.name)}</title><path d="${pathData(g, info.ascender)}" fill="#000000"/></g>
""")
        }
        sb.append("</svg>\n")
        return sb.toString()
    }

    fun zip(font: FontData): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            fun put(name: String, text: String) {
                z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray(Charsets.UTF_8)); z.closeEntry()
            }
            put("semua-glif.svg", sheetSvg(font))
            val usedNames = HashSet<String>()
            for (g in font.glyphs) {
                if (g.contours.isEmpty() || g.name == ".notdef") continue
                // Nama file aman untuk Windows (A dan a berbeda tapi Windows tidak membedakan huruf besar/kecil).
                val base = when {
                    g.name.length == 1 && g.name[0].isUpperCase() -> "${g.name}_besar"
                    g.name.length == 1 && g.name[0].isLowerCase() -> "${g.name}_kecil"
                    else -> g.name
                }
                var file = "glif/$base.svg"; var k = 2
                while (!usedNames.add(file)) file = "glif/${base}_${k++}.svg"
                put(file, glyphSvg(g, font.info))
            }
        }
        return bos.toByteArray()
    }

    private fun fmt(v: Double): String {
        val r = Math.round(v * 10) / 10.0
        return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
    }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
