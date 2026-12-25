package org.prolibertate.games.net

import org.prolibertate.games.PlgBuildInfo
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.i18n.Str

/** Custom URL schemes handled by the production and dev builds respectively. */
const val INVITE_SCHEME_PROD = "plg"
const val INVITE_SCHEME_DEV = "plg-dev"

/** Public web hosts serving the invite landing page alongside the download page. */
const val INVITE_WEB_BASE_URL = "${PlgBuildInfo.BASE_URL}/join"
private const val INVITE_PRIMARY_WEB_HOST = "apps.saskvalleytech.com"
private const val INVITE_PRIMARY_WEB_PATH = "/plg/join"
private const val INVITE_ALT_WEB_HOST = "plg.wallacenet.ca"
private const val INVITE_ALT_WEB_PATH = "/join"

private const val MAX_INVITE_FIELD_LENGTH = 64

/**
 * Everything another player's device needs to join a hosted multiplayer game.
 *
 * Travels either as a shareable web link (`https://apps.saskvalleytech.com/plg/join?...`),
 * a direct app link (`plg://join?...` / `plg-dev://join?...`), or a bare LAN
 * address pasted into the Join screen.
 */
data class GameInvite(
    val address: String,
    val port: Int = DEFAULT_HOST_PORT,
    val gameId: String? = null,
    val hostName: String? = null,
) {
    /** Compact `host` or `host:port` string suitable for display or typing by hand. */
    fun addressText(): String =
        if (port == DEFAULT_HOST_PORT) address else "$address:$port"

    /**
     * Clickable HTTPS invite link for messaging apps, SMS, and email.
     *
     * Messaging apps auto-link `https://` URLs reliably whereas custom schemes
     * are often left as plain text. Android opens this directly when installed;
     * browsers land on the static `/join` page, which hands off to the app via
     * [toDeepLink] or offers the download link.
     */
    fun toWebUrl(devBuild: Boolean = PlgBuildInfo.DEV_BUILD): String =
        "$INVITE_WEB_BASE_URL?${buildQueryString(includeDevFlag = devBuild)}"

    /** Direct app-scheme URL (`plg://join?...` or `plg-dev://join?...`). */
    fun toDeepLink(devBuild: Boolean = PlgBuildInfo.DEV_BUILD): String {
        val scheme = if (devBuild) INVITE_SCHEME_DEV else INVITE_SCHEME_PROD
        return "$scheme://join?${buildQueryString(includeDevFlag = false)}"
    }

    private fun buildQueryString(includeDevFlag: Boolean): String = buildList {
        add("host=${encodeQueryComponent(address)}")
        if (port != DEFAULT_HOST_PORT) {
            add("port=$port")
        }
        gameId?.trim()?.takeIf { it.isNotEmpty() }?.let {
            add("game=${encodeQueryComponent(it)}")
        }
        hostName?.trim()?.takeIf { it.isNotEmpty() }?.let {
            add("by=${encodeQueryComponent(it.take(MAX_INVITE_FIELD_LENGTH))}")
        }
        if (includeDevFlag) {
            add("dev=1")
        }
    }.joinToString("&")
}

/** Subject line for share sheets that accept one (such as email). */
fun formatInviteSubject(gameTitle: String?): String {
    val cleanTitle = gameTitle?.trim()?.takeIf { it.isNotEmpty() }
    return if (cleanTitle != null) {
        AppText.get(Str.lobby_share_subject, cleanTitle)
    } else {
        AppText.get(Str.lobby_share_subject_generic)
    }
}

/**
 * Human-readable invite message carrying the clickable invite link and a plain
 * address fallback for joining on the same Wi-Fi or hotspot.
 */
