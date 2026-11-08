package dev.yhcramo.omarchyremote

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * The liquid backdrop: three soft colour fields behind everything. They carry
 * no content, so blurring them costs nothing but a cheap offscreen pass and
 * gives the glass panels above something to refract.
 */
@Composable
fun LiquidBackdrop(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(OmarchyBackground)) {
        Canvas(Modifier.fillMaxSize().blur(130.dp)) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF27405C), Color.Transparent),
                    center = Offset(size.width * 0.12f, size.height * 0.08f),
                    radius = size.minDimension * 0.85f,
                ),
                radius = size.minDimension * 0.85f,
                center = Offset(size.width * 0.12f, size.height * 0.08f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF1E4B45), Color.Transparent),
                    center = Offset(size.width * 0.95f, size.height * 0.34f),
                    radius = size.minDimension * 0.75f,
                ),
                radius = size.minDimension * 0.75f,
                center = Offset(size.width * 0.95f, size.height * 0.34f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF3B2A4E), Color.Transparent),
                    center = Offset(size.width * 0.35f, size.height * 1.02f),
                    radius = size.minDimension * 0.9f,
                ),
                radius = size.minDimension * 0.9f,
                center = Offset(size.width * 0.35f, size.height * 1.02f),
            )
        }
        // A faint vertical sheen, like light falling from the top edge.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.035f),
                        0.35f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.25f),
                    )
                )
        )
    }
}
