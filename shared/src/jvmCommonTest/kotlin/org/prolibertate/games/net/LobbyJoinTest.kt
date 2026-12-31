package org.prolibertate.games.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.i18n.EnglishStringsRule
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

class LobbyJoinTest {
    @get:Rule val strings = EnglishStringsRule()

    private val scopes = mutableListOf<CoroutineScope>()
    private val closeables = mutableListOf<() -> Unit>()

    @After
    fun tearDown() {
        closeables.forEach { runCatching { it() } }
        scopes.forEach { it.cancel() }
    }

    private fun newScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }

    @Test
    fun `LineConnection holds messages arriving before first collector subscribes`() = runBlocking {
        val server = ServerSocket(0)
        val clientSocket = Socket()
        closeables += { server.close() }
        closeables += { clientSocket.close() }

        clientSocket.connect(InetSocketAddress("127.0.0.1", server.localPort), 2_000)
        val hostSocket = server.accept()
        closeables += { hostSocket.close() }

        val hostScope = newScope()
        val clientScope = newScope()
        val hostConn = StreamConnection(
            peerId = "guest",
            kind = TransportKind.LAN,
            input = hostSocket.getInputStream(),
            output = hostSocket.getOutputStream(),
            scope = hostScope,
            onClosed = { runCatching { hostSocket.close() } },
        )
        val clientConn = StreamConnection(
            peerId = "host",
            kind = TransportKind.LAN,
            input = clientSocket.getInputStream(),
            output = clientSocket.getOutputStream(),
            scope = clientScope,
            onClosed = { runCatching { clientSocket.close() } },
        )

        // Client sends Hello BEFORE the host has subscribed to hostConn.incoming.
        clientConn.send(Hello(peerId = "device-1", displayName = "Alice"))
        // Give the host's IO reader plenty of time to read the line off the socket.
        delay(150)

        // Now the host attaches its collector; Hello must still be delivered.
        val received = withTimeout(2_000) { hostConn.incoming.first() }
        assertTrue("Expected Hello, got $received", received is Hello)
        assertEquals("Alice", (received as Hello).displayName)
    }

    @Test
    fun `closing LineConnection while waiting for subscriber exits cleanly`() = runBlocking {
        val server = ServerSocket(0)
        val clientSocket = Socket()
        closeables += { server.close() }
        closeables += { clientSocket.close() }

        clientSocket.connect(InetSocketAddress("127.0.0.1", server.localPort), 2_000)
        val hostSocket = server.accept()
        closeables += { hostSocket.close() }

        val hostScope = newScope()
        val clientScope = newScope()
        val hostConn = StreamConnection(
            peerId = "guest",
            kind = TransportKind.LAN,
            input = hostSocket.getInputStream(),
            output = hostSocket.getOutputStream(),
            scope = hostScope,
            onClosed = { runCatching { hostSocket.close() } },
        )
        val clientConn = StreamConnection(
            peerId = "host",
            kind = TransportKind.LAN,
            input = clientSocket.getInputStream(),
            output = clientSocket.getOutputStream(),
            scope = clientScope,
            onClosed = { runCatching { clientSocket.close() } },
        )

        clientConn.send(Hello(peerId = "device-1", displayName = "Alice"))
        delay(100)
        hostConn.close()
        assertFalse(hostConn.isOpen)
    }

    @Test
    fun `LobbyController joins a hosted game over loopback TCP and receives StartGame`() = runBlocking {
        val hostScope = newScope()
        val guestScope = newScope()
        val hostTransport = LoopbackLanTransport()
        val guestTransport = LoopbackLanTransport()
        val hostLobby = LobbyController(hostTransport, hostScope)
        val guestLobby = LobbyController(guestTransport, guestScope)
        closeables += { hostLobby.stop() }
        closeables += { guestLobby.stop() }

        hostLobby.startHosting(
            gameId = GameCatalog.SEQUENCE,
            optionsJson = "{}",
            hostName = "Host",
            seatCount = 2,
            teamOf = { it },
        )
        val endpoint = withTimeout(3_000) {
            hostLobby.state.first { it.endpoint != null }.endpoint!!
        }

        guestLobby.joinAt("127.0.0.1:${endpoint.port}", displayName = "Guest", peerId = "guest-device-1")

        // Guest receives Welcome (with private mySeat) + LobbyUpdate (no deviceIds leaked), and host seats Guest.
        val guestState = withTimeout(4_000) {
            guestLobby.state.first { it.connected && it.mySeat == 1 && it.seats.isNotEmpty() }
        }
        assertTrue(guestState.connected)
        assertEquals(GameCatalog.SEQUENCE, guestState.gameId)
        assertTrue(guestState.seats.all { it.deviceId == null })

        val hostState = withTimeout(2_000) {
            hostLobby.state.first { it.seats.any { s -> s.kind == PlayerKind.HUMAN_REMOTE && s.deviceId == "guest-device-1" } }
        }
        assertEquals(1, hostState.seats.count { it.kind == PlayerKind.HUMAN_REMOTE })

        // Host keeps real seed; guest receives StartGame with seed and deviceIds stripped.
        val hostConfig = hostLobby.startMatch(seed = 42L)
        assertEquals(42L, hostConfig.seed)
        val started = withTimeout(3_000) {
            guestLobby.state.first { it.started != null }.started
        }
        assertNotNull(started)
        assertEquals(0L, started!!.seed)
        assertTrue(started.seats.all { it.deviceId == null })
        assertEquals(1, guestState.mySeat)
    }

    @Test
    fun `LobbyController joins a hosted game from a shared invite message`() = runBlocking {
        val hostScope = newScope()
        val guestScope = newScope()
        val hostLobby = LobbyController(LoopbackLanTransport(), hostScope)
        val guestLobby = LobbyController(LoopbackLanTransport(), guestScope)
        closeables += { hostLobby.stop() }
        closeables += { guestLobby.stop() }

        hostLobby.startHosting(
            gameId = GameCatalog.CATAN,
            optionsJson = "{}",
            hostName = "Alice",
            seatCount = 3,
            teamOf = { it },
        )
        val endpoint = withTimeout(3_000) {
            hostLobby.state.first { it.endpoint != null }.endpoint!!
        }

        val invite = GameInvite(
            address = "127.0.0.1",
            port = endpoint.port,
            gameId = GameCatalog.CATAN,
            hostName = "Alice",
        )
        val sharedText = formatInviteShareText(invite, gameTitle = "Katan", devBuild = false)

        guestLobby.joinAt(sharedText, displayName = "Bob", peerId = "guest-device-2")

        val guestState = withTimeout(4_000) {
            guestLobby.state.first { it.connected && it.mySeat == 1 && it.seats.isNotEmpty() }
        }
        assertTrue(guestState.connected)
        assertFalse(guestState.connecting)
        assertEquals(GameCatalog.CATAN, guestState.gameId)
        assertEquals("Alice", guestState.hostName)
        assertTrue(guestState.seats.all { it.deviceId == null })
    }

    @Test
    fun `isReachableLanInterface excludes VPN, cellular, p2p and container bridges`() {
        assertTrue(isReachableLanInterface("wlan0"))
        assertTrue(isReachableLanInterface("swlan0"))
        assertTrue(isReachableLanInterface("ap0"))
        assertTrue(isReachableLanInterface("eth0"))
        assertTrue(isReachableLanInterface("en0"))

        assertFalse(isReachableLanInterface("tun0"))
        assertFalse(isReachableLanInterface("wg0"))
        assertFalse(isReachableLanInterface("tailscale0"))
        assertFalse(isReachableLanInterface("rmnet_data0"))
        assertFalse(isReachableLanInterface("p2p-wlan0-0"))
        assertFalse(isReachableLanInterface("dummy0"))
        assertFalse(isReachableLanInterface("docker0"))
    }

    /** Minimal real-TCP transport on loopback for testing LobbyController without mDNS. */
    private class LoopbackLanTransport : EndpointTransport {
        override val kind: TransportKind = TransportKind.LAN
        private val _endpoint = MutableStateFlow<HostEndpoint?>(null)
        override val endpoint: StateFlow<HostEndpoint?> = _endpoint.asStateFlow()
        private var serverSocket: ServerSocket? = null

        override fun isAvailable(): Boolean = true

        override fun host(
            displayName: String,
            scope: CoroutineScope,
            purpose: HostPurpose,
        ): Flow<Connection> = callbackFlow {
            val server = withContext(Dispatchers.IO) {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress("127.0.0.1", 0))
                }
            }
            serverSocket = server
            _endpoint.value = HostEndpoint(listOf("127.0.0.1"), server.localPort)
            val acceptJob = scope.launch(Dispatchers.IO) {
                while (isActive && !server.isClosed) {
                    val socket = try {
                        server.accept()
                    } catch (_: Exception) {
                        if (server.isClosed || !isActive) break else continue
                    }
                    socket.tcpNoDelay = true
                    trySend(
                        StreamConnection(
                            peerId = "127.0.0.1:${socket.port}",
                            kind = TransportKind.LAN,
                            input = socket.getInputStream(),
                            output = socket.getOutputStream(),
                            scope = scope,
                            onClosed = { runCatching { socket.close() } },
                        ),
                    )
                }
            }
            awaitClose {
                acceptJob.cancel()
                runCatching { server.close() }
                if (serverSocket === server) {
                    serverSocket = null
                    _endpoint.value = null
                }
            }
        }

        override fun discover(scope: CoroutineScope): Flow<List<DiscoveredHost>> =
            MutableStateFlow(emptyList())

        override suspend fun join(host: DiscoveredHost, scope: CoroutineScope): Connection =
            withContext(Dispatchers.IO) {
                val socket = Socket()
                socket.connect(InetSocketAddress(host.address, host.port), 2_000)
                socket.tcpNoDelay = true
                StreamConnection(
                    peerId = host.id,
                    kind = TransportKind.LAN,
                    input = socket.getInputStream(),
                    output = socket.getOutputStream(),
                    scope = scope,
                    onClosed = { runCatching { socket.close() } },
                )
            }

        override fun stop() {
            runCatching { serverSocket?.close() }
            serverSocket = null
            _endpoint.value = null
        }
    }
}
