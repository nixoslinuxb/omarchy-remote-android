package org.omarchyremote

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

private val NO_ICON = Any()

/** True unless the computer explicitly said this phone may not do [perm].
 *  An older plugin does not send permissions at all, so missing is allowed. */
fun RemoteUiState.allows(perm: String): Boolean = permissions[perm] ?: true

private sealed interface PointerEvent {
    data class Move(val x: Float, val y: Float) : PointerEvent
    data class Click(val button: String) : PointerEvent
    data class Scroll(val ticks: Int) : PointerEvent
}

private sealed interface TypedEvent {
    data class Text(val text: String) : TypedEvent
    data class Key(val key: String) : TypedEvent
    data class Chord(val mods: List<String>, val key: String) : TypedEvent
}

/** A folder the user picked to send; kept until the batch is sent or cancelled. */
data class PendingFolder(
    val id: String,
    val name: String,
    val treeUri: String,
)

data class RemoteUiState(
    val connected: Boolean = false,
    val pairingExpired: Boolean = false,
    val error: String? = null,
    val player: PlayerState? = null,
    val volume: Int = 0,
    val muted: Boolean = false,
    val artwork: Bitmap? = null,
    val busy: Boolean = false,
    val notice: String? = null,
    val players: List<PlayerChoice> = emptyList(),
    val notifications: List<PhoneNotification> = emptyList(),
    val notificationsMuted: Boolean = false,
    val disconnected: Boolean = false,
    val connectionLost: Boolean = false,
    /** The computer opened its mirror window and is waiting for this screen. */
    val mirrorRequested: Boolean = false,
    /** "screen" or "camera": what the computer asked to be mirrored. */
    val mirrorSource: String = "screen",
    val mirrorFps: Int = 0,
    val mirrorBitrate: Int = 0,
    val mirrorCodec: String = "auto",
    /** This phone is capturing and streaming right now. */
    val mirrorActive: Boolean = false,
    /** Which source the phone is streaming right now: "screen" or "camera". */
    val mirrorActiveSource: String = "",
    /** Control needs the accessibility service, which is off. */
    val mirrorControlOff: Boolean = false,
    /** Clipboard shares from other phones waiting for an accept / decline. */
    val pendingClipboards: List<PendingClipboard> = emptyList(),
    /** Every phone the computer knows about, this one included. */
    val devices: List<DeviceChoice> = emptyList(),
    /** This phone's own id on the computer. */
    val deviceId: String = "",
    /** Folders picked for a pending folder send. */
    val pendingFolders: List<PendingFolder> = emptyList(),
    /** Destination for the pending folders; empty means the computer. */
    val folderTarget: String = "",
    /** True when pending folders go directly to another phone (P2P). */
    val folderDirect: Boolean = false,
    /** The computer is streaming the playing video to this phone. */
    val liveActive: Boolean = false,
    /** Video geometry of the live stream, used to size the SurfaceView. */
    val liveWidth: Int = 0,
    val liveHeight: Int = 0,
    /** The live stream includes the player's audio track. */
    val liveAudio: Boolean = false,
    /** Waiting for the computer's user to allow the live view. */
    val livePending: Boolean = false,
    /** Subscribed, but the computer paused the capture (window hidden/covered). */
    val livePaused: Boolean = false,
    /** A fullscreen game is running on the computer. */
    val gameActive: Boolean = false,
    val gameTitle: String = "",
    val gameClass: String = "",
    /** Latest health/FPS sample for the game second screen. */
    val gameStats: GameStats? = null,
    /** A game clip is being written on the computer right now. */
    val clipSaving: Boolean = false,
    /** A screenshot of the computer is being taken right now. */
    val screenshotBusy: Boolean = false,
    /** Lock / presentation state of the computer. */
    val presentation: PresentationState = PresentationState(),
    /** Recent notifications from the computer. */
    val desktopNotifications: List<DesktopNotification> = emptyList(),
    /** The computer opted in to OBS control; false hides the OBS entry. */
    val obsEnabled: Boolean = false,
    /** What this phone may do on the computer; missing keys mean allowed (older plugin). */
    val permissions: Map<String, Boolean> = emptyMap(),
) {
    /**
     * Other phones that can receive a share right now. When this is non-empty a
     * tap on clipboard or files has to ask which device it should go to.
     */
    val otherOnlineDevices: List<DeviceChoice>
        get() = devices.filter { it.online && it.id != deviceId }
}

class RemoteViewModel(application: Application) : AndroidViewModel(application) {

    private companion object {
        /**
         * Polling failures that must be confirmed before the phone gives up the
         * pairing. A refused /health probe for this many consecutive attempts
         * (~10 s) means the service really was stopped; a timeout or a missing
         * route is a temporary network problem and only slows polling down.
         */
        const val STOPPED_AFTER_FAILURES = 10
        const val MAX_POLL_DELAY_MS = 5_000L
    }

    private val _state = MutableStateFlow(RemoteUiState())
    val state: StateFlow<RemoteUiState> = _state.asStateFlow()

    @Volatile
    private var client: RemoteClient? = null
    private var polling: Job? = null
    private var noticeJob: Job? = null
    private var artworkJob: Job? = null
    private var pointerJob: Job? = null
    private var typingJob: Job? = null
    private var pointerEvents = Channel<PointerEvent>(Channel.UNLIMITED)
    private var typingEvents = Channel<TypedEvent>(Channel.UNLIMITED)
    /** item id -> elapsedRealtime when a failed transfer may be retried. */
    private val outboxRetryAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val outboxFailures = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val outboxInFlight = Collections.newSetFromMap(
        ConcurrentHashMap<String, Boolean>()
    )
    private var artworkKey: String? = null
    private var lastClipboardId: Long = 0
    private var mirrorControlReported: Boolean? = null
    private var mirrorFastReported: Boolean? = null
    private var mirrorStartAt = 0L
    private var mirrorNoticeAt = 0L
    private var consecutiveFailures = 0
    private var refusedFailures = 0
    private val commandsInFlight = AtomicInteger(0)
    private var p2pServer: P2pServer? = null
    private var p2pPort: Int = 0
    private var p2pJob: Job? = null
    private var lastRingId: String = ""
    private var lastBattery: Pair<Int, Boolean>? = null
    private var pollTicks: Long = 0
    private var liveWanted = false
    private var liveStarting = false
    private var liveSurface: android.view.Surface? = null
    private var liveVideo: LiveVideoDecoder? = null
    private var liveAudioDecoder: LiveAudioDecoder? = null
    private var liveJob: Job? = null
    private var audioRouteCallback: android.media.AudioDeviceCallback? = null
    private var gameStatsJob: Job? = null
    private var liveRequestedAt: Long = 0

