package org.omarchyremote

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest

@Composable
fun PairScreen(
    cameraGranted: Boolean,
    requestCamera: () -> Unit,
    onPaired: (PairingRequest) -> Unit,
    expired: Boolean = false,
    stopped: Boolean = false,
    error: String? = null,
) {
    var scanning by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        LiquidBackdrop()

        if (scanning) {
            ScannerLayer(
                cameraGranted = cameraGranted,
                requestCamera = requestCamera,
                onCancel = { scanning = false },
                onPayload = { payload ->
                    Pairing.fromQr(payload)?.let { request ->
                        scanning = false
                        onPaired(request)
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
                    Modifier.size(84.dp).glassPanel(RoundedCornerShape(28.dp)),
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

                if (error != null) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        error,
                        color = OmarchyUrgent,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                } else if (stopped) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "The computer stopped the session. Start it again from the bar; no new scan is needed.",
                        color = OmarchyUrgent,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                } else if (expired) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "The computer no longer recognises this phone. Scan its QR code again.",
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
            }

            Spacer(Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(7.dp).background(OmarchyMuted, RoundedCornerShape(4.dp))
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    "Pair once — the computer remembers this phone",
                    color = OmarchyMuted,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

/** Shown once a QR has been read, while the first state request is in flight. */
@Composable
fun ConnectingScreen() {
    Box(Modifier.fillMaxSize()) {
        LiquidBackdrop()

        val pulse = rememberInfiniteTransition(label = "pulse")
        val scale by pulse.animateFloat(
            initialValue = 0.92f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse),
            label = "scale",
        )

        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 40.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data("file:///android_asset/omarchy-mark.svg")
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(120.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
            )
            Spacer(Modifier.height(26.dp))
            Text(
                "Connecting…",
                color = OmarchyForeground,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Verifying the computer's certificate",
                color = OmarchyMuted,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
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
            .background(androidx.compose.ui.graphics.Color.Black)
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
