package org.prolibertate.games.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.engine.GameRules
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.game.starfarers.SfMove
import org.prolibertate.games.game.starfarers.StarfarersRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class McpInspectorTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Suppress("UNCHECKED_CAST")
    private fun fakeProvider(session: InspectedSession): GameInspectionProvider =
        object : GameInspectionProvider {
            override val sourceName = "test"
            override fun listSessions() = listOf(
                InspectedSessionSummary(
                    id = session.id,
                    source = session.source,
                    gameId = session.gameId,
                    status = session.status,
                    summary = session.rules.summary(session.state),
                    isLive = true,
                    hasAuthoritativeState = session.authoritative,
                    currentSeat = session.rules.currentSeat(session.state),
                    seatCount = session.config.seats.size,
                    eventCount = session.history.size,
                ),
            )
            override fun getSession(id: String) = if (id == session.id) session else null
        }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun starfarersExplainerReportsPhaseVpAndCheckMoveWithoutMutating() {
        val config = TableConfig(
            gameId = GameCatalog.STARFARERS,
            seats = listOf(
                PlayerSlot(0, "Alice", PlayerKind.HUMAN_LOCAL, 0),
                PlayerSlot(1, "Bob", PlayerKind.AI, 1),
                PlayerSlot(2, "Cara", PlayerKind.AI, 2),
            ),
            optionsJson = """{"playerCount":3,"pointsToWin":15}""",
            seed = 42L,
        )
        val initial = StarfarersRules.initialState(config)
        val session = InspectedSession(
            id = "sf1",
            source = "test",
            gameId = GameCatalog.STARFARERS,
            status = "PLAYING",
            config = config,
            localSeat = 0,
            authoritative = true,
            rules = StarfarersRules as GameRules<Any, Any>,
            state = initial,
            history = listOf(
                GameEventEntry(seq = 1, timestampMillis = 100L, seat = 0, actor = "SYSTEM", summary = "Started"),
            ),
        )
        val handler = McpProtocolHandler(
            service = GameInspectorService(fakeProvider(session)),
            serverName = "test-mcp",
            serverVersion = "1.0.0",
        )

        val initReply = handler.handleJson(
            """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26"}}""",
        )
        assertEquals(200, initReply.statusCode)
        assertTrue(initReply.body!!.contains("2025-03-26"))

        val notifReply = handler.handleJson("""{"jsonrpc":"2.0","method":"notifications/initialized"}""")
        assertEquals(202, notifReply.statusCode)

        val toolsReply = handler.handleJson("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")
        val toolNames = json.parseToJsonElement(toolsReply.body!!)
            .jsonObject["result"]!!.jsonObject["tools"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue("explain_game" in toolNames)
        assertTrue("check_move" in toolNames)
        assertTrue("get_move_history" in toolNames)

        val explainReply = handler.handleJson(
            """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"explain_game","arguments":{"sessionId":"sf1"}}}""",
        )
        val explain = json.parseToJsonElement(explainReply.body!!)
            .jsonObject["result"]!!.jsonObject["structuredContent"]!!.jsonObject
        assertEquals("starfarers", explain["explainer"]!!.jsonPrimitive.content)
        assertEquals("AWAIT_ROLL", explain["phase"]!!.jsonPrimitive.content)
        assertEquals(3, explain["players"]!!.jsonArray.size)
        assertNotNull(explain["buildReadiness"])

        val activeSeat = StarfarersRules.currentSeat(initial)!!
        val otherSeat = (activeSeat + 1) % 3
        val rollJson = StarfarersRules.encodeMove(SfMove.RollProduction)
        val checkArgs = buildJsonObject {
            put("sessionId", "sf1")
            put("seat", activeSeat)
            put("moveJson", rollJson)
            put("simulate", true)
        }
        val checkReq = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", 4)
            put("method", "tools/call")
            put("params", buildJsonObject {
                put("name", "check_move")
                put("arguments", checkArgs)
            })
        }
        val checkReply = handler.handleJson(checkReq.toString())
        val checked = json.parseToJsonElement(checkReply.body!!)
            .jsonObject["result"]!!.jsonObject["structuredContent"]!!.jsonObject
        assertTrue(checked.toString(), checked["legal"]!!.jsonPrimitive.boolean)
        assertNotNull(checked["simulatedOutcome"])
        // Ensure live session state was NOT mutated
        assertEquals("AWAIT_ROLL", (session.state as org.prolibertate.games.game.starfarers.StarfarersState).phase.name)

        // Wrong seat must be reported illegal
        val wrongReq = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", 5)
            put("method", "tools/call")
            put("params", buildJsonObject {
                put("name", "check_move")
                put("arguments", buildJsonObject {
                    put("sessionId", "sf1")
                    put("seat", otherSeat)
                    put("moveJson", rollJson)
                })
            })
        }
        val wrongSeatReply = handler.handleJson(wrongReq.toString())
        val wrongChecked = json.parseToJsonElement(wrongSeatReply.body!!)
            .jsonObject["result"]!!.jsonObject["structuredContent"]!!.jsonObject
        assertFalse(wrongChecked["legal"]!!.jsonPrimitive.boolean)
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun catanExplainerReportsPhasePlayersAndPortRatios() {
        val config = TableConfig(
            gameId = GameCatalog.CATAN,
            seats = listOf(
                PlayerSlot(0, "Alice", PlayerKind.HUMAN_LOCAL, 0),
                PlayerSlot(1, "Bob", PlayerKind.AI, 1),
                PlayerSlot(2, "Cara", PlayerKind.AI, 2),
            ),
            optionsJson = """{"playerCount":3,"pointsToWin":10}""",
            seed = 7L,
        )
        val initial = CatanRules.initialState(config)
        val session = InspectedSession(
            id = "catan1",
            source = "test",
            gameId = GameCatalog.CATAN,
            status = "PLAYING",
            config = config,
            localSeat = 0,
            authoritative = true,
            rules = CatanRules as GameRules<Any, Any>,
            state = initial,
            history = emptyList(),
        )
        val service = GameInspectorService(fakeProvider(session))
        val result = service.callTool("explain_game", json.parseToJsonElement("""{"sessionId":"catan1","nodeId":0}""").jsonObject)
        assertFalse(result.isError)
        assertEquals("catan", result.jsonPayload["explainer"]!!.jsonPrimitive.content)
        assertEquals("SETUP_FIRST", result.jsonPayload["phase"]!!.jsonPrimitive.content)
        assertEquals(3, result.jsonPayload["players"]!!.jsonArray.size)
        assertNotNull(result.jsonPayload["focusedVertex"])
        assertEquals(4, result.jsonPayload["buildReadiness"]!!.jsonObject["portTradeRatios"]!!.jsonObject["LUMBER"]!!.jsonPrimitive.content.substringBefore(':').toInt())
        assertTrue(result.jsonPayload["legalMoveCount"]!!.jsonPrimitive.int > 0)
    }
}
