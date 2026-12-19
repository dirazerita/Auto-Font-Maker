package com.jodmdia.autofontmaker.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jodmdia.autofontmaker.core.CharSets
import com.jodmdia.autofontmaker.core.GlyphSpec
import com.jodmdia.autofontmaker.core.IRect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun Workspace(state: AppState, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(Palette.Card).border(1.dp, Palette.Line, RoundedCornerShape(16.dp)),
    ) {
        // Baris tab + alat
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TabButton("Gambar sumber", Icons.Outlined.Image, state.tab == WorkTab.Image) { state.tab = WorkTab.Image }
            Spacer(Modifier.width(6.dp))
            TabButton("Glif vektor (${state.glyphs.size})", Icons.Outlined.TextFields, state.tab == WorkTab.Glyphs) { state.tab = WorkTab.Glyphs }
            Spacer(Modifier.weight(1f))
            if (state.tab == WorkTab.Image && state.processed != null) {
                Chip("Hitam-putih", state.imageView == ImageView.BlackWhite) { state.imageView = ImageView.BlackWhite }
                Spacer(Modifier.width(4.dp))
                Chip("Asli", state.imageView == ImageView.Original) { state.imageView = ImageView.Original }
                Spacer(Modifier.width(10.dp))
                IconButton(onClick = { state.zoom = max(0.25f, state.zoom / 1.25f) }) { Icon(Icons.Outlined.ZoomOut, "Perkecil") }
                Text("${(state.zoom * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(44.dp), textAlign = TextAlign.Center)
                IconButton(onClick = { state.zoom = min(8f, state.zoom * 1.25f) }) { Icon(Icons.Outlined.ZoomIn, "Perbesar") }
                IconButton(onClick = { state.zoom = 1f }) { Icon(Icons.Outlined.FitScreen, "Pas layar") }
            }
        }
        state.selected?.let { GlyphEditBar(state, it) }
        Box(Modifier.fillMaxWidth().weight(1f).padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
            when (state.tab) {
                WorkTab.Image -> ImageCanvas(state, Modifier.fillMaxSize())
                WorkTab.Glyphs -> GlyphGrid(state, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun TabButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(10.dp))
            .background(if (active) Palette.Ink else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (active) Color.White else Palette.InkSoft, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (active) Color.White else Palette.InkSoft)
    }
}

/** Bilah edit cepat untuk glif terpilih: ganti huruf, tandai huruf turun, hapus. */
@Composable
private fun GlyphEditBar(state: AppState, g: GlyphSpec) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 8.dp)
            .clip(RoundedCornerShape(12.dp)).background(Palette.TerracottaSoft)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Huruf", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.width(8.dp))
        var text by remember(g.id, g.char) { mutableStateOf(g.char?.toString() ?: "") }
        BasicTextField(
            value = text,
            onValueChange = { v ->
                val c = v.lastOrNull { !it.isWhitespace() }
                text = c?.toString() ?: ""
                state.setChar(g.id, c)
            },
            singleLine = true,
            textStyle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = Palette.Ink),
            cursorBrush = SolidColor(Palette.Terracotta),
            modifier = Modifier.width(44.dp).clip(RoundedCornerShape(8.dp)).background(Color.White)
                .border(1.5.dp, Palette.Terracotta, RoundedCornerShape(8.dp)).padding(vertical = 4.dp),
        )
        Spacer(Modifier.width(10.dp))
        Chip("Huruf turun (g j p q y)", g.descender) { state.updateGlyph(g.id) { it.copy(descender = !it.descender) } }
        Spacer(Modifier.width(10.dp))
        Text(
            "${g.rect.width}×${g.rect.height} px · baris ${g.line + 1}",
            style = MaterialTheme.typography.bodySmall, color = Palette.InkSoft,
        )
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { state.deleteGlyph(g.id) }) {
            Icon(Icons.Outlined.Delete, null, tint = Palette.Danger, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Hapus", color = Palette.Danger)
        }
        IconButton(onClick = { state.select(null) }) { Icon(Icons.Outlined.Close, "Tutup") }
    }
}

