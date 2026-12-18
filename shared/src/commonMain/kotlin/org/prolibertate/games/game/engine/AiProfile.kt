package org.prolibertate.games.game.engine

import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.StringKey

import kotlinx.serialization.Serializable
import org.prolibertate.games.i18n.AppText
import kotlin.random.Random
import org.prolibertate.games.platform.PlatformLock
import org.prolibertate.games.platform.withLock

/** How well one computer seat plays. */
enum class AiLevel {
    /** Makes frequent, plausible mistakes and plays without much foresight. */
    EASY,

    /** The game's standard computer opponent. */
    MEDIUM,

    /** Plays carefully: more foresight, no deliberate mistakes. */
    HARD,
}

/** What the person at setup chooses for the table's computer seats. */
@Serializable
enum class AiDifficulty(val labelRes: StringKey) {
    EASY(Str.setup_ai_easy),
    MEDIUM(Str.setup_ai_medium),
    HARD(Str.setup_ai_hard),

    /** Each computer seat gets its own level, picked at random. */
    MIXED(Str.setup_ai_mixed),
    ;

    /** The name shown at setup, in the current language. */
    val label: String get() = AppText.get(labelRes)
}

/**
 * A computer seat's temperament. Never shown to the human players: it only
 * shapes how the AI trades off the options in front of it.
 */
enum class AiStyle(
    /** -1 plays safe, +1 gambles; 0 is the game's standard balance. */
    val boldness: Double,
    /** How much the seat cares about stopping opponents rather than building its own position. */
    val spite: Double,
) {
    BALANCED(0.0, 0.0),
    AGGRESSIVE(0.8, 0.3),
    CAUTIOUS(-0.8, 0.0),
    SPOILER(0.0, 0.8),
}

/**
 * One computer seat's level and style, and a source of randomness of its own.
 *
 * [DEFAULT] is the game's standard opponent: [AiLevel.MEDIUM], [AiStyle.BALANCED],
 * and it never slips, so an AI built without a profile plays exactly as it did
 * before profiles existed.
 */
class AiProfile(
    val level: AiLevel = AiLevel.MEDIUM,
    val style: AiStyle = AiStyle.BALANCED,
    val random: Random = Random(0),
) {
    /**
     * Whether this seat should throw away its best option this time. Only
     * [AiLevel.EASY] does, and only some of the time, so it still plays like a
     * person who is not concentrating rather than like a random-move generator.
     */
    fun slips(): Boolean = level == AiLevel.EASY && random.nextDouble() < EASY_SLIP_CHANCE

    /**
     * Picks from [ranked] (best first). Easy sometimes settles for a worse choice,
     * drawn from the better half so it stays plausible; other levels take the best.
     */
    fun <T> pick(ranked: List<T>): T {
        require(ranked.isNotEmpty()) { "Nothing to pick from" }
        if (!slips() || ranked.size == 1) return ranked.first()
        val pool = ranked.take(maxOf(2, (ranked.size + 1) / 2))
        return pool[random.nextInt(pool.size)]
    }

    /** [base] nudged by this seat's boldness: a gambler raises it, a cautious seat lowers it. */
    fun bolder(base: Double, strength: Double = 1.0): Double = base + style.boldness * strength

    companion object {
        const val EASY_SLIP_CHANCE = 0.3
        val DEFAULT = AiProfile()
    }
}

/**
 * The profile for every computer seat at a table, worked out from the table's
 * difficulty setting and its seed alone.
 *
 * Derived rather than stored, so a saved game, a rematch from the same config
 * and a guest's copy of a hosted table all give the same seat the same
 * personality without it travelling anywhere.
 */
class AiProfiles(
    private val difficulty: AiDifficulty,
    private val seed: Long,
) {
    private val cache = HashMap<Int, AiProfile>()
    private val lock = PlatformLock()

    constructor(config: TableConfig) : this(config.aiDifficulty, config.seed)

    fun of(seat: Int): AiProfile = lock.withLock { profileOf(seat) }

    private fun profileOf(seat: Int): AiProfile = cache.getOrPut(seat) {
        val picker = Random(seed * 31 + seat * 7919L + 17)
        val level = when (difficulty) {
            AiDifficulty.EASY -> AiLevel.EASY
            AiDifficulty.MEDIUM -> AiLevel.MEDIUM
            AiDifficulty.HARD -> AiLevel.HARD
            AiDifficulty.MIXED -> AiLevel.entries[picker.nextInt(AiLevel.entries.size)]
        }
        // The standard opponent is balanced by definition; the others each get a
        // temperament, so no two computer seats feel alike.
        val style = if (difficulty == AiDifficulty.MEDIUM) {
            AiStyle.BALANCED
        } else {
            AiStyle.entries[picker.nextInt(AiStyle.entries.size)]
        }
        AiProfile(level, style, Random(picker.nextLong()))
    }

    companion object {
        /** Standard opponents, for a caller that has no table to ask. */
        val DEFAULT = AiProfiles(AiDifficulty.MEDIUM, 0L)
    }
}
