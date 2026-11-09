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
import androidx.compose.ui.platform.LocalContext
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
 * Native EditText inside the pad.
 *
 * HyperOS/MIUI ignores Compose's FocusRequester + SoftwareKeyboardController in
 * several situations. A platform EditText with an explicit InputMethodManager
 * showSoftInput() is the reliably working path on those ROMs.
 */
@Composable
private fun TypeField(
    onType: (String) -> Unit,
    onKey: (String) -> Unit,
) {
    val context = LocalContext.current
    var sent by remember { mutableStateOf("") }
    var field by remember { mutableStateOf<android.widget.EditText?>(null) }

    fun push(next: String) {
        if (next == sent) return
        if (next.startsWith(sent)) {
            onType(next.substring(sent.length))
        } else if (sent.startsWith(next)) {
            repeat(sent.length - next.length) { onKey("BackSpace") }
        } else {
            var common = 0
            while (common < sent.length && common < next.length && sent[common] == next[common]) common++
            repeat(sent.length - common) { onKey("BackSpace") }
            if (next.length > common) onType(next.substring(common))
        }
        sent = next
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

    Box(
        Modifier
            .fillMaxWidth()
            .glassPanel(RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { ctx ->
                android.widget.EditText(ctx).apply {
                    background = null
                    setTextColor(0xFFCACCCC.toInt())
                    setHintTextColor(0xFF707880.toInt())
                    hint = "Type here — it appears on the computer"
                    textSize = 15f
                    isSingleLine = true
                    imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
                    inputType = android.text.InputType.TYPE_CLASS_TEXT
                    setPadding(0, 0, 0, 0)
                    setOnEditorActionListener { view, _, _ ->
                        onKey("Return")
                        sent = ""
                        view.setText("")
                        true
                    }
                    addTextChangedListener(object : android.text.TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                        override fun afterTextChanged(s: android.text.Editable?) {
                            push(s?.toString().orEmpty())
                        }
                    })
                    field = this
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
