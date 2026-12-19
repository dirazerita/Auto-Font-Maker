package com.jodmdia.autofontmaker.core

import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage

object CharSets {
    const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    const val DIGITS = "0123456789"
    const val PUNCT = "!?.,:;-'\"()&@#\$%+=/"
    const val DESCENDERS = "gjpqy"

    /** Urutan karakter siap pakai: label ke isi. */
    val presets: List<Pair<String, String>> = listOf(
        "A–Z 0–9" to UPPER + DIGITS,
        "0–9 A–Z" to DIGITS + UPPER,
        "A–Z a–z 0–9" to UPPER + LOWER + DIGITS,
        "A–Z a–z 0–9 tanda baca" to UPPER + LOWER + DIGITS + PUNCT,
        "a–z" to LOWER,
        "A–Z" to UPPER,
    )

    fun isDescender(c: Char?) = c != null && c in DESCENDERS
}

object Pipeline {
    private var nextId = 1L

    @Synchronized
    fun newId(): Long = nextId++

    /** Beri huruf pada kotak hasil deteksi sesuai urutan karakter. */
    fun assign(boxes: List<DetectedBox>, order: String): List<GlyphSpec> {
        val chars = order.filter { !it.isWhitespace() }
        return boxes.mapIndexed { i, b ->
            val c = chars.getOrNull(i)
            GlyphSpec(newId(), c, b.rect, CharSets.isDescender(c), b.line)
        }
    }

    /**
     * Skala resolusi yang disarankan: huruf kecil di gambar diperbesar sampai tingginya
     * sekitar 160 piksel supaya hasil lacak halus (maksimal 4x, dibatasi ukuran gambar).
     */
    fun suggestScale(image: RasterImage, settings: ImageSettings = ImageSettings()): Float {
        val probeScale = minOf(1f, 1600f / maxOf(image.width, image.height))
        val p = Binarizer.process(image, settings.copy(scale = probeScale))
        val boxes = Segmenter.detect(p.mask)
        if (boxes.isEmpty()) return 1f
        val h = median(boxes.map { it.rect.height.toFloat() }) / p.scale
        val want = (160f / h).coerceIn(1f, 4f)
        val capped = minOf(want, settings.maxSide.toFloat() / maxOf(image.width, image.height))
        return (kotlin.math.floor(capped * 4f) / 4f).coerceAtLeast(0.25f)
    }

    /** Proses lengkap tanpa antarmuka: gambar -> font. Dipakai untuk uji dan mode baris perintah. */
    fun imageToFont(
        image: RasterImage,
        order: String,
        imageSettings: ImageSettings? = null,
        vector: VectorSettings = VectorSettings(),
        font: FontSettings = FontSettings(),
    ): Result {
        val settings = imageSettings ?: ImageSettings(scale = suggestScale(image))
        val processed = Binarizer.process(image, settings)
        val boxes = Segmenter.detect(processed.mask, vector.cleanup)
        val specs = assign(boxes, order)
        val traced = specs.map { FontBuilder.trace(processed.mask, it, vector) }
        return Result(processed, specs, traced, FontBuilder.build(traced, font))
    }

    class Result(val processed: ProcessedImage, val specs: List<GlyphSpec>, val traced: List<TracedGlyph>, val font: FontData)
}

/** Gambar contoh lembar huruf, dibuat langsung dengan Java2D (tanpa aset berlisensi). */
object SampleSheet {
    const val ORDER = CharSets.UPPER + CharSets.LOWER + CharSets.DIGITS

    fun render(): RasterImage {
        val lines = listOf("ABCDEFGHIJKLM", "NOPQRSTUVWXYZ", "abcdefghijklm", "nopqrstuvwxyz", "0123456789")
        val w = 1900; val lineH = 190; val h = lineH * lines.size + 120
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = Color(250, 248, 242)
        g.fillRect(0, 0, w, h)
        g.color = Color(20, 20, 24)
        g.font = Font(Font.SANS_SERIF, Font.BOLD, 120)
        val fm = g.fontMetrics
        lines.forEachIndexed { i, text ->
            var x = 70
            val y = 60 + fm.ascent + i * lineH
            for (c in text) {
                g.drawString(c.toString(), x, y)
                x += fm.charWidth(c) + 26
            }
        }
        g.dispose()
        val argb = IntArray(w * h)
        img.getRGB(0, 0, w, h, argb, 0, w)
        return RasterImage(w, h, argb)
    }
}
