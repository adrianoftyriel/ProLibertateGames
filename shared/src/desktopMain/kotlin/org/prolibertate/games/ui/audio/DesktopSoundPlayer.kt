package org.prolibertate.games.ui.audio

import java.io.BufferedInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.FloatControl
import javax.sound.sampled.LineEvent
import kotlin.math.log10

/**
 * Desktop foley player backed by `javax.sound.sampled`. Preloads WAV samples
 * from classpath `/raw/<fileName>` into memory and degrades silently when no
 * audio mixer is available (e.g. headless containers).
 */
class DesktopSoundPlayer : SoundPlayer {

    private class LoadedSample(val format: AudioFormat, val bytes: ByteArray)

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "plg-sound").apply { isDaemon = true }
    }
    private val lastPlayedMs = ConcurrentHashMap<SoundCue, Long>()
    private val samples: Map<SoundCue, LoadedSample>

    @Volatile
    override var enabled: Boolean = true

    @Volatile
    private var released: Boolean = false

    init {
        samples = SoundCue.entries.mapNotNull { cue ->
            loadCue(cue)?.let { cue to it }
        }.toMap()
    }

    private fun loadCue(cue: SoundCue): LoadedSample? = runCatching {
        val stream = DesktopSoundPlayer::class.java.getResourceAsStream("/raw/${cue.fileName}")
            ?: return@runCatching null
        BufferedInputStream(stream).use { buffered ->
            AudioSystem.getAudioInputStream(buffered).use { audio ->
                val format = audio.format
                val pcmBytes = audio.readBytes()
                LoadedSample(format, pcmBytes)
            }
        }
    }.getOrNull()

    override fun play(cue: SoundCue) {
        if (!enabled || released) return
        val sample = samples[cue] ?: return
        val now = System.currentTimeMillis()
        val prev = lastPlayedMs[cue] ?: 0L
        if (now - prev < MIN_CUE_GAP_MS) return
        lastPlayedMs[cue] = now

        runCatching {
            executor.execute {
                if (released || !enabled) return@execute
                runCatching {
                    val clip = AudioSystem.getClip()
                    clip.addLineListener { event ->
                        if (event.type == LineEvent.Type.STOP) {
                            runCatching { clip.close() }
                        }
                    }
                    clip.open(sample.format, sample.bytes, 0, sample.bytes.size)
                    if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                        val gain = clip.getControl(FloatControl.Type.MASTER_GAIN) as FloatControl
                        val db = (20f * log10(cue.volume.coerceIn(0.01f, 1.0f)))
                            .coerceIn(gain.minimum, gain.maximum)
                        gain.value = db
                    }
                    clip.start()
                }
            }
        }
    }

    override fun release() {
        released = true
        runCatching { executor.shutdownNow() }
    }

    private companion object {
        const val MIN_CUE_GAP_MS = 60L
    }
}
