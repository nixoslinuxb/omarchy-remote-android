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

internal fun barAccent(id: String): Color = when (id) {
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
internal fun BarIconTile(icon: String, tint: Color, size: Dp = 46.dp, iconSize: Dp = 22.dp) {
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
internal fun BarListPage(
    state: RemoteUiState,
    items: List<BarItem>,
    loaded: Boolean,
    onOpen: (String) -> Unit,
    onClose: () -> Unit,
) {
    var showMore by remember { mutableStateOf(false) }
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
            val primary = items.filter { it.id !in LOW_VALUE_PAGES }
            val extra = items.filter { it.id in LOW_VALUE_PAGES }
            primary.forEachIndexed { index, item ->
                BarRow(index = index, item = item, onClick = { onOpen(item.id) })
            }
            if (extra.isNotEmpty()) {
                MoreRow(
                    count = extra.size,
                    expanded = showMore,
                    onClick = { showMore = !showMore },
                )
                if (showMore) {
                    extra.forEachIndexed { index, item ->
                        BarRow(index = index, item = item, onClick = { onOpen(item.id) })
                    }
                }
            }
        }
    }
}

// Widgets that are rarely useful from a phone; they stay available under
// "More" so the list reads as the things you actually reach for.
private val LOW_VALUE_PAGES = setOf(
    "omarchy.tray",
    "omarchy.indicators",
    "omarchy.mv7plus",
    "omarchy.elsewhen",
    "omarchy.keyboard-layout",
)

@Composable
private fun MoreRow(count: Int, expanded: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        AssetIcon("grid", OmarchyMuted, Modifier.size(16.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            if (expanded) "Fewer widgets" else "More",
            color = OmarchyForeground,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Text(
            if (expanded) "$count hidden" else "$count more",
            color = OmarchyMuted,
            fontSize = 11.sp,
        )
        Spacer(Modifier.width(8.dp))
        AssetIcon(
            "chevron-right",
            OmarchyMuted.copy(alpha = 0.8f),
            Modifier.size(16.dp).graphicsLayer { rotationZ = if (expanded) 270f else 0f },
        )
    }
}

@Composable
internal fun BarRow(index: Int, item: BarItem, onClick: () -> Unit) {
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
internal fun BarNoticeCard(icon: String, title: String, body: String) {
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
internal fun BarDetailPage(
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
            .imePadding()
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
internal fun BarLoadingCard() {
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
internal fun SectionTitle(text: String) {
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
internal fun MiniStat(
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
internal fun ProgressRing(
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
