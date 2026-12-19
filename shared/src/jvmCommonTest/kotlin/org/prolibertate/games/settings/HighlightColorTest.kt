package org.prolibertate.games.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.i18n.ResourceStrings
import java.io.File
import java.nio.file.Files

class HighlightColorTest {

    @Test
    fun `default is gold so the app looks as it always has`() {
        assertEquals(HighlightColor.GOLD, HighlightColor.DEFAULT)
        assertEquals(HighlightColor.DEFAULT, Settings().highlightColor)
        assertEquals(0xFFFFC107, HighlightColor.DEFAULT.argb)
    }

    @Test
    fun `stored tags are stable and round trip`() {
        // Written to DataStore: renaming one orphans users' choice.
        assertEquals(
            listOf("gold", "sky", "emerald", "magenta", "orange", "violet"),
            HighlightColor.entries.map { it.tag },
        )
        for (color in HighlightColor.entries) assertEquals(color, HighlightColor.fromTag(color.tag))
    }

    @Test
    fun `unknown or missing tag falls back to the default`() {
        assertEquals(HighlightColor.DEFAULT, HighlightColor.fromTag(null))
        assertEquals(HighlightColor.DEFAULT, HighlightColor.fromTag(""))
        assertEquals(HighlightColor.DEFAULT, HighlightColor.fromTag("chartreuse"))
    }

    @Test
    fun `presets are opaque, distinct and never the removal red`() {
        val all = HighlightColor.entries
        assertEquals(all.size, all.map { it.argb }.toSet().size)
        for (color in all) {
            assertEquals("${color.name} must be opaque", 0xFFL, color.argb ushr 24)
            assertNotEquals("${color.name} would read as a removal", HighlightColor.REMOVE_ARGB, color.argb)
        }
    }

    @Test
    fun `presets are bright enough to read on felt and on white`() {
        for (color in HighlightColor.entries) {
            val r = (color.argb shr 16 and 0xFF) / 255.0
            val g = (color.argb shr 8 and 0xFF) / 255.0
            val b = (color.argb and 0xFF) / 255.0
            val luma = 0.2126 * r + 0.7152 * g + 0.0722 * b
            assertTrue("${color.name} too dark ($luma)", luma > 0.35)
            assertTrue("${color.name} too washed out ($luma)", luma < 0.85)
        }
    }

    @Test
    fun `every preset has a name in every language`() {
        for (language in AppLanguage.entries.filter { it != AppLanguage.SYSTEM }) {
            val strings = ResourceStrings.load(language)
            for (color in HighlightColor.entries) {
                assertTrue(
                    "${color.label.name} missing in ${language.tag}",
                    strings.raw(color.label.name)?.isNotBlank() == true,
                )
            }
        }
    }

    @Test
    fun `the choice is persisted and read back`() = runBlocking {
        val dir = Files.createTempDirectory("plg-settings").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope) { File(dir, "settings.preferences_pb") }
            val repository = SettingsRepository(store)

            assertEquals(HighlightColor.DEFAULT, repository.settings.first().highlightColor)
            repository.setHighlightColor(HighlightColor.VIOLET)
            assertEquals(HighlightColor.VIOLET, repository.settings.first().highlightColor)
            repository.setHighlightColor(HighlightColor.SKY)
            assertEquals(HighlightColor.SKY, repository.settings.first().highlightColor)
        } finally {
            scope.cancel()
            dir.deleteRecursively()
        }
    }
}
