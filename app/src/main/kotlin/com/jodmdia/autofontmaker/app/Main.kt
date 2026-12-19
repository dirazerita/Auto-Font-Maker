package com.jodmdia.autofontmaker.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDropEvent
import java.io.File

fun main(args: Array<String>) {
    if (args.firstOrNull() == "--cli") {
        Cli.run(args.drop(1))
        return
    }
    application {
        val windowState = rememberWindowState(size = DpSize(1440.dp, 920.dp), position = WindowPosition.Aligned(androidx.compose.ui.Alignment.Center))
        val scope = rememberCoroutineScope()
        val state = remember { AppState(scope) }
        Window(
            onCloseRequest = ::exitApplication,
            title = "Auto Font Maker",
            state = windowState,
            icon = AppIcon.painter(),
            onKeyEvent = { e ->
                if (e.type != KeyEventType.KeyDown) return@Window false
                val ctrl = e.isCtrlPressed || e.isMetaPressed
                when {
                    ctrl && e.key == Key.V -> { state.pasteFromClipboard(); true }
                    ctrl && e.key == Key.O -> { state.requestOpen(); true }
                    (e.key == Key.Delete || e.key == Key.Backspace) && state.selectedId != null -> { state.deleteGlyph(state.selectedId!!); true }
                    e.key == Key.Escape && state.selectedId != null -> { state.select(null); true }
                    else -> false
                }
            },
        ) {
            window.minimumSize = java.awt.Dimension(1100, 720)
            state.openRequest = { Dialogs.openImage(window)?.let { state.loadFile(it) } }
            FileDrop(state)
            if (args.firstOrNull() == "--sample") LaunchedEffect(Unit) { state.loadSample() }
            AppTheme { MainScreen(state) }
        }
    }
}

@Composable
private fun FrameWindowScope.FileDrop(state: AppState) {
    DisposableEffect(window) {
        val target = object : DropTarget() {
            override fun drop(e: DropTargetDropEvent) {
                try {
                    e.acceptDrop(DnDConstants.ACTION_COPY)
                    @Suppress("UNCHECKED_CAST")
                    val files = e.transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File>
                    files.firstOrNull { it.extension.lowercase() in ImageLoader.extensions }?.let { state.loadFile(it) }
                        ?: run { state.message = "File yang diseret bukan gambar PNG/JPG/WEBP/SVG." }
                    e.dropComplete(true)
                } catch (t: Throwable) {
                    e.dropComplete(false)
                }
            }
        }
        val old = window.dropTarget
        window.dropTarget = target
        onDispose { window.dropTarget = old }
    }
}

@Composable
private fun FrameWindowScope.MainScreen(state: AppState) {
    AppContent(state, onExport = { kind -> export(state, kind) })
}

/** Isi jendela utama (tanpa ketergantungan pada jendela, supaya bisa dirender dalam uji). */
@Composable
fun AppContent(state: AppState, onExport: (String) -> Unit) {
    Row(Modifier.fillMaxSize().background(Palette.Paper)) {
        SideRail(state) { state.requestOpen() }
        Column(Modifier.fillMaxHeight().weight(1f).padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
            Header(state)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().weight(1f)) {
                Workspace(state, Modifier.weight(1f).fillMaxHeight())
                Spacer(Modifier.width(14.dp))
                Inspector(state, onExport = onExport, modifier = Modifier.width(340.dp).fillMaxHeight())
            }
            Spacer(Modifier.height(12.dp))
            PreviewPanel(state, Modifier.fillMaxWidth().height(150.dp))
            StatusBar(state)
        }
    }
    if (state.showHelp) HelpDialog { state.showHelp = false }
}

private fun FrameWindowScope.export(state: AppState, kind: String) {
    val base = safeFileName(state.fontName)
    when (kind) {
        "ttf" -> Dialogs.save(window, "Simpan font TrueType", "$base.ttf", "ttf")?.let { state.exportTtf(it) }
        "otf" -> Dialogs.save(window, "Simpan font OpenType", "$base.otf", "otf")?.let { state.exportOtf(it) }
        "svg" -> Dialogs.save(window, "Simpan vektor SVG", "$base-svg.zip", "zip")?.let { state.exportSvg(it) }
    }
}
