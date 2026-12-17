package com.keepnc.data.tls

import android.content.Context
import android.security.KeyChain
import android.security.KeyChainException
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.PrivateKey
import java.security.cert.X509Certificate
import javax.inject.Inject

/**
 * Read access to a client certificate (private key + chain) by alias.
 *
 * Abstracted behind an interface so [ClientCertKeyManager] can be unit-tested on the JVM
 * without the Android KeyChain.
 */
interface KeyChainSource {
    /** Returns the private key for [alias], or null if it is missing or access was revoked. */
    fun getPrivateKey(alias: String): PrivateKey?

    /** Returns the certificate chain (leaf first) for [alias], or null if unavailable. */
    fun getCertificateChain(alias: String): Array<X509Certificate>?
}

/**
 * [KeyChainSource] backed by the system-wide Android KeyChain
 * ("VPN & app user certificates" in the Android settings).
 *
 * The app can only read an alias after the user granted access once via
 * [KeyChain.choosePrivateKeyAlias]. Both calls block and must never run on the main thread;
 * they are invoked from OkHttp's network threads during the TLS handshake.
 */
class AndroidKeyChainSource @Inject constructor(
    @ApplicationContext private val context: Context
) : KeyChainSource {

    override fun getPrivateKey(alias: String): PrivateKey? = readSafely(alias) {
        KeyChain.getPrivateKey(context, alias)
    }

    override fun getCertificateChain(alias: String): Array<X509Certificate>? = readSafely(alias) {
        KeyChain.getCertificateChain(context, alias)
    }

    private fun <T> readSafely(alias: String, block: () -> T?): T? =
        try {
            block()
        } catch (e: KeyChainException) {
            Log.w(TAG, "Client certificate '$alias' is not accessible: ${e.message}")
            null
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        }

    private companion object {
        const val TAG = "AndroidKeyChainSource"
    }
}
