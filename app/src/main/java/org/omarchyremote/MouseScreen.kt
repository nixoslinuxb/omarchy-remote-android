package org.omarchyremote

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.delay
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
    onType: (String) -> Unit,
    onKey: (String) -> Unit,
    onBack: () -> Unit,
) {
    var lastX by remember { mutableStateOf(0.5f) }
    var lastY by remember { mutableStateOf(0.5f) }
    var keyboardOpen by remember { mutableStateOf(false) }
    val ime = LocalSoftwareKeyboardController.current

    // Closing the strip must also drop the IME, otherwise it lingers over the pad.
    LaunchedEffect(keyboardOpen) {
        if (!keyboardOpen) {
            withFrameNanos { }
            ime?.hide()
        }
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
                    onClick = onBack,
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
                        detectDragGestures(
                            onDragStart = { offset ->
                                lastX = (offset.x / size.width).coerceIn(0f, 1f)
                                lastY = (offset.y / size.height).coerceIn(0f, 1f)
                                onMove(lastX, lastY)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                lastX = (change.position.x / size.width).coerceIn(0f, 1f)
                                lastY = (change.position.y / size.height).coerceIn(0f, 1f)
                                onMove(lastX, lastY)
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        // A tap on the pad is a left click, like a real trackpad.
                        detectTapGestures(onTap = { onClick("left") })
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Drag anywhere to move the pointer",
                    color = OmarchyMuted.copy(alpha = 0.55f),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }

            // --- Keyboard strip -------------------------------------------------
            if (keyboardOpen) {
                Spacer(Modifier.height(8.dp))
                TypeField(
                    onType = onType,
                    onKey = onKey,
                )
            }

            Spacer(Modifier.height(12.dp))

            // --- Three click buttons -------------------------------------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ClickButton(label = "L", onClick = { onClick("left") })
                Spacer(Modifier.width(14.dp))
                ClickButton(label = "M", onClick = { onClick("middle") })
                Spacer(Modifier.width(14.dp))
                ClickButton(label = "R", onClick = { onClick("right") })
            }

            Spacer(Modifier.height(10.dp))
            Text(
                "L left · M middle · R right",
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
private fun ClickButton(label: String, onClick: () -> Unit) {
    Box(contentAlignment = Alignment.Center) {
        GlassIconButton(
            icon = "mouse",
            contentDescription = when (label) {
                "L" -> "Left click"
                "M" -> "Middle click"
                else -> "Right click"
            },
            onClick = onClick,
            size = 74.dp,
            iconSize = 26.dp,
            emphasised = true,
        )
        Text(
            label,
            color = OmarchyBackground,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .background(OmarchyForeground, RoundedCornerShape(6.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp),
        )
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
 * Text field that mirrors what you type onto the computer.
 *
 * Each edit is turned into the smallest key sequence: appended text is typed,
 * deletions become BackSpace presses, and an edit in the middle (rare while
 * filling an empty box on the computer) replays the whole field.
 */
@Composable
private fun TypeField(
    onType: (String) -> Unit,
    onKey: (String) -> Unit,
) {
    var sent by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current

    // MIUI/HyperOS frequently ignores FocusRequester + keyboard.show(). Asking the
    // window's insets controller directly, and retrying for a moment, is what
    // actually raises the IME on those ROMs.
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
        withFrameNanos { }

        val window = view.context.findActivity()?.window
        val controller = window?.let {
            androidx.core.view.WindowCompat.getInsetsController(it, view)
        }

        repeat(8) { attempt ->
            if (attempt == 2 || attempt == 5) runCatching { focus.requestFocus() }
            if (controller != null) {
                controller.show(androidx.core.view.WindowInsetsCompat.Type.ime())
            } else {
                keyboard?.show()
            }
            delay(120)
            val visible = androidx.core.view.ViewCompat.getRootWindowInsets(view)
                ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
            if (visible) return@LaunchedEffect
        }
    }

    fun push(next: String) {
        if (next == sent) return

        // Fast path: typing at the end and deleting at the end.
        if (next.startsWith(sent)) {
            onType(next.substring(sent.length))
        } else if (sent.startsWith(next)) {
            repeat(sent.length - next.length) { onKey("BackSpace") }
        } else {
            var common = 0
            while (common < sent.length && common < next.length &&
                sent[common] == next[common]
            ) common++
            repeat(sent.length - common) { onKey("BackSpace") }
            if (next.length > common) onType(next.substring(common))
        }
        sent = next
    }

    Box(
        Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        if (text.isEmpty()) {
            Text("Type here — it appears on the computer", color = OmarchyMuted, fontSize = 13.sp)
        }
        BasicTextField(
            value = text,
            onValueChange = {
                text = it
                push(it)
            },
            textStyle = TextStyle(color = OmarchyForeground, fontSize = 15.sp),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(OmarchyForeground),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(
                onSend = {
                    onKey("Return")
                    sent = ""
                    text = ""
                }
            ),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus),
        )
    }
}
