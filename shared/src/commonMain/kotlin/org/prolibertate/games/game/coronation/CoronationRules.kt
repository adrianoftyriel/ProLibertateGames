package org.prolibertate.games.game.coronation

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.cards.shuffledWith
import org.prolibertate.games.game.engine.GameRules
import org.prolibertate.games.game.engine.TableConfig
import kotlin.random.Random

/**
 * Coronation as a pure state machine: five-suit rummy over eleven rounds, with
 * a different rank wild in each. See the rules in the Coronation spec.
 */
object CoronationRules : GameRules<CoronationState, CoronationMove> {

    override val gameId: String = GameCatalog.CORONATION

    /**
     * A round that has gone through the stock this many times without anyone
     * going out is called, so a table that will not close can not play forever.
     */
    const val MAX_RESHUFFLES = 8

    /**
     * Likewise a round in which the table has gone this many times round
     * without anyone going out. Two seats that keep trading the same cards
     * back and forth never touch the stock, so the reshuffle limit alone would
     * not stop them.
     */
    const val MAX_LAPS = 40

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Two 58-card packs: five suits of threes to kings, and three jokers each. */
    fun doubleDeck(): List<CoronationCard> {
        var id = 0
        val cards = ArrayList<CoronationCard>(DECK_SIZE)
        repeat(2) {
            for (suit in CoronationSuit.entries) {
                for (rank in CoronationRank.suited) cards += CoronationCard(id++, rank, suit)
            }
            repeat(JOKERS_PER_PACK) { cards += CoronationCard(id++, CoronationRank.JOKER, null) }
        }
        return cards
    }

    override fun initialState(config: TableConfig): CoronationState {
        val options = json.decodeFromString<CoronationOptions>(config.optionsJson)
        require(config.seats.size == options.playerCount) {
            "Seat count ${config.seats.size} does not match ${options.playerCount} players"
        }
        return deal(
            options = options,
            seed = config.seed,
            round = 0,
            tieBreaker = false,
            activeSeats = (0 until options.playerCount).toList(),
            dealer = 0,
            scores = List(options.playerCount) { 0 },
            history = emptyList(),
            log = listOf("Round 1."),
        )
    }

    private fun deal(
        options: CoronationOptions,
        seed: Long,
        round: Int,
        tieBreaker: Boolean,
        activeSeats: List<Int>,
        dealer: Int,
        scores: List<Int>,
        history: List<List<Int>>,
        log: List<String>,
    ): CoronationState {
        val seats = options.playerCount
        val dealt = if (tieBreaker) CoronationState.TIE_BREAKER_CARDS else round + 3
        var deck = doubleDeck().shuffledWith(Random(seed + round * 7919L))

        val hands = MutableList<List<CoronationCard>>(seats) { emptyList() }
        for (seat in activeSeats) {
            hands[seat] = deck.take(dealt)
            deck = deck.drop(dealt)
        }
        val firstDiscard = deck.first()
        val drawPile = deck.drop(1)

        return CoronationState(
            options = options,
            seed = seed,
            round = round,
            isTieBreaker = tieBreaker,
            activeSeats = activeSeats,
            dealer = dealer,
            phase = CoronationPhase.PLAYING,
            turnStep = CoronationTurnStep.DRAW,
            turn = nextActive(activeSeats, seats, dealer),
            hands = hands,
            handCounts = hands.map { it.size },
            drawPile = drawPile,
            drawPileCount = drawPile.size,
            discardPile = listOf(firstDiscard),
            laidMelds = List(seats) { emptyList() },
            unusedCards = List(seats) { emptyList() },
            scores = scores,
            roundScores = List(seats) { 0 },
            roundHistory = history,
            log = log,
        )
    }

    /** The first active seat clockwise of [seat]. */
    private fun nextActive(activeSeats: List<Int>, seats: Int, seat: Int): Int {
        var next = (seat + 1) % seats
        while (next !in activeSeats) next = (next + 1) % seats
        return next
    }

    private fun CoronationState.after(seat: Int): Int = nextActive(activeSeats, options.playerCount, seat)

