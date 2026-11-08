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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun PairScreen(
    cameraGranted: Boolean,
    requestCamera: () -> Unit,
    onPaired: (Pairing) -> Unit,
) {
    var scanning by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    var manualText by remember { mutableStateOf("") }
    var manualError by remember { mutableStateOf<String?>(null) }

    if (scanning) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (cameraGranted) {
                QrScanner { payload ->
                    Pairing.fromQr(payload)?.let { pairing ->
                        scanning = false
                        onPaired(pairing)
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "Camera permission is required to scan the QR code.",
                        color = OmarchyForeground,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = requestCamera,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = OmarchySurfaceHigh,
                            contentColor = OmarchyForeground,
                        ),
                    ) { Text("Grant camera access") }
                }
            }

            // Framing guide and a way out of the scanner.
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(240.dp)
                    .background(Color.Transparent),
            ) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    val stroke = 3.dp.toPx()
                    val len = 28.dp.toPx()
                    val w = size.width
                    val h = size.height
                    val color = Color(0xFFCACCCC)
                    // Four corner brackets.
                    drawLine(color, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(len, 0f), stroke)
                    drawLine(color, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(0f, len), stroke)
                    drawLine(color, androidx.compose.ui.geometry.Offset(w, 0f), androidx.compose.ui.geometry.Offset(w - len, 0f), stroke)
                    drawLine(color, androidx.compose.ui.geometry.Offset(w, 0f), androidx.compose.ui.geometry.Offset(w, len), stroke)
                    drawLine(color, androidx.compose.ui.geometry.Offset(0f, h), androidx.compose.ui.geometry.Offset(len, h), stroke)
                    drawLine(color, androidx.compose.ui.geometry.Offset(0f, h), androidx.compose.ui.geometry.Offset(0f, h - len), stroke)
                    drawLine(color, androidx.compose.ui.geometry.Offset(w, h), androidx.compose.ui.geometry.Offset(w - len, h), stroke)
                    drawLine(color, androidx.compose.ui.geometry.Offset(w, h), androidx.compose.ui.geometry.Offset(w, h - len), stroke)
                }
            }

            Text(
                "Point the camera at the QR code on your computer",
                color = OmarchyForeground,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 120.dp, start = 32.dp, end = 32.dp),
            )

            TextButton(
                onClick = { scanning = false },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(24.dp),
            ) {
                Text("Cancel", color = OmarchyForeground)
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OmarchyBackground)
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "Omarchy Remote",
            color = OmarchyForeground,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Control the media playing on your computer, from this phone. Both devices must be on the same Wi-Fi network.",
            color = OmarchyMuted,
            fontSize = 15.sp,
            lineHeight = 22.sp,
        )
        Spacer(Modifier.height(28.dp))

        Button(
            onClick = {
                if (cameraGranted) scanning = true else requestCamera()
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = OmarchySurfaceHigh,
                contentColor = OmarchyForeground,
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text("Scan pairing QR code", fontSize = 16.sp)
        }

        Spacer(Modifier.height(12.dp))

        TextButton(onClick = { manual = !manual }) {
            Text(if (manual) "Hide manual entry" else "Enter the link manually", color = OmarchyMuted)
        }

        if (manual) {
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = manualText,
                onValueChange = {
                    manualText = it
                    manualError = null
                },
                label = { Text("Pairing link from the computer") },
                singleLine = false,
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            if (manualError != null) {
                Spacer(Modifier.height(6.dp))
                Text(manualError!!, color = OmarchyUrgent, fontSize = 13.sp)
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    val parsed = Pairing.fromQr(manualText)
                    if (parsed == null) {
                        manualError = "That does not look like a valid pairing link."
                    } else {
                        onPaired(parsed)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = OmarchySurfaceHigh,
                    contentColor = OmarchyForeground,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Pair") }
        }

        Spacer(Modifier.height(28.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(OmarchyMuted, RoundedCornerShape(4.dp))
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "The pairing resets when the computer restarts.",
                color = OmarchyMuted,
                fontSize = 13.sp,
            )
        }
    }
}
