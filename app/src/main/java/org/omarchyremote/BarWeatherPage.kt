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

// --- weather ------------------------------------------------------------------

internal fun weatherIcon(code: Int): String = when (code) {
    0 -> "sun"
    1, 2 -> "cloud-sun"
    3 -> "cloud"
    45, 48 -> "fog"
    51, 53, 55, 56, 57 -> "rain"
    61, 63, 65, 66, 67, 80, 81, 82 -> "rain"
    71, 73, 75, 77, 85, 86 -> "snow"
    95, 96, 99 -> "thunder"
    else -> "cloud"
}


internal fun weatherTint(code: Int): Color = when (weatherIcon(code)) {
    "sun" -> Color(0xFFF2C86B)
    "cloud-sun" -> Color(0xFFE8C98F)
    "cloud", "fog" -> Color(0xFFB9C4CC)
    "rain" -> Color(0xFF7FB8F0)
    "snow" -> Color(0xFFC9E4FF)
    "thunder" -> Color(0xFFD9B86B)
    else -> Color(0xFFB9C4CC)
}

/** The weather glyph with a slow, gentle life: the sun turns, clouds drift. */

@Composable
internal fun AnimatedWeatherGlyph(code: Int, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "weather")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob",
    )
    val drift by transition.animateFloat(
        initialValue = -4f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(5200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "drift",
    )
    val icon = weatherIcon(code)
    AssetIcon(
        icon,
        weatherTint(code),
        modifier.graphicsLayer {
            translationX = drift.dp.toPx()
            translationY = (phase * 3f - 1.5f).dp.toPx()
            rotationZ = if (icon == "sun" || icon == "cloud-sun") drift * 1.2f else 0f
        },
    )
}


