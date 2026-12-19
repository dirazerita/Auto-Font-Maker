package com.jodmdia.autofontmaker.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jodmdia.autofontmaker.core.CharSets
import kotlin.math.roundToInt

// ------------------------------------------------------------------- rel kiri

@Composable
fun SideRail(state: AppState, onOpen: () -> Unit) {
    Column(
        Modifier.fillMaxHeight().width(84.dp).background(Palette.Rail).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Logo()
        Spacer(Modifier.height(14.dp))
        RailButton("Buka", Icons.Outlined.FolderOpen, onOpen)
        RailButton("Tempel", Icons.Outlined.ContentPaste) { state.pasteFromClipboard() }
        RailButton("Contoh", Icons.Outlined.AutoAwesome) { state.loadSample() }
        Spacer(Modifier.weight(1f))
        RailButton("Bantuan", Icons.Outlined.Info) { state.showHelp = true }
        RailButton("Reset", Icons.Outlined.RestartAlt) { state.reset() }
    }
}

@Composable
private fun Logo() {
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.size(46.dp)) {
        drawRoundRect(Palette.Terracotta, cornerRadius = CornerRadius(14f, 14f))
        drawRoundRect(Palette.Paper, topLeft = Offset(size.width * 0.58f, size.height * 0.58f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.3f, size.height * 0.3f), cornerRadius = CornerRadius(6f, 6f))
        val t = measurer.measure("Af", TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color.White))
        drawText(t, topLeft = Offset(size.width * 0.14f, size.height * 0.1f))
    }
}

@Composable
private fun RailButton(label: String, icon: ImageVector, onClick: () -> Unit) {
    Column(
        Modifier.width(70.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = Palette.Paper, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.Paper.copy(alpha = 0.8f))
    }
}

// ------------------------------------------------------------------- kepala

@Composable
fun Header(state: AppState) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Auto Font Maker", style = MaterialTheme.typography.titleLarge)
            Text(
                "Ubah lembar tulisan atau desain huruf menjadi font siap pakai",
                style = MaterialTheme.typography.bodyMedium, color = Palette.InkSoft,
            )
        }
        val hasImage = state.processed != null
        val hasGlyphs = state.activeGlyphCount > 0
        StepPill(1, "Gambar", done = hasImage, current = !hasImage)
        StepLine()
        StepPill(2, "Lacak & edit", done = hasGlyphs, current = hasImage && !hasGlyphs)
        StepLine()
        StepPill(3, "Simpan font", done = false, current = hasGlyphs)
    }
}

@Composable
private fun StepPill(n: Int, label: String, done: Boolean, current: Boolean) {
    Row(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (current) Palette.Ink else if (done) Palette.TealSoft else Palette.PaperDeep)
            .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(if (done) Palette.Teal else if (current) Palette.Terracotta else Palette.Line),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
            else Text("$n", style = MaterialTheme.typography.labelMedium, color = Color.White)
        }
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (current) Color.White else Palette.Ink)
    }
}

@Composable
private fun StepLine() {
    Box(Modifier.width(18.dp).height(2.dp).background(Palette.Line))
}

// ------------------------------------------------------------------- panel pengaturan

@Composable
fun Inspector(state: AppState, onExport: (String) -> Unit, modifier: Modifier = Modifier) {
    val scroll = rememberScrollState()
    Box(modifier) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ImageSection(state)
            OrderSection(state)
            VectorSection(state)
            FontSection(state)
            ExportSection(state, onExport)
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
private fun ImageSection(state: AppState) {
    Section("Hitam-putih", Icons.Outlined.Contrast) {
        LabeledSwitch("Ambang otomatis", state.autoThreshold, "Menghitung batas gelap-terang sendiri") {
            state.autoThreshold = it; state.reprocess(redetect = false)
        }
        LabeledSlider(
            "Ambang batas", "${state.threshold}", state.threshold.toFloat(), 1f..254f,
            enabled = !state.autoThreshold,
            onChange = { state.threshold = it.roundToInt() },
            onFinished = { state.reprocess(redetect = false) },
        )
        LabeledSwitch("Balik warna", state.invert, "Untuk tulisan terang di latar gelap") {
            state.invert = it; state.reprocess(redetect = false)
        }
        val src = state.source
        val dims = state.processed?.let { "${it.mask.width}×${it.mask.height}" } ?: "-"
        LabeledSlider(
            "Skala resolusi ($dims)", "%.2fx".format(state.scale), state.scale, 0.5f..4f, steps = 13,
            enabled = src != null,
            onChange = { state.scale = (it * 4).roundToInt() / 4f },
            onFinished = { state.reprocess(redetect = false) },
        )
    }
}

@Composable
private fun OrderSection(state: AppState) {
    Section("Urutan karakter", Icons.Outlined.SortByAlpha) {
        Text(
            "Kotak diberi huruf sesuai urutan baca: baris atas ke bawah, kiri ke kanan.",
            style = MaterialTheme.typography.bodySmall, color = Palette.InkSoft,
        )
        var open by remember { mutableStateOf(false) }
        val presetName = CharSets.presets.firstOrNull { it.second == state.charOrder }?.first ?: "Kustom"
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Pola: $presetName", modifier = Modifier.weight(1f))
                Text("▾")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                CharSets.presets.forEach { (name, chars) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = { open = false; state.charOrder = chars; state.reassignChars() })
                }
            }
        }
        OutlinedTextField(
            value = state.charOrder,
            onValueChange = { state.charOrder = it },
            label = { Text("Urutan (boleh diketik sendiri)") },
            singleLine = true,
            textStyle = TextStyle(fontSize = 13.sp, fontFamily = FontFamily.Monospace),
            modifier = Modifier.fillMaxWidth(),
            colors = fieldColors(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val pad = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            Button(
                onClick = { state.reassignChars() }, modifier = Modifier.weight(1f), contentPadding = pad,
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal),
            ) { Text("Terapkan", maxLines = 1) }
            OutlinedButton(
                onClick = { state.reprocess(redetect = true) }, modifier = Modifier.weight(1f), contentPadding = pad,
                enabled = state.source != null,
            ) { Text("Deteksi ulang", maxLines = 1) }
        }
        val count = state.glyphs.size
        val unassigned = state.glyphs.count { it.char == null }
        Text(
            buildString {
                append("$count kotak terdeteksi")
                if (unassigned > 0) append(" · $unassigned belum diberi huruf")
            },
            style = MaterialTheme.typography.bodySmall, color = if (unassigned > 0) Palette.Warn else Palette.InkSoft,
        )
    }
}

