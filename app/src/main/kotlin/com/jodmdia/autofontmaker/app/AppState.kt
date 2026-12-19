package com.jodmdia.autofontmaker.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import com.jodmdia.autofontmaker.core.Binarizer
import com.jodmdia.autofontmaker.core.CharSets
import com.jodmdia.autofontmaker.core.FontBuilder
import com.jodmdia.autofontmaker.core.FontData
import com.jodmdia.autofontmaker.core.FontGlyph
import com.jodmdia.autofontmaker.core.FontSettings
import com.jodmdia.autofontmaker.core.FontWriter
import com.jodmdia.autofontmaker.core.GlyphSpec
import com.jodmdia.autofontmaker.core.IRect
import com.jodmdia.autofontmaker.core.ImageSettings
import com.jodmdia.autofontmaker.core.Pipeline
import com.jodmdia.autofontmaker.core.ProcessedImage
import com.jodmdia.autofontmaker.core.SampleSheet
import com.jodmdia.autofontmaker.core.Segmenter
import com.jodmdia.autofontmaker.core.SvgExporter
import com.jodmdia.autofontmaker.core.TracedGlyph
import com.jodmdia.autofontmaker.core.VectorSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class WorkTab { Image, Glyphs }
enum class ImageView { BlackWhite, Original }

/** Seluruh status aplikasi. Semua perubahan dilakukan di thread UI; kerja berat di Dispatchers.Default. */
class AppState(private val scope: CoroutineScope) {
    var source by mutableStateOf<SourceImage?>(null); private set
    var originalBitmap by mutableStateOf<ImageBitmap?>(null); private set
    var processed by mutableStateOf<ProcessedImage?>(null); private set
    var processedBitmap by mutableStateOf<ImageBitmap?>(null); private set

    // Pengaturan gambar
    var autoThreshold by mutableStateOf(true)
    var threshold by mutableStateOf(128)
    var invert by mutableStateOf(false)
    var autoInvert by mutableStateOf(true)
    var scale by mutableStateOf(1f)

    // Pengaturan vektor & font
    var thickness by mutableStateOf(0f)
    var smoothing by mutableStateOf(1f)
    var cleanup by mutableStateOf(2f)
    var fontName by mutableStateOf("Font Saya")
    var letterSpacing by mutableStateOf(0)
    var spaceWidth by mutableStateOf(280)
    var fillMissingCase by mutableStateOf(true)
    var charOrder by mutableStateOf(CharSets.UPPER + CharSets.LOWER + CharSets.DIGITS)

    // Glif
    val glyphs = mutableStateListOf<GlyphSpec>()
    var selectedId by mutableStateOf<Long?>(null)
    var traced by mutableStateOf<Map<Long, TracedGlyph>>(emptyMap()); private set
    var font by mutableStateOf<FontData?>(null); private set
    var ttf by mutableStateOf<ByteArray?>(null); private set
    var fontVersion by mutableStateOf(0); private set

    // Tampilan
    var tab by mutableStateOf(WorkTab.Image)
    var imageView by mutableStateOf(ImageView.BlackWhite)
    var zoom by mutableStateOf(1f)
    var previewText by mutableStateOf("Ayo ketik di sini 123")
    var previewSize by mutableStateOf(48f)
    var busy by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    var showHelp by mutableStateOf(false)
    /** Diisi oleh jendela utama: membuka dialog pilih file. */
    var openRequest: () -> Unit = {}

    fun requestOpen() = openRequest()

    private var processJob: Job? = null
    private var traceJob: Job? = null
    private val traceCache = HashMap<TraceKey, TracedGlyph>()
    private var processedVersion = 0

    private data class TraceKey(val version: Int, val rect: IRect, val vector: VectorSettings)

    val selected: GlyphSpec? get() = glyphs.firstOrNull { it.id == selectedId }
    val activeGlyphCount: Int get() = (font?.glyphs?.size ?: 2) - 2

    fun fontGlyphFor(id: Long): FontGlyph? = font?.glyphs?.firstOrNull { it.sourceId == id }

    fun imageSettings() = ImageSettings(
        scale = scale, threshold = if (autoThreshold) null else threshold, invert = invert, autoInvert = autoInvert,
    )

    fun vectorSettings() = VectorSettings(thickness, smoothing, cleanup)

    fun fontSettings() = FontSettings(
        familyName = fontName, letterSpacing = letterSpacing, spaceWidth = spaceWidth, fillMissingCase = fillMissingCase,
    )

