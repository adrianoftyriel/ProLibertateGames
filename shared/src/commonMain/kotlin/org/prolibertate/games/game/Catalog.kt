package org.prolibertate.games.game

import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.StringKey

import org.prolibertate.games.i18n.AppText

/**
 * The menus the main screen is built from.
 *
 * A tree rather than a list, because "trick-taking" is a kind of card game
 * rather than a rival to it. [parent] is read from a `when` rather than passed
 * to the constructor: an enum entry cannot refer to another entry while the
 * class is still initialising, and a lookup afterwards is free.
 */
enum class GameMenu(val labelRes: StringKey, val blurbRes: StringKey) {
    SOLITAIRE(Str.catalog_menu_solitaire, Str.catalog_menu_solitaire_blurb),
    TRICK_TAKING(Str.catalog_menu_trick_taking, Str.catalog_menu_trick_taking_blurb),
    CARDS(Str.catalog_menu_cards, Str.catalog_menu_cards_blurb),
    BOARD(Str.catalog_menu_board, Str.catalog_menu_board_blurb),
    ;

    /** The section's name in the current language. */
    val label: String get() = AppText.get(labelRes)

    /** One line saying what the section holds, in the current language. */
    val blurb: String get() = AppText.get(blurbRes)

    val parent: GameMenu? get() = when (this) {
        TRICK_TAKING -> CARDS
        else -> null
    }

    val children: List<GameMenu> get() = entries.filter { it.parent == this }

    val isTopLevel: Boolean get() = parent == null
}

data class GameDescriptor(
    val id: String,
    val titleRes: StringKey,
    /**
     * Every menu this game could belong to. Klondike really is both a patience
     * and a card game, and Euchre really is both a card game and a trick-taking
     * one, so this stays a set: it is what the game *is*.
     *
     * Where it is *listed* is [home], which is only ever one place.
     */
    val menus: Set<GameMenu>,
    val minPlayers: Int,
    val maxPlayers: Int,
    /** True when players are grouped into partnerships rather than playing solo. */
    val teamBased: Boolean,
    val blurbRes: StringKey,
    val available: Boolean,
    /**
     * Playable on a dev build while still hidden from production.
     *
     * [available] is the release gate: it is what a production build lists and
     * lets people open. A game that has an engine and a screen but has not yet
     * been verified on real devices sets this instead, so it can be played and
     * tested from the dev channel without being offered to everyone. Flip
     * [available] on (and this off) once it has been verified.
     */
    val devPreview: Boolean = false,
) {
    /** The game's name in the current language. */
    val title: String get() = AppText.get(titleRes)

    /** A line or two about the game, in the current language. */
    val blurb: String get() = AppText.get(blurbRes)

    /** Whether the menu should let this game be opened in the given kind of build. */
    fun playableIn(devBuild: Boolean): Boolean = available || (devBuild && devPreview)

    /**
     * The one menu this game is listed under.
     *
     * The first of its menus in [GameMenu] declaration order, which is the
     * priority: solitaire first, then trick-taking, then the rest of the card
     * games, then board games. So a patience is filed under Solitaire rather
     * than repeated under Card Games, and Euchre under Trick-taking rather than
     * in both places above it.
     *
     * Listing a game twice made every section a partial duplicate of another,
     * and a menu that repeats itself is harder to scan than a longer one that
     * does not.
     */
    val home: GameMenu get() = GameMenu.entries.first { menus.contains(it) }
}

/**
 * The catalogue the menus are built from.
 *
 * Every game the app intends to ship appears here, whether or not its rules
 * engine exists yet. [GameDescriptor.available] is what the menu keys off to
 * decide between "play" and "coming soon", so adding a game is a matter of
 * flipping that flag once its engine and screen land.
 */
object GameCatalog {

    const val EUCHRE = "euchre"
    const val KAISER = "kaiser"
    const val PRESIDENT = "president"
    const val GOLF = "golf"
    const val WIZARD = "wizard"
    const val CRAZY_EIGHTS = "crazy8s"
    const val CORONATION = "coronation"
    const val CRIBBAGE = "cribbage"

    const val HEARTS = "hearts"
    const val PEG_SOLITAIRE = "pegsolitaire"

    const val YAHTZEE = "yahtzee"
    const val KLONDIKE = "klondike"
    const val FREECELL = "freecell"
    const val SPIDER = "spider"
    const val PYRAMID = "pyramid"
    const val SEQUENCE = "sequence"
    const val MASTERMIND = "mastermind"
    const val BACKGAMMON = "backgammon"
    const val CHESS = "chess"
    const val CHECKERS = "checkers"
    const val TAYU = "tayu"
    const val MORRIS = "morris"
    const val PIRATES = "pirates"
    const val MEOWDOKU = "meowdoku"

    /**
     * The island game the collection is named for. Listed under Board Games
     * and marked *Coming soon*; the engine and its screen land with the game
     * task, and `available` flips on once two-device play is verified.
     */
    const val CATAN = "catan"
    const val STARFARERS = "starfarers"

