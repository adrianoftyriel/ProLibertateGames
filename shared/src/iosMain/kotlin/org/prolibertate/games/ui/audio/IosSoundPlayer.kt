package org.prolibertate.games.ui.audio

import org.prolibertate.games.platform.PlatformLock
import org.prolibertate.games.platform.currentTimeMillis
import org.prolibertate.games.platform.withLock
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryAmbient
import platform.Foundation.NSBundle
import platform.Foundation.NSURL
import kotlin.concurrent.Volatile

/**
 * iOS foley player on `AVAudioPlayer`. Finds the WAV samples the app bundle
 * carries under `raw/` up front and degrades silently when one is missing.
 *
 * The session is Ambient, so the ring/silent switch mutes the game and
 * whatever music the player already has going keeps playing under it.
 */
class IosSoundPlayer : SoundPlayer {

    private val samples: Map<SoundCue, NSURL> = SoundCue.entries.mapNotNull { cue ->
        loadCue(cue)?.let { cue to it }
    }.toMap()

    private val lock = PlatformLock()
    private val lastPlayedMs = HashMap<SoundCue, Long>()

    /** Players still sounding; AVAudioPlayer stops when nothing holds on to it. */
    private val playing = ArrayList<AVAudioPlayer>()

    @Volatile
    override var enabled: Boolean = true

    @Volatile
    private var released: Boolean = false

    init {
        runCatching {
            val session = AVAudioSession.sharedInstance()
            // Activates itself on the first sound; nothing else to set up.
            session.setCategory(AVAudioSessionCategoryAmbient, error = null)
        }
    }

    private fun loadCue(cue: SoundCue): NSURL? {
        val name = cue.fileName.substringBeforeLast('.')
        val extension = cue.fileName.substringAfterLast('.')
        return NSBundle.mainBundle.URLForResource(name, extension, "raw")
            ?: NSBundle.mainBundle.URLForResource(name, extension)
    }

    override fun play(cue: SoundCue) {
        if (!enabled || released) return
        val url = samples[cue] ?: return
        val player = lock.withLock {
            val now = currentTimeMillis()
            val prev = lastPlayedMs[cue] ?: 0L
            if (now - prev < MIN_CUE_GAP_MS) return
            lastPlayedMs[cue] = now
            playing.removeAll { !it.playing }
            AVAudioPlayer(contentsOfURL = url, error = null).also { playing += it }
        }
        player.volume = cue.volume.coerceIn(0.01f, 1.0f)
        player.prepareToPlay()
        player.play()
    }

    override fun release() {
        released = true
        lock.withLock {
            playing.forEach { it.stop() }
            playing.clear()
        }
    }

    private companion object {
        const val MIN_CUE_GAP_MS = 60L
    }
}
