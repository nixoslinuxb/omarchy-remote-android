package org.omarchyremote

import android.Manifest
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val requestCamera = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> cameraGranted = granted }

    private val requestNotifications = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private val requestSms = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private var cameraGranted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        cameraGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

        // MIUI keeps the listener in the enabled list but sometimes never binds
        // it after a reinstall. Asking for a rebind is harmless when it is bound.
        runCatching {
            android.service.notification.NotificationListenerService.requestRebind(
                ComponentName(this, NotifyListener::class.java)
            )
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // SMS notifications hide their text in a custom layout; this permission
        // lets the relay read the message body from the inbox instead.
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestSms.launch(Manifest.permission.READ_SMS)
        }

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
    val activity = context as? ComponentActivity
    val viewModel: RemoteViewModel = viewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()

    var pairing by remember { mutableStateOf(PairingStore.load(context)) }
    var pairingExpired by remember { mutableStateOf(false) }
    // Set when the computer stopped serving: the phone returns to the QR screen.
    var serviceStopped by remember { mutableStateOf(false) }
    var showMouse by remember { mutableStateOf(false) }
    var showShortcuts by remember { mutableStateOf(false) }
    var showTerminal by remember { mutableStateOf(false) }
    var showPresent by remember { mutableStateOf(false) }
    var showBar by remember { mutableStateOf(false) }
    // Debug builds can open a page directly (adb am start ... --es open obs)
    // for screenshots and UI checks; release builds always start on the remote.
    val debugPage = if ((context.applicationInfo.flags and
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
        activity?.intent?.getStringExtra("open") ?: ""
    } else ""
    var showObs by remember { mutableStateOf(debugPage == "obs") }
    // The live player video opened full screen (media page only).
    var showFullscreen by rememberSaveable { mutableStateOf(false) }
    // Game second screen: opens by itself when a game starts; a manual close
    // keeps it away until that game ends (or the next one begins).
    var gameDismissed by rememberSaveable { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    var scanningDone by remember { mutableStateOf<PairingRequest?>(null) }
    var pairingError by remember { mutableStateOf<String?>(null) }

    // The listener needs access before it can forward anything.
    var notifyAccess by remember { mutableStateOf(hasNotificationAccess(context)) }
    // "All files access" lets the computer browse this phone's storage.
    var filesAccess by remember { mutableStateOf(PhoneFiles.hasAccess()) }
    LifecycleResumeEffect(Unit) {
        filesAccess = PhoneFiles.hasAccess()
        onPauseOrDispose { }
    }

    // Which phone the files picked next are meant for; empty is the computer.
    // Saved, so picking files in another app and coming back still knows the
    // destination even if the activity was recreated in between.
    var uploadTarget by rememberSaveable { mutableStateOf("") }
    var uploadDirect by rememberSaveable { mutableStateOf(false) }
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        val target = uploadTarget
        val direct = uploadDirect
        uploadTarget = ""
        uploadDirect = false
        if (uris.isNotEmpty()) viewModel.uploadFiles(uris, target, direct)
    }

    // Destination for the folder batch; kept until the batch is sent so
    // "Add another folder" uses the same target.
    var folderTarget by rememberSaveable { mutableStateOf("") }
    var folderDirect by rememberSaveable { mutableStateOf(false) }
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.addPendingFolder(uri, folderTarget, folderDirect)
        }
    }

    // Trade the QR key for this phone's own token, then attach.
    LaunchedEffect(scanningDone) {
        val request = scanningDone ?: return@LaunchedEffect
        val result = withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                // If this phone already holds a token for this computer, present
                // it: that proves the device id is ours and keeps the same
                // identity instead of appearing as a second phone. The cert
                // changes on every service start, so the proof is tied to the
                // host and port, not to the old fingerprint; the new QR's
                // fingerprint still pins the connection this proof travels on.
                val previous = PairingStore.previous(context)
                val proof = previous
                    ?.takeIf { it.baseUrl == request.baseUrl }
                    ?.token
                RemoteClient.pair(
                    request,
                    PairingStore.deviceId(context),
                    PairingStore.deviceName(context),
                    proofToken = proof,
                )
            }
        }
        scanningDone = null
        result.onSuccess { issued ->
            PairingStore.save(context, issued)
            pairing = issued
        }.onFailure { error ->
            connecting = false
            pairingError = error.message ?: "Could not pair"
        }
    }

    LaunchedEffect(pairing) {
        val current = pairing
        if (current != null) {
            connecting = true
            viewModel.attach(current)
        } else {
            viewModel.detach()
            NotificationBridge.client = null
            RemoteActions.client = null
            MediaNotificationService.stop(context)
        }
    }

    // Hand the live client to the notification listener and lock-screen service.
    // Reuse the poller's client: creating a new OkHttpClient here on every
    // reconnect leaked a dispatcher and connection pool each time.
    LaunchedEffect(state.connected, pairing) {
        val target = pairing
        if (target != null && state.connected) {
            val client = viewModel.bridgeClient() ?: return@LaunchedEffect
            NotificationBridge.client = client
            RemoteActions.client = client
            NotificationBridge.get()?.requestPush()
        }
    }

    // The listener can bind after the first frame or miss a post while the
    // service was down; a slow re-sync keeps the computer's list accurate.
    LaunchedEffect(state.connected) {
        while (state.connected) {
            NotificationBridge.get()?.requestPush()
            delay(6000)
        }
    }

    // Once the first state arrives, leave the connecting screen.
    LaunchedEffect(state.connected, state.error, state.pairingExpired) {
        if (connecting && (state.connected || state.error != null || state.pairingExpired)) {
            delay(350)
            connecting = false
        }
    }

    // Mirror the current track into the system media session (lock screen).
    LaunchedEffect(state.player, state.artwork, state.connected) {
        if (!state.connected) {
            MediaNotificationService.stop(context)
            return@LaunchedEffect
        }
        val player = state.player
        if (player == null) {
            MediaNotificationService.stop(context)
        } else {
            MediaNotificationService.update(
                context,
                NowPlaying(
                    title = player.title,
                    artist = player.artist,
                    isPlaying = player.isPlaying,
                    positionMs = player.positionMs,
                    lengthMs = player.lengthMs,
                    artwork = state.artwork,
                ),
            )
        }
    }

    // The computer opened its mirror window; ask for the system's one-time
    // screen-capture consent and start streaming. The launcher cannot be
    // re-armed while a dialog is up, so a flag keeps a 1 s poll from stacking
    // consent prompts.
    var consentPending by remember { mutableStateOf(false) }
    // The launcher callbacks are created once, so they must read the current
    // request through a holder rather than a value captured at composition.
    val quality by rememberUpdatedState(
        Triple(
            state.mirrorFps.takeIf { it > 0 },
            state.mirrorBitrate.takeIf { it > 0 },
            state.mirrorCodec,
        )
    )
    val projectionConsent = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        consentPending = false
        val data = result.data
        if (result.resultCode == android.app.Activity.RESULT_OK && data != null) {
            val (fps, bitrate, codec) = quality
            MirrorService.start(
                context,
                result.resultCode,
                data,
                fps = fps ?: MirrorService.DEFAULT_FPS,
                bitrate = bitrate ?: MirrorService.DEFAULT_BITRATE,
                codec = codec,
            )
        } else {
            // Declining is a real answer: tell the computer to drop the window
            // instead of asking again on the next poll.
            viewModel.declineMirror()
        }
    }

    // Camera mirroring needs no projection consent, only the camera permission.
    var cameraPending by remember { mutableStateOf(false) }
    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraPending = false
        if (granted) {
            val (fps, bitrate, codec) = quality
            MirrorService.startCamera(
                context,
                fps = fps ?: MirrorService.DEFAULT_FPS,
                bitrate = bitrate ?: MirrorService.DEFAULT_BITRATE,
                codec = codec,
            )
        } else {
            viewModel.declineMirror()
        }
    }

    LaunchedEffect(
        state.mirrorRequested,
        state.mirrorActive,
        state.mirrorSource,
        state.mirrorActiveSource,
    ) {
        if (!state.mirrorRequested) return@LaunchedEffect
        // Already streaming the source that was asked for: nothing to do.
        // Streaming the *other* source means the computer pressed ⇄, and the
        // old guard (`mirrorActive` alone) ignored that, so the phone kept
        // sending the screen while the window said camera.
        if (state.mirrorActive && state.mirrorActiveSource == state.mirrorSource) {
            return@LaunchedEffect
        }
        if (state.mirrorSource == "camera") {
            if (cameraPending) return@LaunchedEffect
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                val (fps, bitrate, codec) = quality
                MirrorService.startCamera(
                    context,
                    fps = fps ?: MirrorService.DEFAULT_FPS,
                    bitrate = bitrate ?: MirrorService.DEFAULT_BITRATE,
                    codec = codec,
                )
            } else {
                cameraPending = true
                cameraPermission.launch(Manifest.permission.CAMERA)
            }
            return@LaunchedEffect
        }
        // A consent from an earlier start is still alive (a camera round-trip
        // keeps it): the service can restart the screen encoder without the
        // system dialog, which cannot even be shown from the background.
        // Nothing usable: the system dialog needs a visible activity. If the
        // app is in the background, surface it instead of failing silently.
        val host = activity
        if (host != null && !host.lifecycle.currentState.isAtLeast(
                androidx.lifecycle.Lifecycle.State.RESUMED
            )
        ) {
            runCatching {
                host.startActivity(
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                )
            }
            return@LaunchedEffect
        }
        if (consentPending) return@LaunchedEffect
        val manager = context.getSystemService(
            android.media.projection.MediaProjectionManager::class.java
        ) ?: return@LaunchedEffect
        consentPending = true
        runCatching { projectionConsent.launch(manager.createScreenCaptureIntent()) }
            .onFailure { consentPending = false }
    }

    LaunchedEffect(state.pairingExpired) {
        if (state.pairingExpired) {
            PairingStore.clear(context)
            pairingExpired = true
            pairing = null
        }
    }

    // The bar's stop button ends the service; the pairing is no longer usable,
    // so drop back to the QR screen and say why.
    LaunchedEffect(state.connectionLost) {
        if (state.connectionLost) {
            PairingStore.clear(context)
            NotificationBridge.client = null
            RemoteActions.client = null
            MediaNotificationService.stop(context)
            serviceStopped = true
            pairing = null
        }
    }

    // While a paired remote is open and connected, hold the screen on: the
    // app shows live data (bar widgets, game stats, mirrors, player) and a
    // screen lock after the system timeout looked like frozen controls.
    KeepScreenOn(pairing != null && state.connected)

    if (pairing != null && connecting) {
        ConnectingScreen()
        return
    }

    val active = pairing
    if (active == null) {
        PairScreen(
            cameraGranted = cameraGranted,
            requestCamera = requestCamera,
            onPaired = { request ->
                // The QR only carries the pairing key; the token is issued by
                // the computer per phone, so this needs one network round trip.
                pairingExpired = false
                serviceStopped = false
                pairingError = null
                connecting = true
                scanningDone = request
            },
            expired = pairingExpired,
            stopped = serviceStopped,
            error = pairingError,
        )
        return
    }

    LaunchedEffect(state.gameActive) {
        // A game starting (or ending and a new one starting) reopens the
        // second screen even if the previous one was dismissed by hand.
        gameDismissed = false
    }
    val gameVisible = state.gameActive && !gameDismissed &&
        !showTerminal && !showShortcuts && !showMouse && !showFullscreen && !showPresent && !showBar &&
        !showObs

    // While the media page (or its fullscreen player) is visible and something
    // is playing, the computer streams the player's window here. Leaving those
    // screens or backgrounding the app ends the stream.
    val hasPlayer = state.player != null
    val mediaVisible = !showTerminal && !showShortcuts && !showMouse && !showPresent && !showBar && !showObs && !gameVisible
    LifecycleResumeEffect(hasPlayer && mediaVisible) {
        if (hasPlayer && mediaVisible) viewModel.startLive() else viewModel.stopLive()
        onPauseOrDispose { viewModel.stopLive() }
    }

    if (gameVisible) {
        BackHandler { gameDismissed = true }
        GameScreen(
            state = state,
            onVolumeUp = { viewModel.volume("up") },
            onVolumeDown = { viewModel.volume("down") },
            onMute = { viewModel.volume("mute") },
            onVolumeSet = { viewModel.volume("set", it) },
            onSaveClip = { viewModel.saveGameClip() },
            onScreenshot = { viewModel.takeScreenshot() },
            onOpenObs = { showObs = true },
            onClose = { gameDismissed = true },
        )
        return
    }

    if (showPresent) {
        BackHandler { showPresent = false }
        PresentScreen(
            state = state,
            onPresent = { action, value -> viewModel.present(action, value) },
            onClose = { showPresent = false },
        )
        return
    }

    if (showObs) {
        ObsScreen(
            load = { onLoaded -> viewModel.loadObs(onLoaded) },
            onAction = { payload, done -> viewModel.obsAction(payload, done) },
            onClose = { showObs = false },
        )
        return
    }

    if (showBar) {
        // BarScreen owns the back navigation: a widget page closes to the bar
        // list first and only the list closes the page itself.
        BarScreen(
            state = state,
            loadList = { onLoaded -> viewModel.loadBar(onLoaded) },
            loadDetail = { id, onLoaded -> viewModel.loadBarDetail(id, onLoaded) },
            loadIcon = { id, onLoaded -> viewModel.loadBarIcon(id, onLoaded) },
            loadWindowIcon = { cls, onLoaded -> viewModel.loadWindowIcon(cls, onLoaded) },
            onAction = { id, payload, onDone -> viewModel.barAction(id, payload, onDone) },
            onClose = { showBar = false },
        )
        return
    }

    // If the computer ends the live stream (the video stopped), leave the
    // fullscreen player instead of showing a dead black screen.
    LaunchedEffect(state.liveActive) {
        if (!state.liveActive && showFullscreen) showFullscreen = false
    }

    if (showFullscreen && state.liveActive) {
        LiveFullscreenScreen(
            state = state,
            onPlayPause = { viewModel.media("playpause") },
            onNext = { viewModel.media("next") },
            onPrevious = { viewModel.media("previous") },
            onSeek = { viewModel.seekTo(it) },
            onVolumeUp = { viewModel.volume("up") },
            onVolumeDown = { viewModel.volume("down") },
            onMute = { viewModel.volume("mute") },
            onLiveSurface = { surface -> viewModel.onLiveSurface(surface) },
            onLiveSurfaceLost = { surface -> viewModel.onLiveSurfaceLost(surface) },
            onExit = { showFullscreen = false },
        )
        return
    }

    if (showTerminal) {
        val windowView = androidx.compose.ui.platform.LocalView.current
        BackHandler {
            hideKeyboard(windowView)
            showTerminal = false
        }
        TerminalScreen(
            allowed = state.allows("terminal"),
            onRun = { command, done -> viewModel.runCommand(command, done) },
            onBack = {
                hideKeyboard(windowView)
                showTerminal = false
            },
        )
        return
    }

    if (showShortcuts) {
        val windowView = androidx.compose.ui.platform.LocalView.current
        BackHandler {
            hideKeyboard(windowView)
            showShortcuts = false
        }
        ShortcutsScreen(
            load = { onLoaded -> viewModel.loadShortcuts(onLoaded) },
            onRun = { id -> viewModel.runShortcut(id) },
            onChord = { mods, key -> viewModel.typeChord(mods, key) },
            onBack = {
                hideKeyboard(windowView)
                showShortcuts = false
            },
        )
        return
    }

    if (showMouse) {
        val windowView = androidx.compose.ui.platform.LocalView.current
        BackHandler {
            // Leaving the pad must also drop the phone keyboard.
            hideKeyboard(windowView)
            showMouse = false
        }
        MouseScreen(
            onMove = { x, y -> viewModel.pointerMove(x, y) },
            onClick = { button -> viewModel.pointerClick(button) },
            onScroll = { ticks -> viewModel.pointerScroll(ticks) },
            onType = { text -> viewModel.typeText(text) },
            onKey = { key -> viewModel.typeKey(key) },
            onOpenShortcuts = { showShortcuts = true },
            onOpenTerminal = { showTerminal = true },
            onBack = { showMouse = false },
        )
        return
    }

    RemoteScreen(
        pairing = active,
        state = state,
        onPlayPause = { viewModel.media("playpause") },
        onNext = { viewModel.media("next") },
        onPrevious = { viewModel.media("previous") },
        onSeek = { viewModel.seekTo(it) },
        onVolumeUp = { viewModel.volume("up") },
        onVolumeDown = { viewModel.volume("down") },
        onMute = { viewModel.volume("mute") },
        onVolumeSet = { viewModel.volume("set", it) },
        onPaste = { target, direct ->
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(context)?.toString()
            viewModel.sendClipboard(text ?: "", target, direct)
        },
        onUpload = { target, direct ->
            uploadTarget = target
            uploadDirect = direct
            filePicker.launch(arrayOf("*/*"))
        },
        onFolders = { target, direct ->
            folderTarget = target
            folderDirect = direct
            folderPicker.launch(null)
        },
        onAddFolder = { folderPicker.launch(null) },
        onSendFolders = { viewModel.sendPendingFolders() },
        onCancelFolders = { viewModel.cancelPendingFolders() },
        onRemoveFolder = { id -> viewModel.removePendingFolder(id) },
        onOpenMouse = { showMouse = true },
        onEnableMirrorControl = {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        },
        onSelectPlayer = { viewModel.selectPlayer(it) },
        onReply = { key, text -> NotificationBridge.get()?.reply(key, text) },
        onMarkRead = { key -> NotificationBridge.get()?.markRead(key) },
        onAcceptClipboard = { offer -> viewModel.acceptPendingClipboard(offer) },
        onDeclineClipboard = { offer -> viewModel.declinePendingClipboard(offer) },
        onLiveSurface = { surface -> viewModel.onLiveSurface(surface) },
        onLiveSurfaceLost = { surface -> viewModel.onLiveSurfaceLost(surface) },
        onOpenFullscreen = { showFullscreen = true },
        gameActive = state.gameActive,
        onOpenGame = { gameDismissed = false },
        onUnpair = {
            viewModel.disconnect {
                PairingStore.clear(context)
                NotificationBridge.client = null
                RemoteActions.client = null
                MediaNotificationService.stop(context)
                pairing = null
            }
        },
        filesAccess = filesAccess,
        onOpenFilesAccess = { PhoneFiles.openSettings(context) },
        onOpenPresent = { showPresent = true },
        onOpenBar = { showBar = true },
        onOpenObs = { showObs = true },
        onDismissDesktopNotification = { id -> viewModel.dismissDesktopNotification(id) },
        onScreenshot = { viewModel.takeScreenshot() },
    )

    // First-run nudge toward the notification listener permission.
    if (!notifyAccess) {
        LaunchedEffect(Unit) {
            runCatching {
                activity?.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                )
            }
            notifyAccess = true
        }
    }
}

/** Hides the software keyboard for this window. */
private fun hideKeyboard(view: android.view.View) {
    val activity = view.context as? ComponentActivity ?: return
    runCatching {
        androidx.core.view.WindowCompat.getInsetsController(activity.window, view)
            .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
    }
    runCatching {
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE)
            as? android.view.inputmethod.InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }
}

private fun hasNotificationAccess(context: Context): Boolean {
    val enabled = Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners",
    ) ?: return false
    val component = ComponentName(context, NotifyListener::class.java)
    return enabled.split(":").any { ComponentName.unflattenFromString(it) == component }
}
