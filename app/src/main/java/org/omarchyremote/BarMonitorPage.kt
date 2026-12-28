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

// --- monitors -----------------------------------------------------------------

@Composable
internal fun MonitorDetail(data: JSONObject, accent: Color, onAction: (JSONObject) -> Unit) {
    val monitors = data.optJSONArray("monitors")
    val textSize = data.optJSONObject("textSize")
    if (monitors == null || monitors.length() == 0) {
        BarNoticeCard(icon = "monitor", title = "No monitors", body = "Hyprland reported no monitors.")
    } else {
        for (i in 0 until monitors.length()) {
            val monitor = monitors.optJSONObject(i) ?: continue
            val name = monitor.optString("name", "")
            val focused = monitor.optBoolean("focused", false)
            val description = monitor.optString("description", "")
            val refreshes = monitor.optJSONArray("refreshes")
            val scales = monitor.optJSONArray("scales")
            val brightness = if (monitor.has("brightness") && !monitor.isNull("brightness")) monitor.optInt("brightness") else null

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(24.dp))
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BarIconTile("monitor", if (focused) accent else OmarchyMuted, 46.dp, 22.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, color = OmarchyForeground, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(description, color = OmarchyMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (focused) {
                        Text(
                            "Focused",
                            color = accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(accent.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                if (brightness != null) {
                    var slider by remember(name, brightness) { mutableStateOf(brightness.toFloat()) }
                    var dragging by remember(name) { mutableStateOf(false) }
                    LaunchedEffect(brightness) {
                        if (!dragging) slider = brightness.toFloat()
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AssetIcon("sun", accent, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Brightness", color = OmarchyForeground, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            Text("${slider.roundToInt()}%", color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Slider(
                            value = slider,
                            onValueChange = {
                                dragging = true
                                slider = it
                            },
                            onValueChangeFinished = {
                                dragging = false
                                onAction(
                                    JSONObject()
                                        .put("action", "brightness")
                                        .put("name", name)
                                        .put("value", slider.roundToInt())
                                )
                            },
                            valueRange = 1f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = OmarchyForeground,
                                activeTrackColor = accent,
                                inactiveTrackColor = Color.White.copy(alpha = 0.10f),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                if (scales != null && scales.length() > 0) {
                    Text("Scale", color = OmarchyMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        val currentScale = monitor.optDouble("scale", 1.0)
                        for (k in 0 until scales.length()) {
                            val entry = scales.optJSONObject(k) ?: continue
                            val value = entry.optString("value", "")
                            val effective = entry.optString("effective", value).toDoubleOrNull()
                            val selected = effective != null && kotlin.math.abs(effective - currentScale) < 0.011
                            OptionChip(
                                label = value + "×",
                                selected = selected,
                                accent = accent,
                                onClick = {
                                    if (!selected) {
                                        onAction(
                                            JSONObject()
                                                .put("action", "scale")
                                                .put("name", name)
                                                .put("value", value)
                                        )
                                    }
                                },
                            )
                        }
                    }
                }

                if (refreshes != null && refreshes.length() > 0) {
                    Text("Refresh rate", color = OmarchyMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        val currentRefresh = monitor.optDouble("refresh", 0.0)
                        for (k in 0 until refreshes.length()) {
                            val entry = refreshes.optJSONObject(k) ?: continue
                            val rate = entry.optDouble("rate", 0.0)
                            val whole = entry.optInt("whole", rate.roundToInt())
                            val selected = kotlin.math.abs(rate - currentRefresh) < 1.0
                            OptionChip(
                                label = "$whole Hz",
                                selected = selected,
                                accent = accent,
                                onClick = {
                                    if (!selected) {
                                        onAction(
                                            JSONObject()
                                                .put("action", "refresh")
                                                .put("name", name)
                                                .put("resolution", "${monitor.optInt("width", 0)}x${monitor.optInt("height", 0)}@$rate")
                                        )
                                    }
                                },
                            )
                        }
                    }
                }

                Text("Rotation", color = OmarchyMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val currentRotation = monitor.optInt("rotation", 0)
                    for (degrees in listOf(0, 90, 180, 270)) {
                        OptionChip(
                            label = "$degrees°",
                            selected = currentRotation == degrees,
                            accent = accent,
                            onClick = {
                                if (currentRotation != degrees) {
                                    onAction(
                                        JSONObject()
                                            .put("action", "rotate")
                                            .put("name", name)
                                            .put("degrees", degrees)
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    // One text size for the whole desktop: shell, GTK apps and terminals.
    if (textSize != null) {
        val px = textSize.optInt("px", 12)
        val min = textSize.optInt("min", 9)
        val max = textSize.optInt("max", 20)
        var slider by remember(px) { mutableStateOf(px.toFloat()) }
        var dragging by remember { mutableStateOf(false) }
        LaunchedEffect(px) {
            if (!dragging) slider = px.toFloat()
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(24.dp))
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AssetIcon("keyboard", accent, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Text size", color = OmarchyForeground, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "Shell, apps and terminals · GTK ${"%.2f".format(textSize.optDouble("gtk", 1.0))}× · terminal ${textSize.optInt("terminalPt", 9)} pt",
                        color = OmarchyMuted,
                        fontSize = 10.sp,
                    )
                }
                Text("${slider.roundToInt()} px", color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = slider,
                onValueChange = {
                    dragging = true
                    slider = it
                },
                onValueChangeFinished = {
                    dragging = false
                    onAction(
                        JSONObject()
                            .put("action", "text_size")
                            .put("value", slider.roundToInt())
                    )
                },
                valueRange = min.toFloat()..max.toFloat(),
                steps = (max - min - 1).coerceAtLeast(0),
                colors = SliderDefaults.colors(
                    thumbColor = OmarchyForeground,
                    activeTrackColor = accent,
                    inactiveTrackColor = Color.White.copy(alpha = 0.10f),
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// --- agents -----------------------------------------------------------------
