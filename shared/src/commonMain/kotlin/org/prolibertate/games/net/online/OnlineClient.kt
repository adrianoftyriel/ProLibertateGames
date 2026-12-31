package org.prolibertate.games.net.online

import io.ktor.client.HttpClient
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import io.ktor.client.request.patch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.mcp.DebugSnapshotSummary
import org.prolibertate.games.mcp.DebugSnapshotUploadRequest
import org.prolibertate.games.net.Bye
import org.prolibertate.games.net.Connection
import org.prolibertate.games.net.NetMessage
import org.prolibertate.games.net.Ping
import org.prolibertate.games.net.Pong
import org.prolibertate.games.net.TransportKind
import org.prolibertate.games.net.protocolJson
import org.prolibertate.games.platform.AtomicFlag

/** Shared JSON config for online REST endpoints. */
val onlineJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** Platform-specific Ktor HTTP client engine factory. */
expect fun createPlatformHttpClient(): HttpClient

/** Returns the browser origin (e.g. `https://example.com`) on web, or empty string on native apps. */
expect fun platformOriginUrl(): String

class OnlineApiException(val statusCode: Int, message: String) : RuntimeException(message)

/**
 * Multiplatform REST + WebSocket client for the Pro Libertate Games online server.
 *
 * On web (`wasmJs`), leaving [baseUrl] blank targets the same origin automatically
 * and relies on `HttpOnly` session cookies. On native apps, supply the server URL
 * and persist the returned bearer token.
 */
