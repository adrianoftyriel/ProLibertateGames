package org.prolibertate.games.server

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.prolibertate.games.net.online.AdminCreateUserRequest
import org.prolibertate.games.net.online.AdminUpdateUserRequest
import org.prolibertate.games.net.online.MfaPolicy
import org.prolibertate.games.net.online.UserRole
import java.io.File
import java.nio.file.Files

class Phase2SecurityTest {

    private fun testConfig(dir: File, setupToken: String = ""): ServerConfig = ServerConfig(
        host = "127.0.0.1",
        port = 0,
        dbPath = File(dir, "test.db").absolutePath,
        staticDir = File(dir, "no-static"),
        audioDir = File(dir, "no-audio"),
        publicUrl = "https://app.example.test",
        trustProxy = true,
        sessionTtlDays = 7,
        finishedRoomTtlHours = 72,
        setupToken = setupToken,
    )

    @Test
    fun `replacing enrolled mfa requires password and current totp and revokes other sessions`() {
        val dir = Files.createTempDirectory("plg-sec2-mfa").toFile()
        val db = Database(File(dir, "test.db").absolutePath)
        val auth = AuthService(db, sessionTtlDays = 7)
        try {
            auth.setupFirstAdmin("admin", "Admin", "supersecret123")
            val tok1 = auth.login("admin", "supersecret123", "10.0.0.1").token!!
            val tok2 = auth.login("admin", "supersecret123", "10.0.0.2").token!!
            val u1 = auth.authenticate(tok1)!!

            // Initial enrollment (MFA not yet enabled)
            val setup1 = auth.setupMfaForUser(u1)
            val code1 = Totp.codeAt(setup1.secret, nowSeconds = 1_700_000_000L)
            // Use current time for actual confirm
            val nowCode1 = Totp.codeAt(setup1.secret)
            val enrolled = auth.confirmMfaForUser(u1, nowCode1, keepSessionToken = tok1)
            assertTrue(enrolled.mfaEnabled)
            assertNotNull(code1)
            assertNotNull("Current session stays alive", auth.authenticate(tok1))
            assertNull("Other session revoked on MFA enable", auth.authenticate(tok2))

            // Session-only replacement must fail without password + current code
            try {
                auth.setupMfaForUser(enrolled)
                fail("Expected 401 when replacing MFA without password and current code")
            } catch (e: AuthException) {
                assertEquals(401, e.statusCode)
            }
            // Also fails with wrong password
            try {
                auth.setupMfaForUser(enrolled, currentPassword = "wrongpassword", currentTotpCode = nowCode1)
                fail("Expected 401 with wrong password")
            } catch (e: AuthException) {
                assertEquals(401, e.statusCode)
            }
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `enrollment logins generate distinct per-challenge secrets`() {
        val dir = Files.createTempDirectory("plg-sec2-enroll").toFile()
        val db = Database(File(dir, "test.db").absolutePath)
        val auth = AuthService(db, sessionTtlDays = 7)
        try {
            auth.setupFirstAdmin("admin", "Admin", "supersecret123")
            auth.setMfaPolicy(MfaPolicy.REQUIRED_ADMINS)
            val e1 = auth.login("admin", "supersecret123", "10.0.0.1")
            val e2 = auth.login("admin", "supersecret123", "10.0.0.2")
            assertTrue(e1.mfaEnrollmentRequired && e2.mfaEnrollmentRequired)
            assertNotEquals("Enrollment secret must be fresh per challenge", e1.totpSecret, e2.totpSecret)
            // Challenge 1 can still enroll with its own secret
            val res = auth.verifyMfaChallenge(e1.challengeToken!!, Totp.codeAt(e1.totpSecret!!), "10.0.0.1")
            assertNotNull(res.token)
            assertTrue(res.user!!.mfaEnabled)
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `query token is rejected on rest and setup token gates first admin`() = testApplication {
        val dir = Files.createTempDirectory("plg-sec2-tok").toFile()
        val db = Database(File(dir, "test.db").absolutePath)
        val auth = AuthService(db, sessionTtlDays = 7)
        val rooms = RoomManager(db, finishedRoomTtlHours = 72)

        application {
            configurePlgServer(testConfig(dir, setupToken = "init-secret"), auth, rooms)
        }

        try {
            val badSetup = client.post("/api/auth/setup-admin") {
                contentType(ContentType.Application.Json)
                setBody("""{"username":"admin","displayName":"Admin","password":"supersecret123"}""")
            }
            assertEquals(HttpStatusCode.Forbidden, badSetup.status)

            val okSetup = client.post("/api/auth/setup-admin") {
                contentType(ContentType.Application.Json)
                header("X-Setup-Token", "init-secret")
                setBody("""{"username":"admin","displayName":"Admin","password":"supersecret123"}""")
            }
            assertEquals(HttpStatusCode.Created, okSetup.status)
            val tok = auth.login("admin", "supersecret123", "10.0.0.1").token!!

            val queryAttempt = client.get("/api/rooms?token=$tok")
            assertEquals("Query ?token= must be rejected", HttpStatusCode.Unauthorized, queryAttempt.status)

            val bearerAttempt = client.get("/api/rooms") {
                header(HttpHeaders.Authorization, "Bearer $tok")
            }
            assertEquals(HttpStatusCode.OK, bearerAttempt.status)
        } finally {
            rooms.shutdown()
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `scorekeeper rooms require join by code and disabling admin revokes mcp tokens`() {
        val dir = Files.createTempDirectory("plg-sec2-score").toFile()
        val db = Database(File(dir, "test.db").absolutePath)
        val auth = AuthService(db, sessionTtlDays = 7)
        val rooms = RoomManager(db, finishedRoomTtlHours = 72)
        val revokedEvents = mutableListOf<Pair<String, String?>>()
        auth.onSessionsRevoked = { uid, hash -> revokedEvents.add(uid to hash) }

        try {
            val (admin1, _) = auth.setupFirstAdmin("admin1", "Admin1", "supersecret123")
            val admin2 = auth.createUser(AdminCreateUserRequest("admin2", displayName = "Admin2", password = "supersecret123", role = UserRole.ADMIN))
            val bob = auth.createUser(AdminCreateUserRequest("bob", displayName = "Bob", password = "bobpassword123"))
            val bobUser = auth.login("bob", "bobpassword123", "10.0.0.2").user!!

            val score = rooms.createScoreRoom(admin1, "Hearts Night")
            assertTrue(rooms.listRoomsVisibleTo(bobUser.id).none { it.code == score.code })
            try {
                rooms.getRoom(score.code, bobUser.id)
                fail("Expected 403 for unjoined non-admin user on score room")
            } catch (e: RoomException) {
                assertEquals(403, e.statusCode)
            }

            // Joining with room code grants access
            val joined = rooms.joinScoreRoom(score.code, bobUser)
            assertEquals(score.code, joined.code)
            assertTrue(rooms.listRoomsVisibleTo(bobUser.id).any { it.code == score.code })

            // Disabling admin2 revokes MCP tokens created by admin2 and notifies session hook
            val mcp = auth.createMcpToken("Admin2 Inspector", admin2.id, "https://example.test")
            assertTrue(auth.authenticateMcpToken(mcp.token))
            auth.updateUser(admin2.id, AdminUpdateUserRequest(disabled = true), admin1.id)
            assertFalse("Disabling creator must revoke their MCP token", auth.authenticateMcpToken(mcp.token))
            assertTrue("Expected revoke event for disabled user", revokedEvents.any { it.first == admin2.id && it.second == null })
        } finally {
            rooms.shutdown()
            db.close()
            dir.deleteRecursively()
        }
    }
}
