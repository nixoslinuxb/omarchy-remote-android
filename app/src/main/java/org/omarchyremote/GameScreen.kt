package org.omarchyremote

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * The phone as a game second screen. Shown automatically while a fullscreen
 * game is running on the computer: live FPS, CPU/GPU/RAM/disk usage with
 * temperatures, and the computer's volume with the same long-press-to-mute
 * gesture as the remote page. Icons are original SVG assets and the cards
 * use the same liquid-glass material as the rest of the app.
 */
@Composable
fun GameScreen(
    state: RemoteUiState,
    onVolumeUp: () -> Unit,
    onVolumeDown: () -> Unit,
    onMute: () -> Unit,
    onVolumeSet: (Int) -> Unit,
    onSaveClip: () -> Unit,
    onScreenshot: () -> Unit,
    onOpenObs: () -> Unit,
    onClose: () -> Unit,
) {
    val stats = state.gameStats
    Box(Modifier.fillMaxSize()) {
        LiquidBackdrop()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
        ) {
            // --- Header strip: connection, game, dismiss -------------------------
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(
                            if (state.connected) OmarchyForeground else OmarchyUrgent,
                            RoundedCornerShape(4.dp),
                        )
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "SECOND SCREEN",
                        color = OmarchyMuted,
                        fontSize = 10.sp,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = state.gameTitle.ifBlank { state.gameClass.ifBlank { "Game running" } },
                        color = OmarchyForeground,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val obs = stats?.obs
                if (obs != null && (obs.streaming || obs.recording)) {
                    ObsGameChip(
                        streaming = obs.streaming,
                        streamDuration = obs.streamDuration,
                        recording = obs.recording,
                        recordPaused = obs.recordPaused,
                        recordDuration = obs.recordDuration,
                        onClick = onOpenObs,
                    )
                    Spacer(Modifier.width(6.dp))
                }
                GlassIconButton(
                    icon = "close",
                    contentDescription = "Back to remote",
                    onClick = onClose,
                    size = 40.dp,
                    iconSize = 16.dp,
                )
            }

            Spacer(Modifier.height(12.dp))

            // --- FPS --------------------------------------------------------------
            val fps = stats?.fps
            val fpsLabel = when {
                fps != null -> fps.roundToInt().toString()
                else -> "—"
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(28.dp))
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassTile(icon = "fps", size = 52.dp, iconSize = 26.dp, emphasised = true)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = fpsLabel,
                                color = OmarchyForeground,
                                fontSize = 42.sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 44.sp,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "FPS",
                                color = OmarchyMuted,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                        val hint = when {
                            fps != null -> "Live from the running game"
                            stats?.fpsReady == false -> "Install rusthud for game FPS"
                            else -> "Waiting for the game's first frames…"
                        }
                        Text(
                            text = hint,
                            color = OmarchyMuted,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (stats?.clipReady == true) {
                        Spacer(Modifier.width(6.dp))
                        GlassIconButton(
                            icon = if (state.clipSaving) "rewind" else "clip",
                            contentDescription = if (state.clipSaving) "Saving clip…"
                                else "Save the last ${stats.clipSeconds} seconds as a clip",
                            onClick = onSaveClip,
                            enabled = !state.clipSaving,
                            size = 42.dp,
                            iconSize = 18.dp,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    GlassIconButton(
                        icon = "screenshot",
                        contentDescription = if (state.screenshotBusy) "Taking screenshot…"
                            else "Take a screenshot of the computer",
                        onClick = onScreenshot,
                        enabled = !state.screenshotBusy,
                        size = 42.dp,
                        iconSize = 18.dp,
                    )
                }

                // FPS history over the last ~90 s: one polyline, scaled to the
                // highest frame rate seen so every drop is visible.
                val history = stats?.history.orEmpty().mapNotNull { it.fps }
                if (history.size >= 2) {
                    Spacer(Modifier.height(10.dp))
                    val peak = history.maxOrNull()?.coerceAtLeast(1f) ?: 1f
                    val line = OmarchyForeground
                    Canvas(
                        Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                    ) {
                        val maxValue = peak * 1.08f
                        val stepX = size.width / (history.size - 1).toFloat()
                        // faint ceiling line
                        drawLine(
                            color = Color.White.copy(alpha = 0.08f),
                            start = Offset(0f, 1f),
                            end = Offset(size.width, 1f),
                            strokeWidth = 1f,
                        )
                        val path = Path()
                        val fill = Path()
                        history.forEachIndexed { index, value ->
                            val x = index * stepX
                            val y = size.height - (value / maxValue).coerceIn(0f, 1f) * (size.height - 2f)
                            if (index == 0) {
                                path.moveTo(x, y)
                                fill.moveTo(x, size.height)
                                fill.lineTo(x, y)
                            } else {
                                path.lineTo(x, y)
                                fill.lineTo(x, y)
                            }
                        }
                        fill.lineTo(size.width, size.height)
                        fill.close()
                        drawPath(
                            fill,
                            brush = Brush.verticalGradient(
                                listOf(line.copy(alpha = 0.22f), line.copy(alpha = 0.0f))
                            ),
                        )
                        drawPath(
                            path,
                            color = line.copy(alpha = 0.92f),
                            style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            text = "FPS · last ${history.size}s",
                            color = OmarchyMuted,
                            fontSize = 10.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "peak ${peak.roundToInt()}",
                            color = OmarchyMuted,
                            fontSize = 10.sp,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // --- CPU / GPU / RAM / Disk ---------------------------------------------
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(
                    icon = "cpu",
                    label = "CPU",
                    percent = stats?.cpuPercent,
                    detail = stats?.cpuTemp?.let { formatTemp(it) },
                    modifier = Modifier.weight(1f),
                )
                MetricCard(
                    icon = "gpu",
                    label = "GPU",
                    percent = stats?.gpuPercent,
                    detail = stats?.gpuTemp?.let { formatTemp(it) },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(
                    icon = "ram",
                    label = "RAM",
                    percent = stats?.ramPercent,
                    detail = stats?.let {
                        if (it.ramTotalGb > 0f) "${formatGb(it.ramUsedGb)} / ${formatGb(it.ramTotalGb)} GB" else null
                    },
                    modifier = Modifier.weight(1f),
                )
                MetricCard(
                    icon = "disk",
                    label = "DISK",
                    percent = stats?.diskPercent,
                    detail = stats?.let {
                        val usage = if (it.diskTotalGb > 0f) "${formatGb(it.diskUsedGb)} / ${formatGb(it.diskTotalGb)} GB" else null
                        val temp = it.diskTemp?.let { t -> formatTemp(t) }
                        listOfNotNull(usage, temp).joinToString(" · ").ifBlank { null }
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(12.dp))

            // --- Volume: tap steps, long-press mutes --------------------------------
            var dragging by remember { mutableStateOf(false) }
            var slider by remember { mutableStateOf(state.volume.toFloat()) }
            LaunchedEffect(state.volume) {
                if (!dragging) slider = state.volume.toFloat()
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(28.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "VOLUME",
                        color = OmarchyMuted,
                        fontSize = 10.sp,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (state.muted) "Muted" else "${state.volume}%",
                        color = if (state.muted) OmarchyUrgent else OmarchyForeground,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconButton(
                        icon = "volume-down",
                        contentDescription = "Volume down (hold to mute)",
                        onClick = onVolumeDown,
                        onLongClick = onMute,
                        size = 52.dp,
                        iconSize = 21.dp,
                    )
                    Slider(
                        value = slider.coerceIn(0f, 150f),
                        onValueChange = {
                            dragging = true
                            slider = it
                        },
                        onValueChangeFinished = {
                            dragging = false
                            onVolumeSet(slider.roundToInt().coerceIn(0, 150))
                        },
                        valueRange = 0f..150f,
                        colors = SliderDefaults.colors(
                            thumbColor = if (state.muted) OmarchyUrgent else OmarchyForeground,
                            activeTrackColor = if (state.muted) OmarchyUrgent.copy(alpha = 0.8f)
                            else OmarchyForeground.copy(alpha = 0.85f),
                            inactiveTrackColor = OmarchyBorder,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                            .height(42.dp),
                    )
                    GlassIconButton(
                        icon = "volume-up",
                        contentDescription = "Volume up (hold to mute)",
                        onClick = onVolumeUp,
                        onLongClick = onMute,
                        size = 52.dp,
                        iconSize = 21.dp,
                    )
                }
            }

            // Feedback for the clip button (and anything else the computer
            // reports while the dashboard is open): the notice used to be
            // drawn only on the remote page, so a tap looked like nothing.
            val notice = state.notice
            if (!notice.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = notice,
                    color = OmarchyForeground,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

/** A rounded-square glass tile with one SVG glyph. */
@Composable
private fun GlassTile(
    icon: String,
    size: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    emphasised: Boolean = false,
) {
    val shape = RoundedCornerShape(size * 0.30f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    if (emphasised) listOf(
                        Color.White.copy(alpha = 0.22f),
                        Color.White.copy(alpha = 0.06f),
                    ) else listOf(
                        Color.White.copy(alpha = 0.13f),
                        Color.White.copy(alpha = 0.035f),
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.08f))
                ),
                shape = shape,
            ),
    ) {
        Box(
            Modifier
                .matchParentSize()
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.10f),
                        0.4f to Color.Transparent,
                    )
                )
        )
        AssetIcon(
            name = icon,
            tint = OmarchyForeground,
            contentDescription = null,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun MetricCard(
    icon: String,
    label: String,
    percent: Float?,
    detail: String?,
    modifier: Modifier = Modifier,
) {
    val fraction = ((percent ?: 0f) / 100f).coerceIn(0f, 1f)
    val animated by animateFloatAsState(fraction, tween(420), label = "metric-$label")
    Column(
        modifier = modifier
            .glassPanel(RoundedCornerShape(24.dp))
            .padding(horizontal = 13.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassTile(icon = icon, size = 34.dp, iconSize = 17.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                color = OmarchyMuted,
                fontSize = 10.sp,
                letterSpacing = 1.2.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = percent?.let { "${it.roundToInt()}%" } ?: "—",
            color = OmarchyForeground,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 28.sp,
        )
        Spacer(Modifier.height(7.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.08f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(animated)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.72f),
                                Color.White.copy(alpha = 0.42f),
                            )
                        )
                    ),
            )
        }
        Spacer(Modifier.height(8.dp))
        if (detail != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (detail.contains("°")) {
                    AssetIcon(
                        name = "thermometer",
                        tint = OmarchyMuted,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = detail,
                    color = OmarchyMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Spacer(Modifier.height(13.dp))
        }
    }
}

private fun formatTemp(celsius: Float): String = "${celsius.roundToInt()}°C"

private fun formatGb(gb: Float): String =
    if (gb >= 100f) "%.0f".format(gb) else "%.1f".format(gb)

/** A tap target on the second screen header: LIVE/REC with elapsed time. */
@Composable
private fun ObsGameChip(
    streaming: Boolean,
    streamDuration: Long,
    recording: Boolean,
    recordPaused: Boolean,
    recordDuration: Long,
    onClick: () -> Unit,
) {
    val accent = if (streaming) Color(0xFFFF4D4D) else Color(0xFFFF5A5A)
    val label = when {
        streaming && recording -> "LIVE ${formatObsDuration(streamDuration)} · REC"
        streaming -> "LIVE ${formatObsDuration(streamDuration)}"
        recordPaused -> "REC paused"
        else -> "REC ${formatObsDuration(recordDuration)}"
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.18f))
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .background(accent, RoundedCornerShape(4.dp))
        )
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            color = accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
        )
    }
}
