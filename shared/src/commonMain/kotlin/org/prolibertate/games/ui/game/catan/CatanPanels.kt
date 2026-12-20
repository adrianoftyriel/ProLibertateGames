package org.prolibertate.games.ui.game.catan

import org.prolibertate.games.game.engine.catanSeatColour
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.colourLogLine
import org.prolibertate.games.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.Plr

import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.i18n.pluralStringResource
import org.prolibertate.games.i18n.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.prolibertate.games.game.catan.BuildingType
import org.prolibertate.games.game.catan.CatanCk
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.EventFace
import org.prolibertate.games.game.catan.Good
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.catan.TbScenario
import org.prolibertate.games.game.catan.TbVariant
import org.prolibertate.games.game.catan.Track
import org.prolibertate.games.ui.common.DieFaceView
import org.prolibertate.games.ui.common.DieTone

/*
 * Stateless building blocks for the Katan screen.
 *
 * Every composable here takes plain values and reports events through lambdas;
 * none of them holds game state or touches the controller, so each can be
 * restyled, re-laid-out or replaced on its own. Colours and proportions come
 * from [CatanStyle] and wording from [CatanText].
 */

// ---------------------------------------------------------------------------
// Resource tile
// ---------------------------------------------------------------------------

/**
 * One resource as a coloured mini-card with its vector icon and count.
 */
@Composable
fun ResourceTile(
    resource: Resource,
    count: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    style: CatanStyle = LocalCatanStyle.current,
    onClick: (() -> Unit)? = null,
) {
    CatanCardTile(
        label = CatanText.resource(resource),
        iconRes = resource.iconRes(),
        count = count,
        fill = style.resource.getValue(resource),
        ink = style.resourceInk,
        modifier = modifier,
        selected = selected,
        enabled = enabled,
        onClick = onClick,
    )
}

/**
 * One card type — a resource or a commodity — as a coloured mini-card with its icon and count.
 */
@Composable
fun GoodTile(
    good: Good,
    count: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    style: CatanStyle = LocalCatanStyle.current,
    onClick: (() -> Unit)? = null,
) {
    val resource = good.resource
    if (resource != null) {
        ResourceTile(resource, count, modifier, selected, enabled, style, onClick)
        return
    }
    val commodity = good.commodity!!
    CatanCardTile(
        label = CatanText.good(good),
        iconRes = commodity.iconRes(),
        count = count,
        fill = style.commodity.getValue(commodity),
        ink = style.commodityInk.getValue(commodity),
        modifier = modifier,
        selected = selected,
        enabled = enabled,
        onClick = onClick,
    )
}

@Composable
private fun CatanCardTile(
    label: String,
    iconRes: DrawableResource,
    count: Int,
    fill: Color,
    ink: Color,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(10.dp)
    val alpha = if (enabled) 1f else 0.4f
    val top = lerp(fill, Color.White, 0.10f).copy(alpha = alpha)
    val bottom = lerp(fill, Color.Black, 0.14f).copy(alpha = alpha)
    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 56.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(top, fill.copy(alpha = alpha), bottom)))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) Color.White else Color(0x44000000),
                shape = shape,
            )
            .then(if (onClick != null && enabled) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = count.toString(),
                color = ink,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
        }
        Text(
            text = label,
            color = ink,
            fontSize = 10.sp,
            maxLines = 1,
        )
    }
}

/**
 * The local player's cards: one tile per resource, and in Cities & Knights one
 * per commodity as well, in a row that wraps.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanHand(
    state: CatanState,
    seat: Int,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (state.isCk) {
            val held = CatanCk.goodsOf(state, seat)
            Good.entries.forEach { good -> GoodTile(good, held[good] ?: 0) }
        } else {
            Resource.entries.forEach { resource ->
                ResourceTile(resource, state.resources[seat][resource] ?: 0)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Players
// ---------------------------------------------------------------------------

/**
 * One player's public standing: colour, name, points, how many cards they hold
 * (not which), and — in the roomier layout — development cards, knights and
 * their longest road.
 *
 * **Fixed height.** Every line is always present (blank when there is nothing to
 * say) and never wraps, so the card is the same height whatever the game is
 * doing. The board is given whatever room is left, so anything that made this
 * card taller or shorter would rescale the island under the player's thumb.
 *
 * [points] is passed in rather than computed here because the local player's
 * own count includes hidden victory-point cards and everyone else's does not;
 * the screen decides which. [compact] is the narrow portrait strip (four cards
 * across a phone); the default has room for the detail lines.
 */