    /**
     * Advances from [CoronationPhase.ROUND_OVER] into the next deal: the next
     * round, or after the eleventh a tie-breaker for the seats that share the
     * lowest total.
     */
    fun nextRound(state: CoronationState): CoronationState {
        check(state.phase == CoronationPhase.ROUND_OVER) { "Round is not over" }
        val dealer = (state.dealer + 1) % state.options.playerCount
        val breaker = state.round == CoronationState.TOTAL_ROUNDS - 1 && !state.isTieBreaker
        if (breaker) check(state.options.tieBreakerRound && state.leaders.size > 1) { "No tie to break" }
        return if (breaker) {
            deal(
                options = state.options,
                seed = state.seed,
                round = CoronationState.TOTAL_ROUNDS,
                tieBreaker = true,
                activeSeats = state.leaders,
                dealer = dealer,
                scores = state.scores,
                history = state.roundHistory,
                log = state.log + "Tie-breaker round.",
            )
        } else {
            deal(
                options = state.options,
                seed = state.seed,
                round = state.round + 1,
                tieBreaker = false,
                activeSeats = (0 until state.options.playerCount).toList(),
                dealer = dealer,
                scores = state.scores,
                history = state.roundHistory,
                log = state.log + "Round ${state.round + 2}.",
            )
        }
    }

    override fun currentSeat(state: CoronationState): Int? = when (state.phase) {
        CoronationPhase.PLAYING, CoronationPhase.FINAL_TURNS -> state.turn
        CoronationPhase.ROUND_OVER, CoronationPhase.GAME_OVER -> null
    }

    // -----------------------------------------------------------------------
    // Legal moves
    // -----------------------------------------------------------------------

    override fun legalMoves(state: CoronationState, seat: Int): List<CoronationMove> {
        if (currentSeat(state) != seat) return emptyList()
        val hand = state.hands[seat]
        val wild = state.wildRank
        return when (state.turnStep) {
            CoronationTurnStep.DRAW -> buildList {
                if (state.drawPileCount > 0) add(DrawStock)
                if (state.discardPile.isNotEmpty()) add(DrawDiscard)
            }

            CoronationTurnStep.DISCARD -> if (state.phase == CoronationPhase.PLAYING) {
                buildList {
                    for (card in hand) add(Discard(card.id))
                    for (card in hand) {
                        val solution = CoronationMeldSolver.solveBestMelds(hand.filter { it.id != card.id }, wild)
                        if (solution.deadwoodPoints == 0) add(GoOut(card.id, solution.melds))
                    }
                }
            } else {
                hand.map { card ->
                    val solution = CoronationMeldSolver.solveBestMelds(hand.filter { it.id != card.id }, wild)
                    FinishFinalTurn(card.id, solution.melds)
                }
            }
        }
    }

    /**
     * Any layout that is valid is accepted, not only the one the solver would
     * pick: two ways of grouping the same cards are equally good to play.
     */
    override fun isLegalMove(state: CoronationState, seat: Int, move: CoronationMove): Boolean {
        if (currentSeat(state) != seat) return false
        val hand = state.hands[seat]
        return when (move) {
            DrawStock -> state.turnStep == CoronationTurnStep.DRAW && state.drawPileCount > 0
            DrawDiscard -> state.turnStep == CoronationTurnStep.DRAW && state.discardPile.isNotEmpty()
            is Discard -> state.turnStep == CoronationTurnStep.DISCARD &&
                state.phase == CoronationPhase.PLAYING && hand.any { it.id == move.cardId }

            is GoOut -> state.turnStep == CoronationTurnStep.DISCARD &&
                state.phase == CoronationPhase.PLAYING &&
                validLayDown(state, hand, move.discardCardId, move.melds, everyCard = true)

            is FinishFinalTurn -> state.turnStep == CoronationTurnStep.DISCARD &&
                state.phase == CoronationPhase.FINAL_TURNS &&
                validLayDown(state, hand, move.discardCardId, move.melds, everyCard = false)
        }
    }

    private fun validLayDown(
        state: CoronationState,
        hand: List<CoronationCard>,
        discardId: Int,
        melds: List<CoronationMeld>,
        everyCard: Boolean,
    ): Boolean {
        if (hand.none { it.id == discardId }) return false
        val kept = hand.filter { it.id != discardId }
        if (!CoronationMeldSolver.validateDisjointMelds(melds, kept, state.wildRank)) return false
        return !everyCard || melds.sumOf { it.cards.size } == kept.size
    }

    // -----------------------------------------------------------------------
    // Move application
    // -----------------------------------------------------------------------

    override fun applyMove(state: CoronationState, seat: Int, move: CoronationMove): CoronationState {
        require(currentSeat(state) == seat) { "Not seat $seat's turn" }
        require(isLegalMove(state, seat, move)) { "Illegal move $move for seat $seat" }
        return when (move) {
            DrawStock -> applyDraw(state, seat, fromStock = true)
            DrawDiscard -> applyDraw(state, seat, fromStock = false)
            is Discard -> applyDiscard(state, seat, move)
            is GoOut -> applyGoOut(state, seat, move)
            is FinishFinalTurn -> applyFinish(state, seat, move)
        }
    }

