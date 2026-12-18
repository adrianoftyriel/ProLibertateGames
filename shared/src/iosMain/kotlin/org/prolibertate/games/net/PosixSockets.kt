package org.prolibertate.games.net

import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import org.prolibertate.games.platform.PlatformLock
import org.prolibertate.games.platform.withLock
import platform.darwin.freeifaddrs
import platform.darwin.getifaddrs
import platform.darwin.ifaddrs
import platform.posix.AF_INET
import platform.posix.EINPROGRESS
import platform.posix.EINTR
import platform.posix.F_GETFL
import platform.posix.F_SETFL
import platform.posix.IPPROTO_TCP
import platform.posix.O_NONBLOCK
import platform.posix.POLLIN
import platform.posix.POLLOUT
import platform.posix.SHUT_RDWR
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_ERROR
import platform.posix.SO_KEEPALIVE
import platform.posix.SO_REUSEADDR
import platform.posix.accept
import platform.posix.addrinfo
import platform.posix.bind
import platform.posix.close
import platform.posix.connect
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.freeaddrinfo
import platform.posix.getaddrinfo
import platform.posix.getsockname
import platform.posix.getsockopt
import platform.posix.listen
import platform.posix.memset
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.recv
import platform.posix.send
import platform.posix.setsockopt
import platform.posix.shutdown
import platform.posix.sockaddr
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.socklen_tVar

// Darwin's values, spelled out rather than imported: not every header that
// defines them is part of Kotlin/Native's posix bindings.
private const val SO_NOSIGPIPE = 0x1022
private const val TCP_NODELAY = 0x01
private const val IFF_UP = 0x1
private const val IFF_LOOPBACK = 0x8

/** A port number in network byte order, and back: the swap is its own inverse. */
private fun swapPort(port: Int): UShort = (((port and 0xFF) shl 8) or ((port shr 8) and 0xFF)).toUShort()

/** Dotted text for an IPv4 address as `in_addr.s_addr` holds it, in network byte order. */
internal fun ipv4Text(address: UInt): String =
    "${address and 0xFFu}.${(address shr 8) and 0xFFu}.${(address shr 16) and 0xFFu}.${(address shr 24) and 0xFFu}"

private fun setIntOption(fd: Int, level: Int, option: Int, value: Int) = memScoped {
    val v = alloc<IntVar>()
    v.value = value
    setsockopt(fd, level, option, v.ptr, sizeOf<IntVar>().convert())
}

/** Options every link gets: a dead peer must not raise SIGPIPE and take the app with it. */
private fun configureLink(fd: Int) {
    setIntOption(fd, SOL_SOCKET, SO_NOSIGPIPE, 1)
    setIntOption(fd, SOL_SOCKET, SO_KEEPALIVE, 1)
    setIntOption(fd, IPPROTO_TCP, TCP_NODELAY, 1)
}

/** A listening TCP socket on every interface, or null if [port] cannot be had. 0 takes any port. */
internal fun listenTcp(port: Int): Int? = memScoped {
    val fd = socket(AF_INET, SOCK_STREAM, 0)
    if (fd < 0) return null
    setIntOption(fd, SOL_SOCKET, SO_REUSEADDR, 1)
    setIntOption(fd, SOL_SOCKET, SO_NOSIGPIPE, 1)
    val address = alloc<sockaddr_in>()
    memset(address.ptr, 0, sizeOf<sockaddr_in>().convert())
    address.sin_len = sizeOf<sockaddr_in>().convert()
    address.sin_family = AF_INET.convert()
    address.sin_port = swapPort(port)
    address.sin_addr.s_addr = 0u // INADDR_ANY
    if (bind(fd, address.ptr.reinterpret(), sizeOf<sockaddr_in>().convert()) != 0 || listen(fd, 8) != 0) {
        close(fd)
        return null
    }
    fd
}

/** The port a bound socket ended up on. */
internal fun boundPort(fd: Int): Int = memScoped {
    val address = alloc<sockaddr_in>()
    val length = alloc<socklen_tVar>()
    length.value = sizeOf<sockaddr_in>().convert()
    if (getsockname(fd, address.ptr.reinterpret(), length.ptr) != 0) return 0
    swapPort(address.sin_port.toInt()).toInt()
}

