package org.prolibertate.games.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.Locale

/** [formatText] against the JVM's own `String.format`, which it stands in for. */
class TextFormatTest {

    private val languages = listOf("en", "es", "fr", "pt")

    private fun assertMatchesJvm(template: String, vararg args: Any?) {
        for (language in languages) {
            assertEquals(
                "\"$template\" in $language",
                String.format(Locale.forLanguageTag(language), template, *args),
                formatText(template, args, language),
            )
        }
    }

    @Test
    fun `positional and sequential arguments`() {
        assertMatchesJvm("%1\$s scored %2\$d", "Ada", 12)
        assertMatchesJvm("%2\$d points to %1\$s", "Ada", 12)
        assertMatchesJvm("%s and %s", "one", "two")
        assertMatchesJvm("%1\$s, %1\$s, %2\$s", "again", "done")
        assertMatchesJvm("%3\$d/%4\$d %1\$s %2\$s %5\$d %6\$d", "a", "b", 3, 4, 5, 6)
        // Indexed specifiers leave the ordinary count where it was.
        assertMatchesJvm("%2\$s %s %s", "x", "y")
    }

    @Test
    fun `integers of every width`() {
        assertMatchesJvm("%d %d %d %d", 7, -7L, 3.toShort(), (-2).toByte())
        assertMatchesJvm("%d", Int.MIN_VALUE)
        assertMatchesJvm("%d", Long.MAX_VALUE)
        assertMatchesJvm("%5d|%-5d|%05d|%+d|% d", 42, 42, -42, 42, 42)
        assertMatchesJvm("%,d", 1234567)
        assertMatchesJvm("%,d", -999)
    }

    @Test
    fun `decimals use the language's separator and round half up`() {
        assertMatchesJvm("%.1f", 1.5f)
        assertMatchesJvm("%.1f", 1.25)
        assertMatchesJvm("%.1f", 0.15)
        assertMatchesJvm("%.1f", 0.05)
        assertMatchesJvm("%.2f", 9.995)
        assertMatchesJvm("%.0f", 2.5)
        assertMatchesJvm("%.1f", 99.96)
        assertMatchesJvm("%f", 3.14159265)
        assertMatchesJvm("%.3f", 1.0E-7)
        assertMatchesJvm("%.1f", 1.0E10)
        assertMatchesJvm("%.1f", -0.04)
        assertMatchesJvm("%8.2f|%-8.2f|%08.2f", 3.14159, 3.14159, -3.14159)
        for (speed in listOf(0.5f, 0.75f, 1.0f, 1.1f, 1.25f, 1.3f, 1.75f, 2.0f)) assertMatchesJvm("%.1f", speed)
    }

    @Test
    fun `strings, characters, booleans, hex and literals`() {
        assertMatchesJvm("%s|%10s|%-10s|%.3s", "text", "pad", "left", "truncate")
        assertMatchesJvm("%s", null as Any?)
        assertMatchesJvm("%S", "loud")
        assertMatchesJvm("%c%c", 'o', 'k'.code)
        assertMatchesJvm("%b %b %b", true, null, "x")
        assertMatchesJvm("%x %X %x", 255, 255, -1)
        assertMatchesJvm("100%% sure, %d%%", 50)
        assertEquals("a\nb", formatText("a%nb", emptyArray()))
    }

    @Test
    fun `mistakes fail loudly rather than print nonsense`() {
        assertThrows(IllegalArgumentException::class.java) { formatText("%d", arrayOf("not a number")) }
        assertThrows(IllegalArgumentException::class.java) { formatText("%2\$s", arrayOf("only one")) }
        assertThrows(IllegalArgumentException::class.java) { formatText("%s %s", arrayOf("only one")) }
        assertThrows(IllegalArgumentException::class.java) { formatText("%q", arrayOf("x")) }
        assertThrows(IllegalArgumentException::class.java) { formatText("50%", arrayOf("x")) }
    }

    @Test
    fun `every specifier in the shipped strings is one the formatter handles`() {
        val spec = Regex("%(?:(\\d+)\\$)?[-#+ 0,(]*\\d*(?:\\.\\d+)?([a-zA-Z%])")
        for (language in AppLanguageList.shipped) {
            val strings = ResourceStrings.load(language)
            val texts = strings.stringNames.map { strings.raw(it)!! } +
                strings.pluralNames.flatMap { strings.rawPlural(it)!!.values }
            for (text in texts) {
                for (m in spec.findAll(text)) {
                    assertEquals("unhandled specifier ${m.value} in ${language.tag}: $text", true, m.groupValues[2] in setOf("s", "d", "%"))
                }
            }
        }
    }
}
