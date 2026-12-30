package org.prolibertate.games.desktop

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.header
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.prolibertate.games.game.GameRegistry
import org.prolibertate.games.game.engine.GameRules
import org.prolibertate.games.game.engine.SavedGameStore
import org.prolibertate.games.game.engine.SavedMatch
import org.prolibertate.games.mcp.ActiveMatchRegistry
import org.prolibertate.games.mcp.GameInspectionProvider
import org.prolibertate.games.mcp.GameInspectorService
import org.prolibertate.games.mcp.InspectedSession
import org.prolibertate.games.mcp.InspectedSessionSummary
import org.prolibertate.games.mcp.McpProtocolHandler
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Read-only inspection provider exposing the desktop app's live active match and saved games. */
class DesktopInspectionProvider(
    private val saves: SavedGameStore,
) : GameInspectionProvider {
    override val sourceName: String = "plg-desktop"

    override fun listSessions(): List<InspectedSessionSummary> {
        val out = mutableListOf<InspectedSessionSummary>()
        ActiveMatchRegistry.current()?.let { live ->
            out += InspectedSessionSummary(
                id = "active",
                source = if (live.onlineRoomCode != null) "desktop-online-client" else "desktop-local-live",
                gameId = live.gameId,
                status = "PLAYING",
                summary = live.rules.summary(live.state),
                isLive = true,
                hasAuthoritativeState = live.authoritative,
                currentSeat = live.rules.currentSeat(live.state),
                seatCount = live.config.seats.size,
                eventCount = live.history.size,
                note = live.onlineRoomCode?.let { "Online room $it" }.orEmpty(),
                updatedAtMillis = live.updatedAtMillis,
            )
        }
        for (m in saves.all()) {
            out += InspectedSessionSummary(
                id = "saved:${m.gameId}",
                source = "desktop-saved",
                gameId = m.gameId,
                status = "SAVED",
                summary = m.summary,
                isLive = false,
                hasAuthoritativeState = true,
                currentSeat = null,
                seatCount = m.config.seats.size,
                eventCount = 0,
                updatedAtMillis = m.savedAtMillis,
            )
        }
        return out
    }

    @Suppress("UNCHECKED_CAST")
    override fun getSession(id: String): InspectedSession? {
        val clean = id.trim()
        if (clean.equals("active", ignoreCase = true)) {
            val live = ActiveMatchRegistry.current() ?: return null
            return InspectedSession(
                id = "active",
                source = if (live.onlineRoomCode != null) "desktop-online-client" else "desktop-local-live",
                gameId = live.gameId,
                status = "PLAYING",
                config = live.config,
                localSeat = live.localSeat,
                authoritative = live.authoritative,
                rules = live.rules,
                state = live.state,
                history = live.history,
                note = live.onlineRoomCode?.let { "Online room $it" }.orEmpty(),
                updatedAtMillis = live.updatedAtMillis,
            )
        }
        if (clean.startsWith("saved:", ignoreCase = true)) {
            val gameId = clean.substringAfter(':')
            val match = saves.load(gameId) ?: return null
            val registered = GameRegistry.byId(match.gameId) ?: return null
            val rules = registered.rules as GameRules<Any, Any>
            val state = runCatching { rules.decodeState(match.stateJson) }.getOrNull() ?: return null
            return InspectedSession(
                id = "saved:${match.gameId}",
                source = "desktop-saved",
                gameId = match.gameId,
                status = "SAVED",
                config = match.config,
                localSeat = match.localSeat,
                authoritative = true,
                rules = rules,
                state = state,
                history = emptyList(),
                updatedAtMillis = match.savedAtMillis,
            )
        }
        return null
    }

    override fun listSavedGames(): List<SavedMatch> = saves.all()
}

/**
 * Opt-in loopback-only (`127.0.0.1`) MCP Streamable HTTP server for the desktop app.
 * Strictly read-only and protected by a Bearer token.
 */
class DesktopMcpServer(
    private val saves: SavedGameStore,
) {
    private val lock = Any()
    private val handler = McpProtocolHandler(
        service = GameInspectorService(DesktopInspectionProvider(saves)),
        serverName = "pro-libertate-games-desktop",
        serverVersion = "1.0.0",
    )
    private var engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    private var runningPort: Int = -1
    @Volatile
    private var expectedToken: String = ""

    private val _status = MutableStateFlow("Stopped")
    val status: StateFlow<String> = _status.asStateFlow()

    fun configure(enabled: Boolean, port: Int, token: String): Unit = synchronized(lock) {
        expectedToken = token.trim()
        if (!enabled) {
            stopLocked()
            return@synchronized
        }
        if (expectedToken.isEmpty()) {
            stopLocked()
            _status.value = "Token required"
            return@synchronized
        }
        if (engine != null && runningPort == port) {
            _status.value = "Listening on http://127.0.0.1:$port/mcp"
            return@synchronized
        }
        stopLocked()
        runCatching {
            val srv = embeddedServer(CIO, host = "127.0.0.1", port = port) {
                routing {
                    post("/mcp") {
                        val bearer = call.request.header(HttpHeaders.Authorization)
                            ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
                            ?.substring(7)
                            ?.trim()
                            .orEmpty()
                        if (!constantTimeEquals(bearer, expectedToken)) {
                            call.respondText(
                                """{"jsonrpc":"2.0","id":null,"error":{"code":-32001,"message":"Invalid or missing MCP Bearer token"}}""",
                                ContentType.Application.Json,
                                HttpStatusCode.Unauthorized,
                            )
                            return@post
                        }
                        val reply = handler.handleJson(call.receiveText())
                        val status = HttpStatusCode.fromValue(reply.statusCode)
                        if (reply.body == null) call.respond(status)
                        else call.respondText(reply.body!!, ContentType.Application.Json, status)
                    }
                    get("/mcp") {
                        call.respondText(
                            "MCP Streamable HTTP endpoint expects POST JSON-RPC requests.",
                            ContentType.Text.Plain,
                            HttpStatusCode.MethodNotAllowed,
                        )
                    }
                    delete("/mcp") {
                        call.respond(HttpStatusCode.NoContent)
                    }
                }
            }.start(wait = false)
            engine = srv
            runningPort = port
            _status.value = "Listening on http://127.0.0.1:$port/mcp"
        }.onFailure { e ->
            _status.value = "Failed to start: ${e.message ?: "port unavailable"}"
        }
    }

    fun stop() = synchronized(lock) { stopLocked() }

    private fun stopLocked() {
        engine?.let { runCatching { it.stop(100, 500) } }
        engine = null
        runningPort = -1
        _status.value = "Stopped"
    }

    companion object {
        private val rng = SecureRandom()

        fun generateToken(): String {
            val bytes = ByteArray(24)
            rng.nextBytes(bytes)
            return "plg_local_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        private fun constantTimeEquals(a: String, b: String): Boolean {
            if (a.isEmpty() || b.isEmpty()) return false
            return MessageDigest.isEqual(
                a.toByteArray(StandardCharsets.UTF_8),
                b.toByteArray(StandardCharsets.UTF_8),
            )
        }
    }
}
