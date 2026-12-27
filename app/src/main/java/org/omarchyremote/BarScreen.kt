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
@Composable
fun BarScreen(
    state: RemoteUiState,
    loadList: ((List<BarItem>) -> Unit) -> Unit,
    loadDetail: (String, (JSONObject?) -> Unit) -> Unit,
    loadIcon: (String, (android.graphics.Bitmap?) -> Unit) -> Unit = { _, done -> done(null) },
    loadWindowIcon: (String, (android.graphics.Bitmap?) -> Unit) -> Unit = { _, done -> done(null) },
    onAction: (String, JSONObject, (JSONObject?) -> Unit) -> Unit,
    onClose: () -> Unit,
) {
    var items by remember { mutableStateOf<List<BarItem>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<String?>(null) }

    // The system back gesture / button walks up one level: a widget page goes
    // back to the bar list, and only the list itself closes the Bar page. The
    // activity-level handler in MainActivity also listens for back; the most
    // recently composed enabled handler wins in Compose, and this one is
    // composed inside the Bar screen, so it takes precedence while a page is
    // open.
    BackHandler(enabled = selected != null) { selected = null }
    BackHandler(enabled = selected == null) { onClose() }

    // The list refreshes while it is visible so the summaries stay live; the
    // detail page polls its own widget, so the list loop pauses while open.
    LaunchedEffect(selected) {
        while (selected == null) {
            loadList { fresh ->
                items = fresh
                loaded = true
            }
            delay(4000)
        }
    }

    Box(Modifier.fillMaxSize()) {
        LiquidBackdrop()
        AnimatedContent(
            targetState = selected,
            transitionSpec = {
                if (targetState != null) {
                    (slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { it / 3 } +
                        fadeIn(tween(240)) +
                        scaleIn(tween(340, easing = FastOutSlowInEasing), initialScale = 0.94f)) togetherWith
                        (fadeOut(tween(150)) + scaleOut(tween(220), targetScale = 0.96f))
                } else {
                    (fadeIn(tween(260)) +
                        scaleIn(tween(320, easing = FastOutSlowInEasing), initialScale = 0.96f)) togetherWith
                        (slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 3 } +
                            fadeOut(tween(160)) +
                            scaleOut(tween(240), targetScale = 0.94f))
                }
            },
            label = "bar-page",
        ) { target ->
            if (target == null) {
                BarListPage(
                    state = state,
                    items = items,
                    loaded = loaded,
                    onOpen = { selected = it },
                    onClose = onClose,
                )
            } else {
                BarDetailPage(
                    itemId = target,
                    items = items,
                    loadDetail = loadDetail,
                    loadIcon = loadIcon,
                    loadWindowIcon = loadWindowIcon,
                    onAction = onAction,
                    onBack = { selected = null },
                )
            }
        }
    }
}

private fun barAccent(id: String): Color = when (id) {
    "yhcramo.weather" -> Color(0xFF7FB8F0)
    "yhcramo.system-stats" -> Color(0xFF8FE0A0)
    "omarchy.elsewhen" -> Color(0xFFB79CFF)
    "omarchy.clock" -> Color(0xFFE8C47A)
    "omarchy.workspaces" -> Color(0xFF6FD3E0)
    "omarchy.audio" -> Color(0xFFF29AC0)
    "omarchy.network" -> Color(0xFF8FC7FF)
    "omarchy.bluetooth" -> Color(0xFF7FA8FF)
    "omarchy.power" -> Color(0xFFA8E06F)
    "omarchy.monitor" -> Color(0xFFD0B8FF)
    "omarchy.keyboard-layout" -> Color(0xFFF0A878)
    "omarchy.system-update" -> Color(0xFFE8D27A)
    "omarchy.agents" -> Color(0xFF6FE0C8)
    "omarchy.menu" -> Color(0xFF9CC4FF)
    "omarchy.indicators" -> Color(0xFFF0C878)
    "omarchy.tray" -> Color(0xFFB8C4CC)
    "omarchy.mv7plus" -> Color(0xFFF08FA8)
    else -> OmarchyForeground
}

/** A rounded-square glass tile holding one SVG icon, tinted to the widget. */
@Composable
private fun BarIconTile(icon: String, tint: Color, size: Dp = 46.dp, iconSize: Dp = 22.dp) {
    val shape = RoundedCornerShape(size * 0.30f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(tint.copy(alpha = 0.30f), tint.copy(alpha = 0.08f))
                )
            )
            .border(
                1.dp,
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.06f))
                ),
                shape,
            ),
    ) {
        Box(
            Modifier
                .matchParentSize()
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.10f),
                        0.45f to Color.Transparent,
                    )
                )
        )
        AssetIcon(icon, tint, Modifier.size(iconSize))
    }
}

// --- selection list -----------------------------------------------------------

@Composable
private fun BarListPage(
    state: RemoteUiState,
    items: List<BarItem>,
    loaded: Boolean,
    onOpen: (String) -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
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
                    text = "BAR",
                    color = OmarchyMuted,
                    fontSize = 10.sp,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = when {
                        !loaded -> "Reading the computer's bar…"
                        items.isEmpty() -> "No bar widgets found"
                        else -> "${items.size} widget${if (items.size == 1) "" else "s"} on the computer"
                    },
                    color = OmarchyForeground,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GlassIconButton(
                icon = "close",
                contentDescription = "Back to remote",
                onClick = onClose,
                size = 40.dp,
                iconSize = 16.dp,
            )
        }

        Spacer(Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (loaded && items.isEmpty()) {
                BarNoticeCard(
                    icon = "grid",
                    title = "No bar widgets found",
                    body = "Update the Omarchy Remote plugin on the computer to 1.4.38 or newer, then reopen this page.",
                )
            }
            items.forEachIndexed { index, item ->
                BarRow(index = index, item = item, onClick = { onOpen(item.id) })
            }
        }
    }
}

