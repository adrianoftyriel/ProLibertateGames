package org.prolibertate.games.game

import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.Json
import org.prolibertate.games.game.backgammon.BackgammonAi
import org.prolibertate.games.game.backgammon.BackgammonMove
import org.prolibertate.games.game.backgammon.BackgammonRules
import org.prolibertate.games.game.backgammon.BackgammonState
import org.prolibertate.games.game.catan.CatanAi
import org.prolibertate.games.game.catan.CatanMove
import org.prolibertate.games.game.catan.CatanOptions
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.checkers.CheckersAi
import org.prolibertate.games.game.checkers.CheckersMove
import org.prolibertate.games.game.checkers.CheckersRules
import org.prolibertate.games.game.checkers.CheckersState
import org.prolibertate.games.game.chess.ChessAi
import org.prolibertate.games.game.chess.ChessMove
import org.prolibertate.games.game.chess.ChessRules
import org.prolibertate.games.game.chess.ChessState
import org.prolibertate.games.game.coronation.CoronationAi
import org.prolibertate.games.game.coronation.CoronationMove
import org.prolibertate.games.game.coronation.CoronationOptions
import org.prolibertate.games.game.coronation.CoronationPhase
import org.prolibertate.games.game.coronation.CoronationRules
import org.prolibertate.games.game.coronation.CoronationState
import org.prolibertate.games.game.crazyeights.CrazyEightsAi
import org.prolibertate.games.game.crazyeights.CrazyEightsMove
import org.prolibertate.games.game.crazyeights.CrazyEightsOptions
import org.prolibertate.games.game.crazyeights.CrazyEightsPhase
import org.prolibertate.games.game.crazyeights.CrazyEightsRules
import org.prolibertate.games.game.crazyeights.CrazyEightsState
import org.prolibertate.games.game.cribbage.CribbageAi
import org.prolibertate.games.game.cribbage.CribbageMove
import org.prolibertate.games.game.cribbage.CribbageOptions
import org.prolibertate.games.game.cribbage.CribbagePhase
import org.prolibertate.games.game.cribbage.CribbageRules
import org.prolibertate.games.game.cribbage.CribbageState
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.GameAi
import org.prolibertate.games.game.engine.GameRules
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.game.euchre.EuchreAi
import org.prolibertate.games.game.euchre.EuchreMove
import org.prolibertate.games.game.euchre.EuchrePhase
import org.prolibertate.games.game.euchre.EuchreRules
import org.prolibertate.games.game.euchre.EuchreState
import org.prolibertate.games.game.freecell.FreeCellMove
import org.prolibertate.games.game.freecell.FreeCellRules
import org.prolibertate.games.game.freecell.FreeCellState
import org.prolibertate.games.game.golf.GolfAi
import org.prolibertate.games.game.golf.GolfMove
import org.prolibertate.games.game.golf.GolfOptions
import org.prolibertate.games.game.golf.GolfPhase
import org.prolibertate.games.game.golf.GolfRules
import org.prolibertate.games.game.golf.GolfState
import org.prolibertate.games.game.hearts.HeartsAi
import org.prolibertate.games.game.hearts.HeartsMove
import org.prolibertate.games.game.hearts.HeartsPhase
import org.prolibertate.games.game.hearts.HeartsRules
import org.prolibertate.games.game.hearts.HeartsState
import org.prolibertate.games.game.kaiser.KaiserAi
import org.prolibertate.games.game.kaiser.KaiserMove
import org.prolibertate.games.game.kaiser.KaiserPhase
import org.prolibertate.games.game.kaiser.KaiserRules
import org.prolibertate.games.game.kaiser.KaiserState
import org.prolibertate.games.game.klondike.KlondikeAi
import org.prolibertate.games.game.klondike.KlondikeMove
import org.prolibertate.games.game.klondike.KlondikeRules
import org.prolibertate.games.game.klondike.KlondikeState
import org.prolibertate.games.game.mastermind.MastermindAi
import org.prolibertate.games.game.mastermind.MastermindMove
import org.prolibertate.games.game.mastermind.MastermindRules
import org.prolibertate.games.game.mastermind.MastermindState
import org.prolibertate.games.game.meowdoku.MeowdokuAi
import org.prolibertate.games.game.meowdoku.MeowdokuMove
import org.prolibertate.games.game.meowdoku.MeowdokuRules
import org.prolibertate.games.game.meowdoku.MeowdokuState
import org.prolibertate.games.game.morris.MorrisAi
import org.prolibertate.games.game.morris.MorrisMove
import org.prolibertate.games.game.morris.MorrisRules
import org.prolibertate.games.game.morris.MorrisState
import org.prolibertate.games.game.pegsolitaire.PegSolitaireAi
import org.prolibertate.games.game.pegsolitaire.PegSolitaireMove
import org.prolibertate.games.game.pegsolitaire.PegSolitaireRules
import org.prolibertate.games.game.pegsolitaire.PegSolitaireState
import org.prolibertate.games.game.pirates.PiratesAi
import org.prolibertate.games.game.pirates.PiratesMove
import org.prolibertate.games.game.pirates.PiratesRules
import org.prolibertate.games.game.pirates.PiratesState
import org.prolibertate.games.game.president.PresidentAi
import org.prolibertate.games.game.president.PresidentMove
import org.prolibertate.games.game.president.PresidentOptions
import org.prolibertate.games.game.president.PresidentPhase
import org.prolibertate.games.game.president.PresidentRules
import org.prolibertate.games.game.president.PresidentState
import org.prolibertate.games.game.pyramid.PyramidMove
import org.prolibertate.games.game.pyramid.PyramidRules
import org.prolibertate.games.game.pyramid.PyramidState
import org.prolibertate.games.game.sequence.SequenceAi
import org.prolibertate.games.game.sequence.SequenceMove
import org.prolibertate.games.game.sequence.SequenceOptions
import org.prolibertate.games.game.sequence.SequenceRules
import org.prolibertate.games.game.sequence.SequenceState
import org.prolibertate.games.game.solitaire.FirstLegalAi
import org.prolibertate.games.game.spider.SpiderMove
import org.prolibertate.games.game.spider.SpiderRules
import org.prolibertate.games.game.spider.SpiderState
import org.prolibertate.games.game.starfarers.SfMove
import org.prolibertate.games.game.starfarers.StarfarersAi
import org.prolibertate.games.game.starfarers.StarfarersOptions
import org.prolibertate.games.game.starfarers.StarfarersRules
import org.prolibertate.games.game.starfarers.StarfarersState
import org.prolibertate.games.game.tayu.TayuAi
import org.prolibertate.games.game.tayu.TayuMove
import org.prolibertate.games.game.tayu.TayuOptions
import org.prolibertate.games.game.tayu.TayuRules
import org.prolibertate.games.game.tayu.TayuState
import org.prolibertate.games.game.wizard.WizardAi
import org.prolibertate.games.game.wizard.WizardMove
import org.prolibertate.games.game.wizard.WizardOptions
import org.prolibertate.games.game.wizard.WizardPhase
import org.prolibertate.games.game.wizard.WizardRules
import org.prolibertate.games.game.wizard.WizardState
import org.prolibertate.games.game.yahtzee.YahtzeeAi
import org.prolibertate.games.game.yahtzee.YahtzeeMove
import org.prolibertate.games.game.yahtzee.YahtzeeOptions
import org.prolibertate.games.game.yahtzee.YahtzeeRules
import org.prolibertate.games.game.yahtzee.YahtzeeState
import org.prolibertate.games.net.MatchController

