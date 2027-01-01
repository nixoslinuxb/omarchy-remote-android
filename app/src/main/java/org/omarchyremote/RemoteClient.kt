package org.omarchyremote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.source
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * What the QR code gives us before pairing: the computer's address, the
 * certificate to pin, and the one-time key that buys this phone its own token.
 */
data class PairingRequest(
    val host: String,
    val port: Int,
    val key: String,
    val fingerprint: String,
) {
    val baseUrl: String get() = "https://$host:$port"
}

/** A paired computer: where it is, how to reach it, and which certificate to trust. */
data class Pairing(
    val host: String,
    val port: Int,
    val token: String,
    val fingerprint: String,
    /** This phone's id on the computer; the token belongs to it. */
    val deviceId: String = "",
    /** Human name the computer knows this phone by. */
    val deviceName: String = "",
) {
    val baseUrl: String get() = "https://$host:$port"

    companion object {
        /**
         * Parses the payload the computer encodes in its QR code:
         *   https://192.168.1.177:8765/#p=<pairing key>&f=<SHA-256 fingerprint>
         *
         * The key is not an API token: it is traded for this phone's own token in
         * [pair], which is what lets the computer tell several phones apart.
         */
        fun fromQr(payload: String): PairingRequest? {
            val trimmed = payload.trim()
            if (!trimmed.startsWith("https://")) return null

            val withoutScheme = trimmed.removePrefix("https://")
            val hashIndex = withoutScheme.indexOf('#')
            val authority = (if (hashIndex >= 0) withoutScheme.substring(0, hashIndex) else withoutScheme)
                .trimEnd('/')
            val fragment = if (hashIndex >= 0) withoutScheme.substring(hashIndex + 1) else ""

            val hostPort = authority.substringBefore('/')
            val host = hostPort.substringBefore(':')
            val port = hostPort.substringAfter(':', "8765").toIntOrNull() ?: return null
            if (host.isBlank() || host.any { it.isWhitespace() }) return null
            if (port !in 1..65535) return null

            var pairingKey = ""
            var fingerprint = ""
            for (part in fragment.split('&')) {
                val name = part.substringBefore('=', "")
                val value = part.substringAfter('=', "")
                when (name) {
                    "p" -> pairingKey = value
                    "t" -> pairingKey = value   // older QR format
                    "f" -> fingerprint = value
                }
            }
            if (pairingKey.isBlank() || fingerprint.isBlank()) return null

            return PairingRequest(host, port, pairingKey, normalizeFingerprint(fingerprint))
        }

        private fun normalizeFingerprint(value: String): String =
            value.replace(":", "").replace(" ", "").uppercase()
    }
}

/** What the computer reports about the current player. */
data class PlayerState(
    val title: String,
    val artist: String,
    val album: String,
    val status: String,
    val hasArt: Boolean,
    val canNext: Boolean,
    val canPrevious: Boolean,
    val positionMs: Long = 0,
    val lengthMs: Long = 0,
    val canSeek: Boolean = false,
) {
    val isPlaying: Boolean get() = status.equals("Playing", ignoreCase = true)
    val hasTrack: Boolean get() = title.isNotBlank()
}

data class Shortcut(val id: Int, val keys: String, val description: String)

/** One widget on the computer's bar, as the phone's Bar page lists it. */
data class BarItem(val id: String, val title: String, val icon: String, val status: String)

data class ClipboardOut(val id: Long, val text: String)

data class OutboxItem(val id: String, val name: String, val size: Long)

data class PlayerChoice(
    val id: String,
    val label: String,
    val title: String,
    val artist: String,
    val status: String,
    val selected: Boolean,
)

data class PhoneNotification(
    val key: String,
    val app: String,
    val title: String,
    val text: String,
    /** The notification exposes a text Reply action. */
    val canReply: Boolean = false,
    /** The notification exposes a Mark-as-read / Mark-as-seen action. */
    val canRead: Boolean = false,
    /** An incoming call: [actions] are the notification's own button labels. */
    val call: Boolean = false,
    val actions: List<String> = emptyList(),
)

/** A notification shown on the computer, forwarded to the phone. */
data class DesktopNotification(
    val id: String,
    val app: String,
    val title: String,
    val text: String,
    val time: Long = 0,
)

/** Lock / presentation controls available on the phone. */
data class PresentationState(
    val active: Boolean = false,
    val black: Boolean = false,
    val laser: Boolean = false,
)

/** One point of the game second screen's history graph. */
data class GameSample(
    val t: Long,
    val fps: Float?,
    val cpu: Float?,
    val cpuTemp: Float?,
    val gpu: Float?,
    val gpuTemp: Float?,
)

/** Clipboard text another phone wants to put on this phone; needs consent. */
data class PendingClipboard(
    val id: String,
    val from: String,
    val fromName: String,
    val text: String,
    /** True when it arrived over a direct phone-to-phone connection. */
    val local: Boolean = false,
)

/** Another phone paired to the same computer, as the computer lists it. */
data class DeviceChoice(
    val id: String,
    val name: String,
    /** Talking to the computer right now; only these can receive a share. */
    val online: Boolean,
    /** Reachable directly for phone-to-phone sharing (P2P listener up). */
    val p2p: Boolean = false,
)

/** TLS material the computer issues for this phone's direct sharing listener. */
data class P2pCredentials(
    val certPem: String,
    val keyPem: String,
    val fingerprint: String,
)

/** Everything needed to reach another phone directly, from the computer. */
data class P2pIntro(
    val host: String,
    val port: Int,
    val fingerprint: String,
    val token: String,
)

/** Who a direct-share token was issued to, as the computer tells the receiver. */
data class P2pIdentity(
    val from: String,
    val fromName: String,
)

data class NotifyAction(
    val kind: String,
    val key: String,
    val text: String,
)

