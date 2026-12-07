package org.prolibertate.games.score

import org.prolibertate.games.i18n.Str

import org.prolibertate.games.i18n.AppText
import kotlinx.serialization.Serializable
import org.prolibertate.games.game.yahtzee.YAHTZEE_BONUS
import org.prolibertate.games.game.yahtzee.YahtzeeCard
import org.prolibertate.games.game.yahtzee.YahtzeeCategory

/**
 * One person on the score sheet.
 *
 * Points are recorded against [id] rather than against a position, which is
 * what lets the players be dragged into a different order without their scores
 * moving with them. Ids come from [ScoreSheet.nextPlayerId] and are never
 * reused: somebody added where somebody else was removed must not inherit the
 * rounds that were scored against them.
 *
 * [name] is stored exactly as typed, blank included, so clearing the field
 * while renaming does not fight back. What to show for a blank name is a
 * display concern and belongs to [ScoreSheet.displayName].
 */
@Serializable
data class ScorePlayer(val id: Int, val name: String = "")

/**
 * What each player scored in one round, keyed by [ScorePlayer.id].
 *
 * A player absent from the map had nothing entered, which counts as zero in the
 * totals — so a round where only one person scored carries one entry rather
 * than a column of noughts. A 0 that was typed is kept, so it can be shown.
 */
@Serializable
data class ScoreRound(val deltas: Map<Int, Int> = emptyMap()) {
    fun delta(playerId: Int): Int = deltas[playerId] ?: 0
}

/**
 * How points get onto a sheet.
 *
 * [ROUNDS] fills in a row per round, with an entry for whoever scored in it.
 * [TALLY] has no rounds: any player scores at any moment, one entry at a time.
 * Both keep their entries in [ScoreSheet.rounds] — a tally entry is just a row
 * with a single player in it — so totals, editing, undo and sharing work the
 * same for either, and only the way the sheet is drawn differs.
 */
@Serializable
enum class ScoringMode {
    ROUNDS,
    TALLY,

    /**
     * A Yahtzee scorecard per player. There are no rounds: each player's
     * thirteen boxes live in [ScoreSheet.cards] and [ScoreSheet.total] reads
     * them, bonuses included, so everything that ranks players still works.
     */
    YAHTZEE,
}

/**
 * One player's paper Yahtzee card. A box left null has not been written in,
 * which is different from a 0 that was; [bonuses] counts extra Yahtzees, each
 * worth a hundred.
 */
@Serializable
data class YahtzeeSheetCard(
    val boxes: List<Int?> = List(YahtzeeCategory.entries.size) { null },
    val bonuses: Int = 0,
) {
    operator fun get(category: YahtzeeCategory): Int? = boxes.getOrNull(category.ordinal)

    private val scored: YahtzeeCard get() = YahtzeeCard(boxes)

    val upperSubtotal: Int get() = scored.upperSubtotal
    val upperBonus: Int get() = scored.upperBonus
    val total: Int get() = scored.total + bonuses * YAHTZEE_BONUS

    fun with(category: YahtzeeCategory, points: Int?): YahtzeeSheetCard =
        copy(boxes = boxes.toMutableList().also { it[category.ordinal] = points })
}

/**
 * A pencil-and-paper score sheet: some players, and a row of points per round.
 *
 * Every change returns a new sheet rather than mutating this one, so the screen
 * can hand the result straight to state and persistence without worrying about
 * which of them holds the live copy. Nothing here touches Android, for the same
 * reason `game/` does not: it can then be unit-tested on the JVM.
 */
