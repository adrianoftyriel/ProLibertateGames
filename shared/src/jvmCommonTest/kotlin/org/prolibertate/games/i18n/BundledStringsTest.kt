package org.prolibertate.games.i18n

import org.junit.Assert.assertEquals
import org.junit.Test
import org.prolibertate.games.settings.AppLanguage

internal object AppLanguageList {
    val shipped = AppLanguage.entries.filter { it != AppLanguage.SYSTEM }
}

/**
 * The tables compiled into the app say exactly what the XML files say, and
 * format exactly as the JVM would have formatted the XML text: the build-time
 * generator and [formatText] together replace the old run-time XML loader.
 */
class BundledStringsTest {

    private val placeholder = Regex("%(?:(\\d+)\\$)?([sd])")

    /** Arguments for every placeholder in [texts]: a number for %d, a word for %s. */
    private fun argsFor(texts: Collection<String>): Array<Any> {
        val kinds = sortedMapOf<Int, String>()
        for (text in texts) {
            var ordinary = 0
            for (m in placeholder.findAll(text)) {
                val index = m.groupValues[1].toIntOrNull() ?: ++ordinary
                kinds[index] = m.groupValues[2]
            }
        }
        val count = kinds.keys.maxOrNull() ?: 0
        return Array(count) { i -> if (kinds[i + 1] == "d") 1000 + i else "arg${i + 1}" }
    }

    @Test
    fun `every language's tables match its XML files`() {
        for (language in AppLanguageList.shipped) {
            val bundled = BundledStrings.forLanguage(language)
            val xml = ResourceStrings.load(language)
            assertEquals(language.tag, language.tag, bundled.language)
            assertEquals("string names in ${language.tag}", xml.stringNames.toList(), bundled.stringNames.toList())
            assertEquals("plural names in ${language.tag}", xml.pluralNames.toList(), bundled.pluralNames.toList())
            for (name in xml.stringNames) {
                assertEquals("$name in ${language.tag}", xml.raw(name), bundled.raw(name))
            }
            for (name in xml.pluralNames) {
                assertEquals("$name in ${language.tag}", xml.rawPlural(name), bundled.rawPlural(name))
            }
        }
    }

    @Test
    fun `every string formats as the JVM formats it`() {
        for (language in AppLanguageList.shipped) {
            val bundled = BundledStrings.forLanguage(language)
            val xml = ResourceStrings.load(language)
            for (name in xml.stringNames) {
                val args = argsFor(listOf(xml.raw(name)!!))
                if (args.isEmpty()) continue
                assertEquals(
                    "$name in ${language.tag}",
                    xml.string(StringKey(name), args),
                    bundled.string(StringKey(name), args),
                )
            }
            for (name in xml.pluralNames) {
                val args = argsFor(xml.rawPlural(name)!!.values)
                for (quantity in listOf(0, 1, 2, 5)) {
                    assertEquals(
                        "$name[$quantity] in ${language.tag}",
                        xml.plural(PluralKey(name), quantity, args),
                        bundled.plural(PluralKey(name), quantity, args),
                    )
                }
            }
        }
    }

    @Test
    fun `the generated keys name every English string`() {
        val english = ResourceStrings.load(AppLanguage.ENGLISH)
        assertEquals(english.raw(Str.settings_check_now.name), BundledStrings.forLanguage(AppLanguage.ENGLISH).string(Str.settings_check_now, emptyArray()))
        assertEquals(english.stringNames.size, Str::class.java.declaredFields.count { it.type == StringKey::class.java })
        assertEquals(english.pluralNames.size, Plr::class.java.declaredFields.count { it.type == PluralKey::class.java })
    }

    @Test
    fun `French and Portuguese count zero as one`() {
        assertEquals("one", pluralCategory("fr", 0))
        assertEquals("one", pluralCategory("pt", 1))
        assertEquals("other", pluralCategory("en", 0))
        assertEquals("other", pluralCategory("es", 0))
        assertEquals("one", pluralCategory("es", 1))
        assertEquals("other", pluralCategory("fr", 2))
    }

    @Test
    fun `installing a language switches the text`() {
        val previous = AppText.source
        try {
            AppText.install(BundledStrings.forLanguage(AppLanguage.FRENCH))
            assertEquals("fr", AppText.language)
            assertEquals(ResourceStrings.load(AppLanguage.FRENCH).raw(Str.settings_check_now.name), AppText.get(Str.settings_check_now))
        } finally {
            AppText.source = previous
        }
    }
}
