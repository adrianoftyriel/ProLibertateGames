package org.prolibertate.games.ui.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.annotation.RawRes
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.concurrent.ConcurrentHashMap
import org.prolibertate.games.R
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.backgammon.BackgammonState
import org.prolibertate.games.game.catan.CatanState

enum class SoundCue(@RawRes val rawRes: Int, val volume: Float = 0.85f) {
    CARD_SNAP(R.raw.sfx_card_snap, 0.80f),
    PIECE_PLACE(R.raw.sfx_piece_place, 0.85f),
    CHIP_CLINK(R.raw.sfx_chip_clink, 0.78f),
    DICE_ROLL(R.raw.sfx_dice_roll, 0.85f),
    UI_TAP(R.raw.sfx_ui_tap, 0.55f),
    WIN_CHIME(R.raw.sfx_win_chime, 0.90f),
    ERROR_THUD(R.raw.sfx_error_thud, 0.75f),
}

interface SoundPlayer {
    var enabled: Boolean
    fun play(cue: SoundCue)
    fun release() = Unit
}

object NoOpSoundPlayer : SoundPlayer {
    override var enabled: Boolean = false
    override fun play(cue: SoundCue) = Unit
}

val LocalSoundPlayer = staticCompositionLocalOf<SoundPlayer> { NoOpSoundPlayer }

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
            runCatching { soundPool.load(appContext, cue.rawRes, 1) }.getOrDefault(0)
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

/** Maps a [GameCatalog] id to its signature tactile sound cue. */
fun moveSoundCueForGame(gameId: String): SoundCue = when (gameId) {
    GameCatalog.YAHTZEE,
    GameCatalog.PIRATES,
    -> SoundCue.DICE_ROLL

    GameCatalog.SEQUENCE,
    GameCatalog.PEG_SOLITAIRE,
    GameCatalog.MASTERMIND,
    -> SoundCue.CHIP_CLINK

    GameCatalog.CHESS,
    GameCatalog.CHECKERS,
    GameCatalog.BACKGAMMON,
    GameCatalog.MORRIS,
    GameCatalog.TAYU,
    GameCatalog.MEOWDOKU,
    GameCatalog.CATAN,
    -> SoundCue.PIECE_PLACE

    GameCatalog.EUCHRE,
    GameCatalog.KAISER,
    GameCatalog.PRESIDENT,
    GameCatalog.GOLF,
    GameCatalog.WIZARD,
    GameCatalog.CRAZY_EIGHTS,
    GameCatalog.CRIBBAGE,
    GameCatalog.HEARTS,
    GameCatalog.KLONDIKE,
    GameCatalog.FREECELL,
    GameCatalog.SPIDER,
    GameCatalog.PYRAMID,
    -> SoundCue.CARD_SNAP

    else -> SoundCue.UI_TAP
}

/** Picks the cue for a live match transition, elevating dice rolls where tracked in state. */
fun transitionSoundCue(gameId: String, previous: Any, current: Any): SoundCue = when {
    previous is CatanState &&
        current is CatanState &&
        current.lastDice != previous.lastDice &&
        current.lastDice.isNotEmpty() -> SoundCue.DICE_ROLL

    previous is BackgammonState &&
        current is BackgammonState &&
        current.rollsMade != previous.rollsMade -> SoundCue.DICE_ROLL

    else -> moveSoundCueForGame(gameId)
}
