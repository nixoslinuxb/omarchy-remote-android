package org.omarchyremote

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

/**
 * The bar widgets of the computer as native phone pages. The list mirrors the
 * computer's bar (in bar order, one glass row per widget with a live summary);
 * tapping a row opens that widget's own animated page. Everything is drawn on
 * the phone from JSON the computer sends: only the widget that is open polls
 * its data, and the page closes back into the list.
 */

// --- system update ------------------------------------------------------------

@Composable
internal fun UpdateDetail(data: JSONObject, accent: Color, onAction: (JSONObject) -> Unit) {
    val available = data.optBoolean("available", false)
    var notice by remember { mutableStateOf("") }
    var confirmUpdate by remember { mutableStateOf(false) }
    if (confirmUpdate) {
        ConfirmDialog(
            title = "Update the computer now?",
            body = "This runs omarchy-update in a terminal window on the computer. The computer asks for its password there.",
            confirmLabel = "Update",
            onConfirm = {
                confirmUpdate = false
                onAction(JSONObject().put("action", "update"))
                notice = "Opened a terminal on the computer and started omarchy-update"
            },
            onDismiss = { confirmUpdate = false },
        )
    }
    val transition = rememberInfiniteTransition(label = "update")
    val pulse by transition.animateFloat(
        initialValue = 0.75f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "update-pulse",
    )
    val color = if (available) Color(0xFFE8C47A) else Color(0xFF8FE0A0)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(28.dp))
            .padding(vertical = 26.dp, horizontal = 18.dp),
    ) {
        BarIconTile(
            icon = if (available) "download" else "check",
            tint = if (available) color.copy(alpha = pulse) else color,
            size = 74.dp,
            iconSize = 34.dp,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            if (available) "Update available" else "Up to date",
            color = OmarchyForeground,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            if (available) "Runs the Omarchy update in a terminal on the computer."
            else "The computer has no pending system updates.",
            color = OmarchyMuted,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(16.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GlassIconButton(
                    icon = "play",
                    contentDescription = "Update the computer now",
                    onClick = { confirmUpdate = true },
                    size = 52.dp,
                    iconSize = 22.dp,
                    emphasised = true,
                    tint = color,
                )
                Text("Update now", color = OmarchyMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GlassIconButton(
                    icon = "refresh",
                    contentDescription = "Check for updates again",
                    onClick = {
                        notice = ""
                        onAction(JSONObject().put("action", "check"))
                    },
                    size = 52.dp,
                    iconSize = 20.dp,
                )
                Text("Check again", color = OmarchyMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        if (notice.isNotBlank()) {
            Text(
                notice,
                color = accent,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

// --- fallback for widgets without a dedicated page ---------------------------------