/** A link [listener] accepted, and the address it came from. */
internal class Accepted(val fd: Int, val address: String)

/**
 * Waits up to [timeoutMs] for a client. Null when none came in time, so the
 * caller can check whether it should still be listening; throws once the
 * listening socket is no use.
 */
internal fun acceptWithin(listener: Int, timeoutMs: Int): Accepted? = memScoped {
    val waiting = alloc<pollfd>()
    waiting.fd = listener
    waiting.events = POLLIN.convert()
    waiting.revents = 0
    val ready = poll(waiting.ptr, 1.convert(), timeoutMs)
    if (ready == 0 || (ready < 0 && errno == EINTR)) return null
    check(ready > 0 && (waiting.revents.toInt() and POLLIN) != 0) { "The listening socket failed" }
    val address = alloc<sockaddr_in>()
    val length = alloc<socklen_tVar>()
    length.value = sizeOf<sockaddr_in>().convert()
    val fd = accept(listener, address.ptr.reinterpret(), length.ptr)
    if (fd < 0) return null
    configureLink(fd)
    Accepted(fd, ipv4Text(address.sin_addr.s_addr))
}

/** Connects to [host]:[port], giving up after [timeoutMs]. Returns the connected socket. */
internal fun connectTcp(host: String, port: Int, timeoutMs: Int): Int = memScoped {
    val hints = alloc<addrinfo>()
    memset(hints.ptr, 0, sizeOf<addrinfo>().convert())
    hints.ai_family = AF_INET
    hints.ai_socktype = SOCK_STREAM
    val found = alloc<CPointerVar<addrinfo>>()
    check(getaddrinfo(host, null, hints.ptr, found.ptr) == 0) { "Cannot find $host" }
    val target = alloc<sockaddr_in>()
    try {
        val info = found.value?.pointed ?: error("Cannot find $host")
        val resolved = info.ai_addr?.reinterpret<sockaddr_in>()?.pointed ?: error("Cannot find $host")
        memset(target.ptr, 0, sizeOf<sockaddr_in>().convert())
        target.sin_len = sizeOf<sockaddr_in>().convert()
        target.sin_family = AF_INET.convert()
        target.sin_port = swapPort(port)
        target.sin_addr.s_addr = resolved.sin_addr.s_addr
    } finally {
        freeaddrinfo(found.value)
    }

    val fd = socket(AF_INET, SOCK_STREAM, 0)
    check(fd >= 0) { "Cannot open a socket" }
    try {
        configureLink(fd)
        // Non-blocking for the connect alone, so an address that never answers
        // costs [timeoutMs] rather than the system's minute and a quarter.
        val flags = fcntl(fd, F_GETFL, 0)
        fcntl(fd, F_SETFL, flags or O_NONBLOCK)
        if (connect(fd, target.ptr.reinterpret<sockaddr>(), sizeOf<sockaddr_in>().convert()) != 0) {
            check(errno == EINPROGRESS) { "Cannot reach $host:$port" }
            val waiting = alloc<pollfd>()
            waiting.fd = fd
            waiting.events = POLLOUT.convert()
            waiting.revents = 0
            check(poll(waiting.ptr, 1.convert(), timeoutMs) > 0) { "Timed out reaching $host:$port" }
            val error = alloc<IntVar>()
            val length = alloc<socklen_tVar>()
            length.value = sizeOf<IntVar>().convert()
            getsockopt(fd, SOL_SOCKET, SO_ERROR, error.ptr, length.ptr)
            check(error.value == 0) { "Cannot reach $host:$port" }
        }
        fcntl(fd, F_SETFL, flags)
        fd
    } catch (e: Throwable) {
        close(fd)
        throw e
    }
}

/**
 * This device's IPv4 addresses, read with `getifaddrs`: the hotspot bridge it
 * may be sharing first, then Wi-Fi, then anything else that another device on
 * the LAN could reach. Cellular and VPN tunnels are left out.
 */
