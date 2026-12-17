package com.keepnc.data.tls

/** Why the server may have answered HTTP 403, from the client certificate's point of view. */
sealed class AccessDeniedReason {
    /** No client certificate is selected; the server may require one. */
    object NoCertificateSelected : AccessDeniedReason()

    /** A certificate is selected but its key can no longer be read (deleted or access revoked). */
    data class CertificateUnavailable(val alias: String) : AccessDeniedReason()

    /** The selected certificate was sent, but the server still denied access. */
    data class CertificateRejected(val alias: String) : AccessDeniedReason()
}

/** Explains an HTTP 403 in terms of the client certificate configuration. */
interface ClientCertDiagnostics {
    suspend fun diagnoseAccessDenied(): AccessDeniedReason
}
