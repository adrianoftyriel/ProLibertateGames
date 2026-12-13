package org.prolibertate.games.ui.audio

import org.junit.Assert.assertNotNull
import org.junit.Test

class DesktopSoundEffectsTest {

    @Test
    fun `every sound cue wav is bundled on desktop classpath`() {
        SoundCue.entries.forEach { cue ->
            javaClass.getResourceAsStream("/raw/${cue.fileName}").use { stream ->
                assertNotNull("Missing /raw/${cue.fileName} on desktop classpath", stream)
            }
        }
    }
}
