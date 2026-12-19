package com.jodmdia.autofontmaker.app

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.jodmdia.autofontmaker.core.BitMask
import com.jodmdia.autofontmaker.core.RasterImage
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.jetbrains.skia.svg.SVGDOM
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.roundToInt

/** Gambar sumber yang sudah dimuat. */
class SourceImage(val name: String, val raster: RasterImage, val format: String)

object ImageLoader {
    val extensions = listOf("png", "jpg", "jpeg", "webp", "svg", "bmp", "gif")

    fun load(file: File): SourceImage {
        val bytes = file.readBytes()
        val ext = file.extension.lowercase()
        return SourceImage(file.name, decode(bytes, ext), ext.uppercase())
    }

    fun decode(bytes: ByteArray, ext: String = ""): RasterImage {
        val looksSvg = ext == "svg" || String(bytes, 0, minOf(bytes.size, 512), Charsets.UTF_8).contains("<svg")
        if (looksSvg) return decodeSvg(bytes)
        // PNG/JPG/WEBP/GIF/BMP lewat Skia (mendukung WEBP), cadangan lewat ImageIO.
        val skia = runCatching { Image.makeFromEncoded(bytes) }.getOrNull()
        if (skia != null) return fromBuffered(skia.toComposeImageBitmap().toAwtImage())
        val awt = ImageIO.read(bytes.inputStream()) ?: error("Format gambar tidak dikenali")
        return fromBuffered(awt)
    }

    private fun decodeSvg(bytes: ByteArray): RasterImage {
        val dom = SVGDOM(Data.makeFromBytes(bytes))
        val root = dom.root
        var w = root?.width?.value ?: 0f
        var h = root?.height?.value ?: 0f
        val vb = root?.viewBox
        if ((w <= 1f || h <= 1f) && vb != null) { w = vb.width; h = vb.height }
        if (w <= 1f || h <= 1f) { w = 1600f; h = 1600f }
        // Render cukup besar supaya tepi huruf halus.
        val k = 2400f / max(w, h)
        val outW = (w * k).roundToInt().coerceAtLeast(1)
        val outH = (h * k).roundToInt().coerceAtLeast(1)
        val surface = Surface.makeRasterN32Premul(outW, outH)
        surface.canvas.clear(0xFFFFFFFF.toInt())
        surface.canvas.scale(k, k)
        dom.setContainerSize(w, h)
        dom.render(surface.canvas)
        return fromBuffered(surface.makeImageSnapshot().toComposeImageBitmap().toAwtImage())
    }

    fun fromBuffered(img: java.awt.Image): RasterImage {
        val w = img.getWidth(null); val h = img.getHeight(null)
        require(w > 0 && h > 0) { "Gambar kosong" }
        val bi = if (img is BufferedImage && img.type == BufferedImage.TYPE_INT_ARGB) img else {
            val b = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
            val g = b.createGraphics(); g.drawImage(img, 0, 0, null); g.dispose(); b
        }
        val argb = IntArray(w * h)
        bi.getRGB(0, 0, w, h, argb, 0, w)
        return RasterImage(w, h, argb)
    }

    /** Ambil gambar dari clipboard: data gambar langsung atau file gambar yang disalin. */
    fun fromClipboard(): SourceImage? {
        val cb = Toolkit.getDefaultToolkit().systemClipboard
        if (cb.isDataFlavorAvailable(DataFlavor.imageFlavor)) {
            val img = cb.getData(DataFlavor.imageFlavor) as? java.awt.Image ?: return null
            return SourceImage("Tempelan clipboard", fromBuffered(img), "PNG")
        }
        if (cb.isDataFlavorAvailable(DataFlavor.javaFileListFlavor)) {
            @Suppress("UNCHECKED_CAST")
            val files = cb.getData(DataFlavor.javaFileListFlavor) as? List<File> ?: return null
            val f = files.firstOrNull { it.extension.lowercase() in extensions } ?: return null
            return load(f)
        }
        return null
    }
}

object Bitmaps {
    /** Hitam-putih untuk ditampilkan: tinta gelap di atas kertas putih. */
    fun mask(m: BitMask): ImageBitmap {
        val bi = BufferedImage(m.width, m.height, BufferedImage.TYPE_INT_ARGB)
        val ink = 0xFF1D1B19.toInt(); val paper = 0xFFFFFFFF.toInt()
        val px = IntArray(m.width * m.height) { if (m.bits[it]) ink else paper }
        bi.setRGB(0, 0, m.width, m.height, px, 0, m.width)
        return bi.toComposeImageBitmap()
    }

    fun raster(r: RasterImage): ImageBitmap {
        val bi = BufferedImage(r.width, r.height, BufferedImage.TYPE_INT_ARGB)
        bi.setRGB(0, 0, r.width, r.height, r.argb, 0, r.width)
        return bi.toComposeImageBitmap()
    }
}

object Dialogs {
    fun openImage(parent: Frame?): File? {
        val d = FileDialog(parent, "Pilih gambar lembar huruf", FileDialog.LOAD)
        d.file = ImageLoader.extensions.joinToString(";") { "*.$it" }
        d.setFilenameFilter { _, name -> name.substringAfterLast('.', "").lowercase() in ImageLoader.extensions }
        d.isVisible = true
        val f = d.file ?: return null
        return File(d.directory, f)
    }

    fun save(parent: Frame?, title: String, suggested: String, ext: String): File? {
        val d = FileDialog(parent, title, FileDialog.SAVE)
        d.file = suggested
        d.isVisible = true
        val f = d.file ?: return null
        val file = File(d.directory, f)
        return if (file.extension.equals(ext, ignoreCase = true)) file else File(file.parentFile, "${file.name}.$ext")
    }
}

fun safeFileName(name: String): String =
    name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").ifEmpty { "Font Saya" }
