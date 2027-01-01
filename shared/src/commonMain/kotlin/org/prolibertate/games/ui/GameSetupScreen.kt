package org.prolibertate.games.ui

import org.prolibertate.games.game.engine.defaultSeatName
import org.prolibertate.games.resources.*
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.Plr
import org.prolibertate.games.i18n.StringKey

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.painterResource
import org.prolibertate.games.i18n.pluralStringResource
import org.prolibertate.games.i18n.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.prolibertate.games.ui.theme.IconBadge
import org.prolibertate.games.ui.theme.iconRes
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.GameDescriptor
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.SavedMatch
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.game.backgammon.BackgammonOptions
import org.prolibertate.games.game.checkers.CheckersOptions
import org.prolibertate.games.game.chess.ChessOptions
import org.prolibertate.games.game.coronation.CoronationOptions
import org.prolibertate.games.game.crazyeights.CrazyEightsOptions
import org.prolibertate.games.game.cribbage.CribbageOptions
import org.prolibertate.games.game.euchre.EuchreOptions
import org.prolibertate.games.game.golf.GolfOptions
import org.prolibertate.games.game.hearts.HeartsOptions
import org.prolibertate.games.game.klondike.KlondikeOptions
import org.prolibertate.games.game.freecell.FreeCellOptions
import org.prolibertate.games.game.pyramid.PyramidOptions
import org.prolibertate.games.game.spider.SpiderOptions
import org.prolibertate.games.game.yahtzee.YahtzeeOptions
import org.prolibertate.games.game.meowdoku.MeowdokuGenerator
import org.prolibertate.games.game.meowdoku.MeowdokuOptions
import org.prolibertate.games.game.pegsolitaire.PegBoard
import org.prolibertate.games.game.pegsolitaire.PegGoal
import org.prolibertate.games.game.pegsolitaire.PegSolitaireOptions
import org.prolibertate.games.game.kaiser.KaiserOptions
import org.prolibertate.games.game.mastermind.MastermindOptions
import org.prolibertate.games.game.morris.MorrisOptions
import org.prolibertate.games.game.pirates.PiratesOptions
import org.prolibertate.games.game.president.PresidentOptions
import org.prolibertate.games.game.catan.CatanOptions
import org.prolibertate.games.game.catan.CatanExpansion
import org.prolibertate.games.game.catan.SeaScenario
import org.prolibertate.games.game.catan.BaseScenario
import org.prolibertate.games.game.catan.TbScenario
import org.prolibertate.games.game.catan.TbVariant
import org.prolibertate.games.ui.game.catan.CatanRulesDialog
import org.prolibertate.games.game.starfarers.StarfarersOptions
import org.prolibertate.games.ui.game.starfarers.StarfarersRulesDialog
import org.prolibertate.games.game.sequence.SequenceOptions
import org.prolibertate.games.game.tayu.TayuLevel
import org.prolibertate.games.game.tayu.TayuOptions
import org.prolibertate.games.game.tayu.TayuTiles
import org.prolibertate.games.game.wizard.WizardOptions
import org.prolibertate.games.platform.currentTimeMillis

private val setupJson = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
}

/**
 * Choose who is playing and which house rules apply.
 *
 * Rule variations are per game and live here rather than in a global settings
 * screen, because they change what the engine does rather than how it looks.
 */
