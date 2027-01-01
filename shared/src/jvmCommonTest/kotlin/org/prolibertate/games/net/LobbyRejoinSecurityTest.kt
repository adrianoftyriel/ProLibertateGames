package org.prolibertate.games.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.i18n.EnglishStringsRule

class LobbyRejoinSecurityTest {
    @get:Rule val strings = EnglishStringsRule()

    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
    }

    private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }

    private class PipeConnection(
        override val peerId: String,
        val peer: MutableSharedFlow<NetMessage>,
        override val incoming: SharedFlow<NetMessage>,
    ) : Connection {
        override val kind: TransportKind = TransportKind.LAN
        @Volatile override var isOpen: Boolean = true
        override suspend fun send(message: NetMessage) { if (isOpen) peer.emit(message) }
        override fun close() { isOpen = false }
    }

    private fun pairOf(id: String): Pair<PipeConnection, PipeConnection> {
        val h2c = MutableSharedFlow<NetMessage>(replay = 16, extraBufferCapacity = 32)
        val c2h = MutableSharedFlow<NetMessage>(replay = 16, extraBufferCapacity = 32)
        return PipeConnection("host-$id", h2c, c2h) to PipeConnection("client-$id", c2h, h2c)
    }

    private class FakeTransport : EndpointTransport {
        val incoming = MutableSharedFlow<Connection>(extraBufferCapacity = 16)
        private val _endpoint = MutableStateFlow<HostEndpoint?>(null)
        override val kind: TransportKind = TransportKind.LAN
        override val endpoint: StateFlow<HostEndpoint?> = _endpoint.asStateFlow()
        override fun isAvailable(): Boolean = true
        override fun host(displayName: String, scope: CoroutineScope, purpose: HostPurpose): Flow<Connection> = incoming
        override fun discover(scope: CoroutineScope): Flow<List<DiscoveredHost>> = MutableSharedFlow()
        override suspend fun join(host: DiscoveredHost, scope: CoroutineScope): Connection = error("unused")
        override fun stop() = Unit
    }

    @Test
    fun `spoofed peerId cannot hijack another seat and lobby hides deviceIds`() = runBlocking {
        val hostScope = newScope()
        val transport = FakeTransport()
        val lobby = LobbyController(transport, hostScope)
        lobby.startHosting(
            gameId = GameCatalog.CHESS,
            optionsJson = "{}",
            hostName = "Host",
            seatCount = 2,
            teamOf = { it },
        )

        val (aliceHost, aliceClient) = pairOf("alice")
        transport.incoming.emit(aliceHost)
        aliceClient.send(Hello(peerId = "alice-device", displayName = "Alice"))

        val aliceWelcome = withTimeout(2_000) { aliceClient.incoming.filterIsInstance<Welcome>().first() }
        assertTrue(aliceWelcome.accepted)
        assertEquals(1, aliceWelcome.yourSeat)
        val aliceToken = aliceWelcome.rejoinToken
        assertNotNull("Welcome must issue a rejoinToken", aliceToken)

        val lobbyMsg = withTimeout(2_000) { aliceClient.incoming.filterIsInstance<LobbyUpdate>().first() }
        assertTrue("LobbyUpdate must never broadcast deviceIds", lobbyMsg.seats.all { it.deviceId == null })

        // Attacker tries to hijack Alice's seat using Alice's peerId but NO rejoin token.
        val (eveHost, eveClient) = pairOf("eve")
        transport.incoming.emit(eveHost)
        eveClient.send(Hello(peerId = "alice-device", displayName = "Eve"))
        val eveWelcome = withTimeout(2_000) { eveClient.incoming.filterIsInstance<Welcome>().first() }
        assertFalse("Attacker without rejoinToken must be refused on full table", eveWelcome.accepted)
        assertTrue("Alice's live connection must remain open", aliceHost.isOpen)

        // Alice reconnects with her real rejoinToken and reclaims seat 1.
        val (aliceHost2, aliceClient2) = pairOf("alice2")
        transport.incoming.emit(aliceHost2)
        aliceClient2.send(Hello(peerId = "alice-device-new", displayName = "Alice", rejoinToken = aliceToken))
        val rejoinWelcome = withTimeout(2_000) { aliceClient2.incoming.filterIsInstance<Welcome>().first() }
        assertTrue(rejoinWelcome.accepted)
        assertEquals(1, rejoinWelcome.yourSeat)

        // Host starts match; guest StartGame must strip seed and deviceIds.
        val hostConfig = lobby.startMatch(seed = 1234567890123L)
        assertEquals(1234567890123L, hostConfig.seed)
        val guestStart = withTimeout(2_000) { aliceClient2.incoming.filterIsInstance<StartGame>().first() }
        assertEquals(0L, guestStart.config.seed)
        assertTrue(guestStart.config.seats.all { it.deviceId == null })

        lobby.stop()
    }
}
