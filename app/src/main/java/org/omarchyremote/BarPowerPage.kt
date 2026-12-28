package org.omarchyremote

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.util.Locale

/**
 * The bar widgets of the computer as native phone pages. The list mirrors the
 * computer's bar (in bar order, one glass row per widget with a live summary);
 * tapping a row opens that widget's own animated page. Everything is drawn on
 * the phone from JSON the computer sends: only the widget that is open polls
 * its data, and the page closes back into the list.
 */

// --- power --------------------------------------------------------------------

@Composable
internal fun PowerDetail(data: JSONObject, accent: Color, onAction: (JSONObject) -> Unit) {
    val battery = data.optJSONObject("battery")
    val profile = data.optString("profile", "")
    val profiles = data.optJSONArray("profiles")
    if (battery != null) {
        val percent = battery.optInt("percent", 0)
        val status = battery.optString("status", "")
        val charging = status.equals("Charging", ignoreCase = true) || status.equals("Full", ignoreCase = true)
        val pulse = rememberInfiniteTransition(label = "charge")
        val glow by pulse.animateFloat(
            initialValue = 0.6f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
            label = "glow",
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            ProgressRing(
                fraction = percent / 100f,
                accent = if (charging) Color(0xFFA8E06F) else accent,
                center = "$percent%",
                caption = status.uppercase(Locale.ROOT),
                ringSize = 150.dp,
                modifier = Modifier.fillMaxWidth(0.7f),
            )
            if (charging) {
                Text(
                    "Charging",
                    color = Color(0xFFA8E06F).copy(alpha = glow),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
    if (profiles != null && profiles.length() > 0) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BarIconTile("bolt", accent, 42.dp, 20.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Power profile", color = OmarchyMuted, fontSize = 11.sp)
                    Text(
                        (data.optString("profile", "").ifBlank { "—" }).replaceFirstChar { it.uppercase() } +
                            if (data.optBoolean("onAc", true)) " · on AC" else " · on battery",
                        color = OmarchyForeground,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 0 until profiles.length()) {
                    val entry = profiles.optJSONObject(i) ?: continue
                    val name = entry.optString("name", "")
                    val active = entry.optBoolean("active", false)
                    OptionChip(
                        label = name.split("-").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } },
                        selected = active,
                        accent = accent,
                        onClick = { if (!active) onAction(JSONObject().put("action", "set_profile").put("name", name)) },
                    )
                }
            }
        }
    } else if (profile.isNotBlank()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            BarIconTile("bolt", accent, 42.dp, 20.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Power profile", color = OmarchyMuted, fontSize = 11.sp)
                Text(profile.replaceFirstChar { it.uppercase() }, color = OmarchyForeground, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    if (battery == null && profile.isBlank()) {
        BarNoticeCard(icon = "battery", title = "No battery", body = "This computer runs on AC power.")
    }
}

// --- monitors -------------------------------------------------------------------


@Composable
internal fun OptionChip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    val scale by animateFloatAsState(if (selected) 1.04f else 1f, tween(220), label = "chip")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) accent.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.06f)
            )
            .border(
                1.dp,
                if (selected) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.14f),
                RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            color = if (selected) Color.White else OmarchyForeground,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