data class RemoteSnapshot(
    val player: PlayerState?,
    val volume: Int,
    val muted: Boolean,
    val players: List<PlayerChoice> = emptyList(),
    val notifications: List<PhoneNotification> = emptyList(),
    val notificationsMuted: Boolean = false,
    val disconnected: Boolean = false,
    /** The computer opted in to OBS control (omarchy-remote obs on). */
    val obsEnabled: Boolean = false,
    /** The computer opened its mirror window and wants this screen. */
    val mirrorRequested: Boolean = false,
    val mirrorSource: String = "screen",
    val mirrorFps: Int = 0,
    val mirrorBitrate: Int = 0,
    /** Requested video codec: "auto", "hevc", "h264" or "av1". */
    val mirrorCodec: String = "auto",
    /** Fast input (UHID helper): enabled by the computer, port and one-time token. */
    val mirrorFastEnabled: Boolean = false,
    val mirrorFastPort: Int = 0,
    val mirrorFastToken: String = "",
    val mirrorFastReady: Boolean = false,
    /** What the computer believes about this phone's accessibility service. */
    val mirrorControl: Boolean = false,
    /** Paired devices the computer knows about, this phone included. */
    val devices: List<DeviceChoice> = emptyList(),
    /** This phone's own id on the computer. */
    val deviceId: String = "",
    /** Set while the computer is asking this phone to ring. */
    val ringId: String = "",
    /** The computer is streaming the player's live video to this phone. */
    val liveActive: Boolean = false,
    /** Video geometry of the live stream, for sizing the video surface. */
    val liveWidth: Int = 0,
    val liveHeight: Int = 0,
    /** The live stream carries the player's audio track too. */
    val liveAudio: Boolean = false,
    /** This phone asked for the live view and the computer is waiting for its
     *  user to allow it. */
    val livePending: Boolean = false,
    /** The stream is subscribed but paused: the approved window is hidden or
     *  covered on the computer, so nothing is being captured right now. */
    val livePaused: Boolean = false,
    /** A fullscreen game is running on the computer. */
    val gameActive: Boolean = false,
    val gameTitle: String = "",
    val gameClass: String = "",
    /** Lock / presentation state. */
    val presentation: PresentationState = PresentationState(),
    /** Recent notifications from the computer. */
    val desktopNotifications: List<DesktopNotification> = emptyList(),
    /** What this phone may do on the computer (terminal, system_update, ...). */
    val permissions: Map<String, Boolean> = emptyMap(),
)

/** One sample of the computer's health, shown on the game second screen. */
/** OBS live state shown as a LIVE/REC chip on the game second screen. */
data class ObsStatus(
    val streaming: Boolean = false,
    val streamDuration: Long = 0,
    val recording: Boolean = false,
    val recordPaused: Boolean = false,
    val recordDuration: Long = 0,
)

data class GameStats(
    val gameActive: Boolean = false,
    val gameTitle: String = "",
    val cpuPercent: Float = 0f,
    val cpuTemp: Float? = null,
    val gpuPercent: Float? = null,
    val gpuTemp: Float? = null,
    val ramPercent: Float = 0f,
    val ramUsedGb: Float = 0f,
    val ramTotalGb: Float = 0f,
    val diskPercent: Float = 0f,
    val diskUsedGb: Float = 0f,
    val diskTotalGb: Float = 0f,
    val diskTemp: Float? = null,
    val fps: Float? = null,
    /** rusthud is installed, so FPS can arrive once the game renders frames. */
    val fpsReady: Boolean = false,
    /** gpu-screen-recorder can save a replay-buffer clip. */
    val clipReady: Boolean = false,
    val clipSeconds: Int = 30,
    /** Recent samples (about 90 s) for the FPS / temperature graph. */
    val history: List<GameSample> = emptyList(),
    /** OBS streaming/recording state, when this phone may control OBS. */
    val obs: ObsStatus? = null,
)

/** Any failure that should send the user back to pairing. */
class PairingExpiredException(message: String) : Exception(message)

/** Result of the unauthenticated /health probe. */
enum class Reachability { UP, DOWN, UNREACHABLE }

class RemoteClient(private val pairing: Pairing) {

    private val client: OkHttpClient = buildClient(pairing.fingerprint)

    /**
     * The same pinned client, without read/write timeouts: the mirror holds two
     * requests open for as long as the window is up.
     */
    val streamingClient: OkHttpClient = client.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(0, TimeUnit.MILLISECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private fun buildClient(expectedFingerprint: String): OkHttpClient =
        pinnedClient(expectedFingerprint)

    fun snapshot(): RemoteSnapshot {
        val body = get("/api/state")
        val root = JSONObject(body)
        val media = root.optJSONObject("media")
        val playerJson = media?.optJSONObject("player")
        val player = if (playerJson == null) null else PlayerState(
            title = playerJson.optString("title", ""),
            artist = playerJson.optString("artist", ""),
            album = playerJson.optString("album", ""),
            status = playerJson.optString("status", "Stopped"),
            hasArt = playerJson.optBoolean("hasArt", false),
            canNext = playerJson.optBoolean("canNext", false),
            canPrevious = playerJson.optBoolean("canPrev", false),
            positionMs = playerJson.optLong("position", 0) / 1000,
            lengthMs = playerJson.optLong("length", 0) / 1000,
            canSeek = playerJson.optBoolean("canSeek", false),
        )
        val volumeJson = root.optJSONObject("volume")

        val players = ArrayList<PlayerChoice>()
        media?.optJSONArray("players")?.let { array ->
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                val id = entry.optString("id", "")
                if (id.isEmpty()) continue
                players.add(
                    PlayerChoice(
                        id = id,
                        label = entry.optString("label", ""),
                        title = entry.optString("title", ""),
                        artist = entry.optString("artist", ""),
                        status = entry.optString("status", ""),
                        selected = entry.optBoolean("selected", false),
                    )
                )
            }
        }

        val permissions = HashMap<String, Boolean>()
        root.optJSONObject("permissions")?.let { obj ->
            for (key in obj.keys()) permissions[key] = obj.optBoolean(key, false)
        }

        val notifications = ArrayList<PhoneNotification>()
        root.optJSONArray("notifications")?.let { array ->
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                val key = entry.optString("key", "")
                if (key.isEmpty()) continue
                notifications.add(
                    PhoneNotification(
                        key = key,
                        app = entry.optString("app", ""),
                        title = entry.optString("title", ""),
                        text = entry.optString("text", ""),
                    )
                )
            }
        }

        val myId = root.optString("deviceId", "")
        val liveJson = root.optJSONObject("live")
        val liveInfo = liveJson?.optJSONObject("info")
        val liveOwner = liveJson?.optString("owner", "").orEmpty()
        val liveActive = liveJson?.optBoolean("active", false) == true
        val liveWidth = liveInfo?.optInt("w", 0) ?: 0
        val liveHeight = liveInfo?.optInt("h", 0) ?: 0
        val liveAudio = !liveInfo?.optString("audio", "").isNullOrEmpty()

