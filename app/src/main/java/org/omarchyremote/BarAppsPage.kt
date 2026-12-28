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

// --- applications (omarchy.menu) ----------------------------------------------

@Composable
internal fun GenericDetail(data: JSONObject, accent: Color) {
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
internal fun AppIconOnly(
    app: JSONObject,
    accent: Color,
    icon: android.graphics.Bitmap?,
    modifier: Modifier = Modifier,
    onLongPress: () -> Unit = {},
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    val name = app.optString("name", "")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.pointerInput(name) {
            detectTapGestures(
                onTap = { onClick() },
                onLongPress = { onLongPress() },
            )
        },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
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
                .padding(12.dp),
        ) {
            val bitmap = icon
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                AssetIcon("grid", accent, Modifier.size(30.dp))
            }
        }
        Text(
            name,
            color = OmarchyForeground,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, start = 2.dp, end = 2.dp),
        )
    }
}

@Composable
internal fun MenuDetail(
    data: JSONObject,
    accent: Color,
    onAction: (JSONObject) -> Unit,
    loadIcon: (String, (android.graphics.Bitmap?) -> Unit) -> Unit,
) {
    val apps = data.optJSONArray("apps")
    var query by remember { mutableStateOf("") }
    var launched by remember { mutableStateOf("") }
    // Long-pressing a tile shows the app's full name (and description) under
    // the search field instead of launching it.
    var heldName by remember { mutableStateOf("") }
    var heldComment by remember { mutableStateOf("") }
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
        if (heldName.isNotBlank()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text(heldName, color = OmarchyForeground, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (heldComment.isNotBlank()) {
                    Text(heldComment, color = OmarchyMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Text(
            "${filtered.size} of ${all.size} apps · tap to open · hold for the name",
            color = OmarchyMuted,
            fontSize = 11.sp,
            modifier = Modifier.padding(start = 4.dp),
        )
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
                            onLongPress = {
                                heldName = app.optString("name", "")
                                heldComment = app.optString("comment", "")
                            },
                            onClick = {
                                heldName = ""
                                heldComment = ""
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