    val all: List<GameDescriptor> = listOf(
        GameDescriptor(
            id = EUCHRE,
            titleRes = Str.catalog_euchre_title,
            menus = setOf(GameMenu.CARDS, GameMenu.TRICK_TAKING),
            minPlayers = 4,
            maxPlayers = 4,
            teamBased = true,
            blurbRes = Str.catalog_euchre_blurb,
            available = true,
        ),
        GameDescriptor(
            id = KAISER,
            titleRes = Str.catalog_kaiser_title,
            menus = setOf(GameMenu.CARDS, GameMenu.TRICK_TAKING),
            minPlayers = 4,
            maxPlayers = 4,
            teamBased = true,
            blurbRes = Str.catalog_kaiser_blurb,
            available = true,
        ),
        GameDescriptor(
            id = PRESIDENT,
            titleRes = Str.catalog_president_title,
            menus = setOf(GameMenu.CARDS),
            minPlayers = 3,
            maxPlayers = 7,
            teamBased = false,
            blurbRes = Str.catalog_president_blurb,
            available = true,
        ),
        GameDescriptor(
            id = GOLF,
            titleRes = Str.catalog_golf_title,
            menus = setOf(GameMenu.CARDS),
            minPlayers = 2,
            maxPlayers = 6,
            teamBased = false,
            blurbRes = Str.catalog_golf_blurb,
            available = true,
        ),
        GameDescriptor(
            id = WIZARD,
            titleRes = Str.catalog_wizard_title,
            menus = setOf(GameMenu.CARDS, GameMenu.TRICK_TAKING),
            minPlayers = 3,
            maxPlayers = 6,
            teamBased = false,
            blurbRes = Str.catalog_wizard_blurb,
            available = true,
        ),
        GameDescriptor(
            id = CRAZY_EIGHTS,
            titleRes = Str.catalog_crazy8s_title,
            menus = setOf(GameMenu.CARDS),
            minPlayers = 2,
            maxPlayers = 6,
            teamBased = false,
            blurbRes = Str.catalog_crazy8s_blurb,
            available = true,
        ),
        GameDescriptor(
            id = CORONATION,
            titleRes = Str.catalog_coronation_title,
            menus = setOf(GameMenu.CARDS),
            minPlayers = 2,
            maxPlayers = 7,
            teamBased = false,
            blurbRes = Str.catalog_coronation_blurb,
            available = true,
        ),
        GameDescriptor(
            id = CRIBBAGE,
            titleRes = Str.catalog_cribbage_title,
            menus = setOf(GameMenu.CARDS),
            minPlayers = 2,
            maxPlayers = 4,
            // Only at four, where the two pairs share a board between them.
            teamBased = true,
            blurbRes = Str.catalog_cribbage_blurb,
            available = true,
        ),
        GameDescriptor(
            id = HEARTS,
            titleRes = Str.catalog_hearts_title,
            menus = setOf(GameMenu.CARDS, GameMenu.TRICK_TAKING),
            minPlayers = 4,
            maxPlayers = 4,
            teamBased = false,
            blurbRes = Str.catalog_hearts_blurb,
            available = true,
        ),
        GameDescriptor(
            id = KLONDIKE,
            titleRes = Str.catalog_klondike_title,
            menus = setOf(GameMenu.SOLITAIRE, GameMenu.CARDS),
            minPlayers = 1,
            maxPlayers = 1,
            teamBased = false,
            blurbRes = Str.catalog_klondike_blurb,
            available = true,
        ),
        GameDescriptor(
            id = FREECELL,
            titleRes = Str.catalog_freecell_title,
            menus = setOf(GameMenu.SOLITAIRE, GameMenu.CARDS),
            minPlayers = 1,
            maxPlayers = 1,
            teamBased = false,
            blurbRes = Str.catalog_freecell_blurb,
            available = true,
        ),
        GameDescriptor(
            id = SPIDER,
            titleRes = Str.catalog_spider_title,
            menus = setOf(GameMenu.SOLITAIRE, GameMenu.CARDS),
            minPlayers = 1,
            maxPlayers = 1,
            teamBased = false,
            blurbRes = Str.catalog_spider_blurb,
            available = true,
        ),
        GameDescriptor(
            id = PYRAMID,
            titleRes = Str.catalog_pyramid_title,
            menus = setOf(GameMenu.SOLITAIRE, GameMenu.CARDS),
            minPlayers = 1,
            maxPlayers = 1,
            teamBased = false,
            blurbRes = Str.catalog_pyramid_blurb,
            available = true,
        ),
        GameDescriptor(
            id = SEQUENCE,
            // Played with two packs, but a board game to anyone who owns it,
            // and cards outrank board in the priority — so listing it as both
            // would quietly file it away from where people look for it.
            titleRes = Str.catalog_sequence_title,
            menus = setOf(GameMenu.BOARD),
            minPlayers = 2,
            maxPlayers = 12,
            teamBased = true,
            blurbRes = Str.catalog_sequence_blurb,
            available = true,
        ),
        GameDescriptor(
            id = MASTERMIND,
            titleRes = Str.catalog_mastermind_title,
            menus = setOf(GameMenu.BOARD),
            minPlayers = 2,
            maxPlayers = 2,
            teamBased = false,
            blurbRes = Str.catalog_mastermind_blurb,
            available = true,
        ),
        GameDescriptor(
            id = BACKGAMMON,
            titleRes = Str.catalog_backgammon_title,
            menus = setOf(GameMenu.BOARD),
            minPlayers = 2,
            maxPlayers = 2,
            teamBased = false,
            blurbRes = Str.catalog_backgammon_blurb,
            available = true,
        ),
        GameDescriptor(
            id = CHESS,
            titleRes = Str.catalog_chess_title,
            menus = setOf(GameMenu.BOARD),
            minPlayers = 2,
            maxPlayers = 2,
            teamBased = false,
            blurbRes = Str.catalog_chess_blurb,
            available = true,
        ),
        GameDescriptor(
            id = CHECKERS,
            titleRes = Str.catalog_checkers_title,
            menus = setOf(GameMenu.BOARD),
            minPlayers = 2,
            maxPlayers = 2,
            teamBased = false,
            blurbRes = Str.catalog_checkers_blurb,
            available = true,
        ),
        GameDescriptor(
            id = MORRIS,
            titleRes = Str.catalog_morris_title,
            menus = setOf(GameMenu.BOARD),
            minPlayers = 2,
            maxPlayers = 2,
            teamBased = false,
            blurbRes = Str.catalog_morris_blurb,
            available = true,
        ),
        GameDescriptor(
            id = PEG_SOLITAIRE,
            titleRes = Str.catalog_pegsolitaire_title,
            menus = setOf(GameMenu.SOLITAIRE, GameMenu.BOARD),
            // The first game here played alone. Everything downstream reads the
            // seat count from these two numbers, so one seat is all it takes.
            minPlayers = 1,
            maxPlayers = 1,
            teamBased = false,
            blurbRes = Str.catalog_pegsolitaire_blurb,
            available = true,
        ),
        GameDescriptor(
            id = YAHTZEE,
            titleRes = Str.catalog_yahtzee_title,
            menus = setOf(GameMenu.BOARD),
            minPlayers = 1,
            maxPlayers = 6,
            teamBased = false,
            blurbRes = Str.catalog_yahtzee_blurb,
            available = true,
        ),
        GameDescriptor(
            id = PIRATES,
            titleRes = Str.catalog_pirates_title,
            menus = setOf(GameMenu.BOARD),
            minPlayers = 2,
            maxPlayers = 2,
            teamBased = false,
            blurbRes = Str.catalog_pirates_blurb,
            available = true,
        ),
        GameDescriptor(
            id = TAYU,
            titleRes = Str.catalog_tayu_title,
            menus = setOf(GameMenu.BOARD),
            minPlayers = 2,
            maxPlayers = 4,
            // Two play solo, four play in partnerships across the two axes.
            teamBased = true,
            blurbRes = Str.catalog_tayu_blurb,
            available = true,
        ),
        GameDescriptor(
            id = CATAN,
            titleRes = Str.catalog_catan_title,
            menus = setOf(GameMenu.BOARD),
            minPlayers = 3,
            maxPlayers = 4,
            teamBased = false,
            blurbRes = Str.catalog_catan_blurb,
            available = true,
        ),
        GameDescriptor(
            id = STARFARERS,
            titleRes = Str.catalog_starfarers_title,
            menus = setOf(GameMenu.BOARD),
            minPlayers = 3,
            maxPlayers = 4,
            teamBased = false,
            blurbRes = Str.catalog_starfarers_blurb,
            available = true,
        ),
        GameDescriptor(
            id = MEOWDOKU,
            titleRes = Str.catalog_meowdoku_title,
            menus = setOf(GameMenu.BOARD, GameMenu.SOLITAIRE),
            minPlayers = 1,
            maxPlayers = 1,
            teamBased = false,
            blurbRes = Str.catalog_meowdoku_blurb,
            available = true,
        ),
    )

    fun byId(id: String): GameDescriptor? = all.firstOrNull { it.id == id }

    /**
     * Games in a category.
     *
     * [includeComingSoon] is what separates the two update channels: a dev
     * build lists everything, including the games that are still only entries
     * in this table, so the roadmap is visible while working on it. A
     * production build lists only what can actually be played, so nobody
     * downloads a release and taps into a dead end.
     */
    fun inMenu(
        menu: GameMenu,
        includeComingSoon: Boolean = true,
    ): List<GameDescriptor> = all.filter {
        it.home == menu && (includeComingSoon || it.available)
    }

    /**
     * Whether a menu is worth showing at all.
     *
     * A section with nothing in it and no populated child under it is a heading
     * over an empty room, which is what a production build would get if every
     * game in a menu were still unfinished.
     */
    fun hasAnything(menu: GameMenu, includeComingSoon: Boolean = true): Boolean =
        inMenu(menu, includeComingSoon).isNotEmpty() ||
            menu.children.any { inMenu(it, includeComingSoon).isNotEmpty() }

    /** Everything currently playable, whatever menu it is under. */
    val playable: List<GameDescriptor> get() = all.filter { it.available }
}
