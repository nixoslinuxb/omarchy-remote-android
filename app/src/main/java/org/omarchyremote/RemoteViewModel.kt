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
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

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
    private val outboxInFlight = Collections.newSetFromMap(
        ConcurrentHashMap<String, Boolean>()
    )
    private var artworkKey: String? = null
    private var lastClipboardId: Long = 0
    private var mirrorControlReported: Boolean? = null
    private var consecutiveFailures = 0
    private var refusedFailures = 0
    private val commandsInFlight = AtomicInteger(0)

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
        outboxInFlight.clear()
        _state.value = RemoteUiState()
        pointerEvents = Channel(Channel.UNLIMITED)
        typingEvents = Channel(Channel.UNLIMITED)
        startConsumers()
        startPolling()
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
                    mirrorActive = MirrorService.streaming,
                    mirrorActiveSource = MirrorService.streamingSource,
                    mirrorControlOff = snapshot.mirrorRequested && !MirrorInput.available(),
                    devices = snapshot.devices,
                    deviceId = snapshot.deviceId,
                )
            }
            // Closing the window on the computer must stop the capture here too,
            // instead of leaving the phone encoding into a socket nobody reads.
            if (!snapshot.mirrorRequested && MirrorService.streaming) {
                MirrorService.stop(getApplication())
            }
            loadArtwork(snapshot.player)
            reportMirrorControl(active)
            syncClipboard(active)
            syncPendingClipboards(active)
            syncOutbox(active)
            applyNotifyActions(active)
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
    private suspend fun reportMirrorControl(active: RemoteClient) {
        val available = MirrorInput.available()
        if (available == mirrorControlReported) return
        mirrorControlReported = available
        withContext(Dispatchers.IO) { runCatching { active.reportMirrorControl(available) } }
    }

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

    fun sendClipboard(text: String, target: String = "") {
        if (text.isBlank()) {
            showNotice("Clipboard is empty")
            return
        }
        val active = client ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { active.clipboard(text, target) }
            }
            result.onSuccess {
                // Sharing with another phone goes through the recipient's
                // consent: it only reaches their clipboard once accepted.
                val waiting = if (target.isNotEmpty()) " — waiting for approval" else ""
                showNotice("Clipboard sent" + targetSuffix(target) + waiting)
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
        showNotice("Clipboard from " + item.fromName + " pasted")
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { active.resolvePendingClipboard(item.id, accept = true) }
            }
        }
    }

    /** Declines an offered clipboard; this phone's clipboard is not touched. */
    fun declinePendingClipboard(item: PendingClipboard) {
        val active = client ?: return
        _state.update { state ->
            state.copy(pendingClipboards = state.pendingClipboards.filterNot { it.id == item.id })
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { active.resolvePendingClipboard(item.id, accept = false) }
            }
        }
    }

    /** Polls the offers other phones are holding for this phone. */
    private suspend fun syncPendingClipboards(active: RemoteClient) {
        val offers = withContext(Dispatchers.IO) {
            runCatching { active.pendingClipboards() }.getOrNull()
        } ?: return
        _state.update { state ->
            if (state.pendingClipboards == offers) state
            else state.copy(pendingClipboards = offers)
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
    fun uploadFiles(uris: List<android.net.Uri>, target: String = "") {
        if (uris.isEmpty()) return
        val active = client ?: return
        val resolver = getApplication<Application>().contentResolver
        val destination = targetSuffix(target)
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
                    runCatching {
                        // The server needs a length, so an unknown size is resolved by
                        // staging the content in the cache once and streaming from there.
                        var length = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                        if (length <= 0) {
                            length = querySize(resolver, uri)
                        }
                        val staged = if (length <= 0) stage(resolver, uri) else null
                        try {
                            val size = staged?.length() ?: length
                            active.upload(name, mime, size, target) {
                                if (staged != null) staged.inputStream()
                                else resolver.openInputStream(uri) ?: error("Cannot read file")
                            }
                        } finally {
                            staged?.delete()
                        }
                        name
                    }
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

    /** Receives files the computer queued with "Send to phone". */
    private suspend fun syncOutbox(active: RemoteClient) {
        val items = withContext(Dispatchers.IO) {
            runCatching { active.outbox() }.getOrNull()
        } ?: return
        if (items.isEmpty()) return
        val context = getApplication<Application>()
        for (item in items) {
            // A large transfer must not stall the one-second state poll. The
            // in-flight set also prevents launching the same file every poll
            // before its acknowledgement arrives.
            if (!outboxInFlight.add(item.id)) continue
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    runCatching {
                        saveToDownloads(context, item) { sink -> active.downloadOutbox(item, sink) }
                        item.name
                    }.onSuccess { name ->
                        // The file is on disk now, so tell the user even if the
                        // app is in the background. A failed ack only means the
                        // computer will offer the file again on the next poll.
                        TransferNotifier.received(context, name)
                        showNotice("Received $name")
                        runCatching { active.ackOutbox(item.id) }
                    }.onFailure { error ->
                        TransferNotifier.failed(
                            context,
                            item.name,
                            error.message ?: "transfer failed",
                        )
                        showNotice(error.message ?: "Receive failed")
                    }
                } finally {
                    outboxInFlight.remove(item.id)
                }
            }
        }
    }

    private fun saveToDownloads(
        context: Application,
        item: OutboxItem,
        fetch: (sink: (java.io.InputStream, Long) -> Unit) -> Unit,
    ) {
        val resolver = context.contentResolver
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, item.name)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mimeFor(item.name))
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                android.os.Environment.DIRECTORY_DOWNLOADS + "/OmarchyRemote")
            put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("Cannot create file")
        try {
            fetch { input, _ ->
                resolver.openOutputStream(uri)?.use { output ->
                    input.copyTo(output, 65536)
                } ?: error("Cannot open output")
            }
            values.clear()
            values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (error: Throwable) {
            resolver.delete(uri, null, null)
            throw error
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
            }
        }
        if (actions.any { it.kind == "reply" }) showNotice("Reply sent")
    }

    fun seekTo(positionMs: Long) = command { it.seekTo(positionMs) }

    fun runCommand(command: String) {
        val active = client ?: return
        pointerScope.launch {
            withContext(Dispatchers.IO) { runCatching { active.runCommand(command) } }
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

    private fun showNotice(message: String) {
        _state.update { it.copy(notice = message) }
        noticeJob?.cancel()
        noticeJob = viewModelScope.launch {
            delay(2600)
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
