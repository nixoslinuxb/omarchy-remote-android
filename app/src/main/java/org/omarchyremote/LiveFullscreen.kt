package org.omarchyremote

import android.content.pm.ActivityInfo
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.ComponentActivity
import kotlinx.coroutines.delay

/**
 * The live player video in full screen: the stream fills the display in
 * landscape, and tapping the picture toggles a liquid-glass media control
 * overlay (exit, title, seek bar, transport and volume). The controls fade out
 * on their own while the video keeps playing and come back on a tap.
 */
@Composable
fun LiveFullscreenScreen(
    state: RemoteUiState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolumeUp: () -> Unit,
    onVolumeDown: () -> Unit,
    onMute: () -> Unit,
    onLiveSurface: (android.view.Surface) -> Unit,
    onLiveSurfaceLost: (android.view.Surface) -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val player = state.player
    val isPlaying = player?.isPlaying == true
    var controlsVisible by remember { mutableStateOf(true) }

    // Landscape while watching, and back to the app's portrait layout on exit.
    DisposableEffect(Unit) {
        val previousOrientation = activity?.requestedOrientation
        runCatching {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        runCatching {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            runCatching {
                activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            runCatching {
                activity?.requestedOrientation =
                    if (previousOrientation == null ||
                        previousOrientation == ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    ) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    else previousOrientation
            }
        }
    }

    // A paused video keeps the controls up so resuming is obvious; a playing
    // one fades them away after a few seconds of no interaction.
    LaunchedEffect(controlsVisible, isPlaying, player?.title) {
        if (!controlsVisible || !isPlaying) return@LaunchedEffect
        delay(4_000)
        controlsVisible = false
    }

    BackHandler(onBack = onExit)

    val ratio = if (state.liveWidth > 0 && state.liveHeight > 0)
        state.liveWidth.toFloat() / state.liveHeight.toFloat() else 16f / 9f

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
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
                modifier = (if (ratio >= 1f) Modifier.fillMaxWidth() else Modifier.fillMaxHeight())
                    .aspectRatio(ratio),
            )
        }

        if (state.livePaused) {
            Text(
                "Live view paused",
                color = OmarchyForeground,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .align(Alignment.Center)
                    .liquidGlass(RoundedCornerShape(999.dp))
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            )
        }

        // Any tap on the picture brings the controls back (or hides them).
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { controlsVisible = !controlsVisible })
                }
        )

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
                // Soft scrims so the glass controls read over bright frames.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)
                            )
                        )
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.70f))
                            )
                        )
                )

                // Top-left: leave full screen.
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconButton(
                        icon = "fullscreen-exit",
                        contentDescription = "Exit full screen",
                        onClick = onExit,
                        size = 44.dp,
                        iconSize = 19.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = player?.title.orEmpty(),
                        color = OmarchyForeground,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Bottom: liquid-glass media controls.
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .fillMaxWidth()
                        .liquidGlass(RoundedCornerShape(30.dp))
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = player?.title?.ifBlank { "Nothing playing" } ?: "Nothing playing",
                        color = OmarchyForeground,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val subtitle = listOfNotNull(
                        player?.artist?.takeIf { it.isNotBlank() },
                        player?.album?.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            color = OmarchyMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (player != null && player.canSeek) {
                        Spacer(Modifier.height(6.dp))
                        SeekBar(
                            positionMs = player.positionMs,
                            lengthMs = player.lengthMs,
                            enabled = true,
                            onSeek = onSeek,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        GlassIconButton(
                            icon = "volume-down",
                            contentDescription = "Volume down (hold to mute)",
                            onClick = onVolumeDown,
                            onLongClick = onMute,
                            size = 44.dp,
                            iconSize = 18.dp,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            GlassIconButton(
                                icon = "previous",
                                contentDescription = "Previous track",
                                onClick = onPrevious,
                                enabled = player?.canPrevious == true,
                                size = 48.dp,
                                iconSize = 20.dp,
                            )
                            Spacer(Modifier.width(16.dp))
                            GlassIconButton(
                                icon = if (isPlaying) "pause" else "play",
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                onClick = onPlayPause,
                                enabled = player != null && !state.busy,
                                size = 64.dp,
                                iconSize = 28.dp,
                                emphasised = true,
                            )
                            Spacer(Modifier.width(16.dp))
                            GlassIconButton(
                                icon = "next",
                                contentDescription = "Next track",
                                onClick = onNext,
                                enabled = player?.canNext == true,
                                size = 48.dp,
                                iconSize = 20.dp,
                            )
                        }
                        GlassIconButton(
                            icon = "volume-up",
                            contentDescription = "Volume up (hold to mute)",
                            onClick = onVolumeUp,
                            onLongClick = onMute,
                            size = 44.dp,
                            iconSize = 18.dp,
                        )
                    }
                }
            }
        }
    }
}
