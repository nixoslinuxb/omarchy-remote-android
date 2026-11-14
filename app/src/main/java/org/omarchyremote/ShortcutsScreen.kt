package org.omarchyremote

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Every keybinding Omarchy defines, tappable. Tap a row and the chord runs on
 * the computer.
 *
 * The globe icon in the top right switches to common in-app (browser) chords:
 * those are not Hyprland bindings, so they are sent as real key presses to the
 * focused window instead of being dispatched by the compositor.
 */
@Composable
fun ShortcutsScreen(
    load: (onLoaded: (List<Shortcut>) -> Unit) -> Unit,
    onRun: (Int) -> Unit,
    onChord: (List<String>, String) -> Unit,
    onBack: () -> Unit,
) {
    var items by remember { mutableStateOf<List<Shortcut>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var lastSent by remember { mutableStateOf<String?>(null) }
    var browserMode by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        load { loaded ->
            items = loaded
            loading = false
        }
    }

    val filtered = remember(items, query) {
        if (query.isBlank()) items
        else items.filter {
            it.description.contains(query, ignoreCase = true) ||
                it.keys.contains(query, ignoreCase = true)
        }
    }

    val appKeys = remember(query) {
        if (query.isBlank()) BrowserKeys.items
        else BrowserKeys.items.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.keys.contains(query, ignoreCase = true)
        }
    }

    // Pulling in from the left edge is the phone's back gesture.
    val edgeWidth = 24.dp
    val trigger = with(LocalDensity.current) { 72.dp.toPx() }
    var dragAccum by remember { mutableStateOf(0f) }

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
                Column(Modifier.weight(1f)) {
                    Text(
                        if (browserMode) "Browser" else "Shortcuts",
                        color = OmarchyForeground,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (browserMode) "${appKeys.size} in-app chords"
                        else "${filtered.size} of ${items.size}",
                        color = OmarchyMuted,
                        fontSize = 11.sp,
                    )
                }
                GlassIconButton(
                    icon = "globe",
                    contentDescription = if (browserMode)
                        "Show Omarchy shortcuts" else "Show browser shortcuts",
                    onClick = {
                        browserMode = !browserMode
                        query = ""
                        lastSent = null
                    },
                    size = 44.dp,
                    iconSize = 19.dp,
                    emphasised = browserMode,
                )
            }

            Spacer(Modifier.height(10.dp))

            // --- Search ---------------------------------------------------------
            Box(
                Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                if (query.isEmpty()) {
                    Text(
                        if (browserMode) "Search browser chords" else "Search shortcuts",
                        color = OmarchyMuted,
                        fontSize = 14.sp,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    textStyle = TextStyle(color = OmarchyForeground, fontSize = 14.sp),
                    cursorBrush = SolidColor(OmarchyForeground),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(10.dp))

            if (!browserMode && loading) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), Alignment.Center) {
                    Text("Loading…", color = OmarchyMuted, fontSize = 13.sp)
                }
                return@Column
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                if (browserMode) {
                    items(appKeys, key = { it.id }) { entry ->
                        ShortcutRow(
                            description = entry.label,
                            keys = entry.keys,
                            sent = lastSent == entry.keys,
                            onClick = {
                                lastSent = entry.keys
                                onChord(entry.mods, entry.key)
                            },
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { shortcut ->
                        ShortcutRow(
                            description = shortcut.description,
                            keys = shortcut.keys,
                            sent = lastSent == shortcut.keys,
                            onClick = {
                                lastSent = shortcut.keys
                                onRun(shortcut.id)
                            },
                        )
                    }
                }
            }

            Text(
                text = lastSent?.let { "Sent: $it" }.orEmpty(),
                color = OmarchyMuted,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }

        // Edge-swipe back: a short horizontal pull from the left border returns
        // to the previous screen, like the system gesture.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(edgeWidth)
                .fillMaxHeight()
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccum = 0f },
                        onDragEnd = { dragAccum = 0f },
                        onDragCancel = { dragAccum = 0f },
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            dragAccum += amount
                            if (dragAccum > trigger) {
                                dragAccum = 0f
                                onBack()
                            }
                        },
                    )
                }
        )
    }
}

@Composable
private fun ShortcutRow(
    description: String,
    keys: String,
    sent: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                description,
                color = OmarchyForeground,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                keys,
                color = OmarchyMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier
                .width(6.dp)
                .height(6.dp)
                .background(
                    if (sent) OmarchyForeground else OmarchyBorder,
                    RoundedCornerShape(3.dp),
                )
        )
    }
}

/**
 * Chords that belong to the focused application rather than the compositor.
 * They are sent with wtype, so they work in a browser, an editor, or any other
 * app that uses the same conventions.
 */
private object BrowserKeys {
    data class Entry(
        val id: Int,
        val label: String,
        val keys: String,
        val mods: List<String>,
        val key: String,
    )

    val items = listOf(
        Entry(1, "Close tab", "Ctrl + W", listOf("ctrl"), "w"),
        Entry(2, "New tab", "Ctrl + T", listOf("ctrl"), "t"),
        Entry(3, "Reopen closed tab", "Ctrl + Shift + T", listOf("ctrl", "shift"), "t"),
        Entry(4, "Next tab", "Ctrl + Tab", listOf("ctrl"), "Tab"),
        Entry(5, "Previous tab", "Ctrl + Shift + Tab", listOf("ctrl", "shift"), "Tab"),
        Entry(6, "Focus address bar", "Ctrl + L", listOf("ctrl"), "l"),
        Entry(7, "Reload", "Ctrl + R", listOf("ctrl"), "r"),
        Entry(8, "Hard reload", "Ctrl + Shift + R", listOf("ctrl", "shift"), "r"),
        Entry(9, "Find in page", "Ctrl + F", listOf("ctrl"), "f"),
        Entry(10, "Back", "Alt + Left", listOf("alt"), "Left"),
        Entry(11, "Forward", "Alt + Right", listOf("alt"), "Right"),
        Entry(12, "Zoom in", "Ctrl + Plus", listOf("ctrl"), "plus"),
        Entry(13, "Zoom out", "Ctrl + Minus", listOf("ctrl"), "minus"),
        Entry(14, "Reset zoom", "Ctrl + 0", listOf("ctrl"), "0"),
        Entry(15, "History", "Ctrl + H", listOf("ctrl"), "h"),
        Entry(16, "Downloads", "Ctrl + J", listOf("ctrl"), "j"),
        Entry(17, "Full screen", "F11", emptyList(), "F11"),
        Entry(18, "Escape", "Esc", emptyList(), "Escape"),
    )
}
