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

// --- workspaces ---------------------------------------------------------------

@Composable
internal fun WorkspacesDetail(
    data: JSONObject,
    accent: Color,
    onAction: (JSONObject) -> Unit,
    loadWindowIcon: (String, (android.graphics.Bitmap?) -> Unit) -> Unit,
) {
    val activeId = data.optInt("active", 1)
    val spaces = data.optJSONArray("workspaces")
    val windows = remember(data) {
        val list = ArrayList<JSONObject>()
        val arr = data.optJSONArray("windows")
        if (arr != null) {
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { list.add(it) }
        }
        list
    }
    // The counter on each workspace tab is the number of open windows on it.
    // The computer sends that count; if an older service omits it, the same
    // window list the app tiles are drawn from is counted instead.
    val windowCounts = remember(data) {
        val counts = HashMap<Int, Int>()
        val arr = data.optJSONArray("workspaces")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                counts[s.optInt("id", 0)] = s.optInt("windows", 0)
            }
        }
        for (window in windows) {
            val ws = window.optInt("workspace", 0)
            if (ws > 0 && (counts[ws] ?: 0) == 0) counts[ws] = (counts[ws] ?: 0) + 1
        }
        counts
    }
    val totalApps = remember(windows, windowCounts) {
        if (windows.isNotEmpty()) windows.size else windowCounts.values.sum()
    }
    val highest = remember(data) {
        var maxId = max(4, data.optInt("count", 4))
        if (spaces != null) {
            for (i in 0 until spaces.length()) {
                val s = spaces.optJSONObject(i) ?: continue
                maxId = max(maxId, s.optInt("id", 0))
            }
        }
        for (window in windows) maxId = max(maxId, window.optInt("workspace", 0))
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "WORKSPACES",
                        color = OmarchyMuted,
                        fontSize = 10.sp,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "$highest spaces · " + if (totalApps == 1) "1 app" else "$totalApps apps",
                        color = OmarchyMuted,
                        fontSize = 10.sp,
                    )
                }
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
internal fun WindowAppTile(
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
