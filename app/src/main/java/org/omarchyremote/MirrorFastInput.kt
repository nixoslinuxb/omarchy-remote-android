package org.omarchyremote

import android.util.Log
import org.json.JSONObject
import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Optional "fast input": relative mouse movement, hover, wheel, all buttons
 * and real keyboard codes.
 *
 * Android only lets an app inject absolute touches and limited keys (the
 * accessibility service). A small helper process running as the shell user
 * (`UhidServer`, started by the computer over adb or wireless debugging)
 * creates a virtual HID mouse and keyboard through /dev/uhid and listens on
 * 127.0.0.1. This object is the phone end of that socket: the computer sends
 * `mmove`/`mbtn`/`wheel`/`hid` events over the mirror input stream and they
 * are forwarded verbatim. When the helper is not running the mirror falls back
 * to accessibility input, so nothing breaks without it.
 */
object MirrorFastInput {
    private const val TAG = "OmarchyFastInput"

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var writer: BufferedWriter? = null

    @Volatile
    var connected: Boolean = false
        private set

    private var currentKey = ""

    @Synchronized
    fun connect(port: Int, token: String) {
        val key = "$port:$token"
        if (connected && currentKey == key) return
        disconnect()
        if (port <= 0 || token.isEmpty()) return
        val candidate = Socket()
        try {
            candidate.connect(InetSocketAddress("127.0.0.1", port), 800)
            candidate.tcpNoDelay = true
            val out = BufferedWriter(OutputStreamWriter(candidate.getOutputStream(), Charsets.UTF_8))
            out.write("AUTH $token\n")
            out.write("m 0 0\n")
            out.flush()
            socket = candidate
            writer = out
            currentKey = key
            connected = true
            Log.i(TAG, "fast input connected on $port")
        } catch (error: Exception) {
            Log.w(TAG, "fast input unavailable: ${error.message}")
            runCatching { candidate.close() }
            connected = false
        }
    }

    @Synchronized
    fun disconnect() {
        if (!connected && socket == null) return
        runCatching { writer?.close() }
        runCatching { socket?.close() }
        writer = null
        socket = null
        currentKey = ""
        connected = false
    }

    @Synchronized
    fun send(line: String): Boolean {
        val out = writer ?: return false
        return try {
            out.write(line)
            out.write("\n")
            out.flush()
            true
        } catch (error: Exception) {
            Log.w(TAG, "fast input write failed: ${error.message}")
            disconnect()
            false
        }
    }

    private fun number(value: Double): String {
        val rounded = Math.round(value * 100.0) / 100.0
        return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else rounded.toString()
    }

    private fun buttonBit(name: String): Int = when (name) {
        "r" -> 2
        "m" -> 4
        "b" -> 8
        "f" -> 16
        else -> 1
    }

    /**
     * Handles one fast-input event from the computer. Returns true when the
     * event was a fast-input event (sent or refused because the helper is
     * gone); false means it belongs to the accessibility path.
     */
    fun handleEvent(event: JSONObject): Boolean {
        val type = event.optString("t")
        if (type !in FAST_TYPES) return false
        if (!connected) return true
        val line = when (type) {
            "mmove" -> "m ${number(event.optDouble("dx", 0.0))} ${number(event.optDouble("dy", 0.0))}"
            "mbtn" -> (if (event.optBoolean("down", false)) "down " else "up ") +
                buttonBit(event.optString("b", "l"))
            "wheel" -> "w ${event.optInt("dy", 0)}"
            "hid" -> {
                val keys = event.optJSONArray("keys")
                val codes = ArrayList<String>()
                if (keys != null) {
                    for (i in 0 until keys.length()) codes.add(keys.optInt(i, 0).toString())
                }
                val builder = StringBuilder("key ").append(event.optInt("mods", 0))
                for (code in codes) builder.append(' ').append(code)
                builder.toString()
            }
            else -> return false
        }
        send(line)
        return true
    }

    private val FAST_TYPES = setOf("mmove", "mbtn", "wheel", "hid")
}
