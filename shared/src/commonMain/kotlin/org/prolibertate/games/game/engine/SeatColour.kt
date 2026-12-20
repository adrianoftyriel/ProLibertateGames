package org.prolibertate.games.game.engine

import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.StringKey

/**
 * The colour that names a seat or a side. Players and teams are told apart by
 * colour, never by number: "Blue", "Red team", a coloured dot. The values are
 * chosen to stay apart for the common kinds of colour blindness (blue, red,
 * gold and teal differ in lightness as well as hue), and the name is always
 * shown next to the dot so colour is never the only cue.
 *
 * [argb] is 0xAARRGGBB; the Compose side wraps it in a `Color`. [english] is
 * for the English-only game logs that rules code writes into saved state.
 */
enum class SeatColour(
    val argb: Long,
    val english: String,
    val nameKey: StringKey,
    val teamKey: StringKey,
) {
    BLUE(0xFF1565C0, "Blue", Str.colour_blue, Str.colour_team_blue),
    RED(0xFFC62828, "Red", Str.colour_red, Str.colour_team_red),
    GREEN(0xFF2E7D32, "Green", Str.colour_green, Str.colour_team_green),
    GOLD(0xFFF9A825, "Gold", Str.colour_gold, Str.colour_team_gold),
    PURPLE(0xFF8E24AA, "Purple", Str.colour_purple, Str.colour_team_purple),
    TEAL(0xFF00838F, "Teal", Str.colour_teal, Str.colour_team_teal),
    ORANGE(0xFFEF6C00, "Orange", Str.colour_orange, Str.colour_team_orange),
    WHITE(0xFFF5F5F5, "White", Str.colour_white, Str.colour_team_white),
    BLACK(0xFF212121, "Black", Str.colour_black, Str.colour_team_black),
    ;

    /** "Blue", in the app language. */
    fun label(): String = AppText.get(nameKey)

    /** "Blue team", capitalised, for a line of its own. */
    fun teamLabel(): String = teamPhrase().replaceFirstChar { it.uppercase() }

    /** "blue team", lower case, for a sentence that supplies its own article. */
    fun teamPhrase(): String = AppText.get(teamKey)

    /** "Blue team", English, for game logs. */
    val englishTeam: String get() = "$english team"
}

/** The palettes. Index 0 is always the first seat or team. */
object SeatPalette {
    /**
     * Seats and teams of every card, dice and tile game. The first three are
     * the Sequence teams (and the cribbage pegs), so a partnership or a seat
     * keeps its colour from the lobby to the table.
     */
    val standard: List<SeatColour> = listOf(
        SeatColour.BLUE, SeatColour.RED, SeatColour.GREEN, SeatColour.GOLD, SeatColour.PURPLE, SeatColour.TEAL,
    )

    /** The Katan pieces: blue, orange, white, purple, as drawn by `CatanStyle`. */
    val catan: List<SeatColour> = listOf(
        SeatColour.BLUE, SeatColour.ORANGE, SeatColour.WHITE, SeatColour.PURPLE,
    )

    /** Chess, Morris and Backgammon: seat 0 plays White. */
    val whiteFirst: List<SeatColour> = listOf(SeatColour.WHITE, SeatColour.BLACK)

    /** Checkers: Black moves first, seat 0. */
    val blackFirst: List<SeatColour> = listOf(SeatColour.BLACK, SeatColour.WHITE)
}

private fun List<SeatColour>.cycled(index: Int): SeatColour = this[((index % size) + size) % size]

/** The colour of seat [seat] in the standard palette (seats count from 0). */
fun seatColour(seat: Int): SeatColour = SeatPalette.standard.cycled(seat)

/** The colour of team [team] in the standard palette (teams count from 0). */
fun teamColour(team: Int): SeatColour = SeatPalette.standard.cycled(team)

/** The colour of Katan seat [seat]. */
fun catanSeatColour(seat: Int): SeatColour = SeatPalette.catan.cycled(seat)

/**
 * The colour that names a seat in [gameId]. [team] is the seat's side;
 * a game that is played alone puts every seat on its own team, so this is the
 * seat colour there too and partners share a colour in the partnership games.
 */
fun seatColourFor(gameId: String, seat: Int, team: Int = seat): SeatColour = when (gameId) {
    GameCatalog.CATAN -> catanSeatColour(seat)
    GameCatalog.CHESS, GameCatalog.MORRIS, GameCatalog.BACKGAMMON -> SeatPalette.whiteFirst.cycled(seat)
    GameCatalog.CHECKERS -> SeatPalette.blackFirst.cycled(seat)
    else -> teamColour(team)
}

/** The name a seat gets when nobody has typed one: its colour, in the app language. */
fun defaultSeatName(gameId: String, seat: Int, team: Int = seat): String =
    seatColourFor(gameId, seat, team).label()

private val OLD_DEFAULT_NAME = Regex(
    "^(computer|ordenador|ordinateur|computador|player|jugador|joueur|jogador|seat|asiento|place|lugar|bot)\\s+\\d+$",
    RegexOption.IGNORE_CASE,
)

/**
 * True for a name nobody typed: blank, or one of the numbered defaults older
 * versions stored ("Computer 2", "Player 1", "Seat 3", in any of the four
 * languages). Saved games and lobbies keep those names; the screens show the
 * seat's colour instead.
 */
fun isUnnamedSeat(name: String): Boolean = name.isBlank() || OLD_DEFAULT_NAME.matches(name.trim())

/** The text for a seat's name: what was typed, or its colour when nothing was. */
fun seatDisplayName(name: String, colour: SeatColour): String =
    if (isUnnamedSeat(name)) colour.label() else name.trim()

private val TEAM_REF = Regex("\\b([Tt])eam (\\d+)\\b")
private val SEAT_REF = Regex("\\b[Ss]eat (\\d+)\\b")
private val SHORT_SEAT_REF = Regex("\\bS(\\d+)(?= -?\\d)")

/**
 * Rewrites the "Seat 2" and "Team 1" that rules code writes into the English
 * game log and result summaries so they read "Red" and "Blue team". Done where
 * the line is shown, so the saved state, the AI (which reads some log lines) and
 * old saved games all keep their original text. [teamOf] maps a seat to its team
 * for the partnership games; leave it for games where every seat plays alone.
 */
fun colourLogLine(line: String, gameId: String, teamOf: (Int) -> Int = { it }): String {
    if (line.isEmpty()) return line
    fun seatName(raw: String): String {
        val seat = raw.toIntOrNull() ?: return raw
        return seatColourFor(gameId, seat, teamOf(seat)).english
    }
    var out = TEAM_REF.replace(line) { m ->
        val team = m.groupValues[2].toIntOrNull() ?: return@replace m.value
        val phrase = teamColour(team).englishTeam
        if (m.groupValues[1] == "T") phrase else phrase.replaceFirstChar { it.lowercase() }
    }
    out = SEAT_REF.replace(out) { seatName(it.groupValues[1]) }
    out = SHORT_SEAT_REF.replace(out) { seatName(it.groupValues[1]) }
    return out
}
