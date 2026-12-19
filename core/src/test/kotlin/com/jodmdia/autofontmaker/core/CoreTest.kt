package com.jodmdia.autofontmaker.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ImageTest {
    @Test
    fun otsuSeparatesDarkAndLight() {
        val v = FloatArray(100) { if (it < 30) 20f else 230f }
        val t = Binarizer.otsu(GrayImage(10, 10, v))
        assertTrue(t in 21..230, "ambang $t")
        assertEquals(30, Binarizer.binarize(GrayImage(10, 10, v), t).count())
    }

    @Test
    fun autoInvertForLightTextOnDark() {
        // Latar hitam, kotak putih kecil di tengah.
        val w = 40; val h = 40
        val argb = IntArray(w * h) { i -> val x = i % w; val y = i / w; if (x in 15..24 && y in 15..24) -1 else 0xFF000000.toInt() }
        val p = Binarizer.process(RasterImage(w, h, argb), ImageSettings())
        assertEquals(100, p.mask.count())
    }

    @Test
    fun dilateAndErode() {
        val m = BitMask(21, 21)
        for (y in 5..15) for (x in 5..15) m[x, y] = true
        assertTrue(m.dilate(2f).count() > m.count())
        assertEquals(9 * 9, m.erode(1f).count())
        assertEquals(m.count(), m.dilate(0f).count())
    }

    @Test
    fun cleanupRemovesSpecksAndFillsHoles() {
        val m = BitMask.parse(
            "..........",
            ".#######..",
            ".#######..",
            ".###.###..",
            ".#######..",
            ".#######..",
            ".........#",
        )
        val c = Components.cleanup(m, minSpeckArea = 3, minHoleArea = 3)
        assertTrue(c[4, 3], "lubang kecil ditutup")
        assertTrue(!c[9, 6], "bintik dibuang")
    }
}

class TracerTest {
    @Test
    fun squareGivesOneContourWithCorners() {
        val m = BitMask(30, 30)
        for (y in 5 until 25) for (x in 5 until 25) m[x, y] = true
        val cs = Tracer.trace(m, TraceSettings(0f))
        assertEquals(1, cs.size)
        assertTrue(cs[0].points.all { it.onCurve }, "kotak tidak boleh jadi lengkung")
        assertTrue(cs[0].points.size in 4..8, "jumlah titik ${cs[0].points.size}")
    }

    @Test
    fun holeHasOppositeDirection() {
        val m = BitMask(40, 40)
        for (y in 5 until 35) for (x in 5 until 35) m[x, y] = (x < 12 || x >= 28 || y < 12 || y >= 28)
        val cs = Tracer.trace(m)
        assertEquals(2, cs.size)
        val signs = cs.map { kotlin.math.sign(it.signedArea()) }.toSet()
        assertEquals(2, signs.size, "kontur luar dan lubang harus berlawanan arah")
    }

    @Test
    fun diagonalPixelsStayConnected() {
        val loops = Tracer.pixelLoops(BitMask.parse("#.", ".#"))
        assertEquals(1, loops.size)
    }

    @Test
    fun circleBecomesCurves() {
        val m = BitMask(200, 200)
        for (y in 0 until 200) for (x in 0 until 200) {
            val dx = x - 100 + 0.5; val dy = y - 100 + 0.5
            m[x, y] = dx * dx + dy * dy < 80.0 * 80.0
        }
        val cs = Tracer.trace(m)
        assertEquals(1, cs.size)
        assertTrue(cs[0].points.count { !it.onCurve } >= 4, "lingkaran harus punya titik kendali")
    }
}

class SegmenterTest {
    @Test
    fun dotOfIAndJMergeIntoOneCharacter() {
        val r = Pipeline.imageToFont(SampleSheet.render(), SampleSheet.ORDER)
        assertEquals(SampleSheet.ORDER.length, r.specs.size, "jumlah karakter terdeteksi")
        // Huruf ke-n sesuai urutan baca
        val i = r.specs.first { it.char == 'i' }
        val l = r.specs.first { it.char == 'l' }
        assertTrue(i.rect.height > l.rect.height * 0.7, "titik i ikut dalam kotak")
        assertEquals(5, r.specs.map { it.line }.toSet().size, "jumlah baris")
    }
}

class FontOutputTest {
    private fun outDir(): File = File(System.getProperty("afm.testOut") ?: "build/test-fonts").apply { mkdirs() }