fun formatInviteShareText(
    invite: GameInvite,
    gameTitle: String?,
    devBuild: Boolean = PlgBuildInfo.DEV_BUILD,
): String {
    val cleanHost = invite.hostName?.trim()?.takeIf { it.isNotEmpty() }
    val cleanGame = gameTitle?.trim()?.takeIf { it.isNotEmpty() }
    val headline = when {
        cleanHost != null && cleanGame != null ->
            AppText.get(Str.lobby_invite_body_host_game, cleanHost, cleanGame)
        cleanGame != null ->
            AppText.get(Str.lobby_invite_body_game, cleanGame)
        cleanHost != null ->
            AppText.get(Str.lobby_invite_body_host, cleanHost)
        else ->
            AppText.get(Str.lobby_invite_body_generic)
    }
    val link = invite.toWebUrl(devBuild = devBuild)
    val footer = AppText.get(Str.lobby_invite_body_footer, invite.addressText())
    return "$headline\n$link\n$footer"
}

/**
 * Extracts a [GameInvite] from a deep link, a web invite URL, a whole pasted
 * invite message containing one, or a plain `host[:port]` manual address.
 */
fun parseGameInvite(
    input: String,
    defaultPort: Int = DEFAULT_HOST_PORT,
): GameInvite? {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return null

    // Look for an invite URL anywhere in the text so pasting an entire shared
    // message works just as smoothly as tapping the link directly.
    for (candidate in extractUrls(trimmed)) {
        parseInviteUrl(candidate, defaultPort)?.let { return it }
    }

    // If the input looks like a URL with a scheme we did not recognise as an
    // invite, refuse it rather than letting parseManualAddress mistake "https"
    // for a host name.
    if (trimmed.contains("://")) return null

    val manual = parseManualAddress(trimmed, defaultPort) ?: return null
    return GameInvite(address = manual.address, port = manual.port)
}

private val URL_PATTERN = Regex(
    pattern = """(?:plg-dev|plg|https?)://\S+""",
    option = RegexOption.IGNORE_CASE,
)

private fun extractUrls(text: String): Sequence<String> =
    URL_PATTERN.findAll(text).map { match ->
        match.value.trimEnd('.', ',', '!', '?', ';', ':', ')', '>', ']', '"', '\'')
    }

private fun parseInviteUrl(url: String, defaultPort: Int): GameInvite? {
    val schemeSep = url.indexOf("://")
    if (schemeSep <= 0) return null
    val scheme = url.substring(0, schemeSep).lowercase()
    val remainder = url.substring(schemeSep + 3)

    val hashIndex = remainder.indexOf('#')
    val withoutFragment = if (hashIndex >= 0) remainder.substring(0, hashIndex) else remainder
    val queryIndex = withoutFragment.indexOf('?')
    val authorityAndPath = if (queryIndex >= 0) withoutFragment.substring(0, queryIndex) else withoutFragment
    val query = if (queryIndex >= 0) withoutFragment.substring(queryIndex + 1) else ""

    val slashIndex = authorityAndPath.indexOf('/')
    val authority = (if (slashIndex >= 0) authorityAndPath.substring(0, slashIndex) else authorityAndPath).lowercase()
    val rawPath = if (slashIndex >= 0) authorityAndPath.substring(slashIndex) else ""
    val normalizedPath = rawPath.trimEnd('/')

    val validRoute = when (scheme) {
        INVITE_SCHEME_PROD, INVITE_SCHEME_DEV ->
            authority == "join" && (normalizedPath.isEmpty() || normalizedPath.startsWith("/"))
        "https", "http" ->
            (authority == INVITE_PRIMARY_WEB_HOST && normalizedPath.equals(INVITE_PRIMARY_WEB_PATH, ignoreCase = true)) ||
                (authority == INVITE_ALT_WEB_HOST && normalizedPath.equals(INVITE_ALT_WEB_PATH, ignoreCase = true))
        else -> false
    }
    if (!validRoute) return null

    val params = parseQueryParams(query)
    val rawHost = (params["host"] ?: params["h"] ?: normalizedPath.removePrefix("/").takeIf {
        (scheme == INVITE_SCHEME_PROD || scheme == INVITE_SCHEME_DEV) && it.isNotEmpty()
    })?.trim() ?: return null

    val rawPort = (params["port"] ?: params["p"])?.trim()
    val parsedAddress: ManualAddress = if (rawPort != null) {
        if (rawHost.contains(':')) return null
        val portNum = rawPort.toIntOrNull() ?: return null
        if (portNum !in 1..65_535) return null
        parseManualAddress("$rawHost:$portNum", defaultPort) ?: return null
    } else {
        parseManualAddress(rawHost, defaultPort) ?: return null
    }

    val gameId = (params["game"] ?: params["g"])
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.take(MAX_INVITE_FIELD_LENGTH)
    val hostName = (params["by"] ?: params["hostName"])
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.take(MAX_INVITE_FIELD_LENGTH)

    return GameInvite(
        address = parsedAddress.address,
        port = parsedAddress.port,
        gameId = gameId,
        hostName = hostName,
    )
}

