package org.prolibertate.games.server

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.net.online.AdminCreateInviteRequest
import org.prolibertate.games.net.online.AdminCreateUserRequest
import org.prolibertate.games.net.online.AdminUpdateUserRequest
import org.prolibertate.games.net.online.RoomKind
import org.prolibertate.games.net.online.RoomStatus
import org.prolibertate.games.net.online.UpdateRoomRequest
import org.prolibertate.games.net.online.UserRole
import java.io.File
import java.nio.file.Files

class ServerTest {

    private fun withTempDb(block: (Database) -> Unit) {
        val dir = Files.createTempDirectory("plg-server-test").toFile()
        try {
            Database(File(dir, "test.db").absolutePath).use(block)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `first run setup creates admin once and locks down`() = withTempDb { db ->
        val auth = AuthService(db, sessionTtlDays = 7)
        assertTrue(auth.isSetupRequired())

        val (admin, token) = auth.setupFirstAdmin("admin", "Admin User", "supersecret123")
        assertEquals(UserRole.ADMIN, admin.role)
        assertFalse(auth.isSetupRequired())
        assertEquals(admin.id, auth.authenticate(token)?.id)

        try {
            auth.setupFirstAdmin("second", "Second", "supersecret123")
            fail("Expected 409 when admin already exists")
        } catch (e: AuthException) {
            assertEquals(409, e.statusCode)
        }
    }

    @Test
    fun `invite links are single use and disabled users lose sessions`() = withTempDb { db ->
        val auth = AuthService(db, sessionTtlDays = 7)
        val (admin, _) = auth.setupFirstAdmin("admin", "Admin", "supersecret123")

        val invite = auth.createInvite(AdminCreateInviteRequest(label = "Friend"), admin.id, "https://example.test")
        assertTrue(invite.url.startsWith("https://example.test/invite?code="))

        val (friend, friendToken) = auth.acceptInvite(invite.code, "friend", "Friend", "friendpass123")
        assertEquals(UserRole.USER, friend.role)
        assertNotNull(auth.authenticate(friendToken))

        try {
            auth.acceptInvite(invite.code, "other", "Other", "otherpass123")
            fail("Expected 410 on reused invite")
        } catch (e: AuthException) {
            assertEquals(410, e.statusCode)
        }

        auth.updateUser(friend.id, AdminUpdateUserRequest(disabled = true), admin.id)
        assertNull(auth.authenticate(friendToken))
    }

    @Test
    fun `multiplayer room lifecycle persists to sqlite`() = runBlocking {
        val dir = Files.createTempDirectory("plg-rooms-test").toFile()
        try {
            val dbPath = File(dir, "rooms.db").absolutePath
            val db1 = Database(dbPath)
            val auth1 = AuthService(db1, sessionTtlDays = 7)
            val (host, _) = auth1.setupFirstAdmin("host", "Host", "hostpass123")
            val guestDto = auth1.createUser(AdminCreateUserRequest("guest", displayName = "Guest", password = "guestpass123"))
            val guestLogin = auth1.login("guest", "guestpass123", "127.0.0.1")
            val guest = guestLogin.user!!
            assertEquals(guestDto.id, guest.id)

            val rooms1 = RoomManager(db1, finishedRoomTtlHours = 72)
            val created = rooms1.createGameRoom(host, GameCatalog.CHESS, "{}", AiDifficulty.EASY)
            assertEquals(RoomStatus.LOBBY, created.status)
            assertEquals(0, created.mySeat)

            val joined = rooms1.joinGameRoom(created.code, guest)
            assertEquals(1, joined.mySeat)

            // Host is implicitly ready, but cannot start until guest is ready
            try {
                rooms1.startGameRoom(created.code, host)
                fail("Expected 409 when guest is not ready")
            } catch (e: RoomException) {
                assertEquals(409, e.statusCode)
            }

            rooms1.setSeatReady(created.code, guest, true)

            // Host changing game/settings resets ready status
            val updated = rooms1.updateGameRoom(
                created.code,
                host,
                UpdateRoomRequest(gameId = GameCatalog.EUCHRE, aiDifficulty = AiDifficulty.HARD),
            )
            assertEquals(GameCatalog.EUCHRE, updated.gameId)
            assertEquals(AiDifficulty.HARD, updated.aiDifficulty)
            assertTrue(updated.seats.filter { !it.isAi && !it.isHost }.all { !it.ready })
            assertTrue("Host must remain implicitly ready", updated.seats.first { it.isHost }.ready)

            // Host can swap seats to pair with guest on Team A (seats 0 & 2)
            val swapped = rooms1.swapSeats(created.code, host, 1, 2)
            assertEquals(host.id, swapped.seats[0].userId)
            assertTrue(swapped.seats[0].isHost)
            assertEquals(guest.id, swapped.seats[2].userId)
            assertEquals(0, swapped.seats[0].team)
            assertEquals(0, swapped.seats[2].team)

            // Host keeps host status even after swapping out of seat 0 (0 <-> 2 stays Team A)
            val hostMoved = rooms1.swapSeats(created.code, host, 0, 2)
            assertEquals(guest.id, hostMoved.seats[0].userId)
            assertEquals(host.id, hostMoved.seats[2].userId)
            assertTrue(hostMoved.seats[2].isHost)
            assertEquals(false, hostMoved.seats[0].isHost)

            // Cannot start again until guest re-readies
            try {
                rooms1.startGameRoom(created.code, host)
                fail("Expected 409 after settings change reset ready flags")
            } catch (e: RoomException) {
                assertEquals(409, e.statusCode)
            }

            rooms1.setSeatReady(created.code, guest, true)

            val started = rooms1.startGameRoom(created.code, host)
            assertEquals(RoomStatus.PLAYING, started.status)

            // Stop active AI loop before marking finished directly in SQLite (no race with async persist).
            rooms1.shutdown()
            db1.withConnection { c ->
                c.prepareStatement("UPDATE rooms SET status = 'FINISHED' WHERE code = ?").use { ps ->
                    ps.setString(1, created.code)
                    ps.executeUpdate()
                }
            }
            val roomsMid = RoomManager(db1, finishedRoomTtlHours = 72)
            val backInLobby = roomsMid.returnRoomToLobby(created.code, guest)
            assertEquals(RoomStatus.LOBBY, backInLobby.status)
            assertTrue(backInLobby.seats.filter { !it.isAi && !it.isHost }.all { !it.ready })

            // Re-start for persistence check
            roomsMid.setSeatReady(created.code, guest, true)
            roomsMid.startGameRoom(created.code, host)

            val score = roomsMid.createScoreRoom(host, "Game Night")
            assertEquals(RoomKind.SCOREKEEPER, score.kind)

            roomsMid.shutdown()
            db1.close()

            // Reopen database and confirm active rooms survived restart.
            val db2 = Database(dbPath)
            val rooms2 = RoomManager(db2, finishedRoomTtlHours = 72)
            val reloaded = rooms2.getRoom(created.code, guest.id)
            assertEquals(RoomStatus.PLAYING, reloaded.status)
            assertEquals(0, reloaded.mySeat)
            assertEquals(2, rooms2.getRoom(created.code, host.id).mySeat)
            assertTrue(rooms2.getRoom(created.code, host.id).seats[2].isHost)
            assertEquals(2, rooms2.listRoomsForUser(host.id).size)
            rooms2.shutdown()
            db2.close()
        } finally {
            dir.deleteRecursively()
        }
    }
}