        val devices = ArrayList<DeviceChoice>()
        root.optJSONArray("devices")?.let { array ->
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                val id = entry.optString("id", "")
                if (id.isEmpty() || id == "local") continue
                devices.add(
                    DeviceChoice(
                        id = id,
                        name = entry.optString("name", "Phone").ifBlank { "Phone" },
                        online = entry.optBoolean("online", false),
                        p2p = entry.optBoolean("p2p", false),
                    )
                )
            }
        }

        val presentationJson = root.optJSONObject("presentation")
        val presentation = PresentationState(
            active = presentationJson?.optBoolean("active", false) ?: false,
            black = presentationJson?.optBoolean("black", false) ?: false,
            laser = presentationJson?.optBoolean("laser", false) ?: false,
        )
        val desktopNotifications = ArrayList<DesktopNotification>()
        root.optJSONArray("desktopNotifications")?.let { array ->
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                val id = entry.optString("id", "")
                if (id.isEmpty()) continue
                desktopNotifications.add(
                    DesktopNotification(
                        id = id,
                        app = entry.optString("app", ""),
                        title = entry.optString("title", ""),
                        text = entry.optString("text", ""),
                        time = entry.optLong("time", 0),
                    )
                )
            }
        }

        return RemoteSnapshot(
            player = player,
            volume = volumeJson?.optInt("volume", 0) ?: 0,
            muted = volumeJson?.optBoolean("muted", false) ?: false,
            players = players,
            notifications = notifications,
            notificationsMuted = root.optBoolean("notificationsMuted", false),
            disconnected = root.optBoolean("disconnected", false),
            obsEnabled = root.optBoolean("obsEnabled", false),
            mirrorRequested = root.optJSONObject("mirror")?.optBoolean("requested", false) ?: false,
            mirrorSource = root.optJSONObject("mirror")?.optString("source", "screen") ?: "screen",
            mirrorFps = root.optJSONObject("mirror")?.optInt("fps", 0) ?: 0,
            mirrorBitrate = root.optJSONObject("mirror")?.optInt("bitrate", 0) ?: 0,
            mirrorCodec = root.optJSONObject("mirror")?.optString("codec", "auto") ?: "auto",
            mirrorFastEnabled = root.optJSONObject("mirror")?.optJSONObject("fastInput")?.optBoolean("enabled", false) ?: false,
            mirrorFastPort = root.optJSONObject("mirror")?.optJSONObject("fastInput")?.optInt("port", 0) ?: 0,
            mirrorFastToken = root.optJSONObject("mirror")?.optJSONObject("fastInput")?.optString("token", "") ?: "",
            mirrorFastReady = root.optJSONObject("mirror")?.optJSONObject("fastInput")?.optBoolean("ready", false) ?: false,
            mirrorControl = root.optBoolean("mirrorControl", false),
            devices = devices,
            deviceId = root.optString("deviceId", ""),
            ringId = root.optJSONObject("ring")?.optString("id", "").orEmpty(),
            liveActive = liveOwner == myId && liveActive,
            liveWidth = liveWidth,
            liveHeight = liveHeight,
            liveAudio = liveAudio,
            livePending = liveJson?.optBoolean("pending", false) ?: false,
            livePaused = liveJson?.optBoolean("paused", false) ?: false,
            gameActive = root.optJSONObject("game")?.optBoolean("active", false) ?: false,
            gameTitle = root.optJSONObject("game")?.optString("title", "").orEmpty(),
            gameClass = root.optJSONObject("game")?.optString("class", "").orEmpty(),
            presentation = presentation,
            desktopNotifications = desktopNotifications,
            permissions = permissions,
        )
    }

    /** OBS Studio live state and permissions (obs-websocket v5 on the computer). */
    fun obsState(): JSONObject = JSONObject(get("/api/obs"))

    /** Runs one OBS action; the reply carries {ok, error, obs} even on 409/502. */
    fun obsAction(payload: JSONObject): JSONObject {
        val request = Request.Builder()
            .url(pairing.baseUrl + "/api/obs/action")
            .header("X-Token", pairing.token)
            .post(payload.toString().toRequestBody(JSON))
            .build()
        execute(request).use { response ->
            if (response.code == 401) throw PairingExpiredException("Pairing expired")
            val body = response.body.string()
            val parsed = runCatching { JSONObject(body) }.getOrNull() ?: JSONObject()
            if (!parsed.has("ok")) parsed.put("ok", response.isSuccessful)
            if (!response.isSuccessful && parsed.optString("error", "").isBlank()) {
                parsed.put("error", "HTTP ${response.code}")
            }
            return parsed
        }
    }

    /** Lock the computer or drive presentation mode. */
    fun present(action: String, value: Boolean? = null): PresentationState {
        val payload = JSONObject().put("action", action)
        if (value != null) payload.put("value", value)
        val root = JSONObject(postJson("/api/present", payload.toString()))
        if (!root.optBoolean("ok", true)) {
            throw IllegalStateException(root.optString("error", "Could not do that"))
        }
        return PresentationState(
            active = root.optBoolean("active", false),
            black = root.optBoolean("black", false),
            laser = root.optBoolean("laser", false),
        )
    }

    /** Saves the last seconds of the running game and names the clip. */
    fun saveGameClip(): String {
        val root = JSONObject(postJson("/api/game/clip", "{}"))
        return root.optString("name", "clip")
    }

    /** Removes a forwarded desktop notification from the phone's list. */
    fun dismissDesktopNotification(id: String) {
        post("/api/desktop/notifications",
            JSONObject().put("action", "dismiss").put("id", id).toString())
    }

    fun seekTo(positionMs: Long) {
        // The API seeks by offset; compute it against the last known position.
        post("/api/media", JSONObject().put("action", "seekTo").put("position", positionMs).toString())
    }

    fun media(action: String, seconds: Int? = null) {
        val payload = JSONObject().put("action", action)
        if (seconds != null) payload.put("seconds", seconds)
        post("/api/media", payload.toString())
    }

    fun volume(action: String, value: Int? = null) {
        val payload = JSONObject().put("action", action)
        if (value != null) payload.put("value", value)
        post("/api/volume", payload.toString())
    }

    /**
     * Sends phone clipboard text to the computer clipboard, or — when [device]
     * names another paired phone — to that phone's clipboard queue, with the
     * computer relaying it.
     */
    fun clipboard(text: String, device: String = "") {
        val payload = JSONObject().put("text", text)
        if (device.isNotEmpty()) payload.put("device", device)
        post(
            "/api/clipboard",
            payload.toString(),
            notFound = if (device.isNotEmpty()) "That phone is no longer paired" else null,
        )
    }

    /**
     * Streams a file to the computer without loading it into memory, so there is
     * no practical size limit; it lands in ~/Documents/omarchy-remote/. When
     * [device] names another paired phone, the computer queues it in that
     * phone's outbox instead and it arrives in the recipient's Downloads.
     */
    fun upload(
        name: String,
        mime: String,
        length: Long,
        device: String = "",
        path: String = "",
        open: () -> java.io.InputStream,
    ) {
        val encoded = java.net.URLEncoder.encode(name, java.nio.charset.StandardCharsets.UTF_8)
        val box = (if (device.isEmpty()) ""
        else "&device=" + java.net.URLEncoder.encode(device, java.nio.charset.StandardCharsets.UTF_8)) +
            (if (path.isEmpty()) ""
            else "&path=" + java.net.URLEncoder.encode(path, java.nio.charset.StandardCharsets.UTF_8))
        val body = object : RequestBody() {
            override fun contentType() = mime.toMediaType()
            override fun contentLength() = length
            override fun writeTo(sink: okio.BufferedSink) {
                open().use { input -> sink.writeAll(input.source()) }
            }
        }
        val request = Request.Builder()
            .url("${pairing.baseUrl}/api/upload?name=$encoded$box")
            .header("X-Token", pairing.token)
            .post(body)
            .build()
        execute(request).use { response ->
            when {
                response.code == 401 -> throw PairingExpiredException("Pairing expired")
                response.code == 404 && device.isNotEmpty() ->
                    throw IllegalStateException("That phone is no longer paired")
                !response.isSuccessful -> throw IllegalStateException("HTTP ${response.code}")
            }
        }
    }

    /** Clipboard offers another phone is waiting for this phone to accept. */
    fun pendingClipboards(): List<PendingClipboard> {
        val root = JSONObject(get("/api/clipboard/pending"))
        val array = root.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<PendingClipboard>(array.length())
        for (i in 0 until array.length()) {
            val entry = array.optJSONObject(i) ?: continue
            val id = entry.optString("id", "")
            val text = entry.optString("text", "")
            if (id.isEmpty() || text.isEmpty()) continue
            out.add(
                PendingClipboard(
                    id = id,
                    from = entry.optString("from", ""),
                    fromName = entry.optString("fromName", "Phone").ifBlank { "Phone" },
                    text = text,
                )
            )
        }
        return out
    }

    /** Tells the computer this phone accepted or declined an offered clipboard. */
    fun resolvePendingClipboard(id: String, accept: Boolean) {
        post(
            "/api/clipboard/pending",
            JSONObject()
                .put("id", id)
                .put("action", if (accept) "accept" else "decline")
                .toString(),
        )
    }

    /** Text the computer copied, published when the bar's paste icon is pressed. */
    fun clipboardOut(): ClipboardOut {
        val root = JSONObject(get("/api/clipboard/out"))
        return ClipboardOut(root.optLong("id", 0), root.optString("text", ""))
    }

    fun outbox(): List<OutboxItem> {
        val root = JSONObject(get("/api/outbox"))
        val array = root.optJSONArray("items") ?: return emptyList()
        val items = ArrayList<OutboxItem>(array.length())
        for (i in 0 until array.length()) {
            val entry = array.optJSONObject(i) ?: continue
            val id = entry.optString("id", "")
            if (id.isEmpty()) continue
            items.add(OutboxItem(id, entry.optString("name", id), entry.optLong("size", 0)))
        }
        return items
    }

    /**
     * Streams a queued file straight to a consumer, never buffering it whole.
     * With [offset] > 0 the server is asked for `Range: bytes=offset-`; the
     * consumer's second callback value is where the body really starts (offset
     * for 206, 0 when the server sent the whole file again).
     */
    fun downloadOutbox(
        item: OutboxItem,
        offset: Long = 0,
        sink: (java.io.InputStream, Long, Long) -> Unit,
    ) {
        val encoded = java.net.URLEncoder.encode(item.id, java.nio.charset.StandardCharsets.UTF_8)
        val builder = Request.Builder()
            .url("${pairing.baseUrl}/api/outbox?id=$encoded")
            .header("X-Token", pairing.token)
        if (offset > 0) builder.header("Range", "bytes=$offset-")
        execute(builder.build()).use { response ->
            when {
                response.code == 401 -> throw PairingExpiredException("Pairing expired")
                response.code == 416 -> throw IllegalStateException("The queued file changed")
                !response.isSuccessful -> throw IllegalStateException("HTTP ${response.code}")
            }
            var start = 0L
            if (response.code == 206) {
                val range = response.header("Content-Range") ?: ""
                if (range.startsWith("bytes ")) {
                    range.substring(6).substringBefore("-").trim().toLongOrNull()?.let { start = it }
                }
            }
            response.body.byteStream().use { sink(it, response.body.contentLength(), start) }
        }
    }

    fun selectPlayer(id: String) {
        post("/api/player", JSONObject().put("id", id).toString())
    }

    /**
     * Detailed health sample for the game second screen: CPU/GPU/RAM/disk
     * usage and temperatures plus the game's FPS when rusthud reports it.
     */
    fun gameStats(): GameStats {
        val root = JSONObject(get("/api/game"))
        val game = root.optJSONObject("game")
        val cpu = root.optJSONObject("cpu")
        val gpu = root.optJSONObject("gpu")
        val ram = root.optJSONObject("ram")
        val disk = root.optJSONObject("disk")
        fun optFloatObj(obj: JSONObject?, key: String): Float? {
            if (obj == null || !obj.has(key) || obj.isNull(key)) return null
            val value = obj.optDouble(key, Double.NaN)
            return if (value.isNaN()) null else value.toFloat()
        }
        return GameStats(
            gameActive = game?.optBoolean("active", false) ?: false,
            gameTitle = game?.optString("title", "").orEmpty(),
            cpuPercent = optFloatObj(cpu, "percent") ?: 0f,
            cpuTemp = optFloatObj(cpu, "temp"),
            gpuPercent = optFloatObj(gpu, "percent"),
            gpuTemp = optFloatObj(gpu, "temp"),
            ramPercent = optFloatObj(ram, "percent") ?: 0f,
            ramUsedGb = optFloatObj(ram, "used") ?: 0f,
            ramTotalGb = optFloatObj(ram, "total") ?: 0f,
            diskPercent = optFloatObj(disk, "percent") ?: 0f,
            diskUsedGb = optFloatObj(disk, "used") ?: 0f,
            diskTotalGb = optFloatObj(disk, "total") ?: 0f,
            diskTemp = optFloatObj(disk, "temp"),
            fps = optFloatObj(root, "fps"),
            fpsReady = root.optBoolean("fpsReady", false),
            clipReady = root.optBoolean("clipReady", false),
            clipSeconds = root.optInt("clipSeconds", 30),
            obs = root.optJSONObject("obs")?.takeIf { it.optBoolean("available", false) }?.let {
                ObsStatus(
                    streaming = it.optBoolean("streaming", false),
                    streamDuration = it.optLong("streamDuration", 0),
                    recording = it.optBoolean("recording", false),
                    recordPaused = it.optBoolean("recordPaused", false),
                    recordDuration = it.optLong("recordDuration", 0),
                )
            },
            history = run {
                val list = ArrayList<GameSample>()
                root.optJSONArray("history")?.let { array ->
                    for (i in 0 until array.length()) {
                        val entry = array.optJSONObject(i) ?: continue
                        list.add(
                            GameSample(
                                t = entry.optLong("t", 0),
                                fps = optFloatObj(entry, "fps"),
                                cpu = optFloatObj(entry, "cpu"),
                                cpuTemp = optFloatObj(entry, "cpuTemp"),
                                gpu = optFloatObj(entry, "gpu"),
                                gpuTemp = optFloatObj(entry, "gpuTemp"),
                            )
                        )
                    }
                }
                list
            },
        )
    }

    /** Tells the computer to stop serving, so both sides end the session. */
    /**
     * Forget this computer on both sides.
     *
     * Only this phone's pairing is removed; the service keeps running for any
     * other paired phone.
     */
    fun disconnect() {
        runCatching { post("/api/unpair", "{}") }
    }

    fun muteNotifications(muted: Boolean) {
        post("/api/notify/mute", JSONObject().put("muted", muted).toString())
    }

    /** Reports this phone's battery so the bar can show it. */
    fun reportStatus(battery: Int, charging: Boolean) {
        post(
            "/api/device/status",
            JSONObject().put("battery", battery).put("charging", charging).toString(),
        )
    }

    /** Tells the computer the ring was heard and stopped. */
    fun stopRing(id: String) {
        post("/api/ring/stop", JSONObject().put("id", id).toString())
    }

    /** Fetches the certificate/key for this phone's direct-sharing listener. */
    fun p2pCredentials(): P2pCredentials {
        val root = JSONObject(postJson("/api/p2p/credentials", "{}"))
        return P2pCredentials(
            certPem = root.optString("certPem", ""),
            keyPem = root.optString("keyPem", ""),
            fingerprint = root.optString("fingerprint", ""),
        )
    }

    /** Tells the computer which port the direct-sharing listener is on. */
    fun p2pRegister(port: Int) {
        post("/api/p2p/register", JSONObject().put("port", port).toString())
    }

    /** Asks the computer for another phone's address, pin and access token. */
    fun p2pIntro(to: String): P2pIntro {
        val encoded = java.net.URLEncoder.encode(to, java.nio.charset.StandardCharsets.UTF_8)
        val root = JSONObject(get("/api/p2p/intro?to=$encoded"))
        return P2pIntro(
            host = root.optString("host", ""),
            port = root.optInt("port", 0),
            fingerprint = root.optString("fingerprint", ""),
            token = root.optString("token", ""),
        )
    }

    /** Asks the computer whether a direct-share token is meant for this phone. */
    fun p2pVerify(token: String): P2pIdentity {
        val root = JSONObject(
            postJson("/api/p2p/verify", JSONObject().put("token", token).toString())
        )
        return P2pIdentity(
            from = root.optString("from", ""),
            fromName = root.optString("fromName", "Phone").ifBlank { "Phone" },
        )
    }

    private fun postJson(path: String, json: String): String {
        val request = Request.Builder()
            .url(pairing.baseUrl + path)
            .header("X-Token", pairing.token)
            .post(json.toRequestBody(JSON))
            .build()
        execute(request).use { response ->
            if (response.code == 401) throw PairingExpiredException("Pairing expired")
            val body = response.body.string()
            if (!response.isSuccessful) {
                val message = runCatching {
                    JSONObject(body).optString("error", "")
                }.getOrDefault("")
                throw IllegalStateException(message.ifBlank { "HTTP ${response.code}" })
            }
            return body
        }
    }

    /** Captures the computer's screen to Pictures/Screenshots and sends it to
     *  this phone's Downloads/OmarchyRemote. Returns the saved file name. */
    fun takeScreenshot(): String {
        val root = JSONObject(postJson("/api/screenshot", "{}"))
        if (!root.optBoolean("ok", true)) {
            throw IllegalStateException(root.optString("error", "Could not capture the screen"))
        }
        return root.optString("name", "Screenshot.png")
    }

    fun pushNotifications(items: List<PhoneNotification>) {
        val array = org.json.JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("key", item.key)
                    .put("app", item.app)
                    .put("title", item.title)
                    .put("text", item.text)
                    .put("canReply", item.canReply)
                    .put("canRead", item.canRead)
                    .put("call", item.call)
                    .put("actions", org.json.JSONArray(item.actions))
            )
        }
        post("/api/notify", JSONObject().put("items", array).toString())
    }

    fun actions(): List<NotifyAction> {
        val root = JSONObject(get("/api/notify/actions"))
        val array = root.optJSONArray("actions") ?: return emptyList()
        val out = ArrayList<NotifyAction>(array.length())
        for (i in 0 until array.length()) {
            val entry = array.optJSONObject(i) ?: continue
            val kind = entry.optString("kind", "")
            val key = entry.optString("key", "")
            if (kind.isEmpty() || key.isEmpty()) continue
            out.add(NotifyAction(kind, key, entry.optString("text", "")))
        }
        return out
    }

    fun runCommand(command: String) {
        post("/api/terminal", JSONObject().put("command", command).toString())
    }

    /**
     * Uploads the mirror stream as it is produced.
     *
     * The body length is unknown, so this is a chunked POST: each flush is a
     * few frames on the wire. `register` hands the caller the Call so it can
     * cancel a stuck transfer when the mirror stops.
     */
    fun streamMirror(register: (Call) -> Unit, write: (okio.BufferedSink) -> Unit) {
        val body = object : RequestBody() {
            override fun contentType() = "video/h264".toMediaType()
            override fun contentLength() = -1L
            override fun writeTo(sink: okio.BufferedSink) = write(sink)
        }
        val request = Request.Builder()
            .url("${pairing.baseUrl}/api/mirror/video")
            .header("X-Token", pairing.token)
            .post(body)
            .build()
        val call = streamingClient.newCall(request)
        register(call)
        call.execute().use { response ->
            when {
                response.code == 401 -> throw PairingExpiredException("Pairing expired")
                !response.isSuccessful -> throw IllegalStateException("HTTP ${response.code}")
            }
        }
    }

    /**
     * Reads input events (one JSON object per line) until the connection ends.
     *
     * There is no timeout on this call: the computer sends nothing while the
     * user is not touching the mirror window, and a timeout would tear the
     * session down between two taps.
     */
    /** Streams AAC frames to the service, next to the video. */
    fun streamMirrorAudio(register: (Call) -> Unit, write: (okio.BufferedSink) -> Unit) {
        val body = object : RequestBody() {
            override fun contentType() = "audio/aac".toMediaType()
            override fun contentLength() = -1L
            override fun writeTo(sink: okio.BufferedSink) = write(sink)
        }
        val request = Request.Builder()
            .url("${pairing.baseUrl}/api/mirror/audio")
            .header("X-Token", pairing.token)
            .post(body)
            .build()
        val call = streamingClient.newCall(request)
        register(call)
        call.execute().use { response ->
            when {
                response.code == 401 -> throw PairingExpiredException("Pairing expired")
                !response.isSuccessful -> throw IllegalStateException("HTTP ${response.code}")
            }
        }
    }

    fun readMirrorInput(register: (Call) -> Unit, read: (okio.BufferedSource) -> Unit) {        val request = Request.Builder()
            .url("${pairing.baseUrl}/api/mirror/input")
            .header("X-Token", pairing.token)
            .get()
            .build()
        val call = streamingClient.newCall(request)
        register(call)
        call.execute().use { response ->
            when {
                response.code == 401 -> throw PairingExpiredException("Pairing expired")
                !response.isSuccessful -> throw IllegalStateException("HTTP ${response.code}")
            }
            read(response.body.source())
        }
    }

    /** Shares this phone's clipboard with the open mirror window. */
    fun sendMirrorClipboard(text: String) {
        post("/api/mirror/clipboard", JSONObject().put("text", text).toString())
    }

    /** Tells the computer whether this phone can inject input for the mirror. */
    fun reportMirrorControl(available: Boolean, fastInput: Boolean = false) {
        runCatching {
            post("/api/mirror", JSONObject().put("action", "control")
                .put("available", available)
                .put("fastInput", fastInput).toString())
        }
    }

    /** Result of asking the computer to start streaming the player's window. */
    data class LiveStart(
        val ok: Boolean,
        /** The computer is asking its user to allow the live view. */
        val pending: Boolean = false,
        val width: Int = 0,
        val height: Int = 0,
        val audio: Boolean = false,
    )

    /**
     * Asks the computer to start streaming the current player's window to this
     * phone. Returns ok=false when nothing is playing or no player window can be
     * captured (the media page then simply keeps showing the artwork).
     */
    fun liveStart(): LiveStart {
        return try {
            val root = JSONObject(
                postJson("/api/live", JSONObject().put("action", "start").toString())
            )
            val info = root.optJSONObject("live")?.optJSONObject("info")
            LiveStart(
                ok = root.optBoolean("ok", false),
                pending = root.optBoolean("pending", false) ||
                    (root.optJSONObject("live")?.optBoolean("pending", false) ?: false),
                width = info?.optInt("w", 0) ?: 0,
                height = info?.optInt("h", 0) ?: 0,
                audio = !info?.optString("audio", "").isNullOrEmpty(),
            )
        } catch (error: PairingExpiredException) {
            throw error
        } catch (_: Throwable) {
            LiveStart(false)
        }
    }

    /** Stops the live player stream (leaving the media page or pausing live). */
    fun liveStop() {
        runCatching { postJson("/api/live", JSONObject().put("action", "stop").toString()) }
    }

    /** Streams the live player video (header line, then Annex-B H.264 with AUDs). */
    fun liveVideoStream(register: (Call) -> Unit, read: (okio.BufferedSource) -> Unit) {
        liveStream("/api/live/video", register, read)
    }

    /** Streams the live player audio (header line, then ADTS AAC frames). */
    fun liveAudioStream(register: (Call) -> Unit, read: (okio.BufferedSource) -> Unit) {
        liveStream("/api/live/audio", register, read)
    }

    private fun liveStream(path: String, register: (Call) -> Unit, read: (okio.BufferedSource) -> Unit) {
        val request = Request.Builder()
            .url(pairing.baseUrl + path)
            .header("X-Token", pairing.token)
            .get()
            .build()
        val call = streamingClient.newCall(request)
        register(call)
        call.execute().use { response ->
            when {
                response.code == 401 -> throw PairingExpiredException("Pairing expired")
                !response.isSuccessful -> throw IllegalStateException("HTTP ${response.code}")
            }
            read(response.body.source())
        }
    }

    /** Asks the computer to end the mirror session (window closed on that side). */
    fun stopMirror() {
        runCatching { post("/api/mirror", JSONObject().put("action", "stop").toString()) }
    }

    fun shortcuts(): List<Shortcut> {
        val root = JSONObject(get("/api/shortcuts"))
        val array = root.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<Shortcut>(array.length())
        for (i in 0 until array.length()) {
            val entry = array.optJSONObject(i) ?: continue
            out.add(
                Shortcut(
                    id = entry.optInt("id", -1),
                    keys = entry.optString("keys", ""),
                    description = entry.optString("description", ""),
                )
            )
        }
        return out
    }

    fun runShortcut(id: Int) {
        post("/api/shortcut", JSONObject().put("id", id).toString())
    }

    /** The bar widgets on the computer, in bar order, with a live summary. */
    fun barItems(): List<BarItem> {
        val root = JSONObject(get("/api/bar"))
        val array = root.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<BarItem>(array.length())
        for (i in 0 until array.length()) {
            val entry = array.optJSONObject(i) ?: continue
            val id = entry.optString("id", "")
            if (id.isBlank()) continue
            out.add(
                BarItem(
                    id = id,
                    title = entry.optString("title", id),
                    icon = entry.optString("icon", "grid"),
                    status = entry.optString("status", ""),
                )
            )
        }
        return out
    }

    /** One widget's detail data (weather forecast, stats, clocks, ...). */
    fun barDetail(id: String): JSONObject = JSONObject(get("/api/bar/$id"))

    /** An application's icon from the computer (PNG), or null when it has none. */
    fun barIcon(id: String): ByteArray? = barIconAt("/api/bar/omarchy.menu/icon?id=" + java.net.URLEncoder.encode(id, "UTF-8"))

    /** A window's application icon (by window class), or null when unknown. */
    fun windowIcon(windowClass: String): ByteArray? =
        barIconAt("/api/bar/omarchy.workspaces/icon?class=" + java.net.URLEncoder.encode(windowClass, "UTF-8"))

    private fun barIconAt(path: String): ByteArray? {
        val request = Request.Builder()
            .url(pairing.baseUrl + path)
            .header("X-Token", pairing.token)
            .build()
        execute(request).use { response ->
            if (response.code == 401) throw PairingExpiredException("Pairing expired")
            if (!response.isSuccessful) return null
            val bytes = response.body.bytes()
            if (bytes.isEmpty() || bytes.size > 600 * 1024) return null
            return bytes
        }
    }

    /** Runs a widget action (switch workspace, change volume) and returns the
     *  widget's fresh detail, when the action answers with it. */
    fun barAction(id: String, payload: JSONObject): JSONObject? {
        val reply = postJson("/api/bar/$id/action", payload.toString())
        val parsed = runCatching { JSONObject(reply) }.getOrNull() ?: return null
        val error = parsed.optString("error", "")
        if (error.isNotBlank()) throw IllegalStateException(error)
        return parsed
    }

    fun pointerMove(x: Float, y: Float) {
        post("/api/pointer", JSONObject().put("op", "move").put("x", x.toDouble()).put("y", y.toDouble()).toString())
    }

    fun typeText(text: String) {
        post("/api/type", JSONObject().put("text", text).toString())
    }

    fun typeKey(key: String, mods: List<String> = emptyList()) {
        val body = JSONObject().put("key", key)
        if (mods.isNotEmpty()) {
            body.put("mods", org.json.JSONArray(mods))
        }
        post("/api/type", body.toString())
    }

    fun pointerClick(button: String) {
        post("/api/pointer", JSONObject().put("op", "click").put("button", button).toString())
    }

    /** Positive ticks scroll down; one tick is one wheel notch. */
    fun pointerScroll(ticks: Int) {
        post("/api/pointer", JSONObject().put("op", "scroll").put("ticks", ticks).toString())
    }

    fun ackOutbox(id: String) {
        post("/api/outbox/ack", JSONObject().put("id", id).toString())
    }

    fun artwork(): Bitmap? {
        val request = Request.Builder()
            .url("${pairing.baseUrl}/api/art")
            .header("X-Token", pairing.token)
            .build()
        execute(request).use { response ->
            if (response.code == 401) throw PairingExpiredException("Pairing expired")
            if (!response.isSuccessful) return null
            val body = response.body
            if (body.contentLength() > MAX_ART_BYTES) return null
            // Read through a bounded buffer: checking the size only after
            // bytes() would already have allocated the whole response.
            val buffer = okio.Buffer()
            val source = body.source()
            var total = 0L
            while (total <= MAX_ART_BYTES) {
                val read = source.read(buffer, MAX_ART_BYTES + 1 - total)
                if (read <= 0L) break
                total += read
            }
            if (total > MAX_ART_BYTES) return null
            val bytes = buffer.readByteArray()
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }

    /** Releases the dispatcher and idle sockets when this pairing goes away. */
    fun close() {
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }


    /**
     * Runs a request. Only a pinned-certificate mismatch becomes a pairing
     * error; a TLS failure during a restart or a network drop stays an
     * ordinary failure so the polling retries instead of clearing the pairing.
     */
    private fun execute(request: Request): okhttp3.Response {
        return try {
            client.newCall(request).execute()
        } catch (error: java.io.IOException) {
            throw RequestFailure.map(error)
        }
    }

    /**
     * Liveness probe used when an authenticated request fails.
     *
     * The distinction matters: a refused connection means the computer is
     * reachable but nothing is listening on the port (the service was stopped),
     * while a timeout or a missing route is a temporary network problem that
     * must never throw the pairing away.
     */
    fun health(): Reachability {
        val request = Request.Builder()
            .url("${pairing.baseUrl}/health")
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) Reachability.UP else Reachability.DOWN
            }
        } catch (error: java.net.ConnectException) {
            // Android raises ConnectException for several different failures, so
            // trust the errno text: only a refused port proves nothing is
            // listening. "Network is unreachable" is a temporary network loss.
            val message = (error.message ?: "").lowercase(java.util.Locale.ROOT)
            if (message.contains("refused")) Reachability.DOWN else Reachability.UNREACHABLE
        } catch (_: java.io.IOException) {
            Reachability.UNREACHABLE
        }
    }

    private fun get(path: String): String {
        val request = Request.Builder()
            .url(pairing.baseUrl + path)
            .header("X-Token", pairing.token)
            .build()
        execute(request).use { response ->
            when {
                response.code == 401 -> throw PairingExpiredException("Pairing expired")
                !response.isSuccessful -> throw IllegalStateException("HTTP ${response.code}")
            }
            return response.body.string()
        }
    }

    private fun post(path: String, json: String, notFound: String? = null) {
        val request = Request.Builder()
            .url(pairing.baseUrl + path)
            .header("X-Token", pairing.token)
            .post(json.toRequestBody(JSON))
            .build()
        execute(request).use { response ->
            when {
                response.code == 401 -> throw PairingExpiredException("Pairing expired")
                response.code == 409 -> Unit // nothing playing
                response.code == 404 && notFound != null ->
                    throw IllegalStateException(notFound)
                !response.isSuccessful -> {
                    val body = runCatching { response.body.string() }.getOrDefault("")
                    val message = runCatching {
                        JSONObject(body).optString("error", "")
                    }.getOrDefault("")
                    throw IllegalStateException(
                        RequestFailure.friendlyMessage(
                            message.ifBlank { "HTTP ${response.code}" }
                        )
                    )
                }
            }
        }
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private const val MAX_ART_BYTES = 4L * 1024 * 1024

        /** An OkHttp client that trusts exactly one certificate. */
        fun pinnedClient(expectedFingerprint: String): OkHttpClient {
            val trustManager = FingerprintTrustManager(expectedFingerprint)
            val sslContext = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<X509TrustManager>(trustManager), SecureRandom())
            }
            return OkHttpClient.Builder()
                .sslSocketFactory(sslContext.socketFactory, trustManager)
                // The certificate carries no SAN for the LAN address; the pin is
                // the identity check that matters, so hostname matching is off.
                .hostnameVerifier { _, _ -> true }
                // A redirect must never forward the X-Token header to another
                // origin; the pinned certificate is the only allowed server.
                .followRedirects(false)
                .followSslRedirects(false)
                // Nagle + delayed ACK can hold a small flushed frame back for
                // tens of milliseconds; the mirror stream is latency-sensitive.
                .socketFactory(NoDelaySocketFactory)
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .build()
        }

        /**
         * Trades the QR pairing key for this phone's own token.
         *
         * Every phone gets a different token, so the computer can tell them
         * apart: one phone cannot read another's clipboard, files, or
         * notifications even though they are paired to the same computer.
         */
        fun pair(
            request: PairingRequest,
            deviceId: String,
            deviceName: String,
            /** This phone's token from a previous pairing with the same computer. */
            proofToken: String? = null,
        ): Pairing {
            val client = pinnedClient(request.fingerprint)
            val body = JSONObject()
                .put("key", request.key)
                .put("id", deviceId)
                .put("name", deviceName)
                // The computer hands an existing id's token back only to a
                // caller that already holds it. Re-pairing with the same
                // computer therefore keeps this phone's identity, while a phone
                // that merely guesses an id gets a fresh one of its own.
                .apply { if (!proofToken.isNullOrBlank()) put("token", proofToken) }
                .toString()
            val httpRequest = Request.Builder()
                .url("${request.baseUrl}/api/pair")
                .post(body.toRequestBody(JSON))
                .build()
            client.newCall(httpRequest).execute().use { response ->
                if (response.code == 401) {
                    throw PairingExpiredException("The pairing code is no longer valid")
                }
                if (!response.isSuccessful) {
                    throw IllegalStateException("Pairing failed: HTTP ${response.code}")
                }
                val root = JSONObject(response.body.string())
                val token = root.optString("token", "")
                if (token.isBlank()) throw IllegalStateException("Pairing returned no token")
                return Pairing(
                    host = request.host,
                    port = request.port,
                    token = token,
                    fingerprint = request.fingerprint,
                    deviceId = root.optString("deviceId", deviceId),
                    deviceName = root.optString("name", deviceName),
                )
            }
        }
    }
}

