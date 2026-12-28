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

// --- bluetooth ----------------------------------------------------------------

@Composable
internal fun BluetoothDetail(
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
