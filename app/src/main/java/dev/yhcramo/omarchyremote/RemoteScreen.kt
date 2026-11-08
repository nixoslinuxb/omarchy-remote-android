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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    onUnpair: () -> Unit,
) {
    val player = state.player

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OmarchyBackground)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        // --- Connection strip -------------------------------------------------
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
            TextButton(onClick = onUnpair) {
                Text("Unpair", color = OmarchyMuted, fontSize = 13.sp)
            }
        }

        // --- Artwork ----------------------------------------------------------
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(OmarchySurface),
            contentAlignment = Alignment.Center,
        ) {
            val art = state.artwork
            if (art != null) {
                Image(
                    bitmap = art.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = OmarchyMuted.copy(alpha = 0.35f),
                    modifier = Modifier.size(72.dp),
                )
            }
        }

        // --- Track ------------------------------------------------------------
        Spacer(Modifier.height(18.dp))
        Text(
            text = when {
                player == null -> "Nothing playing"
                player.title.isBlank() -> "Unknown track"
                else -> player.title
            },
            color = OmarchyForeground,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = listOfNotNull(player?.artist?.takeIf { it.isNotBlank() }, player?.album?.takeIf { it.isNotBlank() })
                .joinToString(" · "),
            color = OmarchyMuted,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(18.dp))

        // --- Transport --------------------------------------------------------
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onPrevious, enabled = player?.canPrevious == true) {
                Icon(
                    Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous",
                    tint = if (player?.canPrevious == true) OmarchyForeground else OmarchyMuted.copy(alpha = 0.4f),
                    modifier = Modifier.size(34.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = onPlayPause,
                enabled = player != null && !state.busy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = OmarchySurfaceHigh,
                    contentColor = OmarchyForeground,
                    disabledContainerColor = OmarchySurface,
                    disabledContentColor = OmarchyMuted,
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.size(76.dp),
            ) {
                Icon(
                    imageVector = if (player?.isPlaying == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (player?.isPlaying == true) "Pause" else "Play",
                    modifier = Modifier.size(38.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            IconButton(onClick = onNext, enabled = player?.canNext == true) {
                Icon(
                    Icons.Rounded.SkipNext,
                    contentDescription = "Next",
                    tint = if (player?.canNext == true) OmarchyForeground else OmarchyMuted.copy(alpha = 0.4f),
                    modifier = Modifier.size(34.dp),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // --- Seek + volume ----------------------------------------------------
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onSeekBack, enabled = player != null) {
                Icon(
                    Icons.Rounded.Replay10,
                    contentDescription = "Back 10 seconds",
                    tint = if (player != null) OmarchyForeground else OmarchyMuted.copy(alpha = 0.4f),
                )
            }
            Spacer(Modifier.width(18.dp))
            IconButton(onClick = onSeekForward, enabled = player != null) {
                Icon(
                    Icons.Rounded.Forward10,
                    contentDescription = "Forward 10 seconds",
                    tint = if (player != null) OmarchyForeground else OmarchyMuted.copy(alpha = 0.4f),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onVolumeDown) {
                Icon(Icons.AutoMirrored.Rounded.VolumeDown, contentDescription = "Volume down", tint = OmarchyForeground)
            }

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
                    activeTrackColor = OmarchyForeground,
                    inactiveTrackColor = OmarchyBorder,
                ),
                modifier = Modifier.weight(1f),
            )

            Text(
                text = if (state.muted) "Muted" else "${state.volume}%",
                color = OmarchyMuted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(52.dp),
            )

            IconButton(onClick = onVolumeUp) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Volume up", tint = OmarchyForeground)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            IconButton(onClick = onMute) {
                Icon(
                    Icons.AutoMirrored.Rounded.VolumeOff,
                    contentDescription = "Mute",
                    tint = if (state.muted) OmarchyUrgent else OmarchyForeground,
                )
            }
        }
    }
}
