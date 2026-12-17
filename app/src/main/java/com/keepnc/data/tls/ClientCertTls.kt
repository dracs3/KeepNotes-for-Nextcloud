package com.keepnc.data.tls

import java.net.InetAddress
import java.net.Socket
import java.security.KeyStore
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * TLS setup shared by all OkHttp clients: the platform trust manager plus [ClientCertKeyManager].
 *
 * [socketFactory] is stable (OkHttp clients are built once), but delegates to an [SSLContext]
 * that is rebuilt by [reset]. A fresh context comes with an empty TLS session cache, so a session
 * negotiated without (or with another) client certificate can never be resumed afterwards.
 */
class ClientCertTls(
    private val keyManager: ClientCertKeyManager,
    /** Platform trust manager; honours network_security_config.xml (system + user CAs). */
    val trustManager: X509TrustManager = platformTrustManager()
) {
    @Volatile
    private var sslContext: SSLContext = newSslContext()

    val socketFactory: SSLSocketFactory = DelegatingSslSocketFactory { sslContext.socketFactory }

    /** Call after the selected certificate changed. */
    fun reset() {
        keyManager.clearCache()
        sslContext = newSslContext()
    }

    private fun newSslContext(): SSLContext =
        SSLContext.getInstance("TLS").apply {
            init(arrayOf(keyManager), arrayOf(trustManager), null)
        }

    companion object {
        fun platformTrustManager(): X509TrustManager {
            val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            factory.init(null as KeyStore?)
            return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
        }
    }
}

/** [SSLSocketFactory] that always forwards to the factory returned by [current]. */
private class DelegatingSslSocketFactory(
    private val current: () -> SSLSocketFactory
) : SSLSocketFactory() {
    override fun getDefaultCipherSuites(): Array<String> = current().defaultCipherSuites
    override fun getSupportedCipherSuites(): Array<String> = current().supportedCipherSuites

    override fun createSocket(s: Socket?, host: String?, port: Int, autoClose: Boolean): Socket =
        current().createSocket(s, host, port, autoClose)

    override fun createSocket(): Socket = current().createSocket()

    override fun createSocket(host: String?, port: Int): Socket =
        current().createSocket(host, port)

    override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
        current().createSocket(host, port, localHost, localPort)

    override fun createSocket(host: InetAddress?, port: Int): Socket =
        current().createSocket(host, port)

    override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
        current().createSocket(address, port, localAddress, localPort)
}
