package org.omarchyremote

import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Full-screen camera preview that scans QR codes and calls [onCode] once with
 * the first decoded payload. Decoding runs on a single background thread and
 * stops itself after a hit so the same frame is not reported twice.
 */
@Composable
fun QrScanner(
    modifier: Modifier = Modifier,
    onCode: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val delivered = remember { AtomicBoolean(false) }
    // A phone lying face-up on the desk sees the monitor's QR and would pair to
    // a stale code. Require the same payload twice before accepting it.
    val lastPayload = remember { java.util.concurrent.atomic.AtomicReference<String?>(null) }
    val reader = remember { QRCodeReader() }

    DisposableEffect(Unit) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null

        providerFuture.addListener({
            val cameraProvider = providerFuture.get()
            provider = cameraProvider

            val preview = Preview.Builder().build().apply {
                surfaceProvider = previewView.surfaceProvider
            }

            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    androidx.camera.core.resolutionselector.ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            androidx.camera.core.resolutionselector.ResolutionStrategy(
                                Size(1280, 720),
                                androidx.camera.core.resolutionselector.ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                            )
                        )
                        .build()
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            analysis.setAnalyzer(analysisExecutor) { image ->
                if (delivered.get()) {
                    image.close()
                    return@setAnalyzer
                }
                try {
                    val result = decode(reader, image)
                    if (result != null) {
                        val previous = lastPayload.getAndSet(result.text)
                        if (previous == result.text && delivered.compareAndSet(false, true)) {
                            onCode(result.text)
                        }
                    }
                } finally {
                    image.close()
                }
            }

            val selector = CameraSelector.DEFAULT_BACK_CAMERA
            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
            } catch (_: Exception) {
                // No usable camera; the surrounding UI still offers manual input.
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            provider?.unbindAll()
            analysisExecutor.shutdown()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
    }
}

/** Converts one YUV frame to a luminance plane and runs the QR reader on it. */
private fun decode(reader: QRCodeReader, image: ImageProxy): Result? {
    val plane = image.planes.firstOrNull() ?: return null
    val buffer = plane.buffer
    val width = image.width
    val height = image.height
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride

    val data: ByteArray
    if (rowStride == width && pixelStride == 1) {
        data = ByteArray(buffer.remaining())
        buffer.get(data)
    } else {
        // Repack the padded rows so the luminance plane is contiguous.
        data = ByteArray(width * height)
        val row = ByteArray(rowStride)
        var offset = 0
        for (y in 0 until height) {
            val length = minOf(rowStride, buffer.remaining())
            if (length <= 0) break
            buffer.get(row, 0, length)
            var x = 0
            while (x < width && x * pixelStride < length) {
                data[offset++] = row[x * pixelStride]
                x++
            }
        }
    }

    val source = PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
    return try {
        reader.decode(BinaryBitmap(HybridBinarizer(source)))
    } catch (_: Exception) {
        null
    }
}
