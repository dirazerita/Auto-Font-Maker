package com.jodmdia.autofontmaker.app

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Uji asap antarmuka: render layar utama tanpa jendela (offscreen) di beberapa keadaan,
 * pastikan tidak ada error tata letak, dan simpan tangkapan layarnya ke build/ui-shots.
 */
class UiSmokeTest {
    private val outDir = File(System.getProperty("afm.shots") ?: "build/ui-shots").apply { mkdirs() }

    private fun shot(name: String, state: AppState) {
        ImageComposeScene(1440, 900, Density(1f)) {
            AppTheme { AppContent(state, onExport = {}) }
        }.use { scene ->
            // Beberapa frame supaya efek dan tata letak stabil.
            var img = scene.render(0)
            for (t in 1..4) img = scene.render(t * 100_000_000L)
            val data = img.encodeToData(EncodedImageFormat.PNG) ?: error("encode gagal")
            File(outDir, "$name.png").writeBytes(data.bytes)
        }
    }

    private fun waitUntil(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 60_000
        while (!cond()) {
            check(System.currentTimeMillis() < end) { "Waktu habis menunggu: $what" }
            Thread.sleep(50)
        }
    }

    @Test
    fun rendersMainScreenStates() {
        val state = AppState(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        shot("1-kosong", state)

        state.loadSample()
        waitUntil("font jadi") { !state.busy && state.font != null && state.activeGlyphCount > 0 }
        assertTrue(state.glyphs.size == 62, "jumlah kotak: ${state.glyphs.size}")
        shot("2-gambar", state)

        state.select(state.glyphs.first { it.char == 'g' }.id)
        state.zoom = 2f
        shot("3-gambar-terpilih-zoom", state)

        state.zoom = 1f
        state.tab = WorkTab.Glyphs
        state.previewText = "Halo Rynz 2026"
        shot("4-glif", state)

        state.select(null)
        state.showHelp = true
        shot("5-bantuan", state)
    }
}
