package org.prolibertate.games.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.prolibertate.games.game.GameCatalog

/**
 * Game-specific explainer hook registered by [GameExplainerRegistry].
 */
interface GameExplainer {
    val gameId: String
    fun explain(session: InspectedSession, args: JsonObject): JsonObject
}

/**
 * Registry of rich "why is this happening?" explainers.
 * Games without a custom explainer receive the generic engine diagnostic view.
 */
object GameExplainerRegistry {
    private val explainers: Map<String, GameExplainer> = listOf(
        StarfarersExplainer,
        CatanExplainer,
    ).associateBy { it.gameId }

    fun byId(gameId: String): GameExplainer? = explainers[gameId]
}

/**
 * Implements read-only MCP inspection tools across all 26 games using a
 * [GameInspectionProvider] supplied by either `:server` or `:desktop`.
 */
class GameInspectorService(
    private val provider: GameInspectionProvider,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun listTools(): JsonArray = buildJsonArray {
        add(toolDef(
            name = "list_games",
            description = "List inspectable games (live online rooms, active local match, uploaded debug snapshots, and saved games).",
            properties = buildJsonObject {},
        ))
        add(toolDef(
            name = "get_game_state",
            description = "Read the state, seats, config, summary, and current seat for a game session.",
            properties = buildJsonObject {
                putJsonObject("sessionId") {
                    put("type", "string")
                    put("description", "Room code, 'active', 'snapshot:<id>', or 'saved:<gameId>'. Optional if only one active game exists.")
                }
                putJsonObject("seat") {
                    put("type", "integer")
                    put("description", "Redact state from this seat's perspective (default: localSeat or currentSeat).")
                }
                putJsonObject("includeHidden") {
                    put("type", "boolean")
                    put("description", "If true and the session holds authoritative state, return unredacted state including hidden hands/decks.")
                }
            },
        ))
        add(toolDef(
            name = "get_move_history",
            description = "Return the recent ring buffer of moves and automatic state transitions for a game session.",
            properties = buildJsonObject {
                putJsonObject("sessionId") {
                    put("type", "string")
                    put("description", "Session ID (optional if only one active game exists).")
                }
                putJsonObject("limit") {
                    put("type", "integer")
                    put("description", "Max entries to return from the end of history (default 30, max 100).")
                }
            },
        ))
        add(toolDef(
            name = "get_legal_moves",
            description = "List legal moves for a seat in a game session.",
            properties = buildJsonObject {
                putJsonObject("sessionId") {
                    put("type", "string")
                    put("description", "Session ID (optional if only one active game exists).")
                }
                putJsonObject("seat") {
                    put("type", "integer")
                    put("description", "Seat index (defaults to currentSeat).")
                }
                putJsonObject("limit") {
                    put("type", "integer")
                    put("description", "Max moves to include (default 100, max 300).")
                }
            },
        ))
        add(toolDef(
            name = "check_move",
            description = "Dry-run validate whether a move JSON is legal for a seat without mutating the live game. Can optionally simulate the resulting state.",
            properties = buildJsonObject {
                putJsonObject("sessionId") {
                    put("type", "string")
                    put("description", "Session ID (optional if only one active game exists).")
                }
                putJsonObject("moveJson") {
                    put("type", "string")
                    put("description", "JSON-encoded move matching the game's rules schema.")
                }
                putJsonObject("seat") {
                    put("type", "integer")
                    put("description", "Seat attempting the move (defaults to currentSeat).")
                }
                putJsonObject("simulate") {
                    put("type", "boolean")
                    put("description", "If true and the move is legal, apply it to a copy and report the resulting summary/seat/finished state.")
                }
            },
            required = listOf("moveJson"),
        ))
        add(toolDef(
            name = "explain_game",
            description = "Explain why the current game situation is happening (turn/phase, scores, resource math, blockers, hazards, encounters). Rich explainers exist for Starfarers and Katan; other games return structured diagnostics.",
            properties = buildJsonObject {
                putJsonObject("sessionId") {
                    put("type", "string")
                    put("description", "Session ID (optional if only one active game exists).")
                }
                putJsonObject("seat") {
                    put("type", "integer")
                    put("description", "Focus explanation on this seat (defaults to localSeat or currentSeat).")
                }
                putJsonObject("topic") {
                    put("type", "string")
                    put("description", "Optional focus: e.g. 'overview', 'colonies', 'hazards', 'encounter', 'players', 'trades', 'buildings'.")
                }
                putJsonObject("nodeId") {
                    put("type", "integer")
                    put("description", "Optional Starfarers node ID or Katan vertex ID to inspect in detail.")
                }
                putJsonObject("planetId") {
                    put("type", "integer")
                    put("description", "Optional Starfarers planet ID to inspect in detail.")
                }
            },
        ))
        add(toolDef(
            name = "get_saved_games",
            description = "List persisted saved games available to this MCP instance.",
            properties = buildJsonObject {},
        ))
    }

    fun callTool(name: String, arguments: JsonObject): ToolResult = runCatching {
        when (name) {
            "list_games" -> ToolResult.ok(handleListGames())
            "get_game_state" -> ToolResult.ok(handleGetGameState(arguments))
            "get_move_history" -> ToolResult.ok(handleGetMoveHistory(arguments))
            "get_legal_moves" -> ToolResult.ok(handleGetLegalMoves(arguments))
            "check_move" -> ToolResult.ok(handleCheckMove(arguments))
            "explain_game" -> ToolResult.ok(handleExplainGame(arguments))
            "get_saved_games" -> ToolResult.ok(handleGetSavedGames())
            else -> ToolResult.error("Unknown tool: $name")
        }
    }.getOrElse { e ->
        ToolResult.error(e.message ?: "Tool execution failed.")
    }

    private fun handleListGames(): JsonObject {
        val sessions = provider.listSessions()
        return buildJsonObject {
            put("source", provider.sourceName)
            put("count", sessions.size)
            putJsonArray("sessions") {
                for (s in sessions) {
                    add(json.encodeToJsonElement(InspectedSessionSummary.serializer(), s))
                }
            }
        }
    }

    private fun handleGetGameState(args: JsonObject): JsonObject {
        val session = resolveSession(args)
        val rules = session.rules
        val includeHidden = args.bool("includeHidden") ?: false
        val currentSeat = rules.currentSeat(session.state)
        val seat = args.int("seat") ?: session.localSeat ?: currentSeat ?: 0
        val effectiveState = if (!includeHidden && session.authoritative && seat in session.config.seats.indices) {
            rules.viewFor(session.state, seat)
        } else {
            session.state
        }
        val stateJsonStr = rules.encodeState(effectiveState)
        val stateElement = runCatching { json.parseToJsonElement(stateJsonStr) }
            .getOrDefault(JsonPrimitive(stateJsonStr))

        return buildJsonObject {
            put("id", session.id)
            put("source", session.source)
            put("gameId", session.gameId)
            put("title", GameCatalog.byId(session.gameId)?.title ?: session.gameId)
            put("status", session.status)
            put("summary", rules.summary(session.state))
            put("currentSeat", currentSeat ?: -1)
            put("finished", rules.isFinished(session.state))
            put("authoritative", session.authoritative)
            put("redacted", !includeHidden && session.authoritative)
            put("perspectiveSeat", seat)
            if (session.note.isNotBlank()) put("note", session.note)
            putJsonArray("seats") {
                for (slot in session.config.seats) {
                    add(buildJsonObject {
                        put("seat", slot.seat)
                        put("name", slot.name)
                        put("kind", slot.kind.name)
                        put("team", slot.team)
                    })
                }
            }
            put("eventCount", session.history.size)
            put("state", stateElement)
        }
    }

    private fun handleGetMoveHistory(args: JsonObject): JsonObject {
        val session = resolveSession(args)
        val limit = (args.int("limit") ?: 30).coerceIn(1, 100)
        val slice = session.history.takeLast(limit)
        return buildJsonObject {
            put("id", session.id)
            put("gameId", session.gameId)
            put("totalEvents", session.history.size)
            put("returned", slice.size)
            putJsonArray("events") {
                for (ev in slice) {
                    add(json.encodeToJsonElement(GameEventEntry.serializer(), ev))
                }
            }
        }
    }

    private fun handleGetLegalMoves(args: JsonObject): JsonObject {
        val session = resolveSession(args)
        val rules = session.rules
        val currentSeat = rules.currentSeat(session.state)
        val seat = args.int("seat") ?: currentSeat
            ?: return buildJsonObject {
                put("id", session.id)
                put("gameId", session.gameId)
                put("currentSeat", JsonNull)
                put("reason", if (rules.isFinished(session.state)) "Game is finished." else "No seat is currently on the clock.")
                put("totalMoves", 0)
                putJsonArray("moves") {}
            }
        val limit = (args.int("limit") ?: 100).coerceIn(1, 300)
        val legal = rules.legalMoves(session.state, seat)
        val shown = legal.take(limit)
        return buildJsonObject {
            put("id", session.id)
            put("gameId", session.gameId)
            put("seat", seat)
            put("currentSeat", currentSeat ?: -1)
            put("isPlayersTurn", seat == currentSeat)
            put("totalMoves", legal.size)
            put("truncated", legal.size > shown.size)
            putJsonArray("moves") {
                for (m in shown) {
                    val encoded = rules.encodeMove(m)
                    add(runCatching { json.parseToJsonElement(encoded) }.getOrDefault(JsonPrimitive(encoded)))
                }
            }
        }
    }

    private fun handleCheckMove(args: JsonObject): JsonObject {
        val session = resolveSession(args)
        val rules = session.rules
        val moveJson = args.str("moveJson")?.takeIf { it.isNotBlank() }
            ?: error("Missing required argument: moveJson")
        val currentSeat = rules.currentSeat(session.state)
        val seat = args.int("seat") ?: currentSeat ?: session.localSeat ?: 0
        val simulate = args.bool("simulate") ?: false

        if (rules.isFinished(session.state)) {
            return buildJsonObject {
                put("id", session.id)
                put("legal", false)
                put("reason", "Game is already finished.")
            }
        }

        val move = runCatching { rules.decodeMove(moveJson) }.getOrElse { e ->
            return buildJsonObject {
                put("id", session.id)
                put("legal", false)
                put("reason", "Move JSON could not be decoded for ${session.gameId}: ${e.message}")
            }
        }

        if (currentSeat != seat) {
            return buildJsonObject {
                put("id", session.id)
                put("legal", false)
                put("seat", seat)
                put("currentSeat", currentSeat ?: -1)
                put("reason", "It is not seat $seat's turn (currentSeat is ${currentSeat ?: "none"}).")
            }
        }

        val legal = runCatching { rules.isLegalMove(session.state, seat, move) }.getOrDefault(false)
        return buildJsonObject {
            put("id", session.id)
            put("gameId", session.gameId)
            put("seat", seat)
            put("legal", legal)
            if (!legal) {
                put("reason", "Rejected by ${session.gameId} rules.isLegalMove().")
                put("legalMoveCount", rules.legalMoves(session.state, seat).size)
            } else {
                put("reason", "Move is legal.")
                if (simulate) {
                    val simResult = runCatching { rules.applyMove(session.state, seat, move) }
                    simResult.onSuccess { next ->
                        putJsonObject("simulatedOutcome") {
                            put("summary", rules.summary(next))
                            put("nextSeat", rules.currentSeat(next) ?: -1)
                            put("finished", rules.isFinished(next))
                        }
                    }.onFailure { e ->
                        put("simulationError", e.message ?: "Failed to simulate move.")
                    }
                }
            }
        }
    }

    private fun handleExplainGame(args: JsonObject): JsonObject {
        val session = resolveSession(args)
        val explainer = GameExplainerRegistry.byId(session.gameId)
        return explainer?.explain(session, args) ?: genericExplain(session)
    }

    private fun handleGetSavedGames(): JsonObject {
        val saved = provider.listSavedGames()
        return buildJsonObject {
            put("source", provider.sourceName)
            put("count", saved.size)
            putJsonArray("savedGames") {
                for (m in saved) {
                    add(buildJsonObject {
                        put("id", "saved:${m.gameId}")
                        put("gameId", m.gameId)
                        put("title", GameCatalog.byId(m.gameId)?.title ?: m.gameId)
                        put("localSeat", m.localSeat)
                        put("summary", m.summary)
                        put("savedAtMillis", m.savedAtMillis)
                        put("seatCount", m.config.seats.size)
                    })
                }
            }
        }
    }

    private fun genericExplain(session: InspectedSession): JsonObject {
        val rules = session.rules
        val currentSeat = rules.currentSeat(session.state)
        val legalCount = if (currentSeat != null) rules.legalMoves(session.state, currentSeat).size else 0
        return buildJsonObject {
            put("id", session.id)
            put("gameId", session.gameId)
            put("title", GameCatalog.byId(session.gameId)?.title ?: session.gameId)
            put("explainer", "generic")
            put("summary", rules.summary(session.state))
            put("currentSeat", currentSeat ?: -1)
            put("currentPlayer", currentSeat?.let { s -> session.config.seats.firstOrNull { it.seat == s }?.name } ?: "")
            put("finished", rules.isFinished(session.state))
            put("legalMoveCount", legalCount)
            put("authoritative", session.authoritative)
            if (session.note.isNotBlank()) put("note", session.note)
            putJsonArray("recentEvents") {
                for (ev in session.history.takeLast(8)) {
                    add(json.encodeToJsonElement(GameEventEntry.serializer(), ev))
                }
            }
        }
    }

    private fun resolveSession(args: JsonObject): InspectedSession {
        val requested = args.str("sessionId")?.trim()?.takeIf { it.isNotEmpty() }
        if (requested != null) {
            return provider.getSession(requested)
                ?: error("Session not found: $requested. Call list_games to see available sessions.")
        }
        val available = provider.listSessions()
        if (available.isEmpty()) error("No games are currently available to inspect.")
        val preferred = available.firstOrNull { it.isLive } ?: available.first()
        return provider.getSession(preferred.id)
            ?: error("Could not load session: ${preferred.id}")
    }

    private fun toolDef(
        name: String,
        description: String,
        properties: JsonObject,
        required: List<String> = emptyList(),
    ): JsonObject = buildJsonObject {
        put("name", name)
        put("description", description)
        putJsonObject("inputSchema") {
            put("type", "object")
            put("properties", properties)
            if (required.isNotEmpty()) {
                putJsonArray("required") {
                    for (r in required) add(JsonPrimitive(r))
                }
            }
        }
    }
}

data class ToolResult(val jsonPayload: JsonObject, val isError: Boolean) {
    companion object {
        fun ok(payload: JsonObject) = ToolResult(payload, isError = false)
        fun error(message: String) = ToolResult(buildJsonObject { put("error", message) }, isError = true)
    }
}

internal fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonObject.int(key: String): Int? =
    (this[key] as? JsonPrimitive)?.intOrNull

internal fun JsonObject.bool(key: String): Boolean? =
    (this[key] as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.obj(key: String): JsonObject? =
    runCatching { this[key]?.jsonObject }.getOrNull()