// ------------------------------------------------------------------- kanvas gambar

private sealed interface DragMode {
    data class Move(val id: Long, val start: IRect) : DragMode
    data class Resize(val id: Long, val start: IRect, val hx: Int, val hy: Int) : DragMode
    data class Create(val x0: Float, val y0: Float) : DragMode
}

@Composable
fun ImageCanvas(state: AppState, modifier: Modifier) {
    val p = state.processed
    val bmp = if (state.imageView == ImageView.Original) state.originalBitmap else state.processedBitmap
    if (p == null || bmp == null) {
        EmptyState(state, modifier)
        return
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.clip(RoundedCornerShape(12.dp)).background(Palette.PaperDeep)) {
        val pad = with(density) { 24.dp.toPx() }
        val viewW = constraints.maxWidth.toFloat(); val viewH = constraints.maxHeight.toFloat()
        val imgW = p.mask.width; val imgH = p.mask.height
        val fit = max(0.01f, min((viewW - pad * 2) / imgW, (viewH - pad * 2) / imgH))
        val scale = fit * state.zoom
        val contentW = imgW * scale + pad * 2
        val contentH = imgH * scale + pad * 2
        val h = rememberScrollState(); val v = rememberScrollState()
        val scaleState = rememberUpdatedState(scale)
        val handleTol = with(density) { 8.dp.toPx() }
        var draft by remember { mutableStateOf<IRect?>(null) }

        fun toImg(o: Offset) = Offset((o.x - pad) / scaleState.value, (o.y - pad) / scaleState.value)

        Box(Modifier.fillMaxSize().horizontalScroll(h).verticalScroll(v)) {
            Canvas(
                Modifier
                    .size(with(density) { contentW.toDp() }, with(density) { contentH.toDp() })
                    .pointerInput(Unit) {
                        detectTapGestures { pos ->
                            val ip = toImg(pos)
                            val hit = state.glyphs.lastOrNull { it.rect.contains(ip.x, ip.y) }
                            state.select(hit?.id)
                        }
                    }
                    .pointerInput(Unit) {
                        var mode: DragMode? = null
                        var total = Offset.Zero
                        detectDragGestures(
                            onDragStart = { pos ->
                                total = Offset.Zero
                                val ip = toImg(pos)
                                val s = scaleState.value
                                val sel = state.selected
                                val handle = sel?.let { hitHandle(it.rect, ip, handleTol / s) }
                                mode = when {
                                    sel != null && handle != null -> DragMode.Resize(sel.id, sel.rect, handle.first, handle.second)
                                    else -> {
                                        val hit = state.glyphs.lastOrNull { it.rect.contains(ip.x, ip.y) }
                                        if (hit != null) { state.select(hit.id); DragMode.Move(hit.id, hit.rect) }
                                        else { state.select(null); DragMode.Create(ip.x, ip.y) }
                                    }
                                }
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                total += amount
                                val s = scaleState.value
                                val dx = (total.x / s).roundToInt(); val dy = (total.y / s).roundToInt()
                                when (val m = mode) {
                                    is DragMode.Move -> state.updateGlyph(m.id, retraceNow = false) {
                                        val r = m.start
                                        val nx = (r.left + dx).coerceIn(0, imgW - r.width)
                                        val ny = (r.top + dy).coerceIn(0, imgH - r.height)
                                        it.copy(rect = IRect(nx, ny, nx + r.width, ny + r.height))
                                    }
                                    is DragMode.Resize -> state.updateGlyph(m.id, retraceNow = false) {
                                        val r = m.start
                                        var l = r.left; var t = r.top; var rr = r.right; var b = r.bottom
                                        if (m.hx < 0) l += dx; if (m.hx > 0) rr += dx
                                        if (m.hy < 0) t += dy; if (m.hy > 0) b += dy
                                        val n = IRect(l, t, rr, b).normalized().clamp(imgW, imgH)
                                        it.copy(rect = if (n.width < 2 || n.height < 2) r else n)
                                    }
                                    is DragMode.Create -> {
                                        val x1 = m.x0 + total.x / s; val y1 = m.y0 + total.y / s
                                        draft = IRect(m.x0.toInt(), m.y0.toInt(), x1.toInt(), y1.toInt()).normalized().clamp(imgW, imgH)
                                    }
                                    null -> Unit
                                }
                            },
                            onDragEnd = {
                                when (mode) {
                                    is DragMode.Move, is DragMode.Resize -> state.retrace()
                                    is DragMode.Create -> draft?.let { if (it.width >= 4 && it.height >= 4) state.addGlyph(it) }
                                    null -> Unit
                                }
                                draft = null; mode = null
                            },
                            onDragCancel = { draft = null; mode = null },
                        )
                    },
            ) {
                drawImage(
                    bmp,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(bmp.width, bmp.height),
                    dstOffset = IntOffset(pad.roundToInt(), pad.roundToInt()),
                    dstSize = IntSize((imgW * scale).roundToInt(), (imgH * scale).roundToInt()),
                    filterQuality = if (scale < 1f) FilterQuality.Medium else FilterQuality.None,
                )
                val selId = state.selectedId
                for (g in state.glyphs) {
                    val r = g.rect
                    val tl = Offset(pad + r.left * scale, pad + r.top * scale)
                    val sz = Size(r.width * scale, r.height * scale)
                    val selected = g.id == selId
                    val color = when {
                        selected -> Palette.Terracotta
                        g.char == null -> Palette.Warn
                        else -> Palette.Teal
                    }
                    drawRect(color.copy(alpha = if (selected) 0.16f else 0.06f), tl, sz)
                    drawRect(color, tl, sz, style = Stroke(width = if (selected) 2.5f else 1.5f))
                    // Label huruf
                    val label = g.char?.toString() ?: "?"
                    val tlRes = measurer.measure(label, TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White))
                    val lw = tlRes.size.width + 8f; val lh = tlRes.size.height.toFloat()
                    drawRect(color, Offset(tl.x, tl.y - lh), Size(lw, lh))
                    drawText(tlRes, topLeft = Offset(tl.x + 4f, tl.y - lh))
                    if (selected) drawHandles(tl, sz)
                }
                draft?.let { r ->
                    drawRect(
                        Palette.Terracotta, Offset(pad + r.left * scale, pad + r.top * scale), Size(r.width * scale, r.height * scale),
                        style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))),
                    )
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(v), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        HorizontalScrollbar(rememberScrollbarAdapter(h), Modifier.align(Alignment.BottomCenter).fillMaxWidth())
    }
}