@Composable
internal fun WeatherDetail(data: JSONObject, accent: Color, onAction: (JSONObject) -> Unit) {
    val current = data.optJSONObject("current") ?: JSONObject()
    val where = data.optString("where", "")
    val unit = data.optString("unit", "C")
    var editingLocation by remember { mutableStateOf(false) }
    var locationText by remember(where) { mutableStateOf(where) }
    val temp = if (current.has("temp") && !current.isNull("temp")) current.optDouble("temp", 0.0) else null
    val apparent = if (current.has("apparent") && !current.isNull("apparent")) current.optDouble("apparent", 0.0) else null
    val humidity = if (current.has("humidity") && !current.isNull("humidity")) current.optInt("humidity", 0) else null
    val wind = if (current.has("wind") && !current.isNull("wind")) current.optDouble("wind", 0.0) else null
    val code = current.optInt("code", 0)
    val text = current.optString("text", "")
    val error = data.optString("error", "")

    if (error.isNotBlank()) {
        BarNoticeCard(icon = "cloud", title = "Weather unavailable", body = error)
        return
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
    ) {
        OptionChip(label = "°C", selected = unit == "C", accent = accent, onClick = {
            if (unit != "C") onAction(JSONObject().put("action", "set_unit").put("unit", "metric"))
        })
        Spacer(Modifier.width(8.dp))
        OptionChip(label = "°F", selected = unit == "F", accent = accent, onClick = {
            if (unit != "F") onAction(JSONObject().put("action", "set_unit").put("unit", "imperial"))
        })
        Spacer(Modifier.weight(1f))
        Text(
            "Change location",
            color = accent,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable { editingLocation = !editingLocation }
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
    if (editingLocation) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(20.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text("City name (the computer looks it up)", color = OmarchyMuted, fontSize = 11.sp)
            BasicTextField(
                value = locationText,
                onValueChange = { locationText = it },
                textStyle = TextStyle(color = OmarchyForeground, fontSize = 14.sp),
                cursorBrush = SolidColor(OmarchyForeground),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Saved on the computer's Weather widget",
                    color = OmarchyMuted.copy(alpha = 0.8f),
                    fontSize = 10.sp,
                    modifier = Modifier.weight(1f),
                )
                GlassIconButton(
                    icon = "refresh",
                    contentDescription = "Clear the location",
                    onClick = {
                        onAction(JSONObject().put("action", "clear_location"))
                        editingLocation = false
                    },
                    size = 36.dp,
                    iconSize = 14.dp,
                )
                Spacer(Modifier.width(8.dp))
                GlassIconButton(
                    icon = "check",
                    contentDescription = "Save location",
                    onClick = {
                        val name = locationText.trim()
                        if (name.isNotEmpty()) {
                            onAction(JSONObject().put("action", "set_location").put("name", name))
                            editingLocation = false
                        }
                    },
                    size = 36.dp,
                    iconSize = 15.dp,
                    emphasised = true,
                    tint = accent,
                )
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(28.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Text(
            text = where.ifBlank { "Weather" },
            color = OmarchyMuted,
            fontSize = 13.sp,
            letterSpacing = 0.4.sp,
        )
        AnimatedWeatherGlyph(code, Modifier.size(74.dp).padding(top = 6.dp))
        if (temp != null) {
            val shown by animateFloatAsState(
                targetValue = temp.toFloat(),
                animationSpec = tween(650, easing = FastOutSlowInEasing),
                label = "temp",
            )
            Text(
                text = "${shown.roundToInt()}°",
                color = OmarchyForeground,
                fontSize = 64.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 68.sp,
            )
        }
        Text(text, color = OmarchyForeground, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        if (apparent != null) {
            Text(
                "Feels like ${apparent.roundToInt()}°",
                color = OmarchyMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        MiniStat("drop", "Humidity", humidity?.let { "$it%" } ?: "—", accent, Modifier.weight(1f))
        MiniStat("wind", "Wind", wind?.let { "${it.roundToInt()} ${if (unit == "F") "mph" else "km/h"}" } ?: "—", accent, Modifier.weight(1f))
        MiniStat("thermometer", "Feels", apparent?.let { "${it.roundToInt()}°" } ?: "—", accent, Modifier.weight(1f))
    }

    val hourly = data.optJSONArray("hourly")
    if (hourly != null && hourly.length() > 0) {
        SectionTitle("Next 24 hours")
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            for (i in 0 until hourly.length()) {
                val entry = hourly.optJSONObject(i) ?: continue
                val time = entry.optString("time", "")
                val label = if (time.length >= 16) time.substring(11, 16) else time
                val entryTemp = if (entry.has("temp") && !entry.isNull("temp")) entry.optDouble("temp", 0.0) else null
                val entryCode = entry.optInt("code", 0)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .glassPanel(RoundedCornerShape(18.dp))
                        .padding(horizontal = 11.dp, vertical = 10.dp),
                ) {
                    Text(label, color = OmarchyMuted, fontSize = 10.sp)
                    AssetIcon(weatherIcon(entryCode), weatherTint(entryCode), Modifier.size(22.dp).padding(vertical = 4.dp))
                    Text(
                        entryTemp?.let { "${it.roundToInt()}°" } ?: "—",
                        color = OmarchyForeground,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }

    val daily = data.optJSONArray("daily")
    if (daily != null && daily.length() > 0) {
        SectionTitle("7 days")
        var weekMin = Double.MAX_VALUE
        var weekMax = -Double.MAX_VALUE
        for (i in 0 until daily.length()) {
            val day = daily.optJSONObject(i) ?: continue
            if (day.has("min") && !day.isNull("min")) weekMin = minOf(weekMin, day.optDouble("min"))
            if (day.has("max") && !day.isNull("max")) weekMax = maxOf(weekMax, day.optDouble("max"))
        }
        if (weekMax <= weekMin) weekMax = weekMin + 1.0
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(24.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            for (i in 0 until daily.length()) {
                val day = daily.optJSONObject(i) ?: continue
                val date = day.optString("date", "")
                val dayName = runCatching {
                    LocalDate.parse(date).format(DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH))
                }.getOrDefault(date)
                val dayCode = day.optInt("code", 0)
                val low = if (day.has("min") && !day.isNull("min")) day.optDouble("min") else null
                val high = if (day.has("max") && !day.isNull("max")) day.optDouble("max") else null
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(dayName, color = OmarchyForeground, fontSize = 13.sp, modifier = Modifier.width(44.dp))
                    AssetIcon(weatherIcon(dayCode), weatherTint(dayCode), Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        low?.let { "${it.roundToInt()}°" } ?: "—",
                        color = OmarchyMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.width(34.dp),
                        textAlign = TextAlign.End,
                    )
                    TempRangeBar(
                        low = low ?: weekMin,
                        high = high ?: weekMax,
                        weekMin = weekMin,
                        weekMax = weekMax,
                        accent = accent,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 10.dp),
                    )
                    Text(
                        high?.let { "${it.roundToInt()}°" } ?: "—",
                        color = OmarchyForeground,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(34.dp),
                    )
                }
            }
        }
    }
}


@Composable
internal fun TempRangeBar(
    low: Double,
    high: Double,
    weekMin: Double,
    weekMax: Double,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val span = (weekMax - weekMin).coerceAtLeast(0.1)
    val startFraction = ((low - weekMin) / span).toFloat().coerceIn(0f, 1f)
    val endFraction = ((high - weekMin) / span).toFloat().coerceIn(0f, 1f)
    val animatedEnd by animateFloatAsState(endFraction, tween(600, easing = FastOutSlowInEasing), label = "range-end")
    val animatedStart by animateFloatAsState(startFraction, tween(600, easing = FastOutSlowInEasing), label = "range-start")
    Canvas(modifier.fillMaxWidth().height(8.dp)) {
        val radius = size.height / 2f
        drawRoundRect(
            color = Color.White.copy(alpha = 0.08f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
        )
        val left = size.width * animatedStart
        val right = (size.width * animatedEnd).coerceAtLeast(left + size.height)
        drawRoundRect(
            brush = Brush.horizontalGradient(
                listOf(Color(0xFF6FA8E8), accent, Color(0xFFE8B26B)),
                startX = left,
                endX = right,
            ),
            topLeft = Offset(left, 0f),
            size = Size(right - left, size.height),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
        )
    }
}

// --- system stats ---------------------------------------------------------------