    private fun CoronationState.withHand(seat: Int, hand: List<CoronationCard>): CoronationState {
        val hands = hands.toMutableList().also { it[seat] = hand }
        return copy(hands = hands, handCounts = hands.map { it.size })
    }

    private fun applyDraw(state: CoronationState, seat: Int, fromStock: Boolean): CoronationState {
        val card = if (fromStock) state.drawPile.first() else state.discardPile.last()
        val drawn = if (fromStock) {
            state.copy(drawPile = state.drawPile.drop(1), drawPileCount = state.drawPile.size - 1)
        } else {
            state.copy(discardPile = state.discardPile.dropLast(1))
        }
        val next = drawn
            .withHand(seat, state.hands[seat] + card)
            .copy(turnStep = CoronationTurnStep.DISCARD)
        val mayRefill = next.phase == CoronationPhase.FINAL_TURNS || next.reshuffleCount < MAX_RESHUFFLES
        return if (next.drawPile.isEmpty() && mayRefill) refill(next) else next
    }

    /** Shuffles every discard but the top card back in as a new stock. */
    private fun refill(state: CoronationState): CoronationState {
        if (state.drawPile.isNotEmpty() || state.discardPile.size <= 1) return state
        val top = state.discardPile.last()
        val random = Random(state.seed + state.round * 7919L + (state.reshuffleCount + 1) * 104_729L)
        val stock = state.discardPile.dropLast(1).shuffledWith(random)
        return state.copy(
            drawPile = stock,
            drawPileCount = stock.size,
            discardPile = listOf(top),
            reshuffleCount = state.reshuffleCount + 1,
        )
    }

    private fun applyDiscard(state: CoronationState, seat: Int, move: Discard): CoronationState {
        val hand = state.hands[seat]
        val card = hand.first { it.id == move.cardId }
        val next = state
            .withHand(seat, hand.filter { it.id != card.id })
            .copy(
                discardPile = state.discardPile + card,
                turn = state.after(seat),
                turnStep = CoronationTurnStep.DRAW,
                turnCount = state.turnCount + 1,
                log = state.log + "Seat $seat discards ${card.label}.",
            )
        if (next.turnCount >= next.activeSeats.size * MAX_LAPS) return callRound(next)
        return restock(next)
    }

    private fun applyGoOut(state: CoronationState, seat: Int, move: GoOut): CoronationState {
        val hand = state.hands[seat]
        val card = hand.first { it.id == move.discardCardId }
        val laid = state.laidMelds.toMutableList().also { it[seat] = move.melds }
        val next = state
            .withHand(seat, emptyList())
            .copy(
                phase = CoronationPhase.FINAL_TURNS,
                firstOutSeat = seat,
                finishedFinalTurnSeats = emptyList(),
                discardPile = state.discardPile + card,
                laidMelds = laid,
                turn = state.after(seat),
                turnStep = CoronationTurnStep.DRAW,
                log = state.log + "Seat $seat goes out, discarding ${card.label}.",
            )
        return refill(next)
    }

    private fun applyFinish(state: CoronationState, seat: Int, move: FinishFinalTurn): CoronationState {
        val hand = state.hands[seat]
        val card = hand.first { it.id == move.discardCardId }
        val melded = move.melds.flatMap { it.cards }.map { it.id }.toSet()
        val unused = hand.filter { it.id != card.id && it.id !in melded }
        val points = unused.sumOf { it.points(state.wildRank) }

        val laid = state.laidMelds.toMutableList().also { it[seat] = move.melds }
        val leftovers = state.unusedCards.toMutableList().also { it[seat] = unused }
        val roundScores = state.roundScores.toMutableList().also { it[seat] = points }
        val finished = state.finishedFinalTurnSeats + seat

        val next = state
            .withHand(seat, emptyList())
            .copy(
                discardPile = state.discardPile + card,
                laidMelds = laid,
                unusedCards = leftovers,
                roundScores = roundScores,
                finishedFinalTurnSeats = finished,
                turn = state.after(seat),
                turnStep = CoronationTurnStep.DRAW,
                log = state.log + "Seat $seat lays down ${move.melds.size} melds for $points.",
            )
        if (finished.size >= state.activeSeats.size - 1) return endRound(next)
        return refill(next)
    }

