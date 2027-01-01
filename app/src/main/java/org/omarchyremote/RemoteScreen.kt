package org.omarchyremote

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/** One equal-width cell of the action row; its glass button fills the cell
 *  width up to [ACTION_MAX] so all cells share one size on any phone. */
private val ACTION_MAX = 46.dp

@Composable
private fun androidx.compose.foundation.layout.RowScope.ActionCell(
    icon: String,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) {
        val side = minOf(maxWidth, ACTION_MAX)
        GlassIconButton(
            icon = icon,
            contentDescription = label,
            onClick = onClick,
            enabled = enabled,
            size = side,
            iconSize = side * 0.42f,
        )
    }
}

@Composable
fun RemoteScreen(
    pairing: Pairing,
    state: RemoteUiState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolumeUp: () -> Unit,
    onVolumeDown: () -> Unit,
    onMute: () -> Unit,
    onVolumeSet: (Int) -> Unit,
    onPaste: (String, Boolean) -> Unit,
    onUpload: (String, Boolean) -> Unit,
    onFolders: (String, Boolean) -> Unit,
    onAddFolder: () -> Unit,
    onSendFolders: () -> Unit,
    onCancelFolders: () -> Unit,
    onRemoveFolder: (String) -> Unit,
    onOpenMouse: () -> Unit,
    onEnableMirrorControl: () -> Unit,
    onSelectPlayer: (String) -> Unit,
    onReply: (String, String) -> Unit,
    onMarkRead: (String) -> Unit,
    onAcceptClipboard: (PendingClipboard) -> Unit,
    onDeclineClipboard: (PendingClipboard) -> Unit,
    onLiveSurface: (android.view.Surface) -> Unit,
    onLiveSurfaceLost: (android.view.Surface) -> Unit,
    onOpenFullscreen: () -> Unit,
    gameActive: Boolean,
    onOpenGame: () -> Unit,
    onUnpair: () -> Unit,
    filesAccess: Boolean = true,
    onOpenFilesAccess: () -> Unit = {},
    onOpenPresent: () -> Unit = {},
    onOpenBar: () -> Unit = {},
    onOpenObs: () -> Unit = {},
    onDismissDesktopNotification: (String) -> Unit = {},
    onScreenshot: () -> Unit = {},
) {
    val player = state.player
    var replyTo by remember { mutableStateOf<String?>(null) }
    var islandExpanded by remember { mutableStateOf(false) }
    // Which share is waiting for a destination: "" / "clipboard" / "files".
    // Other online phones are offered as targets next to the computer; with
    // none of them there is nothing to ask.
    val selfId = state.deviceId.ifBlank { pairing.deviceId }
    val otherDevices = state.devices.filter { it.online && it.id != selfId }
    var confirmUnpair by remember { mutableStateOf(false) }

    // The live stream itself is started and stopped one level up (MainActivity),
    // so moving into the fullscreen player does not interrupt it.
    var sendPicker by remember { mutableStateOf("") }
    BackHandler(enabled = sendPicker != "") { sendPicker = "" }

    if (confirmUnpair) {
        ConfirmDialog(
            title = "Disconnect and unpair?",
            body = "This phone will forget the computer's pairing. Scan the computer's QR code to pair again.",
            confirmLabel = "Unpair",
            destructive = true,
            onConfirm = {
                confirmUnpair = false
                onUnpair()
            },
            onDismiss = { confirmUnpair = false },
        )
    }

    Box(Modifier.fillMaxSize()) {
        LiquidBackdrop()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            // --- Connection strip ---------------------------------------------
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
                Text(
                    text = when {
                        state.pairingExpired -> "Pairing expired"
                        state.disconnected -> "Computer stopped the session"
                        state.connected -> "Connected to ${pairing.host}"
                        else -> state.error ?: "Connecting…"
                    },
                    color = if (state.connected) OmarchyMuted else OmarchyUrgent,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                // Hidden entirely unless the computer opted in to OBS control;
                // people who do not use OBS never see an OBS button.
                if (state.obsEnabled) {
                    GlassIconButton(
                        icon = "live",
                        contentDescription = "OBS Studio control",
                        onClick = onOpenObs,
                        size = 40.dp,
                        iconSize = 17.dp,
                    )
                    Spacer(Modifier.width(6.dp))
                }
                GlassIconButton(
                    icon = "unpair",
                    contentDescription = "Disconnect and unpair",
                    onClick = { confirmUnpair = true },
                    size = 40.dp,
                    iconSize = 17.dp,
                )
            }

            // --- Game running: way back to the second screen -------------------
            if (gameActive) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(18.dp))
                        .combinedClickable(onClick = onOpenGame)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AssetIcon(
                        name = "gamepad",
                        tint = OmarchyForeground,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Game running",
                            color = OmarchyForeground,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            "Open the second screen",
                            color = OmarchyMuted,
                            fontSize = 11.sp,
                        )
                    }
                }
            }

            // --- Mirror control banner ----------------------------------------
            if (state.mirrorRequested && state.mirrorControlOff) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Mirror is showing your screen",
                            color = OmarchyForeground,
                            fontSize = 13.sp,
                        )
                        Text(
                            "Enable control in Settings to tap and type from the computer",
                            color = OmarchyMuted,
                            fontSize = 11.sp,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    GlassIconButton(
                        icon = "keyboard",
                        contentDescription = "Open accessibility settings",
                        onClick = onEnableMirrorControl,
                        size = 40.dp,
                        iconSize = 17.dp,
                    )
                }
            }

            // --- Clipboard offers from other phones ----------------------------
            // Nothing reaches this phone's clipboard until the user accepts,
            // so a paired sender cannot replace it silently.
            state.pendingClipboards.forEach { offer ->
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Clipboard from ${offer.fromName}",
                            color = OmarchyForeground,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            offer.text.replace('\n', ' '),
                            color = OmarchyMuted,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    GlassIconButton(
                        icon = "check",
                        contentDescription = "Paste clipboard from ${offer.fromName}",
                        onClick = { onAcceptClipboard(offer) },
                        size = 38.dp,
                        iconSize = 16.dp,
                        emphasised = true,
                    )
                    Spacer(Modifier.width(6.dp))
                    GlassIconButton(
                        icon = "close",
                        contentDescription = "Decline clipboard from ${offer.fromName}",
                        onClick = { onDeclineClipboard(offer) },
                        size = 38.dp,
                        iconSize = 16.dp,
                    )
                }
            }

            // --- Folders waiting to be sent -------------------------------------
            if (state.pendingFolders.isNotEmpty()) {
                val targetName = state.folderTarget.let { id ->
                    if (id.isEmpty()) "This computer"
                    else state.devices.firstOrNull { it.id == id }?.name ?: "phone"
                } + (if (state.folderDirect && state.folderTarget.isNotEmpty()) " directly" else "")
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(20.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Folders to send",
                                color = OmarchyForeground,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "To $targetName · ${state.pendingFolders.size} folder"
                                    + (if (state.pendingFolders.size == 1) "" else "s"),
                                color = OmarchyMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    state.pendingFolders.forEach { folder ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 3.dp),
                        ) {
                            AssetIcon(
                                name = "folder",
                                tint = OmarchyForeground,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                folder.name,
                                color = OmarchyForeground,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            GlassIconButton(
                                icon = "close",
                                contentDescription = "Remove folder ${folder.name}",
                                onClick = { onRemoveFolder(folder.id) },
                                size = 30.dp,
                                iconSize = 12.dp,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassIconButton(
                            icon = "folder-plus",
                            contentDescription = "Add another folder",
                            onClick = onAddFolder,
                            size = 42.dp,
                            iconSize = 18.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        GlassIconButton(
                            icon = "close",
                            contentDescription = "Cancel sending folders",
                            onClick = onCancelFolders,
                            size = 42.dp,
                            iconSize = 18.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        GlassIconButton(
                            icon = "check",
                            contentDescription = "Send folders",
                            onClick = onSendFolders,
                            size = 42.dp,
                            iconSize = 18.dp,
                            emphasised = true,
                        )
                    }
                }
            }

            // --- Player picker ------------------------------------------------
            if (state.players.size > 1) {
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.players.forEach { choice ->
                        PlayerRow(choice = choice, onClick = { onSelectPlayer(choice.id) })
                    }
                }
            }

            // --- Dynamic island ------------------------------------------------
            Spacer(Modifier.height(10.dp))
            DynamicIsland(
                player = player,
                artwork = state.artwork,
                expanded = islandExpanded,
                onToggleExpand = { islandExpanded = !islandExpanded },
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrevious = onPrevious,
            )

            // --- Artwork with swipe gestures -----------------------------------
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .glassPanel(RoundedCornerShape(30.dp))
                    .pointerInput(player?.title) {
                        var totalX = 0f
                        detectDragGesturesAfterLongPress(
                            onDragStart = { totalX = 0f },
                            onDragEnd = {
                                // Hold and drag right goes back, left goes forward.
                                if (abs(totalX) > size.width * 0.18f) {
                                    if (totalX > 0) onPrevious() else onNext()
                                }
                                totalX = 0f
                            },
                            onDragCancel = { totalX = 0f },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                totalX += dragAmount.x
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                val art = state.artwork
                if (state.livePending && !state.liveActive) {
                    // The computer is asking its user to allow the live view;
                    // nothing is captured until they do.
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AssetIcon(
                            name = "play",
                            tint = OmarchyMuted,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Waiting for approval",
                            color = OmarchyForeground,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Allow the live video on the computer to watch it here",
                            color = OmarchyMuted,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else if (state.liveActive) {
                    // The computer is streaming the playing window's video;
                    // show it in place of the cover, letterboxed to its shape.
                    val ratio = if (state.liveWidth > 0 && state.liveHeight > 0)
                        state.liveWidth.toFloat() / state.liveHeight.toFloat() else 1f
                    Box(
                        modifier = Modifier.fillMaxSize().padding(10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        AndroidView(
                            factory = { context ->
                                SurfaceView(context).apply {
                                    holder.addCallback(object : SurfaceHolder.Callback {
                                        override fun surfaceCreated(holder: SurfaceHolder) {
                                            onLiveSurface(holder.surface)
                                        }
                                        override fun surfaceChanged(
                                            holder: SurfaceHolder, format: Int, width: Int, height: Int,
                                        ) = Unit
                                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                                            onLiveSurfaceLost(holder.surface)
                                        }
                                    })
                                }
                            },
                            modifier = (if (ratio >= 1f) Modifier.fillMaxWidth()
                                else Modifier.fillMaxHeight())
                                .aspectRatio(ratio)
                                .clip(RoundedCornerShape(22.dp)),
                        )
                    }
                    // Fullscreen sits in the bottom-right corner of the live
                    // picture, where a video player puts it.
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(18.dp),
                    ) {
                        GlassIconButton(
                            icon = "fullscreen",
                            contentDescription = "Play full screen",
                            onClick = onOpenFullscreen,
                            size = 40.dp,
                            iconSize = 17.dp,
                        )
                    }
                    // The computer paused the capture because the approved
                    // window is hidden, covered or on another workspace.
                    if (state.livePaused) {
                        Text(
                            "Live view paused",
                            color = OmarchyForeground,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 16.dp)
                                .liquidGlass(RoundedCornerShape(999.dp))
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                } else if (art != null) {
                    // Many players (Chromium's YouTube session in particular)
                    // publish a very small thumbnail, so blowing it up to fill a
                    // square both crops the picture and shows the pixels. Fill
                    // the square with a blurred copy and draw the real image
                    // whole, at its aspect ratio.
                    Image(
                        bitmap = art.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        alpha = 0.55f,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(30.dp))
                            .blur(38.dp),
                    )
                    Image(
                        bitmap = art.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp)
                            .clip(RoundedCornerShape(22.dp)),
                    )
                } else {
                    AssetIcon(
                        name = "play",
                        tint = OmarchyMuted.copy(alpha = 0.30f),
                        contentDescription = null,
                        modifier = Modifier.size(72.dp),
                    )
                }
            }

            // --- Track ---------------------------------------------------------
            Spacer(Modifier.height(14.dp))
            Text(
                text = when {
                    player == null -> "Nothing playing"
                    player.title.isBlank() -> "Unknown track"
                    else -> player.title
                },
                color = OmarchyForeground,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = listOfNotNull(
                    player?.artist?.takeIf { it.isNotBlank() },
                    player?.album?.takeIf { it.isNotBlank() },
                ).joinToString(" · "),
                color = OmarchyMuted,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(10.dp))

            // --- Seek slider ----------------------------------------------------
            // Only browsers and players that actually implement MPRIS seeking
            // get a bar; Firefox reports CanSeek but keeps Position at 0, so a
            // bar there would be a lie.
            // Some players omit the duration while playing and report it only
            // when paused. Seeking still works, so the bar is shown whenever the
            // player advertises CanSeek; SeekBar supplies a fallback span.
            val seekable = player != null && player.canSeek
            if (seekable) {
                SeekBar(
                    positionMs = player.positionMs,
                    lengthMs = player.lengthMs,
                    enabled = true,
                    onSeek = onSeek,
                )
                Spacer(Modifier.height(6.dp))
            }

            // --- Transport -----------------------------------------------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    icon = "previous",
                    contentDescription = "Previous track",
                    onClick = onPrevious,
                    enabled = player?.canPrevious == true,
                    size = 52.dp,
                    iconSize = 21.dp,
                )
                Spacer(Modifier.width(14.dp))
                GlassIconButton(
                    icon = if (player?.isPlaying == true) "pause" else "play",
                    contentDescription = if (player?.isPlaying == true) "Pause" else "Play",
                    onClick = onPlayPause,
                    enabled = player != null && !state.busy,
                    size = 76.dp,
                    iconSize = 32.dp,
                    emphasised = true,
                )
                Spacer(Modifier.width(14.dp))
                GlassIconButton(
                    icon = "next",
                    contentDescription = "Next track",
                    onClick = onNext,
                    enabled = player?.canNext == true,
                    size = 52.dp,
                    iconSize = 21.dp,
                )
            }

            Spacer(Modifier.height(10.dp))

            // --- Volume: tap steps, long-press mutes ---------------------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    icon = "volume-down",
                    contentDescription = "Volume down (hold to mute)",
                    onClick = onVolumeDown,
                    onLongClick = onMute,
                    size = 44.dp,
                    iconSize = 18.dp,
                )

                var slider by remember(state.volume, state.muted) {
                    mutableStateOf(state.volume.toFloat())
                }
                Slider(
                    value = slider,
                    onValueChange = { slider = it },
                    onValueChangeFinished = { onVolumeSet(slider.toInt().coerceIn(0, 150)) },
                    valueRange = 0f..150f,
                    colors = SliderDefaults.colors(
                        thumbColor = OmarchyForeground,
                        activeTrackColor = OmarchyForeground.copy(alpha = 0.85f),
                        inactiveTrackColor = OmarchyBorder,
                    ),
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                )

                Text(
                    text = if (state.muted) "Muted" else "${state.volume}%",
                    color = OmarchyMuted,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(48.dp),
                )

                GlassIconButton(
                    icon = "volume-up",
                    contentDescription = "Volume up (hold to mute)",
                    onClick = onVolumeUp,
                    onLongClick = onMute,
                    size = 44.dp,
                    iconSize = 18.dp,
                )
            }

            Spacer(Modifier.height(10.dp))

            // --- Clipboard and files -------------------------------------------
            // Seven controls share one row. On a narrow phone seven fixed 46 dp
            // buttons plus gaps do not fit, so each cell is an equal share of
            // the row (weight) and its button shrinks to that cell when needed:
            // every box stays the same size on every screen width.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ActionCell(icon = "mouse", label = "Mouse and trackpad", onClick = onOpenMouse)
                ActionCell(
                    icon = "clipboard",
                    label = "Send clipboard to computer or another phone",
                    onClick = {
                        if (otherDevices.isEmpty()) onPaste("", false) else sendPicker = "clipboard"
                    },
                )
                ActionCell(
                    icon = "upload",
                    label = "Send files or photos to computer or another phone",
                    onClick = {
                        if (otherDevices.isEmpty()) onUpload("", false) else sendPicker = "files"
                    },
                )
                ActionCell(
                    icon = "folder",
                    label = "Send folders to computer or another phone",
                    onClick = {
                        if (otherDevices.isEmpty()) onFolders("", false) else sendPicker = "folders"
                    },
                )
                ActionCell(icon = "present", label = "Lock computer and presentation mode", onClick = onOpenPresent)
                ActionCell(
                    icon = "screenshot",
                    label = if (state.screenshotBusy) "Taking screenshot…"
                        else "Take a screenshot of the computer",
                    onClick = onScreenshot,
                    enabled = !state.screenshotBusy,
                )
                ActionCell(icon = "grid", label = "Bar widgets from the computer", onClick = onOpenBar)
            }

            // --- Share phone files with the computer ---------------------------
            if (!filesAccess) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconButton(
                        icon = "folder",
                        contentDescription = "Share phone files with the computer",
                        onClick = onOpenFilesAccess,
                        size = 40.dp,
                        iconSize = 17.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Share phone files",
                            color = OmarchyForeground,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Let the computer browse and copy files from this phone",
                            color = OmarchyMuted,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    GlassIconButton(
                        icon = "check",
                        contentDescription = "Allow the computer to browse phone files",
                        onClick = onOpenFilesAccess,
                        size = 38.dp,
                        iconSize = 16.dp,
                        emphasised = true,
                    )
                }
            }

            // --- Notifications from this phone ---------------------------------
            if (state.notifications.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "MESSAGES",
                    color = OmarchyMuted,
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp,
                )
                Spacer(Modifier.height(6.dp))
                state.notifications.forEach { item ->
                    NotificationRow(
                        item = item,
                        replying = replyTo == item.key,
                        onToggleReply = {
                            replyTo = if (replyTo == item.key) null else item.key
                        },
                        onSendReply = { text ->
                            onReply(item.key, text)
                            replyTo = null
                        },
                        onRead = { onMarkRead(item.key) },
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }

            // --- Notifications from the computer --------------------------------
            if (state.desktopNotifications.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "COMPUTER",
                    color = OmarchyMuted,
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp,
                )
                Spacer(Modifier.height(6.dp))
                state.desktopNotifications.asReversed().forEach { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(RoundedCornerShape(18.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = item.title.ifBlank { item.app },
                                    color = OmarchyForeground,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = item.app,
                                    color = OmarchyMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            GlassIconButton(
                                icon = "close",
                                contentDescription = "Dismiss notification",
                                onClick = { onDismissDesktopNotification(item.id) },
                                size = 34.dp,
                                iconSize = 13.dp,
                            )
                        }
                        if (item.text.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = item.text,
                                color = OmarchyMuted,
                                fontSize = 12.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = state.notice.orEmpty(),
                color = OmarchyMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
        }

        // Destination sheet for clipboard / file sharing when several phones
        // are connected. The computer is always a choice; every other online
        // phone is one too, and the computer relays to it.
        if (sendPicker != "" && state.pendingFolders.isEmpty()) {
            val action = sendPicker
            fun choose(target: String, direct: Boolean = false) {
                sendPicker = ""
                when (action) {
                    "clipboard" -> onPaste(target, direct)
                    "folders" -> onFolders(target, direct)
                    else -> onUpload(target, direct)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.50f))
                    .combinedClickable(onClick = { sendPicker = "" }),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .glassPanel(RoundedCornerShape(24.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = when (action) {
                            "clipboard" -> "Send clipboard to"
                            "folders" -> "Send folders to"
                            else -> "Send files to"
                        },
                        color = OmarchyForeground,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    GlassIconButton(
                        icon = "close",
                        contentDescription = "Cancel",
                        onClick = { sendPicker = "" },
                        size = 34.dp,
                        iconSize = 14.dp,
                    )
                }
                Spacer(Modifier.height(10.dp))
                SendTargetRow(
                    name = "This computer",
                    detail = when (action) {
                        "clipboard" -> "Copy to ${pairing.host}'s clipboard"
                        "folders" -> "Save to Documents on ${pairing.host}"
                        else -> "Save to Documents on ${pairing.host}"
                    },
                    onClick = { choose("") },
                )
                otherDevices.forEach { device ->
                    Spacer(Modifier.height(6.dp))
                    SendTargetRow(
                        name = device.name,
                        detail = if (device.p2p) "Via computer · or direct with bolt"
                                 else "Send to this phone",
                        onClick = { choose(device.id) },
                        directAvailable = device.p2p,
                        onDirect = { choose(device.id, true) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SendTargetRow(
    name: String,
    detail: String,
    onClick: () -> Unit,
    directAvailable: Boolean = false,
    onDirect: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                name,
                color = OmarchyForeground,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                detail,
                color = OmarchyMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (directAvailable && onDirect != null) {
            Spacer(Modifier.width(8.dp))
            GlassIconButton(
                icon = "bolt",
                contentDescription = "Send directly to $name (P2P)",
                onClick = onDirect,
                size = 38.dp,
                iconSize = 17.dp,
                emphasised = true,
            )
        }
    }
}

@Composable
private fun NotificationRow(
    item: PhoneNotification,
    replying: Boolean,
    onToggleReply: () -> Unit,
    onSendReply: (String) -> Unit,
    onRead: () -> Unit,
) {
    var text by remember(item.key, replying) { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    item.title.ifBlank { item.app },
                    color = OmarchyForeground,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    item.text,
                    color = OmarchyMuted,
                    fontSize = 12.sp,
                    maxLines = if (replying) 4 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            GlassIconButton(
                icon = if (replying) "close" else "reply",
                contentDescription = if (replying) "Cancel reply" else "Reply",
                onClick = onToggleReply,
                size = 38.dp,
                iconSize = 16.dp,
            )
            Spacer(Modifier.width(6.dp))
            GlassIconButton(
                icon = "check",
                contentDescription = "Mark as read",
                onClick = onRead,
                size = 38.dp,
                iconSize = 16.dp,
            )
        }

        // The reply field opens in place, under the message, not as a dialog.
        if (replying) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Reply…", color = OmarchyMuted) },
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = OmarchyForeground,
                    unfocusedTextColor = OmarchyForeground,
                    cursorColor = OmarchyForeground,
                    focusedBorderColor = Color.White.copy(alpha = 0.35f),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                    focusedContainerColor = Color.White.copy(alpha = 0.05f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.03f),
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                GlassIconButton(
                    icon = "check",
                    contentDescription = "Send reply",
                    onClick = { if (text.isNotBlank()) onSendReply(text) },
                    enabled = text.isNotBlank(),
                    size = 40.dp,
                    iconSize = 17.dp,
                    emphasised = true,
                )
            }
        }
    }
}

@Composable
private fun PlayerRow(choice: PlayerChoice, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(7.dp)
                .background(
                    if (choice.selected) OmarchyForeground else OmarchyMuted.copy(alpha = 0.4f),
                    RoundedCornerShape(4.dp),
                )
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                choice.label,
                color = if (choice.selected) OmarchyForeground else OmarchyMuted,
                fontSize = 12.sp,
                fontWeight = if (choice.selected) FontWeight.Bold else FontWeight.Normal,
            )
            Text(
                choice.title.ifBlank { choice.status },
                color = OmarchyMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DynamicIsland(
    player: PlayerState?,
    artwork: android.graphics.Bitmap?,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    val alpha by animateFloatAsState(if (player != null) 1f else 0.55f, tween(220), label = "island")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(if (expanded) 26.dp else 22.dp))
            .combinedClickable(onClick = onToggleExpand)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (artwork != null) {
                    Image(
                        bitmap = artwork.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(Modifier.fillMaxSize().background(OmarchySurface))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    player?.title?.takeIf { it.isNotBlank() } ?: "Nothing playing",
                    color = OmarchyForeground.copy(alpha = alpha),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    player?.artist.orEmpty(),
                    color = OmarchyMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GlassIconButton(
                icon = if (player?.isPlaying == true) "pause" else "play",
                contentDescription = "Play or pause",
                onClick = onPlayPause,
                enabled = player != null,
                size = 34.dp,
                iconSize = 15.dp,
            )
        }

        if (expanded) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    icon = "previous",
                    contentDescription = "Previous",
                    onClick = onPrevious,
                    enabled = player?.canPrevious == true,
                    size = 38.dp,
                    iconSize = 16.dp,
                )
                Spacer(Modifier.width(10.dp))
                GlassIconButton(
                    icon = "next",
                    contentDescription = "Next",
                    onClick = onNext,
                    enabled = player?.canNext == true,
                    size = 38.dp,
                    iconSize = 16.dp,
                )
            }
        }
    }
}

@Composable
fun SeekBar(
    positionMs: Long,
    lengthMs: Long,
    enabled: Boolean,
    onSeek: (Long) -> Unit,
) {
    var dragging by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(positionMs.toFloat()) }
    // Where we asked the player to go. Held until the player reports a position
    // near it, so the thumb does not snap back to the old spot while the seek
    // travels.
    var requested by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(positionMs, lengthMs, dragging) {
        if (dragging) return@LaunchedEffect
        val target = requested
        if (target != null) {
            if (kotlin.math.abs(positionMs - target) < 2_500) requested = null
            else return@LaunchedEffect
        }
        preview = positionMs.toFloat()
    }

    // A seek that never lands must not pin the thumb forever.
    LaunchedEffect(requested) {
        if (requested == null) return@LaunchedEffect
        kotlinx.coroutines.delay(4000)
        requested = null
        preview = positionMs.toFloat()
    }

    // Prefer the real duration; fall back to a span beyond the current position
    // only when the player does not publish one.
    val range = if (lengthMs > 0) lengthMs.toFloat()
    else (positionMs + 120_000L).coerceAtLeast(120_000L).toFloat()

    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = preview.coerceIn(0f, range),
            onValueChange = {
                dragging = true
                preview = it
            },
            onValueChangeFinished = {
                dragging = false
                val target = preview.toLong().coerceIn(0L, range.toLong())
                requested = target
                onSeek(target)
            },
            valueRange = 0f..range,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = OmarchyForeground,
                activeTrackColor = OmarchyForeground.copy(alpha = 0.85f),
                inactiveTrackColor = OmarchyBorder,
            ),
            modifier = Modifier.fillMaxWidth().height(36.dp),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clock(if (dragging || requested != null) preview.toLong() else positionMs),
                 color = OmarchyMuted, fontSize = 11.sp)
            Text(clock(lengthMs), color = OmarchyMuted, fontSize = 11.sp)
        }
    }
}

fun clock(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}
