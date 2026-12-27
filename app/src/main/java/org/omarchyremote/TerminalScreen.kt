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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Command entry for the computer's terminal.
 *
 * The command being typed is drawn by us at the top; the keyboard is the phone
 * IME, attached to an invisible field (the reliable path on HyperOS). Enter
 * sends the line, which opens a real terminal window on the computer so sudo
 * can ask for its password there.
 */
@Composable
fun TerminalScreen(
    allowed: Boolean,
    onRun: (String, (String?) -> Unit) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var field by remember { mutableStateOf<RemoteKeyField?>(null) }
    var command by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf<List<String>>(emptyList()) }
    var notice by remember { mutableStateOf<String?>(null) }

    fun send() {
        if (!allowed) {
            notice = "Terminal is disabled for this phone"
            return
        }
        val line = command.trim()
        if (line.isEmpty()) return
        sent = sent + line
        command = ""
        notice = "Sending…"
        onRun(line) { error ->
            notice = error ?: "Sent to the computer"
        }
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        val edit = field ?: return@LaunchedEffect
        edit.requestFocus()
        edit.postDelayed({
            val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                as? android.view.inputmethod.InputMethodManager
            imm?.showSoftInput(edit, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }, 120)
    }

    Box(Modifier.fillMaxSize()) {
        LiquidBackdrop()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(
                    icon = "back",
                    contentDescription = "Back",
                    onClick = onBack,
                    size = 44.dp,
                    iconSize = 19.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        "Terminal",
                        color = OmarchyForeground,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Runs in a window on the computer",
                        color = OmarchyMuted,
                        fontSize = 11.sp,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            if (!allowed) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    AssetIcon("lock", OmarchyMuted, Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Terminal is disabled for this phone. On the computer run:\n" +
                            "omarchy-remote perms <phone> allow terminal",
                        color = OmarchyMuted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            // --- What you type ------------------------------------------------
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                sent.forEach { line ->
                    Text(
                        "❯ $line",
                        color = OmarchyMuted,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "❯",
                        color = OmarchyForeground,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (command.isEmpty()) "Type a command…" else command,
                        color = if (command.isEmpty()) OmarchyMuted else OmarchyForeground,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 17.sp,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    "Enter sends it to a terminal window on the computer. Sudo asks for its password there.",
                    color = OmarchyMuted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
            }

            // --- Run button -----------------------------------------------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    notice.orEmpty(),
                    color = OmarchyMuted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                GlassIconButton(
                    icon = "terminal",
                    contentDescription = "Run command",
                    onClick = { send() },
                    enabled = allowed && command.isNotBlank(),
                    size = 56.dp,
                    iconSize = 23.dp,
                    emphasised = allowed && command.isNotBlank(),
                )
            }

            Spacer(Modifier.height(6.dp))

            // --- Invisible field that owns the keyboard -------------------------
            AndroidView(
                factory = { ctx ->
                    RemoteKeyField(ctx).apply {
                        this.onText = { text ->
                            command += text
                            notice = null
                        }
                        this.onKey = { key ->
                            when (key) {
                                "BackSpace" -> command = command.dropLast(1)
                                "Return" -> send()
                            }
                        }
                        field = this
                    }
                },
                modifier = Modifier.height(1.dp).fillMaxWidth(),
            )
        }
    }
}
