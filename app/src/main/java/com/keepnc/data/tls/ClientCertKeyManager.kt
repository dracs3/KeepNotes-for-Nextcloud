package com.keepnc.data.tls

import java.net.Socket
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.X509Certificate
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedKeyManager

/**
 * Supplies the user's selected client certificate during the TLS handshake (mTLS).
 *
 * - The alias is read from [aliasProvider] at handshake time, not at construction time, so the
 *   app-wide OkHttp singletons pick up a newly selected certificate without being rebuilt.
 * - The list of accepted issuers sent by the server is deliberately ignored: proxies such as
 *   Cloudflare send an empty list, and the user chose this certificate explicitly.
 * - If no alias is selected, or the key is gone (deleted, access revoked), no certificate is
 *   sent. The handshake then proceeds without one and the server decides (typically HTTP 403).
 */
class ClientCertKeyManager(
    private val aliasProvider: () -> String?,
    private val keyChain: KeyChainSource
) : X509ExtendedKeyManager() {

    private class Entry(
        val alias: String,
        val key: PrivateKey,
        val chain: Array<X509Certificate>
    )

    @Volatile
    private var cached: Entry? = null

    /** Forgets the cached key material, e.g. after the user selected another certificate. */
    fun clearCache() {
        cached = null
    }

    private fun currentEntry(): Entry? {
        val alias = aliasProvider() ?: return null
        cached?.takeIf { it.alias == alias }?.let { return it }

        synchronized(this) {
            cached?.takeIf { it.alias == alias }?.let { return it }
            val key = keyChain.getPrivateKey(alias) ?: return null
            val chain = keyChain.getCertificateChain(alias)?.takeIf { it.isNotEmpty() } ?: return null
            return Entry(alias, key, chain).also { cached = it }
        }
    }

    // --- Client side: used by OkHttp -------------------------------------------------------

    override fun chooseClientAlias(
        keyType: Array<out String>?,
        issuers: Array<out Principal>?,
        socket: Socket?
    ): String? = currentEntry()?.alias

    override fun chooseEngineClientAlias(
        keyType: Array<out String>?,
        issuers: Array<out Principal>?,
        engine: SSLEngine?
    ): String? = currentEntry()?.alias

    override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? =
        currentEntry()?.let { arrayOf(it.alias) }

    override fun getCertificateChain(alias: String?): Array<X509Certificate>? =
        currentEntry()?.takeIf { it.alias == alias }?.chain

    override fun getPrivateKey(alias: String?): PrivateKey? =
        currentEntry()?.takeIf { it.alias == alias }?.key

    // --- Server side: never used by this app ------------------------------------------------

    override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null

    override fun chooseServerAlias(
        keyType: String?,
        issuers: Array<out Principal>?,
        socket: Socket?
    ): String? = null

    override fun chooseEngineServerAlias(
        keyType: String?,
        issuers: Array<out Principal>?,
        engine: SSLEngine?
    ): String? = null
}