/**
 * Shared game metadata and rules/AI wiring used by both clients and the
 * authoritative multiplayer server.
 */
class RegisteredGame<S : Any, M : Any>(
    val id: String,
    val rules: GameRules<S, M>,
    val aiFactory: (TableConfig) -> GameAi<S, M>,
    val advanceIdle: (S) -> S? = { null },
    val holdBeforeNextMove: (S) -> Long = { 0L },
    val awaitsConfirmation: (S) -> Boolean = { false },
    val baseAiThinkMillis: Long = 700L,
) {
    /** Creates a server-authoritative [MatchController] for this game (no local seats). */
    fun createServerController(
        config: TableConfig,
        scope: CoroutineScope,
    ): MatchController<S, M> = MatchController(
        rules = rules,
        ai = aiFactory(config),
        config = config,
        scope = scope,
        role = MatchController.Role.HOST,
        localSeats = emptySet(),
        primarySeat = 0,
        advanceIdle = advanceIdle,
        aiThinkingMillis = { baseAiThinkMillis },
        holdBeforeNextMove = holdBeforeNextMove,
        awaitsConfirmation = awaitsConfirmation,
    )
}

object GameRegistry {

    private const val TRICK_HOLD_MS = 1_500L

    private val optionsJson = Json { ignoreUnknownKeys = true }

