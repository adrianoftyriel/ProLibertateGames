package org.prolibertate.games.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.i18n.Str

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

        /** The fallback name, in the app's language once the UI has installed one. */
        private fun defaultPlayerName(): String =
            AppText.source?.string(Str.default_player_name, emptyArray()) ?: DEFAULT_PLAYER_NAME
    }
}

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    private object Keys {
        val SOUND = booleanPreferencesKey("sound_enabled")
        val SPEED = floatPreferencesKey("animation_speed")
        val UPDATE_ON_LAUNCH = booleanPreferencesKey("check_updates_on_launch")
        val TEXT_SCALE = floatPreferencesKey("text_scale")
        val NAME = stringPreferencesKey("player_name")
        val KEEP_AWAKE_SCOREKEEPER = booleanPreferencesKey("keep_screen_on_scorekeeper")
        val LANGUAGE = stringPreferencesKey("app_language")
        val HIGHLIGHT = stringPreferencesKey("highlight_color")
        // There is deliberately no update-channel key. The channel is a
        // property of the installed APK, not a preference — an install that
        // could be pointed at the other channel's builds is exactly the mix-up
        // that separate applicationIds exist to prevent. Anything an older
        // version left under "update_channel" is simply never read again.
    }

    val settings: Flow<Settings> = dataStore.data.map { prefs ->
        Settings(
            soundEnabled = prefs[Keys.SOUND] ?: true,
            animationSpeed = prefs[Keys.SPEED] ?: 1.0f,
            checkForUpdatesOnLaunch = prefs[Keys.UPDATE_ON_LAUNCH] ?: true,
            textScale = (prefs[Keys.TEXT_SCALE] ?: 1.0f)
                .coerceIn(Settings.MIN_TEXT_SCALE, Settings.MAX_TEXT_SCALE),
            playerName = prefs[Keys.NAME] ?: "",
            keepScreenOnInScorekeeper = prefs[Keys.KEEP_AWAKE_SCOREKEEPER] ?: true,
            language = AppLanguage.fromTag(prefs[Keys.LANGUAGE]),
            highlightColor = HighlightColor.fromTag(prefs[Keys.HIGHLIGHT]),
        )
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.SOUND] = enabled }
    }

    suspend fun setAnimationSpeed(speed: Float) {
        dataStore.edit {
            it[Keys.SPEED] = speed.coerceIn(Settings.MIN_SPEED, Settings.MAX_SPEED)
        }
    }

    suspend fun setTextScale(scale: Float) {
        dataStore.edit {
            it[Keys.TEXT_SCALE] = scale.coerceIn(Settings.MIN_TEXT_SCALE, Settings.MAX_TEXT_SCALE)
        }
    }

    suspend fun setCheckForUpdatesOnLaunch(enabled: Boolean) {
        dataStore.edit { it[Keys.UPDATE_ON_LAUNCH] = enabled }
    }

    suspend fun setKeepScreenOnInScorekeeper(enabled: Boolean) {
        dataStore.edit { it[Keys.KEEP_AWAKE_SCOREKEEPER] = enabled }
    }

    suspend fun setLanguage(language: AppLanguage) {
        dataStore.edit { it[Keys.LANGUAGE] = language.tag }
    }

    suspend fun setHighlightColor(color: HighlightColor) {
        dataStore.edit { it[Keys.HIGHLIGHT] = color.tag }
    }

    /** Stores the name verbatim. The fallback belongs to [Settings.displayName]. */
    suspend fun setPlayerName(name: String) {
        dataStore.edit { it[Keys.NAME] = name }
    }
}