    @Test
    fun sampleSheetToTtfOtfSvg() {
        val r = Pipeline.imageToFont(SampleSheet.render(), SampleSheet.ORDER, font = FontSettings(familyName = "Contoh Auto Font"))
        val font = r.font
        assertEquals(2 + SampleSheet.ORDER.length, font.glyphs.size)
        val cmap = font.cmap()
        for (c in SampleSheet.ORDER) assertNotNull(cmap[c.code], "cmap untuk $c")
        // Huruf turun g berada di bawah garis dasar.
        val g = font.glyphs.first { it.name == "g" }
        assertTrue(g.pointBounds()!![1] < -50, "g harus turun di bawah garis dasar")
        val o = font.glyphs.first { it.name == "o" }
        assertTrue(o.pointBounds()!![1] > -40, "o duduk di garis dasar")

        val ttf = FontWriter.writeTtf(font)
        val otf = FontWriter.writeOtf(font)
        assertEquals(0x00010000, java.nio.ByteBuffer.wrap(ttf).int)
        assertEquals("OTTO", String(otf, 0, 4))
        File(outDir(), "contoh.ttf").writeBytes(ttf)
        File(outDir(), "contoh.otf").writeBytes(otf)
        File(outDir(), "contoh-svg.zip").writeBytes(SvgExporter.zip(font))

        // Java bisa memuat font TrueType hasil tulisan sendiri.
        val awt = java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, ttf.inputStream())
        assertEquals("Contoh Auto Font", awt.getFamily(java.util.Locale.US))
        for (c in "Az7") assertTrue(awt.canDisplay(c), "AWT bisa menampilkan $c")
    }

    @Test
    fun uppercaseOnlyFillsLowercase() {
        val r = Pipeline.imageToFont(SampleSheet.render(), CharSets.UPPER + CharSets.UPPER + CharSets.DIGITS)
        // Huruf duplikat diabaikan; huruf kecil dipetakan ke glif huruf besar.
        val cmap = r.font.cmap()
        assertEquals(cmap['A'.code], cmap['a'.code])
    }
}

class PhotoLikeSheetTest {
    /** Lembar mirip foto: bingkai hitam di tepi, kertas putih, angka besar, huruf kecil di baris bawah, bintik noise. */
    private fun render(): RasterImage {
        val w = 1400; val h = 1400
        val img = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = java.awt.Color(15, 15, 15); g.fillRect(0, 0, w, h)
        g.color = java.awt.Color(238, 236, 230); g.fillRect(150, 250, 1100, 900)
        g.color = java.awt.Color(25, 40, 30)
        g.font = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 210)
        val fm = g.fontMetrics
        fun row(text: String, y: Int, gap: Int) { var x = 210; for (c in text) { g.drawString("$c", x, y); x += fm.charWidth(c) + gap } }
        // Baris pertama bergaya garis luar (seperti font jersey): banyak rongga putih di dalam huruf.
        run {
            var x = 210
            g.stroke = java.awt.BasicStroke(12f)
            for (c in "123456") {
                val shape = g.font.createGlyphVector(g.fontRenderContext, "$c").getOutline(x.toFloat(), 500f)
                g.draw(shape)
                x += fm.charWidth(c) + 18
            }
        }
        row("7890", 780, 30)
        g.font = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 44)
        var x = 200
        for (c in "ABCDEFGHIJKLMNOPQRSTUVWXYZ") { g.drawString("$c", x, 1000); x += g.fontMetrics.charWidth(c) + 6 }
        // Bintik noise kecil
        val rnd = java.util.Random(7)
        repeat(40) { g.fillOval(160 + rnd.nextInt(1080), 260 + rnd.nextInt(880), 3, 3) }
        g.dispose()
        val argb = IntArray(w * h); img.getRGB(0, 0, w, h, argb, 0, w)
        return RasterImage(w, h, argb)
    }

    @Test
    fun detects36CharactersInReadingOrder() {
        val order = CharSets.DIGITS.drop(1) + "0" + CharSets.UPPER
        val r = Pipeline.imageToFont(render(), order)
        assertEquals(36, r.specs.size, "jumlah karakter")
        assertEquals(3, r.specs.map { it.line }.toSet().size)
        // Huruf di baris bawah yang jauh lebih kecil tetap dinormalkan ke tinggi kapital yang sama dengan angka.
        val a = r.font.glyphs.first { it.name == "A" }.pointBounds()!!
        val one = r.font.glyphs.first { it.name == "one" }.pointBounds()!!
        assertTrue(a[3] in 600..800 && one[3] in 600..800, "tinggi A ${a[3]}, tinggi 1 ${one[3]}")
        File(System.getProperty("afm.testOut") ?: "build/test-fonts").apply { mkdirs() }
            .resolve("foto.ttf").writeBytes(FontWriter.writeTtf(r.font))
    }
}
