package com.keepnc.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerUrlUtilsTest {

    @Test
    fun `normalizeServerUrl handles standard root domain`() {
        assertEquals("https://example.com", ServerUrlUtils.normalizeServerUrl("https://example.com"))
        assertEquals("https://example.com", ServerUrlUtils.normalizeServerUrl("https://example.com/"))
        assertEquals("https://example.com", ServerUrlUtils.normalizeServerUrl("  https://example.com/  "))
    }

    @Test
    fun `normalizeServerUrl handles subfolders and trailing slashes`() {
        assertEquals("https://example.com/nextcloud", ServerUrlUtils.normalizeServerUrl("https://example.com/nextcloud"))
        assertEquals("https://example.com/nextcloud", ServerUrlUtils.normalizeServerUrl("https://example.com/nextcloud/"))
        assertEquals("https://example.com/sub/nc", ServerUrlUtils.normalizeServerUrl("https://example.com/sub/nc/"))
    }

    @Test
    fun `normalizeServerUrl removes redundant index php and app paths`() {
        assertEquals("https://example.com/nextcloud", ServerUrlUtils.normalizeServerUrl("https://example.com/nextcloud/index.php"))
        assertEquals("https://example.com/nextcloud", ServerUrlUtils.normalizeServerUrl("https://example.com/nextcloud/index.php/"))
        assertEquals("https://example.com/nextcloud", ServerUrlUtils.normalizeServerUrl("https://example.com/nextcloud/index.php/apps/notes"))
        assertEquals("https://example.com/nextcloud", ServerUrlUtils.normalizeServerUrl("https://example.com/nextcloud/apps/notes"))
        assertEquals("https://example.com", ServerUrlUtils.normalizeServerUrl("https://example.com/index.php"))
    }

    @Test
    fun `reconcileUrl preserves subpath when Nextcloud strips it from poll endpoint`() {
        val base = "https://domain.name/folder"
        val returnedEndpoint = "https://domain.name/index.php/login/v2/poll"

        val result = ServerUrlUtils.reconcileUrl(base, returnedEndpoint)
        assertEquals("https://domain.name/folder/index.php/login/v2/poll", result)
    }

    @Test
    fun `reconcileUrl does not duplicate subpath when already present in returned endpoint`() {
        val base = "https://domain.name/folder"
        val returnedEndpoint = "https://domain.name/folder/index.php/login/v2/poll"

        val result = ServerUrlUtils.reconcileUrl(base, returnedEndpoint)
        assertEquals("https://domain.name/folder/index.php/login/v2/poll", result)
    }

    @Test
    fun `reconcileUrl upgrades HTTP to HTTPS if base is HTTPS`() {
        val base = "https://domain.name/folder"
        val returnedEndpoint = "http://domain.name/index.php/login/v2/poll"

        val result = ServerUrlUtils.reconcileUrl(base, returnedEndpoint)
        assertEquals("https://domain.name/folder/index.php/login/v2/poll", result)
    }

    @Test
    fun `reconcileUrl replaces internal docker host with trusted base host`() {
        val base = "https://domain.name/folder"
        val returnedEndpoint = "http://nextcloud-backend:80/index.php/login/v2/poll"

        val result = ServerUrlUtils.reconcileUrl(base, returnedEndpoint)
        assertEquals("https://domain.name/folder/index.php/login/v2/poll", result)
    }

    @Test
    fun `reconcileUrl resolves relative endpoint without duplicate subpath`() {
        val base = "https://domain.name/folder"
        val relative1 = "/index.php/login/v2/poll"
        val relative2 = "/folder/index.php/login/v2/poll"

        assertEquals("https://domain.name/folder/index.php/login/v2/poll", ServerUrlUtils.reconcileUrl(base, relative1))
        assertEquals("https://domain.name/folder/index.php/login/v2/poll", ServerUrlUtils.reconcileUrl(base, relative2))
    }

    @Test
    fun `reconcileUrl restores subpath in creds server response`() {
        val base = "https://domain.name/folder"
        val returnedServer = "https://domain.name"

        val result = ServerUrlUtils.reconcileUrl(base, returnedServer)
        assertEquals("https://domain.name/folder", result)
    }

    @Test
    fun `reconcileUrl works cleanly with standard root domains`() {
        val base = "https://example.com"
        val returnedEndpoint = "https://example.com/index.php/login/v2/poll"
        val returnedServer = "https://example.com"

        assertEquals("https://example.com/index.php/login/v2/poll", ServerUrlUtils.reconcileUrl(base, returnedEndpoint))
        assertEquals("https://example.com", ServerUrlUtils.reconcileUrl(base, returnedServer))
    }

    @Test
    fun `buildNoteShareUrl builds URL for root domain and default Notes folder`() {
        val url = ServerUrlUtils.buildNoteShareUrl(
            serverUrl = "https://example.com",
            serverId = 42L
        )
        assertEquals(
            "https://example.com/apps/files/files/42?dir=%2FNotes&editing=false&opendetails=true",
            url
        )
    }

    @Test
    fun `buildNoteShareUrl preserves subfolder and handles nested category and custom notesPath`() {
        val url = ServerUrlUtils.buildNoteShareUrl(
            serverUrl = "https://domain.name/nextcloud/",
            serverId = 123L,
            notesPath = "My Notes/Archive",
            category = "Work/Q4 Plan"
        )
        assertEquals(
            "https://domain.name/nextcloud/apps/files/files/123?dir=%2FMy%20Notes%2FArchive%2FWork%2FQ4%20Plan&editing=false&opendetails=true",
            url
        )
    }

    @Test
    fun `buildNoteShareUrl handles empty notesPath as Nextcloud root dir`() {
        val url = ServerUrlUtils.buildNoteShareUrl(
            serverUrl = "https://example.com",
            serverId = 7L,
            notesPath = "",
            category = ""
        )
        assertEquals(
            "https://example.com/apps/files/files/7?dir=%2F&editing=false&opendetails=true",
            url
        )
    }

    @Test
    fun `buildNoteShareUrl encodes non-ASCII category names`() {
        val url = ServerUrlUtils.buildNoteShareUrl(
            serverUrl = "https://example.com",
            serverId = 9L,
            notesPath = "Notes",
            category = "Работа"
        )
        assertEquals(
            "https://example.com/apps/files/files/9?dir=%2FNotes%2F%D0%A0%D0%B0%D0%B1%D0%BE%D1%82%D0%B0&editing=false&opendetails=true",
            url
        )
    }

    @Test
    fun `buildNoteShareUrl returns null for invalid serverUrl or serverId`() {
        assertNull(ServerUrlUtils.buildNoteShareUrl("", 10L))
        assertNull(ServerUrlUtils.buildNoteShareUrl("   ", 10L))
        assertNull(ServerUrlUtils.buildNoteShareUrl("https://example.com", 0L))
        assertNull(ServerUrlUtils.buildNoteShareUrl("https://example.com", -5L))
    }
}
