package org.prolibertate.games.game.meowdoku

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Meowdoku hides N cats in an N by N board: exactly one cat in every row, every
// column and every colour, and no two cats sharing even a corner. A tap crosses
// a square over; a second tap on that square asks the board whether a cat
// lives there. A right answer lands the cat, a wrong one costs a heart and
// keeps the cross — so the crossing over is both the player's note and the
// first half of every guess, and the hearts are what stop it being a lottery.

/** One square of the board. */
@Serializable
data class Square(val row: Int, val col: Int)

@Serializable
data class MeowdokuOptions(
    /** The board is [side] by [side], and the answer is [side] cats. */
    val side: Int = 6,
    /**
     * How many wrong taps the board forgives. The original game deals three,
     * and the hearts on a level are part of its difficulty rather than a
     * courtesy.
     */
    val hearts: Int = 3,
    /** How many cats the board will show on demand. */
    val hints: Int = 3,
) {
    init {
        require(side in MeowdokuGenerator.MIN_SIDE..MeowdokuGenerator.MAX_SIDE) {
            "No board of $side squares a side"
        }
        require(hearts in 1..9) { "A board with no hearts is lost before it is dealt" }
        require(hints in 0..9) { "Hints must read on the board, not scroll" }
    }
}

/**
 * The dealt board plus the marks on it.
 *
 * [cats] and [marks] are sets rather than a state per square because a square's
 * story is exactly those two memberships: nothing is a cat and crossed, and the
 * empty squares carry no information worth storing.
 */
@Serializable
data class MeowdokuState(
    val options: MeowdokuOptions,
    /** The region id of every square, row by row. Ids run 0 until [side]. */
    val regions: List<List<Int>>,
    /** The column of the cat in each row — the answer, kept so taps can be judged. */
    val catCols: List<Int>,
    /** Cats the player has found (or a hint has shown). */
    val cats: Set<Square>,
    /** Squares crossed over: wrong taps and pencil marks alike. */
    val marks: Set<Square>,
    val heartsLeft: Int,
    val hintsLeft: Int,
    /** Wrong taps so far, which is how a solved board says how it was solved. */
    val wrongCats: Int,
    /** The last square touched, and whether touching it cost a heart. */
    val lastSquare: Square? = null,
    val lastWrong: Boolean = false,
    val log: List<String>,
) {
    val side: Int get() = options.side

    /** Cats found, out of the [side] the board hides. */
    val catsFound: Int get() = cats.size

    val solved: Boolean get() = catsFound == side

    /** Out of hearts, with cats still missing. */
    val lost: Boolean get() = heartsLeft == 0 && !solved

    fun regionOf(square: Square): Int = regions[square.row][square.col]

    fun isCatSquare(square: Square): Boolean = catCols[square.row] == square.col
}

/** What the player may do to a board. */
@Serializable
sealed interface MeowdokuMove

/**
 * The second tap of a double tap: the cat attempt.
 *
 * One move rather than two, because that is what the player is doing: the board
 * decides whether the tap found a cat or cost a heart. The square may carry the
 * cross its own first tap just drew — that cross is part of the double tap,
 * not a decision against it — and a correct attempt replaces it.
 */
@Serializable
@SerialName("cat")
data class PlaceCat(val square: Square) : MeowdokuMove

/**
 * Draws or erases a cross on a square with no cat on it.
 *
 * This is the first tap of a tap pair and every cell of a drag stroke, so it is
 * the note-taking half of the scheme: free, unrewarded, and the board cannot
 * lose a heart over it. A cross drawn here can still be tapped through with a
 * cat attempt — the note is the player's, and only they get to change their
 * mind about it.
 */
@Serializable
@SerialName("pencil")
data class TogglePencil(val square: Square) : MeowdokuMove

/**
 * Spends a hint to show the cat in the first row that lacks one.
 *
 * The original game sells hints; here they are simply counted, and the one
 * choice that has to be made about them — a hint is placed by the board, not
 * guessed at by the player — is the same either way.
 */
@Serializable
@SerialName("hint")
data object TakeHint : MeowdokuMove
