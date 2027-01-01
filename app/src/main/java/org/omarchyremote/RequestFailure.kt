package org.omarchyremote

import java.security.cert.CertificateException

/**
 * Turns a failed request into the exception the app should act on.
 *
 * Only a certificate that does not match the pinned fingerprint (or an HTTP
 * 401 from the computer) means the pairing is gone. A TLS handshake that fails
 * for any other reason — the service restarting, a dropped Wi-Fi link, a
 * timeout during the handshake — is an ordinary network error and must not
 * wipe the pairing: that used to happen, because every [javax.net.ssl.SSLException]
 * was reported as "Certificate changed".
 */
object RequestFailure {
    fun map(error: Throwable): Exception {
        if (error is PairingExpiredException) return error
        if (isCertificateMismatch(error)) {
            return PairingExpiredException(
                "The computer's certificate changed — scan the new QR code"
            )
        }
        return IllegalStateException(error.message ?: "Cannot reach the computer", error)
    }

    /** True only when the failure is our own fingerprint mismatch. */
    fun isCertificateMismatch(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            if (current is CertificateException &&
                (current.message ?: "").contains("fingerprint mismatch", ignoreCase = true)
            ) {
                return true
            }
            current = current.cause
            depth++
        }
        return false
    }

    /**
     * Human text for an error from the computer. A permission refusal
     * ("permission required: terminal") is explained with the command that
     * grants it on the computer.
     */
    fun friendlyMessage(raw: String): String {
        val match = Regex("^permission required: ([a-z_]+)$").find(raw.trim())
            ?: return raw
        return when (match.groupValues[1]) {
            "terminal" ->
                "Terminal is disabled for this phone. On the computer run: omarchy-remote perms <phone> allow terminal"
            "system_update" ->
                "Updating from the phone is disabled. On the computer run: omarchy-remote perms <phone> allow system_update"
            "bluetooth_forget" ->
                "Forgetting Bluetooth devices from the phone is disabled. On the computer run: omarchy-remote perms <phone> allow bluetooth_forget"
            "apps_launch" ->
                "Launching apps from the phone is disabled. On the computer run: omarchy-remote perms <phone> allow apps_launch"
            "obs_control" ->
                "OBS control is disabled for this phone. On the computer run: omarchy-remote perms <phone> allow obs_control"
            else -> raw
        }
    }
}
