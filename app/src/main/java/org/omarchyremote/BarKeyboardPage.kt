package org.omarchyremote

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

// --- keyboard layout ----------------------------------------------------------

@Composable
internal fun KeyboardDetail(data: JSONObject, accent: Color) {
    val layout = data.optString("layout", "").ifBlank { "—" }
    val keyboards = data.optJSONArray("keyboards")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(28.dp))
            .padding(vertical = 20.dp),
    ) {
        Text("ACTIVE LAYOUT", color = OmarchyMuted, fontSize = 10.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        BarIconTile("keyboard", accent, 74.dp, 34.dp)
        Spacer(Modifier.height(8.dp))
        Text(layout.uppercase(Locale.ROOT), color = OmarchyForeground, fontSize = 34.sp, fontWeight = FontWeight.Bold)
    }
    if (keyboards != null && keyboards.length() > 0) {
        SectionTitle("Keyboards")
        for (i in 0 until keyboards.length()) {
            val keyboard = keyboards.optJSONObject(i) ?: continue
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(
                    keyboard.optString("name", ""),
                    color = OmarchyForeground,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    keyboard.optString("layout", "").uppercase(Locale.ROOT),
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

// --- system update ---------------------------------------------------------------
