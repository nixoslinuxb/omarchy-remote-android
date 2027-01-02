package org.omarchyremote

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * OBS Studio control built on the computer's obs-websocket v5 connection.
 *
 * The plugin keeps a loopback WebSocket to OBS and hands this page the live
 * state: stream and recording badges with elapsed time, virtual camera, replay
 * buffer, scenes, source visibility, audio inputs (mute + volume), transitions
 * and studio mode. Everything is drawn natively from JSON; the page polls its
 * own state while it is open. Stopping a stream or a recording asks for
 * confirmation first (the computer refuses an unconfirmed stop).
 */
private val OBS_ACCENT = Color(0xFFFF7A59)
private val OBS_LIVE = Color(0xFFFF4D4D)
private val OBS_REC = Color(0xFFFF5A5A)

internal fun formatObsDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) String.format(java.util.Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    else String.format(java.util.Locale.ROOT, "%02d:%02d", minutes, seconds)
}

@Composable
fun ObsScreen(
    load: ((JSONObject?) -> Unit) -> Unit,
    onAction: (JSONObject, (JSONObject?) -> Unit) -> Unit,
    onClose: () -> Unit,
) {
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var failed by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<JSONObject?>(null) }
    // "stream" or "record": which output the confirmation dialog is for.
    var confirmStop by remember { mutableStateOf<String?>(null) }
    // The picker request was sent; the phone-side source picker is opening.
    var openingPicker by remember { mutableStateOf(false) }
    val pickerId = data?.optJSONObject("picker")?.optString("id", "").orEmpty()

    BackHandler { onClose() }

    LaunchedEffect(pickerId) {
        if (pickerId.isNotEmpty()) openingPicker = false
    }
    LaunchedEffect(openingPicker) {
        if (openingPicker) {
            // OBS restarts to reopen its capture; the picker offer usually
            // arrives within a few seconds. Give up waiting after a while so
            // the page never stays covered if the computer does not answer.
            delay(20000)
            openingPicker = false
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            load { fresh ->
                if (fresh != null) {
                    data = fresh
                    failed = false
                } else if (data == null) {
                    failed = true
                }
            }
            delay(1500)
        }
    }

    fun send(payload: JSONObject) {
        pending = payload
        onAction(payload) { fresh ->
            pending = null
            val obs = fresh?.optJSONObject("obs")
            if (fresh != null && obs != null) {
                // The action reply may omit the permission/configured flags
                // (older computers); keep the ones from the last load.
                val merged = JSONObject()
                val previous = data
                if (previous != null) {
                    val iterator = previous.keys()
                    while (iterator.hasNext()) {
                        val key = iterator.next()
                        merged.put(key, previous.opt(key))
                    }
                }
                for (key in fresh.keys()) merged.put(key, fresh.opt(key))
                if (!fresh.has("permission") && data?.has("permission") == true) {
                    merged.put("permission", data!!.optBoolean("permission", false))
                }
                data = merged
            }
        }
    }

    val obs = data?.optJSONObject("obs")
    val allowed = data?.optBoolean("permission", false) ?: false
    val available = obs?.optBoolean("available", false) ?: false

    fun choosePicker(choice: String) {
        val offer = data?.optJSONObject("picker") ?: return
        send(
            JSONObject()
                .put("action", "picker_choose")
                .put("id", offer.optString("id", ""))
                .put("choice", choice)
        )
    }

    Box(Modifier.fillMaxSize()) {
        LiquidBackdrop()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            // --- Header ------------------------------------------------------
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(
                    icon = "back",
                    contentDescription = "Back to remote",
                    onClick = onClose,
                    size = 44.dp,
                    iconSize = 19.dp,
                )
                Spacer(Modifier.width(10.dp))
                BarIconTile(icon = "live", tint = OBS_ACCENT, size = 40.dp, iconSize = 19.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "OBS STUDIO",
                        color = OmarchyMuted,
                        fontSize = 10.sp,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = when {
                            failed -> "No answer from the computer"
                            data == null -> "Loading…"
                            !available -> obs?.optString("error", "").orEmpty().ifBlank { "OBS is not running" }
                            obs!!.optBoolean("streaming", false) -> "Live" +
                                (if (obs.optBoolean("recording", false)) " · Recording" else "")
                            obs.optBoolean("recording", false) -> "Recording"
                            else -> obs.optString("obsVersion", "").let { if (it.isBlank()) "Connected" else "OBS $it" }
                        },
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
                if (data == null) {
                    if (failed) {
                        BarNoticeCard(
                            icon = "close",
                            title = "Could not load OBS",
                            body = "Make sure the computer's service is running and the plugin is up to date.",
                        )
                    } else {
                        BarLoadingCard()
                    }
                    return@Column
                }
                if (!available && !openingPicker) {
                    BarNoticeCard(
                        icon = "live",
                        title = "OBS is not reachable",
                        body = obs?.optString("error", "").orEmpty().ifBlank {
                            "Start OBS on the computer."
                        } + " · In OBS: Tools → WebSocket Server Settings → Enable WebSocket server."
                    )
                }
                if (!allowed) {
                    BarNoticeCard(
                        icon = "lock",
                        title = "OBS control is off for this phone",
                        body = "On the computer run: omarchy-remote perms <phone> allow obs_control",
                    )
                }
                if (!available) {
                    if (openingPicker) {
                        BarLoadingCard()
                    }
                    return@Column
                }

                val state = obs!!
                val streaming = state.optBoolean("streaming", false)
                val recording = state.optBoolean("recording", false)
                val paused = state.optBoolean("recordPaused", false)
                val live = streaming || recording

                // --- LIVE / REC status --------------------------------------
                if (live) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(RoundedCornerShape(26.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        if (streaming) {
                            ObsBadgeRow(
                                color = OBS_LIVE,
                                icon = "live",
                                title = "LIVE",
                                time = formatObsDuration(state.optLong("streamDuration", 0)),
                            )
                        }
                        if (recording) {
                            ObsBadgeRow(
                                color = OBS_REC,
                                icon = "record",
                                title = if (paused) "REC PAUSED" else "RECORDING",
                                time = formatObsDuration(state.optLong("recordDuration", 0)),
                            )
                        }
                    }
                }

                // --- Main controls -------------------------------------------
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(26.dp))
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                ) {
                    SectionTitle("CONTROL")
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            GlassIconButton(
                                icon = if (streaming) "stop" else "live",
                                contentDescription = if (streaming) "Stop streaming" else "Start streaming",
                                onClick = {
                                    if (!allowed) return@GlassIconButton
                                    if (streaming) confirmStop = "stream"
                                    else send(JSONObject().put("action", "stream_start"))
                                },
                                enabled = allowed && pending == null,
                                emphasised = streaming,
                                tint = if (streaming) OBS_LIVE else OmarchyForeground,
                                size = 46.dp,
                                iconSize = 19.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Stream", color = OmarchyForeground, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    if (streaming) "Live · tap to stop" else "Not streaming",
                                    color = OmarchyMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            GlassIconButton(
                                icon = if (recording) "stop" else "record",
                                contentDescription = if (recording) "Stop recording" else "Start recording",
                                onClick = {
                                    if (!allowed) return@GlassIconButton
                                    if (recording) confirmStop = "record"
                                    else send(JSONObject().put("action", "record_start"))
                                },
                                enabled = allowed && pending == null,
                                emphasised = recording,
                                tint = if (recording) OBS_REC else OmarchyForeground,
                                size = 46.dp,
                                iconSize = 19.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Record", color = OmarchyForeground, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    if (recording) (if (paused) "Paused" else "Recording · tap to stop")
                                    else "Not recording",
                                    color = OmarchyMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ObsMiniButton(
                            modifier = Modifier.weight(1f),
                            icon = if (recording) "pause" else "pause",
                            label = "Pause",
                            active = paused,
                            enabled = allowed && pending == null && recording,
                            onClick = { send(JSONObject().put("action", "record_pause")) },
                        )
                        ObsMiniButton(
                            modifier = Modifier.weight(1f),
                            icon = "camera",
                            label = if (state.optBoolean("virtualCam", false)) "Vcam on" else "Vcam",
                            active = state.optBoolean("virtualCam", false),
                            enabled = allowed && pending == null,
                            onClick = { send(JSONObject().put("action", "virtualcam_toggle")) },
                        )
                        if (state.optBoolean("replayBuffer", false)) {
                            ObsMiniButton(
                                modifier = Modifier.weight(1f),
                                icon = "rewind",
                                label = "Replay",
                                active = false,
                                enabled = allowed && pending == null,
                                onClick = { send(JSONObject().put("action", "replay_save")) },
                            )
                        } else {
                            ObsMiniButton(
                                modifier = Modifier.weight(1f),
                                icon = "rewind",
                                label = "Replay",
                                active = false,
                                enabled = allowed && pending == null,
                                onClick = { send(JSONObject().put("action", "replay_start")) },
                            )
                        }
                        ObsMiniButton(
                            modifier = Modifier.weight(1f),
                            icon = "bolt",
                            label = if (state.optBoolean("studioMode", false)) "Studio on" else "Studio",
                            active = state.optBoolean("studioMode", false),
                            enabled = allowed && pending == null,
                            onClick = {
                                send(JSONObject().put("action", "studio_mode")
                                    .put("on", !state.optBoolean("studioMode", false)))
                            },
                        )
                    }
                }

                // --- Scenes ---------------------------------------------------
                val scenes = state.optJSONArray("scenes") ?: JSONArray()
                if (scenes.length() > 0) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(RoundedCornerShape(26.dp))
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionTitle("SCENES")
                            Spacer(Modifier.weight(1f))
                            if (state.optBoolean("studioMode", false)) {
                                GlassIconButton(
                                    icon = "forward",
                                    contentDescription = "Trigger studio mode transition",
                                    onClick = { send(JSONObject().put("action", "studio_transition")) },
                                    enabled = allowed && pending == null,
                                    size = 36.dp,
                                    iconSize = 15.dp,
                                    emphasised = true,
                                )
                            }
                        }
                        val current = state.optString("scene", "")
                        val preview = state.optString("previewScene", "")
                        for (i in 0 until scenes.length()) {
                            val scene = scenes.optJSONObject(i) ?: continue
                            val name = scene.optString("name", "")
                            val active = name == current
                            val isPreview = state.optBoolean("studioMode", false) && name == preview
                            ObsSceneRow(
                                name = name,
                                active = active,
                                preview = isPreview,
                                accent = OBS_ACCENT,
                                enabled = allowed && pending == null,
                                onClick = {
                                    val payload = JSONObject().put("action", "scene").put("name", name)
                                    send(payload)
                                },
                                onLongClick = {
                                    if (state.optBoolean("studioMode", false)) {
                                        send(JSONObject().put("action", "preview_scene").put("name", name))
                                    }
                                },
                                studio = state.optBoolean("studioMode", false),
                            )
                        }
                    }
                }

                // --- Sources (visibility) -------------------------------------
                val sources = state.optJSONArray("sources") ?: JSONArray()
                if (sources.length() > 0) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(RoundedCornerShape(26.dp))
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                    ) {
                        val captures = state.optJSONArray("captures") ?: JSONArray()
                        val capture = captures.optJSONObject(0)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionTitle("SOURCES · ${state.optString("scene", "")}")
                            Spacer(Modifier.weight(1f))
                            if (capture != null) {
                                GlassIconButton(
                                    icon = "scan",
                                    contentDescription = "Choose whole desktop or a single window to capture",
                                    onClick = {
                                        openingPicker = true
                                        send(JSONObject().put("action", "pick_source"))
                                    },
                                    enabled = allowed && pending == null,
                                    size = 36.dp,
                                    iconSize = 16.dp,
                                )
                            }
                        }
                        if (capture != null) {
                            Text(
                                "Capture: whole desktop or one window. Tap the picker to choose it here on the phone; region selection opens on the computer.",
                                color = OmarchyMuted,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                            )
                        }
                        for (i in 0 until sources.length()) {
                            val source = sources.optJSONObject(i) ?: continue
                            val name = source.optString("name", "")
                            val visible = source.optBoolean("visible", true)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                BarIconTile(
                                    icon = if (visible) "monitor" else "eye-off",
                                    tint = if (visible) OBS_ACCENT else OmarchyMuted,
                                    size = 38.dp,
                                    iconSize = 17.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        name,
                                        color = if (visible) OmarchyForeground else OmarchyMuted,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (visible) "Shown in program" else "Hidden — tap the eye to show",
                                        color = if (visible) OmarchyMuted else OmarchyUrgent,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                GlassIconButton(
                                    icon = if (visible) "eye" else "eye-off",
                                    contentDescription = if (visible) "Hide $name" else "Show $name",
                                    onClick = {
                                        send(JSONObject().put("action", "source_visible")
                                            .put("name", name).put("visible", !visible))
                                    },
                                    enabled = allowed && pending == null,
                                    size = 38.dp,
                                    iconSize = 17.dp,
                                    emphasised = visible,
                                    tint = if (visible) OBS_ACCENT else OmarchyMuted,
                                )
                            }
                        }
                    }
                }

                // --- Audio mixer ----------------------------------------------
                val inputs = state.optJSONArray("inputs") ?: JSONArray()
                if (inputs.length() > 0) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(RoundedCornerShape(26.dp))
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                    ) {
                        SectionTitle("AUDIO")
                        for (i in 0 until inputs.length()) {
                            val input = inputs.optJSONObject(i) ?: continue
                            ObsAudioRow(
                                input = input,
                                accent = OBS_ACCENT,
                                enabled = allowed && pending == null,
                                onMute = { mute ->
                                    send(JSONObject().put("action", "input_mute")
                                        .put("name", input.optString("name", "")).put("mute", mute))
                                },
                                onVolume = { value ->
                                    send(JSONObject().put("action", "input_volume")
                                        .put("name", input.optString("name", ""))
                                        .put("value", value))
                                },
                            )
                        }
                    }
                }

                // --- Transitions ----------------------------------------------
                val transitions = state.optJSONArray("transitions") ?: JSONArray()
                if (transitions.length() > 0) {
                    val currentTransition = state.optString("transition", "")
                    val duration = state.optInt("transitionDuration", 300)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(RoundedCornerShape(26.dp))
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                    ) {
                        SectionTitle("TRANSITION")
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        ) {
                            for (i in 0 until transitions.length()) {
                                val name = transitions.optString(i, "")
                                if (name.isBlank()) continue
                                OptionChip(
                                    label = name,
                                    selected = name == currentTransition,
                                    accent = OBS_ACCENT,
                                    onClick = {
                                        if (allowed && pending == null) {
                                            send(JSONObject().put("action", "transition").put("name", name))
                                        }
                                    },
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Duration", color = OmarchyMuted, fontSize = 11.sp)
                            for (ms in listOf(150, 300, 500, 1000)) {
                                OptionChip(
                                    label = if (ms >= 1000) "${ms / 1000}s" else "$ms ms",
                                    selected = duration == ms,
                                    accent = OBS_ACCENT,
                                    onClick = {
                                        if (allowed && pending == null) {
                                            send(JSONObject().put("action", "transition_duration")
                                                .put("ms", ms))
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                // --- Stats ----------------------------------------------------
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(22.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    MiniStat(
                        icon = "fps",
                        label = "FPS",
                        value = state.optDouble("fps", 0.0).let {
                            if (it > 0) String.format(java.util.Locale.ROOT, "%.0f", it) else "—"
                        },
                        accent = OBS_ACCENT,
                        modifier = Modifier.weight(1f),
                    )
                    MiniStat(
                        icon = "cpu",
                        label = "CPU",
                        value = String.format(java.util.Locale.ROOT, "%.0f%%", state.optDouble("cpu", 0.0)),
                        accent = OBS_ACCENT,
                        modifier = Modifier.weight(1f),
                    )
                    MiniStat(
                        icon = "refresh",
                        label = "Skipped",
                        value = state.optLong("skippedFrames", 0).toString(),
                        accent = OBS_ACCENT,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // The portal's source picker, answered here on the phone.
        val offer = data?.optJSONObject("picker")
        if (openingPicker && offer == null) {
            ObsPickerLoading()
        } else if (offer != null && allowed) {
            ObsPickerSheet(
                offer = offer,
                enabled = pending == null,
                onChoose = { choice -> choosePicker(choice) },
            )
        }
    }

    val stopTarget = confirmStop
    if (stopTarget != null && obs != null) {
        val stopStream = stopTarget == "stream"
        ConfirmDialog(
            title = if (stopStream) "Stop streaming?" else "Stop recording?",
            body = if (stopStream) "Viewers will be disconnected and the broadcast ends."
            else "The recording will be saved and closed.",
            confirmLabel = "Stop",
            destructive = true,
            onConfirm = {
                confirmStop = null
                send(
                    JSONObject()
                        .put("action", if (stopStream) "stream_stop" else "record_stop")
                        .put("confirm", true)
                )
            },
            onDismiss = { confirmStop = null },
        )
    }
}

/** Shown between tapping the picker and the source panel arriving. */
@Composable
private fun ObsPickerLoading() {
    val transition = rememberInfiniteTransition(label = "obs-picker-loading")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .pointerInput(Unit) { detectTapGestures { } }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF18211F))
                .glassPanel(RoundedCornerShape(28.dp))
                .padding(horizontal = 22.dp, vertical = 26.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(OBS_ACCENT.copy(alpha = 0.18f + 0.12f * pulse))
                    .border(1.dp, OBS_ACCENT.copy(alpha = 0.45f + 0.35f * pulse), RoundedCornerShape(22.dp)),
            ) {
                AssetIcon("scan", OBS_ACCENT.copy(alpha = 0.55f + 0.45f * pulse), Modifier.size(28.dp))
            }
            Text(
                "Preparing the source picker…",
                color = OmarchyForeground,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Text(
                "Restarting OBS capture. The picker opens here in a moment.",
                color = OmarchyMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ObsBadgeRow(color: Color, icon: String, title: String, time: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(color.copy(alpha = 0.22f))
                .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
        ) {
            AssetIcon(icon, color, Modifier.size(17.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            title,
            color = color,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            modifier = Modifier.weight(1f),
        )
        Text(
            time,
            color = OmarchyForeground,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ObsMiniButton(
    icon: String,
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        GlassIconButton(
            icon = icon,
            contentDescription = label,
            onClick = onClick,
            enabled = enabled,
            emphasised = active,
            size = 42.dp,
            iconSize = 17.dp,
            tint = if (active) OBS_ACCENT else OmarchyForeground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            color = if (active) OBS_ACCENT else OmarchyMuted,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ObsSceneRow(
    name: String,
    active: Boolean,
    preview: Boolean,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    studio: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (active) accent.copy(alpha = 0.20f)
                else if (preview) accent.copy(alpha = 0.10f)
                else Color.White.copy(alpha = 0.04f)
            )
            .border(
                1.dp,
                if (active) accent.copy(alpha = 0.60f) else Color.White.copy(alpha = 0.10f),
                RoundedCornerShape(18.dp),
            )
            .pointerInput(name, enabled) {
                detectTapGestures(
                    onTap = { if (enabled) onClick() },
                    onLongPress = { if (enabled) onLongClick() },
                )
            }
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        AssetIcon(
            if (active) "check" else "screen",
            if (active) accent else OmarchyMuted,
            Modifier.size(16.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            name,
            color = if (active) OmarchyForeground else OmarchyMuted,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (active) {
            Text("PROGRAM", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        } else if (preview) {
            Text("PREVIEW", color = accent.copy(alpha = 0.85f), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        } else if (studio) {
            Text("hold = preview", color = OmarchyMuted.copy(alpha = 0.7f), fontSize = 9.sp)
        }
    }
}

@Composable
private fun ObsAudioRow(
    input: JSONObject,
    accent: Color,
    enabled: Boolean,
    onMute: (Boolean) -> Unit,
    onVolume: (Int) -> Unit,
) {
    val name = input.optString("name", "")
    val mute = input.optBoolean("mute", false)
    val started = input.optDouble("volume", 100.0).toFloat().coerceIn(0f, 100f)
    var value by remember(name) { mutableStateOf(started) }
    var dragging by remember(name) { mutableStateOf(false) }
    LaunchedEffect(started) {
        if (!dragging) value = started
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(
                icon = if (mute) "mute" else "mic",
                contentDescription = if (mute) "Unmute $name" else "Mute $name",
                onClick = { onMute(!mute) },
                enabled = enabled,
                size = 38.dp,
                iconSize = 16.dp,
                tint = if (mute) OmarchyMuted else accent,
                emphasised = !mute,
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    color = if (mute) OmarchyMuted else OmarchyForeground,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (mute) "Muted" else "${value.roundToInt()}%",
                    color = if (mute) OmarchyMuted else accent,
                    fontSize = 11.sp,
                )
            }
        }
        Slider(
            value = value,
            onValueChange = {
                dragging = true
                value = it
            },
            onValueChangeFinished = {
                dragging = false
                onVolume(value.roundToInt())
            },
            enabled = enabled && !mute,
            valueRange = 0f..100f,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.14f),
                disabledThumbColor = OmarchyMuted.copy(alpha = 0.4f),
                disabledActiveTrackColor = OmarchyMuted.copy(alpha = 0.3f),
            ),
            modifier = Modifier.fillMaxWidth().height(28.dp),
        )
    }
}

/** The portal's source picker drawn on the phone: screens, windows, or the computer. */
@Composable
private fun ObsPickerSheet(
    offer: JSONObject,
    enabled: Boolean,
    onChoose: (String) -> Unit,
) {
    val outputs = offer.optJSONArray("outputs") ?: JSONArray()
    val windows = offer.optJSONArray("windows") ?: JSONArray()
    val workspaces = offer.optJSONArray("workspaces") ?: JSONArray()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .pointerInput(Unit) { detectTapGestures { } }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF18211F))
                .glassPanel(RoundedCornerShape(28.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BarIconTile(icon = "scan", tint = OBS_ACCENT, size = 40.dp, iconSize = 18.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "CHOOSE WHAT TO CAPTURE",
                        color = OmarchyMuted,
                        fontSize = 10.sp,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "OBS asked for a source",
                        color = OmarchyForeground,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (outputs.length() > 0) {
                    SectionTitle("SCREENS · WHOLE DESKTOP")
                    for (i in 0 until outputs.length()) {
                        val output = outputs.optJSONObject(i) ?: continue
                        val name = output.optString("name", "")
                        if (name.isBlank()) continue
                        val w = output.optInt("w", 0)
                        val h = output.optInt("h", 0)
                        ObsPickerRow(
                            icon = "monitor",
                            title = name,
                            subtitle = if (w > 0 && h > 0) "Whole desktop · ${w}×${h}" else "Whole desktop",
                            enabled = enabled,
                            onClick = { onChoose("screen:$name") },
                        )
                    }
                }
                if (windows.length() > 0) {
                    SectionTitle("WINDOWS · SINGLE WINDOW")
                    for (i in 0 until windows.length()) {
                        val window = windows.optJSONObject(i) ?: continue
                        val handle = window.optLong("handle", 0)
                        if (handle <= 0) continue
                        val cls = window.optString("class", "")
                        val title = window.optString("title", "").ifBlank { cls.ifBlank { "Window" } }
                        ObsPickerRow(
                            icon = "screen",
                            title = title,
                            subtitle = if (cls.isNotBlank() && cls != title) cls else "Single window",
                            enabled = enabled,
                            onClick = { onChoose("window:$handle") },
                        )
                    }
                }
                if (workspaces.length() > 0) {
                    SectionTitle("WORKSPACES")
                    for (i in 0 until workspaces.length()) {
                        val workspace = workspaces.optJSONObject(i) ?: continue
                        val id = workspace.optLong("id", 0)
                        if (id <= 0) continue
                        val name = workspace.optString("name", "").ifBlank { "Workspace $id" }
                        ObsPickerRow(
                            icon = "grid",
                            title = name,
                            subtitle = "Single workspace",
                            enabled = enabled,
                            onClick = { onChoose("workspace-id:$id") },
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ObsPickerButton("Region on computer", enabled, Modifier.weight(1f)) { onChoose("computer") }
                ObsPickerButton("Cancel", enabled, Modifier.weight(1f)) { onChoose("cancel") }
            }
        }
    }
}

@Composable
private fun ObsPickerRow(
    icon: String,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
            .pointerInput(title, enabled) {
                detectTapGestures(onTap = { if (enabled) onClick() })
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        AssetIcon(icon, OBS_ACCENT, Modifier.size(16.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = if (enabled) OmarchyForeground else OmarchyMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                color = OmarchyMuted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        AssetIcon("chevron-right", OmarchyMuted, Modifier.size(14.dp))
    }
}

@Composable
private fun ObsPickerButton(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 11.dp),
    ) {
        Text(
            label,
            color = if (enabled) OmarchyForeground else OmarchyMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
