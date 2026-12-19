package com.jodmdia.autofontmaker.app

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage

/** Ikon jendela digambar langsung (sama dengan logo di rel kiri). */
object AppIcon {
    fun image(size: Int = 256): BufferedImage {
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        val s = size.toDouble()
        g.color = Color(0xD2, 0x55, 0x2B)
        g.fill(RoundRectangle2D.Double(0.0, 0.0, s, s, s * 0.3, s * 0.3))
        g.color = Color(0xF3, 0xEF, 0xE6)
        g.fill(RoundRectangle2D.Double(s * 0.58, s * 0.58, s * 0.3, s * 0.3, s * 0.12, s * 0.12))
        g.color = Color.WHITE
        g.font = Font(Font.SANS_SERIF, Font.BOLD, (size * 0.44).toInt())
        g.drawString("Af", (s * 0.13).toFloat(), (s * 0.52).toFloat())
        g.dispose()
        return img
    }

    fun painter(): Painter = BitmapPainter(image(128).toComposeImageBitmap())
}