@Composable
private fun BarRow(index: Int, item: BarItem, onClick: () -> Unit) {
    var shown by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(item.id) {
        delay((index * 45L).coerceAtMost(400L))
        shown = true
    }
    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "bar-row",
    )
    val accent = barAccent(item.id)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = progress
                translationY = (1f - progress) * 26.dp.toPx()
            }
            .glassPanel(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        BarIconTile(icon = item.icon, tint = accent, size = 46.dp, iconSize = 22.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = OmarchyForeground,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.status.isNotBlank()) {
                Text(
                    text = item.status,
                    color = OmarchyMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        AssetIcon("chevron-right", OmarchyMuted.copy(alpha = 0.8f), Modifier.size(16.dp))
    }
}

@Composable
private fun BarNoticeCard(icon: String, title: String, body: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(22.dp))
            .padding(14.dp),
    ) {
        BarIconTile(icon = icon, tint = OmarchyMuted, size = 42.dp, iconSize = 20.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = OmarchyForeground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(body, color = OmarchyMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

// --- detail page --------------------------------------------------------------

@Composable
private fun BarDetailPage(
    itemId: String,
    items: List<BarItem>,
    loadDetail: (String, (JSONObject?) -> Unit) -> Unit,
    loadIcon: (String, (android.graphics.Bitmap?) -> Unit) -> Unit,
    loadWindowIcon: (String, (android.graphics.Bitmap?) -> Unit) -> Unit,
    onAction: (String, JSONObject, (JSONObject?) -> Unit) -> Unit,
    onBack: () -> Unit,
) {
    val meta = items.firstOrNull { it.id == itemId }
    val title = meta?.title ?: itemId
    val icon = meta?.icon ?: "grid"
    val accent = barAccent(itemId)
    var detail by remember(itemId) { mutableStateOf<JSONObject?>(null) }
    var failed by remember(itemId) { mutableStateOf(false) }

    val interval = when (itemId) {
        "yhcramo.system-stats" -> 2000L
        "yhcramo.weather" -> 30_000L
        "omarchy.system-update" -> 20_000L
        "omarchy.audio" -> 3000L
        "omarchy.workspaces" -> 3000L
        "omarchy.menu" -> 60_000L
        "omarchy.mv7plus" -> 8000L
        else -> 5000L
    }
    LaunchedEffect(itemId) {
        while (true) {
            loadDetail(itemId) { data ->
                if (data != null) {
                    detail = data
                    failed = false
                } else {
                    failed = true
                }
            }
            delay(interval)
        }
    }

    val status = when {
        detail != null -> meta?.status.orEmpty()
        failed -> "No answer from the computer"
        else -> "Loading…"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(
                icon = "back",
                contentDescription = "Back to bar widgets",
                onClick = onBack,
                size = 44.dp,
                iconSize = 19.dp,
            )
            Spacer(Modifier.width(10.dp))
            BarIconTile(icon = icon, tint = accent, size = 40.dp, iconSize = 19.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title.uppercase(Locale.ROOT),
                    color = OmarchyMuted,
                    fontSize = 10.sp,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = status,
                    color = OmarchyForeground,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val data = detail
            if (data == null) {
                if (failed) {
                    BarNoticeCard(
                        icon = "close",
                        title = "Could not load $title",
                        body = "Make sure the computer's service is running and the plugin is up to date.",
                    )
                } else {
                    BarLoadingCard()
                }
            } else {
                when (itemId) {
                    "yhcramo.system-stats" -> SystemDetail(data, accent)
                    "omarchy.elsewhen" -> ElsewhenDetail(data, accent)
                    "omarchy.clock" -> ClockDetail(accent)
                    "omarchy.workspaces", "omarchy.audio", "omarchy.bluetooth",
                    "omarchy.network", "omarchy.system-update", "omarchy.monitor",
                    "omarchy.agents", "omarchy.power", "yhcramo.weather",
                    "omarchy.menu", "omarchy.indicators", "omarchy.tray",
                    "omarchy.mv7plus" -> {
                        val act: (JSONObject) -> Unit = { payload ->
                            onAction(itemId, payload) { reply ->
                                if (reply != null) detail = reply
                            }
                        }
                        val actReply: (JSONObject, (JSONObject?) -> Unit) -> Unit = { payload, done ->
                            onAction(itemId, payload) { reply ->
                                if (reply != null) detail = reply
                                done(reply)
                            }
                        }
                        when (itemId) {
                            "omarchy.workspaces" -> WorkspacesDetail(data, accent, act, loadWindowIcon)
                            "omarchy.audio" -> AudioDetail(data, accent, act)
                            "omarchy.bluetooth" -> BluetoothDetail(data, accent, act, actReply)
                            "omarchy.network" -> NetworkDetail(data, accent, act)
                            "omarchy.monitor" -> MonitorDetail(data, accent, act)
                            "omarchy.agents" -> AgentsDetail(data, accent)
                            "omarchy.power" -> PowerDetail(data, accent, act)
                            "yhcramo.weather" -> WeatherDetail(data, accent, act)
                            "omarchy.menu" -> MenuDetail(data, accent, act, loadIcon)
                            "omarchy.indicators" -> IndicatorsDetail(data, accent)
                            "omarchy.tray" -> TrayDetail(data, accent)
                            else -> Mv7Detail(data, accent)
                        }
                    }
                    "omarchy.keyboard-layout" -> KeyboardDetail(data, accent)
                    else -> GenericDetail(data, accent)
                }
            }
        }
    }
}

@Composable
private fun BarLoadingCard() {
    val transition = rememberInfiniteTransition(label = "loading")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(22.dp))
            .padding(16.dp),
    ) {
        Text("Loading…", color = OmarchyMuted.copy(alpha = pulse), fontSize = 13.sp)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text.uppercase(Locale.ROOT),
        color = OmarchyMuted,
        fontSize = 10.sp,
        letterSpacing = 1.4.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 4.dp, start = 4.dp),
    )
}