    private val entries: Map<String, RegisteredGame<*, *>> = listOf(
        RegisteredGame<EuchreState, EuchreMove>(
            id = GameCatalog.EUCHRE,
            rules = EuchreRules,
            aiFactory = { EuchreAi(AiProfiles(it)) },
            advanceIdle = { if (it.phase == EuchrePhase.HAND_OVER) EuchreRules.nextHand(it) else null },
            holdBeforeNextMove = { if (it.completedTrick.isNotEmpty()) TRICK_HOLD_MS else 0L },
        ),
        RegisteredGame<SequenceState, SequenceMove>(
            id = GameCatalog.SEQUENCE,
            rules = SequenceRules,
            aiFactory = { SequenceAi(AiProfiles(it)) },
        ),
        RegisteredGame<PresidentState, PresidentMove>(
            id = GameCatalog.PRESIDENT,
            rules = PresidentRules,
            aiFactory = { PresidentAi(AiProfiles(it)) },
            advanceIdle = { if (it.phase == PresidentPhase.ROUND_OVER) PresidentRules.nextRound(it) else null },
        ),
        RegisteredGame<GolfState, GolfMove>(
            id = GameCatalog.GOLF,
            rules = GolfRules,
            aiFactory = { GolfAi(AiProfiles(it)) },
            advanceIdle = { if (it.phase == GolfPhase.HOLE_OVER) GolfRules.nextHole(it) else null },
            awaitsConfirmation = { it.phase == GolfPhase.HOLE_OVER },
        ),
        RegisteredGame<KaiserState, KaiserMove>(
            id = GameCatalog.KAISER,
            rules = KaiserRules,
            aiFactory = { KaiserAi(AiProfiles(it)) },
            advanceIdle = { if (it.phase == KaiserPhase.HAND_OVER) KaiserRules.nextHand(it) else null },
            holdBeforeNextMove = { if (it.completedTrick.isNotEmpty()) TRICK_HOLD_MS else 0L },
        ),
        RegisteredGame<WizardState, WizardMove>(
            id = GameCatalog.WIZARD,
            rules = WizardRules,
            aiFactory = { WizardAi(AiProfiles(it)) },
            advanceIdle = { if (it.phase == WizardPhase.ROUND_OVER) WizardRules.nextRound(it) else null },
            awaitsConfirmation = { it.phase == WizardPhase.ROUND_OVER },
            holdBeforeNextMove = { if (it.completedTrick.isNotEmpty()) TRICK_HOLD_MS else 0L },
        ),
        RegisteredGame<CrazyEightsState, CrazyEightsMove>(
            id = GameCatalog.CRAZY_EIGHTS,
            rules = CrazyEightsRules,
            aiFactory = { CrazyEightsAi(AiProfiles(it)) },
            advanceIdle = { if (it.phase == CrazyEightsPhase.ROUND_OVER) CrazyEightsRules.nextRound(it) else null },
            awaitsConfirmation = { it.phase == CrazyEightsPhase.ROUND_OVER },
        ),
        RegisteredGame<CoronationState, CoronationMove>(
            id = GameCatalog.CORONATION,
            rules = CoronationRules,
            aiFactory = { CoronationAi(AiProfiles(it)) },
            advanceIdle = { if (it.phase == CoronationPhase.ROUND_OVER) CoronationRules.nextRound(it) else null },
            awaitsConfirmation = { it.phase == CoronationPhase.ROUND_OVER },
            baseAiThinkMillis = 450L,
        ),
        RegisteredGame<CribbageState, CribbageMove>(
            id = GameCatalog.CRIBBAGE,
            rules = CribbageRules,
            aiFactory = { CribbageAi(AiProfiles(it)) },
            advanceIdle = { if (it.phase == CribbagePhase.SHOW) CribbageRules.nextHand(it) else null },
            awaitsConfirmation = { it.phase == CribbagePhase.SHOW },
        ),
        RegisteredGame<TayuState, TayuMove>(
            id = GameCatalog.TAYU,
            rules = TayuRules,
            aiFactory = { TayuAi(AiProfiles(it)) },
        ),
        RegisteredGame<CheckersState, CheckersMove>(
            id = GameCatalog.CHECKERS,
            rules = CheckersRules,
            aiFactory = { CheckersAi(AiProfiles(it)) },
            baseAiThinkMillis = 250L,
        ),
        RegisteredGame<BackgammonState, BackgammonMove>(
            id = GameCatalog.BACKGAMMON,
            rules = BackgammonRules,
            aiFactory = { BackgammonAi(AiProfiles(it)) },
            baseAiThinkMillis = 350L,
        ),
        RegisteredGame<MastermindState, MastermindMove>(
            id = GameCatalog.MASTERMIND,
            rules = MastermindRules,
            aiFactory = { MastermindAi(AiProfiles(it)) },
            baseAiThinkMillis = 900L,
        ),
        RegisteredGame<PiratesState, PiratesMove>(
            id = GameCatalog.PIRATES,
            rules = PiratesRules,
            aiFactory = { PiratesAi(AiProfiles(it)) },
            baseAiThinkMillis = 250L,
        ),
        RegisteredGame<HeartsState, HeartsMove>(
            id = GameCatalog.HEARTS,
            rules = HeartsRules,
            aiFactory = { HeartsAi(AiProfiles(it)) },
            advanceIdle = { if (it.phase == HeartsPhase.ROUND_OVER) HeartsRules.startNextRound(it) else null },
            awaitsConfirmation = { it.phase == HeartsPhase.ROUND_OVER },
            holdBeforeNextMove = { if (it.completedTrick.isNotEmpty()) TRICK_HOLD_MS else 0L },
        ),
        RegisteredGame<PegSolitaireState, PegSolitaireMove>(
            id = GameCatalog.PEG_SOLITAIRE,
            rules = PegSolitaireRules,
            aiFactory = { PegSolitaireAi },
        ),
        RegisteredGame<MeowdokuState, MeowdokuMove>(
            id = GameCatalog.MEOWDOKU,
            rules = MeowdokuRules,
            aiFactory = { MeowdokuAi },
        ),
        RegisteredGame<YahtzeeState, YahtzeeMove>(
            id = GameCatalog.YAHTZEE,
            rules = YahtzeeRules,
            aiFactory = { YahtzeeAi(AiProfiles(it)) },
            baseAiThinkMillis = 500L,
        ),
        RegisteredGame<KlondikeState, KlondikeMove>(
            id = GameCatalog.KLONDIKE,
            rules = KlondikeRules,
            aiFactory = { KlondikeAi },
        ),
        RegisteredGame<FreeCellState, FreeCellMove>(
            id = GameCatalog.FREECELL,
            rules = FreeCellRules,
            aiFactory = { FirstLegalAi() },
        ),
        RegisteredGame<SpiderState, SpiderMove>(
            id = GameCatalog.SPIDER,
            rules = SpiderRules,
            aiFactory = { FirstLegalAi() },
        ),
        RegisteredGame<PyramidState, PyramidMove>(
            id = GameCatalog.PYRAMID,
            rules = PyramidRules,
            aiFactory = { FirstLegalAi() },
        ),
        RegisteredGame<MorrisState, MorrisMove>(
            id = GameCatalog.MORRIS,
            rules = MorrisRules,
            aiFactory = { MorrisAi(AiProfiles(it)) },
            baseAiThinkMillis = 250L,
        ),
        RegisteredGame<ChessState, ChessMove>(
            id = GameCatalog.CHESS,
            rules = ChessRules,
            aiFactory = { ChessAi(AiProfiles(it)) },
            baseAiThinkMillis = 250L,
        ),
        RegisteredGame<CatanState, CatanMove>(
            id = GameCatalog.CATAN,
            rules = CatanRules,
            aiFactory = { CatanAi(AiProfiles(it)) },
            baseAiThinkMillis = 450L,
        ),
        RegisteredGame<StarfarersState, SfMove>(
            id = GameCatalog.STARFARERS,
            rules = StarfarersRules,
            aiFactory = { StarfarersAi(AiProfiles(it)) },
            baseAiThinkMillis = 450L,
        ),
    ).associateBy { it.id }

