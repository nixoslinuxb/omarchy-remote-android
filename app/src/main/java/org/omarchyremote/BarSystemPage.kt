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

// --- system stats, clock and elsewhere ----------------------------------------

internal fun formatUptime(seconds: Long): String {
    val days = seconds / 86400
    val hours = (seconds % 86400) / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        days > 0 -> "${days}d ${hours}h"
        hours > 0 -> "${hours}h ${minutes}m"
        else -> "${minutes}m"
    }
}


@Composable
internal fun SystemDetail(data: JSONObject, accent: Color) {
    val cpu = data.optJSONObject("cpu") ?: JSONObject()
    val gpu = data.optJSONObject("gpu") ?: JSONObject()
    val ram = data.optJSONObject("ram") ?: JSONObject()
    val disk = data.optJSONObject("disk") ?: JSONObject()

    fun num(obj: JSONObject, key: String): Double? =
        if (obj.has(key) && !obj.isNull(key)) runCatching { obj.getDouble(key) }.getOrNull() else null

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        ProgressRing(
            fraction = (num(cpu, "percent") ?: 0.0).toFloat() / 100f,
            accent = Color(0xFF8FE0A0),
            center = num(cpu, "percent")?.let { "${it.roundToInt()}%" } ?: "—",
            caption = "CPU",
            modifier = Modifier.weight(1f),
        )
        ProgressRing(
            fraction = (num(gpu, "percent") ?: 0.0).toFloat() / 100f,
            accent = Color(0xFFB79CFF),
            center = num(gpu, "percent")?.let { "${it.roundToInt()}%" } ?: "—",
            caption = "GPU",
            modifier = Modifier.weight(1f),
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        ProgressRing(
            fraction = (num(ram, "percent") ?: 0.0).toFloat() / 100f,
            accent = Color(0xFFE8C47A),
            center = num(ram, "percent")?.let { "${it.roundToInt()}%" } ?: "—",
            caption = "RAM",
            modifier = Modifier.weight(1f),
        )
        ProgressRing(
            fraction = (num(disk, "percent") ?: 0.0).toFloat() / 100f,
            accent = Color(0xFF6FD3E0),
            center = num(disk, "percent")?.let { "${it.roundToInt()}%" } ?: "—",
            caption = "DISK",
            modifier = Modifier.weight(1f),
        )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        MiniStat("thermometer", "CPU temp", num(cpu, "temp")?.let { "${it.roundToInt()}°" } ?: "—", Color(0xFF8FE0A0), Modifier.weight(1f))
        MiniStat("thermometer", "GPU temp", num(gpu, "temp")?.let { "${it.roundToInt()}°" } ?: "—", Color(0xFFB79CFF), Modifier.weight(1f))
        MiniStat("disk", "Disk temp", num(disk, "temp")?.let { "${it.roundToInt()}°" } ?: "—", Color(0xFF6FD3E0), Modifier.weight(1f))
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        InfoRow("RAM", "${num(ram, "used")?.let { "%.1f".format(it) } ?: "—"} / ${num(ram, "total")?.let { "%.1f".format(it) } ?: "—"} GB")
        InfoRow("Disk", "${num(disk, "used")?.let { "%.1f".format(it) } ?: "—"} / ${num(disk, "total")?.let { "%.1f".format(it) } ?: "—"} GB")
        InfoRow("Cores", "${cpu.optInt("cores", 0)}")
        InfoRow("Uptime", data.optLong("uptime", 0).takeIf { it > 0 }?.let { formatUptime(it) } ?: "—")
        InfoRow("Host", data.optString("host", "—"))
    }

    val gpuName = gpu.optString("name", "")
    if (gpuName.isNotBlank()) {
        Text(gpuName, color = OmarchyMuted, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp))
    }

    val processes = data.optJSONArray("processes")
    if (processes != null && processes.length() > 0) {
        SectionTitle("Top processes")
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            for (i in 0 until processes.length()) {
                val proc = processes.optJSONObject(i) ?: continue
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        proc.optString("name", ""),
                        color = OmarchyForeground,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "%.1f MB".format(proc.optDouble("rssMb", 0.0)),
                        color = OmarchyMuted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                    Text(
                        "%.1f%%".format(proc.optDouble("cpu", 0.0)),
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(52.dp),
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}


@Composable
internal fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = OmarchyMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(value, color = OmarchyForeground, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

// --- world clocks -------------------------------------------------------------


@Composable
internal fun ElsewhenDetail(data: JSONObject, accent: Color) {
    val cities = data.optJSONArray("cities")
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Instant.now()
            delay(1000)
        }
    }
    if (cities == null || cities.length() == 0) {
        BarNoticeCard(icon = "globe", title = "No cities configured", body = "Add cities to the World clocks widget on the computer's bar.")
        return
    }
    val localZone = ZoneId.systemDefault()
    val localHour = LocalDateTime.now().hour
    for (i in 0 until cities.length()) {
        val city = cities.optJSONObject(i) ?: continue
        val name = city.optString("name", "")
        val zone = runCatching { ZoneId.of(city.optString("zone", "UTC")) }.getOrElse { ZoneId.of("UTC") }
        val time = ZonedDateTime.ofInstant(now, zone)
        // Hours between the city and this phone, rounded to whole hours.
        val offsetSeconds = zone.rules.getOffset(now).totalSeconds - localZone.rules.getOffset(now).totalSeconds
        val offsetHours = offsetSeconds / 3600.0
        val offsetText = when {
            offsetSeconds == 0 -> "Same time"
            offsetSeconds > 0 -> "+${"%.1f".format(offsetHours).removeSuffix(".0")}h"
            else -> "${"%.1f".format(offsetHours).removeSuffix(".0")}h"
        }
        val night = time.hour < 6 || time.hour >= 18
        val timeText = time.format(DateTimeFormatter.ofPattern("HH:mm"))
        val secondsText = time.format(DateTimeFormatter.ofPattern(":ss"))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            BarIconTile(
                icon = if (night) "moon" else "sun",
                tint = if (night) Color(0xFF9DB8FF) else Color(0xFFF2C86B),
                size = 44.dp,
                iconSize = 20.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, color = OmarchyForeground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    time.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)) +
                        "  ·  " + offsetText + if (time.toLocalDate() != LocalDate.now(localZone)) "  ·  ${if (time.toLocalDate().isAfter(LocalDate.now(localZone))) "Tomorrow" else "Yesterday"}" else "",
                    color = OmarchyMuted,
                    fontSize = 11.sp,
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    timeText,
                    color = OmarchyForeground,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.End,
                )
                Text(
                    secondsText,
                    color = accent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
    }
    Text(
        "Local time is ${LocalDateTime.now(localZone).format(DateTimeFormatter.ofPattern("HH:mm"))}",
        color = OmarchyMuted,
        fontSize = 11.sp,
        modifier = Modifier.padding(start = 4.dp),
    )
}