@Composable
private fun MiniStat(
    icon: String,
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .glassPanel(RoundedCornerShape(20.dp))
            .padding(vertical = 12.dp, horizontal = 8.dp),
    ) {
        AssetIcon(icon, accent, Modifier.size(18.dp))
        Text(label, color = OmarchyMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
        Text(
            text = value,
            color = OmarchyForeground,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** A circular progress ring with an animated sweep and the value in its centre. */
@Composable
private fun ProgressRing(
    fraction: Float,
    accent: Color,
    center: String,
    caption: String,
    modifier: Modifier = Modifier,
    ringSize: Dp = 116.dp,
) {
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "ring",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .glassPanel(RoundedCornerShape(24.dp))
            .padding(vertical = 14.dp, horizontal = 8.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(ringSize)) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 9.dp.toPx()
                val inset = stroke / 2f + 1.dp.toPx()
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
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(accent.copy(alpha = 0.55f), accent, accent.copy(alpha = 0.8f)),
                        center = Offset(size.width / 2f, size.height / 2f),
                    ),
                    startAngle = 135f,
                    sweepAngle = 270f * animated,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(center, color = OmarchyForeground, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(caption, color = OmarchyMuted, fontSize = 10.sp, letterSpacing = 0.8.sp)
            }
        }
    }
}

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

private fun weatherTint(code: Int): Color = when (weatherIcon(code)) {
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
private fun AnimatedWeatherGlyph(code: Int, modifier: Modifier = Modifier) {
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
private fun WeatherDetail(data: JSONObject, accent: Color, onAction: (JSONObject) -> Unit) {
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
private fun TempRangeBar(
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
private fun SystemDetail(data: JSONObject, accent: Color) {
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
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = OmarchyMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(value, color = OmarchyForeground, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

// --- world clocks -------------------------------------------------------------

@Composable
private fun ElsewhenDetail(data: JSONObject, accent: Color) {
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
private fun ClockDetail(accent: Color) {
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

@Composable
private fun WorkspacesDetail(
    data: JSONObject,
    accent: Color,
    onAction: (JSONObject) -> Unit,
    loadWindowIcon: (String, (android.graphics.Bitmap?) -> Unit) -> Unit,
) {
    val activeId = data.optInt("active", 1)
    val spaces = data.optJSONArray("workspaces")
    val windowCounts = remember(data) {
        val counts = HashMap<Int, Int>()
        val arr = data.optJSONArray("workspaces")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                counts[s.optInt("id", 0)] = s.optInt("windows", 0)
            }
        }
        counts
    }
    val windows = remember(data) {
        val list = ArrayList<JSONObject>()
        val arr = data.optJSONArray("windows")
        if (arr != null) {
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { list.add(it) }
        }
        list
    }
    val highest = remember(data) {
        var maxId = max(4, data.optInt("count", 4))
        if (spaces != null) {
            for (i in 0 until spaces.length()) {
                val s = spaces.optJSONObject(i) ?: continue
                maxId = max(maxId, s.optInt("id", 0))
            }
        }
        maxId
    }

    // Drag state: the window being dragged and the finger position in the
    // page's own coordinates; chip bounds are recorded in the same space.
    var containerOrigin by remember { mutableStateOf(Offset.Zero) }
    var chipBounds by remember { mutableStateOf<Map<Int, Rect>>(emptyMap()) }
    var dragWindow by remember { mutableStateOf<JSONObject?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var hoverTarget by remember { mutableStateOf<Int?>(null) }
    var dropNotice by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { containerOrigin = it.positionInWindow() }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            // --- Workspaces as numbered tabs, 1, 2, 3, 4 ... -------------------
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(26.dp))
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                Text(
                    "WORKSPACES",
                    color = OmarchyMuted,
                    fontSize = 10.sp,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    for (id in 1..highest) {
                        val active = id == activeId
                        val hovered = hoverTarget == id
                        val selected = active || hovered
                        val scale by animateFloatAsState(
                            when {
                                hovered -> 1.18f
                                active -> 1.08f
                                else -> 1f
                            },
                            tween(180),
                            label = "ws-tab",
                        )
                        val color = if (selected) accent else Color.White.copy(alpha = 0.08f)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(56.dp)
                                .graphicsLayer { scaleX = scale; scaleY = scale }
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    Brush.verticalGradient(
                                        if (selected) listOf(accent.copy(alpha = 0.55f), accent.copy(alpha = 0.20f))
                                        else listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.03f))
                                    )
                                )
                                .border(
                                    if (hovered) 2.dp else 1.dp,
                                    Brush.verticalGradient(
                                        if (selected) listOf(accent.copy(alpha = 0.95f), Color.White.copy(alpha = 0.35f))
                                        else listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f))
                                    ),
                                    RoundedCornerShape(16.dp),
                                )
                                .onGloballyPositioned { coords ->
                                    val b = coords.boundsInWindow()
                                    chipBounds = chipBounds + (id to b)
                                }
                                .clickable {
                                    if (!active) onAction(JSONObject().put("action", "focus").put("id", id))
                                },
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    id.toString(),
                                    color = if (selected) Color.White else OmarchyForeground,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                val count = windowCounts[id] ?: 0
                                if (count > 0) {
                                    Text(
                                        if (count == 1) "1 app" else "$count apps",
                                        color = if (selected) Color.White.copy(alpha = 0.85f) else OmarchyMuted,
                                        fontSize = 8.sp,
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    if (dropNotice.isNotBlank()) dropNotice else "Tap a number to switch · hold an app and drop it on a number to move it",
                    color = if (dropNotice.isNotBlank()) accent else OmarchyMuted,
                    fontSize = 10.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // --- Open applications: hold one and drop it on a workspace ---------
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(26.dp))
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "OPEN APPS",
                        color = OmarchyMuted,
                        fontSize = 10.sp,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        if (windows.isEmpty()) "none" else "${windows.size}",
                        color = OmarchyMuted,
                        fontSize = 11.sp,
                    )
                }
                if (windows.isEmpty()) {
                    Text("No open windows", color = OmarchyMuted, fontSize = 12.sp)
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        for (window in windows) {
                            val address = window.optString("address", "")
                            val ws = window.optInt("workspace", 0)
                            val className = window.optString("class", "")
                            val title = window.optString("title", className)
                            val dragged = dragWindow?.optString("address") == address
                            WindowAppTile(
                                address = address,
                                className = className,
                                title = title,
                                workspace = ws,
                                accent = accent,
                                loadingIcon = loadWindowIcon,
                                dragging = dragged,
                                onDragStart = { positionInWindow ->
                                    dragWindow = window
                                    dragPos = positionInWindow
                                    hoverTarget = null
                                    dropNotice = ""
                                },
                                onDrag = { delta ->
                                    dragPos = Offset(dragPos.x + delta.x, dragPos.y + delta.y)
                                    val localX = dragPos.x
                                    val localY = dragPos.y
                                    hoverTarget = chipBounds.entries.firstOrNull { (_, rect) ->
                                        localX >= rect.left && localX <= rect.right &&
                                            localY >= rect.top && localY <= rect.bottom
                                    }?.key
                                },
                                onDragEnd = {
                                    val target = hoverTarget
                                    val targetWindow = dragWindow
                                    if (target != null && targetWindow != null && targetWindow.optInt("workspace", 0) != target) {
                                        val addr = targetWindow.optString("address", "")
                                        val appTitle = targetWindow.optString("title", targetWindow.optString("class", "App"))
                                        onAction(
                                            JSONObject()
                                                .put("action", "move")
                                                .put("address", addr)
                                                .put("workspace", target)
                                        )
                                        dropNotice = "${appTitle.take(24)} → workspace $target"
                                    }
                                    dragWindow = null
                                    hoverTarget = null
                                },
                                onDragCancel = {
                                    dragWindow = null
                                    hoverTarget = null
                                },
                            )
                        }
                    }
                    Text(
                        "Hold an app and drop it on a workspace number to move it",
                        color = OmarchyMuted,
                        fontSize = 10.sp,
                    )
                }
            }

            val monitor = data.optString("monitor", "")
            if (monitor.isNotBlank()) {
                Text("On $monitor", color = OmarchyMuted, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp))
            }
        }

        // The icon that follows the finger while dragging.
        val dragged = dragWindow
        if (dragged != null) {
            val local = dragPos - containerOrigin
            val className = dragged.optString("class", "")
            var dragIcon by remember(className) { mutableStateOf<android.graphics.Bitmap?>(null) }
            LaunchedEffect(className) { loadWindowIcon(className) { dragIcon = it } }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset { IntOffset(local.x.roundToInt() - 34.dp.toPx().roundToInt(), local.y.roundToInt() - 34.dp.toPx().roundToInt()) }
                    .size(68.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(accent.copy(alpha = 0.28f))
                    .border(1.5.dp, accent.copy(alpha = 0.9f), RoundedCornerShape(20.dp)),
            ) {
                val bitmap = dragIcon
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(42.dp),
                    )
                } else {
                    AssetIcon("grid", Color.White, Modifier.size(28.dp))
                }
            }
        }
    }
}

