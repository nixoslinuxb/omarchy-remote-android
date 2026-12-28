package org.omarchyremote

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

// --- indicators, tray and Shure MV7+ ------------------------------------------

@Composable
internal fun IndicatorsDetail(data: JSONObject, accent: Color) {
    val indicators = data.optJSONArray("indicators")
    if (indicators == null || indicators.length() == 0) {
        BarNoticeCard(icon = "bolt", title = "No indicators", body = "Nothing to show.")
        return
    }
    for (i in 0 until indicators.length()) {
        val item = indicators.optJSONObject(i) ?: continue
        val label = item.optString("label", "")
        val active = item.optBoolean("active", false)
        val detail = item.optString("detail", "")
        val tint = if (active) accent else OmarchyMuted
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(20.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            BarIconTile("bolt", tint, 40.dp, 18.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(label, color = OmarchyForeground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                if (detail.isNotBlank()) {
                    Text(detail, color = OmarchyMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                if (active) "Active" else "Off",
                color = tint,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

// --- tray ---------------------------------------------------------------------


@Composable
internal fun TrayDetail(data: JSONObject, accent: Color) {
    val items = data.optJSONArray("items")
    if (items == null || items.length() == 0) {
        BarNoticeCard(icon = "upload", title = "No tray items", body = "No background apps are showing a tray icon on the computer right now.")
        return
    }
    for (i in 0 until items.length()) {
        val item = items.optJSONObject(i) ?: continue
        val name = item.optString("name", item.optString("id", ""))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(RoundedCornerShape(20.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            BarIconTile("upload", accent, 38.dp, 17.dp)
            Spacer(Modifier.width(12.dp))
            Text(name, color = OmarchyForeground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// --- Shure MV7+ ---------------------------------------------------------------


@Composable
internal fun Mv7Detail(data: JSONObject, accent: Color) {
    val connected = data.optBoolean("connected", false)
    if (!connected) {
        BarNoticeCard(icon = "mic", title = "No Shure MV7+", body = "Connect the MV7+ microphone to the computer to see its settings here.")
        return
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(24.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BarIconTile("mic", accent, 44.dp, 20.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Shure MV7+", color = OmarchyForeground, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("Connected", color = accent, fontSize = 11.sp)
            }
        }
        for (key in data.keys()) {
            val value = data.opt(key)
            if (value is JSONObject || value is org.json.JSONArray || key == "connected") continue
            InfoRow(key.replaceFirstChar { it.uppercase() }, value?.toString() ?: "—")
        }
    }
}
