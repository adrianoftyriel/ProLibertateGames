package org.prolibertate.games.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.net.online.AdminCreateUserRequest
import org.prolibertate.games.net.online.AdminUpdateUserRequest
import org.prolibertate.games.net.online.MfaPolicy
import org.prolibertate.games.net.online.UserRole
import java.io.File
import java.nio.file.Files

class MfaAndRoomsTest {

    private fun withTempDb(block: (Database) -> Unit) {
        val dir = Files.createTempDirectory("plg-mfa-test").toFile()
        try {
            Database(File(dir, "test.db").absolutePath).use(block)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `totp verifies current step and rejects replay`() {
        val secret = Totp.generateSecret()
        val now = 1_700_000_000L
        val code = Totp.codeAt(secret, now)
        val step = Totp.verify(secret, code, lastUsedStep = null, nowSeconds = now)
        assertNotNull(step)
        assertNull("Replaying same TOTP step must fail", Totp.verify(secret, code, lastUsedStep = step, nowSeconds = now))
        assertNull("Wrong code must fail", Totp.verify(secret, "000000".takeIf { it != code } ?: "111111", nowSeconds = now))
    }

    @Test
    fun `mfa policy enforces enrollment for admins or all users and supports reset`() = withTempDb { db ->
        val auth = AuthService(db, sessionTtlDays = 7)
        val (admin, _) = auth.setupFirstAdmin("admin", "Admin", "supersecret123")
        val alice = auth.createUser(AdminCreateUserRequest("alice", displayName = "Alice", password = "alicepass123", role = UserRole.USER))

        assertEquals(MfaPolicy.OPTIONAL, auth.getMfaPolicy())
        // Optional policy: direct login without MFA
        assertNotNull(auth.login("admin", "supersecret123", "10.0.0.1").token)
        assertNotNull(auth.login("alice", "alicepass123", "10.0.0.2").token)

        // Required for admins: admin must enroll, alice does not
        auth.setMfaPolicy(MfaPolicy.REQUIRED_ADMINS)
        val adminEnroll = auth.login("admin", "supersecret123", "10.0.0.1")
        assertTrue(adminEnroll.mfaEnrollmentRequired)
        assertNotNull(adminEnroll.challengeToken)
        assertNotNull(adminEnroll.totpSecret)
        assertNotNull(auth.login("alice", "alicepass123", "10.0.0.2").token)

        // Complete admin MFA enrollment
        val code = Totp.codeAt(adminEnroll.totpSecret!!)
        val enrolled = auth.verifyMfaChallenge(adminEnroll.challengeToken!!, code, "10.0.0.1")
        assertNotNull(enrolled.token)
        assertTrue(enrolled.user!!.mfaEnabled)

        // Next admin login requires OTP verification challenge
        val adminChallenge = auth.login("admin", "supersecret123", "10.0.0.1")
        assertTrue(adminChallenge.mfaRequired)
        assertNull(adminChallenge.token)

        // Same TOTP step cannot be replayed
        try {
            auth.verifyMfaChallenge(adminChallenge.challengeToken!!, code, "10.0.0.1")
            fail("Expected replay rejection")
        } catch (e: AuthException) {
            assertEquals(401, e.statusCode)
        }

        // Required for all: alice must now enroll
        auth.setMfaPolicy(MfaPolicy.REQUIRED_ALL)
        val aliceEnroll = auth.login("alice", "alicepass123", "10.0.0.2")
        assertTrue(aliceEnroll.mfaEnrollmentRequired)

        // Admin reset MFA clears enabled state
        auth.updateUser(admin.id, AdminUpdateUserRequest(resetMfa = true), admin.id)
        val listed = auth.listUsers().first { it.id == admin.id }
        assertFalse(listed.mfaEnabled)
        assertEquals(alice.id, auth.listUsers().first { it.id == alice.id }.id)
    }

    @Test
    fun `rooms are viewable to all authenticated users`() = withTempDb { db ->
        val auth = AuthService(db, sessionTtlDays = 7)
        val (host, _) = auth.setupFirstAdmin("host", "Host", "hostpass123")
        auth.createUser(AdminCreateUserRequest("viewer", displayName = "Viewer", password = "viewerpass123"))
        val viewer = auth.login("viewer", "viewerpass123", "127.0.0.1").user!!

        val rooms = RoomManager(db, finishedRoomTtlHours = 72)
        try {
            val created = rooms.createGameRoom(host, GameCatalog.CHESS, "{}", AiDifficulty.EASY)
            val viewerList = rooms.listRoomsVisibleTo(viewer.id)
            assertEquals(1, viewerList.size)
            assertEquals(created.code, viewerList.first().code)
            assertNull(viewerList.first().mySeat)
            assertEquals(0, rooms.listRoomsVisibleTo(host.id).first().mySeat)
        } finally {
            rooms.shutdown()
        }
    }
}
