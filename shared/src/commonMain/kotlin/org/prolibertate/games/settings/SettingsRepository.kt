package org.prolibertate.games.settings

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.platform.KeyValueStore

/**
 * User settings.
 *
 * [animationSpeed] is a multiplier rather than a duration so every animated
 * thing in the app can scale off one number: 0.5x is slow and deliberate, 2x
 * is for people who already know the rules.
 */
data class Settings(
    val soundEnabled: Boolean = true,
    val animationSpeed: Float = 1.0f,
    val checkForUpdatesOnLaunch: Boolean = true,
    /** Multiplies the system font size across the whole app. */
    val textScale: Float = 1.0f,
    /**
     * Exactly what the user has typed, which may be blank while they are
     * mid-edit. Nothing substitutes a default into this value: doing so meant
     * that clearing the field wrote "Player" straight back and the text
     * snapped back before a real name could be typed.
     */
    val playerName: String = "",
    /** Stops the screen sleeping while the Scorekeeper is open. */
    val keepScreenOnInScorekeeper: Boolean = true,
    /** The language of the whole app; SYSTEM follows the phone. */
    val language: AppLanguage = AppLanguage.SYSTEM,
    /** Marks legal squares, selected cards and valid targets across every game. */
    val highlightColor: HighlightColor = HighlightColor.DEFAULT,
    /** Base URL of the user's self-hosted online game server (blank = same-origin on web). */
    val onlineServerUrl: String = "",
    /** Saved bearer token for native-app online sessions (unused on web cookies). */
    val onlineAuthToken: String = "",
    /** Desktop-only: enables the opt-in local loopback MCP server (`127.0.0.1`). */
    val mcpServerEnabled: Boolean = false,
    /** Desktop-only: TCP port for the local loopback MCP server. */
    val mcpServerPort: Int = DEFAULT_MCP_PORT,
    /** Desktop-only: Bearer token required by the local loopback MCP server. */
    val mcpAuthToken: String = "",
) {
    /**
     * The name other players actually see. This is where the default lives, so
     * an empty field is a display concern rather than something written back
     * into what the user is typing.
     */
    val displayName: String get() = playerName.trim().ifBlank { defaultPlayerName() }

    /** Scales a nominal duration by the chosen speed. */
    fun scaled(millis: Long): Long =
        (millis / animationSpeed.coerceIn(MIN_SPEED, MAX_SPEED)).toLong()

    companion object {
        const val MIN_SPEED = 0.5f
        const val MAX_SPEED = 2.0f
        const val MIN_TEXT_SCALE = 0.8f
        const val MAX_TEXT_SCALE = 1.6f
        const val DEFAULT_PLAYER_NAME = "Player"
        const val DEFAULT_MCP_PORT = 48177
        const val MIN_MCP_PORT = 1024
        const val MAX_MCP_PORT = 65535

        /** The fallback name, in the app's language once the UI has installed one. */
        private fun defaultPlayerName(): String =
            AppText.source?.string(Str.default_player_name, emptyArray()) ?: DEFAULT_PLAYER_NAME
    }
}

class SettingsRepository(private val store: KeyValueStore) {

    private object Keys {
        const val SOUND = "sound_enabled"
        const val SPEED = "animation_speed"
        const val UPDATE_ON_LAUNCH = "check_updates_on_launch"
        const val TEXT_SCALE = "text_scale"
        const val NAME = "player_name"
        const val KEEP_AWAKE_SCOREKEEPER = "keep_screen_on_scorekeeper"
        const val LANGUAGE = "app_language"
        const val HIGHLIGHT = "highlight_color"
        const val ONLINE_SERVER_URL = "online_server_url"
        const val ONLINE_AUTH_TOKEN = "online_auth_token"
        const val MCP_ENABLED = "mcp_server_enabled"
        const val MCP_PORT = "mcp_server_port"
        const val MCP_TOKEN = "mcp_auth_token"
    }

