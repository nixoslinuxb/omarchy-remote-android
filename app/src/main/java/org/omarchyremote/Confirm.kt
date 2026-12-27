package org.omarchyremote

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * A confirmation dialog for actions that change or remove something on the
 * computer (and cannot be undone with a tap): unpairing, starting a system
 * update, forgetting a Bluetooth device.
 */
@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OmarchySurface,
        titleContentColor = OmarchyForeground,
        textContentColor = OmarchyMuted,
        title = { Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
        text = { Text(body, fontSize = 13.sp, lineHeight = 19.sp) },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = OmarchyMuted)
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    confirmLabel,
                    color = if (destructive) OmarchyUrgent else OmarchyForeground,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
    )
}
