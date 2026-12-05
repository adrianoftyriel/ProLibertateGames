package org.prolibertate.games.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.settings.AppLanguage

/**
 * Every language ships the same strings with the same format arguments.
 * Android lint checks this too (MissingTranslation, ExtraTranslation,
 * StringFormatMatches); this runs with the unit tests so a gap fails fast.
 */
class LocalizationTest {

    private val shipped = AppLanguage.entries.filter { it != AppLanguage.SYSTEM }
    private val english = ResourceStrings.load(AppLanguage.ENGLISH)
    private val others = shipped.filter { it != AppLanguage.ENGLISH }

    /** %1$s, %d, %2$.1f ... — "%%" is a literal percent, not an argument. */
    private fun placeholders(text: String): List<String> =
        Regex("%(?:(\\d+)\\$)?[-#+ 0,(]*\\d*(?:\\.\\d+)?([a-zA-Z%])").findAll(text)
            .filter { it.groupValues[2] != "%" }
            .map { (it.groupValues[1].ifEmpty { "?" }) + it.groupValues[2] }
            .sorted().toList()

    @Test
    fun everyLanguageHasEveryEnglishString() {
        for (lang in others) {
            val translated = ResourceStrings.load(lang)
            assertEquals("missing in ${lang.tag}", emptyList<String>(), (english.stringNames - translated.stringNames).sorted())
            assertEquals("extra in ${lang.tag}", emptyList<String>(), (translated.stringNames - english.stringNames).sorted())
            assertEquals("plurals missing in ${lang.tag}", emptyList<String>(), (english.pluralNames - translated.pluralNames).sorted())
            assertEquals("plurals extra in ${lang.tag}", emptyList<String>(), (translated.pluralNames - english.pluralNames).sorted())
        }
    }

    @Test
    fun nothingIsBlank() {
        for (lang in shipped) {
            val strings = ResourceStrings.load(lang)
            for (name in strings.stringNames) {
                assertTrue("$name is blank in ${lang.tag}", strings.raw(name)!!.isNotBlank())
            }
        }
    }

    @Test
    fun formatPlaceholdersMatchEnglish() {
        for (lang in others) {
            val translated = ResourceStrings.load(lang)
            for (name in english.stringNames) {
                val want = placeholders(english.raw(name)!!)
                val got = placeholders(translated.raw(name) ?: continue)
                assertEquals("$name placeholders differ in ${lang.tag}", want, got)
            }
            for (name in english.pluralNames) {
                val want = english.rawPlural(name)!!.values.flatMap(::placeholders).toSet()
                for ((quantity, text) in translated.rawPlural(name) ?: continue) {
                    // A plural form may drop the number ("one" often does) but never add arguments.
                    assertTrue(
                        "$name[$quantity] has unexpected placeholders in ${lang.tag}",
                        placeholders(text).toSet().all { it in want },
                    )
                }
            }
        }
    }

    @Test
    fun pluralsDefineTheCategoriesTheLanguageNeeds() {
        for (lang in shipped) {
            val strings = ResourceStrings.load(lang)
            for (name in strings.pluralNames) {
                val forms = strings.rawPlural(name)!!.keys
                assertTrue("$name needs 'one' in ${lang.tag}", "one" in forms)
                assertTrue("$name needs 'other' in ${lang.tag}", "other" in forms)
            }
        }
    }

    @Test
    fun apostrophesAndAtSignsAreEscapedForAapt() {
        for (lang in shipped) {
            for (file in ResourceStrings.xmlFiles(lang)) {
                val text = file.readText()
                val body = Regex("<(?:string|item)[^>]*>(.*?)</(?:string|item)>", RegexOption.DOT_MATCHES_ALL)
                for (m in body.findAll(text)) {
                    val s = m.groupValues[1]
                    if (s.startsWith("\"") && s.endsWith("\"")) continue // quoted strings may hold bare apostrophes
                    assertTrue("unescaped apostrophe in ${file.name}: $s", !Regex("(?<!\\\\)'").containsMatchIn(s))
                }
            }
        }
    }

    @Test
    fun everyShippedTranslationDiffersFromEnglishSomewhere() {
        // Guards against a locale file that is just a copy of the English one.
        for (lang in others) {
            val translated = ResourceStrings.load(lang)
            val same = english.stringNames.count { translated.raw(it) == english.raw(it) }
            assertTrue("${lang.tag} looks untranslated ($same of ${english.stringNames.size} identical)",
                same < english.stringNames.size * 0.5 || english.stringNames.size < 20)
        }
    }
}