@Composable
private fun WindowAppTile(
    address: String,
    className: String,
    title: String,
    workspace: Int,
    accent: Color,
    loadingIcon: (String, (android.graphics.Bitmap?) -> Unit) -> Unit,
    dragging: Boolean,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    var icon by remember(className) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(className) { loadingIcon(className) { icon = it } }
    var tilePosition by remember { mutableStateOf(Offset.Zero) }
    val scale by animateFloatAsState(if (dragging) 0.86f else 1f, tween(160), label = "app-tile")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(78.dp)
            .graphicsLayer { this.scaleX = scale; this.scaleY = scale; alpha = if (dragging) 0.35f else 1f }
            .onGloballyPositioned { tilePosition = it.positionInWindow() }
            .pointerInput(address) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { start ->
                        onDragStart(Offset(tilePosition.x + start.x, tilePosition.y + start.y))
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDrag(dragAmount)
                    },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragCancel() },
                )
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(17.dp))
                .background(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.11f), Color.White.copy(alpha = 0.035f)))
                )
                .border(
                    1.dp,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.08f))),
                    RoundedCornerShape(17.dp),
                ),
        ) {
            val bitmap = icon
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(34.dp),
                )
            } else {
                AssetIcon("grid", accent, Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            title.ifBlank { className },
            color = OmarchyForeground,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Workspace $workspace",
            color = OmarchyMuted,
            fontSize = 8.sp,
            maxLines = 1,
        )
    }
}

// --- audio --------------------------------------------------------------------

@Composable
private fun AudioDetail(data: JSONObject, accent: Color, onVolume: (JSONObject) -> Unit) {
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

@Composable
private fun SignalBars(signal: Int, accent: Color) {
    val animated by animateFloatAsState(signal.coerceIn(0, 100) / 100f, tween(500), label = "bars")
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (bar in 0 until 4) {
            val lit = animated > (bar + 1) * 0.22f
            Box(
                Modifier
                    .width(5.dp)
                    .height((8 + bar * 5).dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (lit) accent else Color.White.copy(alpha = 0.12f))
            )
        }
    }
}

