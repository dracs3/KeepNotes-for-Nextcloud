package com.keepnc.data.tls

import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import java.security.Principal
import javax.security.auth.x500.X500Principal

class ClientCertKeyManagerTest {

    private val certA = HeldCertificate.Builder().commonName("client-a").build()
    private val certB = HeldCertificate.Builder().commonName("client-b").build()

    private lateinit var keyChain: FakeKeyChainSource
    private var selectedAlias: String? = null
    private lateinit var keyManager: ClientCertKeyManager

    @Before
    fun setUp() {
        keyChain = FakeKeyChainSource().apply {
            entries["a"] = certA
            entries["b"] = certB
        }
        selectedAlias = null
        keyManager = ClientCertKeyManager({ selectedAlias }, keyChain)
    }

    @Test
    fun `without selected alias no certificate is offered`() {
        assertNull(keyManager.chooseClientAlias(arrayOf("RSA", "EC"), null, null))
        assertNull(keyManager.chooseEngineClientAlias(arrayOf("EC"), null, null))
        assertNull(keyManager.getClientAliases("EC", null))
        assertEquals(0, keyChain.privateKeyLookups)
    }

    @Test
    fun `selected alias is offered with its key and chain`() {
        selectedAlias = "a"

        assertEquals("a", keyManager.chooseClientAlias(arrayOf("EC"), null, null))
        assertEquals("a", keyManager.chooseEngineClientAlias(arrayOf("EC"), null, null))
        assertArrayEquals(arrayOf("a"), keyManager.getClientAliases("EC", null))
        assertSame(certA.keyPair.private, keyManager.getPrivateKey("a"))
        assertArrayEquals(arrayOf(certA.certificate), keyManager.getCertificateChain("a"))
    }

    @Test
    fun `accepted issuer list from server is ignored (Cloudflare sends an empty one)`() {
        selectedAlias = "a"
        val emptyIssuers = emptyArray<Principal>()
        val otherIssuers = arrayOf<Principal>(X500Principal("CN=Some Other CA"))

        assertEquals("a", keyManager.chooseClientAlias(arrayOf("EC"), emptyIssuers, null))
        assertEquals("a", keyManager.chooseClientAlias(arrayOf("EC"), otherIssuers, null))
    }

    @Test
    fun `alias is read at handshake time so a new selection applies without rebuilding`() {
        selectedAlias = "a"
        assertEquals("a", keyManager.chooseClientAlias(null, null, null))

        selectedAlias = "b"
        assertEquals("b", keyManager.chooseClientAlias(null, null, null))
        assertSame(certB.keyPair.private, keyManager.getPrivateKey("b"))

        selectedAlias = null
        assertNull(keyManager.chooseClientAlias(null, null, null))
    }

    @Test
    fun `missing or revoked key results in no certificate instead of a crash`() {
        selectedAlias = "deleted-from-system"

        assertNull(keyManager.chooseClientAlias(arrayOf("EC"), null, null))
        assertNull(keyManager.getPrivateKey("deleted-from-system"))
        assertNull(keyManager.getCertificateChain("deleted-from-system"))
    }

    @Test
    fun `key material is cached until clearCache`() {
        selectedAlias = "a"
        repeat(5) { keyManager.chooseClientAlias(null, null, null) }
        keyManager.getPrivateKey("a")
        assertEquals(1, keyChain.privateKeyLookups)

        keyManager.clearCache()
        keyManager.chooseClientAlias(null, null, null)
        assertEquals(2, keyChain.privateKeyLookups)
    }

    @Test
    fun `key and chain are only returned for the selected alias`() {
        selectedAlias = "a"

        assertNull(keyManager.getPrivateKey("b"))
        assertNull(keyManager.getCertificateChain("b"))
        assertNull(keyManager.getPrivateKey(null))
    }

    @Test
    fun `server side methods are never used and return null`() {
        selectedAlias = "a"

        assertNull(keyManager.getServerAliases("EC", null))
        assertNull(keyManager.chooseServerAlias("EC", null, null))
        assertNull(keyManager.chooseEngineServerAlias("EC", null, null))
    }
}
