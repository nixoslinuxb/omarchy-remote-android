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

// --- agents -------------------------------------------------------------------

internal fun formatTokens(count: Long): String = when {
    count >= 1_000_000 -> "%.1fM".format(count / 1_000_000.0)
    count >= 1_000 -> "%.1fK".format(count / 1_000.0)
    else -> count.toString()
}


@Composable
internal fun AgentsDetail(data: JSONObject, accent: Color) {
    val providers = data.optJSONArray("providers")
    val ready = data.optInt("ready", 0)
    val total = data.optInt("total", 0)
    if (providers == null || providers.length() == 0) {
        BarNoticeCard(
            icon = "agents",
            title = "No agent usage",
            body = "Omarchy's agent usage files were not found on the computer.",
        )
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        MiniStat("agents", "Ready", "$ready / $total", accent, Modifier.weight(1f))
        MiniStat("bolt", "Prompts today", data.optInt("todayPrompts", 0).toString(), accent, Modifier.weight(1f))
        MiniStat("cpu", "Tokens today", formatTokens(data.optLong("todayTokens", 0)), accent, Modifier.weight(1f))
    }

    // Ready (in-use) agents first: the ones the user has connected.
    for (i in 0 until providers.length()) {
        val provider = providers.optJSONObject(i) ?: continue
        val name = provider.optString("name", "")
        val isReady = provider.optBoolean("ready", false)
        val limits = provider.optJSONArray("limits")
        val models = provider.optJSONArray("models")
        val recent = provider.optJSONArray("recent")
        val statusText = provider.optString("statusText", "")
        val authHelp = provider.optString("authHelp", "")
        val tier = provider.optString("tier", "")
        val todayPrompts = provider.optInt("todayPrompts", 0)
        val todayTokens = provider.optLong("todayTokens", 0)
        val hasData = isReady || (limits != null && limits.length() > 0) || todayPrompts > 0 || todayTokens > 0 || statusText.isNotBlank()

        val tint = if (isReady) accent else OmarchyMuted
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(22.dp))
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BarIconTile("agents", tint, 38.dp, 18.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, color = OmarchyForeground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        listOfNotNull(
                            tier.takeIf { it.isNotBlank() },
                            if (isReady) "Connected" else "Not connected",
                            if (todayPrompts > 0) "$todayPrompts prompts" else null,
                            if (todayTokens > 0) formatTokens(todayTokens) + " tokens" else null,
                        ).joinToString(" · "),
                        color = OmarchyMuted,
                        fontSize = 11.sp,
                    )
                }
                if (isReady) {
                    Text(
                        "Active",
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
            if (limits != null && limits.length() > 0) {
                for (k in 0 until limits.length()) {
                    val limit = limits.optJSONObject(k) ?: continue
                    val title = limit.optString("title", "Limit")
                    val percent = limit.optDouble("percent", 0.0)
                    LimitBar(title = title, percent = percent.toFloat(), accent = accent, resetsAt = limit.optString("resetsAt", ""))
                }
            } else if (statusText.isNotBlank()) {
                Text(statusText, color = OmarchyMuted, fontSize = 11.sp)
            } else if (!isReady && authHelp.isNotBlank()) {
                Text(authHelp, color = OmarchyMuted.copy(alpha = 0.85f), fontSize = 10.sp)
            }
            if (models != null && models.length() > 0) {
                for (k in 0 until minOf(models.length(), 3)) {
                    val model = models.optJSONObject(k) ?: continue
                    val tokens = model.optLong("tokens", 0)
                    if (tokens <= 0) continue
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(model.optString("name", ""), color = OmarchyMuted, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatTokens(tokens), color = OmarchyForeground, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            if (recent != null && recent.length() > 0) {
                val messages = (0 until recent.length()).map { recent.optJSONObject(it)?.optInt("messages", 0) ?: 0 }
                if (messages.any { it > 0 }) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.Bottom,
                        modifier = Modifier.height(26.dp),
                    ) {
                        val peak = messages.max().coerceAtLeast(1)
                        messages.forEach { count ->
                            val fraction by animateFloatAsState(count / peak.toFloat(), tween(500), label = "day-bar")
                            Box(
                                Modifier
                                    .width(12.dp)
                                    .height((26f * maxOf(fraction, if (count > 0) 0.12f else 0.04f)).dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (count > 0) tint.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.08f))
                            )
                        }
                    }
                }
            }
        }
    }
}


@Composable
internal fun LimitBar(title: String, percent: Float, accent: Color, resetsAt: String) {
    val animated by animateFloatAsState((percent / 100f).coerceIn(0f, 1f), tween(600, easing = FastOutSlowInEasing), label = "limit")
    val tint = when {
        percent >= 90f -> OmarchyUrgent
        percent >= 70f -> Color(0xFFE8C47A)
        else -> accent
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = OmarchyForeground, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text("${percent.roundToInt()}%", color = tint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            val radius = size.height / 2f
            drawRoundRect(
                color = Color.White.copy(alpha = 0.08f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
            )
            drawRoundRect(
                color = tint,
                size = Size(size.width * animated, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
            )
        }
        if (resetsAt.isNotBlank()) {
            val text = runCatching {
                val instant = Instant.parse(resetsAt)
                val local = instant.atZone(ZoneId.systemDefault())
                "Resets " + local.format(DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ENGLISH))
            }.getOrDefault("")
            if (text.isNotBlank()) {
                Text(text, color = OmarchyMuted, fontSize = 10.sp)
            }
        }
    }
}

// --- keyboard layout ------------------------------------------------------------
