package org.prolibertate.games.server

import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.mcp.DebugSnapshotUploadRequest
import org.prolibertate.games.net.online.AdminCreateUserRequest
import java.io.File
import java.nio.file.Files

class Phase3SecurityTest {

    private fun testConfig(dir: File): ServerConfig = ServerConfig(
        host = "127.0.0.1",
        port = 0,
        dbPath = File(dir, "test.db").absolutePath,
        staticDir = File(dir, "no-static"),
        audioDir = File(dir, "no-audio"),
        publicUrl = "https://app.example.test",
        trustProxy = true,
        sessionTtlDays = 7,
        finishedRoomTtlHours = 72,
    )

    @Test
    fun `oversized login request body returns 413`() = testApplication {
        val dir = Files.createTempDirectory("plg-sec3-body").toFile()
        val db = Database(File(dir, "test.db").absolutePath)
        val auth = AuthService(db, sessionTtlDays = 7)
        val rooms = RoomManager(db, finishedRoomTtlHours = 72)

        application {
            configurePlgServer(testConfig(dir), auth, rooms)
        }

        try {
            val huge = """{"username":"a","password":"${"x".repeat(70_000)}"}"""
            val resp = client.post("/api/auth/login") {
                contentType(ContentType.Application.Json)
                setBody(huge)
            }
            assertEquals(HttpStatusCode.PayloadTooLarge, resp.status)
        } finally {
            rooms.shutdown()
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `room limits options cap and idle lobby pruning are enforced`() {
        val dir = Files.createTempDirectory("plg-sec3-rooms").toFile()
        val db = Database(File(dir, "test.db").absolutePath)
        val auth = AuthService(db, sessionTtlDays = 7)
        val rooms = RoomManager(db, finishedRoomTtlHours = 72)

        try {
            val (host, _) = auth.setupFirstAdmin("host", "Host", "supersecret123")
            // optionsJson > 8 KB rejected
            try {
                rooms.createGameRoom(host, GameCatalog.CHESS, """{"pad":"${"a".repeat(9_000)}"}""", AiDifficulty.EASY)
                fail("Expected 413 for oversized optionsJson")
            } catch (e: RoomException) {
                assertEquals(413, e.statusCode)
            }

            // Cap open rooms at 10
            val created = (1..10).map {
                rooms.createGameRoom(host, GameCatalog.CHESS, "{}", AiDifficulty.EASY)
            }
            assertEquals(10, created.size)
            try {
                rooms.createGameRoom(host, GameCatalog.CHESS, "{}", AiDifficulty.EASY)
                fail("Expected 429 on 11th open room")
            } catch (e: RoomException) {
                assertEquals(429, e.statusCode)
            }

            // Backdate one lobby room > 7 days and verify pruning removes it
            val oldTime = System.currentTimeMillis() - 8L * 86_400_000L
            db.withConnection { c ->
                c.prepareStatement("UPDATE rooms SET updated_at = ? WHERE code = ?").use { ps ->
                    ps.setLong(1, oldTime)
                    ps.setString(2, created.first().code)
                    ps.executeUpdate()
                }
            }
            rooms.pruneOldFinishedRooms()
            assertEquals(9, rooms.listAllRooms().size)
        } finally {
            rooms.shutdown()
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `snapshot retention is per-user so one user cannot evict another`() {
        val dir = Files.createTempDirectory("plg-sec3-snap").toFile()
        val db = Database(File(dir, "test.db").absolutePath)
        val auth = AuthService(db, sessionTtlDays = 7)
        val store = DebugSnapshotStore(db, maxRetained = 200, maxPerUser = 10)

        try {
            val (alice, _) = auth.setupFirstAdmin("alice", "Alice", "supersecret123")
            auth.createUser(AdminCreateUserRequest("bob", displayName = "Bob", password = "bobpassword123"))
            val bob = auth.login("bob", "bobpassword123", "10.0.0.2").user!!

            val req = DebugSnapshotUploadRequest(
                gameId = GameCatalog.CHESS,
                note = "test",
                summary = "sum",
                config = TableConfig(gameId = GameCatalog.CHESS, seats = emptyList(), optionsJson = "{}", seed = 1L),
                localSeat = 0,
                stateJson = "{}",
            )
            val aliceSnap = store.save(alice, req)
            repeat(15) { store.save(bob, req) }

            assertTrue("Alice's snapshot must survive Bob's uploads", store.list(alice.id).any { it.id == aliceSnap.id })
            assertEquals("Bob capped at 10 per user", 10, store.list(bob.id).size)
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }
}
