package org.prolibertate.games.game.meowdoku

import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.Plr

import org.prolibertate.games.i18n.AppText
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.GameRules
import org.prolibertate.games.game.engine.TableConfig

/**
 * Meowdoku as a pure state machine. See RULES-meowdoku.md.
 *
 * The engine is a second single-seat game, alongside peg solitaire, and it
 * inherits the same freedom: there is nobody to hide anything from, so
 * [viewFor] hands out the whole board including the answer. The answer lives in
 * the state rather than being re-derived because judging a tap against a
 * deduction the player could have made is a different thing from judging it
 * against what the board was dealt — and the deduction engine (crossing out
 * rows, columns and colours) belongs to the player, not the referee.
 */
object MeowdokuRules : GameRules<MeowdokuState, MeowdokuMove> {

    override val gameId: String = GameCatalog.MEOWDOKU

    /** The one seat. */
    const val SOLO_SEAT: Int = 0

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun initialState(config: TableConfig): MeowdokuState {
        val options = json.decodeFromString<MeowdokuOptions>(config.optionsJson)
        require(config.seats.size == 1) {
            "Meowdoku seats one, not ${config.seats.size}"
        }
        val puzzle = deal(options.side, config.seed)
        return MeowdokuState(
            options = options,
            regions = puzzle.regions.map { it.toList() },
            catCols = puzzle.catCols.toList(),
            cats = emptySet(),
            marks = emptySet(),
            heartsLeft = options.hearts,
            hintsLeft = options.hints,
            wrongCats = 0,
            log = listOf("A ${options.side} by ${options.side} board, ${options.side} cats to find."),
        )
    }

    /**
     * Deals until the board is good.
     *
     * A seed whose first attempts all fail to produce a unique board moves the
     * seed along rather than giving up: the same table asked twice gets the
     * same board both times, which is what a saved game and a unit test need.
     */
    private fun deal(side: Int, seed: Long): MeowdokuPuzzle {
        var trySeed = seed
        repeat(DEAL_TRIES) {
            MeowdokuGenerator.generate(side, trySeed)?.let { return it }
            trySeed = trySeed * 6364136223846793005L + 1442695040888963407L
        }
        error("No unique ${side} x $side board within $DEAL_TRIES deals of seed $seed")
    }

    private const val DEAL_TRIES = 8

    /**
     * Every tap the board would take.
     *
     * The scheme is the original's: the first tap crosses a square over and
     * opens a short window, and a second tap in that window is the cat attempt
     * — so an attempt is offered on every square without a cat, crossed or
     * not. The cross the attempt replaces is exactly the cross the first tap
     * drew. Cats, once placed, are never tapped again: they are not a guess
     * you take back.
     *
     * The list is written row by row, which is also the order the hint uses.
     */
    override fun legalMoves(state: MeowdokuState, seat: Int): List<MeowdokuMove> {
        if (seat != SOLO_SEAT || isFinished(state)) return emptyList()
        val cats = ArrayList<MeowdokuMove>()
        val pencils = ArrayList<MeowdokuMove>()
        for (row in 0 until state.side) {
            for (col in 0 until state.side) {
                val square = Square(row, col)
                if (square in state.cats) continue
                cats += PlaceCat(square)
                pencils += TogglePencil(square)
            }
        }
        val hint = if (state.hintsLeft > 0) listOf(TakeHint) else emptyList()
        return cats + pencils + hint
    }

    override fun applyMove(
        state: MeowdokuState,
        seat: Int,
        move: MeowdokuMove,
    ): MeowdokuState {
        require(seat == SOLO_SEAT) { "Meowdoku has one seat" }
        require(move in legalMoves(state, seat)) { "$move is not a legal move" }
        return when (move) {
            is PlaceCat -> tap(state, move.square)
            is TogglePencil -> pencil(state, move.square)
            TakeHint -> hint(state)
        }
    }

    /**
     * The second tap of a double tap: found a cat, or lost a heart.
     *
     * A correct tap clears the cross the first tap left behind — the cat
     * replaces it. A wrong one leaves the cross where it is and spends a
     * heart, because a wrong square crossed twice is the same mistake twice,
     * and the board remembers it either way.
     */
    private fun tap(state: MeowdokuState, square: Square): MeowdokuState {
        if (state.isCatSquare(square)) {
            val next = state.copy(
                cats = state.cats + square,
                marks = state.marks - square,
                lastSquare = square,
                lastWrong = false,
            )
            val note = if (next.solved) {
                "All ${next.side} cats, ${next.wrongCats} wrong taps."
            } else {
                "Found a cat at row ${square.row + 1}, column ${square.col + 1}."
            }
            return next.copy(log = next.log + note)
        }
        val hearts = state.heartsLeft - 1
        val next = state.copy(
            marks = state.marks + square,
            heartsLeft = hearts,
            wrongCats = state.wrongCats + 1,
            lastSquare = square,
            lastWrong = true,
        )
        return if (hearts == 0) {
            next.copy(log = next.log + "Out of hearts, with ${next.side - next.catsFound} cats still hiding.")
        } else {
            next
        }
    }

    private fun pencil(state: MeowdokuState, square: Square): MeowdokuState {
        val marks = if (square in state.marks) state.marks - square else state.marks + square
        return state.copy(marks = marks, lastSquare = square, lastWrong = false)
    }

    /**
     * Shows the cat in the first row without one.
     *
     * A revealed cat lands like a found one — and erases a pencil cross on its
     * square, because the point of a hint is that the player stops having to
     * work out whether the board contradicts their own notes.
     */
    private fun hint(state: MeowdokuState): MeowdokuState {
        val row = (0 until state.side).first { r -> state.cats.none { it.row == r } }
        val square = Square(row, state.catCols[row])
        return state.copy(
            cats = state.cats + square,
            marks = state.marks - square,
            hintsLeft = state.hintsLeft - 1,
            lastSquare = square,
            lastWrong = false,
            log = state.log + "A hint shows the cat in row ${row + 1}.",
        )
    }

    /** A board is finished when it is solved or when the hearts run out. */
    override fun isFinished(state: MeowdokuState): Boolean = state.solved || state.lost

    override fun currentSeat(state: MeowdokuState): Int? =
        if (isFinished(state)) null else SOLO_SEAT

    override fun summary(state: MeowdokuState): String = when {
        state.solved -> AppText.plural(Plr.gamesc_md_summary_solved, state.heartsLeft, state.heartsLeft)
        state.lost -> AppText.get(Str.gamesc_md_summary_lost, state.catsFound, state.side)
        else -> AppText.plural(
            Plr.gamesc_md_summary_progress,
            state.heartsLeft,
            state.catsFound,
            state.side,
            state.heartsLeft,
        )
    }

    /**
     * Nothing to strip. One person plays, and the answer in the state is there
     * for the referee, not as a secret. Should a second seat ever race through
     * the same board, this is where [MeowdokuState.catCols] gets hidden.
     */
    override fun viewFor(state: MeowdokuState, seat: Int): MeowdokuState = state

    override fun encodeState(state: MeowdokuState): String = json.encodeToString(state)
    override fun decodeState(json: String): MeowdokuState = this.json.decodeFromString(json)
    override fun encodeMove(move: MeowdokuMove): String = json.encodeToString(move)
    override fun decodeMove(json: String): MeowdokuMove = this.json.decodeFromString(json)
}
