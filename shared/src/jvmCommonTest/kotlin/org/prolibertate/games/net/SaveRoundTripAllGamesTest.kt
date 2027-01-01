package org.prolibertate.games.net

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.GameAi
import org.prolibertate.games.game.engine.GameRules
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.ui.seatCountFor
import org.prolibertate.games.game.backgammon.BackgammonAi
import org.prolibertate.games.game.backgammon.BackgammonOptions
import org.prolibertate.games.game.backgammon.BackgammonRules
import org.prolibertate.games.game.catan.CatanAi
import org.prolibertate.games.game.catan.CatanOptions
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.checkers.CheckersAi
import org.prolibertate.games.game.checkers.CheckersOptions
import org.prolibertate.games.game.checkers.CheckersRules
import org.prolibertate.games.game.chess.ChessAi
import org.prolibertate.games.game.chess.ChessOptions
import org.prolibertate.games.game.chess.ChessRules
import org.prolibertate.games.game.coronation.CoronationAi
import org.prolibertate.games.game.coronation.CoronationOptions
import org.prolibertate.games.game.coronation.CoronationRules
import org.prolibertate.games.game.crazyeights.CrazyEightsAi
import org.prolibertate.games.game.crazyeights.CrazyEightsOptions
import org.prolibertate.games.game.crazyeights.CrazyEightsRules
import org.prolibertate.games.game.cribbage.CribbageAi
import org.prolibertate.games.game.cribbage.CribbageOptions
import org.prolibertate.games.game.cribbage.CribbageRules
import org.prolibertate.games.game.euchre.EuchreAi
import org.prolibertate.games.game.euchre.EuchreOptions
import org.prolibertate.games.game.euchre.EuchreRules
import org.prolibertate.games.game.freecell.FreeCellOptions
import org.prolibertate.games.game.freecell.FreeCellRules
import org.prolibertate.games.game.golf.GolfAi
import org.prolibertate.games.game.golf.GolfOptions
import org.prolibertate.games.game.golf.GolfRules
import org.prolibertate.games.game.hearts.HeartsAi
import org.prolibertate.games.game.hearts.HeartsOptions
import org.prolibertate.games.game.hearts.HeartsRules
import org.prolibertate.games.game.kaiser.KaiserAi
import org.prolibertate.games.game.kaiser.KaiserOptions
import org.prolibertate.games.game.kaiser.KaiserRules
import org.prolibertate.games.game.klondike.KlondikeAi
import org.prolibertate.games.game.klondike.KlondikeOptions
import org.prolibertate.games.game.klondike.KlondikeRules
import org.prolibertate.games.game.mastermind.MastermindAi
import org.prolibertate.games.game.mastermind.MastermindOptions
import org.prolibertate.games.game.mastermind.MastermindRules
import org.prolibertate.games.game.morris.MorrisAi
import org.prolibertate.games.game.morris.MorrisOptions
import org.prolibertate.games.game.morris.MorrisRules
import org.prolibertate.games.game.pegsolitaire.PegSolitaireAi
import org.prolibertate.games.game.pegsolitaire.PegSolitaireOptions
import org.prolibertate.games.game.pegsolitaire.PegSolitaireRules
import org.prolibertate.games.game.pirates.PiratesAi
import org.prolibertate.games.game.pirates.PiratesOptions
import org.prolibertate.games.game.pirates.PiratesRules
import org.prolibertate.games.game.president.PresidentAi
import org.prolibertate.games.game.president.PresidentOptions
import org.prolibertate.games.game.president.PresidentRules
import org.prolibertate.games.game.pyramid.PyramidOptions
import org.prolibertate.games.game.pyramid.PyramidRules
import org.prolibertate.games.game.sequence.SequenceAi
import org.prolibertate.games.game.sequence.SequenceOptions
import org.prolibertate.games.game.sequence.SequenceRules
import org.prolibertate.games.game.solitaire.FirstLegalAi
import org.prolibertate.games.game.spider.SpiderOptions
import org.prolibertate.games.game.spider.SpiderRules
import org.prolibertate.games.game.starfarers.StarfarersAi
import org.prolibertate.games.game.starfarers.StarfarersOptions
import org.prolibertate.games.game.starfarers.StarfarersRules
import org.prolibertate.games.game.tayu.TayuAi
import org.prolibertate.games.game.tayu.TayuOptions
import org.prolibertate.games.game.tayu.TayuRules
import org.prolibertate.games.game.wizard.WizardAi
import org.prolibertate.games.game.wizard.WizardOptions
import org.prolibertate.games.game.wizard.WizardRules
import org.prolibertate.games.game.yahtzee.YahtzeeAi
import org.prolibertate.games.game.yahtzee.YahtzeeOptions
import org.prolibertate.games.game.yahtzee.YahtzeeRules

/**
 * Every game can be saved and picked up again.
 *
 * For each game in the catalogue a table is dealt and played by the computer, and
 * at every single move the whole true state is encoded and decoded again — which
 * is exactly what saving it to disk and resuming does — and play carries on from
 * the decoded copy. A game whose state does not survive that, or that cannot make
 * a legal move from a state it has been through it, fails here.
 */
class SaveRoundTripAllGamesTest {

    private val json = Json { encodeDefaults = true }

