package com.jodmdia.autofontmaker.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jodmdia.autofontmaker.core.CurvePoint
import com.jodmdia.autofontmaker.core.FPoint

/** Kartu bagian di panel pengaturan. */
@Composable
fun Section(title: String, icon: ImageVector, trailing: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Palette.Card)
            .border(1.dp, Palette.Line, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(Palette.TerracottaSoft),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = Palette.Terracotta, modifier = Modifier.size(15.dp)) }
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
        content()
    }
}

@Composable
fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    enabled: Boolean = true,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit = {},
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = Palette.InkSoft, modifier = Modifier.weight(1f))
            Text(
                valueText,
                style = MaterialTheme.typography.labelMedium,
                color = if (enabled) Palette.Teal else Palette.InkFaint,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Palette.TealSoft.copy(alpha = if (enabled) 1f else 0.4f))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onFinished,
            valueRange = range,
            steps = steps,
            enabled = enabled,
            modifier = Modifier.height(30.dp),
            colors = SliderDefaults.colors(
                thumbColor = Palette.Terracotta,
                activeTrackColor = Palette.Terracotta,
                inactiveTrackColor = Palette.PaperDeep,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
        )
    }
}

@Composable
fun LabeledSwitch(label: String, checked: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) }) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = Palette.InkFaint)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal, checkedThumbColor = Color.White),
        )
    }
}

/** Kapsul kecil yang bisa ditekan (pilihan cepat). */
@Composable
fun Chip(text: String, selected: Boolean = false, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
        color = if (selected) Color.White else Palette.Ink,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Palette.Ink else Palette.PaperDeep)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/** Titik umum untuk membangun Path dari kontur gaya TrueType. */
data class Pt(val x: Float, val y: Float, val on: Boolean)

fun List<FPoint>.toPts() = map { Pt(it.x.toFloat(), it.y.toFloat(), it.on) }
fun List<CurvePoint>.toCurvePts() = map { Pt(it.x.toFloat(), it.y.toFloat(), it.onCurve) }

/**
 * Bangun Path dari kontur kuadratik (titik tengah tersirat di antara dua titik kendali).
 * [tx]/[ty] memetakan koordinat sumber ke layar.
 */
fun buildGlyphPath(contours: List<List<Pt>>, tx: (Float) -> Float, ty: (Float) -> Float): Path {
    val path = Path()
    for (c in contours) {
        val n = c.size
        if (n < 2) continue
        val s = c.indexOfFirst { it.on }
        val seq: List<Pt> = if (s >= 0) List(n) { c[(s + it) % n] }
        else {
            val m = Pt((c[0].x + c[1].x) / 2, (c[0].y + c[1].y) / 2, true)
            listOf(m) + List(n) { c[(1 + it) % n] }
        }
        val start = seq[0]
        path.moveTo(tx(start.x), ty(start.y))
        var i = 1
        val m = seq.size
        while (i <= m) {
            val p = seq[i % m]
            if (p.on) { path.lineTo(tx(p.x), ty(p.y)); i++; continue }
            val nx = seq[(i + 1) % m]
            val end = if (nx.on) nx else Pt((p.x + nx.x) / 2, (p.y + nx.y) / 2, true)
            path.quadraticTo(tx(p.x), ty(p.y), tx(end.x), ty(end.y))
            i += if (nx.on) 2 else 1
        }
        path.close()
    }
    return path
}
