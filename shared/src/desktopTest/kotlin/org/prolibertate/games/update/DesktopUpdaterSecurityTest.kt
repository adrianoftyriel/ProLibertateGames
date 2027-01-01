package org.prolibertate.games.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

class DesktopUpdaterSecurityTest {

    @Test
    fun `releaseForPlatform propagates sha256 from manifest`() {
        val hash = "a".repeat(64)
        val manifest = LatestManifest(
            tag = "v2.10",
            desktop = LatestDesktopAssets(
                linux = LatestAsset(name = "app.AppImage", url = "https://example.test/app.AppImage", sha256 = hash),
                windows = LatestAsset(name = "app.zip", url = "https://example.test/app.zip", sha256 = hash),
            ),
        )
        assertEquals(hash, releaseForPlatform(manifest, DesktopPlatform.LINUX)?.sha256)
        assertEquals(hash, releaseForPlatform(manifest, DesktopPlatform.WINDOWS)?.sha256)
    }

    @Test
    fun `sanitizeDownloadName strips directory traversal`() {
        assertEquals("app.AppImage", DesktopUpdater.sanitizeDownloadName("../../evil/app.AppImage", "fallback.AppImage"))
        assertEquals("app.zip", DesktopUpdater.sanitizeDownloadName("C:\\temp\\app.zip", "fallback.zip"))
        assertEquals("fallback.zip", DesktopUpdater.sanitizeDownloadName("..", "fallback.zip"))
        assertEquals("fallback.zip", DesktopUpdater.sanitizeDownloadName("", "fallback.zip"))
    }

    @Test
    fun `verifySha256 rejects missing and mismatched hashes and accepts matching hash`() {
        val file = Files.createTempFile("plg-upd-", ".bin").toFile()
        try {
            val content = "hello update".toByteArray()
            file.writeBytes(content)
            val actual = MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }

            assertThrows(IllegalStateException::class.java) { DesktopUpdater.verifySha256(file, null) }
            assertThrows(IllegalStateException::class.java) { DesktopUpdater.verifySha256(file, "") }
            assertThrows(IllegalStateException::class.java) { DesktopUpdater.verifySha256(file, "0".repeat(64)) }
            DesktopUpdater.verifySha256(file, actual.uppercase())
        } finally {
            file.delete()
        }
    }
}