@Serializable
data class ScoreSheet(
    val players: List<ScorePlayer> = emptyList(),
    val rounds: List<ScoreRound> = emptyList(),
    /** The next id to hand out. Only ever counts up; see [ScorePlayer.id]. */
    val nextPlayerId: Int = 1,
    /** Chosen when the sheet is started and fixed until it is rubbed out. */
    val mode: ScoringMode = ScoringMode.ROUNDS,
    /** Only used by [ScoringMode.YAHTZEE], keyed by [ScorePlayer.id]. */
    val cards: Map<Int, YahtzeeSheetCard> = emptyMap(),
) {
    /** A sheet with nobody on it has not been set up yet. */
    val started: Boolean get() = players.isNotEmpty()

    /** What to call a player who has not been named: their seat at the table. */
    fun displayName(player: ScorePlayer): String {
        val typed = player.name.trim()
        if (typed.isNotEmpty()) return typed
        val position = players.indexOfFirst { it.id == player.id }
        return AppText.get(Str.score_player_n, if (position >= 0) position + 1 else player.id)
    }

    fun total(playerId: Int): Int =
        if (mode == ScoringMode.YAHTZEE) card(playerId).total else rounds.sumOf { it.delta(playerId) }

    fun card(playerId: Int): YahtzeeSheetCard = cards[playerId] ?: YahtzeeSheetCard()

    /** Writes [points] into a box, or rubs it out when null. Unknown players are ignored. */
    fun withBox(playerId: Int, category: YahtzeeCategory, points: Int?): ScoreSheet {
        if (players.none { it.id == playerId }) return this
        return copy(cards = cards + (playerId to card(playerId).with(category, points)))
    }

    fun withBonuses(playerId: Int, count: Int): ScoreSheet {
        if (players.none { it.id == playerId }) return this
        return copy(cards = cards + (playerId to card(playerId).copy(bonuses = count.coerceIn(0, MAX_BONUSES))))
    }

    fun totals(): Map<Int, Int> = players.associate { it.id to total(it.id) }

    /**
     * Grows or shrinks the table to [count], clamped to what a sheet can hold.
     *
     * Shrinking drops players from the end and takes their scores with them,
     * because points recorded against somebody nobody can see are points that
     * can never be corrected.
     */
    fun withPlayerCount(count: Int): ScoreSheet {
        val target = count.coerceIn(MIN_PLAYERS, MAX_PLAYERS)
        if (target == players.size) return this
        if (target < players.size) return copy(players = players.take(target)).pruned()

        var next = nextPlayerId
        val added = List(target - players.size) { ScorePlayer(id = next++) }
        return copy(players = players + added, nextPlayerId = next)
    }

    fun withPlayerAdded(): ScoreSheet = withPlayerCount(players.size + 1)

    /** Removes one player by id. The last two cannot be removed. */
    fun withPlayerRemoved(playerId: Int): ScoreSheet {
        if (players.size <= MIN_PLAYERS) return this
        if (players.none { it.id == playerId }) return this
        return copy(players = players.filterNot { it.id == playerId }).pruned()
    }

    fun renamed(playerId: Int, name: String): ScoreSheet = copy(
        players = players.map { if (it.id == playerId) it.copy(name = name) else it }
    )

    /** Moves the player at [from] to [to], which is what a drag amounts to. */
    fun moved(from: Int, to: Int): ScoreSheet {
        if (from !in players.indices) return this
        val target = to.coerceIn(0, players.size - 1)
        if (from == target) return this
        val reordered = players.toMutableList()
        reordered.add(target, reordered.removeAt(from))
        return copy(players = reordered)
    }

    /** One tally entry: [points] to a single player, whenever they scored. */
    fun withTally(playerId: Int, points: Int): ScoreSheet = withRound(mapOf(playerId to points))

    fun withRound(deltas: Map<Int, Int>): ScoreSheet = copy(rounds = rounds + roundOf(deltas))

    /** Corrects a round already written down. Out-of-range indices do nothing. */
    fun withRoundAt(index: Int, deltas: Map<Int, Int>): ScoreSheet {
        if (index !in rounds.indices) return this
        return copy(rounds = rounds.toMutableList().also { it[index] = roundOf(deltas) })
    }

    fun withoutRound(index: Int): ScoreSheet {
        if (index !in rounds.indices) return this
        return copy(rounds = rounds.filterIndexed { at, _ -> at != index })
    }

    /**
     * A round holding only entries for players who are still at the table.
     * Zeros stay: a typed 0 is different from a cell left blank.
     */
    private fun roundOf(deltas: Map<Int, Int>): ScoreRound {
        val ids = players.map { it.id }.toSet()
        return ScoreRound(deltas.filterKeys { it in ids })
    }

    /** Drops points recorded against anybody no longer at the table. */
    private fun pruned(): ScoreSheet {
        val ids = players.map { it.id }.toSet()
        return copy(
            rounds = rounds.map { round -> ScoreRound(round.deltas.filterKeys { it in ids }) },
            cards = cards.filterKeys { it in ids },
        )
    }

    companion object {
        const val MIN_PLAYERS = 2
        const val MAX_PLAYERS = 12
        const val DEFAULT_PLAYERS = 4
        const val MAX_BONUSES = 9

        /** A fresh sheet seated for [count] players, none of them named yet. */
        fun of(count: Int, mode: ScoringMode = ScoringMode.ROUNDS): ScoreSheet =
            ScoreSheet(mode = mode).withPlayerCount(count)
    }
}
