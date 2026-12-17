package com.keepnc.data.tls

import com.keepnc.data.settings.SettingsStorage

/** SettingsStorage replacement that keeps the client certificate alias in memory. */
class InMemorySettings : SettingsStorage() {
    private var alias: String? = null
    override fun getClientCertAlias(): String? = alias
    override fun setClientCertAlias(alias: String?) {
        this.alias = alias?.takeIf { it.isNotBlank() }
    }
}

/** Returns a fixed [reason] and counts calls. */
class FakeClientCertDiagnostics(
    var reason: AccessDeniedReason = AccessDeniedReason.NoCertificateSelected
) : ClientCertDiagnostics {
    var calls = 0
        private set

    override suspend fun diagnoseAccessDenied(): AccessDeniedReason {
        calls++
        return reason
    }
}
