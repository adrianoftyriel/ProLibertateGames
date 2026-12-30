package org.prolibertate.games.ui.audio

import androidx.compose.runtime.staticCompositionLocalOf
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.backgammon.BackgammonState
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.starfarers.SfPhase
import org.prolibertate.games.game.starfarers.StarfarersState

enum class SoundCue(val fileName: String, val volume: Float = 0.85f) {
    CARD_SNAP("sfx_card_snap.wav", 0.80f),
    PIECE_PLACE("sfx_piece_place.wav", 0.85f),
    CHIP_CLINK("sfx_chip_clink.wav", 0.78f),
    DICE_ROLL("sfx_dice_roll.wav", 0.85f),
    UI_TAP("sfx_ui_tap.wav", 0.55f),
    WIN_CHIME("sfx_win_chime.wav", 0.90f),
    ERROR_THUD("sfx_error_thud.wav", 0.75f),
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
    GameCatalog.STARFARERS,
    -> SoundCue.PIECE_PLACE

    GameCatalog.EUCHRE,
    GameCatalog.KAISER,
    GameCatalog.PRESIDENT,
    GameCatalog.GOLF,
    GameCatalog.WIZARD,
    GameCatalog.CRAZY_EIGHTS,
    GameCatalog.CORONATION,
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

    previous is StarfarersState &&
        current is StarfarersState &&
        (
            (previous.phase == SfPhase.AWAIT_ROLL && current.phase != SfPhase.AWAIT_ROLL && current.lastDice != null) ||
                (previous.phase == SfPhase.TRADE_BUILD && (current.phase == SfPhase.FLIGHT || current.phase == SfPhase.ENCOUNTER)) ||
                (current.lastBalls != previous.lastBalls && current.lastBalls.isNotEmpty())
            ) -> SoundCue.DICE_ROLL

    previous is BackgammonState &&
        current is BackgammonState &&
        current.rollsMade != previous.rollsMade -> SoundCue.DICE_ROLL

    else -> moveSoundCueForGame(gameId)
}