// --- clock --------------------------------------------------------------------


@Composable
internal fun ClockDetail(accent: Color) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(250)
        }
    }
    val seconds = now.second + now.nano / 1_000_000_000f
    val fraction = seconds / 60f
    val animated by animateFloatAsState(fraction, tween(220), label = "seconds")
    val blink = seconds % 2f < 1f

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(28.dp))
            .padding(vertical = 26.dp, horizontal = 16.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(230.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 5.dp.toPx()
                val inset = stroke / 2f + 2.dp.toPx()
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                // 60 ticks around the face; the elapsed seconds glow.
                for (tick in 0 until 60) {
                    val angle = Math.toRadians(tick * 6.0 - 90.0)
                    val radius = size.minDimension / 2f - inset
                    val inner = radius - if (tick % 5 == 0) 12.dp.toPx() else 6.dp.toPx()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val start = Offset(
                        center.x + (radius * kotlin.math.cos(angle)).toFloat(),
                        center.y + (radius * kotlin.math.sin(angle)).toFloat(),
                    )
                    val end = Offset(
                        center.x + (inner * kotlin.math.cos(angle)).toFloat(),
                        center.y + (inner * kotlin.math.sin(angle)).toFloat(),
                    )
                    drawLine(
                        color = if (tick <= (seconds).toInt()) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.14f),
                        start = start,
                        end = end,
                        strokeWidth = if (tick % 5 == 0) 2.2.dp.toPx() else 1.3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                drawArc(
                    color = accent.copy(alpha = 0.9f),
                    startAngle = -90f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = Offset(inset + 18.dp.toPx(), inset + 18.dp.toPx()),
                    size = Size(arcSize.width - 36.dp.toPx(), arcSize.height - 36.dp.toPx()),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        now.format(DateTimeFormatter.ofPattern("HH")),
                        color = OmarchyForeground,
                        fontSize = 58.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        ":",
                        color = OmarchyForeground.copy(alpha = if (blink) 0.95f else 0.25f),
                        fontSize = 58.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        now.format(DateTimeFormatter.ofPattern("mm")),
                        color = OmarchyForeground,
                        fontSize = 58.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)),
                    color = OmarchyMuted,
                    fontSize = 12.sp,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            now.format(DateTimeFormatter.ofPattern("HH:mm:ss")),
            color = OmarchyMuted,
            fontSize = 13.sp,
            letterSpacing = 1.2.sp,
        )
    }
}

// --- workspaces ---------------------------------------------------------------