actual fun localIpv4Addresses(): List<String> = memScoped {
    val head = alloc<CPointerVar<ifaddrs>>()
    if (getifaddrs(head.ptr) != 0) return emptyList()
    val found = mutableListOf<Pair<Int, String>>()
    try {
        var cursor = head.value
        while (cursor != null) {
            val entry = cursor.pointed
            val address = entry.ifa_addr
            val flags = entry.ifa_flags.toInt()
            val name = entry.ifa_name?.toKString().orEmpty()
            val reachable = (flags and IFF_UP) != 0 && (flags and IFF_LOOPBACK) == 0 &&
                listOf("pdp_ip", "utun", "ipsec", "awdl", "llw").none { name.startsWith(it) }
            if (address != null && reachable && address.pointed.sa_family.toInt() == AF_INET) {
                val text = ipv4Text(address.reinterpret<sockaddr_in>().pointed.sin_addr.s_addr)
                val rank = when {
                    name.startsWith("bridge") -> 0
                    name.startsWith("en") -> 1
                    else -> 2
                }
                found += rank to text
            }
            cursor = entry.ifa_next
        }
    } finally {
        freeifaddrs(head.value)
    }
    found.sortedBy { it.first }.map { it.second }.distinct()
}

/**
 * A [LineConnection] over a connected POSIX socket.
 *
 * The descriptor is closed only once neither the reader nor a writer is using
 * it, because a closed descriptor number is handed straight out again and a
 * late write would land on somebody else's socket. Cutting the link from
 * outside is a `shutdown`, which wakes a blocked read or write without that risk.
 */
internal class SocketConnection(
    peerId: String,
    private val fd: Int,
    scope: CoroutineScope,
    private val onClosed: () -> Unit = {},
) : LineConnection(peerId, TransportKind.LAN, scope) {

    private val lock = PlatformLock()
    private var readerDone = false
    private var writing = false
    private var fdClosed = false

    private var buffer = ByteArray(4096)
    private var buffered = 0
    private val chunk = ByteArray(4096)

    init {
        start()
    }

    override fun readLine(): String? {
        while (true) {
            val newline = (0 until buffered).firstOrNull { buffer[it] == '\n'.code.toByte() }
            if (newline != null) {
                val line = buffer.decodeToString(0, newline).removeSuffix("\r")
                buffer.copyInto(buffer, 0, newline + 1, buffered)
                buffered -= newline + 1
                return line
            }
            val read = chunk.usePinned { recv(fd, it.addressOf(0), chunk.size.convert(), 0) }
            if (read < 0 && errno == EINTR) continue
            if (read <= 0) {
                // As BufferedReader does: a last line without its newline still counts.
                if (buffered == 0) return null
                val line = buffer.decodeToString(0, buffered)
                buffered = 0
                return line
            }
            val count = read.toInt()
            if (buffered + count > buffer.size) buffer = buffer.copyOf(maxOf(buffer.size * 2, buffered + count))
            chunk.copyInto(buffer, buffered, 0, count)
            buffered += count
        }
    }

    override fun writeLine(line: String) {
        lock.withLock {
            check(!fdClosed && !readerDone) { "The link is closed" }
            writing = true
        }
        try {
            val bytes = (line + "\n").encodeToByteArray()
            var sent = 0
            bytes.usePinned { pinned ->
                while (sent < bytes.size) {
                    val n = send(fd, pinned.addressOf(sent), (bytes.size - sent).convert(), 0)
                    if (n < 0 && errno == EINTR) continue
                    check(n > 0) { "The link is closed" }
                    sent += n.toInt()
                }
            }
        } finally {
            lock.withLock {
                writing = false
                if (readerDone) closeFd()
            }
        }
    }

    override fun closeReader() = lock.withLock {
        readerDone = true
        if (!fdClosed) shutdown(fd, SHUT_RDWR)
        if (!writing) closeFd()
    }

    override fun closeLink() {
        lock.withLock { if (!fdClosed) shutdown(fd, SHUT_RDWR) }
        onClosed()
    }

    /** Under [lock]. */
    private fun closeFd() {
        if (fdClosed) return
        fdClosed = true
        close(fd)
    }
}
