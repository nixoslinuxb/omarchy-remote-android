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

// --- network ------------------------------------------------------------------

@Composable
internal fun SignalBars(signal: Int, accent: Color) {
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
internal fun NetworkDetail(data: JSONObject, accent: Color, onAction: (JSONObject) -> Unit) {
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
