package com.keepnc.ui.tls

import com.keepnc.R
import com.keepnc.data.remote.HttpStatusException
import com.keepnc.data.tls.AccessDeniedReason
import com.keepnc.data.tls.FakeClientCertDiagnostics
import com.keepnc.ui.UiText
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import javax.net.ssl.SSLHandshakeException

class ConnectionErrorMessagesTest {

    private val diagnostics = FakeClientCertDiagnostics()

    private fun retrofitError(code: Int) = HttpException(Response.error<Any>(code, "".toResponseBody()))

    private fun describe(error: Throwable, screen: ConnectionErrorMessages.Screen = ConnectionErrorMessages.Screen.APP) =
        runBlocking { ConnectionErrorMessages.describe(error, diagnostics, screen) }

    @Test
    fun `403 without certificate points to settings in the app`() {
        assertEquals(UiText.Resource(R.string.client_cert_error_none_app), describe(retrofitError(403)))
    }

    @Test
    fun `403 without certificate points to advanced options on the login screen`() {
        val text = describe(HttpStatusException(403, "Server returned 403"), ConnectionErrorMessages.Screen.LOGIN)
        assertEquals(UiText.Resource(R.string.client_cert_error_none_login), text)
    }

    @Test
    fun `403 with deleted certificate asks to choose it again`() {
        diagnostics.reason = AccessDeniedReason.CertificateUnavailable("my-cert")
        assertEquals(
            UiText.Resource(R.string.client_cert_error_unavailable, listOf("my-cert")),
            describe(retrofitError(403))
        )
    }

    @Test
    fun `403 with sent certificate reports rejection`() {
        diagnostics.reason = AccessDeniedReason.CertificateRejected("my-cert")
        assertEquals(
            UiText.Resource(R.string.client_cert_error_rejected, listOf("my-cert")),
            describe(retrofitError(403))
        )
    }

    @Test
    fun `TLS handshake failure gets a TLS hint, also when wrapped`() {
        val expected = UiText.Resource(R.string.error_tls_failed, listOf("bad certificate"))
        assertEquals(expected, describe(SSLHandshakeException("bad certificate")))
        assertEquals(expected, describe(IOException("wrapped", SSLHandshakeException("bad certificate"))))
    }

    @Test
    fun `unrelated errors are left to the caller and do not query the certificate`() {
        assertNull(describe(retrofitError(500)))
        assertNull(describe(retrofitError(401)))
        assertNull(describe(IOException("Network is unreachable")))
        assertEquals(0, diagnostics.calls)
    }
}