    // ---------------------------------------------------------------- memuat

    fun loadFile(file: File) = runSafely("Gagal membuka ${file.name}") {
        val img = withContext(Dispatchers.IO) { ImageLoader.load(file) }
        applySource(img)
    }

    fun pasteFromClipboard() = runSafely("Gagal menempel dari clipboard") {
        val img = withContext(Dispatchers.IO) { ImageLoader.fromClipboard() }
        if (img == null) message = "Clipboard tidak berisi gambar. Salin gambar dulu, lalu tekan Ctrl+V."
        else applySource(img)
    }

    fun loadSample() = runSafely("Gagal membuat gambar contoh") {
        val raster = withContext(Dispatchers.Default) { SampleSheet.render() }
        charOrder = SampleSheet.ORDER
        if (fontName.isBlank() || fontName == "Font Saya") fontName = "Font Contoh"
        applySource(SourceImage("Contoh lembar huruf", raster, "PNG"))
    }

    private fun applySource(img: SourceImage) {
        source = img
        originalBitmap = Bitmaps.raster(img.raster)
        zoom = 1f
        tab = WorkTab.Image
        glyphs.clear(); selectedId = null; processed = null; processedBitmap = null; font = null; ttf = null; traced = emptyMap()
        // Huruf yang kecil di gambar diperbesar otomatis supaya hasil lacak lebih halus.
        val settings = imageSettings()
        scope.launch {
            busy = true
            scale = try { withContext(Dispatchers.Default) { Pipeline.suggestScale(img.raster, settings) } } finally { busy = false }
            reprocess(redetect = true)
        }
    }

    fun reset() {
        processJob?.cancel(); traceJob?.cancel()
        source = null; originalBitmap = null; processed = null; processedBitmap = null
        glyphs.clear(); selectedId = null; traced = emptyMap(); font = null; ttf = null
        traceCache.clear()
        autoThreshold = true; threshold = 128; invert = false; autoInvert = true; scale = 1f
        thickness = 0f; smoothing = 1f; cleanup = 2f; letterSpacing = 0; spaceWidth = 280
        tab = WorkTab.Image; zoom = 1f
    }

    // ---------------------------------------------------------------- olah gambar

    /**
     * Proses ulang hitam-putih. [redetect] = cari ulang kotak huruf (kotak lama dibuang).
     * Kalau tidak, kotak yang ada dipertahankan (dan diskala kalau resolusi berubah).
     */
    fun reprocess(redetect: Boolean = true) {
        val src = source ?: return
        val settings = imageSettings()
        val order = charOrder
        val clean = cleanup
        val oldScale = processed?.scale
        processJob?.cancel()
        processJob = scope.launch {
            busy = true
            try {
                val detect = redetect || glyphs.isEmpty()
                val (p, bmp, boxes) = withContext(Dispatchers.Default) {
                    val p = Binarizer.process(src.raster, settings)
                    val bmp = Bitmaps.mask(p.mask)
                    val boxes = if (detect) Pipeline.assign(Segmenter.detect(p.mask, clean), order) else null
                    Triple(p, bmp, boxes)
                }
                processedVersion++
                synchronized(traceCache) { traceCache.clear() }
                processed = p
                processedBitmap = bmp
                if (autoThreshold) threshold = p.threshold
                if (boxes != null) {
                    glyphs.clear(); glyphs.addAll(boxes)
                    selectedId = null
                    message = if (boxes.isEmpty()) "Tidak ada huruf terdeteksi. Coba atur ambang batas atau balik warna."
                    else "${boxes.size} karakter terdeteksi."
                } else if (oldScale != null && oldScale != p.scale) {
                    val k = p.scale / oldScale
                    val w = p.mask.width; val h = p.mask.height
                    val scaled = glyphs.map { g ->
                        val r = g.rect
                        g.copy(rect = IRect((r.left * k).toInt(), (r.top * k).toInt(), (r.right * k).toInt(), (r.bottom * k).toInt()).clamp(w, h))
                    }
                    glyphs.clear(); glyphs.addAll(scaled)
                }
            } finally {
                busy = false
            }
            retrace(immediate = true)
        }
    }

    /** Beri ulang huruf sesuai urutan karakter, mengikuti urutan baca kotak sekarang. */
    fun reassignChars() {
        val chars = charOrder.filter { !it.isWhitespace() }
        val sorted = glyphs.sortedWith(compareBy({ it.line }, { it.rect.left }))
        val newList = sorted.mapIndexed { i, g ->
            val c = chars.getOrNull(i)
            g.copy(char = c, descender = CharSets.isDescender(c))
        }
        glyphs.clear(); glyphs.addAll(newList)
        retrace()
    }

