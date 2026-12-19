package com.jodmdia.autofontmaker.app

import com.jodmdia.autofontmaker.core.FontSettings
import com.jodmdia.autofontmaker.core.FontWriter
import com.jodmdia.autofontmaker.core.Pipeline
import com.jodmdia.autofontmaker.core.SvgExporter
import java.io.File
import kotlin.system.exitProcess

/**
 * Mode baris perintah, berguna untuk uji cepat tanpa jendela:
 *   AutoFontMaker --cli gambar.png hasil.ttf [urutan-karakter] [nama-font]
 * Ekstensi hasil menentukan format: .ttf, .otf atau .zip (SVG).
 */
object Cli {
    fun run(args: List<String>) {
        if (args.size < 2) {
            println("Pakai: --cli <gambar> <hasil.ttf|.otf|.zip> [urutan] [nama]")
            exitProcess(2)
        }
        val input = File(args[0]); val out = File(args[1])
        val order = args.getOrNull(2) ?: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val name = args.getOrNull(3) ?: input.nameWithoutExtension
        val img = ImageLoader.load(input)
        val r = Pipeline.imageToFont(img.raster, order, font = FontSettings(familyName = name))
        val bytes = when (out.extension.lowercase()) {
            "otf" -> FontWriter.writeOtf(r.font)
            "zip" -> SvgExporter.zip(r.font)
            else -> FontWriter.writeTtf(r.font)
        }
        out.writeBytes(bytes)
        println("${r.specs.size} karakter terdeteksi, ${r.font.glyphs.size - 2} glif ditulis ke ${out.path} (${bytes.size} byte)")
    }
}
