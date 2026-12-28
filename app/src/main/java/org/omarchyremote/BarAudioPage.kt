package org.omarchyremote

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONObject
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.max

/**
 * The bar widgets of the computer as native phone pages. The list mirrors the
 * computer's bar (in bar order, one glass row per widget with a live summary);
 * tapping a row opens that widget's own animated page. Everything is drawn on
 * the phone from JSON the computer sends: only the widget that is open polls
 * its data, and the page closes back into the list.
 */

// --- audio --------------------------------------------------------------------

@Composable
internal fun AudioDetail(data: JSONObject, accent: Color, onVolume: (JSONObject) -> Unit) {
    val volume = data.optInt("volume", 0)
    val muted = data.optBoolean("muted", false)
    val sink = data.optString("sink", "")
    val sinks = data.optJSONArray("sinks")
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableStateOf(volume) }
    var lastSent by remember { mutableStateOf(volume) }
    LaunchedEffect(volume, muted) {
        if (!dragging) {
            dragValue = volume
            lastSent = volume
        }
    }
    val shown = if (dragging) dragValue else volume
    val animated by animateFloatAsState(
        targetValue = if (dragging) dragValue / 100f else volume.coerceIn(0, 100) / 100f,
        animationSpec = tween(if (dragging) 60 else 260),
        label = "vol",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(28.dp))
            .padding(vertical = 22.dp, horizontal = 18.dp),
    ) {
        // The ring is the volume control: drag around the arc to set it.
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(210.dp)) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(muted, volume) {
                        detectDragGestures(
                            onDragStart = { start ->
                                dragging = true
                                dragValue = ringPercent(start, size.width.toFloat(), size.height.toFloat())
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                dragValue = ringPercent(change.position, size.width.toFloat(), size.height.toFloat())
                            },
                            onDragEnd = {
                                dragging = false
                                if (dragValue != lastSent) {
                                    lastSent = dragValue
                                    onVolume(
                                        JSONObject()
                                            .put("action", "set")
                                            .put("value", dragValue)
                                    )
                                }
                            },
                            onDragCancel = { dragging = false },
                        )
                    },
            ) {
                val stroke = 14.dp.toPx()
                val inset = stroke / 2f + 3.dp.toPx()
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                drawArc(
                    color = Color.White.copy(alpha = 0.08f),
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                val sweep = 270f * animated
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(accent.copy(alpha = 0.55f), accent, Color.White.copy(alpha = 0.85f)),
                        center = Offset(size.width / 2f, size.height / 2f),
                    ),
                    startAngle = 135f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                // The knob shows where the arc ends: drag it with your thumb.
                val angle = Math.toRadians((135.0 + sweep).toDouble())
                val radius = (size.minDimension - inset * 2f) / 2f
                val knob = Offset(
                    size.width / 2f + (radius * Math.cos(angle)).toFloat(),
                    size.height / 2f + (radius * Math.sin(angle)).toFloat(),
                )
                drawCircle(color = Color.White.copy(alpha = if (dragging) 1f else 0.92f), radius = if (dragging) 13.dp.toPx() else 10.dp.toPx(), center = knob)
                drawCircle(color = accent, radius = if (dragging) 6.dp.toPx() else 5.dp.toPx(), center = knob)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (muted) "Muted" else "$shown%",
                    color = if (muted) OmarchyUrgent else OmarchyForeground,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                // Tap the icon to mute / unmute.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.verticalGradient(
                                if (muted) listOf(OmarchyUrgent.copy(alpha = 0.35f), OmarchyUrgent.copy(alpha = 0.12f))
                                else listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.04f))
                            )
                        )
                        .border(
                            1.dp,
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.07f))
                            ),
                            RoundedCornerShape(16.dp),
                        )
                        .clickable { onVolume(JSONObject().put("action", "mute")) },
                ) {
                    AssetIcon(
                        name = if (muted) "mute" else "volume-up",
                        tint = if (muted) OmarchyUrgent else accent,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    if (muted) "Tap to unmute" else "Tap to mute",
                    color = OmarchyMuted,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 5.dp),
                )
            }
        }
        Text(
            "Drag the ring to change the volume",
            color = OmarchyMuted,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 10.dp),
        )
        if (sink.isNotBlank()) {
            Text(sink, color = OmarchyForeground, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
        }
    }

    if (sinks != null && sinks.length() > 0) {
        SectionTitle("Output devices")
        for (i in 0 until sinks.length()) {
            val entry = sinks.optJSONObject(i) ?: continue
            val name = entry.optString("name", "")
            val description = entry.optString("description", name)
            val isDefault = entry.optBoolean("default", false)
            val entryVolume = entry.optInt("volume", 0)
            val entryMuted = entry.optBoolean("muted", false)
            val active = entry.optBoolean("active", false)
            val tint = if (isDefault) accent else OmarchyMuted
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(22.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                BarIconTile(
                    icon = if (entryMuted) "mute" else "volume-up",
                    tint = tint,
                    size = 42.dp,
                    iconSize = 19.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        description,
                        color = OmarchyForeground,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        (if (entryMuted) "Muted" else "$entryVolume%") + if (active) " · Playing" else "",
                        color = OmarchyMuted,
                        fontSize = 11.sp,
                    )
                }
                if (isDefault) {
                    Text(
                        "Default",
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(accent.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                } else {
                    GlassIconButton(
                        icon = "check",
                        contentDescription = "Use $description as output",
                        onClick = { onVolume(JSONObject().put("action", "set_default").put("name", name)) },
                        size = 38.dp,
                        iconSize = 16.dp,
                    )
                }
            }
        }
    }

    val sources = data.optJSONArray("sources")
    if (sources != null && sources.length() > 0) {
        SectionTitle("Input devices")
        for (i in 0 until sources.length()) {
            val entry = sources.optJSONObject(i) ?: continue
            val name = entry.optString("name", "")
            val description = entry.optString("description", name)
            val isDefault = entry.optBoolean("default", false)
            val muted = entry.optBoolean("muted", false)
            val tint = if (isDefault) accent else OmarchyMuted
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(22.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                BarIconTile(if (muted) "mute" else "mic", tint, 42.dp, 19.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(description, color = OmarchyForeground, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (muted) "Muted" else "Microphone", color = OmarchyMuted, fontSize = 11.sp)
                }
                if (isDefault) {
                    Text(
                        "Default",
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(accent.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                } else {
                    GlassIconButton(
                        icon = "check",
                        contentDescription = "Use $description as input",
                        onClick = { onVolume(JSONObject().put("action", "set_source").put("name", name)) },
                        size = 38.dp,
                        iconSize = 16.dp,
                    )
                }
            }
        }
    }
}

/** Maps a touch around the volume ring to 0..100 (the arc runs from 135°
 *  clockwise through 270° to 45°). Dragging outside the ring still works:
 *  the angle decides the value. */

internal fun ringPercent(position: androidx.compose.ui.geometry.Offset, width: Float, height: Float): Int {
    val cx = width / 2f
    val cy = height / 2f
    var degrees = Math.toDegrees(kotlin.math.atan2(position.y - cy, position.x - cx).toDouble())
    // Shift so 0 is the arc start (135° in screen coordinates, y down).
    degrees = (degrees - 135.0 + 720.0) % 360.0
    val fraction = (degrees / 270.0).coerceIn(0.0, 1.0)
    return (fraction * 100.0).roundToInt().coerceIn(0, 100)
}

// --- network --------------------------------------------------------------------


internal fun formatRate(kib: Double): String = when {
    kib >= 1024.0 -> "%.1f MiB/s".format(kib / 1024.0)
    kib >= 10.0 -> "%.0f KiB/s".format(kib)
    else -> "%.1f KiB/s".format(kib)
}