    /** Pointer traffic is high-frequency and must never queue behind polling. */
    private val pointerScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
    )

    fun attach(pairing: Pairing) {
        detach()
        client = RemoteClient(pairing)
        artworkKey = null
        lastClipboardId = 0
        consecutiveFailures = 0
        refusedFailures = 0
        lastRingId = ""
        lastBattery = null
        mirrorControlReported = null
        mirrorFastReported = null
        mirrorStartAt = 0L
        mirrorNoticeAt = 0L
        pollTicks = 0
        liveWanted = false
        liveStarting = false
        liveSurface = null
        outboxInFlight.clear()
        outboxRetryAt.clear()
        outboxFailures.clear()
        _state.value = RemoteUiState()
        pointerEvents = Channel(Channel.UNLIMITED)
        typingEvents = Channel(Channel.UNLIMITED)
        startConsumers()
        startP2p(pairing)
        p2pJob = viewModelScope.launch {
            P2pInbox.events.collect { message -> showNotice(message) }
        }
        startPolling()
    }

    /** Starts this phone's direct-sharing listener and tells the computer. */
    private fun startP2p(pairing: Pairing) {
        val active = client ?: return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val started = withContext(Dispatchers.IO) {
                runCatching {
                    val credentials = active.p2pCredentials()
                    val server = P2pServer(app) { token -> active.p2pVerify(token) }
                    val port = server.start(credentials)
                    p2pServer?.stop()
                    p2pServer = server
                    p2pPort = port
                    active.p2pRegister(port)
                    port
                }
            }
            started.onFailure { error ->
                android.util.Log.w("RemoteViewModel", "direct sharing unavailable: ${error.message}")
            }
        }
    }

    fun detach() {
        polling?.cancel()
        polling = null
        pointerJob?.cancel()
        pointerJob = null
        typingJob?.cancel()
        typingJob = null
        artworkJob?.cancel()
        artworkJob = null
        noticeJob?.cancel()
        noticeJob = null
        p2pJob?.cancel()
        p2pJob = null
        p2pServer?.stop()
        p2pServer = null
        p2pPort = 0
        P2pInbox.clear()
        liveWanted = false
        liveStarting = false
        liveJob?.cancel()
        liveJob = null
        unwatchAudioRoute()
        stopLiveDecoders()
        gameStatsJob?.cancel()
        gameStatsJob = null
        liveSurface = null
        lastRingId = ""
        lastBattery = null
        pointerEvents.close()
        typingEvents.close()
        client?.close()
        client = null
        NotificationBridge.client = null
        RemoteActions.client = null
        _state.value = RemoteUiState()
    }

    /** The same client the poller uses, for the notification and media bridges. */
    fun bridgeClient(): RemoteClient? = client

    private fun startConsumers() {
        val events = pointerEvents
        pointerJob = pointerScope.launch {
            var pending: PointerEvent? = null
            while (isActive) {
                val first = pending ?: events.receiveCatching().getOrNull() ?: break
                pending = null
                var event = first
                // A finger produces moves much faster than the network can
                // carry them; keep only the newest queued move, but never skip
                // a click that arrived after it.
                if (event is PointerEvent.Move) {
                    while (true) {
                        val next = events.tryReceive().getOrNull() ?: break
                        if (next is PointerEvent.Move) {
                            event = next
                        } else {
                            pending = next
                            break
                        }
                    }
                }
                val active = client ?: continue
                withContext(Dispatchers.IO) {
                    runCatching {
                        when (event) {
                            is PointerEvent.Move -> active.pointerMove(event.x, event.y)
                            is PointerEvent.Click -> active.pointerClick(event.button)
                            is PointerEvent.Scroll -> active.pointerScroll(event.ticks)
                        }
                    }
                }
            }
        }

        val typed = typingEvents
        typingJob = pointerScope.launch {
            // One consumer means keystrokes reach wtype in the order they were
            // committed by the IME; concurrent HTTP requests did not guarantee it.
            for (event in typed) {
                val active = client ?: continue
                withContext(Dispatchers.IO) {
                    runCatching {
                        when (event) {
                            is TypedEvent.Text -> active.typeText(event.text)
                            is TypedEvent.Key -> active.typeKey(event.key)
                            is TypedEvent.Chord -> active.typeKey(event.key, event.mods)
                        }
                    }
                }
            }
        }
    }

    private fun startPolling() {
        polling?.cancel()
        polling = viewModelScope.launch {
            while (isActive) {
                refresh()
                // A failed poll backs off so a phone that lost Wi-Fi does not
                // hammer the network (and the battery) once per second.
                val delayMs = if (consecutiveFailures == 0) 1_000L
                else (1_000L * consecutiveFailures).coerceAtMost(MAX_POLL_DELAY_MS)
                delay(delayMs)
            }
        }
    }

    private suspend fun refresh() {
        val active = client ?: return
        val result = withContext(Dispatchers.IO) {
            runCatching { active.snapshot() }
        }
        result.onSuccess { snapshot ->
            consecutiveFailures = 0
            refusedFailures = 0
            pollTicks++
            _state.update {
                it.copy(
                    connected = true,
                    pairingExpired = false,
                    error = null,
                    player = snapshot.player,
                    volume = snapshot.volume,
                    muted = snapshot.muted,
                    players = snapshot.players,
                    notifications = if (snapshot.notificationsMuted) emptyList() else snapshot.notifications,
                    notificationsMuted = snapshot.notificationsMuted,
                    disconnected = snapshot.disconnected,
                    mirrorRequested = snapshot.mirrorRequested,
                    mirrorSource = snapshot.mirrorSource,
                    mirrorFps = snapshot.mirrorFps,
                    mirrorBitrate = snapshot.mirrorBitrate,
                    mirrorCodec = snapshot.mirrorCodec,
                    mirrorActive = MirrorService.streaming,
                    mirrorActiveSource = MirrorService.streamingSource,
                    mirrorControlOff = snapshot.mirrorRequested && !MirrorInput.available(),
                    devices = snapshot.devices,
                    deviceId = snapshot.deviceId,
                    presentation = snapshot.presentation,
                    desktopNotifications = snapshot.desktopNotifications,
                    obsEnabled = snapshot.obsEnabled,
                    permissions = snapshot.permissions,
                )
            }
            // Closing the window on the computer must stop the capture here too,
            // instead of leaving the phone encoding into a socket nobody reads.
            if (!snapshot.mirrorRequested && MirrorService.streaming) {
                MirrorService.stop(getApplication())
            }
            loadArtwork(snapshot.player)
            syncFastInput(snapshot)
            reportMirrorControl(active, snapshot)
            handleMirrorRequest(snapshot)
            syncClipboard(active)
            syncPendingClipboards(active)
            syncOutbox(active)
            applyNotifyActions(active)
            reportBattery(active)
            syncRing(snapshot.ringId)
            syncLive(active, snapshot)
            syncGame(active, snapshot)
            if (p2pPort > 0 && pollTicks % 5 == 0L) {
                withContext(Dispatchers.IO) { runCatching { active.p2pRegister(p2pPort) } }
            }
        }.onFailure { error ->
            if (error is PairingExpiredException) {
                _state.update { it.copy(pairingExpired = true, connected = false) }
                polling?.cancel()
            } else {
                consecutiveFailures++
                // Ask the unauthenticated /health endpoint what kind of failure
                // this is. Losing Wi-Fi, a sleeping radio, or the app being in
                // the background must not clear the pairing; only a refused
                // connection means the service on the computer is really gone.
                val probe = withContext(Dispatchers.IO) {
                    runCatching { active.health() }.getOrNull()
                }
                refusedFailures = if (probe == Reachability.DOWN) refusedFailures + 1 else 0
                val stopped = refusedFailures >= STOPPED_AFTER_FAILURES
                _state.update {
                    it.copy(
                        connected = false,
                        error = when {
                            probe == Reachability.DOWN -> "Computer service is not running"
                            probe == Reachability.UP -> "Cannot read the computer's state"
                            else -> "Cannot reach the computer"
                        },
                        connectionLost = stopped,
                    )
                }
                if (stopped) polling?.cancel()
            }
        }
    }

    private fun loadArtwork(player: PlayerState?) {
        val active = client ?: return
        val key = when {
            player == null || !player.hasArt -> null
            else -> "${player.title}|${player.artist}|${player.album}"
        }
        if (key == artworkKey) return
        artworkKey = key
        if (key == null) {
            _state.update { it.copy(artwork = null) }
            return
        }
        artworkJob?.cancel()
        artworkJob = viewModelScope.launch(Dispatchers.IO) {
            val bitmap = runCatching { active.artwork() }.getOrNull()
            // A slow download must not overwrite the art for a newer track.
            if (artworkKey == key) _state.update { it.copy(artwork = bitmap) }
        }
    }

    fun media(action: String, seconds: Int? = null) = command {
        it.media(action, seconds)
    }

    fun volume(action: String, value: Int? = null) = command {
        it.volume(action, value)
    }

    /**
     * The computer only knows whether input can be injected if the phone says
     * so. One request when the answer changes is enough.
     */
    /**
     * Connects (or drops) the optional fast-input helper socket. The computer
     * starts the helper over adb when the mirror window asks for fast input and
     * hands us the port and a one-time token in the mirror state.
     */
    private fun syncFastInput(snapshot: RemoteSnapshot) {
        // Socket I/O must never run on the main thread; a blocking connect here
        // threw NetworkOnMainThreadException (message null) and fast input never
        // connected.
        val wantConnect = snapshot.mirrorRequested && snapshot.mirrorFastEnabled &&
            snapshot.mirrorFastToken.isNotEmpty() && snapshot.mirrorFastPort > 0
        val port = snapshot.mirrorFastPort
        val token = snapshot.mirrorFastToken
        viewModelScope.launch(Dispatchers.IO) {
            if (wantConnect) {
                MirrorFastInput.connect(port, token)
            } else if (!snapshot.mirrorRequested || !snapshot.mirrorFastEnabled) {
                MirrorFastInput.disconnect()
            }
        }
    }

    private suspend fun reportMirrorControl(active: RemoteClient, snapshot: RemoteSnapshot) {
        val available = MirrorInput.available()
        val fast = MirrorFastInput.connected
        // Re-report when our answer changed OR when the computer's view differs
        // from ours: a service restart or plugin update forgets every flag, and
        // the old "only when changed" check then left control dead until the
        // accessibility service was toggled.
        if (available == mirrorControlReported && available == snapshot.mirrorControl &&
            fast == mirrorFastReported && fast == snapshot.mirrorFastReady) return
        mirrorControlReported = available
        mirrorFastReported = fast
        withContext(Dispatchers.IO) {
            runCatching { active.reportMirrorControl(available, fast) }
        }
    }

    /**
     * Starts (or switches) the mirror capture from the polling loop rather than
     * a composable: the app is usually in the background while the phone screen
     * is mirrored, and a stopped activity does not recompose — so the camera
     * switch and a new mirror request never reached the service before.
     */
    private fun handleMirrorRequest(snapshot: RemoteSnapshot) {
        if (!snapshot.mirrorRequested) {
            mirrorStartAt = 0L
            return
        }
        val source = snapshot.mirrorSource
        if (MirrorService.streaming && MirrorService.streamingSource == source) return
        val app = getApplication<Application>()
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - mirrorStartAt < 3_000) return
        val fps = snapshot.mirrorFps.takeIf { it > 0 } ?: MirrorService.DEFAULT_FPS
        val bitrate = snapshot.mirrorBitrate.takeIf { it > 0 } ?: MirrorService.DEFAULT_BITRATE
        val codec = snapshot.mirrorCodec
        if (source == "camera") {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                app, android.Manifest.permission.CAMERA
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (granted) {
                mirrorStartAt = now
                runCatching { MirrorService.startCamera(app, fps, bitrate, codec) }
            } else {
                promptMirror("Allow camera mirroring",
                    "Tap to let the computer show this phone's camera")
            }
            return
        }
        // Screen: a live capture consent from earlier can be reused without any
        // dialog; without one the activity must ask (it shows the system prompt).
        if (MirrorService.hasProjection) {
            mirrorStartAt = now
            runCatching { MirrorService.start(app, 0, android.content.Intent(), fps, bitrate, codec) }
        } else {
            promptMirror("Allow screen mirroring",
                "Tap to let the computer show this phone's screen")
        }
    }

    private fun promptMirror(title: String, text: String) {
        val app = getApplication<Application>()
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - mirrorNoticeAt < 20_000) return
        mirrorNoticeAt = now
        runCatching {
            val manager = app.getSystemService(android.app.NotificationManager::class.java) ?: return
            val channel = "mirror_request"
            manager.createNotificationChannel(
                android.app.NotificationChannel(channel, "Mirror requests",
                    android.app.NotificationManager.IMPORTANCE_HIGH)
            )
            val open = android.app.PendingIntent.getActivity(
                app, 5,
                android.content.Intent(app, MainActivity::class.java).addFlags(
                    android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                        android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notice = android.app.Notification.Builder(app, channel)
                .setSmallIcon(R.drawable.ic_splash_logo)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            manager.notify(77, notice)
        }
    }

    /** Sends the computer's own view of the control flag back to the UI. */

    /** The user declined screen capture: close the mirror window on the computer. */
    fun declineMirror() {
        val active = client ?: return
        viewModelScope.launch { withContext(Dispatchers.IO) { runCatching { active.stopMirror() } } }
    }

    /** The name of a target phone, for the notices; empty means the computer. */
    private fun targetSuffix(target: String): String {
        if (target.isEmpty()) return ""
        val name = _state.value.devices.firstOrNull { it.id == target }?.name
            ?.ifBlank { null } ?: "phone"
        return " to $name"
    }

    fun sendClipboard(text: String, target: String = "", direct: Boolean = false) {
        if (text.isBlank()) {
            showNotice("Clipboard is empty")
            return
        }
        val active = client ?: return
        viewModelScope.launch {
            var directUsed = false
            var fellBack = false
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (direct && target.isNotEmpty()) {
                        val sent = runCatching {
                            P2pClient.sendClipboard(active.p2pIntro(target), text)
                        }.isSuccess
                        if (sent) {
                            directUsed = true
                        } else {
                            fellBack = true
                        }
                    }
                    if (!directUsed) active.clipboard(text, target)
                }
            }
            result.onSuccess {
                // Sharing with another phone goes through the recipient's
                // consent: it only reaches their clipboard once accepted.
                val note = when {
                    directUsed -> " directly"
                    target.isNotEmpty() -> " — waiting for approval"
                    else -> ""
                }
                val fallback = if (fellBack) " (direct failed, sent via computer)" else ""
                showNotice("Clipboard sent" + targetSuffix(target) + note + fallback)
            }.onFailure { handleFailure(it) }
        }
    }

    /** Accepts an offered clipboard: puts it on this phone and tells the computer. */
    fun acceptPendingClipboard(item: PendingClipboard) {
        val active = client ?: return
        val clipboard = getApplication<Application>()
            .getSystemService(android.content.ClipboardManager::class.java)
        clipboard?.setPrimaryClip(
            android.content.ClipData.newPlainText("Omarchy Remote", item.text)
        )
        _state.update { state ->
            state.copy(pendingClipboards = state.pendingClipboards.filterNot { it.id == item.id })
        }
        if (item.local) {
            P2pInbox.take(item.id)
        } else {
            viewModelScope.launch {
                withContext(Dispatchers.IO) {
                    runCatching { active.resolvePendingClipboard(item.id, accept = true) }
                }
            }
        }
        showNotice("Clipboard from " + item.fromName + " pasted")
    }

    /** Declines an offered clipboard; this phone's clipboard is not touched. */
    fun declinePendingClipboard(item: PendingClipboard) {
        val active = client ?: return
        _state.update { state ->
            state.copy(pendingClipboards = state.pendingClipboards.filterNot { it.id == item.id })
        }
        if (item.local) {
            P2pInbox.decline(item.id)
        } else {
            viewModelScope.launch {
                withContext(Dispatchers.IO) {
                    runCatching { active.resolvePendingClipboard(item.id, accept = false) }
                }
            }
        }
    }

    /** Polls the offers other phones are holding for this phone. */
    private suspend fun syncPendingClipboards(active: RemoteClient) {
        val remote = withContext(Dispatchers.IO) {
            runCatching { active.pendingClipboards() }.getOrNull()
        }
        val local = P2pInbox.offers.value
        _state.update { state ->
            val merged = (remote ?: state.pendingClipboards.filterNot { it.local }) + local
            if (state.pendingClipboards == merged) state
            else state.copy(pendingClipboards = merged)
        }
    }

    /**
     * Sends picked documents to the computer, one after another.
     *
     * The picker hands over several at a time, so a multi-selection must not
     * silently collapse to its first file. Uploads run in sequence rather than
     * in parallel: the computer stages each one as it arrives, and sending them
     * one at a time keeps the order the files were picked and never splits the
     * connection between two large transfers.
     */
    fun uploadFiles(uris: List<android.net.Uri>, target: String = "", direct: Boolean = false) {
        if (uris.isEmpty()) return
        val active = client ?: return
        val resolver = getApplication<Application>().contentResolver
        val destination = targetSuffix(target) + (if (direct && target.isNotEmpty()) " directly" else "")
        viewModelScope.launch {
            showNotice(
                if (uris.size == 1) "Sending ${displayName(resolver, uris[0])}$destination…"
                else "Sending ${uris.size} files$destination…"
            )
            var sent = 0
            var failure: Throwable? = null
            for (uri in uris) {
                val name = displayName(resolver, uri)
                val mime = resolver.getType(uri) ?: "application/octet-stream"
                val result = withContext(Dispatchers.IO) {
                    uploadOne(active, resolver, uri, name, mime, target, direct, path = "")
                }
                if (result.isFailure) {
                    // A failed upload (lost connection, expired pairing) would
                    // fail the same way for every remaining file, so stop here
                    // instead of burning through the whole selection.
                    failure = result.exceptionOrNull()
                    break
                }
                sent++
                if (uris.size > 1) showNotice("Sent $sent of ${uris.size}…")
            }
            val error = failure
            when {
                error == null -> showNotice(
                    if (uris.size == 1) "Sent ${displayName(resolver, uris[0])}$destination"
                    else "Sent ${uris.size} files$destination"
                )
                error is PairingExpiredException -> handleFailure(error)
                sent == 0 -> handleFailure(error)
                else -> showNotice("Sent $sent of ${uris.size}: ${error.message ?: "failed"}")
            }
        }
    }

    /**
     * Uploads one file through the computer, or directly to another phone when
     * asked and available. A direct failure falls back to the relay so the
     * file is not lost, and `path` keeps a folder structure on the receiver.
     */
    private fun uploadOne(
        active: RemoteClient,
        resolver: android.content.ContentResolver,
        uri: android.net.Uri,
        name: String,
        mime: String,
        target: String,
        direct: Boolean,
        path: String,
    ): Result<Unit> = runCatching {
        // The server needs a length, so an unknown size is resolved by staging
        // the content in the cache once and streaming from there.
        var length = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        if (length <= 0) length = querySize(resolver, uri)
        val staged = if (length <= 0) stage(resolver, uri) else null
        try {
            val size = staged?.length() ?: length
            val open: () -> java.io.InputStream = {
                if (staged != null) staged.inputStream()
                else resolver.openInputStream(uri) ?: error("Cannot read file")
            }
            var sentDirect = false
            if (direct && target.isNotEmpty()) {
                sentDirect = runCatching {
                    P2pClient.sendFile(active.p2pIntro(target), name, mime, size, path, open)
                }.isSuccess
            }
            if (!sentDirect) active.upload(name, mime, size, target, path, open)
        } finally {
            staged?.delete()
        }
    }

    // --- folders ----------------------------------------------------------

    /** Adds a folder tree to the pending folder batch. */
    fun addPendingFolder(treeUri: android.net.Uri, target: String, direct: Boolean) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { treeRootName(app.contentResolver, treeUri) }
            _state.update { state ->
                val folder = PendingFolder(
                    id = java.util.UUID.randomUUID().toString(),
                    name = name,
                    treeUri = treeUri.toString(),
                )
                state.copy(
                    pendingFolders = state.pendingFolders + folder,
                    folderTarget = target,
                    folderDirect = direct,
                )
            }
        }
    }

    fun removePendingFolder(id: String) {
        _state.update { state ->
            val left = state.pendingFolders.filterNot { it.id == id }
            state.copy(pendingFolders = left)
        }
    }

    fun cancelPendingFolders() {
        _state.update { it.copy(pendingFolders = emptyList(), folderTarget = "", folderDirect = false) }
    }

    private fun treeRootName(resolver: android.content.ContentResolver, treeUri: android.net.Uri): String {
        return runCatching {
            val docId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)
            val docUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            resolver.query(
                docUri,
                arrayOf(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Folder"
    }

    private data class TreeEntry(
        val uri: android.net.Uri,
        val name: String,
        val mime: String,
        val size: Long,
        val path: String,
    )

    /** Walks a picked folder tree, preserving relative paths below its name. */
    private fun walkTree(
        resolver: android.content.ContentResolver,
        treeUri: android.net.Uri,
        rootName: String,
    ): List<TreeEntry> {
        val out = ArrayList<TreeEntry>()
        val authorityUri = treeUri
        fun walk(documentId: String, relative: String, depth: Int) {
            if (depth > 32) return
            val childrenUri = android.provider.DocumentsContract
                .buildChildDocumentsUriUsingTree(authorityUri, documentId)
            val projection = arrayOf(
                android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                android.provider.DocumentsContract.Document.COLUMN_SIZE,
            )
            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(0) ?: continue
                        val name = cursor.getString(1) ?: continue
                        if (name.startsWith(".")) continue
                        val mime = cursor.getString(2) ?: "application/octet-stream"
                        val size = if (cursor.isNull(3)) -1L else cursor.getLong(3)
                        val childRel = if (relative.isEmpty()) name else "$relative/$name"
                        if (mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) {
                            walk(id, childRel, depth + 1)
                        } else {
                            val uri = android.provider.DocumentsContract
                                .buildDocumentUriUsingTree(authorityUri, id)
                            out.add(TreeEntry(uri, name, mime, size, "$rootName/$childRel"))
                        }
                    }
                }
            }
        }
        val rootId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)
        walk(rootId, "", 0)
        return out
    }

    /** Sends every file in every pending folder, keeping folder structure. */
    fun sendPendingFolders() {
        val active = client ?: return
        val current = _state.value
        val folders = current.pendingFolders
        if (folders.isEmpty()) return
        val target = current.folderTarget
        val direct = current.folderDirect
        val app = getApplication<Application>()
        val resolver = app.contentResolver
        val destination = targetSuffix(target) + (if (direct && target.isNotEmpty()) " directly" else "")
        viewModelScope.launch {
            showNotice("Preparing folders$destination…")
            val entries = withContext(Dispatchers.IO) {
                folders.flatMap { folder ->
                    val uri = android.net.Uri.parse(folder.treeUri)
                    walkTree(resolver, uri, folder.name)
                }
            }
            if (entries.isEmpty()) {
                showNotice("The selected folders are empty")
                cancelPendingFolders()
                return@launch
            }
            var sent = 0
            var failure: Throwable? = null
            for (entry in entries) {
                val result = withContext(Dispatchers.IO) {
                    uploadOne(active, resolver, entry.uri, entry.name, entry.mime,
                        target, direct, path = entry.path.substringBeforeLast('/'))
                }
                if (result.isFailure) {
                    failure = result.exceptionOrNull()
                    break
                }
                sent++
                if (sent % 5 == 0 && sent < entries.size) showNotice("Sent $sent of ${entries.size} files…")
            }
            val error = failure
            when {
                error == null -> {
                    showNotice("Sent $sent files from ${folders.size} folder"
                        + (if (folders.size == 1) "" else "s") + destination)
                    cancelPendingFolders()
                }
                error is PairingExpiredException -> handleFailure(error)
                else -> showNotice("Sent $sent of ${entries.size}: ${error.message ?: "failed"}")
            }
        }
    }

    // --- live player video ------------------------------------------------

    /**
     * The media page became visible: ask the computer to stream the playing
     * video. If nothing is playing or the player's window cannot be captured
     * the page keeps showing the artwork; nothing here is an error.
     */
    fun startLive() {
        if (client == null) return
        if (liveWanted) return
        liveWanted = true
        liveJob?.cancel()
        liveJob = viewModelScope.launch {
            val active = client ?: return@launch
            beginLive(active)
        }
    }

    private suspend fun beginLive(active: RemoteClient) {
        if (liveStarting || !liveWanted) return
        liveStarting = true
        liveRequestedAt = android.os.SystemClock.elapsedRealtime()
        val started = withContext(Dispatchers.IO) {
            runCatching { active.liveStart() }.getOrElse { error ->
                if (error is PairingExpiredException) handleFailure(error)
                RemoteClient.LiveStart(false)
            }
        }
        liveStarting = false
        liveRequestedAt = android.os.SystemClock.elapsedRealtime()
        if (!liveWanted) {
            if (started.ok) withContext(Dispatchers.IO) { runCatching { active.liveStop() } }
            return
        }
        if (!started.ok) {
            _state.update {
                it.copy(liveActive = false, livePending = false, livePaused = false,
                    liveWidth = 0, liveHeight = 0, liveAudio = false)
            }
            return
        }
        if (started.pending) {
            // Nothing is captured until the computer's user allows the view.
            _state.update { it.copy(liveActive = false, livePending = true, livePaused = false) }
            return
        }
        _state.update {
            it.copy(
                liveActive = true,
                livePending = false,
                livePaused = false,
                liveWidth = started.width.takeIf { w -> w > 0 } ?: it.liveWidth,
                liveHeight = started.height.takeIf { h -> h > 0 } ?: it.liveHeight,
                liveAudio = started.audio,
            )
        }
        watchAudioRoute()
        startLiveDecoders(active)
    }

    /** Leaving the media page (or backgrounding the app) ends the stream. */
    fun stopLive() {
        val wasWanted = liveWanted
        liveWanted = false
        liveJob?.cancel()
        liveJob = null
        liveStarting = false
        unwatchAudioRoute()
        stopLiveDecoders()
        if (_state.value.liveActive || _state.value.livePending ||
            _state.value.liveWidth > 0) {
            _state.update {
                it.copy(liveActive = false, livePending = false, livePaused = false,
                    liveWidth = 0, liveHeight = 0, liveAudio = false)
            }
        }
        val active = client ?: return
        if (wasWanted) {
            viewModelScope.launch(Dispatchers.IO) { runCatching { active.liveStop() } }
        }
    }

    /** The video SurfaceView's Surface is ready: decode onto it. */
    fun onLiveSurface(surface: android.view.Surface) {
        if (surface === liveSurface) return
        liveSurface = surface
        stopLiveDecoders()
        if (liveWanted && _state.value.liveActive) {
            client?.let { startLiveDecoders(it) }
        }
    }

    /**
     * A SurfaceView's Surface went away. Only the surface that is currently
     * attached ends the decoder: when the video moves between the media page
     * and the fullscreen view, the old view's destroy callback can arrive
     * after the new view's surface is already ready.
     */
    fun onLiveSurfaceLost(surface: android.view.Surface) {
        if (liveSurface !== surface) return
        liveSurface = null
        stopLiveDecoders()
    }

    private fun startLiveDecoders(active: RemoteClient) {
        val surface = liveSurface ?: return
        if (liveVideo != null) return
        val decoder = LiveVideoDecoder(
            client = active,
            surface = surface,
            onHeader = { width, height, hasAudio ->
                viewModelScope.launch {
                    _state.update {
                        it.copy(
                            liveWidth = if (width > 0) width else it.liveWidth,
                            liveHeight = if (height > 0) height else it.liveHeight,
                            liveAudio = hasAudio,
                        )
                    }
                    syncLiveAudio(active)
                }
            },
            onEnded = {
                viewModelScope.launch { onLiveEnded(active) }
            },
        )
        liveVideo = decoder
        decoder.start()
        syncLiveAudio(active)
    }

    /**
     * True when the phone is routing sound to headphones rather than its
     * speaker: wired headset/headphones, Bluetooth A2DP/LE or a USB headset.
     */
    private fun hasHeadphones(): Boolean {
        val manager = getApplication<Application>()
            .getSystemService(android.media.AudioManager::class.java) ?: return false
        return manager.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).any { device ->
            when (device.type) {
                android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
                android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
                android.media.AudioDeviceInfo.TYPE_USB_DEVICE,
                android.media.AudioDeviceInfo.TYPE_BLE_HEADSET,
                android.media.AudioDeviceInfo.TYPE_HEARING_AID -> true
                else -> false
            }
        }
    }

    /** Watches headphone plug/unplug while a live stream is active. */
    private fun watchAudioRoute() {
        if (audioRouteCallback != null) return
        val manager = getApplication<Application>()
            .getSystemService(android.media.AudioManager::class.java) ?: return
        val callback = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>?) {
                client?.let { syncLiveAudio(it) }
            }
            override fun onAudioDevicesRemoved(removed: Array<out android.media.AudioDeviceInfo>?) {
                client?.let { syncLiveAudio(it) }
            }
        }
        audioRouteCallback = callback
        runCatching { manager.registerAudioDeviceCallback(callback, null) }
    }

    private fun unwatchAudioRoute() {
        val callback = audioRouteCallback ?: return
        audioRouteCallback = null
        val manager = getApplication<Application>()
            .getSystemService(android.media.AudioManager::class.java)
        runCatching { manager?.unregisterAudioDeviceCallback(callback) }
    }

    /**
     * Live sound follows the headphones: it plays only while the stream has an
     * audio track, the stream is live, and headphones are connected. Unplugging
     * them stops the phone audio at once instead of blaring it on the speaker.
     */
    private fun syncLiveAudio(active: RemoteClient) {
        val wanted = liveWanted && _state.value.liveActive && _state.value.liveAudio && hasHeadphones()
        if (wanted) {
            if (liveAudioDecoder == null) {
                var decoder: LiveAudioDecoder? = null
                decoder = LiveAudioDecoder(active) {
                    viewModelScope.launch {
                        // The stream was re-opened by the computer (a window
                        // change restarts the capture); reconnect while live.
                        val ended = decoder
                        if (ended != null && liveAudioDecoder === ended) {
                            liveAudioDecoder = null
                            delay(700)
                            val current = _state.value
                            if (liveWanted && current.liveActive && !current.livePaused &&
                                current.liveAudio && hasHeadphones()) {
                                syncLiveAudio(active)
                            }
                        }
                    }
                }
                liveAudioDecoder = decoder
                decoder.start()
            }
        } else {
            stopLiveAudio()
        }
    }

    private fun stopLiveAudio() {
        liveAudioDecoder?.stop()
        liveAudioDecoder = null
    }

    private fun stopLiveDecoders() {
        liveVideo?.stop()
        liveVideo = null
        stopLiveAudio()
    }

    private suspend fun onLiveEnded(active: RemoteClient) {
        if (liveVideo == null && liveAudioDecoder == null) return
        stopLiveDecoders()
        if (!liveWanted) return
        // The computer ended the stream. That may be a real stop (the window
        // closed, the session expired or was ended) or a capture restart for
        // the same approved window (a fullscreen toggle changes the captured
        // region). Wait a moment and reattach if the session is still active;
        // the regular poll clears liveActive/liveWanted when it really ended.
        delay(700)
        val current = _state.value
        if (liveWanted && client === active && current.liveActive && !current.livePaused) {
            startLiveDecoders(active)
        }
    }

    /**
     * Keeps the live state honest against the computer's view: if the computer
     * says a session exists for this phone and no decoder is running, attach to
     * it; if the computer stopped it, drop the decoders and let the artwork
     * show again until the next media page visit.
     */
    private fun syncLive(active: RemoteClient, snapshot: RemoteSnapshot) {
        if (!liveWanted) return
        val current = _state.value
        if (snapshot.liveActive) {
            if (!current.liveActive || current.livePending ||
                current.livePaused != snapshot.livePaused) {
                _state.update {
                    it.copy(
                        liveActive = true,
                        livePending = false,
                        livePaused = snapshot.livePaused,
                        liveWidth = snapshot.liveWidth.takeIf { w -> w > 0 } ?: it.liveWidth,
                        liveHeight = snapshot.liveHeight.takeIf { h -> h > 0 } ?: it.liveHeight,
                        liveAudio = snapshot.liveAudio,
                    )
                }
                watchAudioRoute()
            }
            if (snapshot.livePaused) {
                // The computer paused the capture (window hidden/covered): end
                // the decoders and wait; they restart when the capture resumes.
                if (liveVideo != null || liveAudioDecoder != null) stopLiveDecoders()
            } else if (liveSurface != null && liveVideo == null && !liveStarting) {
                startLiveDecoders(active)
            }
        } else if (snapshot.livePending) {
            liveRequestedAt = android.os.SystemClock.elapsedRealtime()
            if (!current.livePending || current.liveActive || current.livePaused) {
                _state.update {
                    it.copy(liveActive = false, livePending = true, livePaused = false,
                        liveWidth = 0, liveHeight = 0, liveAudio = false)
                }
            }
        } else {
            // Neither pending nor active. The poll snapshot may have been read
            // just before our start request reached the computer, so give that
            // request a moment to show up before treating it as refused.
            val elapsed = android.os.SystemClock.elapsedRealtime() - liveRequestedAt
            if (elapsed < 2_500) return
            if (current.livePending) {
                showNotice("Live view was not approved on the computer")
            } else if (current.liveActive) {
                showNotice("Live view stopped on the computer")
            }
            liveWanted = false
            stopLiveDecoders()
            unwatchAudioRoute()
            _state.update {
                it.copy(liveActive = false, livePending = false, livePaused = false,
                    liveWidth = 0, liveHeight = 0, liveAudio = false)
            }
        }
    }

    // --- game second screen ------------------------------------------------

    /**
     * Tracks whether a fullscreen game is running. While one is, a separate
     * one-second loop samples /api/game for usage, temperatures and FPS so the
     * game dashboard stays live without slowing the main poll.
     */
    private fun syncGame(active: RemoteClient, snapshot: RemoteSnapshot) {
        val previous = _state.value
        if (snapshot.gameActive != previous.gameActive ||
            snapshot.gameTitle != previous.gameTitle ||
            snapshot.gameClass != previous.gameClass
        ) {
            _state.update {
                it.copy(
                    gameActive = snapshot.gameActive,
                    gameTitle = snapshot.gameTitle,
                    gameClass = snapshot.gameClass,
                )
            }
        }
        if (snapshot.gameActive) {
            if (gameStatsJob == null || gameStatsJob?.isActive != true) {
                startGameStatsLoop(active)
            }
        } else {
            gameStatsJob?.cancel()
            gameStatsJob = null
            if (previous.gameStats != null) {
                _state.update { it.copy(gameStats = null) }
            }
        }
    }

    private fun startGameStatsLoop(active: RemoteClient) {
        gameStatsJob?.cancel()
        gameStatsJob = viewModelScope.launch {
            while (isActive && client === active) {
                val stats = withContext(Dispatchers.IO) {
                    runCatching { active.gameStats() }.getOrNull()
                }
                if (stats != null) {
                    _state.update {
                        it.copy(
                            gameActive = stats.gameActive,
                            gameTitle = stats.gameTitle.ifBlank {
                                if (stats.gameActive) it.gameTitle else ""
                            },
                            gameStats = stats,
                        )
                    }
                    if (!stats.gameActive) break
                }
                delay(1000)
            }
        }
    }

    /** Reports battery every few polls and whenever it or charging changes. */
    private suspend fun reportBattery(active: RemoteClient) {
        val force = lastBattery == null || pollTicks % 10 == 0L
        if (!force) return
        val app = getApplication<Application>()
        val manager = app.getSystemService(android.os.BatteryManager::class.java) ?: return
        val level = manager.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (level !in 0..100) return
        val charging = manager.isCharging
        val pair = level to charging
        if (pair == lastBattery) return
        lastBattery = pair
        withContext(Dispatchers.IO) { runCatching { active.reportStatus(level, charging) } }
    }

    /** Starts ringing when the computer asks, once per ring id. */
    private fun syncRing(ringId: String) {
        if (ringId.isNotEmpty()) {
            if (ringId != lastRingId) {
                lastRingId = ringId
                RingService.start(getApplication(), ringId)
            }
        } else {
            lastRingId = ""
        }
    }

    /** Pulls text the computer published and puts it on this phone's clipboard. */
    private suspend fun syncClipboard(active: RemoteClient) {
        val incoming = withContext(Dispatchers.IO) {
            runCatching { active.clipboardOut() }.getOrNull()
        } ?: return
        if (incoming.id == 0L || incoming.id == lastClipboardId || incoming.text.isEmpty()) return
        lastClipboardId = incoming.id
        val clipboard = getApplication<Application>()
            .getSystemService(android.content.ClipboardManager::class.java)
        clipboard?.setPrimaryClip(
            android.content.ClipData.newPlainText("Omarchy Remote", incoming.text)
        )
        showNotice("Clipboard received")
    }

    /**
     * Receives files the computer queued with "Send to phone". A transfer that
     * breaks off keeps its hidden partial file and resumes from the byte it
     * reached (Range), retrying with a growing delay while the file is still
     * queued; the phone never sees a half-written file in Downloads.
     */
    private suspend fun syncOutbox(active: RemoteClient) {
        val items = withContext(Dispatchers.IO) {
            runCatching { active.outbox() }.getOrNull()
        } ?: return
        // Forget retry state for items the computer no longer queues.
        val ids = items.map { it.id }.toSet()
        outboxRetryAt.keys.retainAll(ids)
        outboxFailures.keys.retainAll(ids)
        if (items.isEmpty()) return
        val context = getApplication<Application>()
        val now = android.os.SystemClock.elapsedRealtime()
        for (item in items) {
            val due = outboxRetryAt[item.id]
            if (due != null && now < due) continue
            // A large transfer must not stall the one-second state poll. The
            // in-flight set also prevents launching the same file every poll
            // before its acknowledgement arrives.
            if (!outboxInFlight.add(item.id)) continue
            viewModelScope.launch(Dispatchers.IO) {
                var target: Pair<android.net.Uri, Long>? = null
                try {
                    val pending = DownloadsSaver.pendingTarget(context, item.name)
                    target = pending
                    val existing = pending.second
                    val requested = existing
                    var written = existing
                    runCatching {
                        active.downloadOutbox(item, requested) { input, _length, start ->
                            written = DownloadsSaver.writeAtOffset(context, pending.first, start, existing, input)
                        }
                        if (item.size > 0 && written < item.size) {
                            throw IllegalStateException("Transfer incomplete (${written}/${item.size})")
                        }
                        DownloadsSaver.finishPending(context, pending.first)
                        item.name
                    }.onSuccess { name ->
                        outboxRetryAt.remove(item.id)
                        outboxFailures.remove(item.id)
                        // The file is on disk now, so tell the user even if the
                        // app is in the background. A failed ack only means the
                        // computer will offer the file again on the next poll.
                        TransferNotifier.received(context, name)
                        showNotice("Received $name")
                        runCatching { active.ackOutbox(item.id) }
                    }.onFailure { error ->
                        val message = error.message ?: "connection lost"
                        if (message.contains("changed", ignoreCase = true)) {
                            // The queued file changed on the computer: the old
                            // partial bytes are useless, start over next time.
                            target?.let { DownloadsSaver.discardPending(context, it.first) }
                            outboxFailures[item.id] = 0
                            outboxRetryAt[item.id] = android.os.SystemClock.elapsedRealtime() + 1_500L
                        } else {
                            val attempts = (outboxFailures[item.id] ?: 0) + 1
                            outboxFailures[item.id] = attempts
                            val delayMs = minOf(60_000L, 2_000L shl minOf(attempts, 5))
                            outboxRetryAt[item.id] = android.os.SystemClock.elapsedRealtime() + delayMs
                            val progress = if (item.size > 0) {
                                "${written * 100 / item.size}% saved, resuming"
                            } else "resuming"
                            TransferNotifier.retrying(context, item.name, progress)
                            showNotice("Will retry ${item.name} ($progress)")
                        }
                    }
                } catch (error: Throwable) {
                    // Could not even create the partial file (storage full,
                    // permission): retry later, report why.
                    outboxRetryAt[item.id] = android.os.SystemClock.elapsedRealtime() + 30_000L
                    TransferNotifier.failed(context, item.name, error.message ?: "cannot save file")
                    showNotice(error.message ?: "Receive failed")
                } finally {
                    outboxInFlight.remove(item.id)
                }
            }
        }
    }

    private fun displayName(resolver: android.content.ContentResolver, uri: android.net.Uri): String {
        return try {
            resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (index >= 0) cursor.getString(index) else null
                    } else null
                }
        } catch (error: Exception) {
            null
        } ?: "file"
    }

    private fun querySize(resolver: android.content.ContentResolver, uri: android.net.Uri): Long {
        return try {
            resolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                        if (index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else -1L
                    } else -1L
                } ?: -1L
        } catch (error: Exception) {
            -1L
        }
    }

    private fun stage(
        resolver: android.content.ContentResolver,
        uri: android.net.Uri,
    ): java.io.File? {
        val dir = getApplication<Application>().cacheDir
        val file = java.io.File.createTempFile("upload-", ".bin", dir)
        return try {
            resolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output, 65536) }
            } ?: run { file.delete(); null }
            file
        } catch (error: Exception) {
            file.delete()
            null
        }
    }

    private fun mimeFor(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    /** Executes replies and read-marks the computer asked for. */
    private suspend fun applyNotifyActions(active: RemoteClient) {
        val actions = withContext(Dispatchers.IO) {
            runCatching { active.actions() }.getOrNull()
        } ?: return
        if (actions.isEmpty()) return
        val bridge = NotificationBridge.get()
        for (action in actions) {
            when (action.kind) {
                "reply" -> bridge?.reply(action.key, action.text)
                "read" -> bridge?.markRead(action.key)
                "invoke" -> bridge?.invoke(action.key, action.text)
            }
        }
        if (actions.any { it.kind == "reply" }) showNotice("Reply sent")
        if (actions.any { it.kind == "invoke" }) showNotice("Call action sent")
    }

    fun seekTo(positionMs: Long) = command { it.seekTo(positionMs) }

    /** Locks the computer or drives presentation mode (the state comes back
     *  through the regular poll). */
    fun present(action: String, value: Boolean? = null) {
        val active = client ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { active.present(action, value) } }
            result.onSuccess { state ->
                _state.update { it.copy(presentation = state) }
                when (action) {
                    "lock" -> showNotice("Computer locked")
                    "next", "prev" -> Unit
                    "on" -> showNotice("Presentation mode on")
                    "off" -> showNotice("Presentation mode off")
                }
            }.onFailure { error ->
                showNotice(error.message ?: "Could not do that")
            }
        }
    }

    /** Asks the computer to capture its screen; the picture is saved on the
     *  computer and sent to this phone through the outbox. */
    fun takeScreenshot() {
        val active = client ?: return
        if (_state.value.screenshotBusy) return
        _state.update { it.copy(screenshotBusy = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { active.takeScreenshot() } }
            _state.update { it.copy(screenshotBusy = false) }
            result.onSuccess { name ->
                showNotice("Screenshot saved: $name", longer = true)
            }.onFailure { error ->
                showNotice(error.message ?: "Could not take a screenshot", longer = true)
            }
        }
    }

    /** Removes one forwarded desktop notification from the phone. */
    fun dismissDesktopNotification(id: String) {
        val active = client ?: return
        _state.update { current ->
            current.copy(desktopNotifications = current.desktopNotifications.filterNot { it.id == id })
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { active.dismissDesktopNotification(id) }
            }
        }
    }

    /** Asks the computer to save the last seconds of the running game. */
    fun saveGameClip() {
        val active = client ?: return
        if (_state.value.clipSaving) return
        _state.update { it.copy(clipSaving = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { active.saveGameClip() }
            }
            _state.update { it.copy(clipSaving = false) }
            result.onSuccess { name ->
                // The game screen shows this notice too, so a tap on the clip
                // button has a visible answer without leaving the dashboard.
                showNotice("Clip saved: $name", longer = true)
            }.onFailure { error ->
                showNotice(error.message ?: "Could not save the clip", longer = true)
            }
        }
    }

    fun runCommand(command: String, onDone: (String?) -> Unit = {}) {
        val active = client ?: return
        pointerScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { active.runCommand(command) } }
            result.onSuccess { onDone(null) }
            result.onFailure { error ->
                onDone(RequestFailure.friendlyMessage(error.message ?: "Could not send the command"))
            }
        }
    }

    fun loadShortcuts(onDone: (List<Shortcut>) -> Unit = {}) {
        val active = client ?: return
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                runCatching { active.shortcuts() }.getOrNull().orEmpty()
            }
            onDone(items)
        }
    }

    fun runShortcut(id: Int) {
        val active = client ?: return
        pointerScope.launch {
            withContext(Dispatchers.IO) { runCatching { active.runShortcut(id) } }
        }
    }

    /** The computer's bar widgets for the phone's Bar page. */
    /** OBS Studio state for the OBS page (polled while the page is open). */
    fun loadObs(onDone: (JSONObject?) -> Unit) {
        val active = client ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { active.obsState() } }
            onDone(result.getOrNull())
        }
    }

    /** Runs one OBS action; a refusal is shown as a notice and the fresh state returned. */
    fun obsAction(payload: JSONObject, onDone: (JSONObject?) -> Unit = {}) {
        val active = client ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { active.obsAction(payload) } }
            result.onFailure { error ->
                val message = RequestFailure.friendlyMessage(error.message ?: "Could not do that")
                showNotice(message, longer = message.contains("omarchy-remote perms"))
            }
            val reply = result.getOrNull()
            val error = reply?.optString("error", "").orEmpty()
            if (error.isNotBlank()) {
                val message = RequestFailure.friendlyMessage(error)
                showNotice(message, longer = message.contains("omarchy-remote perms"))
            }
            onDone(reply)
        }
    }

    fun loadBar(onDone: (List<BarItem>) -> Unit = {}) {
        val active = client ?: return
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                runCatching { active.barItems() }.getOrNull().orEmpty()
            }
            onDone(items)
        }
    }

    /** Detail data of one bar widget. */
    fun loadBarDetail(id: String, onDone: (JSONObject?) -> Unit) {
        val active = client ?: return
        viewModelScope.launch {
            val detail = withContext(Dispatchers.IO) {
                runCatching { active.barDetail(id) }.getOrNull()
            }
            onDone(detail)
        }
    }

    /** Icons of the Apps page, fetched once per app and kept for the session. */
    private val barIconCache = ConcurrentHashMap<String, Any>()

    /** Loads an application icon (null when the computer has none). */
    fun loadBarIcon(id: String, onDone: (Bitmap?) -> Unit) {
        loadIconCached("app:" + id, onDone) { active -> active.barIcon(id) }
    }

    /** Loads the icon of an open window's application (by window class). */
    fun loadWindowIcon(windowClass: String, onDone: (Bitmap?) -> Unit) {
        if (windowClass.isBlank()) { onDone(null); return }
        loadIconCached("win:" + windowClass, onDone) { active -> active.windowIcon(windowClass) }
    }

    private fun loadIconCached(key: String, onDone: (Bitmap?) -> Unit, fetch: (RemoteClient) -> ByteArray?) {
        val cached = barIconCache[key]
        when {
            cached is Bitmap -> { onDone(cached); return }
            cached === NO_ICON -> { onDone(null); return }
        }
        val active = client ?: return
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = fetch(active) ?: return@runCatching null
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
            }
            barIconCache[key] = bitmap ?: NO_ICON
            onDone(bitmap)
        }
    }

    /** Runs a bar widget action; [onDone] receives the fresh detail if any.
     *  A refusal (missing permission, unknown widget) is shown as a notice. */
    fun barAction(id: String, payload: JSONObject, onDone: (JSONObject?) -> Unit = {}) {
        val active = client ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { active.barAction(id, payload) } }
            result.onFailure { error ->
                val message = RequestFailure.friendlyMessage(error.message ?: "Could not do that")
                showNotice(message, longer = message.contains("omarchy-remote perms"))
            }
            onDone(result.getOrNull())
        }
    }

    fun pointerMove(x: Float, y: Float) {
        pointerEvents.trySend(PointerEvent.Move(x, y))
    }

    /** Sends one keystroke's worth of text; a single consumer preserves order. */
    fun typeText(text: String) {
        typingEvents.trySend(TypedEvent.Text(text))
    }

    fun typeKey(key: String) {
        typingEvents.trySend(TypedEvent.Key(key))
    }

    /** A key with modifiers, e.g. ctrl+Tab for switching browser tabs. */
    fun typeChord(mods: List<String>, key: String) {
        typingEvents.trySend(TypedEvent.Chord(mods, key))
    }

    fun pointerClick(button: String) {
        pointerEvents.trySend(PointerEvent.Click(button))
    }

    /** One notch of wheel; positive scrolls down. */
    fun pointerScroll(ticks: Int) {
        if (ticks != 0) pointerEvents.trySend(PointerEvent.Scroll(ticks))
    }

    fun selectPlayer(id: String) {
        val active = client ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { active.selectPlayer(id) } }
            refresh()
        }
    }

    fun setNotificationsMuted(muted: Boolean) {
        val active = client ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { active.muteNotifications(muted) } }
            _state.update { it.copy(notificationsMuted = muted) }
        }
    }

    /** Ends the session on both sides and forgets the pairing. */
    fun disconnect(onDone: () -> Unit) {
        val active = client
        polling?.cancel()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { active?.disconnect() } }
            polling?.cancel()
            onDone()
        }
    }

    private fun handleFailure(error: Throwable) {
        if (error is PairingExpiredException) {
            _state.update { it.copy(pairingExpired = true, connected = false) }
            polling?.cancel()
        } else {
            showNotice(error.message ?: "Failed")
        }
    }

    private fun showNotice(message: String, longer: Boolean = false) {
        _state.update { it.copy(notice = message) }
        noticeJob?.cancel()
        noticeJob = viewModelScope.launch {
            delay(if (longer) 4200 else 2600)
            _state.update { it.copy(notice = null) }
        }
    }

    private fun command(block: (RemoteClient) -> Unit) {
        val active = client ?: return
        viewModelScope.launch {
            // Several controls can be used before the first one finishes. A
            // plain boolean let the first completion clear "busy" while another
            // request was still running.
            if (commandsInFlight.incrementAndGet() == 1) {
                _state.update { it.copy(busy = true) }
            }
            try {
                val result = withContext(Dispatchers.IO) { runCatching { block(active) } }
                result.onFailure { error ->
                    if (error is PairingExpiredException) {
                        _state.update { it.copy(pairingExpired = true, connected = false) }
                        polling?.cancel()
                    } else {
                        _state.update { it.copy(error = error.message ?: "Command failed") }
                    }
                }
                if (result.isSuccess) refresh()
            } finally {
                if (commandsInFlight.decrementAndGet() == 0) {
                    _state.update { it.copy(busy = false) }
                }
            }
        }
    }
}