@Composable
fun GameSetupScreen(
    descriptor: GameDescriptor,
    playerName: String,
    onBack: () -> Unit,
    onPlayOffline: (TableConfig, Int) -> Unit,
    onHostOnline: (String, AiDifficulty) -> Unit,
    /** A game of this kind left half-played, if there is one. */
    saved: SavedMatch? = null,
    onResume: (SavedMatch) -> Unit = {},
    onDiscardSaved: () -> Unit = {},
) {
    var euchre by remember { mutableStateOf(EuchreOptions()) }
    var sequence by remember { mutableStateOf(SequenceOptions()) }
    var president by remember { mutableStateOf(PresidentOptions()) }
    var golf by remember { mutableStateOf(GolfOptions()) }
    var kaiser by remember { mutableStateOf(KaiserOptions()) }
    var crazyEights by remember { mutableStateOf(CrazyEightsOptions()) }
    var coronation by remember { mutableStateOf(CoronationOptions()) }
    var cribbage by remember { mutableStateOf(CribbageOptions()) }
    var wizard by remember { mutableStateOf(WizardOptions()) }
    var chess by remember { mutableStateOf(ChessOptions()) }
    var tayu by remember { mutableStateOf(TayuOptions()) }
    var morris by remember { mutableStateOf(MorrisOptions()) }
    var checkers by remember { mutableStateOf(CheckersOptions()) }
    var backgammon by remember { mutableStateOf(BackgammonOptions()) }
    var mastermind by remember { mutableStateOf(MastermindOptions()) }
    var pirates by remember { mutableStateOf(PiratesOptions()) }
    var hearts by remember { mutableStateOf(HeartsOptions()) }
    var pegs by remember { mutableStateOf(PegSolitaireOptions()) }
    var meowdoku by remember { mutableStateOf(MeowdokuOptions()) }
    var yahtzee by remember { mutableStateOf(YahtzeeOptions()) }
    var klondike by remember { mutableStateOf(KlondikeOptions()) }
    var freecell by remember { mutableStateOf(FreeCellOptions()) }
    var spider by remember { mutableStateOf(SpiderOptions()) }
    var pyramid by remember { mutableStateOf(PyramidOptions()) }
    var catan by remember { mutableStateOf(CatanOptions()) }
    var starfarers by remember { mutableStateOf(StarfarersOptions()) }
    // Not an engine option: which seat the local player takes. Seat 0 is
    // always White, so choosing Black means sitting in seat 1.
    var playWhite by remember { mutableStateOf(true) }
    // Pirates and Bulgars is not symmetrical, so which side you take is the
    // first thing about the game rather than a detail of it.
    var playPirates by remember { mutableStateOf(false) }
    var aiDifficulty by remember { mutableStateOf(AiDifficulty.MEDIUM) }

    val optionsJson = when (descriptor.id) {
        GameCatalog.EUCHRE -> setupJson.encodeToString(euchre)
        GameCatalog.SEQUENCE -> setupJson.encodeToString(sequence)
        GameCatalog.PRESIDENT -> setupJson.encodeToString(president)
        GameCatalog.GOLF -> setupJson.encodeToString(golf)
        GameCatalog.KAISER -> setupJson.encodeToString(kaiser)
        GameCatalog.CRAZY_EIGHTS -> setupJson.encodeToString(crazyEights)
        GameCatalog.CORONATION -> setupJson.encodeToString(coronation)
        GameCatalog.CRIBBAGE -> setupJson.encodeToString(cribbage)
        GameCatalog.WIZARD -> setupJson.encodeToString(wizard)
        GameCatalog.CHESS -> setupJson.encodeToString(chess)
        GameCatalog.TAYU -> setupJson.encodeToString(tayu)
        GameCatalog.MORRIS -> setupJson.encodeToString(morris)
        GameCatalog.CHECKERS -> setupJson.encodeToString(checkers)
        GameCatalog.BACKGAMMON -> setupJson.encodeToString(backgammon)
        GameCatalog.MASTERMIND -> setupJson.encodeToString(mastermind)
        GameCatalog.PIRATES -> setupJson.encodeToString(pirates)
        GameCatalog.HEARTS -> setupJson.encodeToString(hearts)
        GameCatalog.PEG_SOLITAIRE -> setupJson.encodeToString(pegs)
        GameCatalog.MEOWDOKU -> setupJson.encodeToString(meowdoku)
        GameCatalog.YAHTZEE -> setupJson.encodeToString(yahtzee)
        GameCatalog.KLONDIKE -> setupJson.encodeToString(klondike)
        GameCatalog.FREECELL -> setupJson.encodeToString(freecell)
        GameCatalog.SPIDER -> setupJson.encodeToString(spider)
        GameCatalog.PYRAMID -> setupJson.encodeToString(pyramid)
        GameCatalog.CATAN -> setupJson.encodeToString(catan)
        GameCatalog.STARFARERS -> setupJson.encodeToString(starfarers)
        else -> "{}"
    }
    val seatCount = seatCountFor(descriptor.id, optionsJson)

    ScreenScaffold(title = descriptor.title, onBack = onBack) { modifier ->
        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconBadge(
                    iconRes = descriptor.iconRes(),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    size = 48.dp,
                    iconSize = 26.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = descriptor.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = descriptor.blurb,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (saved != null) {
                SavedGameBanner(saved, onResume = { onResume(saved) }, onDiscard = onDiscardSaved)
            }

            HorizontalDivider()
            Text(stringResource(Str.setup_house_rules), fontWeight = FontWeight.Bold)

            when (descriptor.id) {
                GameCatalog.EUCHRE -> EuchreOptionsEditor(euchre) { euchre = it }
                GameCatalog.SEQUENCE -> SequenceOptionsEditor(sequence) { sequence = it }
                GameCatalog.PRESIDENT -> PresidentOptionsEditor(president) { president = it }
                GameCatalog.GOLF -> GolfOptionsEditor(golf) { golf = it }
                GameCatalog.KAISER -> KaiserOptionsEditor(kaiser) { kaiser = it }
                GameCatalog.CRAZY_EIGHTS -> CrazyEightsOptionsEditor(crazyEights) {
                    crazyEights = it
                }

                GameCatalog.CORONATION -> CoronationOptionsEditor(coronation) { coronation = it }

                GameCatalog.CRIBBAGE -> CribbageOptionsEditor(cribbage) { cribbage = it }

                GameCatalog.WIZARD -> WizardOptionsEditor(wizard) { wizard = it }
                GameCatalog.CHESS -> ChessOptionsEditor(
                    options = chess,
                    playWhite = playWhite,
                    onChange = { chess = it },
                    onColour = { playWhite = it },
                )

                GameCatalog.TAYU -> TayuOptionsEditor(tayu) { tayu = it }

                GameCatalog.MORRIS -> MorrisOptionsEditor(morris) { morris = it }

                GameCatalog.CHECKERS -> CheckersOptionsEditor(checkers) { checkers = it }

                GameCatalog.BACKGAMMON -> BackgammonOptionsEditor(backgammon) { backgammon = it }

                GameCatalog.MASTERMIND -> MastermindOptionsEditor(mastermind) { mastermind = it }

                GameCatalog.PIRATES -> PiratesOptionsEditor(
                    options = pirates,
                    playPirates = playPirates,
                    onChange = { pirates = it },
                    onSide = { playPirates = it },
                )

                GameCatalog.HEARTS -> HeartsOptionsEditor(hearts) { hearts = it }

                GameCatalog.PEG_SOLITAIRE -> PegSolitaireOptionsEditor(pegs) { pegs = it }

                GameCatalog.MEOWDOKU -> MeowdokuOptionsEditor(meowdoku) { meowdoku = it }

                GameCatalog.YAHTZEE -> YahtzeeOptionsEditor(yahtzee) { yahtzee = it }

                GameCatalog.KLONDIKE -> KlondikeOptionsEditor(klondike) { klondike = it }

                GameCatalog.FREECELL -> FreeCellOptionsEditor(freecell) { freecell = it }

                GameCatalog.SPIDER -> SpiderOptionsEditor(spider) { spider = it }

                GameCatalog.PYRAMID -> PyramidOptionsEditor(pyramid) { pyramid = it }

                GameCatalog.CATAN -> CatanOptionsEditor(catan) { catan = it }

                GameCatalog.STARFARERS -> StarfarersOptionsEditor(starfarers) { starfarers = it }

                else -> Text(stringResource(Str.setup_no_options))
            }

            HorizontalDivider()
            // A one-seat game has nobody to play against and no seat anyone
            // could join, so it is offered as itself rather than as a table
            // with every other chair filled by the computer.
            val solo = seatCount == 1
            Text(
                stringResource(if (solo) Str.setup_on_your_own else Str.setup_opponents),
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(if (solo) Str.setup_solo_note else Str.setup_table_note),
                style = MaterialTheme.typography.bodySmall,
            )

            if (!solo) {
                ChipRow(
                    label = stringResource(Str.setup_computer_difficulty),
                    values = AiDifficulty.entries.toList(),
                    selected = aiDifficulty,
                    display = { stringResource(it.labelRes) },
                    onSelect = { aiDifficulty = it },
                )
                if (aiDifficulty == AiDifficulty.MIXED) {
                    Text(
                        stringResource(Str.setup_mixed_note),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            // Two games let the local player pick a seat rather than always
            // taking the first one: chess by colour, and Pirates and Bulgars by
            // which side of a very lopsided fight they fancy.
            val localSeat = when {
                descriptor.id == GameCatalog.CHESS && !playWhite -> 1
                descriptor.id == GameCatalog.PIRATES && playPirates -> 1
                else -> 0
            }
            if (saved != null) {
                Text(
                    stringResource(Str.setup_replaces_saved),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            PrimaryAction(
                text = stringResource(if (solo) Str.setup_play else Str.setup_play_computer),
                iconRes = Res.drawable.ic_ui_play,
            ) {
                onPlayOffline(
                    offlineConfig(descriptor.id, optionsJson, seatCount, playerName, localSeat, aiDifficulty),
                    localSeat,
                )
            }
            if (!solo) {
                OutlinedButton(
                    onClick = { onHostOnline(optionsJson, aiDifficulty) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_ui_wifi),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(Str.setup_host))
                }
            }
        }
    }
}

/** [localSeat] is the person at this device; every other seat starts as AI. */
private fun offlineConfig(
    gameId: String,
    optionsJson: String,
    seatCount: Int,
    playerName: String,
    localSeat: Int = 0,
    aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
): TableConfig = TableConfig(
    gameId = gameId,
    seats = (0 until seatCount).map { seat ->
        val team = teamForSeat(gameId, seat, seatCount)
        PlayerSlot(
            seat = seat,
            name = if (seat == localSeat) playerName else defaultSeatName(gameId, seat, team),
            kind = if (seat == localSeat) PlayerKind.HUMAN_LOCAL else PlayerKind.AI,
            team = team,
        )
    },
    optionsJson = optionsJson,
    // Seeded from the clock so consecutive games are not identical.
    seed = currentTimeMillis(),
    aiDifficulty = aiDifficulty,
)

/**
 * How many seats a table needs, read back out of the options the host chose.
 *
 * The lobby only carries the options as JSON, so this is the one place that
 * knows a six-handed Wizard game needs six seats rather than the catalogue's
 * minimum — seat the wrong number and the rules engine rejects the table.
 */
fun seatCountFor(gameId: String, optionsJson: String): Int {
    val fallback = GameCatalog.byId(gameId)?.minPlayers ?: 2
    return runCatching {
        when (gameId) {
            GameCatalog.EUCHRE, GameCatalog.KAISER -> 4
            GameCatalog.SEQUENCE ->
                setupJson.decodeFromString<SequenceOptions>(optionsJson).playerCount

            GameCatalog.PRESIDENT ->
                setupJson.decodeFromString<PresidentOptions>(optionsJson).playerCount

            GameCatalog.GOLF ->
                setupJson.decodeFromString<GolfOptions>(optionsJson).playerCount

            GameCatalog.CRAZY_EIGHTS ->
                setupJson.decodeFromString<CrazyEightsOptions>(optionsJson).playerCount

            GameCatalog.CORONATION ->
                setupJson.decodeFromString<CoronationOptions>(optionsJson).playerCount

            GameCatalog.CRIBBAGE ->
                setupJson.decodeFromString<CribbageOptions>(optionsJson).playerCount

            GameCatalog.WIZARD ->
                setupJson.decodeFromString<WizardOptions>(optionsJson).playerCount

            GameCatalog.CHESS, GameCatalog.MORRIS, GameCatalog.CHECKERS,
            GameCatalog.BACKGAMMON, GameCatalog.MASTERMIND, GameCatalog.PIRATES -> 2

            GameCatalog.YAHTZEE ->
                setupJson.decodeFromString<YahtzeeOptions>(optionsJson).playerCount

            GameCatalog.TAYU ->
                setupJson.decodeFromString<TayuOptions>(optionsJson).playerCount

            GameCatalog.CATAN ->
                setupJson.decodeFromString<CatanOptions>(optionsJson).playerCount

            GameCatalog.STARFARERS ->
                setupJson.decodeFromString<StarfarersOptions>(optionsJson).playerCount

            else -> fallback
        }
    }.getOrDefault(fallback)
}

/**
 * Which side a seat is on.
 *
 * [seatCount] is here for the games that are only a partnership game at some
 * table sizes: cribbage seats two, three or four, and only the four-handed game
 * is played in pairs — reading `seat % 2` at a table of three would put the
 * first and third players on the same side, which is not a game anybody plays.
 */
fun teamForSeat(gameId: String, seat: Int, seatCount: Int): Int = when (gameId) {
    // Partners sit opposite each other. In Ta Yü that is also which pair of
    // edges you are running your rivers to: even seats north and south, odd
    // seats east and west.
    GameCatalog.EUCHRE, GameCatalog.KAISER, GameCatalog.SEQUENCE, GameCatalog.TAYU -> seat % 2
    GameCatalog.CRIBBAGE -> if (seatCount == 4) seat % 2 else seat
    // Everyone else plays for themselves.
    else -> seat
}

/** The targets the setup screen offers for a Katan game with [expansions] on. */
internal fun catanPointsChoices(
    expansions: Set<CatanExpansion>,
    tbScenario: TbScenario = TbScenario.FISHERMEN,
): List<Int> = when {
    // Both C&K and Seafarers: long game.
    CatanExpansion.CITIES_AND_KNIGHTS in expansions && CatanExpansion.SEAFARERS in expansions -> listOf(10, 12, 14, 16)
    // Seafarers adds two points for each new island, so the target is higher.
    CatanExpansion.SEAFARERS in expansions -> listOf(8, 10, 12, 14)
    // Cities & Knights is played to thirteen, which is also why it runs longer.
    CatanExpansion.CITIES_AND_KNIGHTS in expansions -> listOf(8, 10, 13, 15)
    // Traders & Barbarians scenario targets.
    CatanExpansion.TRADERS_AND_BARBARIANS in expansions -> when (tbScenario) {
        TbScenario.CARAVANS, TbScenario.BARBARIAN_ATTACK -> listOf(8, 10, 12, 14)
        TbScenario.TRADERS_AND_BARBARIANS -> listOf(8, 10, 13, 15)
        else -> listOf(5, 8, 10, 12)
    }
    // Five is a short game for trying things out; ten is the published target.
    else -> listOf(5, 8, 10, 12)
}

/** The published target for a game with [expansions] on. */
internal fun catanDefaultPoints(
    expansions: Set<CatanExpansion>,
    tbScenario: TbScenario = TbScenario.FISHERMEN,
): Int = when {
    CatanExpansion.CITIES_AND_KNIGHTS in expansions && CatanExpansion.SEAFARERS in expansions -> 14
    CatanExpansion.SEAFARERS in expansions -> 12
    CatanExpansion.CITIES_AND_KNIGHTS in expansions -> 13
    CatanExpansion.TRADERS_AND_BARBARIANS in expansions -> tbScenario.defaultPoints
    else -> 10
}

/**
 * [options] with [expansion] switched on or off. The target moves to the new combination's own
 * default unless the one already chosen is on its menu too.
 */
internal fun catanToggleExpansion(options: CatanOptions, expansion: CatanExpansion, on: Boolean): CatanOptions {
    val expansions = if (on) options.expansions + expansion else options.expansions - expansion
    val twoPlayerNow = CatanExpansion.TRADERS_AND_BARBARIANS in expansions && TbVariant.TWO_PLAYER in options.tbVariants
    val nextPlayers = if (twoPlayerNow) 2 else if (options.playerCount == 2) 3 else options.playerCount
    val nextChoices = catanPointsChoices(expansions, options.tbScenario)
    val nextDefault = catanDefaultPoints(expansions, options.tbScenario)
    val oldDefault = catanDefaultPoints(options.expansions, options.tbScenario)
    return options.copy(
        playerCount = nextPlayers,
        expansions = expansions,
        pointsToWin = options.pointsToWin.takeIf { it in nextChoices && it != oldDefault } ?: nextDefault,
    )
}

private fun catanExpansionNameRes(expansion: CatanExpansion): StringKey = when (expansion) {
    CatanExpansion.CITIES_AND_KNIGHTS -> Str.setup_catan_ck
    CatanExpansion.SEAFARERS -> Str.setup_catan_seafarers
    CatanExpansion.TRADERS_AND_BARBARIANS -> Str.setup_catan_tb
}

private fun catanExpansionBlurbRes(expansion: CatanExpansion): StringKey = when (expansion) {
    CatanExpansion.CITIES_AND_KNIGHTS -> Str.setup_catan_ck_blurb
    CatanExpansion.SEAFARERS -> Str.setup_catan_seafarers_blurb
    CatanExpansion.TRADERS_AND_BARBARIANS -> Str.setup_catan_tb_blurb
}

@Composable
private fun tayuLevelName(level: TayuLevel): String = stringResource(
    when (level) {
        TayuLevel.GENTLE -> Str.setup_tayu_gentle
        TayuLevel.FULL -> Str.setup_tayu_full
    },
)

@Composable
private fun CatanOptionsEditor(options: CatanOptions, onChange: (CatanOptions) -> Unit) {
    var showRules by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CatanExpansion.entries.forEach { expansion ->
            ToggleRow(
                title = stringResource(catanExpansionNameRes(expansion)),
                subtitle = stringResource(catanExpansionBlurbRes(expansion)),
                checked = expansion in options.expansions,
                onChange = { onChange(catanToggleExpansion(options, expansion, it)) },
            )
        }
        if (options.tradersAndBarbarians) {
            if (!options.seafarers && !options.citiesAndKnights) {
                ChipRow(
                    label = stringResource(Str.setup_label_scenario),
                    values = TbScenario.entries,
                    selected = options.tbScenario,
                    display = { it.title },
                    onSelect = { sc ->
                        val choices = catanPointsChoices(options.expansions, sc)
                        val def = catanDefaultPoints(options.expansions, sc)
                        val oldDef = catanDefaultPoints(options.expansions, options.tbScenario)
                        onChange(
                            options.copy(
                                tbScenario = sc,
                                pointsToWin = options.pointsToWin.takeIf { it in choices && it != oldDef } ?: def,
                            ),
                        )
                    },
                )
                Text(options.tbScenario.blurb, style = MaterialTheme.typography.bodySmall)
            } else {
                Text(
                    stringResource(
                        Str.setup_catan_combined,
                        stringResource(if (options.seafarers) Str.setup_catan_seafarers else Str.setup_catan_ck),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TbVariant.entries.forEach { variant ->
                // Event Cards do not combine with Cities & Knights (which uses its own event die).
                if (variant == TbVariant.EVENT_CARDS && options.citiesAndKnights) return@forEach
                ToggleRow(
                    title = variant.title,
                    subtitle = variant.blurb,
                    checked = variant in options.tbVariants,
                    onChange = { checked ->
                        val nextVariants = if (checked) options.tbVariants + variant else options.tbVariants - variant
                        val twoP = TbVariant.TWO_PLAYER in nextVariants
                        val nextPlayers = if (twoP) 2 else if (options.playerCount == 2) 3 else options.playerCount
                        onChange(options.copy(tbVariants = nextVariants, playerCount = nextPlayers))
                    },
                )
            }
        }
        if (options.seafarers) {
            ChipRow(
                label = stringResource(Str.setup_label_map),
                values = SeaScenario.entries,
                selected = options.scenario,
                display = { it.title },
                onSelect = { onChange(options.copy(scenario = it)) },
            )
            Text(options.scenario.blurb, style = MaterialTheme.typography.bodySmall)
        } else if (!options.tradersAndBarbarians || options.tbScenario == TbScenario.NONE) {
            ChipRow(
                label = stringResource(Str.setup_label_island),
                values = BaseScenario.entries,
                selected = options.baseScenario,
                display = { it.title },
                onSelect = { onChange(options.copy(baseScenario = it)) },
            )
            Text(options.baseScenario.blurb, style = MaterialTheme.typography.bodySmall)
        }
        if (!options.twoPlayer) {
            ChipRow(
                label = stringResource(Str.setup_label_players),
                values = listOf(3, 4),
                selected = options.playerCount,
                display = { pluralStringResource(Plr.setup_n_players, it, it) },
                onSelect = { onChange(options.copy(playerCount = it)) },
            )
        }
        ChipRow(
            label = stringResource(Str.setup_label_game_to),
            values = catanPointsChoices(options.expansions, options.tbScenario),
            selected = options.pointsToWin,
            display = { pluralStringResource(Plr.setup_n_points, it, it) },
            onSelect = { onChange(options.copy(pointsToWin = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_catan_tutorial),
            subtitle = stringResource(Str.setup_catan_tutorial_sub),
            checked = options.tutorial,
            onChange = { onChange(options.copy(tutorial = it)) },
        )
        OutlinedButton(onClick = { showRules = true }) {
            Text(stringResource(Str.setup_catan_rules_ref))
        }
    }

    if (showRules) {
        CatanRulesDialog(activeOptions = options, onDismiss = { showRules = false })
    }
}

@Composable
private fun StarfarersOptionsEditor(
    options: StarfarersOptions,
    onChange: (StarfarersOptions) -> Unit,
) {
    var showRules by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_players),
            values = listOf(3, 4),
            selected = options.playerCount,
            display = { pluralStringResource(Plr.setup_n_players, it, it) },
            onSelect = { onChange(options.copy(playerCount = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_starfarers_vp_target),
            values = listOf(10, 12, 15),
            selected = options.pointsToWin,
            display = {
                stringResource(
                    when (it) {
                        10 -> Str.setup_starfarers_vp_10
                        12 -> Str.setup_starfarers_vp_12
                        else -> Str.setup_starfarers_vp_15
                    },
                )
            },
            onSelect = { onChange(options.copy(pointsToWin = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_starfarers_variable_board),
            subtitle = stringResource(Str.setup_starfarers_variable_board_sub),
            checked = options.variableBoard,
            onChange = { onChange(options.copy(variableBoard = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_starfarers_tutorial),
            subtitle = stringResource(Str.setup_starfarers_tutorial_sub),
            checked = options.tutorial,
            onChange = { onChange(options.copy(tutorial = it)) },
        )
        Text(
            text = stringResource(Str.setup_starfarers_note),
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(onClick = { showRules = true }) {
            Text(stringResource(Str.setup_starfarers_rules_ref))
        }
    }

    if (showRules) {
        StarfarersRulesDialog(activeOptions = options, onDismiss = { showRules = false })
    }
}

@Composable
private fun EuchreOptionsEditor(options: EuchreOptions, onChange: (EuchreOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_deck),
            values = listOf(24, 32),
            selected = options.deckSize,
            display = { pluralStringResource(Plr.setup_n_cards, it, it) },
            onSelect = { onChange(options.copy(deckSize = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_game_to),
            values = listOf(10, 11, 15),
            selected = options.pointsToWin,
            display = { pluralStringResource(Plr.setup_n_points, it, it) },
            onSelect = { onChange(options.copy(pointsToWin = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_stick_dealer),
            subtitle = stringResource(Str.setup_stick_dealer_sub),
            checked = options.stickTheDealer,
            onChange = { onChange(options.copy(stickTheDealer = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_going_alone),
            subtitle = stringResource(Str.setup_going_alone_sub),
            checked = options.allowGoingAlone,
            onChange = { onChange(options.copy(allowGoingAlone = it)) },
        )
    }
}

@Composable
private fun SequenceOptionsEditor(options: SequenceOptions, onChange: (SequenceOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_teams),
            values = listOf(2, 3),
            selected = options.teamCount,
            display = { pluralStringResource(Plr.setup_n_teams, it, it) },
            onSelect = { teams ->
                // Three teams race to a single sequence; two teams need two.
                onChange(options.copy(teamCount = teams, sequencesToWin = if (teams == 3) 1 else 2))
            },
        )
        ChipRow(
            label = stringResource(Str.setup_label_players_per_team),
            values = listOf(1, 2, 3, 4),
            selected = options.playersPerTeam,
            display = { "$it" },
            onSelect = { onChange(options.copy(playersPerTeam = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_sequences_to_win),
            values = listOf(1, 2, 3),
            selected = options.sequencesToWin,
            display = { "$it" },
            onSelect = { onChange(options.copy(sequencesToWin = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_dead_card),
            subtitle = stringResource(Str.setup_dead_card_sub),
            checked = options.deadCardExchange,
            onChange = { onChange(options.copy(deadCardExchange = it)) },
        )
        Text(
            text = pluralStringResource(Plr.setup_players_in_total, options.playerCount, options.playerCount),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun PresidentOptionsEditor(
    options: PresidentOptions,
    onChange: (PresidentOptions) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_players),
            values = listOf(3, 4, 5, 6, 7),
            selected = options.playerCount,
            display = { "$it" },
            onSelect = { onChange(options.copy(playerCount = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_rounds),
            values = listOf(3, 5, 7),
            selected = options.roundsToPlay,
            display = { "$it" },
            onSelect = { onChange(options.copy(roundsToPlay = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_twos_clear),
            subtitle = stringResource(Str.setup_twos_clear_sub),
            checked = options.twosClear,
            onChange = { onChange(options.copy(twosClear = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_four_bomb),
            subtitle = stringResource(Str.setup_four_bomb_sub),
            checked = options.fourOfAKindBomb,
            onChange = { onChange(options.copy(fourOfAKindBomb = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_card_exchange),
            subtitle = stringResource(Str.setup_card_exchange_sub),
            checked = options.cardExchange,
            onChange = { onChange(options.copy(cardExchange = it)) },
        )
    }
}

@Composable
private fun GolfOptionsEditor(options: GolfOptions, onChange: (GolfOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_players),
            values = listOf(2, 3, 4, 5, 6),
            selected = options.playerCount,
            display = { "$it" },
            onSelect = { onChange(options.copy(playerCount = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_cards_each),
            values = listOf(4, 6, 8, 9),
            selected = options.gridSize,
            display = { "$it" },
            onSelect = { size ->
                // Keep the opening reveals inside the new grid.
                onChange(
                    options.copy(
                        gridSize = size,
                        startingReveals = options.startingReveals.coerceAtMost(size),
                    )
                )
            },
        )
        ChipRow(
            label = stringResource(Str.setup_label_holes),
            values = listOf(3, 6, 9),
            selected = options.holes,
            display = { "$it" },
            onSelect = { onChange(options.copy(holes = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_seen_at_start),
            values = (0..options.gridSize).toList(),
            selected = options.startingReveals,
            display = { "$it" },
            onSelect = { onChange(options.copy(startingReveals = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_final_putt),
            subtitle = stringResource(Str.setup_final_putt_sub),
            checked = options.lineUpFinalPutt,
            onChange = { onChange(options.copy(lineUpFinalPutt = it)) },
        )
        Text(
            text = stringResource(
                if (options.gridSize == 9) Str.setup_golf_note_rows else Str.setup_golf_note,
                options.rows,
                options.cols,
            ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun KaiserOptionsEditor(options: KaiserOptions, onChange: (KaiserOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_lowest_bid),
            values = listOf(5, 6, 7, 8),
            selected = options.minimumBid,
            display = { "$it" },
            onSelect = { onChange(options.copy(minimumBid = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_game_to),
            values = listOf(32, 52, 62),
            selected = options.pointsToWin,
            display = { pluralStringResource(Plr.setup_n_points, it, it) },
            onSelect = { target ->
                // The floor moves with the target: a long game needs a long
                // rope before a team that keeps going down is written off.
                onChange(options.copy(pointsToWin = target, losingScore = -target))
            },
        )
        ToggleRow(
            title = stringResource(Str.setup_no_trump),
            subtitle = stringResource(Str.setup_no_trump_sub),
            checked = options.allowNoTrump,
            onChange = { onChange(options.copy(allowNoTrump = it)) },
        )
        Text(
            text = stringResource(Str.setup_kaiser_note),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun CrazyEightsOptionsEditor(
    options: CrazyEightsOptions,
    onChange: (CrazyEightsOptions) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_players),
            values = listOf(2, 3, 4, 5, 6),
            selected = options.playerCount,
            display = { "$it" },
            onSelect = { onChange(options.copy(playerCount = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_cards_each),
            values = listOf(0, 5, 7, 9),
            selected = options.startingHand,
            display = { if (it == 0) stringResource(Str.setup_standard) else "$it" },
            onSelect = { onChange(options.copy(startingHand = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_rounds),
            values = listOf(1, 3, 5),
            selected = options.roundsToPlay,
            display = { "$it" },
            onSelect = { onChange(options.copy(roundsToPlay = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_draw_until_play),
            subtitle = stringResource(Str.setup_draw_until_play_sub),
            checked = options.drawUntilPlayable,
            onChange = { onChange(options.copy(drawUntilPlayable = it)) },
        )
        Text(
            text = stringResource(Str.setup_crazy8_note),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun CoronationOptionsEditor(
    options: CoronationOptions,
    onChange: (CoronationOptions) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_players),
            values = listOf(2, 3, 4, 5, 6, 7),
            selected = options.playerCount,
            display = { "$it" },
            onSelect = { onChange(options.copy(playerCount = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_coronation_tiebreak),
            subtitle = stringResource(Str.setup_coronation_tiebreak_sub),
            checked = options.tieBreakerRound,
            onChange = { onChange(options.copy(tieBreakerRound = it)) },
        )
        Text(
            text = stringResource(Str.setup_coronation_note),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun CribbageOptionsEditor(options: CribbageOptions, onChange: (CribbageOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_players),
            values = listOf(2, 3, 4),
            selected = options.playerCount,
            display = { count ->
                when (count) {
                    2 -> stringResource(Str.setup_players_2)
                    3 -> stringResource(Str.setup_players_3_each)
                    else -> stringResource(Str.setup_players_4_partners)
                }
            },
            onSelect = { onChange(options.copy(playerCount = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_game_to),
            values = listOf(61, 121),
            selected = options.pointsToWin,
            display = {
                if (it == 61) stringResource(Str.setup_target_61) else stringResource(Str.setup_target_121)
            },
            onSelect = { onChange(options.copy(pointsToWin = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_skunk),
            subtitle = stringResource(Str.setup_skunk_sub),
            checked = options.countSkunks,
            onChange = { onChange(options.copy(countSkunks = it)) },
        )
        Text(
            text = stringResource(
                if (options.playerCount == 3) Str.setup_cribbage_note_short else Str.setup_cribbage_note,
                options.dealSize,
                options.layAwaySize,
            ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun WizardOptionsEditor(options: WizardOptions, onChange: (WizardOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_players),
            values = listOf(3, 4, 5, 6),
            selected = options.playerCount,
            display = { "$it" },
            onSelect = { onChange(options.copy(playerCount = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_rounds),
            values = listOf(0, 5, 10),
            selected = options.rounds,
            display = { if (it == 0) stringResource(Str.setup_full_game) else "$it" },
            onSelect = { onChange(options.copy(rounds = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_screw_dealer),
            subtitle = stringResource(Str.setup_screw_dealer_sub),
            checked = options.screwTheDealer,
            onChange = { onChange(options.copy(screwTheDealer = it)) },
        )
        Text(
            text = stringResource(Str.setup_wizard_note, options.totalRounds()),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun ChessOptionsEditor(
    options: ChessOptions,
    playWhite: Boolean,
    onChange: (ChessOptions) -> Unit,
    onColour: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_you_play),
            values = listOf(true, false),
            selected = playWhite,
            display = { if (it) stringResource(Str.setup_white) else stringResource(Str.setup_black) },
            onSelect = onColour,
        )
        ToggleRow(
            title = stringResource(Str.setup_fifty_move),
            subtitle = stringResource(Str.setup_fifty_move_sub),
            checked = options.fiftyMoveRule,
            onChange = { onChange(options.copy(fiftyMoveRule = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_threefold),
            subtitle = stringResource(Str.setup_threefold_sub),
            checked = options.threefoldRepetition,
            onChange = { onChange(options.copy(threefoldRepetition = it)) },
        )
        Text(
            text = stringResource(Str.setup_chess_note),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun CheckersOptionsEditor(options: CheckersOptions, onChange: (CheckersOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ToggleRow(
            title = stringResource(Str.setup_flying_kings),
            subtitle = stringResource(Str.setup_flying_kings_sub),
            checked = options.flyingKings,
            onChange = { onChange(options.copy(flyingKings = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_crowning),
            subtitle = stringResource(Str.setup_crowning_sub),
            checked = options.crowningEndsTheTurn,
            onChange = { onChange(options.copy(crowningEndsTheTurn = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_threefold),
            subtitle = stringResource(Str.setup_threefold_sub),
            checked = options.threefoldRepetition,
            onChange = { onChange(options.copy(threefoldRepetition = it)) },
        )
        Text(
            text = stringResource(Str.setup_checkers_note),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun BackgammonOptionsEditor(
    options: BackgammonOptions,
    onChange: (BackgammonOptions) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ToggleRow(
            title = stringResource(Str.setup_gammons),
            subtitle = stringResource(Str.setup_gammons_sub),
            checked = options.countGammons,
            onChange = { onChange(options.copy(countGammons = it)) },
        )
        Text(
            text = stringResource(Str.setup_backgammon_note),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun MastermindOptionsEditor(
    options: MastermindOptions,
    onChange: (MastermindOptions) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_colours),
            values = listOf(6, 8),
            selected = options.colours,
            display = { "$it" },
            onSelect = { colours ->
                onChange(
                    options.copy(
                        colours = colours,
                        // A code of distinct colours cannot be longer than the
                        // number of colours there are.
                        length = if (options.allowDuplicates) {
                            options.length
                        } else {
                            options.length.coerceAtMost(colours)
                        },
                    )
                )
            },
        )
        ChipRow(
            label = stringResource(Str.setup_label_pegs),
            values = listOf(3, 4, 5),
            selected = options.length,
            display = { "$it" },
            onSelect = { onChange(options.copy(length = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_guesses_each),
            values = listOf(8, 10, 12),
            selected = options.maxGuesses,
            display = { "$it" },
            onSelect = { onChange(options.copy(maxGuesses = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_repeated_colours),
            subtitle = stringResource(Str.setup_repeated_colours_sub),
            checked = options.allowDuplicates,
            onChange = { onChange(options.copy(allowDuplicates = it)) },
        )
        Text(
            text = stringResource(Str.setup_mastermind_note, options.codeSpace()),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun PiratesOptionsEditor(
    options: PiratesOptions,
    playPirates: Boolean,
    onChange: (PiratesOptions) -> Unit,
    onSide: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_you_play),
            values = listOf(false, true),
            selected = playPirates,
            display = {
                if (it) stringResource(Str.setup_side_pirates) else stringResource(Str.setup_side_bulgars)
            },
            onSelect = onSide,
        )
        ToggleRow(
            title = stringResource(Str.setup_pirate_must_take),
            subtitle = stringResource(Str.setup_pirate_must_take_sub),
            checked = options.captureIsCompulsory,
            onChange = { onChange(options.copy(captureIsCompulsory = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_bulgars_no_retreat),
            subtitle = stringResource(Str.setup_bulgars_no_retreat_sub),
            checked = options.bulgarsMayNotRetreat,
            onChange = { onChange(options.copy(bulgarsMayNotRetreat = it)) },
        )
        Text(
            text = stringResource(Str.setup_pirates_note),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun MorrisOptionsEditor(options: MorrisOptions, onChange: (MorrisOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_pieces_each),
            values = listOf(3, 6, 9),
            selected = options.piecesEach,
            display = { "$it" },
            onSelect = { onChange(options.copy(piecesEach = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_flying_three),
            subtitle = stringResource(Str.setup_flying_three_sub),
            checked = options.flyingWithThree,
            onChange = { onChange(options.copy(flyingWithThree = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_threefold),
            subtitle = stringResource(Str.setup_threefold_sub),
            checked = options.threefoldRepetition,
            onChange = { onChange(options.copy(threefoldRepetition = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_draw_no_mill),
            values = listOf(0, 50, 100, 200),
            selected = options.plyLimitWithoutMill,
            display = { if (it == 0) stringResource(Str.setup_never) else pluralStringResource(Plr.setup_n_moves, it, it) },
            onSelect = { onChange(options.copy(plyLimitWithoutMill = it)) },
        )
        Text(
            text = stringResource(Str.setup_morris_note),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun TayuOptionsEditor(options: TayuOptions, onChange: (TayuOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_players),
            values = listOf(2, 4),
            selected = options.playerCount,
            display = {
                if (it == 2) stringResource(Str.setup_players_2) else stringResource(Str.setup_players_4_partners)
            },
            onSelect = { onChange(options.copy(playerCount = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_opponent),
            values = TayuLevel.entries.toList(),
            selected = options.level,
            display = { tayuLevelName(it) },
            onSelect = { onChange(options.copy(level = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_tiles),
            values = listOf(2, 3, 4),
            selected = options.tileCopies,
            display = { copies ->
                val count = copies * TayuTiles.all.size
                when (copies) {
                    3 -> stringResource(Str.setup_tiles_reissued, count)
                    4 -> stringResource(Str.setup_tiles_first, count)
                    else -> stringResource(Str.setup_tiles_short, count)
                }
            },
            onSelect = { onChange(options.copy(tileCopies = it)) },
        )
        Text(
            text = stringResource(Str.setup_tayu_note, TayuTiles.all.size, options.tileCopies),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipRow(
    label: String,
    values: List<T>,
    selected: T,
    display: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        // Wraps rather than running off the edge: some of these rows carry ten
        // chips, and a chip you cannot see is a setting you cannot change.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            values.forEach { value ->
                FilterChip(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    label = { Text(display(value)) },
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun HeartsOptionsEditor(options: HeartsOptions, onChange: (HeartsOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_game_ends_at),
            values = listOf(50, 100),
            selected = options.targetScore,
            display = { pluralStringResource(Plr.setup_n_points, it, it) },
            onSelect = { onChange(options.copy(targetScore = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_shoot_moon),
            subtitle = stringResource(Str.setup_shoot_moon_sub),
            checked = options.allowShootTheMoon,
            onChange = { onChange(options.copy(allowShootTheMoon = it)) },
        )
    }
}

@Composable
private fun PegSolitaireOptionsEditor(
    options: PegSolitaireOptions,
    onChange: (PegSolitaireOptions) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_board),
            values = PegBoard.entries.toList(),
            selected = options.board,
            display = { it.label },
            // The opening hole is cleared as well: a hole that exists on the old
            // board may be a missing corner on the new one, and the options
            // refuse to be built that way.
            onSelect = { onChange(options.copy(board = it, startEmpty = null)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_finish),
            values = PegGoal.entries.toList(),
            selected = options.goal,
            display = { it.label },
            onSelect = { onChange(options.copy(goal = it)) },
        )
    }
}

@Composable
private fun MeowdokuOptionsEditor(
    options: MeowdokuOptions,
    onChange: (MeowdokuOptions) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_board),
            values = (MeowdokuGenerator.MIN_SIDE..MeowdokuGenerator.MAX_SIDE).toList(),
            selected = options.side,
            display = { "$it × $it" },
            onSelect = { onChange(options.copy(side = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_hearts),
            values = (1..5).toList(),
            selected = options.hearts,
            display = { if (it == 1) stringResource(Str.setup_one) else "$it" },
            onSelect = { onChange(options.copy(hearts = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_hints),
            values = (0..3).toList(),
            selected = options.hints,
            display = { if (it == 0) stringResource(Str.setup_none) else "$it" },
            onSelect = { onChange(options.copy(hints = it)) },
        )
    }
}

@Composable
private fun YahtzeeOptionsEditor(options: YahtzeeOptions, onChange: (YahtzeeOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_players),
            values = (1..6).toList(),
            selected = options.playerCount,
            display = { if (it == 1) stringResource(Str.setup_on_your_own) else "$it" },
            onSelect = { onChange(options.copy(playerCount = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_yahtzee_bonus),
            subtitle = stringResource(Str.setup_yahtzee_bonus_sub),
            checked = options.yahtzeeBonus,
            onChange = { onChange(options.copy(yahtzeeBonus = it)) },
        )
    }
}

@Composable
private fun KlondikeOptionsEditor(options: KlondikeOptions, onChange: (KlondikeOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_turn_from_stock),
            values = listOf(1, 3),
            selected = options.drawCount,
            display = { stringResource(Str.setup_at_a_time, it) },
            onSelect = { onChange(options.copy(drawCount = it)) },
        )
        ChipRow(
            label = stringResource(Str.setup_label_turn_waste),
            values = listOf(null, 0, 1, 2),
            selected = options.redealLimit,
            display = {
                when (it) {
                    null -> stringResource(Str.setup_waste_unlimited)
                    0 -> stringResource(Str.setup_waste_never)
                    else -> pluralStringResource(Plr.setup_n_times, it, it)
                }
            },
            onSelect = { onChange(options.copy(redealLimit = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_kings_only),
            subtitle = stringResource(Str.setup_kings_only_sub),
            checked = options.kingsOnlyInSpaces,
            onChange = { onChange(options.copy(kingsOnlyInSpaces = it)) },
        )
    }
}

@Composable
private fun FreeCellOptionsEditor(options: FreeCellOptions, onChange: (FreeCellOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipRow(
            label = stringResource(Str.setup_label_free_cells),
            values = (1..6).toList(),
            selected = options.freeCells,
            display = { "$it" },
            onSelect = { onChange(options.copy(freeCells = it)) },
        )
        ToggleRow(
            title = stringResource(Str.setup_supermoves),
            subtitle = stringResource(Str.setup_supermoves_sub),
            checked = options.allowSupermoves,
            onChange = { onChange(options.copy(allowSupermoves = it)) },
        )
    }
}

@Composable
private fun SpiderOptionsEditor(options: SpiderOptions, onChange: (SpiderOptions) -> Unit) {
    ChipRow(
        label = stringResource(Str.setup_label_suits),
        values = listOf(1, 2, 4),
        selected = options.suits,
        display = {
            when (it) {
                1 -> stringResource(Str.setup_suits_one)
                2 -> stringResource(Str.setup_suits_two)
                else -> stringResource(Str.setup_suits_four)
            }
        },
        onSelect = { onChange(options.copy(suits = it)) },
    )
}

@Composable
private fun PyramidOptionsEditor(options: PyramidOptions, onChange: (PyramidOptions) -> Unit) {
    ChipRow(
        label = stringResource(Str.setup_label_turns_through_pack),
        values = listOf(0, 1, 2, 3),
        selected = options.redeals,
        display = {
            if (it == 0) stringResource(Str.setup_one_pass) else pluralStringResource(Plr.setup_n_turns_back, it, it)
        },
        onSelect = { onChange(options.copy(redeals = it)) },
    )
}

/**
 * The game that was left unfinished, with the two things to do about it. Shown
 * above the options so it is the first thing seen on coming back to a game.
 */
@Composable
private fun SavedGameBanner(saved: SavedMatch, onResume: () -> Unit, onDiscard: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(stringResource(Str.setup_game_in_progress), fontWeight = FontWeight.Bold)
            val savedAgo = stringResource(
                Str.setup_saved_ago,
                agoText(currentTimeMillis(), saved.savedAtMillis),
            )
            Text(
                buildString {
                    append(savedAgo)
                    if (saved.summary.isNotBlank()) append(" · ${saved.displaySummary()}")
                },
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onResume) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_ui_play),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(Str.setup_resume))
                }
                TextButton(
                    onClick = onDiscard,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_ui_delete),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(Str.setup_discard))
                }
            }
        }
    }
}