@Composable
private fun NetworkDetail(data: JSONObject, accent: Color, onAction: (JSONObject) -> Unit) {
    val connections = data.optJSONArray("connections")
    val saved = data.optJSONArray("saved")
    val devices = data.optJSONArray("devices")
    val wifi = data.optJSONObject("wifi")
    val wifiNetworks = data.optJSONArray("wifiNetworks")
    val wifiRadio = data.optBoolean("wifiRadio", true)
    val primary = data.optString("primary", "offline")
    val ip = data.optString("ip", "")
    val downKib = data.optDouble("downKib", 0.0)
    val upKib = data.optDouble("upKib", 0.0)
    val pingMs = if (data.has("pingMs") && !data.isNull("pingMs")) data.optDouble("pingMs", 0.0) else null
    val pingTarget = data.optString("pingTarget", "")

    var pendingSsid by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var connectingSsid by remember { mutableStateOf<String?>(null) }

    // Summary: which link carries the traffic and the address.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(24.dp))
            .padding(14.dp),
    ) {
        BarIconTile(
            icon = when (primary) {
                "wireless" -> "wifi"
                "wired" -> "monitor"
                else -> "globe"
            },
            tint = accent,
            size = 46.dp,
            iconSize = 22.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when (primary) {
                    "wireless" -> "Wireless connection"
                    "wired" -> "Wired connection"
                    else -> "Offline"
                },
                color = OmarchyForeground,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                (wifi?.optString("ssid", "")?.takeIf { it.isNotBlank() } ?: connections?.optJSONObject(0)?.optString("name", "")?.takeIf { it.isNotBlank() } ?: "Not connected") +
                    if (ip.isNotBlank()) " · $ip" else "",
                color = OmarchyMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SignalBars(wifi?.optInt("signal", 0) ?: if (primary == "wired") 100 else 0, accent)
    }

    // Throughput and latency.
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        MiniStat("download", "Download", formatRate(downKib), accent, Modifier.weight(1f))
        MiniStat("upload", "Upload", formatRate(upKib), accent, Modifier.weight(1f))
        MiniStat("bolt", "Ping", pingMs?.let { "${"%.0f".format(it)} ms" } ?: "—", accent, Modifier.weight(1f))
    }
    if (pingTarget.isNotBlank()) {
        Text(
            "Ping to $pingTarget · rates update every few seconds",
            color = OmarchyMuted,
            fontSize = 10.sp,
            modifier = Modifier.padding(start = 4.dp),
        )
    }

    // Saved connections: wired and wireless profiles; tap to activate.
    if (saved != null && saved.length() > 0) {
        SectionTitle("Saved connections")
        for (i in 0 until saved.length()) {
            val entry = saved.optJSONObject(i) ?: continue
            val name = entry.optString("name", "")
            val type = entry.optString("type", "")
            val active = entry.optBoolean("active", false)
            val wireless = type.contains("wireless")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                BarIconTile(
                    icon = if (wireless) "wifi" else "monitor",
                    tint = if (active) accent else OmarchyMuted,
                    size = 38.dp,
                    iconSize = 17.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, color = OmarchyForeground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (wireless) "Wireless" else "Wired", color = OmarchyMuted, fontSize = 11.sp)
                }
                if (active) {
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
                } else {
                    GlassIconButton(
                        icon = "check",
                        contentDescription = "Use $name",
                        onClick = { onAction(JSONObject().put("action", "activate").put("name", name)) },
                        size = 38.dp,
                        iconSize = 16.dp,
                    )
                }
            }
        }
        if (devices != null) {
            for (i in 0 until devices.length()) {
                val device = devices.optJSONObject(i) ?: continue
                val state = device.optString("state", "")
                if (!state.startsWith("connected") || state.contains("externally")) continue
                val deviceName = device.optString("device", "")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        "$deviceName · ${device.optString("connection", "connected")}",
                        color = OmarchyMuted,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (device.optString("type", "") != "ethernet") {
                        GlassIconButton(
                            icon = "close",
                            contentDescription = "Disconnect $deviceName",
                            onClick = { onAction(JSONObject().put("action", "disconnect").put("device", deviceName)) },
                            size = 32.dp,
                            iconSize = 13.dp,
                        )
                    }
                }
            }
        }
    }

    // Wi-Fi networks.
    if (!wifiRadio) {
        BarNoticeCard(
            icon = "wifi",
            title = "Wi-Fi is off",
            body = "Turn the wireless radio on to see networks around you.",
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            GlassIconButton(
                icon = "bolt",
                contentDescription = "Turn Wi-Fi on",
                onClick = { onAction(JSONObject().put("action", "wifi_on")) },
                size = 46.dp,
                iconSize = 19.dp,
                emphasised = true,
                tint = accent,
            )
        }
    } else if (wifiNetworks != null && wifiNetworks.length() > 0) {
        SectionTitle("Wi-Fi networks")
        val shown = minOf(wifiNetworks.length(), 24)
        for (i in 0 until shown) {
            val network = wifiNetworks.optJSONObject(i) ?: continue
            val ssid = network.optString("ssid", "")
            if (ssid.isBlank()) continue
            val signal = network.optInt("signal", 0)
            val security = network.optString("security", "")
            val inUse = network.optBoolean("inUse", false)
            val secured = security.isNotBlank()
            val busy = connectingSsid == ssid
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(20.dp))
                    .clickable(enabled = !inUse && !busy) {
                        if (secured) {
                            pendingSsid = if (pendingSsid == ssid) null else ssid
                            password = ""
                        } else {
                            connectingSsid = ssid
                            onAction(JSONObject().put("action", "wifi_connect").put("ssid", ssid))
                            connectingSsid = null
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                BarIconTile("wifi", if (inUse) accent else OmarchyMuted, 36.dp, 16.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(ssid, color = OmarchyForeground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            inUse -> "Connected"
                            secured -> security
                            else -> "Open network"
                        },
                        color = if (inUse) accent else OmarchyMuted,
                        fontSize = 11.sp,
                    )
                }
                if (secured && !inUse) {
                    AssetIcon("lock", OmarchyMuted.copy(alpha = 0.7f), Modifier.size(14.dp))
                    Spacer(Modifier.width(10.dp))
                }
                SignalBars(signal, if (inUse) accent else OmarchyMuted)
            }
            val target = pendingSsid
            if (target == ssid && !inUse) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(20.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text("Password for $ssid", color = OmarchyMuted, fontSize = 11.sp)
                    BasicTextField(
                        value = password,
                        onValueChange = { password = it },
                        textStyle = TextStyle(color = OmarchyForeground, fontSize = 14.sp),
                        cursorBrush = SolidColor(OmarchyForeground),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Leave empty for an open network",
                            color = OmarchyMuted.copy(alpha = 0.8f),
                            fontSize = 10.sp,
                            modifier = Modifier.weight(1f),
                        )
                        GlassIconButton(
                            icon = "close",
                            contentDescription = "Cancel",
                            onClick = {
                                pendingSsid = null
                                password = ""
                            },
                            size = 36.dp,
                            iconSize = 14.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        GlassIconButton(
                            icon = "check",
                            contentDescription = "Connect to $ssid",
                            onClick = {
                                connectingSsid = ssid
                                onAction(JSONObject().put("action", "wifi_connect").put("ssid", ssid).put("password", password))
                                pendingSsid = null
                                password = ""
                            },
                            size = 36.dp,
                            iconSize = 15.dp,
                            emphasised = true,
                            tint = accent,
                        )
                    }
                }
            }
        }
    }
}

