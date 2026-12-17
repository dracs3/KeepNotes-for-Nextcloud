package com.keepnc.data.tls

import com.keepnc.data.settings.SettingsStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single entry point for selecting or removing the TLS client certificate.
 *
 * Changing the selection takes effect immediately for all OkHttp clients: the key cache and
 * TLS session cache are reset and idle pooled connections (negotiated with the old selection)
 * are closed, so the next request performs a fresh handshake.
 */
@Singleton
class ClientCertManager @Inject constructor(
    private val settingsStorage: SettingsStorage,
    private val tls: ClientCertTls,
    private val connectionPool: ConnectionPool,
    private val keyChain: KeyChainSource
) : ClientCertDiagnostics {
    /** App-wide scope: a selection must be applied even if the calling screen is gone by then. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val selectedAlias: StateFlow<String?> get() = settingsStorage.clientCertAlias

    fun getSelectedAlias(): String? = settingsStorage.getClientCertAlias()

    /**
     * Selects [alias] (from KeyChain.choosePrivateKeyAlias), or removes the selection with null.
     * Runs on the IO dispatcher because closing pooled TLS connections touches the network.
     */
    suspend fun setSelectedAlias(alias: String?) = withContext(Dispatchers.IO) {
        settingsStorage.setClientCertAlias(alias)
        tls.reset()
        connectionPool.evictAll()
    }

    /**
     * Fire-and-forget variant of [setSelectedAlias], safe to call from any thread
     * (e.g. the binder thread of the KeyChain callback). UI updates via [selectedAlias].
     */
    fun setSelectedAliasAsync(alias: String?) {
        scope.launch { setSelectedAlias(alias) }
    }

    /** Checks (off the main thread) whether the selected certificate's key is still readable. */
    override suspend fun diagnoseAccessDenied(): AccessDeniedReason = withContext(Dispatchers.IO) {
        val alias = getSelectedAlias() ?: return@withContext AccessDeniedReason.NoCertificateSelected
        if (keyChain.getPrivateKey(alias) == null) {
            AccessDeniedReason.CertificateUnavailable(alias)
        } else {
            AccessDeniedReason.CertificateRejected(alias)
        }
    }
}