    val settings: Flow<Settings> = store.data.map { prefs ->
        Settings(
            soundEnabled = prefs.getBoolean(Keys.SOUND) ?: true,
            animationSpeed = prefs.getFloat(Keys.SPEED) ?: 1.0f,
            checkForUpdatesOnLaunch = prefs.getBoolean(Keys.UPDATE_ON_LAUNCH) ?: true,
            textScale = (prefs.getFloat(Keys.TEXT_SCALE) ?: 1.0f)
                .coerceIn(Settings.MIN_TEXT_SCALE, Settings.MAX_TEXT_SCALE),
            playerName = prefs.getString(Keys.NAME) ?: "",
            keepScreenOnInScorekeeper = prefs.getBoolean(Keys.KEEP_AWAKE_SCOREKEEPER) ?: true,
            language = AppLanguage.fromTag(prefs.getString(Keys.LANGUAGE)),
            highlightColor = HighlightColor.fromTag(prefs.getString(Keys.HIGHLIGHT)),
            onlineServerUrl = prefs.getString(Keys.ONLINE_SERVER_URL) ?: "",
            onlineAuthToken = prefs.getString(Keys.ONLINE_AUTH_TOKEN) ?: "",
            mcpServerEnabled = prefs.getBoolean(Keys.MCP_ENABLED) ?: false,
            mcpServerPort = (prefs.getString(Keys.MCP_PORT)?.toIntOrNull() ?: Settings.DEFAULT_MCP_PORT)
                .coerceIn(Settings.MIN_MCP_PORT, Settings.MAX_MCP_PORT),
            mcpAuthToken = prefs.getString(Keys.MCP_TOKEN) ?: "",
        )
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        store.edit { it.setBoolean(Keys.SOUND, enabled) }
    }

    suspend fun setAnimationSpeed(speed: Float) {
        store.edit {
            it.setFloat(Keys.SPEED, speed.coerceIn(Settings.MIN_SPEED, Settings.MAX_SPEED))
        }
    }

    suspend fun setTextScale(scale: Float) {
        store.edit {
            it.setFloat(Keys.TEXT_SCALE, scale.coerceIn(Settings.MIN_TEXT_SCALE, Settings.MAX_TEXT_SCALE))
        }
    }

    suspend fun setCheckForUpdatesOnLaunch(enabled: Boolean) {
        store.edit { it.setBoolean(Keys.UPDATE_ON_LAUNCH, enabled) }
    }

    suspend fun setKeepScreenOnInScorekeeper(enabled: Boolean) {
        store.edit { it.setBoolean(Keys.KEEP_AWAKE_SCOREKEEPER, enabled) }
    }

    suspend fun setLanguage(language: AppLanguage) {
        store.edit { it.setString(Keys.LANGUAGE, language.tag) }
    }

    suspend fun setHighlightColor(color: HighlightColor) {
        store.edit { it.setString(Keys.HIGHLIGHT, color.tag) }
    }

    /** Stores the name verbatim. The fallback belongs to [Settings.displayName]. */
    suspend fun setPlayerName(name: String) {
        store.edit { it.setString(Keys.NAME, name) }
    }

    suspend fun setOnlineServerUrl(url: String) {
        store.edit { it.setString(Keys.ONLINE_SERVER_URL, url.trim().trimEnd('/')) }
    }

    suspend fun setOnlineAuthToken(token: String) {
        store.edit {
            if (token.isEmpty()) it.remove(Keys.ONLINE_AUTH_TOKEN)
            else it.setString(Keys.ONLINE_AUTH_TOKEN, token)
        }
    }

    suspend fun setMcpServerEnabled(enabled: Boolean) {
        store.edit { it.setBoolean(Keys.MCP_ENABLED, enabled) }
    }

    suspend fun setMcpServerPort(port: Int) {
        store.edit { it.setString(Keys.MCP_PORT, port.coerceIn(Settings.MIN_MCP_PORT, Settings.MAX_MCP_PORT).toString()) }
    }

    suspend fun setMcpAuthToken(token: String) {
        store.edit {
            if (token.isEmpty()) it.remove(Keys.MCP_TOKEN)
            else it.setString(Keys.MCP_TOKEN, token)
        }
    }
}
