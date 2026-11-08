package dev.yhcramo.omarchyremote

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
)

class RemoteViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(RemoteUiState())
    val state: StateFlow<RemoteUiState> = _state.asStateFlow()

    private var client: RemoteClient? = null
    private var polling: Job? = null
    private var noticeJob: Job? = null
    private var artworkKey: String? = null

    companion object {
        private const val MAX_UPLOAD = 512L * 1024 * 1024
    }

    fun attach(pairing: Pairing) {
        client = RemoteClient(pairing)
        artworkKey = null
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
            _state.update {
                it.copy(
                    connected = true,
                    pairingExpired = false,
                    error = null,
                    player = snapshot.player,
                    volume = snapshot.volume,
                    muted = snapshot.muted,
                )
            }
            loadArtwork(snapshot.player)
        }.onFailure { error ->
            if (error is PairingExpiredException) {
                _state.update { it.copy(pairingExpired = true, connected = false) }
                polling?.cancel()
            } else {
                _state.update {
                    it.copy(connected = false, error = error.message ?: "Connection lost")
                }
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
            showNotice("Sending…")
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Cannot read file")
                    if (bytes.size > MAX_UPLOAD) error("File is larger than 512 MB")
                    active.upload(name, mime, bytes)
                    name
                }
            }
            result.onSuccess { showNotice("Sent $it") }
                .onFailure { handleFailure(it) }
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
