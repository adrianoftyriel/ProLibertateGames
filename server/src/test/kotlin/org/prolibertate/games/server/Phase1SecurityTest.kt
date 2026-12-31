package org.prolibertate.games.server

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.GameRegistry
import org.prolibertate.games.game.engine.GameRules
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.net.online.AdminCreateUserRequest
import org.prolibertate.games.net.online.AdminUpdateUserRequest
import org.prolibertate.games.net.online.MfaPolicy
import java.io.File
import java.nio.file.Files

class Phase1SecurityTest {

    private fun testConfig(dir: File, trustProxy: Boolean = true): ServerConfig = ServerConfig(
        host = "127.0.0.1",
        port = 0,
        dbPath = File(dir, "test.db").absolutePath,
        staticDir = File(dir, "no-static"),
        audioDir = File(dir, "no-audio"),
        publicUrl = "https://app.example.test",
        trustProxy = trustProxy,
        sessionTtlDays = 7,
        finishedRoomTtlHours = 72,
    )

    @Test
    fun `spoofed leftmost X-Forwarded-For cannot bypass login rate limit`() = testApplication {
        val dir = Files.createTempDirectory("plg-sec1-xff").toFile()
        val db = Database(File(dir, "test.db").absolutePath)
        val auth = AuthService(db, sessionTtlDays = 7)
        val rooms = RoomManager(db, finishedRoomTtlHours = 72)
        auth.setupFirstAdmin("admin", "Admin", "supersecret123")

        application {
            configurePlgServer(testConfig(dir), auth, rooms)
        }

        try {
            var got429 = 0
            for (i in 1..25) {
                val resp = client.post("/api/auth/login") {
                    contentType(ContentType.Application.Json)
                    // Client spoofs leftmost IP; proxy appends the real IP on the right.
                    header("X-Forwarded-For", "198.51.100.$i, 203.0.113.42")
                    setBody("""{"username":"nobody","password":"wrongpassword"}""")
                }
                if (resp.status == HttpStatusCode.TooManyRequests) got429++
            }
            assertTrue("Expected rate limit (429) despite spoofed leftmost XFF", got429 >= 5)
        } finally {
            rooms.shutdown()
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `mfa challenge is deleted after 5 failed attempts`() {
        val dir = Files.createTempDirectory("plg-sec1-mfa").toFile()
        val db = Database(File(dir, "test.db").absolutePath)
        val auth = AuthService(db, sessionTtlDays = 7)
        try {
            auth.setupFirstAdmin("admin", "Admin", "supersecret123")
            auth.setMfaPolicy(MfaPolicy.REQUIRED_ADMINS)
            val enroll = auth.login("admin", "supersecret123", "10.0.0.1")
            val challenge = enroll.challengeToken!!
            val realCode = Totp.codeAt(enroll.totpSecret!!)
            val wrongCode = if (realCode == "000000") "111111" else "000000"

            repeat(5) {
                try {
                    auth.verifyMfaChallenge(challenge, wrongCode, "10.0.0.1")
                    fail("Expected 401 on wrong TOTP code")
                } catch (e: AuthException) {
                    assertEquals(401, e.statusCode)
                }
            }

            // Even the real code must now fail because the challenge was deleted.
            try {
                auth.verifyMfaChallenge(challenge, realCode, "10.0.0.1")
                fail("Expected challenge to be deleted after 5 failures")
            } catch (e: AuthException) {
                assertEquals(401, e.statusCode)
            }
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `password reset and mfa reset revoke existing sessions`() {
        val dir = Files.createTempDirectory("plg-sec1-sess").toFile()
        val db = Database(File(dir, "test.db").absolutePath)
        val auth = AuthService(db, sessionTtlDays = 7)
        try {
            val (admin, _) = auth.setupFirstAdmin("admin", "Admin", "supersecret123")
            val alice = auth.createUser(AdminCreateUserRequest("alice", displayName = "Alice", password = "alicepass123"))

            val token1 = auth.login("alice", "alicepass123", "10.0.0.2").token!!
            auth.updateUser(alice.id, AdminUpdateUserRequest(newPassword = "newpassword123"), admin.id)
            assertNull("Password reset must invalidate old sessions", auth.authenticate(token1))

            val token2 = auth.login("alice", "newpassword123", "10.0.0.2").token!!
            val setup = auth.setupMfaForUser(auth.authenticate(token2)!!)
            auth.confirmMfaForUser(auth.authenticate(token2)!!, Totp.codeAt(setup.secret))
            auth.updateUser(alice.id, AdminUpdateUserRequest(resetMfa = true), admin.id)
            assertNull("MFA reset must invalidate old sessions", auth.authenticate(token2))
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `security headers are set and malformed json returns safe 400`() = testApplication {
        val dir = Files.createTempDirectory("plg-sec1-hdr").toFile()
        val db = Database(File(dir, "test.db").absolutePath)
        val auth = AuthService(db, sessionTtlDays = 7)
        val rooms = RoomManager(db, finishedRoomTtlHours = 72)

        application {
            configurePlgServer(testConfig(dir), auth, rooms)
        }

        try {
            val health = client.get("/healthz")
            assertEquals("nosniff", health.headers["X-Content-Type-Options"])
            assertEquals("DENY", health.headers["X-Frame-Options"])
            assertEquals("no-referrer", health.headers["Referrer-Policy"])
            assertTrue(health.headers["Content-Security-Policy"]?.contains("frame-ancestors 'none'") == true)

            val bad = client.post("/api/auth/login") {
                contentType(ContentType.Application.Json)
                setBody("{not valid json")
            }
            assertEquals(HttpStatusCode.BadRequest, bad.status)
            val body = bad.bodyAsText()
            assertFalse("Error must not leak internal class names: $body", body.contains("kotlinx") || body.contains("Exception"))
        } finally {
            rooms.shutdown()
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `viewFor strips match seed from all hidden-info and dice games`() {
        val secretSeed = 987654321777L
        val targetIds = setOf(
            GameCatalog.EUCHRE,
            GameCatalog.KAISER,
            GameCatalog.HEARTS,
            GameCatalog.WIZARD,
            GameCatalog.PRESIDENT,
            GameCatalog.GOLF,
            GameCatalog.SEQUENCE,
            GameCatalog.CRAZY_EIGHTS,
            GameCatalog.CRIBBAGE,
            GameCatalog.CORONATION,
            GameCatalog.TAYU,
            GameCatalog.CATAN,
            GameCatalog.STARFARERS,
            GameCatalog.BACKGAMMON,
        )
        val seedStr = secretSeed.toString()

        for (id in targetIds) {
            val reg = GameRegistry.byId(id) ?: error("Missing game $id")
            @Suppress("UNCHECKED_CAST")
            val rules = reg.rules as GameRules<Any, Any>
            val count = GameRegistry.seatCountFor(id, "{}")
            val config = TableConfig(
                gameId = id,
                seats = (0 until count).map {
                    PlayerSlot(it, "P$it", PlayerKind.AI, GameRegistry.teamForSeat(id, it, count))
                },
                optionsJson = "{}",
                seed = secretSeed,
            )
            val initial = rules.initialState(config)
            for (seat in 0 until count) {
                val redacted = rules.viewFor(initial, seat)
                val encoded = rules.encodeState(redacted)
                assertFalse(
                    "Game $id seat $seat leaked real seed $seedStr in viewFor!",
                    encoded.contains(seedStr),
                )
            }
        }
    }
}
