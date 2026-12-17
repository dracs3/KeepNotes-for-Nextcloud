package com.keepnc.data.tls

import kotlinx.coroutines.runBlocking
import okhttp3.ConnectionPool
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class ClientCertManagerTest {

    private lateinit var keyChain: FakeKeyChainSource
    private lateinit var settings: InMemorySettings
    private lateinit var manager: ClientCertManager

    @Before
    fun setUp() {
        keyChain = FakeKeyChainSource().apply {
            entries["a"] = HeldCertificate.Builder().commonName("client-a").build()
        }
        settings = InMemorySettings()
        val tls = ClientCertTls(
            ClientCertKeyManager({ settings.getClientCertAlias() }, keyChain),
            ClientCertTls.platformTrustManager()
        )
        manager = ClientCertManager(settings, tls, ConnectionPool(), keyChain)
    }

    @Test
    fun `diagnose reports no certificate when none is selected`() = runBlocking {
        assertEquals(AccessDeniedReason.NoCertificateSelected, manager.diagnoseAccessDenied())
    }

    @Test
    fun `diagnose reports rejected when the selected certificate is available`() = runBlocking {
        manager.setSelectedAlias("a")
        assertEquals(AccessDeniedReason.CertificateRejected("a"), manager.diagnoseAccessDenied())
    }

    @Test
    fun `diagnose reports unavailable when the certificate was deleted from the system`() = runBlocking {
        manager.setSelectedAlias("a")
        keyChain.entries.remove("a")
        assertEquals(AccessDeniedReason.CertificateUnavailable("a"), manager.diagnoseAccessDenied())
    }
}
