package com.keepnc.data.tls

import com.keepnc.data.settings.SettingsStorage
import kotlinx.coroutines.runBlocking
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * End-to-end mTLS tests: real TLS handshakes between OkHttp (configured like in AppModule)
 * and a local HTTPS server that behaves like Cloudflare with an mTLS WAF rule:
 * - the handshake succeeds with or without a client certificate,
 * - no list of accepted certificate issuers is sent,
 * - requests without a client certificate get HTTP 403.
 */
class ClientCertTlsTest {

    private val rootCa = HeldCertificate.Builder()
        .certificateAuthority(0)
        .commonName("Test Root CA")
        .build()

    private val localhost = InetAddress.getByName("localhost").canonicalHostName

    private val serverCert = HeldCertificate.Builder()
        .commonName("localhost")
        .addSubjectAlternativeName(localhost)
        .addSubjectAlternativeName("localhost")
        .signedBy(rootCa)
        .build()

    private val clientA = HeldCertificate.Builder().commonName("client-a").signedBy(rootCa).build()
    private val clientB = HeldCertificate.Builder().commonName("client-b").signedBy(rootCa).build()

    private lateinit var server: MockWebServer
    private lateinit var keyChain: FakeKeyChainSource
    private lateinit var settings: InMemorySettings
    private lateinit var manager: ClientCertManager
    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        server = MockWebServer().apply {
            useHttps(cloudflareLikeServerContext().socketFactory, false)
            requestClientAuth() // "want", not "need": handshake also works without certificate
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val peer = request.handshake?.peerCertificates?.firstOrNull() as? X509Certificate
                        ?: return MockResponse().setResponseCode(403).setBody("no client certificate")
                    return MockResponse().setBody(peer.subjectX500Principal.name)
                }
            }
            start()
        }

        keyChain = FakeKeyChainSource().apply {
            entries["a"] = clientA
            entries["b"] = clientB
        }
        settings = InMemorySettings()

        val clientTrust = HandshakeCertificates.Builder()
            .addTrustedCertificate(rootCa.certificate)
            .build()
            .trustManager
        val tls = ClientCertTls(
            ClientCertKeyManager({ settings.getClientCertAlias() }, keyChain),
            clientTrust
        )
        val pool = ConnectionPool()
        manager = ClientCertManager(settings, tls, pool)

        // Same setup as both clients in AppModule
        client = OkHttpClient.Builder()
            .connectionPool(pool)
            .sslSocketFactory(tls.socketFactory, tls.trustManager)
            .build()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `without client certificate the server answers 403`() {
        assertEquals(403, get().first)
    }

    @Test
    fun `selected client certificate is sent and accepted`() = runBlocking {
        manager.setSelectedAlias("a")

        val (code, body) = get()
        assertEquals(200, code)
        assertEquals("CN=client-a", body)
    }

    @Test
    fun `switching certificate applies to the next request without rebuilding the client`() = runBlocking {
        manager.setSelectedAlias("a")
        assertEquals("CN=client-a", get().second)

        manager.setSelectedAlias("b")
        assertEquals("CN=client-b", get().second)
    }

    @Test
    fun `removing the certificate is not bypassed by connection reuse or session resumption`() = runBlocking {
        manager.setSelectedAlias("a")
        assertEquals(200, get().first)

        manager.setSelectedAlias(null)
        assertEquals(403, get().first)
    }

    @Test
    fun `certificate deleted from the system leads to 403 instead of a crash`() = runBlocking {
        manager.setSelectedAlias("a")
        keyChain.entries.remove("a")
        manager.setSelectedAlias("a") // e.g. app restart: cache is empty, key is gone

        assertEquals(403, get().first)
    }

    @Test
    fun `selection is persisted in settings`() = runBlocking {
        manager.setSelectedAlias("b")
        assertEquals("b", settings.getClientCertAlias())
        assertEquals("b", manager.getSelectedAlias())

        manager.setSelectedAlias(null)
        assertEquals(null, settings.getClientCertAlias())
    }

    private fun get(): Pair<Int, String> =
        client.newCall(Request.Builder().url(server.url("/index.php/login/v2")).build())
            .execute()
            .use { it.code to it.body!!.string() }

    /**
     * Server TLS context like Cloudflare: presents its certificate, requests a client certificate
     * but sends an empty accepted-issuer list and lets the application layer decide (403).
     */
    private fun cloudflareLikeServerContext(): SSLContext {
        val serverKeyManager = HandshakeCertificates.Builder()
            .heldCertificate(serverCert, rootCa.certificate)
            .build()
            .keyManager
        val acceptAnyClient = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) =
                throw UnsupportedOperationException()
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return SSLContext.getInstance("TLS").apply {
            init(arrayOf(serverKeyManager), arrayOf(acceptAnyClient), null)
        }
    }

    /** SettingsStorage replacement that keeps the alias in memory. */
    private class InMemorySettings : SettingsStorage() {
        private var alias: String? = null
        override fun getClientCertAlias(): String? = alias
        override fun setClientCertAlias(alias: String?) {
            this.alias = alias?.takeIf { it.isNotBlank() }
        }
    }
}