    private fun <S : Any, M : Any> exercise(
        gameId: String,
        rules: GameRules<S, M>,
        ai: GameAi<S, M>,
        optionsJson: String,
        steps: Int = 120,
    ) {
        val seats = seatCountFor(gameId, optionsJson)
        val config = TableConfig(
            gameId = gameId,
            seats = (0 until seats).map {
                PlayerSlot(it, "P$it", if (it == 0) PlayerKind.HUMAN_LOCAL else PlayerKind.AI, it)
            },
            optionsJson = optionsJson,
            seed = 20240607L,
        )
        var state = rules.initialState(config)
        var moves = 0
        repeat(steps) {
            if (rules.isFinished(state)) return
            // The save and the resume: what goes to disk, and what comes back.
            val saved = rules.encodeState(state)
            val back = rules.decodeState(saved)
            assertEquals("$gameId: a saved state encodes differently after a resume", saved, rules.encodeState(back))
            assertEquals(
                "$gameId: a resumed state is not on the same seat's turn",
                rules.currentSeat(state),
                rules.currentSeat(back),
            )
            assertEquals(
                "$gameId: a resumed state has different legal moves",
                rules.currentSeat(state)?.let { rules.legalMoves(state, it) },
                rules.currentSeat(back)?.let { rules.legalMoves(back, it) },
            )
            state = back

            val seat = rules.currentSeat(state) ?: return // waiting on a scoreboard, which is not a move
            val legal = rules.legalMoves(state, seat)
            if (legal.isEmpty()) return
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("$gameId: move $move is not legal after a resume", rules.isLegalMove(state, seat, move))
            state = rules.applyMove(state, seat, move)
            moves++
        }
        assertTrue("$gameId: made no moves", moves > 0)
    }

    private inline fun <reified O> opts(o: O) = json.encodeToString(o)

    @Test fun euchre() = exercise(GameCatalog.EUCHRE, EuchreRules, EuchreAi(), opts(EuchreOptions()))
    @Test fun sequence() = exercise(GameCatalog.SEQUENCE, SequenceRules, SequenceAi(), opts(SequenceOptions()))
    @Test fun president() = exercise(GameCatalog.PRESIDENT, PresidentRules, PresidentAi(), opts(PresidentOptions()))
    @Test fun golf() = exercise(GameCatalog.GOLF, GolfRules, GolfAi(), opts(GolfOptions()))
    @Test fun kaiser() = exercise(GameCatalog.KAISER, KaiserRules, KaiserAi(), opts(KaiserOptions()))
    @Test fun wizard() = exercise(GameCatalog.WIZARD, WizardRules, WizardAi(), opts(WizardOptions()))
    @Test fun crazyEights() = exercise(GameCatalog.CRAZY_EIGHTS, CrazyEightsRules, CrazyEightsAi(), opts(CrazyEightsOptions()))
    @Test fun coronation() = exercise(GameCatalog.CORONATION, CoronationRules, CoronationAi(), opts(CoronationOptions()), steps = 400)
    @Test fun cribbage() = exercise(GameCatalog.CRIBBAGE, CribbageRules, CribbageAi(), opts(CribbageOptions()))
    @Test fun tayu() = exercise(GameCatalog.TAYU, TayuRules, TayuAi(), opts(TayuOptions()))
    @Test fun checkers() = exercise(GameCatalog.CHECKERS, CheckersRules, CheckersAi(), opts(CheckersOptions()))
    @Test fun backgammon() = exercise(GameCatalog.BACKGAMMON, BackgammonRules, BackgammonAi(), opts(BackgammonOptions()))
    @Test fun mastermind() = exercise(GameCatalog.MASTERMIND, MastermindRules, MastermindAi(), opts(MastermindOptions()))
    @Test fun pirates() = exercise(GameCatalog.PIRATES, PiratesRules, PiratesAi(), opts(PiratesOptions()))
    @Test fun hearts() = exercise(GameCatalog.HEARTS, HeartsRules, HeartsAi(), opts(HeartsOptions()))
    @Test fun pegSolitaire() = exercise(GameCatalog.PEG_SOLITAIRE, PegSolitaireRules, PegSolitaireAi, opts(PegSolitaireOptions()))
    @Test fun yahtzee() = exercise(GameCatalog.YAHTZEE, YahtzeeRules, YahtzeeAi(), opts(YahtzeeOptions()))
    @Test fun klondike() = exercise(GameCatalog.KLONDIKE, KlondikeRules, KlondikeAi, opts(KlondikeOptions()))
    @Test fun freecell() = exercise(GameCatalog.FREECELL, FreeCellRules, FirstLegalAi(), opts(FreeCellOptions()))
    @Test fun spider() = exercise(GameCatalog.SPIDER, SpiderRules, FirstLegalAi(), opts(SpiderOptions()))
    @Test fun pyramid() = exercise(GameCatalog.PYRAMID, PyramidRules, FirstLegalAi(), opts(PyramidOptions()))
    @Test fun morris() = exercise(GameCatalog.MORRIS, MorrisRules, MorrisAi(), opts(MorrisOptions()))
    @Test fun chess() = exercise(GameCatalog.CHESS, ChessRules, ChessAi(), opts(ChessOptions()), steps = 24)
    @Test fun catan() = exercise(GameCatalog.CATAN, CatanRules, CatanAi(), opts(CatanOptions()), steps = 400)

    @Test
    fun catanCitiesAndKnights() = exercise(
        GameCatalog.CATAN,
        CatanRules,
        CatanAi(),
        opts(CatanOptions(3, 13, setOf(org.prolibertate.games.game.catan.CatanExpansion.CITIES_AND_KNIGHTS))),
        steps = 600,
    )

    @Test
    fun starfarers() = exercise(
        GameCatalog.STARFARERS,
        StarfarersRules,
        StarfarersAi(),
        opts(StarfarersOptions()),
        steps = 400,
    )
}
