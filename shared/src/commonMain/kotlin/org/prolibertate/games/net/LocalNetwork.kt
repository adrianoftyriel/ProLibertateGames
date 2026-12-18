package org.prolibertate.games.net

/**
 * Whether two IPv4 addresses are on the same /24.
 *
 * A guess, but a safe one here: every Android hotspot hands out a /24, and the
 * only thing this decides is which of our own addresses to send from. Getting
 * it wrong costs a bind that would not have helped anyway.
 */
fun sameSubnet(a: String, b: String): Boolean {
    val left = a.split('.')
    val right = b.split('.')
    if (left.size != 4 || right.size != 4) return false
    return left.subList(0, 3) == right.subList(0, 3)
}

/**
 * The addresses another device on the same Wi-Fi/LAN could reach this one at,
 * the likeliest first: a hotspot this device is sharing, then Wi-Fi, then the rest.
 */
expect fun localIpv4Addresses(): List<String>

/** An address and port typed in by hand, once it has been made sense of. */
data class ManualAddress(val address: String, val port: Int)

/**
 * Reads what somebody typed into the "connect to" box.
 *
 * Accepts a bare address, since [DEFAULT_HOST_PORT] means the port is usually
 * the same one and asking a person to copy five more digits off another screen
 * is a good way to have them type four of them. A port may still be given
 * after a colon for the case where the usual one was taken.
 */
fun parseManualAddress(typed: String, defaultPort: Int = DEFAULT_HOST_PORT): ManualAddress? {
    val text = typed.trim()
    if (text.isEmpty()) return null

    val colon = text.lastIndexOf(':')
    if (colon < 0) return ManualAddress(text, defaultPort).takeIf { looksLikeHost(it.address) }

    val address = text.substring(0, colon).trim()
    val port = text.substring(colon + 1).trim().toIntOrNull() ?: return null
    if (port !in 1..65_535) return null
    return ManualAddress(address, port).takeIf { looksLikeHost(it.address) }
}

/**
 * Enough of a check to catch a slip, and no more. Anything that survives this
 * is handed to the socket, which is the real judge of whether it exists.
 */
private fun looksLikeHost(address: String): Boolean =
    address.isNotEmpty() && address.none { it.isWhitespace() }