private fun DrawScope.drawHandles(tl: Offset, sz: Size) {
    val hs = 9f
    for (hx in -1..1) for (hy in -1..1) {
        if (hx == 0 && hy == 0) continue
        val cx = tl.x + sz.width * (hx + 1) / 2f
        val cy = tl.y + sz.height * (hy + 1) / 2f
        drawRect(Color.White, Offset(cx - hs / 2, cy - hs / 2), Size(hs, hs))
        drawRect(Palette.Terracotta, Offset(cx - hs / 2, cy - hs / 2), Size(hs, hs), style = Stroke(2f))
    }
}

/** Handle mana yang disentuh: (-1|0|1, -1|0|1), atau null. */
private fun hitHandle(r: IRect, p: Offset, tol: Float): Pair<Int, Int>? {
    for (hx in -1..1) for (hy in -1..1) {
        if (hx == 0 && hy == 0) continue
        val cx = r.left + r.width * (hx + 1) / 2f
        val cy = r.top + r.height * (hy + 1) / 2f
        if (abs(p.x - cx) <= tol && abs(p.y - cy) <= tol) return hx to hy
    }
    return null
}

@Composable
private fun EmptyState(state: AppState, modifier: Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(Palette.PaperDeep)
            .border(2.dp, Palette.Line, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Aa", style = TextStyle(fontSize = 64.sp, fontWeight = FontWeight.Black, color = Palette.Terracotta))
            Text("Seret gambar lembar huruf ke sini", style = MaterialTheme.typography.titleMedium)
            Text(
                "PNG, JPG, WEBP atau SVG · atau tekan Ctrl+V untuk menempel dari clipboard",
                style = MaterialTheme.typography.bodyMedium, color = Palette.InkSoft,
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.Button(
                    onClick = { state.requestOpen() },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Palette.Terracotta),
                ) { Text("Buka gambar…") }
                androidx.compose.material3.OutlinedButton(onClick = { state.loadSample() }) { Text("Pakai gambar contoh") }
            }
        }
    }
}