class OnlineClient(
    baseUrlProvider: () -> String,
    tokenProvider: () -> String,
) {
    private val getBaseUrl = baseUrlProvider
    private val getToken = tokenProvider

    private val http: HttpClient = createPlatformHttpClient().config {
        install(ContentNegotiation) { json(onlineJson) }
        install(WebSockets)
    }

    /** Long-lived scope so handed-off WebSockets survive Compose screen transitions. */
    private val socketScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun resolveHttpBase(): String =
        getBaseUrl().trim().trimEnd('/').ifEmpty { platformOriginUrl().trimEnd('/') }

    private fun resolveWsBase(): String {
        val base = resolveHttpBase()
        return when {
            base.startsWith("https://", ignoreCase = true) -> "wss://" + base.substring(8)
            base.startsWith("http://", ignoreCase = true) -> "ws://" + base.substring(7)
            else -> base
        }
    }

    private fun io.ktor.client.request.HttpRequestBuilder.attachAuth() {
        val token = getToken().trim()
        if (token.isNotEmpty()) {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
    }

    private suspend fun HttpResponse.requireOk(): String {
        val text = bodyAsText()
        if (!status.isSuccess()) {
            val parsed = runCatching { onlineJson.decodeFromString<ApiErrorResponse>(text).error }.getOrNull()
            throw OnlineApiException(status.value, parsed ?: "HTTP ${status.value}")
        }
        return text
    }

    fun isConfigured(): Boolean = resolveHttpBase().isNotEmpty()

    suspend fun authStatus(): AuthStatusResponse {
        val body = http.get("${resolveHttpBase()}/api/auth/status") { attachAuth() }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun login(username: String, password: String, totpCode: String? = null): LoginResponse {
        val body = http.post("${resolveHttpBase()}/api/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest(username = username.trim(), password = password, totpCode = totpCode?.trim()?.takeIf { it.isNotEmpty() }))
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun verifyMfa(challengeToken: String, code: String): LoginResponse {
        val body = http.post("${resolveHttpBase()}/api/auth/mfa/verify") {
            contentType(ContentType.Application.Json)
            setBody(MfaVerifyRequest(challengeToken = challengeToken, code = code.trim()))
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun enrollMfaDuringLogin(challengeToken: String, code: String): LoginResponse {
        val body = http.post("${resolveHttpBase()}/api/auth/mfa/enroll") {
            contentType(ContentType.Application.Json)
            setBody(MfaVerifyRequest(challengeToken = challengeToken, code = code.trim()))
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun setupMfa(currentPassword: String = "", currentTotpCode: String = ""): MfaSetupResponse {
        val body = http.post("${resolveHttpBase()}/api/auth/mfa/setup") {
            attachAuth()
            contentType(ContentType.Application.Json)
            setBody(MfaSetupRequest(currentPassword = currentPassword, currentTotpCode = currentTotpCode.trim()))
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun confirmMfa(code: String, currentPassword: String = "", currentTotpCode: String = ""): AuthUser {
        val body = http.post("${resolveHttpBase()}/api/auth/mfa/confirm") {
            attachAuth()
            contentType(ContentType.Application.Json)
            setBody(MfaCodeRequest(code = code.trim(), currentPassword = currentPassword, currentTotpCode = currentTotpCode.trim()))
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun disableMfa(password: String): AuthUser {
        val body = http.post("${resolveHttpBase()}/api/auth/mfa/disable") {
            attachAuth()
            contentType(ContentType.Application.Json)
            setBody(MfaDisableRequest(password = password))
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun logout() {
        runCatching {
            http.post("${resolveHttpBase()}/api/auth/logout") { attachAuth() }
        }
    }

    suspend fun listRooms(): List<RoomSummary> {
        val body = http.get("${resolveHttpBase()}/api/rooms") { attachAuth() }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun getRoom(code: String): RoomSummary {
        val body = http.get("${resolveHttpBase()}/api/rooms/${normalizeRoomCode(code)}") { attachAuth() }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun createRoom(
        gameId: String,
        optionsJson: String = "{}",
        aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
    ): RoomSummary {
        val body = http.post("${resolveHttpBase()}/api/rooms") {
            attachAuth()
            contentType(ContentType.Application.Json)
            setBody(CreateRoomRequest(gameId = gameId, optionsJson = optionsJson, aiDifficulty = aiDifficulty))
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun joinRoom(code: String): RoomSummary {
        val body = http.post("${resolveHttpBase()}/api/rooms/${normalizeRoomCode(code)}/join") {
            attachAuth()
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun startRoom(code: String): RoomSummary {
        val body = http.post("${resolveHttpBase()}/api/rooms/${normalizeRoomCode(code)}/start") {
            attachAuth()
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun deleteRoom(code: String) {
        http.delete("${resolveHttpBase()}/api/rooms/${normalizeRoomCode(code)}") { attachAuth() }.requireOk()
    }

    suspend fun setRoomReady(code: String, ready: Boolean): RoomSummary {
        val body = http.post("${resolveHttpBase()}/api/rooms/${normalizeRoomCode(code)}/ready") {
            attachAuth()
            contentType(ContentType.Application.Json)
            setBody(SetRoomReadyRequest(ready = ready))
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun updateRoom(code: String, request: UpdateRoomRequest): RoomSummary {
        val body = http.patch("${resolveHttpBase()}/api/rooms/${normalizeRoomCode(code)}") {
            attachAuth()
            contentType(ContentType.Application.Json)
            setBody(request)
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun returnRoomToLobby(code: String): RoomSummary {
        val body = http.post("${resolveHttpBase()}/api/rooms/${normalizeRoomCode(code)}/return-to-lobby") {
            attachAuth()
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun swapRoomSeats(code: String, seatA: Int, seatB: Int): RoomSummary {
        val body = http.post("${resolveHttpBase()}/api/rooms/${normalizeRoomCode(code)}/swap-seats") {
            attachAuth()
            contentType(ContentType.Application.Json)
            setBody(SwapSeatsRequest(seatA = seatA, seatB = seatB))
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun createScoreRoom(title: String = ""): RoomSummary {
        val body = http.post("${resolveHttpBase()}/api/score-rooms") {
            attachAuth()
            contentType(ContentType.Application.Json)
            setBody(CreateScoreRoomRequest(title = title))
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun joinScoreRoom(code: String): RoomSummary {
        val body = http.post("${resolveHttpBase()}/api/score-rooms/${normalizeRoomCode(code)}/join") {
            attachAuth()
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun uploadDebugSnapshot(request: DebugSnapshotUploadRequest): DebugSnapshotSummary {
        val body = http.post("${resolveHttpBase()}/api/debug/snapshots") {
            attachAuth()
            contentType(ContentType.Application.Json)
            setBody(request)
        }.requireOk()
        return onlineJson.decodeFromString(body)
    }

    suspend fun openRoomSocket(
        code: String,
        peerId: String,
        scope: CoroutineScope,
    ): Connection = openWebSocket("/ws/rooms/${normalizeRoomCode(code)}", peerId, scope)

    suspend fun openScoreSocket(
        code: String,
        peerId: String,
        scope: CoroutineScope,
    ): Connection = openWebSocket("/ws/score/${normalizeRoomCode(code)}", peerId, scope)

    private suspend fun openWebSocket(
        path: String,
        peerId: String,
        scope: CoroutineScope,
    ): Connection {
        val url = "${resolveWsBase()}$path"
        val token = getToken().trim()
        val isNative = platformOriginUrl().isEmpty()
        val session = http.webSocketSession(urlString = url) {
            if (isNative && token.isNotEmpty()) {
                header(HttpHeaders.Authorization, "Bearer $token")
            }
        }
        return WebSocketConnection(peerId = peerId, session = session, scope = socketScope)
    }

    fun close() {
        socketScope.cancel()
        http.close()
    }
}

/**
 * [Connection] backed by a Ktor WebSocket session carrying JSON-encoded [NetMessage]s.
 * Sends periodic [Ping] frames and answers incoming [Ping]s with [Pong].
 */
class WebSocketConnection(
    override val peerId: String,
    private val session: DefaultClientWebSocketSession,
    private val scope: CoroutineScope,
    private val heartbeatMillis: Long = 20_000L,
) : Connection {

    override val kind: TransportKind = TransportKind.ONLINE

    private val closed = AtomicFlag(false)
    private val closedState = MutableStateFlow(false)
    private val sendLock = Mutex()
    private val _incoming = MutableSharedFlow<NetMessage>(replay = 0, extraBufferCapacity = 64)
    override val incoming: SharedFlow<NetMessage> = _incoming

    override val isOpen: Boolean get() = !closed.get()

    private val readerJob: Job = scope.launch {
        var dropped = false
        try {
            for (frame in session.incoming) {
                if (frame !is Frame.Text) continue
                val text = frame.readText()
                val msg = runCatching { protocolJson.decodeFromString<NetMessage>(text) }.getOrNull() ?: continue
                when (msg) {
                    is Ping -> send(Pong)
                    is Pong -> Unit
                    else -> {
                        if (_incoming.subscriptionCount.value == 0) {
                            combine(_incoming.subscriptionCount, closedState) { c, done -> c > 0 || done }
                                .first { it }
                        }
                        _incoming.emit(msg)
                    }
                }
            }
            dropped = !closed.get()
        } catch (_: Throwable) {
            dropped = !closed.get()
        } finally {
            val notifyBye = dropped && closed.compareAndSet(false, true)
            closedState.value = true
            if (notifyBye) {
                _incoming.tryEmit(Bye)
            }
        }
    }

    private val heartbeatJob: Job = scope.launch {
        while (isActive && !closed.get()) {
            delay(heartbeatMillis)
            if (closed.get()) break
            runCatching { send(Ping) }
        }
    }

    override suspend fun send(message: NetMessage) {
        if (closed.get()) return
        val payload = protocolJson.encodeToString(NetMessage.serializer(), message)
        sendLock.withLock {
            runCatching { session.send(Frame.Text(payload)) }.onFailure { close() }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        closedState.value = true
        heartbeatJob.cancel()
        readerJob.cancel()
        scope.launch {
            runCatching { session.close(CloseReason(CloseReason.Codes.NORMAL, "closed")) }
        }
    }
}