    // ---------------------------------------------------------------- edit glif

    fun select(id: Long?) { selectedId = id }

    fun updateGlyph(id: Long, retraceNow: Boolean = true, f: (GlyphSpec) -> GlyphSpec) {
        val i = glyphs.indexOfFirst { it.id == id }
        if (i < 0) return
        glyphs[i] = f(glyphs[i])
        if (retraceNow) retrace()
    }

    fun setChar(id: Long, c: Char?) = updateGlyph(id) {
        val desc = if (c != null && CharSets.isDescender(c)) true else if (CharSets.isDescender(it.char)) false else it.descender
        it.copy(char = c, descender = desc)
    }

    fun deleteGlyph(id: Long) {
        glyphs.removeAll { it.id == id }
        if (selectedId == id) selectedId = null
        retrace()
    }

    fun addGlyph(rect: IRect): Long {
        val used = glyphs.mapNotNull { it.char }.toSet()
        val next = charOrder.firstOrNull { !it.isWhitespace() && it !in used }
        val line = nearestLine(rect)
        val g = GlyphSpec(Pipeline.newId(), next, rect, CharSets.isDescender(next), line)
        glyphs.add(g)
        selectedId = g.id
        retrace()
        return g.id
    }

    private fun nearestLine(r: IRect): Int {
        if (glyphs.isEmpty()) return 0
        return glyphs.groupBy { it.line }
            .minByOrNull { (_, g) -> g.map { kotlin.math.abs(it.rect.centerY - r.centerY) }.average() }!!.key
    }

    // ---------------------------------------------------------------- lacak & font

    fun retrace(immediate: Boolean = false) {
        val p = processed ?: return
        val specs = glyphs.toList()
        val vector = vectorSettings()
        val fs = fontSettings()
        val version = processedVersion
        traceJob?.cancel()
        traceJob = scope.launch {
            if (!immediate) delay(220)
            busy = true
            try {
                val result = withContext(Dispatchers.Default) {
                    val cacheSnapshot = synchronized(traceCache) { HashMap(traceCache) }
                    val tracedList = coroutineScope {
                        specs.map { spec ->
                            async {
                                val key = TraceKey(version, spec.rect, vector)
                                val hit = cacheSnapshot[key]
                                val t = if (hit != null) TracedGlyph(spec, hit.contours) else FontBuilder.trace(p.mask, spec, vector)
                                key to t
                            }
                        }.awaitAll()
                    }
                    synchronized(traceCache) {
                        if (traceCache.size > 4000) traceCache.clear()
                        tracedList.forEach { (k, t) -> traceCache[k] = t }
                    }
                    val list = tracedList.map { it.second }
                    val f = FontBuilder.build(list, fs)
                    Triple(list.associateBy { it.spec.id }, f, FontWriter.writeTtf(f))
                }
                traced = result.first
                font = result.second
                ttf = result.third
                fontVersion++
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                message = "Gagal membuat vektor: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    /** Ubah pengaturan font tanpa melacak ulang (cache dipakai). */
    fun rebuildFont() = retrace()

    // ---------------------------------------------------------------- ekspor

    fun exportTtf(file: File) = export(file) { FontWriter.writeTtf(it) }
    fun exportOtf(file: File) = export(file) { FontWriter.writeOtf(it) }
    fun exportSvg(file: File) = export(file) { SvgExporter.zip(it) }

    private fun export(file: File, make: (FontData) -> ByteArray) {
        val f = font
        if (f == null || f.glyphs.size <= 2) { message = "Belum ada glif untuk diekspor."; return }
        runSafely("Gagal menyimpan ${file.name}") {
            val bytes = withContext(Dispatchers.IO) { make(f).also { file.writeBytes(it) } }
            message = "Tersimpan: ${file.name} (${formatSize(bytes.size)})"
        }
    }

    private fun runSafely(errorPrefix: String, block: suspend () -> Unit) {
        scope.launch {
            try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) {
                message = "$errorPrefix: ${e.message ?: e::class.simpleName}"
            }
        }
    }
}

fun formatSize(bytes: Int): String =
    if (bytes < 1024) "$bytes B" else if (bytes < 1024 * 1024) "%.1f KB".format(bytes / 1024.0) else "%.2f MB".format(bytes / 1048576.0)