    /**
     * Keeps the stock from being empty at the start of a turn. When it has been
     * through the discards too many times the round is called instead.
     */
    private fun restock(state: CoronationState): CoronationState {
        if (state.drawPile.isNotEmpty() || state.discardPile.size <= 1) return state
        if (state.reshuffleCount >= MAX_RESHUFFLES) return callRound(state)
        return refill(state)
    }

    /** Nobody is going out: everyone still playing is scored on the best layout of their hand. */
    private fun callRound(state: CoronationState): CoronationState {
        val laid = state.laidMelds.toMutableList()
        val leftovers = state.unusedCards.toMutableList()
        val roundScores = state.roundScores.toMutableList()
        val hands = state.hands.toMutableList()
        for (seat in state.activeSeats) {
            if (seat == state.firstOutSeat || seat in state.finishedFinalTurnSeats) continue
            val hand = state.hands[seat]
            val best = if (hand.size > state.cardsDealt) {
                CoronationMeldSolver.findBestDiscardOptions(hand, state.wildRank).first().solution
            } else {
                CoronationMeldSolver.solveBestMelds(hand, state.wildRank)
            }
            laid[seat] = best.melds
            leftovers[seat] = best.unusedCards
            roundScores[seat] = best.deadwoodPoints
            hands[seat] = emptyList()
        }
        return endRound(
            state.copy(
                hands = hands,
                handCounts = hands.map { it.size },
                laidMelds = laid,
                unusedCards = leftovers,
                roundScores = roundScores,
                log = state.log + "The round is called — nobody can go out.",
            ),
        )
    }

    private fun endRound(state: CoronationState): CoronationState {
        val scores = state.scores.mapIndexed { seat, total -> total + state.roundScores[seat] }
        val scored = state.copy(
            scores = scores,
            roundHistory = state.roundHistory + listOf(state.roundScores),
            log = state.log + (if (state.isTieBreaker) "Tie-breaker: " else "Round ${state.round + 1}: ") +
                state.roundScores.mapIndexed { seat, s -> "S$seat +$s" }.joinToString(", "),
        )
        val lastRound = state.round == CoronationState.TOTAL_ROUNDS - 1 && !state.isTieBreaker
        val needsBreaker = lastRound && state.options.tieBreakerRound && scored.leaders.size > 1
        val phase = when {
            state.isTieBreaker -> CoronationPhase.GAME_OVER
            lastRound -> if (needsBreaker) CoronationPhase.ROUND_OVER else CoronationPhase.GAME_OVER
            else -> CoronationPhase.ROUND_OVER
        }
        return scored.copy(phase = phase, turnStep = CoronationTurnStep.DRAW)
    }

    override fun isFinished(state: CoronationState): Boolean = state.phase == CoronationPhase.GAME_OVER

    override fun summary(state: CoronationState): String = when (state.phase) {
        CoronationPhase.GAME_OVER -> {
            val best = state.leaders.first()
            if (state.leaders.size > 1) {
                "Seats ${state.leaders.joinToString(", ")} tied on ${state.scores[best]}"
            } else {
                "Seat $best wins on ${state.scores[best]}"
            }
        }

        else -> state.scores.mapIndexed { seat, s -> "S$seat:$s" }.joinToString(" ")
    }

    /**
     * Hides the other hands and the stock. What has been laid on the table is
     * public, and so is the whole scoring once the round is over.
     */
    override fun viewFor(state: CoronationState, seat: Int): CoronationState {
        val inPlay = state.phase == CoronationPhase.PLAYING || state.phase == CoronationPhase.FINAL_TURNS
        return state.copy(
            seed = 0L,
            hands = if (inPlay) {
                state.hands.mapIndexed { index, hand -> if (index == seat) hand else emptyList() }
            } else {
                state.hands
            },
            handCounts = state.handCounts,
            drawPile = emptyList(),
            drawPileCount = state.drawPileCount,
            unusedCards = if (state.phase == CoronationPhase.FINAL_TURNS) {
                state.unusedCards.mapIndexed { index, cards -> if (index == seat) cards else emptyList() }
            } else {
                state.unusedCards
            },
        )
    }

    override fun encodeState(state: CoronationState): String = json.encodeToString(state)
    override fun decodeState(json: String): CoronationState = this.json.decodeFromString(json)
    override fun encodeMove(move: CoronationMove): String = json.encodeToString(move)
    override fun decodeMove(json: String): CoronationMove = this.json.decodeFromString(json)

    private const val JOKERS_PER_PACK = 3
    private const val DECK_SIZE = 116
}
