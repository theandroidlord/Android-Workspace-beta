package com.androidworkspace.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CopilotAuthManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun normalizeAndValidateToken_acceptsValidAndRejectsInvalid() {
        assertEquals("github_pat_1234567890", CopilotAuthManager.normalizeAndValidateToken("  github_pat_1234567890  "))
        assertNull(CopilotAuthManager.normalizeAndValidateToken(""))
        assertNull(CopilotAuthManager.normalizeAndValidateToken("short"))
        assertNull(CopilotAuthManager.normalizeAndValidateToken("ghp_with space_123"))
        assertNull(CopilotAuthManager.normalizeAndValidateToken("ghp_with\nnewline_123"))
        assertNull(CopilotAuthManager.normalizeAndValidateToken("a".repeat(513)))
    }

    @Test
    fun saveReadMaskAndClearToken_roundTripsCleanly() {
        val configDir = tempFolder.newFolder("copilot")
        val tokenFile = File(configDir, CopilotAuthManager.TOKEN_FILE_NAME)

        assertFalse(CopilotAuthManager.hasCredentials(configDir))
        assertNull(CopilotAuthManager.getMaskedPreview(configDir))
        assertEquals(0L, CopilotAuthManager.getAuthSnapshotTimestamp(configDir))

        val saveResult = CopilotAuthManager.saveToken(tokenFile, "github_pat_abcdef1234567890")
        assertTrue(saveResult.isSuccess)
        assertTrue(CopilotAuthManager.hasCredentials(configDir))
        assertEquals("github_pat_abcdef1234567890", CopilotAuthManager.readToken(tokenFile))
        assertTrue(CopilotAuthManager.getAuthSnapshotTimestamp(configDir) > 0L)

        val preview = CopilotAuthManager.getMaskedPreview(configDir)
        assertNotNull(preview)
        assertFalse(preview!!.contains("abcdef123456"))

        val clearResult = CopilotAuthManager.clearAuth(configDir)
        assertTrue(clearResult.isSuccess)
        assertFalse(CopilotAuthManager.hasCredentials(configDir))
        assertNull(CopilotAuthManager.readToken(tokenFile))
    }

    @Test
    fun looksLikeAuthenticatedJson_detectsOAuthAndHostsFormats() {
        assertTrue(CopilotAuthManager.looksLikeAuthenticatedJson("""{"last_logged_in_user":{"login":"octocat"}}"""))
        assertTrue(CopilotAuthManager.looksLikeAuthenticatedJson("""{"logged_in_users":[{"login":"octocat"}]}"""))
        assertTrue(CopilotAuthManager.looksLikeAuthenticatedJson("""{"github.com":{"oauth_token":"gho_12345","user":"octocat"}}"""))
        assertFalse(CopilotAuthManager.looksLikeAuthenticatedJson("""{"theme":"dark"}"""))
        assertFalse(CopilotAuthManager.looksLikeAuthenticatedJson("not json"))
    }

    @Test
    fun getMaskedPreview_extractsGitHubUsernameFromConfig() {
        val configDir = tempFolder.newFolder("copilot_oauth")
        val configFile = File(configDir, "config.json")
        configFile.writeText("""{"last_logged_in_user":{"login":"octocat"}}""")

        assertTrue(CopilotAuthManager.hasCredentials(configDir))
        assertEquals("GitHub (@octocat)", CopilotAuthManager.getMaskedPreview(configDir))
        assertTrue(CopilotAuthManager.clearAuth(configDir).isSuccess)
        assertFalse(CopilotAuthManager.hasCredentials(configDir))
    }
}