    fun byId(gameId: String): RegisteredGame<*, *>? = entries[gameId]

    fun allIds(): Set<String> = entries.keys

    /** Number of seats a game requires for [optionsJson]. */
    fun seatCountFor(gameId: String, optionsJson: String): Int {
        val fallback = GameCatalog.byId(gameId)?.minPlayers ?: 2
        return runCatching {
            when (gameId) {
                GameCatalog.EUCHRE, GameCatalog.KAISER -> 4
                GameCatalog.SEQUENCE -> this.optionsJson.decodeFromString<SequenceOptions>(optionsJson).playerCount
                GameCatalog.PRESIDENT -> this.optionsJson.decodeFromString<PresidentOptions>(optionsJson).playerCount
                GameCatalog.GOLF -> this.optionsJson.decodeFromString<GolfOptions>(optionsJson).playerCount
                GameCatalog.CRAZY_EIGHTS -> this.optionsJson.decodeFromString<CrazyEightsOptions>(optionsJson).playerCount
                GameCatalog.CORONATION -> this.optionsJson.decodeFromString<CoronationOptions>(optionsJson).playerCount
                GameCatalog.CRIBBAGE -> this.optionsJson.decodeFromString<CribbageOptions>(optionsJson).playerCount
                GameCatalog.WIZARD -> this.optionsJson.decodeFromString<WizardOptions>(optionsJson).playerCount
                GameCatalog.CHESS, GameCatalog.MORRIS, GameCatalog.CHECKERS,
                GameCatalog.BACKGAMMON, GameCatalog.MASTERMIND, GameCatalog.PIRATES -> 2
                GameCatalog.YAHTZEE -> this.optionsJson.decodeFromString<YahtzeeOptions>(optionsJson).playerCount
                GameCatalog.TAYU -> this.optionsJson.decodeFromString<TayuOptions>(optionsJson).playerCount
                GameCatalog.CATAN -> this.optionsJson.decodeFromString<CatanOptions>(optionsJson).playerCount
                GameCatalog.STARFARERS -> this.optionsJson.decodeFromString<StarfarersOptions>(optionsJson).playerCount
                else -> fallback
            }
        }.getOrDefault(fallback)
    }

    /** Partnership/team index for [seat] in a [seatCount]-seat game. */
    fun teamForSeat(gameId: String, seat: Int, seatCount: Int): Int = when (gameId) {
        GameCatalog.EUCHRE, GameCatalog.KAISER, GameCatalog.SEQUENCE, GameCatalog.TAYU -> seat % 2
        GameCatalog.CRIBBAGE -> if (seatCount == 4) seat % 2 else seat
        else -> seat
    }
}
