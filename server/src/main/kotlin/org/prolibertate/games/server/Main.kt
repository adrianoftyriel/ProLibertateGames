package org.prolibertate.games.server

import io.ktor.http.ContentType
import io.ktor.http.Cookie
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import java.io.ByteArrayOutputStream
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.http.content.staticFiles
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.defaultheaders.DefaultHeaders
import io.ktor.server.plugins.forwardedheaders.XForwardedHeaders
import io.ktor.server.plugins.statuspages.StatusPages
import kotlinx.serialization.SerializationException
import org.slf4j.LoggerFactory
import java.net.URI
import io.ktor.server.request.header
import io.ktor.server.request.host
import io.ktor.server.request.path
import io.ktor.server.request.port
import io.ktor.server.request.receive
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.prolibertate.games.mcp.AdminCreateMcpTokenRequest
import org.prolibertate.games.mcp.DebugSnapshotUploadRequest
import org.prolibertate.games.mcp.GameInspectorService
import org.prolibertate.games.mcp.McpProtocolHandler
import org.prolibertate.games.net.online.AcceptInviteRequest
import org.prolibertate.games.net.online.AdminCreateInviteRequest
import org.prolibertate.games.net.online.AdminCreateUserRequest
import org.prolibertate.games.net.online.AdminSecuritySettingsDto
import org.prolibertate.games.net.online.AdminUpdateUserRequest
import org.prolibertate.games.net.online.ApiErrorResponse
import org.prolibertate.games.net.online.AuthStatusResponse
import org.prolibertate.games.net.online.AuthUser
import org.prolibertate.games.net.online.CreateRoomRequest
import org.prolibertate.games.net.online.CreateScoreRoomRequest
import org.prolibertate.games.net.online.LoginRequest
import org.prolibertate.games.net.online.LoginResponse
import org.prolibertate.games.net.online.MfaCodeRequest
import org.prolibertate.games.net.online.MfaDisableRequest
import org.prolibertate.games.net.online.MfaSetupRequest
import org.prolibertate.games.net.online.MfaVerifyRequest
import org.prolibertate.games.net.online.SetRoomReadyRequest
import org.prolibertate.games.net.online.SetupAdminRequest
import org.prolibertate.games.net.online.SwapSeatsRequest
import org.prolibertate.games.net.online.UpdateRoomRequest
import org.prolibertate.games.net.online.UserRole
import org.prolibertate.games.net.online.onlineJson
import java.io.File
import kotlin.time.Duration.Companion.seconds

private const val SESSION_COOKIE = "plg_session"
private const val MAX_BODY_BYTES = 64 * 1024
private const val MAX_SNAPSHOT_BODY_BYTES = 1024 * 1024
private val serverLogger = LoggerFactory.getLogger("PlgServer")

private class BodyTooLargeException(val limitBytes: Int) : RuntimeException("Request body exceeds ${limitBytes / 1024} KB limit.")

private val RequestBodySizeLimitPlugin = createApplicationPlugin("RequestBodySizeLimit") {
    onCall { call ->
        val path = call.request.path()
        val limit = if (path == "/api/debug/snapshots") MAX_SNAPSHOT_BODY_BYTES else MAX_BODY_BYTES
        val declared = call.request.header(HttpHeaders.ContentLength)?.toLongOrNull()
        if (declared != null && declared > limit.toLong()) {
            throw BodyTooLargeException(limit)
        }
    }
    onCallReceive { call, _ ->
        val path = call.request.path()
        val limit = if (path == "/api/debug/snapshots") MAX_SNAPSHOT_BODY_BYTES else MAX_BODY_BYTES
        transformBody { body ->
            val buf = ByteArray(8192)
            val out = ByteArrayOutputStream()
            while (true) {
                val n = body.readAvailable(buf, 0, buf.size)
                if (n <= 0) break
                if (out.size() + n > limit) {
                    throw BodyTooLargeException(limit)
                }
                out.write(buf, 0, n)
            }
            ByteReadChannel(out.toByteArray())
        }
    }
}

fun main() {
    val config = ServerConfig.fromEnv()
    val db = Database(config.dbPath)
    val auth = AuthService(db, config.sessionTtlDays)
    val rooms = RoomManager(db, config.finishedRoomTtlHours)
    val snapshots = DebugSnapshotStore(db)

    val maintenanceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    maintenanceScope.launch {
        while (isActive) {
            delay(6 * 3_600_000L)
            runCatching { auth.pruneExpiredSessions() }
            runCatching { rooms.pruneOldFinishedRooms() }
        }
    }

    Runtime.getRuntime().addShutdownHook(
        Thread {
            runCatching { rooms.shutdown() }
            runCatching { db.close() }
        },
    )

    embeddedServer(CIO, host = config.host, port = config.port) {
        configurePlgServer(config, auth, rooms, snapshots)
    }.start(wait = true)
}

