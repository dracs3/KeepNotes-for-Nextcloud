package com.keepnc.data.tls

import com.keepnc.data.settings.SettingsStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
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
    private val connectionPool: ConnectionPool
) {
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
}
