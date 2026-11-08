package dev.yhcramo.omarchyremote

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {

    private val requestCamera = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
    }

    private var cameraGranted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // Keep the system splash until the first frame is ready, then hand over
        // to the in-app Omarchy wordmark splash.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        cameraGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

        setContent {
            OmarchyRemoteTheme {
                var splashDone by remember { mutableStateOf(false) }

                App(
                    cameraGranted = cameraGranted,
                    requestCamera = {
                        if (!cameraGranted) requestCamera.launch(Manifest.permission.CAMERA)
                    },
                )

                if (!splashDone) {
                    OmarchySplash(onFinished = { splashDone = true })
                }
            }
        }
    }
}

@Composable
private fun App(
    cameraGranted: Boolean,
    requestCamera: () -> Unit,
) {
    val context = LocalContext.current
    val viewModel: RemoteViewModel = viewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()

    var pairing by remember { mutableStateOf(PairingStore.load(context)) }
    var pairingExpired by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val resolver = context.contentResolver
            var name = "file"
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) name = cursor.getString(index) ?: name
                }
            }
            viewModel.uploadFile(uri, name, mime)
        }
    }

    LaunchedEffect(pairing) {
        val current = pairing
        if (current != null) viewModel.attach(current) else viewModel.detach()
    }

    // A rotating token on the computer invalidates the pairing; drop it and rescan.
    LaunchedEffect(state.pairingExpired) {
        if (state.pairingExpired) {
            PairingStore.clear(context)
            pairingExpired = true
            pairing = null
        }
    }

    val active = pairing
    if (active == null) {
        PairScreen(
            cameraGranted = cameraGranted,
            requestCamera = requestCamera,
            onPaired = { scanned ->
                PairingStore.save(context, scanned)
                pairingExpired = false
                pairing = scanned
            },
            expired = pairingExpired,
        )
    } else {
        RemoteScreen(
            pairing = active,
            state = state,
            onPlayPause = { viewModel.media("playpause") },
            onNext = { viewModel.media("next") },
            onPrevious = { viewModel.media("previous") },
            onSeekBack = { viewModel.media("seek", -10) },
            onSeekForward = { viewModel.media("seek", 10) },
            onVolumeUp = { viewModel.volume("up") },
            onVolumeDown = { viewModel.volume("down") },
            onMute = { viewModel.volume("mute") },
            onVolumeSet = { viewModel.volume("set", it) },
            onPaste = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)?.coerceToText(context)?.toString()
                if (text.isNullOrEmpty()) {
                    viewModel.sendClipboard("")
                } else {
                    viewModel.sendClipboard(text)
                }
            },
            onUpload = { filePicker.launch(arrayOf("*/*")) },
            onUnpair = {
                PairingStore.clear(context)
                pairing = null
            },
        )
    }
}
