package org.prolibertate.games.server

import io.ktor.client.request.delete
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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.game.starfarers.StarfarersRules
import org.prolibertate.games.mcp.DebugSnapshotSummary
import org.prolibertate.games.mcp.DebugSnapshotUploadRequest
import org.prolibertate.games.mcp.GameEventEntry
import org.prolibertate.games.net.online.onlineJson
import java.io.File
import java.nio.file.Files

class McpServerTest {

    @Test
    fun `mcp endpoint requires valid token and inspects uploaded snapshots`() = testApplication {
        val dir = Files.createTempDirectory("plg-mcp-server-test").toFile()
        val db = Database(File(dir, "mcp.db").absolutePath)
        val auth = AuthService(db, sessionTtlDays = 7)
        val rooms = RoomManager(db, finishedRoomTtlHours = 72)
        val snapshots = DebugSnapshotStore(db)
        val (admin, adminSession) = auth.setupFirstAdmin("admin", "Admin", "supersecret123")
        val mcpToken = auth.createMcpToken("Test Assistant", admin.id, "https://example.test")

        application {
            configurePlgServer(
                config = ServerConfig(
                    host = "127.0.0.1",
                    port = 0,
                    dbPath = File(dir, "mcp.db").absolutePath,
                    staticDir = dir,
                    audioDir = dir,
                    publicUrl = "https://example.test",
                    trustProxy = true,
                    sessionTtlDays = 7,
                    finishedRoomTtlHours = 72,
                ),
                auth = auth,
                rooms = rooms,
                snapshots = snapshots,
            )
        }

        try {
            // Missing bearer token -> 401
            val unauth = client.post("/mcp") {
                contentType(ContentType.Application.Json)
                setBody("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""")
            }
            assertEquals(HttpStatusCode.Unauthorized, unauth.status)

            // Upload a Starfarers snapshot as authenticated user
            val cfg = TableConfig(
                gameId = GameCatalog.STARFARERS,
                seats = listOf(
                    PlayerSlot(0, "Alice", PlayerKind.HUMAN_LOCAL, 0),
                    PlayerSlot(1, "Bob", PlayerKind.AI, 1),
                    PlayerSlot(2, "Cara", PlayerKind.AI, 2),
                ),
                optionsJson = """{"playerCount":3}""",
                seed = 99L,
            )
            val state = StarfarersRules.initialState(cfg)
            val uploadReq = DebugSnapshotUploadRequest(
                gameId = GameCatalog.STARFARERS,
                note = "Why can't I colonize yet?",
                config = cfg,
                localSeat = 0,
                stateJson = StarfarersRules.encodeState(state),
                summary = StarfarersRules.summary(state),
                history = listOf(GameEventEntry(1, 1000L, 0, "SYSTEM", summary = "Started")),
            )
            val uploadResp = client.post("/api/debug/snapshots") {
                header(HttpHeaders.Authorization, "Bearer $adminSession")
                contentType(ContentType.Application.Json)
                setBody(onlineJson.encodeToString(uploadReq))
            }
            assertEquals(HttpStatusCode.Created, uploadResp.status)
            val savedSnap = onlineJson.decodeFromString<DebugSnapshotSummary>(uploadResp.bodyAsText())

            // list_games via /mcp returns the snapshot
            val listResp = client.post("/mcp") {
                header(HttpHeaders.Authorization, "Bearer ${mcpToken.token}")
                contentType(ContentType.Application.Json)
                setBody("""{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"list_games","arguments":{}}}""")
            }
            assertEquals(HttpStatusCode.OK, listResp.status)
            val listJson = Json.parseToJsonElement(listResp.bodyAsText()).jsonObject
            val sessions = listJson["result"]!!.jsonObject["structuredContent"]!!.jsonObject["sessions"]!!.jsonArray
            assertTrue(sessions.any { it.jsonObject["id"]!!.jsonPrimitive.content == "snapshot:${savedSnap.id}" })

            // explain_game on the uploaded snapshot succeeds
            val expResp = client.post("/mcp") {
                header(HttpHeaders.Authorization, "Bearer ${mcpToken.token}")
                contentType(ContentType.Application.Json)
                setBody("""{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"explain_game","arguments":{"sessionId":"snapshot:${savedSnap.id}"}}}""")
            }
            assertEquals(HttpStatusCode.OK, expResp.status)
            val expJson = Json.parseToJsonElement(expResp.bodyAsText()).jsonObject
            assertFalse(expJson["result"]!!.jsonObject["isError"]!!.jsonPrimitive.content.toBoolean())
            assertEquals(
                "starfarers",
                expJson["result"]!!.jsonObject["structuredContent"]!!.jsonObject["explainer"]!!.jsonPrimitive.content,
            )

            // Revoke token -> subsequent MCP call fails with 401
            val revokeResp = client.delete("/api/admin/mcp-tokens/${mcpToken.tokenInfo.id}") {
                header(HttpHeaders.Authorization, "Bearer $adminSession")
            }
            assertEquals(HttpStatusCode.OK, revokeResp.status)

            val afterRevoke = client.post("/mcp") {
                header(HttpHeaders.Authorization, "Bearer ${mcpToken.token}")
                contentType(ContentType.Application.Json)
                setBody("""{"jsonrpc":"2.0","id":4,"method":"tools/list"}""")
            }
            assertEquals(HttpStatusCode.Unauthorized, afterRevoke.status)
        } finally {
            rooms.shutdown()
            db.close()
            dir.deleteRecursively()
        }
    }
}
