package org.prolibertate.games.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.prolibertate.games.i18n.EnglishStringsRule

class GameInviteTest {

    @get:Rule val strings = EnglishStringsRule()

    @Test
    fun `web invite URL round-trips with default port omitted`() {
        val invite = GameInvite(
            address = "192.168.1.42",
            port = DEFAULT_HOST_PORT,
            gameId = "catan",
            hostName = "Alice",
        )
        val url = invite.toWebUrl(devBuild = false)
        assertEquals(
            "https://apps.saskvalleytech.com/plg/join?host=192.168.1.42&game=catan&by=Alice",
            url,
        )
        assertFalse("dev flag should be absent for production", url.contains("dev=1"))
        assertEquals(invite, parseGameInvite(url))
    }

    @Test
    fun `web invite URL includes custom port and dev flag when set`() {
        val invite = GameInvite(
            address = "192.168.43.1",
            port = 51234,
            gameId = "sequence",
            hostName = "Bob",
        )
        val url = invite.toWebUrl(devBuild = true)
        assertEquals(
            "https://apps.saskvalleytech.com/plg/join?host=192.168.43.1&port=51234&game=sequence&by=Bob&dev=1",
            url,
        )
        assertEquals(invite, parseGameInvite(url))
    }

    @Test
    fun `deep links use plg for production and plg-dev for dev builds`() {
        val invite = GameInvite(
            address = "10.0.0.12",
            port = DEFAULT_HOST_PORT,
            gameId = "euchre",
            hostName = "Cara",
        )
        val prodLink = invite.toDeepLink(devBuild = false)
        val devLink = invite.toDeepLink(devBuild = true)

        assertTrue(prodLink.startsWith("plg://join?"))
        assertTrue(devLink.startsWith("plg-dev://join?"))
        assertEquals(invite, parseGameInvite(prodLink))
        assertEquals(invite, parseGameInvite(devLink))
    }

    @Test
    fun `alternate project domain parses as a valid invite URL`() {
        val parsed = parseGameInvite(
            "https://plg.wallacenet.ca/join?host=192.168.0.15&port=48000&game=hearts&by=Dan",
        )
        assertEquals(
            GameInvite(address = "192.168.0.15", port = 48000, gameId = "hearts", hostName = "Dan"),
            parsed,
        )
    }

    @Test
    fun `special characters and unicode in host name round-trip cleanly`() {
        val invite = GameInvite(
            address = "192.168.1.99",
            port = DEFAULT_HOST_PORT,
            gameId = "catan",
            hostName = "José & María's Table? #1=best",
        )
        val url = invite.toWebUrl(devBuild = false)
        assertEquals(invite, parseGameInvite(url))
        assertEquals(invite, parseGameInvite(invite.toDeepLink(devBuild = false)))
    }

    @Test
    fun `full formatted share text parses back to the exact invite`() {
        val invite = GameInvite(
            address = "192.168.43.1",
            port = 50001,
            gameId = "catan",
            hostName = "Alice",
        )
        val message = formatInviteShareText(invite, gameTitle = "Katan", devBuild = false)
        assertTrue(message.contains("Alice"))
        assertTrue(message.contains("Katan"))
        assertTrue(message.contains("192.168.43.1:50001"))
        assertTrue(message.contains("https://apps.saskvalleytech.com/plg/join?"))

        assertEquals(invite, parseGameInvite(message))
    }

    @Test
    fun `share text falls back gracefully when host or game title is missing`() {
        val bare = GameInvite(address = "192.168.1.10")
        val text = formatInviteShareText(bare, gameTitle = null, devBuild = false)
        assertTrue(text.contains("Join my game on Pro Libertate Games!"))
        assertTrue(text.contains("192.168.1.10"))
        assertFalse(text.contains(":$DEFAULT_HOST_PORT"))
        assertEquals(bare, parseGameInvite(text))

        val gameOnly = formatInviteShareText(bare, gameTitle = "Chess", devBuild = false)
        assertTrue(gameOnly.contains("Join my game of Chess on Pro Libertate Games!"))

        val hostOnly = formatInviteShareText(bare.copy(hostName = "Eve"), gameTitle = null, devBuild = false)
        assertTrue(hostOnly.contains("Join Eve's game on Pro Libertate Games!"))
    }

    @Test
    fun `share subject names the game when known`() {
        assertEquals("Join my Katan game", formatInviteSubject("Katan"))
        assertEquals("Join my game on Pro Libertate Games", formatInviteSubject(null))
        assertEquals("Join my game on Pro Libertate Games", formatInviteSubject("   "))
    }

    @Test
    fun `trailing punctuation after a URL in chat text is ignored`() {
        val parsed = parseGameInvite(
            "Come play! (plg://join?host=192.168.1.5&game=chess&by=Frank).",
        )
        assertEquals(
            GameInvite(address = "192.168.1.5", port = DEFAULT_HOST_PORT, gameId = "chess", hostName = "Frank"),
            parsed,
        )
    }

    @Test
    fun `plain manual addresses still parse as invites`() {
        assertEquals(GameInvite("192.168.43.1", DEFAULT_HOST_PORT), parseGameInvite("192.168.43.1"))
        assertEquals(GameInvite("192.168.43.1", 50000), parseGameInvite("192.168.43.1:50000"))
        assertEquals(GameInvite("pixel-9.local", DEFAULT_HOST_PORT), parseGameInvite("  pixel-9.local  "))
    }

    @Test
    fun `invalid URLs and malformed addresses are refused`() {
        assertNull(parseGameInvite(""))
        assertNull(parseGameInvite("   "))
        assertNull(parseGameInvite("https://example.com/join?host=192.168.1.5"))
        assertNull(parseGameInvite("https://apps.saskvalleytech.com/plg/"))
        assertNull(parseGameInvite("plg://other?host=192.168.1.5"))
        assertNull(parseGameInvite("plg://join?game=catan"))
        assertNull(parseGameInvite("plg://join?host=192.168.1.5&port=0"))
        assertNull(parseGameInvite("plg://join?host=192.168.1.5&port=70000"))
        assertNull(parseGameInvite("plg://join?host=192.168.1.5&port=abc"))
        assertNull(parseGameInvite("192.168.43.1 20:47654"))
    }

    @Test
    fun `host query parameter with inline port is accepted when port param is absent`() {
        val parsed = parseGameInvite("plg://join?host=192.168.1.7:49000&by=Grace")
        assertNotNull(parsed)
        assertEquals(GameInvite("192.168.1.7", 49000, gameId = null, hostName = "Grace"), parsed)
    }
}