private fun parseQueryParams(query: String): Map<String, String> {
    if (query.isEmpty()) return emptyMap()
    val out = linkedMapOf<String, String>()
    for (part in query.split('&')) {
        if (part.isEmpty()) continue
        val eq = part.indexOf('=')
        if (eq < 0) {
            out[decodeQueryComponent(part)] = ""
        } else {
            val key = decodeQueryComponent(part.substring(0, eq))
            val value = decodeQueryComponent(part.substring(eq + 1))
            if (key.isNotEmpty()) out[key] = value
        }
    }
    return out
}

private const val HEX_DIGITS = "0123456789ABCDEF"

internal fun encodeQueryComponent(value: String): String {
    val bytes = value.encodeToByteArray()
    val out = StringBuilder(bytes.size)
    for (b in bytes) {
        val code = b.toInt() and 0xFF
        val ch = code.toChar()
        if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' ||
            ch == '-' || ch == '_' || ch == '.' || ch == '~'
        ) {
            out.append(ch)
        } else {
            out.append('%')
            out.append(HEX_DIGITS[(code ushr 4) and 0x0F])
            out.append(HEX_DIGITS[code and 0x0F])
        }
    }
    return out.toString()
}

internal fun decodeQueryComponent(encoded: String): String {
    val bytes = ByteArray(encoded.length)
    var outIdx = 0
    var i = 0
    while (i < encoded.length) {
        val ch = encoded[i]
        when {
            ch == '+' -> {
                bytes[outIdx++] = ' '.code.toByte()
                i++
            }
            ch == '%' && i + 2 < encoded.length -> {
                val hi = hexDigit(encoded[i + 1])
                val lo = hexDigit(encoded[i + 2])
                if (hi >= 0 && lo >= 0) {
                    bytes[outIdx++] = ((hi shl 4) or lo).toByte()
                    i += 3
                } else {
                    bytes[outIdx++] = '%'.code.toByte()
                    i++
                }
            }
            else -> {
                val utf8 = ch.toString().encodeToByteArray()
                // Rare non-ASCII characters in an already-decoded URL need extra room.
                if (outIdx + utf8.size > bytes.size) {
                    return decodeQueryComponentSlow(encoded)
                }
                for (b in utf8) bytes[outIdx++] = b
                i++
            }
        }
    }
    return bytes.copyOf(outIdx).decodeToString()
}

private fun decodeQueryComponentSlow(encoded: String): String {
    val out = ArrayList<Byte>(encoded.length * 2)
    var i = 0
    while (i < encoded.length) {
        val ch = encoded[i]
        when {
            ch == '+' -> {
                out.add(' '.code.toByte())
                i++
            }
            ch == '%' && i + 2 < encoded.length -> {
                val hi = hexDigit(encoded[i + 1])
                val lo = hexDigit(encoded[i + 2])
                if (hi >= 0 && lo >= 0) {
                    out.add(((hi shl 4) or lo).toByte())
                    i += 3
                } else {
                    out.add('%'.code.toByte())
                    i++
                }
            }
            else -> {
                for (b in ch.toString().encodeToByteArray()) out.add(b)
                i++
            }
        }
    }
    return ByteArray(out.size) { out[it] }.decodeToString()
}

private fun hexDigit(ch: Char): Int = when (ch) {
    in '0'..'9' -> ch - '0'
    in 'a'..'f' -> ch - 'a' + 10
    in 'A'..'F' -> ch - 'A' + 10
    else -> -1
}