// --- bluetooth ------------------------------------------------------------------

@Composable
private fun BluetoothDetail(
    data: JSONObject,
    accent: Color,
    onAction: (JSONObject) -> Unit,
    onReply: (JSONObject, (JSONObject?) -> Unit) -> Unit,
) {
    val powered = data.optBoolean("powered", false)
    val alias = data.optString("alias", "")
    val mac = data.optString("mac", "")
    val devices = data.optJSONArray("devices")
    var discovered by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(false) }
    var forgetTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    forgetTarget?.let { (mac, name) ->
        ConfirmDialog(
            title = "Forget $name?",
            body = "This removes the device from the computer's Bluetooth list. You will need to pair it again to use it.",
            confirmLabel = "Forget",
            destructive = true,
            onConfirm = {
                forgetTarget = null
                onAction(JSONObject().put("action", "forget").put("mac", mac))
            },
            onDismiss = { forgetTarget = null },
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(24.dp))
            .padding(12.dp),
    ) {
        BarIconTile("bluetooth", if (powered) accent else OmarchyMuted, 46.dp, 22.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(alias.ifBlank { "Bluetooth" }, color = OmarchyForeground, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(mac, color = OmarchyMuted, fontSize = 11.sp)
        }
        Text(
            if (powered) "On" else "Off",
            color = if (powered) accent else OmarchyMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(end = 8.dp),
        )
        GlassIconButton(
            icon = "bolt",
            contentDescription = if (powered) "Turn Bluetooth off" else "Turn Bluetooth on",
            onClick = { onAction(JSONObject().put("action", if (powered) "power_off" else "power_on")) },
            size = 42.dp,
            iconSize = 18.dp,
            emphasised = powered,
            tint = if (powered) accent else OmarchyForeground,
        )
    }

    SectionTitle("Paired devices")
    if (devices == null || devices.length() == 0) {
        BarNoticeCard(
            icon = "bluetooth",
            title = "No paired devices",
            body = "Pair a device in the computer's Bluetooth settings first.",
        )
    } else {
        for (i in 0 until devices.length()) {
            val device = devices.optJSONObject(i) ?: continue
            val deviceMac = device.optString("mac", "")
            val name = device.optString("name", deviceMac)
            val connected = device.optBoolean("connected", false)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                BarIconTile("bluetooth", if (connected) accent else OmarchyMuted, 40.dp, 18.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, color = OmarchyForeground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (connected) "Connected" else "Not connected",
                        color = if (connected) accent else OmarchyMuted,
                        fontSize = 11.sp,
                    )
                }
                if (!powered) {
                    Text("Off", color = OmarchyMuted, fontSize = 11.sp)
                } else {
                    if (connected) {
                        GlassIconButton(
                            icon = "close",
                            contentDescription = "Disconnect $name",
                            onClick = { onAction(JSONObject().put("action", "disconnect").put("mac", deviceMac)) },
                            size = 38.dp,
                            iconSize = 15.dp,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    if (!connected) {
                        GlassIconButton(
                            icon = "check",
                            contentDescription = "Connect $name",
                            onClick = { onAction(JSONObject().put("action", "connect").put("mac", deviceMac)) },
                            size = 38.dp,
                            iconSize = 16.dp,
                            emphasised = true,
                            tint = accent,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    GlassIconButton(
                        icon = "unpair",
                        contentDescription = "Forget $name",
                        onClick = { forgetTarget = deviceMac to name },
                        size = 38.dp,
                        iconSize = 14.dp,
                        tint = OmarchyMuted,
                    )
                }
            }
        }
    }

    if (powered) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        ) {
            GlassIconButton(
                icon = "refresh",
                contentDescription = "Scan for nearby Bluetooth devices",
                onClick = {
                    if (!scanning) {
                        scanning = true
                        onReply(JSONObject().put("action", "scan")) { reply ->
                            val list = ArrayList<JSONObject>()
                            val arr = reply?.optJSONArray("discovered")
                            if (arr != null) {
                                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { list.add(it) }
                            }
                            discovered = list
                            scanning = false
                            scanned = true
                        }
                    }
                },
                size = 46.dp,
                iconSize = 18.dp,
                emphasised = scanning,
                tint = accent,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                if (scanning) "Scanning for devices…" else "Scan for nearby devices",
                color = OmarchyMuted,
                fontSize = 12.sp,
            )
        }
        if (discovered.isNotEmpty()) {
            val unpaired = discovered.filter { !it.optBoolean("paired", false) && !it.optBoolean("connected", false) }
            if (unpaired.isNotEmpty() || scanned) {
                SectionTitle(if (unpaired.isEmpty()) "No new devices found" else "Nearby devices")
                for (device in unpaired) {
                    val deviceMac = device.optString("mac", "")
                    val deviceName = device.optString("name", deviceMac)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(RoundedCornerShape(20.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        BarIconTile("bluetooth", OmarchyMuted, 40.dp, 18.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(deviceName, color = OmarchyForeground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(deviceMac, color = OmarchyMuted, fontSize = 11.sp)
                        }
                        GlassIconButton(
                            icon = "check",
                            contentDescription = "Pair with $deviceName",
                            onClick = {
                                discovered = discovered.filter { it.optString("mac") != deviceMac }
                                onAction(JSONObject().put("action", "pair").put("mac", deviceMac))
                            },
                            size = 38.dp,
                            iconSize = 16.dp,
                            emphasised = true,
                            tint = accent,
                        )
                    }
                }
            }
        }
    }
}

// --- power --------------------------------------------------------------------

@Composable
private fun PowerDetail(data: JSONObject, accent: Color, onAction: (JSONObject) -> Unit) {
    val battery = data.optJSONObject("battery")
    val profile = data.optString("profile", "")
    val profiles = data.optJSONArray("profiles")
    if (battery != null) {
        val percent = battery.optInt("percent", 0)
        val status = battery.optString("status", "")
        val charging = status.equals("Charging", ignoreCase = true) || status.equals("Full", ignoreCase = true)
        val pulse = rememberInfiniteTransition(label = "charge")
        val glow by pulse.animateFloat(
            initialValue = 0.6f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
            label = "glow",
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            ProgressRing(
                fraction = percent / 100f,
                accent = if (charging) Color(0xFFA8E06F) else accent,
                center = "$percent%",
                caption = status.uppercase(Locale.ROOT),
                ringSize = 150.dp,
                modifier = Modifier.fillMaxWidth(0.7f),
            )
            if (charging) {
                Text(
                    "Charging",
                    color = Color(0xFFA8E06F).copy(alpha = glow),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
    if (profiles != null && profiles.length() > 0) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BarIconTile("bolt", accent, 42.dp, 20.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Power profile", color = OmarchyMuted, fontSize = 11.sp)
                    Text(
                        (data.optString("profile", "").ifBlank { "—" }).replaceFirstChar { it.uppercase() } +
                            if (data.optBoolean("onAc", true)) " · on AC" else " · on battery",
                        color = OmarchyForeground,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 0 until profiles.length()) {
                    val entry = profiles.optJSONObject(i) ?: continue
                    val name = entry.optString("name", "")
                    val active = entry.optBoolean("active", false)
                    OptionChip(
                        label = name.split("-").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } },
                        selected = active,
                        accent = accent,
                        onClick = { if (!active) onAction(JSONObject().put("action", "set_profile").put("name", name)) },
                    )
                }
            }
        }
    } else if (profile.isNotBlank()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            BarIconTile("bolt", accent, 42.dp, 20.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Power profile", color = OmarchyMuted, fontSize = 11.sp)
                Text(profile.replaceFirstChar { it.uppercase() }, color = OmarchyForeground, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    if (battery == null && profile.isBlank()) {
        BarNoticeCard(icon = "battery", title = "No battery", body = "This computer runs on AC power.")
    }
}

// --- monitors -------------------------------------------------------------------

@Composable
private fun OptionChip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    val scale by animateFloatAsState(if (selected) 1.04f else 1f, tween(220), label = "chip")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) accent.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.06f)
            )
            .border(
                1.dp,
                if (selected) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.14f),
                RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            color = if (selected) Color.White else OmarchyForeground,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun MonitorDetail(data: JSONObject, accent: Color, onAction: (JSONObject) -> Unit) {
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

internal fun formatTokens(count: Long): String = when {
    count >= 1_000_000 -> "%.1fM".format(count / 1_000_000.0)
    count >= 1_000 -> "%.1fK".format(count / 1_000.0)
    else -> count.toString()
}

@Composable
private fun AgentsDetail(data: JSONObject, accent: Color) {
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
private fun LimitBar(title: String, percent: Float, accent: Color, resetsAt: String) {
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

@Composable
private fun KeyboardDetail(data: JSONObject, accent: Color) {
    val layout = data.optString("layout", "").ifBlank { "—" }
    val keyboards = data.optJSONArray("keyboards")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(28.dp))
            .padding(vertical = 20.dp),
    ) {
        Text("ACTIVE LAYOUT", color = OmarchyMuted, fontSize = 10.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        BarIconTile("keyboard", accent, 74.dp, 34.dp)
        Spacer(Modifier.height(8.dp))
        Text(layout.uppercase(Locale.ROOT), color = OmarchyForeground, fontSize = 34.sp, fontWeight = FontWeight.Bold)
    }
    if (keyboards != null && keyboards.length() > 0) {
        SectionTitle("Keyboards")
        for (i in 0 until keyboards.length()) {
            val keyboard = keyboards.optJSONObject(i) ?: continue
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(
                    keyboard.optString("name", ""),
                    color = OmarchyForeground,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    keyboard.optString("layout", "").uppercase(Locale.ROOT),
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

// --- system update ---------------------------------------------------------------

@Composable
private fun UpdateDetail(data: JSONObject, accent: Color, onAction: (JSONObject) -> Unit) {
    val available = data.optBoolean("available", false)
    var notice by remember { mutableStateOf("") }
    var confirmUpdate by remember { mutableStateOf(false) }
    if (confirmUpdate) {
        ConfirmDialog(
            title = "Update the computer now?",
            body = "This runs omarchy-update in a terminal window on the computer. The computer asks for its password there.",
            confirmLabel = "Update",
            onConfirm = {
                confirmUpdate = false
                onAction(JSONObject().put("action", "update"))
                notice = "Opened a terminal on the computer and started omarchy-update"
            },
            onDismiss = { confirmUpdate = false },
        )
    }
    val transition = rememberInfiniteTransition(label = "update")
    val pulse by transition.animateFloat(
        initialValue = 0.75f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "update-pulse",
    )
    val color = if (available) Color(0xFFE8C47A) else Color(0xFF8FE0A0)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(28.dp))
            .padding(vertical = 26.dp, horizontal = 18.dp),
    ) {
        BarIconTile(
            icon = if (available) "download" else "check",
            tint = if (available) color.copy(alpha = pulse) else color,
            size = 74.dp,
            iconSize = 34.dp,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            if (available) "Update available" else "Up to date",
            color = OmarchyForeground,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            if (available) "Runs the Omarchy update in a terminal on the computer."
            else "The computer has no pending system updates.",
            color = OmarchyMuted,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(16.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GlassIconButton(
                    icon = "play",
                    contentDescription = "Update the computer now",
                    onClick = { confirmUpdate = true },
                    size = 52.dp,
                    iconSize = 22.dp,
                    emphasised = true,
                    tint = color,
                )
                Text("Update now", color = OmarchyMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GlassIconButton(
                    icon = "refresh",
                    contentDescription = "Check for updates again",
                    onClick = {
                        notice = ""
                        onAction(JSONObject().put("action", "check"))
                    },
                    size = 52.dp,
                    iconSize = 20.dp,
                )
                Text("Check again", color = OmarchyMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        if (notice.isNotBlank()) {
            Text(
                notice,
                color = accent,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

// --- fallback for widgets without a dedicated page ---------------------------------

@Composable
private fun GenericDetail(data: JSONObject, accent: Color) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(24.dp))
            .padding(14.dp),
    ) {
        for (key in data.keys()) {
            val value = data.opt(key)
            if (value is JSONObject || value is org.json.JSONArray) continue
            InfoRow(key.replaceFirstChar { it.uppercase() }, value?.toString() ?: "—")
        }
    }
}


// --- applications (omarchy.menu) ---------------------------------------------

@Composable
private fun AppIconOnly(
    app: JSONObject,
    accent: Color,
    icon: android.graphics.Bitmap?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.03f)))
            )
            .border(
                1.dp,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.06f))),
                shape,
            )
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        val bitmap = icon
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = app.optString("name", ""),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            AssetIcon("grid", accent, Modifier.size(30.dp))
        }
    }
}

@Composable
private fun MenuDetail(
    data: JSONObject,
    accent: Color,
    onAction: (JSONObject) -> Unit,
    loadIcon: (String, (android.graphics.Bitmap?) -> Unit) -> Unit,
) {
    val apps = data.optJSONArray("apps")
    var query by remember { mutableStateOf("") }
    var launched by remember { mutableStateOf("") }
    if (apps == null || apps.length() == 0) {
        BarNoticeCard(icon = "grid", title = "No applications", body = "No desktop entries were found on the computer.")
        return
    }
    val all = remember(apps) {
        (0 until apps.length()).mapNotNull { apps.optJSONObject(it) }
    }
    val filtered = remember(all, query) {
        if (query.isBlank()) all else all.filter {
            it.optString("name").contains(query, ignoreCase = true) ||
                it.optString("comment").contains(query, ignoreCase = true)
        }
    }
    // Icons live in one map owned by the page rather than in per-tile
    // remembers (Compose does not keep state across loop iterations), and
    // they are requested a few at a time so a 50-app grid does not open
    // dozens of connections at once.
    val icons = remember { mutableStateMapOf<String, android.graphics.Bitmap?>() }
    LaunchedEffect(all) {
        val ids = all.map { it.optString("id", "") }.filter { it.isNotBlank() }
        var next = 0
        val workers = 3
        val jobs = (0 until workers).map {
            launch {
                while (true) {
                    val index = next++
                    if (index >= ids.size) break
                    val id = ids[index]
                    if (icons.containsKey(id)) continue
                    val bitmap = suspendCancellableCoroutine<android.graphics.Bitmap?> { cont ->
                        loadIcon(id) { bmp -> if (cont.isActive) cont.resume(bmp) }
                    }
                    icons[id] = bitmap
                }
            }
        }
        jobs.forEach { it.join() }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(20.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            AssetIcon("search", accent, Modifier.size(16.dp))
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                textStyle = TextStyle(color = OmarchyForeground, fontSize = 14.sp),
                cursorBrush = SolidColor(OmarchyForeground),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            if (launched.isNotBlank()) {
                Text("Opened $launched", color = accent, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp).widthIn(max = 130.dp))
            }
        }
        Text("${filtered.size} of ${all.size} apps · tap an icon to open it on the computer", color = OmarchyMuted, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp))
        val perRow = 4
        var index = 0
        while (index < filtered.size && index < 120) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (column in 0 until perRow) {
                    val position = index + column
                    if (position < filtered.size && position < 120) {
                        val app = filtered[position]
                        AppIconOnly(
                            app = app,
                            accent = accent,
                            icon = icons[app.optString("id", "")],
                            modifier = Modifier.weight(1f),
                            onClick = {
                                launched = app.optString("name", "")
                                onAction(JSONObject().put("action", "launch").put("id", app.optString("id", "")))
                            },
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
            index += perRow
        }
    }
}

// --- indicators ---------------------------------------------------------------

@Composable
private fun IndicatorsDetail(data: JSONObject, accent: Color) {
    val indicators = data.optJSONArray("indicators")
    if (indicators == null || indicators.length() == 0) {
        BarNoticeCard(icon = "bolt", title = "No indicators", body = "Nothing to show.")
        return
    }
    for (i in 0 until indicators.length()) {
        val item = indicators.optJSONObject(i) ?: continue
        val label = item.optString("label", "")
        val active = item.optBoolean("active", false)
        val detail = item.optString("detail", "")
        val tint = if (active) accent else OmarchyMuted
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(20.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            BarIconTile("bolt", tint, 40.dp, 18.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(label, color = OmarchyForeground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                if (detail.isNotBlank()) {
                    Text(detail, color = OmarchyMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                if (active) "Active" else "Off",
                color = tint,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

// --- tray ---------------------------------------------------------------------

@Composable
private fun TrayDetail(data: JSONObject, accent: Color) {
    val items = data.optJSONArray("items")
    if (items == null || items.length() == 0) {
        BarNoticeCard(icon = "upload", title = "No tray items", body = "No background apps are showing a tray icon on the computer right now.")
        return
    }
    for (i in 0 until items.length()) {
        val item = items.optJSONObject(i) ?: continue
        val name = item.optString("name", item.optString("id", ""))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(20.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            BarIconTile("upload", accent, 38.dp, 17.dp)
            Spacer(Modifier.width(12.dp))
            Text(name, color = OmarchyForeground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// --- Shure MV7+ ---------------------------------------------------------------

@Composable
private fun Mv7Detail(data: JSONObject, accent: Color) {
    val connected = data.optBoolean("connected", false)
    if (!connected) {
        BarNoticeCard(icon = "mic", title = "No Shure MV7+", body = "Connect the MV7+ microphone to the computer to see its settings here.")
        return
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(24.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BarIconTile("mic", accent, 44.dp, 20.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Shure MV7+", color = OmarchyForeground, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("Connected", color = accent, fontSize = 11.sp)
            }
        }
        for (key in data.keys()) {
            val value = data.opt(key)
            if (value is JSONObject || value is org.json.JSONArray || key == "connected") continue
            InfoRow(key.replaceFirstChar { it.uppercase() }, value?.toString() ?: "—")
        }
    }
}
