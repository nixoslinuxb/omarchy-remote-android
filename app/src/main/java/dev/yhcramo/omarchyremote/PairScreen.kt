package dev.yhcramo.omarchyremote

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun PairScreen(
    cameraGranted: Boolean,
    requestCamera: () -> Unit,
    onPaired: (Pairing) -> Unit,
    expired: Boolean = false,
) {
    var scanning by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    var manualText by remember { mutableStateOf("") }
    var manualError by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        LiquidBackdrop()

        if (scanning) {
            ScannerLayer(
                cameraGranted = cameraGranted,
                requestCamera = requestCamera,
                onCancel = { scanning = false },
                onPayload = { payload ->
                    Pairing.fromQr(payload)?.let { pairing ->
                        scanning = false
                        onPaired(pairing)
                    }
                },
            )
            return@Box
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(RoundedCornerShape(32.dp))
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(84.dp)
                        .glassPanel(RoundedCornerShape(28.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    AssetIcon(
                        name = "scan",
                        tint = OmarchyForeground,
                        contentDescription = null,
                        modifier = Modifier.size(38.dp),
                    )
                }

                Spacer(Modifier.height(20.dp))
                Text(
                    "Omarchy Remote",
                    color = OmarchyForeground,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Control the media playing on your computer. Both devices must be on the same Wi-Fi.",
                    color = OmarchyMuted,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    textAlign = TextAlign.Center,
                )

                if (expired) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Pairing expired — the computer restarted. Scan the new QR code.",
                        color = OmarchyUrgent,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                }

                Spacer(Modifier.height(26.dp))

                GlassIconButton(
                    icon = "scan",
                    contentDescription = "Scan pairing QR code",
                    onClick = { if (cameraGranted) scanning = true else requestCamera() },
                    size = 68.dp,
                    iconSize = 30.dp,
                    emphasised = true,
                )

                Spacer(Modifier.height(16.dp))

                GlassIconButton(
                    icon = if (manual) "close" else "keyboard",
                    contentDescription = if (manual) "Hide manual entry" else "Enter pairing link manually",
                    onClick = { manual = !manual },
                    size = 46.dp,
                    iconSize = 19.dp,
                )

                if (manual) {
                    Spacer(Modifier.height(18.dp))
                    OutlinedTextField(
                        value = manualText,
                        onValueChange = {
                            manualText = it
                            manualError = null
                        },
                        placeholder = { Text("https://…/#t=…&f=…", color = OmarchyMuted) },
                        singleLine = false,
                        minLines = 2,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = OmarchyForeground,
                            unfocusedTextColor = OmarchyForeground,
                            cursorColor = OmarchyForeground,
                            focusedBorderColor = Color.White.copy(alpha = 0.35f),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                            focusedContainerColor = Color.White.copy(alpha = 0.05f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.03f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (manualError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(manualError!!, color = OmarchyUrgent, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(14.dp))
                    GlassIconButton(
                        icon = "check",
                        contentDescription = "Pair",
                        onClick = {
                            val parsed = Pairing.fromQr(manualText)
                            if (parsed == null) {
                                manualError = "That does not look like a valid pairing link."
                            } else {
                                onPaired(parsed)
                            }
                        },
                        size = 56.dp,
                        iconSize = 24.dp,
                        emphasised = true,
                    )
                }
            }

            Spacer(Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(7.dp)
                        .background(OmarchyMuted, RoundedCornerShape(4.dp))
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    "Pairing resets when the computer restarts",
                    color = OmarchyMuted,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun ScannerLayer(
    cameraGranted: Boolean,
    requestCamera: () -> Unit,
    onCancel: () -> Unit,
    onPayload: (String) -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        if (cameraGranted) {
            QrScanner(onCode = onPayload)
        }

        Box(
            Modifier
                .align(Alignment.Center)
                .size(250.dp)
                .glassPanel(RoundedCornerShape(28.dp))
        )

        if (!cameraGranted) {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Camera access is needed to read the pairing code.",
                    color = OmarchyForeground,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(18.dp))
                GlassIconButton(
                    icon = "camera",
                    contentDescription = "Grant camera access",
                    onClick = requestCamera,
                    size = 62.dp,
                    iconSize = 26.dp,
                    emphasised = true,
                )
            }
        }

        Text(
            "Point the camera at the QR code on the computer",
            color = OmarchyForeground,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 120.dp, start = 32.dp, end = 32.dp),
        )

        Box(Modifier.align(Alignment.TopEnd).padding(20.dp)) {
            GlassIconButton(
                icon = "close",
                contentDescription = "Cancel scanning",
                onClick = onCancel,
                size = 46.dp,
                iconSize = 19.dp,
            )
        }
    }
}
