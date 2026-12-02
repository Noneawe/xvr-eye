package dev.xvreye.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime
import dev.xvreye.app.R
import dev.xvreye.app.t

private val ZoomLevels get() = listOf(t(R.string.zoom_day) to 1440f, "6 h" to 360f, "1 h" to 60f, "15 min" to 15f)
private val TickSteps = intArrayOf(1, 2, 5, 10, 15, 30, 60, 120, 180)
private const val MIN_SPAN = 5f

/**
 * Record bar with zoom. [bitmap] has 1440 values from the recorder: bit 0 = recorded, bit 1 = motion.
 * Pinch to zoom, drag to pan, tap to pick a time; [onSeek] gets the second of the day (tapping at a high zoom is accurate to a second or two).
 * The visible window follows the playhead while playing.
 */
@Composable
fun Timeline(bitmap: IntArray?, position: LocalDateTime?, error: String?, modifier: Modifier = Modifier, onSeek: (Int) -> Unit) {
    val rec = MaterialTheme.colorScheme.primary
    val motion = Color(0xFFFFB74D)
    val track = MaterialTheme.colorScheme.surfaceVariant
    val label = MaterialTheme.colorScheme.onSurfaceVariant
    val playhead = MaterialTheme.colorScheme.onSurface
    val measurer = rememberTextMeasurer()
    var span by remember { mutableFloatStateOf(1440f) }      // visible minutes
    var start by remember { mutableFloatStateOf(0f) }        // first visible minute
    val posMin = position?.let { it.hour * 60f + it.minute + it.second / 60f }

    fun clampStart(s: Float, sp: Float) = s.coerceIn(0f, 1440f - sp)
    fun zoomTo(newSpan: Float) {
        val centre = posMin ?: (start + span / 2)
        span = newSpan; start = clampStart(centre - newSpan / 2, newSpan)
    }
    // keep the playhead in view while playing
    LaunchedEffect(posMin) {
        if (posMin != null && span < 1440f && (posMin < start || posMin > start + span * 0.85f)) start = clampStart(posMin - span * 0.15f, span)
    }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    error != null -> error
                    bitmap == null -> t(R.string.tl_loading)
                    bitmap.all { it == 0 } -> t(R.string.tl_none)
                    span >= 1440f -> t(R.string.tl_pinch_hint)
                    else -> t(R.string.tl_tap_hint)
                }, style = MaterialTheme.typography.bodySmall, color = if (error != null) MaterialTheme.colorScheme.error else label, modifier = Modifier.weight(1f))
            if (position != null) Text("%02d:%02d:%02d".format(position.hour, position.minute, position.second), style = MaterialTheme.typography.titleMedium)
        }
        Canvas(Modifier.fillMaxWidth().height(76.dp)
            .semantics { contentDescription = t(R.string.tl_cd) }
            .pointerInput(Unit) {
                detectTapGestures { o -> if (bitmap != null) onSeek(((start + o.x / size.width * span) * 60).toInt().coerceIn(0, 86399)) }
            }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val w = size.width.toFloat()
                    val under = start + centroid.x / w * span                       // minute under the fingers stays put
                    val ns = (span / zoom).coerceIn(MIN_SPAN, 1440f)
                    span = ns
                    start = clampStart(under - centroid.x / w * ns - pan.x / w * ns, ns)
                }
            }) {
            val w = size.width; val bar = 40.dp.toPx()
            fun x(min: Float) = (min - start) / span * w
            drawRect(track, Offset.Zero, Size(w, bar))
            if (bitmap != null) {
                val first = start.toInt().coerceIn(0, 1439); val last = (start + span).toInt().coerceIn(0, 1439)
                var i = first
                while (i <= last) {
                    if (bitmap[i] == 0) { i++; continue }
                    val m = bitmap[i] and 2 != 0
                    var j = i
                    while (j <= last && bitmap[j] != 0 && (bitmap[j] and 2 != 0) == m) j++
                    val x0 = x(i.toFloat()).coerceAtLeast(0f); val x1 = x(j.toFloat()).coerceAtMost(w)
                    drawRect(if (m) motion else rec, Offset(x0, 0f), Size(maxOf(x1 - x0, 3.dp.toPx()), bar))
                    i = j
                }
            }
            // ticks: smallest step that keeps at most ~8 labels in view
            val step = TickSteps.firstOrNull { span / it <= 8 } ?: 180
            var t = (kotlin.math.ceil(start / step) * step).toInt()
            while (t <= start + span && t <= 1440) {
                val tx = x(t.toFloat())
                drawLine(label, Offset(tx, bar), Offset(tx, bar + 6.dp.toPx()), 1.dp.toPx())
                if (t < 1440 && tx + 52.dp.toPx() <= w) {   // a label that would wrap at the right edge is skipped
                    val text = if (step >= 60) "%02d".format(t / 60) else "%02d:%02d".format(t / 60, t % 60)
                    drawText(measurer, text, Offset(tx + 2.dp.toPx(), bar + 6.dp.toPx()), style = TextStyle(color = label, fontSize = 12.sp))
                }
                t += step
            }
            if (posMin != null && posMin >= start && posMin <= start + span) {
                val px = x(posMin)
                drawLine(playhead, Offset(px, 0f), Offset(px, bar), 3.dp.toPx())
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ZoomLevels.forEach { (name, sp) ->
                FilterChip(kotlin.math.abs(span - sp) < 0.5f, { zoomTo(sp) }, label = { Text(name) })
            }
        }
        Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Legend(rec, t(R.string.legend_rec)); Legend(motion, t(R.string.legend_motion))
        }
    }
}

@Composable
private fun Legend(c: Color, t: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Canvas(Modifier.size(10.dp)) { drawRect(c) }
    Spacer(Modifier.width(4.dp)); Text(t, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
