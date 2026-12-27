package org.omarchyremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

class RequestFailureTest {
    @Test
    fun fingerprintMismatchIsPairingExpired() {
        val mismatch = CertificateException("Certificate fingerprint mismatch")
        val error = SSLHandshakeException("Handshake failed").apply { initCause(mismatch) }
        assertTrue(RequestFailure.isCertificateMismatch(error))
        assertTrue(RequestFailure.map(error) is PairingExpiredException)
    }

    @Test
    fun tlsFailureDuringRestartIsNotPairingExpired() {
        val reset = SSLHandshakeException("Connection reset").apply {
            initCause(SocketException("Connection reset"))
        }
        assertFalse(RequestFailure.isCertificateMismatch(reset))
        val mapped = RequestFailure.map(reset)
        assertTrue(mapped is IllegalStateException)
        assertTrue(mapped !is PairingExpiredException)
    }

    @Test
    fun plainIOExceptionIsNotPairingExpired() {
        val mapped = RequestFailure.map(IOException("Cannot reach the computer"))
        assertTrue(mapped is IllegalStateException)
    }

    @Test
    fun unrelatedCertificateErrorIsNotPairingExpired() {
        val other = SSLHandshakeException("bad cert").apply { initCause(CertificateException("expired")) }
        assertFalse(RequestFailure.isCertificateMismatch(other))
    }

    @Test
    fun friendlyMessageExplainsPermissionRefusals() {
        val text = RequestFailure.friendlyMessage("permission required: terminal")
        assertTrue(text.contains("omarchy-remote perms"))
        assertTrue(text.contains("allowed") || text.contains("allow terminal"))
        assertEquals("plain error", RequestFailure.friendlyMessage("plain error"))
        assertTrue(RequestFailure.friendlyMessage("permission required: system_update").contains("system_update"))
    }
}
