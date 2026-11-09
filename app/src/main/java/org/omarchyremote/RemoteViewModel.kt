package org.omarchyremote

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
)

class RemoteViewModel(application: Application) : AndroidViewModel(application) {

    private companion object {
        /** Three missed polls in a row (~3 s) means the service is not running. */
        const val UNPAIR_AFTER_FAILURES = 3
    }

    private val _state = MutableStateFlow(RemoteUiState())
    val state: StateFlow<RemoteUiState> = _state.asStateFlow()

    private var client: RemoteClient? = null
    private var polling: Job? = null
    private var noticeJob: Job? = null
    private var artworkKey: String? = null
    private var lastClipboardId: Long = 0
    private var consecutiveFailures = 0

    /** Pointer traffic is high-frequency and must never queue behind polling. */
    private val pointerScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
    )

    fun attach(pairing: Pairing) {
        client = RemoteClient(pairing)
        artworkKey = null
        consecutiveFailures = 0
        _state.value = RemoteUiState()
        startPolling()
    }

    fun detach() {
        polling?.cancel()
        polling = null
        client = null
        _state.value = RemoteUiState()
    }

    private fun startPolling() {
        polling?.cancel()
        polling = viewModelScope.launch {
            while (isActive) {
                refresh()
                delay(1000)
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
                )
            }
            loadArtwork(snapshot.player)
            syncClipboard(active)
            syncOutbox(active)
            applyNotifyActions(active)
        }.onFailure { error ->
            if (error is PairingExpiredException) {
                _state.update { it.copy(pairingExpired = true, connected = false) }
                polling?.cancel()
            } else {
                consecutiveFailures++
                val gone = consecutiveFailures >= UNPAIR_AFTER_FAILURES
                _state.update {
                    it.copy(
                        connected = false,
                        error = error.message ?: "Connection lost",
                        connectionLost = gone,
                    )
                }
                if (gone) polling?.cancel()
            }
        }
    }

    private suspend fun loadArtwork(player: PlayerState?) {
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
        val bitmap = withContext(Dispatchers.IO) { runCatching { active.artwork() }.getOrNull() }
        _state.update { it.copy(artwork = bitmap) }
    }

    fun media(action: String, seconds: Int? = null) = command {
        it.media(action, seconds)
    }

    fun volume(action: String, value: Int? = null) = command {
        it.volume(action, value)
    }

    fun sendClipboard(text: String) {
        if (text.isBlank()) {
            showNotice("Clipboard is empty")
            return
        }
        val active = client ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { active.clipboard(text) } }
            result.onSuccess { showNotice("Clipboard sent") }
                .onFailure { handleFailure(it) }
        }
    }

    fun uploadFile(uri: android.net.Uri, name: String, mime: String) {
        val active = client ?: return
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch {
            showNotice("Sending $name…")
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
                        active.upload(name, mime, size) {
                            if (staged != null) staged.inputStream()
                            else resolver.openInputStream(uri) ?: error("Cannot read file")
                        }
                    } finally {
                        staged?.delete()
                    }
                    name
                }
            }
            result.onSuccess { showNotice("Sent $it") }
                .onFailure { handleFailure(it) }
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
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    saveToDownloads(context, item) { sink -> active.downloadOutbox(item, sink) }
                    active.ackOutbox(item.id)
                    item.name
                }
            }
            result.onSuccess { showNotice("Received $it") }
                .onFailure { showNotice(it.message ?: "Receive failed") }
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
        val active = client ?: return
        pointerScope.launch { withContext(Dispatchers.IO) { runCatching { active.pointerMove(x, y) } } }
    }

    /** Sends one keystroke's worth of text; ordering matters, so it is serialized. */
    fun typeText(text: String) {
        val active = client ?: return
        pointerScope.launch { withContext(Dispatchers.IO) { runCatching { active.typeText(text) } } }
    }

    fun typeKey(key: String) {
        val active = client ?: return
        pointerScope.launch { withContext(Dispatchers.IO) { runCatching { active.typeKey(key) } } }
    }

    fun pointerClick(button: String) {
        val active = client ?: return
        pointerScope.launch { withContext(Dispatchers.IO) { runCatching { active.pointerClick(button) } } }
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
            _state.update { it.copy(busy = true) }
            val result = withContext(Dispatchers.IO) { runCatching { block(active) } }
            result.onFailure { error ->
                if (error is PairingExpiredException) {
                    _state.update { it.copy(pairingExpired = true, connected = false) }
                    polling?.cancel()
                } else {
                    _state.update { it.copy(error = error.message ?: "Command failed") }
                }
            }
            _state.update { it.copy(busy = false) }
            if (result.isSuccess) refresh()
        }
    }
}