@Composable
fun CatanPlayerCard(
    state: CatanState,
    seat: Int,
    seats: CatanSeats,
    points: Int,
    modifier: Modifier = Modifier,
    style: CatanStyle = LocalCatanStyle.current,
    compact: Boolean = false,
) {
    val onTurn = state.turn == seat && state.phase != CatanPhase.GAME_OVER
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                width = if (onTurn) 3.dp else 1.dp,
                color = if (onTurn) MaterialTheme.colorScheme.primary else Color(0x22000000),
                shape = shape,
            )
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SeatCrestBadge(
                seat = seat,
                seatColor = style.seats[seat % style.seats.size],
                outline = style.pieceOutline,
                size = 16.dp,
            )
            CardLine(seats.label(seat), MaterialTheme.typography.labelLarge, FontWeight.Bold)
        }
        CardLine(stringResource(Str.katan_points_vp, points), MaterialTheme.typography.titleMedium, FontWeight.Bold)
        val ck = state.ck
        if (ck != null) {
            val cards = CatanCk.goodsCount(state, seat)
            val strength = CatanCk.strength(state, seat)
            if (compact) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    CardLine(
                        stringResource(Str.katan_cards_dot, pluralStringResource(Plr.katan_cards_count, cards, cards)),
                        MaterialTheme.typography.bodySmall,
                    )
                    Icon(
                        painter = painterResource(Res.drawable.ic_catan_build_raid),
                        contentDescription = stringResource(Str.katan_cd_strength),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp),
                    )
                    CardLine("$strength", MaterialTheme.typography.bodySmall)
                }
            } else {
                CardLine(
                    stringResource(
                        Str.katan_cards_progress,
                        pluralStringResource(Plr.katan_cards_count, cards, cards),
                        pluralStringResource(Plr.katan_progress_count, ck.progressCounts[seat], ck.progressCounts[seat]),
                    ),
                    MaterialTheme.typography.bodySmall,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_catan_build_raid),
                        contentDescription = stringResource(Str.katan_cd_knights),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp),
                    )
                    CardLine(
                        stringResource(
                            Str.katan_ck_stats,
                            CatanCk.knightsOf(state, seat).size,
                            strength,
                            CatanRules.longestRoadFor(state, seat),
                        ),
                        MaterialTheme.typography.bodySmall,
                    )
                }
            }
            // Trade, politics, science: the three improvement levels.
            CardLine(
                Track.entries.joinToString(" ") { "${CatanText.trackInitial(it)}${CatanCk.improvement(state, seat, it)}" },
                MaterialTheme.typography.bodySmall,
                color = Color.Unspecified,
            )
            val ckAwards = buildList {
                if (state.longestRoadOwner == seat) add(AppText.get(if (compact) Str.katan_aw_road_short else Str.katan_aw_road))
                ck.metropolises.forEach { (track, at) ->
                    if (at.seat == seat) add(if (compact) CatanText.trackInitial(track) else CatanText.metropolis(track))
                }
                if (ck.merchant?.seat == seat) add(AppText.get(Str.katan_aw_merchant))
                if (state.harbormaster == seat) add(AppText.get(if (compact) Str.katan_aw_harbor_short else Str.katan_aw_harbormaster))
                addAll(seaAwards(state, seat, compact))
            }
            CardLine(
                text = ckAwards.joinToString(" · ").ifEmpty { BLANK },
                style = MaterialTheme.typography.labelSmall,
                weight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            return@Column
        }
        val tb = state.tb
        val devCount = if (tb?.scenario == TbScenario.BARBARIAN_ATTACK) {
            tb.tbDevHandCounts.getOrElse(seat) { 0 }
        } else {
            state.devHandCounts[seat]
        }
        if (compact) {
            CardLine(pluralStringResource(Plr.katan_cards_count, state.resourceCount(seat), state.resourceCount(seat)), MaterialTheme.typography.bodySmall)
        } else {
            CardLine(
                stringResource(
                    Str.katan_cards_dev,
                    pluralStringResource(Plr.katan_cards_count, state.resourceCount(seat), state.resourceCount(seat)),
                    devCount,
                ),
                MaterialTheme.typography.bodySmall,
            )
            CardLine(
                stringResource(Str.katan_base_stats, state.knightsPlayed[seat], CatanRules.longestRoadFor(state, seat)),
                MaterialTheme.typography.bodySmall,
            )
        }
        val awards = buildList {
            if (state.longestRoadOwner == seat) add(AppText.get(if (compact) Str.katan_aw_road_short else Str.katan_aw_road))
            if (state.largestArmyOwner == seat) add(AppText.get(if (compact) Str.katan_aw_army_short else Str.katan_aw_army))
            if (state.harbormaster == seat) add(AppText.get(if (compact) Str.katan_aw_harbor_short else Str.katan_aw_harbormaster))
            addAll(seaAwards(state, seat, compact))
            addAll(tbAwards(state, seat, compact))
        }
        // Always drawn, so the card does not grow when somebody takes an award.
        CardLine(
            text = awards.joinToString(" · ").ifEmpty { BLANK },
            style = MaterialTheme.typography.labelSmall,
            weight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** A non-breaking space: a line of text with nothing in it, still one line tall. */
private const val BLANK = "\u00A0"

/** One line of a player card: never wraps, so the card's height cannot change. */
@Composable
private fun CardLine(
    text: String,
    style: TextStyle,
    weight: FontWeight? = null,
    color: Color = Color.Unspecified,
) {
    Text(
        text = text,
        style = style,
        fontWeight = weight,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

// ---------------------------------------------------------------------------
// Dice
// ---------------------------------------------------------------------------

/**
 * The two dice as last rolled, with their total. Blank until the first roll. In
 * Cities & Knights the dice are yellow and red (the red one decides progress
 * cards) and a third, the event die, shows a ship or a coloured city gate.
 */
@Composable
fun CatanDice(
    dice: List<Int>,
    modifier: Modifier = Modifier,
    ck: Boolean = false,
    event: EventFace? = null,
    style: CatanStyle = LocalCatanStyle.current,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val shown = if (dice.size == 2) dice else listOf(null, null)
        shown.forEachIndexed { index, value ->
            val tone = when {
                !ck -> DieTone.IVORY
                index == 0 -> DieTone.YELLOW
                else -> DieTone.RED
            }
            DieFaceView(
                face = value,
                size = 36.dp,
                tone = tone,
            )
        }
        if (ck) {
            val gate = when (event) {
                EventFace.TRADE -> style.track.getValue(Track.TRADE)
                EventFace.POLITICS -> style.track.getValue(Track.POLITICS)
                EventFace.SCIENCE -> style.track.getValue(Track.SCIENCE)
                EventFace.SHIP -> style.barbarian
                null -> Color(0x33000000)
            }
            val shape = RoundedCornerShape(8.dp)
            val tint = if (event == EventFace.TRADE) Color(0xFF1C1B1F) else Color.White
            Box(
                modifier = Modifier
                    .size(width = 38.dp, height = 36.dp)
                    .clip(shape)
                    .background(
                        Brush.verticalGradient(
                            listOf(lerp(gate, Color.White, 0.12f), gate, lerp(gate, Color.Black, 0.14f)),
                        ),
                    )
                    .border(1.5.dp, Color(0x55000000), shape),
                contentAlignment = Alignment.Center,
            ) {
                if (event != null) {
                    Icon(
                        painter = painterResource(event.iconRes()),
                        contentDescription = CatanText.event(event),
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                } else {
                    Text(
                        text = "–",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                    )
                }
            }
        }
        // Always drawn ("= –" before the first roll) so the row never changes width.
        Text(
            text = if (dice.size == 2) "= ${dice.sum()}" else "= –",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * Cities & Knights: how close the barbarians are, and how the cities on the
 * island compare with the knights standing ready. **Fixed height**, like every
 * other strip around the board.
 */
@Composable
fun CatanBarbarians(state: CatanState, modifier: Modifier = Modifier, style: CatanStyle = LocalCatanStyle.current) {
    val ck = state.ck ?: return
    val cities = state.buildings.count { it?.type == BuildingType.CITY }
    val defence = (0 until state.playerCount).sumOf { CatanCk.strength(state, it) }
    Row(
        modifier = modifier.fillMaxWidth().height(24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_catan_barbarian_ship),
            contentDescription = stringResource(Str.katan_cd_barbarians),
            tint = style.barbarian,
            modifier = Modifier.size(18.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
            // The ship starts seven steps out and lands when the last box fills.
            val sailed = BARBARIAN_STEPS_DISPLAY - ck.barbarians
            for (i in 0 until BARBARIAN_STEPS_DISPLAY) {
                val active = i < sailed
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (active) style.barbarian else style.sea.copy(alpha = 0.28f))
                        .border(
                            width = if (active) 0.75.dp else 0.dp,
                            color = if (active) Color(0x55000000) else Color.Transparent,
                            shape = RoundedCornerShape(3.dp),
                        ),
                )
            }
        }
        Icon(
            painter = painterResource(Res.drawable.ic_catan_city_gate),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
        val line = pluralStringResource(
            if (defence >= cities) Plr.katan_barbarians_holds else Plr.katan_barbarians_falls,
            cities,
            CatanText.barbarianSteps(ck.barbarians),
            defence,
            cities,
        )
        Text(
            text = line,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Steps shown on the barbarian strip: the engine's seven. */
private const val BARBARIAN_STEPS_DISPLAY = org.prolibertate.games.game.catan.BARBARIAN_STEPS

/** Traders & Barbarians: fixed-height status strip showing scenario and variant state. */
@Composable
fun CatanTbStrip(
    state: CatanState,
    localSeat: Int,
    modifier: Modifier = Modifier,
    style: CatanStyle = LocalCatanStyle.current,
) {
    val tb = state.tb ?: return
    val parts = buildList {
        tb.lastEvent?.let { add(AppText.get(Str.katan_tb_event, CatanText.eventCardTitle(it.type), it.number)) }
        when (tb.scenario) {
            TbScenario.NONE -> Unit
            TbScenario.FISHERMEN -> {
                add(AppText.get(Str.katan_tb_fish_pool, tb.fishPool.size))
                if (tb.oldBootOwner == localSeat) add(AppText.get(Str.katan_tb_boot_you))
                else tb.oldBootOwner?.let { add(AppText.get(Str.katan_tb_boot_seat, catanSeatColour(it).label())) }
            }
            TbScenario.RIVERS -> {
                add(AppText.get(Str.katan_tb_your_gold, tb.gold.getOrElse(localSeat) { 0 }))
                tb.wealthiestSettler?.let { add(AppText.get(Str.katan_tb_wealthiest, catanSeatColour(it).label())) }
            }
            TbScenario.CARAVANS -> {
                val camels = tb.caravans.sumOf { it.size }
                add(AppText.get(Str.katan_tb_camels, camels))
            }
            TbScenario.BARBARIAN_ATTACK -> {
                val totalBarbs = tb.barbariansOnHex.values.sum()
                add(AppText.get(Str.katan_tb_barbarians_line, totalBarbs, tb.conqueredHexes.size))
                add(AppText.get(Str.katan_tb_your_gold, tb.gold.getOrElse(localSeat) { 0 }))
            }
            TbScenario.TRADERS_AND_BARBARIANS -> {
                val w = tb.wagons.getOrNull(localSeat)
                if (w != null) {
                    val dest = w.destination?.let { CatanText.terrain(it) } ?: AppText.get(Str.katan_tb_any_trade_hex)
                    val cargo = w.cargo?.let { CatanText.tbCommodity(it) } ?: AppText.get(Str.katan_tb_cargo_empty)
                    add(AppText.get(Str.katan_tb_wagon_line, w.level, cargo, dest, tb.gold.getOrElse(localSeat) { 0 }))
                }
            }
        }
        if (TbVariant.TWO_PLAYER in tb.variants) {
            add(AppText.get(Str.katan_tb_tokens, tb.tradeTokens.getOrElse(localSeat) { 0 }))
        }
    }
    Row(
        modifier = modifier.fillMaxWidth().height(24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = parts.joinToString("  ·  ").ifEmpty { CatanText.tbScenarioTitle(tb.scenario) },
            style = MaterialTheme.typography.labelSmall,
            color = style.pieceOutline,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------------------
// Actions
// ---------------------------------------------------------------------------

/** What the action bar offers right now. Built by the screen from [CatanInteraction]. */
data class CatanActions(
    val canRoll: Boolean = false,
    val canBuild: Set<BuildKind> = emptySet(),
    val building: BuildKind? = null,
    val canBuyCard: Boolean = false,
    val canPlayCard: Boolean = false,
    val canTrade: Boolean = false,
    val canEndTurn: Boolean = false,
    val canEndFreeRoads: Boolean = false,
    /** A setup settlement is chosen and a different one may still be picked. */
    val canRepickSetup: Boolean = false,
    /** Which kinds the Build menu lists: three in the base game, five in Cities & Knights. */
    val buildKinds: List<BuildKind> = BuildKind.BASE,
    /** Cities & Knights: the table plays the expansion, so the bar shows its buttons instead. */
    val ck: Boolean = false,
    val canImprove: Boolean = false,
    val canPlayProgress: Boolean = false,
    val progressCount: Int = 0,
    val canEndSmith: Boolean = false,
    /** Traders & Barbarians controls. */
    val tb: Boolean = false,
    val canTbActions: Boolean = false,
    val canEndTbKnights: Boolean = false,
    val canEndWagon: Boolean = false,
    val canBoostWagon: Boolean = false,
    val useEventCards: Boolean = false,
)

/**
 * The buttons for whatever the player can do now. Pure display: every press is a lambda.
 *
 * **The bar never changes size.** The top row holds the one "primary" action
 * (roll, end turn, done with roads, cancel) and keeps its height when it is
 * empty; the second row is always all six buttons, greyed out when they do not
 * apply. Buttons appearing and disappearing used to resize this area and, with
 * it, the board above — so nothing here may be conditionally *present*, only
 * conditionally *enabled*.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanActionBar(
    actions: CatanActions,
    onRoll: () -> Unit,
    onBuild: (BuildKind?) -> Unit,
    onBuyCard: () -> Unit,
    onPlayCard: () -> Unit,
    onTrade: () -> Unit,
    onEndTurn: () -> Unit,
    onEndFreeRoads: () -> Unit,
    onRepickSetup: () -> Unit,
    modifier: Modifier = Modifier,
    /** Small screens: fold Road / Settlement / City into one "Build" button with a menu. */
    compact: Boolean = false,
    onImprove: () -> Unit = {},
    onProgress: () -> Unit = {},
    onEndSmith: () -> Unit = {},
    onTbActions: () -> Unit = {},
    onEndTbKnights: () -> Unit = {},
    onEndWagon: () -> Unit = {},
    onBoostWagon: () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(PRIMARY_ROW_HEIGHT),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (actions.canRoll) Button(onClick = onRoll) {
                Text(if (actions.useEventCards) CatanText.DRAW_EVENT else CatanText.ROLL)
            }
            if (actions.canRepickSetup) OutlinedButton(onClick = onRepickSetup) { Text(CatanText.CANCEL) }
            if (actions.canEndFreeRoads) Button(onClick = onEndFreeRoads) { Text(CatanText.STOP_ROADS) }
            if (actions.canEndSmith) Button(onClick = onEndSmith) { Text(CatanText.STOP_SMITH) }
            if (actions.canEndTbKnights) Button(onClick = onEndTbKnights) { Text(CatanText.DONE_KNIGHTS) }
            if (actions.canBoostWagon) OutlinedButton(onClick = onBoostWagon) { Text(CatanText.BOOST_WAGON) }
            if (actions.canEndWagon) Button(onClick = onEndWagon) { Text(CatanText.DONE_WAGON) }
            if (actions.canEndTurn) Button(onClick = onEndTurn) { Text(CatanText.END_TURN) }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (compact || actions.ck || actions.buildKinds.size > 3) {
                BuildMenuButton(actions, onBuild)
            } else {
                BuildButton(BuildKind.ROAD, CatanText.ROAD, CatanText.ROAD_COST, actions, onBuild)
                BuildButton(BuildKind.SETTLEMENT, CatanText.SETTLEMENT, CatanText.SETTLEMENT_COST, actions, onBuild)
                BuildButton(BuildKind.CITY, CatanText.CITY, CatanText.CITY_COST, actions, onBuild)
            }
            if (actions.ck) {
                OutlinedButton(onClick = onImprove, enabled = actions.canImprove) {
                    LabelWithCost(CatanText.IMPROVE, CatanText.NO_COST)
                }
                OutlinedButton(onClick = onProgress, enabled = actions.canPlayProgress) {
                    LabelWithCost(CatanText.CARDS_BUTTON, CatanText.progressHeld(actions.progressCount))
                }
            } else {
                OutlinedButton(onClick = onBuyCard, enabled = actions.canBuyCard) {
                    LabelWithCost(CatanText.BUY_CARD, CatanText.DEV_COST)
                }
                OutlinedButton(onClick = onPlayCard, enabled = actions.canPlayCard) {
                    LabelWithCost(CatanText.PLAY_CARD, CatanText.NO_COST)
                }
            }
            if (actions.tb) {
                OutlinedButton(onClick = onTbActions, enabled = actions.canTbActions) {
                    LabelWithCost(CatanText.TB_ACTIONS, CatanText.NO_COST)
                }
            }
            OutlinedButton(onClick = onTrade, enabled = actions.canTrade) {
                LabelWithCost(CatanText.TRADE, CatanText.NO_COST)
            }
        }
    }
}

/** Room for one button, held whether or not there is one to show. */
private val PRIMARY_ROW_HEIGHT = 48.dp

@Composable
private fun BuildButton(
    kind: BuildKind,
    label: String,
    cost: String,
    actions: CatanActions,
    onBuild: (BuildKind?) -> Unit,
) {
    val enabled = kind in actions.canBuild
    val active = actions.building == kind
    val onClick = { onBuild(if (active) null else kind) }
    if (active) {
        FilledTonalButton(onClick = onClick, enabled = enabled) { LabelWithCost(label, cost) }
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled) { LabelWithCost(label, cost) }
    }
}

/**
 * The small-screen stand-in for the three build buttons: one "Build" button
 * whose menu lists Road, Settlement and City with their costs. While a build
 * mode is armed the button shows which, and choosing that entry again cancels it.
 */
@Composable
private fun BuildMenuButton(actions: CatanActions, onBuild: (BuildKind?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val armed = actions.building
    val anyEnabled = actions.canBuild.isNotEmpty() || armed != null
    val label: @Composable () -> Unit = {
        LabelWithCost(CatanText.BUILD, armed?.let { buildLabel(it) } ?: CatanText.NO_COST)
    }
    Box {
        if (armed != null) {
            FilledTonalButton(onClick = { open = true }, enabled = anyEnabled) { label() }
        } else {
            OutlinedButton(onClick = { open = true }, enabled = anyEnabled) { label() }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (kind in actions.buildKinds) {
                DropdownMenuItem(
                    text = { LabelWithCost(buildLabel(kind), buildCost(kind)) },
                    enabled = kind in actions.canBuild,
                    onClick = {
                        open = false
                        onBuild(if (armed == kind) null else kind)
                    },
                )
            }
        }
    }
}

private fun buildLabel(kind: BuildKind): String = when (kind) {
    BuildKind.ROAD -> CatanText.ROAD
    BuildKind.SETTLEMENT -> CatanText.SETTLEMENT
    BuildKind.CITY -> CatanText.CITY
    BuildKind.WALL -> CatanText.WALL
    BuildKind.KNIGHT -> CatanText.KNIGHT
    BuildKind.SHIP -> CatanText.SHIP
    BuildKind.RAID -> CatanText.RAID
    BuildKind.DIG -> CatanText.DIG
    BuildKind.WONDER -> CatanText.WONDER
    BuildKind.BRIDGE -> CatanText.BRIDGE
}

private fun buildCost(kind: BuildKind): String = when (kind) {
    BuildKind.ROAD -> CatanText.ROAD_COST
    BuildKind.SETTLEMENT -> CatanText.SETTLEMENT_COST
    BuildKind.CITY -> CatanText.CITY_COST
    BuildKind.WALL -> CatanText.WALL_COST
    BuildKind.KNIGHT -> CatanText.KNIGHT_COST
    BuildKind.SHIP -> CatanText.SHIP_COST_TEXT
    BuildKind.RAID -> CatanText.RAID_COST
    BuildKind.DIG -> CatanText.DIG_COST
    BuildKind.WONDER -> CatanText.WONDER_COST
    BuildKind.BRIDGE -> CatanText.BRIDGE_COST_TEXT
}

@Composable
private fun LabelWithCost(label: String, cost: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label)
        Text(cost, fontSize = 9.sp, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------
// Log
// ---------------------------------------------------------------------------

/** The most recent happenings, newest last. Scrolls. */
@Composable
fun CatanLog(state: CatanState, modifier: Modifier = Modifier) {
    if (state.log.isEmpty()) {
        Text(CatanText.NO_LOG, style = MaterialTheme.typography.bodySmall, modifier = modifier)
        return
    }
    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        state.log.takeLast(40).forEach {
            Text(text = colourLogLine(it, GameCatalog.CATAN), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Seafarers scenario holdings worth a word on a player's card: cloth, and a tribe harbour. */
private fun seaAwards(state: CatanState, seat: Int, compact: Boolean): List<String> {
    val sea = state.sea ?: return emptyList()
    return buildList {
        if (sea.cloth.isNotEmpty()) add(AppText.get(if (compact) Str.katan_aw_cloth_c else Str.katan_aw_cloth, sea.cloth[seat]))
        if (sea.canalDug.isNotEmpty()) add(AppText.get(if (compact) Str.katan_aw_dug_c else Str.katan_aw_dug, sea.canalDug[seat]))
        if (sea.wonders.isNotEmpty()) add(AppText.get(if (compact) Str.katan_aw_wonder_c else Str.katan_aw_wonder, sea.wonders[seat]))
        if (seat in sea.harbourSeats) add(if (compact) "3:1" else AppText.get(Str.katan_aw_harbour))
    }
}

/** Traders & Barbarians holdings and awards shown on a player's card. */
private fun tbAwards(state: CatanState, seat: Int, compact: Boolean): List<String> {
    val tb = state.tb ?: return emptyList()
    return buildList {
        when (tb.scenario) {
            TbScenario.FISHERMEN -> {
                val f = tb.fishTotal(seat)
                if (f > 0) add(if (compact) AppText.get(Str.katan_aw_fish_c, f) else AppText.plural(Plr.katan_aw_fish, f, f))
                if (tb.oldBootOwner == seat) add(AppText.get(Str.katan_aw_boot))
            }
            TbScenario.RIVERS -> {
                val g = tb.gold.getOrElse(seat) { 0 }
                add(AppText.get(if (compact) Str.katan_aw_gold_c else Str.katan_aw_gold, g))
                if (tb.wealthiestSettler == seat) add(if (compact) "+1" else AppText.get(Str.katan_aw_wealthiest))
                if (seat in tb.poorSettlers) add(if (compact) "-2" else AppText.get(Str.katan_aw_poor))
            }
            TbScenario.BARBARIAN_ATTACK -> {
                val g = tb.gold.getOrElse(seat) { 0 }
                val p = tb.prisoners.getOrElse(seat) { 0 }
                add(AppText.get(if (compact) Str.katan_aw_gold_pris_c else Str.katan_aw_gold_pris, g, p))
            }
            TbScenario.TRADERS_AND_BARBARIANS -> {
                val g = tb.gold.getOrElse(seat) { 0 }
                val w = tb.wagons.getOrNull(seat)
                add(AppText.get(if (compact) Str.katan_aw_gold_c else Str.katan_aw_gold, g))
                if (w != null) add(AppText.get(Str.katan_aw_wagon, w.level, w.deliveries))
            }
            else -> Unit
        }
        if (TbVariant.TWO_PLAYER in tb.variants) {
            val t = tb.tradeTokens.getOrElse(seat) { 0 }
            add(AppText.get(if (compact) Str.katan_aw_tokens_c else Str.katan_aw_tokens, t))
        }
    }
}
