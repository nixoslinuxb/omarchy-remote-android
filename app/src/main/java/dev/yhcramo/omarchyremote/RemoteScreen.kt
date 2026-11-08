package dev.yhcramo.omarchyremote

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun RemoteScreen(
    pairing: Pairing,
    state: RemoteUiState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onVolumeUp: () -> Unit,
    onVolumeDown: () -> Unit,
    onMute: () -> Unit,
    onVolumeSet: (Int) -> Unit,
    onPaste: () -> Unit,
    onUpload: () -> Unit,
    onUnpair: () -> Unit,
) {
    val player = state.player

    Box(Modifier.fillMaxSize()) {
        LiquidBackdrop()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            // --- Connection strip ---------------------------------------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
                        state.connected -> "Connected to ${pairing.host}"
                        else -> state.error ?: "Connecting…"
                    },
                    color = if (state.connected) OmarchyMuted else OmarchyUrgent,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                GlassIconButton(
                    icon = "unpair",
                    contentDescription = "Unpair this computer",
                    onClick = onUnpair,
                    size = 40.dp,
                    iconSize = 17.dp,
                )
            }

            // --- Artwork ------------------------------------------------------
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .glassPanel(RoundedCornerShape(30.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val art = state.artwork
                if (art != null) {
                    Image(
                        bitmap = art.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(30.dp)),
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

            // --- Track --------------------------------------------------------
            Spacer(Modifier.height(16.dp))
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
            Spacer(Modifier.height(3.dp))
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

            Spacer(Modifier.height(14.dp))

            // --- Transport (icon-only) ---------------------------------------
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

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    icon = "rewind",
                    contentDescription = "Back 10 seconds",
                    onClick = onSeekBack,
                    enabled = player != null,
                    size = 50.dp,
                    iconSize = 20.dp,
                )
                Spacer(Modifier.width(14.dp))
                GlassIconButton(
                    icon = "forward",
                    contentDescription = "Forward 10 seconds",
                    onClick = onSeekForward,
                    enabled = player != null,
                    size = 50.dp,
                    iconSize = 20.dp,
                )
            }

            Spacer(Modifier.height(10.dp))

            // --- Volume (icons + slider) --------------------------------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    icon = "volume-down",
                    contentDescription = "Volume down",
                    onClick = onVolumeDown,
                    size = 44.dp,
                    iconSize = 18.dp,
                )

                var slider by remember(state.volume, state.muted) {
                    mutableFloatStateOf(state.volume.toFloat())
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
                    contentDescription = "Volume up",
                    onClick = onVolumeUp,
                    size = 44.dp,
                    iconSize = 18.dp,
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                GlassIconButton(
                    icon = "mute",
                    contentDescription = "Mute",
                    onClick = onMute,
                    size = 50.dp,
                    iconSize = 20.dp,
                    tint = if (state.muted) OmarchyUrgent else OmarchyForeground,
                )
                Spacer(Modifier.width(14.dp))
                GlassIconButton(
                    icon = "clipboard",
                    contentDescription = "Send clipboard to computer",
                    onClick = onPaste,
                    size = 50.dp,
                    iconSize = 20.dp,
                )
                Spacer(Modifier.width(14.dp))
                GlassIconButton(
                    icon = "upload",
                    contentDescription = "Send a file or photo to computer",
                    onClick = onUpload,
                    size = 50.dp,
                    iconSize = 20.dp,
                )
            }

            // Transient feedback under the icon row; the controls stay icon-only.
            Text(
                text = state.notice.orEmpty(),
                color = OmarchyMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
    }
}