/**
 * Trusts exactly one certificate: the one whose SHA-256 fingerprint came from
 * the QR code. This is certificate pinning without a CA.
 */
/**
 * Plain sockets with TCP_NODELAY. OkHttp only calls createSocket() and then
 * connects the socket itself, so the address-taking overloads are unused but
 * must still exist.
 */
private object NoDelaySocketFactory : javax.net.SocketFactory() {
    private fun fresh(): java.net.Socket = java.net.Socket().apply { tcpNoDelay = true }

    override fun createSocket(): java.net.Socket = fresh()
    override fun createSocket(host: String?, port: Int): java.net.Socket = fresh()
    override fun createSocket(host: String?, port: Int, localHost: java.net.InetAddress?, localPort: Int): java.net.Socket = fresh()
    override fun createSocket(host: java.net.InetAddress?, port: Int): java.net.Socket = fresh()
    override fun createSocket(address: java.net.InetAddress?, port: Int, localAddress: java.net.InetAddress?, localPort: Int): java.net.Socket = fresh()
}

private class FingerprintTrustManager(private val expected: String) : X509TrustManager {

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        throw CertificateException("Client certificates are not used")
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val certificate = chain?.firstOrNull()
            ?: throw CertificateException("Empty certificate chain")
        val actual = MessageDigest.getInstance("SHA-256")
            .digest(certificate.encoded)
            .joinToString("") { "%02X".format(it) }
        if (actual != expected) {
            throw CertificateException("Certificate fingerprint mismatch")
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

/** Small helper to keep the pairing between launches. */
object PairingStore {
    private const val FILE = "pairing"
    private const val KEY_HOST = "host"
    private const val KEY_PORT = "port"
    private const val KEY_TOKEN = "token"
    private const val KEY_FINGERPRINT = "fingerprint"
    private const val KEY_DEVICE_ID = "deviceId"
    private const val KEY_DEVICE_NAME = "deviceName"

    // The identity of this phone survives unpairing: pairing again updates the
    // same device on the computer instead of leaving a duplicate behind.
    private const val IDENTITY = "device"
    private const val KEY_LAST_HOST = "lastHost"
    private const val KEY_LAST_PORT = "lastPort"
    private const val KEY_LAST_FINGERPRINT = "lastFingerprint"
    private const val KEY_LAST_TOKEN = "lastToken"

    fun load(context: Context): Pairing? {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val host = prefs.getString(KEY_HOST, null) ?: return null
        val token = prefs.getString(KEY_TOKEN, null) ?: return null
        val fingerprint = prefs.getString(KEY_FINGERPRINT, null) ?: return null
        val pairing = Pairing(
            host = host,
            port = prefs.getInt(KEY_PORT, 8765),
            token = token,
            fingerprint = fingerprint,
            deviceId = prefs.getString(KEY_DEVICE_ID, null).orEmpty(),
            deviceName = prefs.getString(KEY_DEVICE_NAME, null).orEmpty(),
        )
        // An install upgraded from a version without the "last token" store
        // still holds a live pairing; backfill it before anything can clear
        // the pairing record.
        remember(context, pairing)
        return pairing
    }

    fun save(context: Context, pairing: Pairing) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(KEY_HOST, pairing.host)
            .putInt(KEY_PORT, pairing.port)
            .putString(KEY_TOKEN, pairing.token)
            .putString(KEY_FINGERPRINT, pairing.fingerprint)
            .putString(KEY_DEVICE_ID, pairing.deviceId)
            .putString(KEY_DEVICE_NAME, pairing.deviceName)
            .apply()
        remember(context, pairing)
    }

    /**
     * The token outlives an ordinary clear(): when the computer stops and this
     * phone drops back to the QR screen, scanning again sends the old token as
     * proof, so the computer recognizes the same device instead of adding a
     * duplicate one.
     */
    private fun remember(context: Context, pairing: Pairing) {
        context.getSharedPreferences(IDENTITY, Context.MODE_PRIVATE).edit()
            .putString(KEY_LAST_HOST, pairing.host)
            .putInt(KEY_LAST_PORT, pairing.port)
            .putString(KEY_LAST_FINGERPRINT, pairing.fingerprint)
            .putString(KEY_LAST_TOKEN, pairing.token)
            .apply()
    }

    /** The last token this phone held for a computer, kept across clear(). */
    fun previous(context: Context): Pairing? {
        val prefs = context.getSharedPreferences(IDENTITY, Context.MODE_PRIVATE)
        val host = prefs.getString(KEY_LAST_HOST, null) ?: return null
        val token = prefs.getString(KEY_LAST_TOKEN, null) ?: return null
        val fingerprint = prefs.getString(KEY_LAST_FINGERPRINT, null) ?: return null
        return Pairing(
            host = host,
            port = prefs.getInt(KEY_LAST_PORT, 8765),
            token = token,
            fingerprint = fingerprint,
            deviceId = deviceId(context),
            deviceName = deviceName(context),
        )
    }

    fun clear(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().clear().apply()
    }

    /** Stable id for this phone, generated once. */
    fun deviceId(context: Context): String {
        val prefs = context.getSharedPreferences(IDENTITY, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = java.util.UUID.randomUUID().toString().replace("-", "").take(16)
        prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
        return generated
    }

    /** A name the computer can show; the phone's model is a good default. */
    fun deviceName(context: Context): String {
        val prefs = context.getSharedPreferences(IDENTITY, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_DEVICE_NAME, null)
        if (!saved.isNullOrBlank()) return saved
        val model = android.os.Build.MODEL?.trim().orEmpty()
        val name = model.ifBlank { "Android phone" }
        prefs.edit().putString(KEY_DEVICE_NAME, name).apply()
        return name
    }
}
