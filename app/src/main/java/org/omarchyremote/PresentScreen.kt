package org.omarchyremote

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Lock the computer and drive presentation mode: slide next / previous,
 * blacking the screen, or a laser dot that follows the pointer on the
 * computer. The computer's shell draws the overlay; this page only toggles it.
 */
@Composable
fun PresentScreen(
    state: RemoteUiState,
    onPresent: (String, Boolean?) -> Unit,
    onClose: () -> Unit,
) {
    val present = state.presentation
    Box(Modifier.fillMaxSize()) {
        LiquidBackdrop()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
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
                        text = "PRESENT",
                        color = OmarchyMuted,
                        fontSize = 10.sp,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = when {
                            present.active && present.black -> "Presenting · screen black"
                            present.active && present.laser -> "Presenting · laser on"
                            present.active -> "Presenting"
                            else -> "Not presenting"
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

            // --- Lock the computer ----------------------------------------------
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(24.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(
                        icon = "lock",
                        contentDescription = "Lock the computer",
                        onClick = { onPresent("lock", null) },
                        size = 52.dp,
                        iconSize = 22.dp,
                        emphasised = true,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Lock computer",
                            color = OmarchyForeground,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Locks this computer's session now",
                            color = OmarchyMuted,
                            fontSize = 11.sp,
                        )
                    }
                    GlassIconButton(
                        icon = "lock",
                        contentDescription = "Lock the computer",
                        onClick = { onPresent("lock", null) },
                        size = 40.dp,
                        iconSize = 17.dp,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // --- Presentation mode on / off -------------------------------------
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(24.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(
                        icon = "present",
                        contentDescription = if (present.active) "Stop presenting" else "Start presenting",
                        onClick = { onPresent(if (present.active) "off" else "on", null) },
                        size = 52.dp,
                        iconSize = 22.dp,
                        emphasised = present.active,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (present.active) "Presentation mode is on" else "Presentation mode",
                            color = OmarchyForeground,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Advance slides and blank the screen from here",
                            color = OmarchyMuted,
                            fontSize = 11.sp,
                        )
                    }
                    GlassIconButton(
                        icon = if (present.active) "close" else "play",
                        contentDescription = if (present.active) "Stop presenting" else "Start presenting",
                        onClick = { onPresent(if (present.active) "off" else "on", null) },
                        size = 40.dp,
                        iconSize = 16.dp,
                    )
                }

                Spacer(Modifier.height(12.dp))

                // Previous / next slide: works whether or not the overlay is on.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconButton(
                        icon = "chevron-left",
                        contentDescription = "Previous slide",
                        onClick = { onPresent("prev", null) },
                        size = 64.dp,
                        iconSize = 26.dp,
                        enabled = state.connected,
                    )
                    Spacer(Modifier.width(22.dp))
                    GlassIconButton(
                        icon = "chevron-right",
                        contentDescription = "Next slide",
                        onClick = { onPresent("next", null) },
                        size = 64.dp,
                        iconSize = 26.dp,
                        emphasised = true,
                        enabled = state.connected,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // --- Black screen / laser pointer -----------------------------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .glassPanel(RoundedCornerShape(24.dp))
                        .padding(vertical = 14.dp, horizontal = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    GlassIconButton(
                        icon = "screen",
                        contentDescription = if (present.black) "Show the screen" else "Black the screen",
                        onClick = { onPresent("black", !present.black) },
                        size = 56.dp,
                        iconSize = 23.dp,
                        emphasised = present.black,
                        enabled = present.active && state.connected,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (present.black) "Screen black" else "Black screen",
                        color = if (present.active) OmarchyForeground else OmarchyMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .glassPanel(RoundedCornerShape(24.dp))
                        .padding(vertical = 14.dp, horizontal = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    GlassIconButton(
                        icon = "laser",
                        contentDescription = if (present.laser) "Laser off" else "Laser on",
                        onClick = { onPresent("laser", !present.laser) },
                        size = 56.dp,
                        iconSize = 23.dp,
                        emphasised = present.laser,
                        enabled = present.active && state.connected,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (present.laser) "Laser on" else "Laser pointer",
                        color = if (present.active) OmarchyForeground else OmarchyMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = if (present.active) {
                    "Black screen and laser are drawn on the computer; the phone stays in control."
                } else {
                    "Start presentation mode to use the black screen and laser pointer."
                },
                color = OmarchyMuted,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}