fun Application.configurePlgServer(
    config: ServerConfig,
    auth: AuthService,
    rooms: RoomManager,
    snapshots: DebugSnapshotStore? = null,
) {
    auth.onSessionsRevoked = { userId, tokenHash ->
        rooms.closeSocketsFor(userId, tokenHash)
    }

    val mcpService = GameInspectorService(ServerInspectionProvider(rooms, snapshots ?: DebugSnapshotStore(Database(":memory:"))))
    val mcpHandler = McpProtocolHandler(
        service = mcpService,
        serverName = "pro-libertate-games",
        serverVersion = "1.0.0",
    )
    if (config.trustProxy) {
        install(XForwardedHeaders)
    }
    install(CallLogging)
    install(DefaultHeaders) {
        header("X-Content-Type-Options", "nosniff")
        header("X-Frame-Options", "DENY")
        header("Content-Security-Policy", "frame-ancestors 'none'; object-src 'none'; base-uri 'self'")
        header("Referrer-Policy", "no-referrer")
    }
    install(RequestBodySizeLimitPlugin)
    install(ContentNegotiation) { json(onlineJson) }
    install(WebSockets) {
        pingPeriod = 20.seconds
        timeout = 60.seconds
        maxFrameSize = 64L * 1024L
        masking = false
    }
    install(StatusPages) {
        exception<AuthException> { call, cause ->
            call.respond(HttpStatusCode.fromValue(cause.statusCode), ApiErrorResponse(cause.message ?: "Auth error"))
        }
        exception<RoomException> { call, cause ->
            call.respond(HttpStatusCode.fromValue(cause.statusCode), ApiErrorResponse(cause.message ?: "Room error"))
        }
        exception<SnapshotException> { call, cause ->
            call.respond(HttpStatusCode.fromValue(cause.statusCode), ApiErrorResponse(cause.message ?: "Snapshot error"))
        }
        exception<BodyTooLargeException> { call, cause ->
            call.respond(HttpStatusCode.PayloadTooLarge, ApiErrorResponse(cause.message ?: "Request body too large."))
        }
        exception<BadRequestException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("Invalid request."))
        }
        exception<ContentTransformationException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("Invalid request body."))
        }
        exception<SerializationException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("Invalid JSON payload."))
        }
        exception<Throwable> { call, cause ->
            serverLogger.error("Unhandled server error on ${call.request.path()}", cause)
            call.respond(
                HttpStatusCode.InternalServerError,
                ApiErrorResponse("Internal server error."),
            )
        }
    }

    fun ApplicationCall.extractToken(): String? {
        val bearer = request.header(HttpHeaders.Authorization)
            ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
            ?.substring(7)
            ?.trim()
        if (!bearer.isNullOrEmpty()) return bearer
        return request.cookies[SESSION_COOKIE]?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun ApplicationCall.currentUser(): AuthUser? = auth.authenticate(extractToken())

    fun ApplicationCall.requireUser(): AuthUser =
        currentUser() ?: throw AuthException(401, "Sign in required.")

    fun ApplicationCall.requireAdmin(): AuthUser {
        val user = requireUser()
        if (user.role != UserRole.ADMIN) throw AuthException(403, "Admin access required.")
        return user
    }

    fun ApplicationCall.setSessionCookie(token: String) {
        val proto = request.header("X-Forwarded-Proto") ?: ""
        val secure = proto.equals("https", ignoreCase = true) ||
            config.publicUrl.startsWith("https://", ignoreCase = true)
        response.cookies.append(
            Cookie(
                name = SESSION_COOKIE,
                value = token,
                maxAge = (config.sessionTtlDays * 86_400L).toInt(),
                path = "/",
                httpOnly = true,
                secure = secure,
                extensions = mapOf("SameSite" to "Lax"),
            ),
        )
    }

    fun ApplicationCall.clearSessionCookie() {
        response.cookies.append(
            Cookie(
                name = SESSION_COOKIE,
                value = "",
                maxAge = 0,
                path = "/",
                httpOnly = true,
            ),
        )
    }

    fun ApplicationCall.effectiveBaseUrl(): String {
        if (config.publicUrl.isNotEmpty()) return config.publicUrl
        val scheme = request.header("X-Forwarded-Proto")?.takeIf { it.isNotBlank() } ?: "http"
        val host = request.header(HttpHeaders.Host)?.takeIf { it.isNotBlank() }
            ?: "${request.host()}:${request.port()}"
        return "$scheme://$host"
    }

    /**
     * Client address for rate limiting. Reads the rightmost `X-Forwarded-For` hop
     * added by the trusted reverse proxy (safe for exactly one proxy; if Cloudflare
     * proxying is enabled later, switch to `CF-Connecting-IP` with origin lockdown).
     */
    fun ApplicationCall.clientKey(): String {
        val hop = if (config.trustProxy) {
            request.headers.getAll("X-Forwarded-For")
                ?.lastOrNull()
                ?.substringAfterLast(',')
                ?.trim()
        } else {
            null
        }
        return hop?.takeIf { it.isNotBlank() } ?: request.local.remoteAddress
    }

    fun originOf(rawUrl: String): String? = runCatching {
        val u = URI(rawUrl.trim())
        val scheme = u.scheme?.lowercase() ?: return null
        val host = u.host?.lowercase() ?: return null
        val defaultPort = (scheme == "https" && u.port == 443) || (scheme == "http" && u.port == 80)
        if (u.port == -1 || defaultPort) "$scheme://$host" else "$scheme://$host:${u.port}"
    }.getOrNull()

    fun ApplicationCall.isAllowedWebSocketOrigin(): Boolean {
        val originHeader = request.header(HttpHeaders.Origin)?.trim()
        if (originHeader.isNullOrEmpty()) return true // native clients send no Origin
        val actual = originOf(originHeader) ?: return false
        val expected = originOf(config.publicUrl.ifBlank { effectiveBaseUrl() }) ?: return false
        return actual == expected
    }

    routing {
        get("/healthz") {
            call.respondText("ok", ContentType.Text.Plain)
        }

        // Self-contained admin & invite pages.
        get("/admin") {
            call.respondText(WebPages.adminHtml(), ContentType.Text.Html)
        }
        get("/admin/") {
            call.respondRedirect("/admin")
        }
        get("/invite") {
            call.respondText(WebPages.inviteHtml(), ContentType.Text.Html)
        }
        get("/join") {
            val room = call.request.queryParameters["room"]?.trim().orEmpty()
            val score = call.request.queryParameters["score"]?.trim().orEmpty()
            when {
                room.isNotEmpty() -> call.respondRedirect("/room/$room")
                score.isNotEmpty() -> call.respondRedirect("/score/$score")
                else -> call.respondRedirect("/")
            }
        }

        // MCP Streamable HTTP endpoint (read-only game inspector, Bearer token auth).
        post("/mcp") {
            val bearer = call.request.header(HttpHeaders.Authorization)
                ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
                ?.substring(7)
                ?.trim()
            if (!auth.authenticateMcpToken(bearer)) {
                call.respondText(
                    """{"jsonrpc":"2.0","id":null,"error":{"code":-32001,"message":"Invalid or missing MCP Bearer token"}}""",
                    ContentType.Application.Json,
                    HttpStatusCode.Unauthorized,
                )
                return@post
            }
            val body = call.receiveText()
            val reply = mcpHandler.handleJson(body)
            val status = HttpStatusCode.fromValue(reply.statusCode)
            if (reply.body == null) {
                call.respond(status)
            } else {
                call.respondText(reply.body!!, ContentType.Application.Json, status)
            }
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

        // REST API
        route("/api") {
            route("/auth") {
                get("/status") {
                    call.respond(
                        AuthStatusResponse(
                            setupRequired = auth.isSetupRequired(),
                            user = call.currentUser(),
                            mfaPolicy = auth.getMfaPolicy(),
                        ),
                    )
                }
                post("/setup-admin") {
                    auth.enforceRateLimit("setup:${call.clientKey()}", maxAttempts = 10, windowMs = 60_000L)
                    if (config.setupToken.isNotEmpty()) {
                        val provided = call.request.header("X-Setup-Token")?.trim().orEmpty()
                        val ok = java.security.MessageDigest.isEqual(
                            provided.toByteArray(Charsets.UTF_8),
                            config.setupToken.toByteArray(Charsets.UTF_8),
                        )
                        if (!ok) throw AuthException(403, "Valid setup token required.")
                    }
                    val req = call.receive<SetupAdminRequest>()
                    val (user, token) = auth.setupFirstAdmin(req.username, req.displayName, req.password)
                    call.setSessionCookie(token)
                    call.respond(HttpStatusCode.Created, LoginResponse(user = user, token = token))
                }
                post("/login") {
                    val req = call.receive<LoginRequest>()
                    val res = auth.login(req.username, req.password, call.clientKey(), req.totpCode)
                    if (!res.token.isNullOrBlank()) {
                        call.setSessionCookie(res.token!!)
                    }
                    call.respond(res)
                }
                post("/mfa/verify") {
                    val req = call.receive<MfaVerifyRequest>()
                    val res = auth.verifyMfaChallenge(req.challengeToken, req.code, call.clientKey())
                    if (!res.token.isNullOrBlank()) {
                        call.setSessionCookie(res.token!!)
                    }
                    call.respond(res)
                }
                post("/mfa/enroll") {
                    val req = call.receive<MfaVerifyRequest>()
                    val res = auth.verifyMfaChallenge(req.challengeToken, req.code, call.clientKey())
                    if (!res.token.isNullOrBlank()) {
                        call.setSessionCookie(res.token!!)
                    }
                    call.respond(res)
                }
                post("/mfa/setup") {
                    val user = call.requireUser()
                    auth.enforceRateLimit("mfa-setup:${call.clientKey()}", maxAttempts = 10, windowMs = 60_000L)
                    val req = runCatching { call.receive<MfaSetupRequest>() }.getOrDefault(MfaSetupRequest())
                    call.respond(auth.setupMfaForUser(user, req.currentPassword, req.currentTotpCode))
                }
                post("/mfa/confirm") {
                    val user = call.requireUser()
                    auth.enforceRateLimit("mfa-confirm:${call.clientKey()}", maxAttempts = 10, windowMs = 60_000L)
                    val req = call.receive<MfaCodeRequest>()
                    call.respond(
                        auth.confirmMfaForUser(
                            user = user,
                            code = req.code,
                            currentPassword = req.currentPassword,
                            currentTotpCode = req.currentTotpCode,
                            keepSessionToken = call.extractToken(),
                        ),
                    )
                }
                post("/mfa/disable") {
                    val user = call.requireUser()
                    auth.enforceRateLimit("mfa-disable:${call.clientKey()}", maxAttempts = 10, windowMs = 60_000L)
                    val req = call.receive<MfaDisableRequest>()
                    call.respond(auth.disableMfaForUser(user, req.password, keepSessionToken = call.extractToken()))
                }
                post("/logout") {
                    auth.logout(call.extractToken())
                    call.clearSessionCookie()
                    call.respond(mapOf("ok" to true))
                }
                post("/accept-invite") {
                    auth.enforceRateLimit("invite:${call.clientKey()}", maxAttempts = 10, windowMs = 60_000L)
                    val req = call.receive<AcceptInviteRequest>()
                    val (user, token) = auth.acceptInvite(req.code, req.username, req.displayName, req.password)
                    call.setSessionCookie(token)
                    call.respond(HttpStatusCode.Created, LoginResponse(user = user, token = token))
                }
            }

            route("/admin") {
                get("/settings") {
                    call.requireAdmin()
                    call.respond(AdminSecuritySettingsDto(mfaPolicy = auth.getMfaPolicy()))
                }
                patch("/settings") {
                    call.requireAdmin()
                    val req = call.receive<AdminSecuritySettingsDto>()
                    auth.setMfaPolicy(req.mfaPolicy)
                    call.respond(AdminSecuritySettingsDto(mfaPolicy = auth.getMfaPolicy()))
                }
                get("/users") {
                    call.requireAdmin()
                    call.respond(auth.listUsers())
                }
                post("/users") {
                    call.requireAdmin()
                    val req = call.receive<AdminCreateUserRequest>()
                    call.respond(HttpStatusCode.Created, auth.createUser(req))
                }
                patch("/users/{id}") {
                    val admin = call.requireAdmin()
                    val id = call.parameters["id"] ?: throw AuthException(400, "Missing user id.")
                    val req = call.receive<AdminUpdateUserRequest>()
                    call.respond(auth.updateUser(id, req, admin.id))
                }
                delete("/users/{id}") {
                    val admin = call.requireAdmin()
                    val id = call.parameters["id"] ?: throw AuthException(400, "Missing user id.")
                    auth.deleteUser(id, admin.id)
                    call.respond(mapOf("ok" to true))
                }
                get("/invites") {
                    call.requireAdmin()
                    call.respond(auth.listInvites())
                }
                post("/invites") {
                    val admin = call.requireAdmin()
                    val req = call.receive<AdminCreateInviteRequest>()
                    call.respond(HttpStatusCode.Created, auth.createInvite(req, admin.id, call.effectiveBaseUrl()))
                }
                delete("/invites/{id}") {
                    call.requireAdmin()
                    val id = call.parameters["id"] ?: throw AuthException(400, "Missing invite id.")
                    auth.deleteInvite(id)
                    call.respond(mapOf("ok" to true))
                }
                get("/rooms") {
                    call.requireAdmin()
                    call.respond(rooms.listAllRooms())
                }
                get("/mcp-tokens") {
                    call.requireAdmin()
                    call.respond(auth.listMcpTokens())
                }
                post("/mcp-tokens") {
                    val admin = call.requireAdmin()
                    val req = runCatching { call.receive<AdminCreateMcpTokenRequest>() }
                        .getOrDefault(AdminCreateMcpTokenRequest())
                    call.respond(HttpStatusCode.Created, auth.createMcpToken(req.label, admin.id, call.effectiveBaseUrl()))
                }
                delete("/mcp-tokens/{id}") {
                    call.requireAdmin()
                    val id = call.parameters["id"] ?: throw AuthException(400, "Missing token id.")
                    auth.revokeMcpToken(id)
                    call.respond(mapOf("ok" to true))
                }
                get("/snapshots") {
                    call.requireAdmin()
                    val store = snapshots ?: throw SnapshotException(503, "Snapshot store unavailable.")
                    call.respond(store.list())
                }
            }

            route("/debug/snapshots") {
                get {
                    val user = call.requireUser()
                    val store = snapshots ?: throw SnapshotException(503, "Snapshot store unavailable.")
                    val filter = if (user.role == UserRole.ADMIN) null else user.id
                    call.respond(store.list(userIdFilter = filter))
                }
                post {
                    val user = call.requireUser()
                    val store = snapshots ?: throw SnapshotException(503, "Snapshot store unavailable.")
                    val req = call.receive<DebugSnapshotUploadRequest>()
                    call.respond(HttpStatusCode.Created, store.save(user, req))
                }
                delete("/{id}") {
                    val user = call.requireUser()
                    val store = snapshots ?: throw SnapshotException(503, "Snapshot store unavailable.")
                    val id = call.parameters["id"] ?: throw SnapshotException(400, "Missing snapshot id.")
                    store.delete(id, user, isAdmin = user.role == UserRole.ADMIN)
                    call.respond(mapOf("ok" to true))
                }
            }

            route("/rooms") {
                get {
                    val user = call.requireUser()
                    call.respond(rooms.listRoomsVisibleTo(user.id, isAdmin = user.role == UserRole.ADMIN))
                }
                post {
                    val user = call.requireUser()
                    val req = call.receive<CreateRoomRequest>()
                    call.respond(
                        HttpStatusCode.Created,
                        rooms.createGameRoom(user, req.gameId, req.optionsJson, req.aiDifficulty),
                    )
                }
                get("/{code}") {
                    val user = call.requireUser()
                    val code = call.parameters["code"] ?: throw RoomException(400, "Missing room code.")
                    call.respond(rooms.getRoom(code, user.id, isAdmin = user.role == UserRole.ADMIN))
                }
                post("/{code}/join") {
                    val user = call.requireUser()
                    val code = call.parameters["code"] ?: throw RoomException(400, "Missing room code.")
                    call.respond(rooms.joinGameRoom(code, user))
                }
                post("/{code}/start") {
                    val user = call.requireUser()
                    val code = call.parameters["code"] ?: throw RoomException(400, "Missing room code.")
                    call.respond(rooms.startGameRoom(code, user))
                }
                patch("/{code}") {
                    val user = call.requireUser()
                    val code = call.parameters["code"] ?: throw RoomException(400, "Missing room code.")
                    val req = call.receive<UpdateRoomRequest>()
                    call.respond(rooms.updateGameRoom(code, user, req, isAdmin = user.role == UserRole.ADMIN))
                }
                post("/{code}/ready") {
                    val user = call.requireUser()
                    val code = call.parameters["code"] ?: throw RoomException(400, "Missing room code.")
                    val req = call.receive<SetRoomReadyRequest>()
                    call.respond(rooms.setSeatReady(code, user, req.ready))
                }
                post("/{code}/return-to-lobby") {
                    val user = call.requireUser()
                    val code = call.parameters["code"] ?: throw RoomException(400, "Missing room code.")
                    call.respond(rooms.returnRoomToLobby(code, user, isAdmin = user.role == UserRole.ADMIN))
                }
                post("/{code}/swap-seats") {
                    val user = call.requireUser()
                    val code = call.parameters["code"] ?: throw RoomException(400, "Missing room code.")
                    val req = call.receive<SwapSeatsRequest>()
                    call.respond(rooms.swapSeats(code, user, req.seatA, req.seatB, isAdmin = user.role == UserRole.ADMIN))
                }
                delete("/{code}") {
                    val user = call.requireUser()
                    val code = call.parameters["code"] ?: throw RoomException(400, "Missing room code.")
                    rooms.deleteRoom(code, user, isAdmin = user.role == UserRole.ADMIN)
                    call.respond(mapOf("ok" to true))
                }
            }

            post("/score-rooms") {
                val user = call.requireUser()
                val req = call.receive<CreateScoreRoomRequest>()
                call.respond(HttpStatusCode.Created, rooms.createScoreRoom(user, req.title))
            }
            post("/score-rooms/{code}/join") {
                val user = call.requireUser()
                val code = call.parameters["code"] ?: throw RoomException(400, "Missing room code.")
                call.respond(rooms.joinScoreRoom(code, user))
            }
        }

        // WebSockets
        webSocket("/ws/rooms/{code}") {
            if (!call.isAllowedWebSocketOrigin()) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Cross-origin WebSocket rejected"))
                return@webSocket
            }
            val rawToken = call.extractToken()
            val user = auth.authenticate(rawToken)
            if (user == null) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Sign in required"))
                return@webSocket
            }
            val tokenHash = rawToken?.let(Crypto::sha256Hex)
            val code = call.parameters["code"].orEmpty()
            try {
                rooms.handleGameSocket(
                    codeRaw = code,
                    user = user,
                    session = this,
                    sessionTokenHash = tokenHash,
                    isSessionValid = { auth.authenticate(rawToken) != null },
                )
            } catch (e: RoomException) {
                close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, e.message ?: "Room error"))
            }
        }

        webSocket("/ws/score/{code}") {
            if (!call.isAllowedWebSocketOrigin()) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Cross-origin WebSocket rejected"))
                return@webSocket
            }
            val rawToken = call.extractToken()
            val user = auth.authenticate(rawToken)
            if (user == null) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Sign in required"))
                return@webSocket
            }
            val tokenHash = rawToken?.let(Crypto::sha256Hex)
            val code = call.parameters["code"].orEmpty()
            try {
                rooms.handleScoreSocket(
                    codeRaw = code,
                    user = user,
                    session = this,
                    sessionTokenHash = tokenHash,
                    isAdmin = user.role == UserRole.ADMIN,
                    isSessionValid = { auth.authenticate(rawToken) != null },
                )
            } catch (e: RoomException) {
                close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, e.message ?: "Room error"))
            }
        }

        // Sound effects
        if (config.audioDir.isDirectory) {
            staticFiles("/audio", config.audioDir)
        }

        // Web app (wasmJs bundle) with SPA fallback for /room/{code}, /score/{code}, etc.
        if (config.staticDir.isDirectory) {
            staticFiles("/", config.staticDir) {
                default("index.html")
                contentType { file ->
                    when (file.extension.lowercase()) {
                        "webmanifest" -> ContentType("application", "manifest+json")
                        else -> null
                    }
                }
                cacheControl { file ->
                    when (file.name) {
                        "sw.js", "manifest.webmanifest", "index.html" -> listOf(io.ktor.http.CacheControl.NoCache(null))
                        else -> emptyList()
                    }
                }
                exclude { url ->
                    val p = url.path
                    p.startsWith("/api/") || p.startsWith("/ws/") || p == "/admin" || p == "/invite" || p == "/mcp"
                }
            }
            val indexFile = File(config.staticDir, "index.html")
            get("/room/{code}") {
                if (indexFile.isFile) call.respondFile(indexFile)
                else call.respond(HttpStatusCode.NotFound, "Web client bundle not installed.")
            }
            get("/score/{code}") {
                if (indexFile.isFile) call.respondFile(indexFile)
                else call.respond(HttpStatusCode.NotFound, "Web client bundle not installed.")
            }
        } else {
            get("/") {
                call.respondText(
                    "Pro Libertate Games server is running. Admin: /admin",
                    ContentType.Text.Plain,
                )
            }
        }
    }
}
