package org.omarchyremote

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/**
 * Keeps the phone's screen on while [enabled] is true, so an open remote,
 * game second screen, bar page or live player is not locked by the system
 * screen timeout after a few seconds without a touch. The flag belongs to the
 * activity's window and is cleared again when the composable leaves (the app
 * was closed or backgrounded), so the normal timeout applies everywhere else.
 */
@Composable
fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(enabled, view) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}
