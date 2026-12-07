package org.prolibertate.games.ui.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.annotation.RawRes
import org.prolibertate.games.shared.R
import java.util.concurrent.ConcurrentHashMap

@RawRes
private fun SoundCue.rawResId(): Int = when (this) {
    SoundCue.CARD_SNAP -> R.raw.sfx_card_snap
    SoundCue.PIECE_PLACE -> R.raw.sfx_piece_place
    SoundCue.CHIP_CLINK -> R.raw.sfx_chip_clink
    SoundCue.DICE_ROLL -> R.raw.sfx_dice_roll
    SoundCue.UI_TAP -> R.raw.sfx_ui_tap
    SoundCue.WIN_CHIME -> R.raw.sfx_win_chime
    SoundCue.ERROR_THUD -> R.raw.sfx_error_thud
}

/**
 * Low-latency sound pool preloading all bundled foley cues once per activity.
 * Calls while muted ([enabled] == false) or before a sample finishes loading
 * return immediately; per-cue debouncing prevents rapid multi-state flurries
 * from clipping.
 */
class AndroidSoundPlayer(context: Context) : SoundPlayer {

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val loaded = ConcurrentHashMap<Int, Boolean>()
    private val lastPlayedMs = ConcurrentHashMap<SoundCue, Long>()
    private val sampleIds: Map<SoundCue, Int>

    @Volatile
    override var enabled: Boolean = true

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                loaded[sampleId] = true
            }
        }
        val appContext = context.applicationContext
        sampleIds = SoundCue.entries.associateWith { cue ->
            runCatching { soundPool.load(appContext, cue.rawResId(), 1) }.getOrDefault(0)
        }
    }

    override fun play(cue: SoundCue) {
        if (!enabled) return
        val sampleId = sampleIds[cue] ?: return
        if (sampleId == 0 || loaded[sampleId] != true) return
        val now = System.currentTimeMillis()
        val prev = lastPlayedMs[cue] ?: 0L
        if (now - prev < MIN_CUE_GAP_MS) return
        lastPlayedMs[cue] = now
        runCatching {
            soundPool.play(sampleId, cue.volume, cue.volume, 1, 0, 1f)
        }
    }

    override fun release() {
        runCatching { soundPool.release() }
    }

    private companion object {
        const val MIN_CUE_GAP_MS = 60L
    }
}