// ------------------------------------------------------------------- grid glif

@Composable
fun GlyphGrid(state: AppState, modifier: Modifier) {
    if (state.glyphs.isEmpty()) {
        EmptyState(state, modifier)
        return
    }
    val gridState = rememberLazyGridState()
    Box(modifier) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            state = gridState,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize().padding(end = 10.dp),
        ) {
            items(state.glyphs.sortedWith(compareBy({ it.line }, { it.rect.left })), key = { it.id }) { g ->
                GlyphCard(state, g)
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(gridState), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
private fun GlyphCard(state: AppState, g: GlyphSpec) {
    val selected = state.selectedId == g.id
    val fg = state.fontGlyphFor(g.id)
    val font = state.font
    val traced = state.traced[g.id]
    val duplicate = g.char != null && state.glyphs.count { it.char == g.char } > 1
    Column(
        Modifier.clip(RoundedCornerShape(12.dp))
            .background(if (selected) Palette.TerracottaSoft else Palette.Paper)
            .border(if (selected) 2.dp else 1.dp, if (selected) Palette.Terracotta else Palette.Line, RoundedCornerShape(12.dp))
            .clickable { state.select(if (selected) null else g.id) }
            .padding(8.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
            if (fg != null && font != null) {
                val asc = font.info.ascender.toFloat(); val desc = font.info.descender.toFloat()
                val em = asc - desc
                val k = min(size.height / em, size.width / max(fg.advance.toFloat(), em * 0.4f)) * 0.92f
                val ox = (size.width - fg.advance * k) / 2
                val oy = (size.height - em * k) / 2
                val baseY = oy + asc * k
                drawLine(Palette.Teal.copy(alpha = 0.5f), Offset(0f, baseY), Offset(size.width, baseY), strokeWidth = 1f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))
                val path = buildGlyphPath(fg.contours.map { it.toPts() }, { ox + it * k }, { baseY - it * k })
                drawPath(path, Palette.Ink)
            } else if (traced != null && !traced.isEmpty) {
                val w = traced.inkWidth.toFloat(); val hh = traced.inkHeight.toFloat()
                val k = min(size.width / w, size.height / hh) * 0.8f
                val ox = (size.width - w * k) / 2 - traced.minX.toFloat() * k
                val oy = (size.height - hh * k) / 2 - traced.minY.toFloat() * k
                val path = buildGlyphPath(traced.contours.map { it.points.toCurvePts() }, { ox + it * k }, { oy + it * k })
                drawPath(path, Palette.InkFaint)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                g.char?.toString() ?: "?",
                style = MaterialTheme.typography.titleSmall,
                color = when { g.char == null || duplicate -> Palette.Warn; else -> Palette.Ink },
            )
            Spacer(Modifier.width(4.dp))
            Text(
                when {
                    g.char == null -> "belum diberi huruf"
                    duplicate -> "huruf ganda"
                    g.descender -> "turun"
                    else -> ""
                },
                style = MaterialTheme.typography.labelSmall, color = Palette.InkFaint, maxLines = 1,
            )
        }
    }
}
