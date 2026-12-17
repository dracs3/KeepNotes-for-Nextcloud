package com.keepnc.ui.tls

import com.keepnc.R
import com.keepnc.data.remote.HttpStatusException
import com.keepnc.data.tls.AccessDeniedReason
import com.keepnc.data.tls.ClientCertDiagnostics
import com.keepnc.ui.UiText
import retrofit2.HttpException
import javax.net.ssl.SSLException

/**
 * Turns connection errors that may be caused by TLS or the client certificate into
 * actionable messages. Everything else is left to the caller (returns null).
 */
object ConnectionErrorMessages {

    /** Where the message is shown, to point the user to the right place to fix it. */
    enum class Screen { LOGIN, APP }

    suspend fun describe(
        error: Throwable,
        diagnostics: ClientCertDiagnostics,
        screen: Screen
    ): UiText? {
        if (httpStatusOf(error) == 403) {
            return when (val reason = diagnostics.diagnoseAccessDenied()) {
                AccessDeniedReason.NoCertificateSelected -> UiText.Resource(
                    if (screen == Screen.LOGIN) {
                        R.string.client_cert_error_none_login
                    } else {
                        R.string.client_cert_error_none_app
                    }
                )
                is AccessDeniedReason.CertificateUnavailable ->
                    UiText.Resource(R.string.client_cert_error_unavailable, listOf(reason.alias))
                is AccessDeniedReason.CertificateRejected ->
                    UiText.Resource(R.string.client_cert_error_rejected, listOf(reason.alias))
            }
        }

        val ssl = generateSequence(error) { it.cause }.firstOrNull { it is SSLException }
        if (ssl != null) {
            return UiText.Resource(
                R.string.error_tls_failed,
                listOf(ssl.message ?: ssl.javaClass.simpleName)
            )
        }
        return null
    }

    private fun httpStatusOf(error: Throwable): Int? = when (error) {
        is HttpException -> error.code()
        is HttpStatusException -> error.code
        else -> null
    }
}
