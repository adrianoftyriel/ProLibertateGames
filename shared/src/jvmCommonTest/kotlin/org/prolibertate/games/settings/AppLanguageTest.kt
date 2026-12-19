package org.prolibertate.games.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AppLanguageTest {

    @Test
    fun nativeNamesAreShownInTheirOwnLanguage() {
        assertEquals("English", AppLanguage.ENGLISH.nativeName)
        assertEquals("Português", AppLanguage.PORTUGUESE.nativeName)
        assertEquals("Español", AppLanguage.SPANISH.nativeName)
        assertEquals("Français", AppLanguage.FRENCH.nativeName)
        // SYSTEM has no native name: the picker labels it in the current language.
        assertNull(AppLanguage.SYSTEM.nativeName)
    }

    @Test
    fun storedTagsRoundTripAndAreStable() {
        // These are written to DataStore; changing one orphans users' choice.
        assertEquals(listOf("system", "en", "pt", "es", "fr"), AppLanguage.entries.map { it.tag })
        for (language in AppLanguage.entries) assertEquals(language, AppLanguage.fromTag(language.tag))
    }

    @Test
    fun unknownOrMissingTagMeansSystem() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag("de"))
    }

    @Test
    fun explicitChoiceIgnoresThePhone() {
        assertEquals("fr", AppLanguage.FRENCH.languageTag("de-DE"))
        assertEquals("en", AppLanguage.ENGLISH.languageTag("pt-BR"))
    }

    @Test
    fun systemFollowsThePhoneForShippedLanguages() {
        assertEquals(AppLanguage.PORTUGUESE, AppLanguage.SYSTEM.effective("pt-BR"))
        assertEquals(AppLanguage.SPANISH, AppLanguage.SYSTEM.effective("es-MX"))
        assertEquals(AppLanguage.FRENCH, AppLanguage.SYSTEM.effective("fr-CA"))
        // iOS reports underscores and Java the occasional upper-case subtag.
        assertEquals(AppLanguage.SPANISH, AppLanguage.SYSTEM.effective("ES_es"))
        assertEquals("pt", AppLanguage.SYSTEM.languageTag("pt-PT"))
    }

    @Test
    fun systemFallsBackToEnglishForOtherLanguages() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.SYSTEM.effective("ja-JP"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.SYSTEM.effective(""))
        assertEquals("en", AppLanguage.SYSTEM.languageTag("de-DE"))
    }

    @Test
    fun settingsDefaultToSystemLanguage() {
        assertEquals(AppLanguage.SYSTEM, Settings().language)
        assertNotNull(Settings(language = AppLanguage.FRENCH).copy(soundEnabled = false).language)
        assertEquals(AppLanguage.FRENCH, Settings(language = AppLanguage.FRENCH).copy(soundEnabled = false).language)
    }

    @Test
    fun settingsDisplayNameFallsBackToDefault() {
        // No UI has installed a language in a plain JVM test.
        assertEquals(Settings.DEFAULT_PLAYER_NAME, Settings(playerName = "  ").displayName)
        assertEquals("Ada", Settings(playerName = " Ada ").displayName)
    }
}
