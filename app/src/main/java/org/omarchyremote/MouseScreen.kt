package org.omarchyremote

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Trackpad page: the empty area maps the finger position onto the computer's
 * screen one-to-one, and the three buttons below send real mouse clicks.
 */
@Composable
fun MouseScreen(
    onMove: (Float, Float) -> Unit,
    onClick: (String) -> Unit,
    onScroll: (Int) -> Unit,
    onType: (String) -> Unit,
    onKey: (String) -> Unit,
    onOpenShortcuts: () -> Unit,
    onOpenTerminal: () -> Unit,
    onBack: () -> Unit,
) {
    var lastX by remember { mutableStateOf(0.5f) }
    var lastY by remember { mutableStateOf(0.5f) }
    var keyboardOpen by remember { mutableStateOf(false) }
    val view = LocalView.current

    // Closing the keyboard must also drop the IME, otherwise it lingers over the
    // pad. Leaving the page (arrow or system back) has to do the same — the
    // composition goes away, so the IME is hidden on dispose too.
    LaunchedEffect(keyboardOpen) {
        if (keyboardOpen) return@LaunchedEffect
        withFrameNanos { }
        hideIme(view)
    }

    DisposableEffect(Unit) {
        onDispose { hideIme(view) }
    }

    Box(Modifier.fillMaxSize()) {
        LiquidBackdrop()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            // --- Top bar: back on the left, hint on the right ------------------
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(
                    icon = "back",
                    contentDescription = "Back",
                    onClick = {
                        keyboardOpen = false
                        hideIme(view)
                        onBack()
                    },
                    size = 44.dp,
                    iconSize = 19.dp,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Mouse",
                    color = OmarchyForeground,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                GlassIconButton(
                    icon = "terminal",
                    contentDescription = "Terminal",
                    onClick = {
                        keyboardOpen = false
                        hideIme(view)
                        onOpenTerminal()
                    },
                    size = 44.dp,
                    iconSize = 19.dp,
                )
                Spacer(Modifier.width(8.dp))
                GlassIconButton(
                    icon = "command",
                    contentDescription = "Shortcuts",
                    onClick = {
                        keyboardOpen = false
                        hideIme(view)
                        onOpenShortcuts()
                    },
                    size = 44.dp,
                    iconSize = 19.dp,
                )
                Spacer(Modifier.width(8.dp))
                GlassIconButton(
                    icon = if (keyboardOpen) "close" else "keyboard",
                    contentDescription = if (keyboardOpen) "Hide keyboard" else "Show keyboard",
                    onClick = { keyboardOpen = !keyboardOpen },
                    size = 44.dp,
                    iconSize = 19.dp,
                    emphasised = keyboardOpen,
                )
            }

            Spacer(Modifier.height(10.dp))

            // --- Trackpad ------------------------------------------------------
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .glassPanel(RoundedCornerShape(28.dp))
                    .pointerInput(Unit) {
                        // One finger moves the pointer. Holding one finger down
                        // and dragging a second one up or down scrolls, the way a
                        // trackpad with a held click does.
                        val notch = 42.dp.toPx()
                        val tapSlop = 18.dp.toPx()
                        awaitEachGesture {
                            val first = awaitFirstDown(requireUnconsumed = false)
                            var anchor = first.id
                            var lastPxX = first.position.x
                            var lastPxY = first.position.y
                            var scrolling = false
                            var scrollLastY = 0f
                            var accum = 0f
                            var travel = 0f

                            lastX = (lastPxX / size.width).coerceIn(0f, 1f)
                            lastY = (lastPxY / size.height).coerceIn(0f, 1f)
                            onMove(lastX, lastY)

                            var event = awaitPointerEvent()
                            while (event.changes.any { it.pressed }) {
                                val pressed = event.changes.filter { it.pressed }
                                pressed.forEach { it.consume() }

                                if (pressed.size >= 2) {
                                    // Second finger arrived: switch to scrolling for
                                    // the rest of this gesture.
                                    if (!scrolling) {
                                        scrolling = true
                                        accum = 0f
                                        scrollLastY = pressed.firstOrNull { it.id != anchor }
                                            ?.position?.y ?: scrollLastY
                                    }
                                    val follower = pressed.firstOrNull { it.id != anchor }
                                    if (follower != null) {
                                        accum += follower.position.y - scrollLastY
                                        scrollLastY = follower.position.y
                                        val ticks = (accum / notch).toInt()
                                        if (ticks != 0) {
                                            accum -= ticks * notch
                                            onScroll(ticks)
                                        }
                                    }
                                    // The anchor may have lifted; follow the survivor.
                                    if (pressed.none { it.id == anchor }) {
                                        anchor = pressed.first().id
                                        pressed.firstOrNull { it.id != anchor }
                                            ?.let { scrollLastY = it.position.y }
                                    }
                                } else if (pressed.size == 1 && !scrolling) {
                                    val change = pressed.first()
                                    travel += kotlin.math.abs(change.position.x - lastPxX) +
                                        kotlin.math.abs(change.position.y - lastPxY)
                                    lastPxX = change.position.x
                                    lastPxY = change.position.y
                                    lastX = (lastPxX / size.width).coerceIn(0f, 1f)
                                    lastY = (lastPxY / size.height).coerceIn(0f, 1f)
                                    onMove(lastX, lastY)
                                }
                                event = awaitPointerEvent()
                            }
                            // A tap on the pad is a left click, like a real trackpad.
                            if (!scrolling && travel < tapSlop) onClick("left")
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Drag to move · hold one finger, drag another to scroll",
                    color = OmarchyMuted.copy(alpha = 0.55f),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }

            // --- Keyboard: no on-screen field, only the IME ----------------------
            if (keyboardOpen) {
                KeyboardField(onType = onType, onKey = onKey)
            }

            Spacer(Modifier.height(12.dp))

            // --- Three click buttons -------------------------------------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ClickButton(kind = "left", onClick = { onClick("left") })
                Spacer(Modifier.width(16.dp))
                ClickButton(kind = "middle", onClick = { onClick("middle") })
                Spacer(Modifier.width(16.dp))
                ClickButton(kind = "right", onClick = { onClick("right") })
            }

            Spacer(Modifier.height(10.dp))
            Text(
                "Left · Middle · Right",
                color = OmarchyMuted,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ClickButton(kind: String, onClick: () -> Unit) {
    // The icon itself shows which button it fires: that half of the mouse is
    // filled in, so no letter badge is needed.
    GlassIconButton(
        icon = "mouse-$kind",
        contentDescription = when (kind) {
            "left" -> "Left click"
            "middle" -> "Middle click"
            else -> "Right click"
        },
        onClick = onClick,
        size = 76.dp,
        iconSize = 34.dp,
        emphasised = true,
    )
}

/** Drops the software keyboard for this window. */
private fun hideIme(view: android.view.View) {
    val window = view.context.findActivity()?.window ?: return
    runCatching {
        androidx.core.view.WindowCompat.getInsetsController(window, view)
            .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
    }
    runCatching {
        val imm = view.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
            as? android.view.inputmethod.InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }
}

/** Compose wraps the Activity in ContextThemeWrapper layers; unwrap to reach it. */
private fun android.content.Context.findActivity(): android.app.Activity? {
    var context = this
    while (context is android.content.ContextWrapper) {
        if (context is android.app.Activity) return context
        context = context.baseContext
    }
    return context as? android.app.Activity
}

/**
 * The keyboard strip: an invisible one-pixel field that only exists to give the
 * IME somewhere to attach. Nothing is drawn on the phone — the characters go
 * straight to the computer.
 */
@Composable
private fun KeyboardField(
    onType: (String) -> Unit,
    onKey: (String) -> Unit,
) {
    val context = LocalContext.current
    var field by remember { mutableStateOf<RemoteKeyField?>(null) }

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

    androidx.compose.ui.viewinterop.AndroidView(
        factory = { ctx ->
            RemoteKeyField(ctx).apply {
                this.onText = onType
                this.onKey = onKey
                field = this
            }
        },
        modifier = Modifier
            .size(1.dp)
            .alpha(0f),
    )
}
