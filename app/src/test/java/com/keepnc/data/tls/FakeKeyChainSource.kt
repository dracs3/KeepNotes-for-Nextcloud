package com.keepnc.data.tls

import okhttp3.tls.HeldCertificate
import java.security.PrivateKey
import java.security.cert.X509Certificate

/** In-memory stand-in for the Android KeyChain: alias -> certificate with private key. */
class FakeKeyChainSource : KeyChainSource {
    val entries = mutableMapOf<String, HeldCertificate>()

    /** Number of private-key lookups, to verify caching. */
    var privateKeyLookups = 0
        private set

    override fun getPrivateKey(alias: String): PrivateKey? {
        privateKeyLookups++
        return entries[alias]?.keyPair?.private
    }

    override fun getCertificateChain(alias: String): Array<X509Certificate>? =
        entries[alias]?.let { arrayOf(it.certificate) }
}