@Composable
private fun VectorSection(state: AppState) {
    Section("Vektor", Icons.Outlined.Gesture) {
        LabeledSlider(
            "Ketebalan", (if (state.thickness > 0) "+" else "") + "%.1f px".format(state.thickness), state.thickness, -4f..4f, steps = 15,
            onChange = { state.thickness = (it * 2).roundToInt() / 2f }, onFinished = { state.retrace() },
        )
        LabeledSlider(
            "Kehalusan kurva", "%.1f".format(state.smoothing), state.smoothing, 0f..2f, steps = 19,
            onChange = { state.smoothing = (it * 10).roundToInt() / 10f }, onFinished = { state.retrace() },
        )
        LabeledSlider(
            "Perapian (bintik & lubang kecil)", "%.0f".format(state.cleanup), state.cleanup, 0f..10f, steps = 9,
            onChange = { state.cleanup = it.roundToInt().toFloat() }, onFinished = { state.retrace() },
        )
    }
}

@Composable
private fun FontSection(state: AppState) {
    Section("Font", Icons.Outlined.FontDownload) {
        OutlinedTextField(
            value = state.fontName,
            onValueChange = { state.fontName = it.take(48); state.rebuildFont() },
            label = { Text("Nama font") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = fieldColors(),
        )
        LabeledSlider(
            "Jarak antarhuruf", "${state.letterSpacing}", state.letterSpacing.toFloat(), -100f..300f,
            onChange = { state.letterSpacing = (it / 5).roundToInt() * 5 }, onFinished = { state.rebuildFont() },
        )
        LabeledSlider(
            "Lebar spasi", "${state.spaceWidth}", state.spaceWidth.toFloat(), 80f..700f,
            onChange = { state.spaceWidth = (it / 10).roundToInt() * 10 }, onFinished = { state.rebuildFont() },
        )
        LabeledSwitch("Isi huruf besar/kecil yang kosong", state.fillMissingCase, "Mis. hanya ada A–Z: huruf a–z ikut memakai bentuk yang sama") {
            state.fillMissingCase = it; state.rebuildFont()
        }
    }
}

@Composable
private fun ExportSection(state: AppState, onExport: (String) -> Unit) {
    Section("Simpan", Icons.Outlined.Download) {
        val ready = state.activeGlyphCount > 0
        Button(
            onClick = { onExport("ttf") },
            enabled = ready,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Palette.Terracotta),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Simpan font .TTF", style = MaterialTheme.typography.titleSmall, color = Color.White)
                Text("Bisa dipasang di Windows, Mac, Canva, CapCut", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onExport("otf") }, enabled = ready, modifier = Modifier.weight(1f)) { Text(".OTF") }
            OutlinedButton(onClick = { onExport("svg") }, enabled = ready, modifier = Modifier.weight(1f)) { Text("SVG (.zip)") }
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Palette.Terracotta,
    unfocusedBorderColor = Palette.Line,
    focusedLabelColor = Palette.Terracotta,
    cursorColor = Palette.Terracotta,
)

// ------------------------------------------------------------------- pratinjau

@Composable
fun PreviewPanel(state: AppState, modifier: Modifier = Modifier) {
    val bytes = state.ttf
    val version = state.fontVersion
    val family = remember(version, bytes) {
        if (bytes == null || state.activeGlyphCount == 0) null
        else runCatching { FontFamily(Font("auto-font-maker-preview-$version", bytes)) }.getOrNull()
    }
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(Palette.Ink).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Uji coba langsung", style = MaterialTheme.typography.titleSmall, color = Palette.Paper)
            Spacer(Modifier.width(12.dp))
            DarkChip("Abc") { state.previewText = "Abc Def Ghi jkl mno pqr" }
            DarkChip("ABC") { state.previewText = "ABCDEFGHIJKLMNOPQRSTUVWXYZ" }
            DarkChip("abc") { state.previewText = "abcdefghijklmnopqrstuvwxyz" }
            DarkChip("123") { state.previewText = "0123456789" }
            Spacer(Modifier.weight(1f))
            Text("${state.previewSize.roundToInt()} px", style = MaterialTheme.typography.labelMedium, color = Palette.Paper)
            Box(Modifier.width(180.dp)) {
                androidx.compose.material3.Slider(
                    value = state.previewSize, onValueChange = { state.previewSize = it }, valueRange = 12f..160f,
                    colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = Palette.Terracotta, activeTrackColor = Palette.Terracotta, inactiveTrackColor = Palette.InkSoft),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.text.BasicTextField(
                value = state.previewText,
                onValueChange = { state.previewText = it },
                singleLine = true,
                textStyle = TextStyle(fontSize = 13.sp, color = Palette.Paper),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(Palette.Terracotta),
                modifier = Modifier.width(260.dp).clip(RoundedCornerShape(8.dp)).background(Palette.Rail)
                    .border(1.dp, Palette.InkSoft, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
            )
            Spacer(Modifier.width(14.dp))
            Box(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                if (family != null) {
                    Text(
                        state.previewText.ifEmpty { " " },
                        style = TextStyle(fontFamily = family, fontSize = state.previewSize.sp, color = Color.White),
                        maxLines = 1,
                        softWrap = false,
                    )
                } else {
                    Text("Pratinjau muncul setelah huruf terdeteksi.", style = MaterialTheme.typography.bodyMedium, color = Palette.InkFaint)
                }
            }
        }
    }
}

@Composable
private fun DarkChip(text: String, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = Palette.Paper,
        modifier = Modifier.padding(end = 6.dp).clip(RoundedCornerShape(50)).background(Palette.InkSoft.copy(alpha = 0.6f))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

// ------------------------------------------------------------------- bilah status

@Composable
fun StatusBar(state: AppState) {
    Column {
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = Palette.Terracotta, trackColor = Palette.PaperDeep)
        else Spacer(Modifier.height(2.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val src = state.source
            val text = buildList {
                if (src != null) add("${src.name} (${src.raster.width}×${src.raster.height}px, ${src.format})")
                else add("Belum ada gambar")
                if (state.glyphs.isNotEmpty()) add("${state.glyphs.size} karakter terlacak")
                state.ttf?.let { if (state.activeGlyphCount > 0) add("${safeFileName(state.fontName)}.ttf · ${formatSize(it.size)} · ${state.activeGlyphCount} glif aktif") }
            }.joinToString("  •  ")
            Text(text, style = MaterialTheme.typography.bodySmall, color = Palette.InkSoft, modifier = Modifier.weight(1f), maxLines = 1)
            state.message?.let {
                Text(
                    it, style = MaterialTheme.typography.bodySmall, color = Palette.Ink,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Palette.TealSoft)
                        .clickable { state.message = null }.padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }
    }
}

// ------------------------------------------------------------------- bantuan

@Composable
fun HelpDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Mengerti") } },
        title = { Text("Cara memakai Auto Font Maker") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "1. Buka atau seret gambar lembar huruf (PNG, JPG, WEBP, SVG), atau tempel dengan Ctrl+V.",
                    "2. Gambar diubah otomatis menjadi hitam-putih dan setiap huruf dikotaki.",
                    "3. Pilih pola urutan karakter yang sesuai dengan lembar Anda (mis. A–Z 0–9), lalu Terapkan urutan.",
                    "4. Klik kotak untuk memilih. Seret kotak untuk memindah, seret titik sudut untuk mengubah ukuran, tombol Delete untuk menghapus.",
                    "5. Seret di area kosong untuk menambah kotak baru.",
                    "6. Di tab Glif vektor, klik kartu untuk mengganti huruf atau menandai huruf turun (g, j, p, q, y).",
                    "7. Atur ketebalan, kehalusan dan perapian, lalu coba ketik di pratinjau.",
                    "8. Isi nama font dan simpan sebagai .TTF, .OTF atau SVG.",
                    "Tips: foto lembar di cahaya terang dan rata, tulis huruf terpisah dan tidak saling menempel.",
                ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        },
    )
}
