package org.prolibertate.games.ui.game

import org.prolibertate.games.resources.*
import org.prolibertate.games.i18n.Str

import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.i18n.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.prolibertate.games.game.cards.Card
import org.prolibertate.games.game.sequence.BOARD_SIZE
import org.prolibertate.games.game.sequence.CellMark
import org.prolibertate.games.game.sequence.sequenceCellMarks
import org.prolibertate.games.game.sequence.RevealState
import org.prolibertate.games.game.sequence.activePending
import org.prolibertate.games.game.sequence.cancelRemoval
import org.prolibertate.games.game.sequence.confirmRemoval
import org.prolibertate.games.game.sequence.removalForTap
import org.prolibertate.games.game.sequence.tapCell
import org.prolibertate.games.game.sequence.activeReveal
import org.prolibertate.games.game.sequence.ExchangeDeadCard
import org.prolibertate.games.game.sequence.isOneEyedJack
import org.prolibertate.games.game.sequence.isTwoEyedJack
import org.prolibertate.games.game.sequence.NO_TEAM
import org.prolibertate.games.game.sequence.PlaceChip
import org.prolibertate.games.game.sequence.RemoveChip
import org.prolibertate.games.game.sequence.SequenceBoard
import org.prolibertate.games.game.sequence.SequenceMove
import org.prolibertate.games.game.sequence.SequenceState
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.PrimaryAction
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.common.drawPokerChip
import org.prolibertate.games.ui.common.iconRes
import org.prolibertate.games.ui.theme.CardBlack
import org.prolibertate.games.ui.theme.CardRed
import org.prolibertate.games.ui.theme.TeamColours
import org.prolibertate.games.ui.theme.WallaceGold

/**
 * Outline for a square the selected card can be played on. Deliberately not a
 * theme colour: it must contrast with both team chip colours and with the
 * board in either light or dark mode.
 */
private val HighlightAmber = Color(0xFFFFC107)

/** Outline for a chip the selected one-eyed jack would remove: red, so it never reads as a placement. */
private val HighlightRemove = Color(0xFFE53935)

/**
 * What a jack does, printed on its face. On a real deck this is carried by the
 * artwork — a jack shown in profile has one eye and removes a chip, one shown
 * face-on has two and is wild — which a rank-and-suit card cannot convey.
 */
private fun jackCaption(card: Card): String? = when {
    isTwoEyedJack(card) -> AppText.get(Str.gamesc_seq_jack_wild)
    isOneEyedJack(card) -> AppText.get(Str.gamesc_seq_jack_remove)
    else -> null
}

/**
 * The Sequence board.
 *
 * The board is always square and always fits: its side is the smaller of the
 * available width and the height left over after the hand, so rotating the
 * device rescales rather than clipping.
 */
@Composable
fun SequenceScreen(
    controller: MatchController<SequenceState, SequenceMove>,
    localSeat: Int,
    onExit: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val abandoned by controller.abandoned.collectAsState()
    var confirmingEnd by remember { mutableStateOf(false) }

    val endGameAction: @Composable () -> Unit = {
        TextButton(onClick = { confirmingEnd = true }) { Text(stringResource(Str.gamesc_end_game)) }
    }
    val dialogs: @Composable () -> Unit = {
        abandoned?.let { PatienceLeftDialog(it, onExit, controller::dismissAbandoned) }
        if (confirmingEnd) {
            PatienceEndDialog(
                what = stringResource(Str.gamesc_end_body_table),
                onEnd = onExit,
                onKeepPlaying = { confirmingEnd = false },
            )
        }
    }
    val legal by controller.legalMoves.collectAsState()
    var selected by remember { mutableStateOf<Card?>(null) }
    // Square whose chip is lifted to show the card beneath it.
    // A removable chip also queues a one-eyed jack removal that awaits confirmation.
    var reveal by remember { mutableStateOf(RevealState()) }
    // Any move (ours or an opponent's) changes the chips; drop the peek rather than leave it stale.
    LaunchedEffect(state?.chips) { reveal = RevealState() }

    val current = state
    if (current == null) {
        ScreenScaffold(title = stringResource(Str.gamesc_title_sequence), onBack = onExit, actions = endGameAction) { modifier ->
        dialogs()
            Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(Str.gamesc_seq_dealing)) }
        }
        return
    }

    // Squares the selected card could legally claim or clear: the only ones a tap acts on.
    val placements = legal.filterIsInstance<PlaceChip>().filter { it.card == selected }
    // Every square playable this turn (legal is empty off-turn), with the selected card's emphasised.
    val marks = sequenceCellMarks(legal, selected)
    val pending = activePending(reveal.pending, current.chips, legal)

    ScreenScaffold(title = stringResource(Str.gamesc_title_sequence), onBack = onExit, actions = endGameAction) { modifier ->
        dialogs()
        BoxWithConstraints(modifier = modifier) {
            val wide = maxWidth > maxHeight
            val boardSide = if (wide) {
                minOf(maxWidth * 0.62f, maxHeight)
            } else {
                minOf(maxWidth, maxHeight * 0.68f)
            }
            val cell = boardSide / BOARD_SIZE

            val board: @Composable () -> Unit = {
                BoardGrid(
                    state = current,
                    cellSize = cell,
                    marks = marks,
                    revealed = activeReveal(reveal.revealed, current.chips),
                    onCellTap = { index ->
                        val placement = placements.firstOrNull { it.cell == index }
                        when {
                            placement != null -> {
                                controller.submit(placement)
                                selected = null
                                reveal = RevealState()
                            }

                            // A removable chip is shown and confirmed, never removed on the first tap.
                            else -> reveal = tapCell(
                                reveal, index, current.chips,
                                removalForTap(legal, current.hands.getOrNull(localSeat).orEmpty(), selected, index),
                            )
                        }
                    },
                )
            }

            val side: @Composable () -> Unit = {
                Column(
                    modifier = Modifier.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusPanel(current, localSeat)
                    pending?.let { move ->
                        RemovalConfirmBar(
                            move = move,
                            onConfirm = {
                                confirmRemoval(reveal).first?.let { controller.submit(it) }
                                selected = null
                                reveal = RevealState()
                            },
                            onCancel = { reveal = cancelRemoval() },
                        )
                    }
                    HandStrip(
                        state = current,
                        seat = localSeat,
                        legal = legal,
                        selected = selected,
                        cardWidth = (cell * 1.4f).coerceIn(40.dp, 84.dp),
                        onSelect = { card -> selected = if (selected == card) null else card; reveal = RevealState() },
                        onExchange = { controller.submit(it); selected = null; reveal = RevealState() },
                    )
                    if (controller.finished.collectAsState().value) {
                        PrimaryAction(stringResource(Str.gamesc_seq_back_menu)) { onExit() }
                    }
                }
            }

            if (wide) {
                Row(modifier = Modifier.fillMaxSize()) {
                    board()
                    Box(modifier = Modifier.weight(1f)) { side() }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    board()
                    side()
                }
            }
        }
    }
}

@Composable
private fun BoardGrid(
    state: SequenceState,
    cellSize: Dp,
    marks: Map<Int, CellMark>,
    revealed: Int?,
    onCellTap: (Int) -> Unit,
) {
    FeltTableSurface(cornerRadius = 8.dp, showRail = false) {
        Column(modifier = Modifier.padding(4.dp)) {
            for (row in 0 until BOARD_SIZE) {
                Row {
                    for (col in 0 until BOARD_SIZE) {
                        val index = SequenceBoard.cellAt(row, col)
                        BoardCell(
                            card = SequenceBoard.cells[index],
                            team = state.chips[index],
                            locked = state.locked[index],
                            mark = marks[index] ?: CellMark.NONE,
                            revealed = index == revealed,
                            size = cellSize,
                            onClick = { onCellTap(index) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardCell(
    card: Card?,
    team: Int,
    locked: Boolean,
    mark: CellMark,
    revealed: Boolean,
    size: Dp,
    onClick: () -> Unit,
) {
    val cornerShape = RoundedCornerShape(size * 0.12f)
    val baseColor = if (card == null) MaterialTheme.colorScheme.primary else Color(0xFFFFFDF8)
    // Selected-card squares get a heavy outline; squares merely playable this
    // turn get a lighter one. Jack-only squares are lighter still, since a wild
    // jack makes nearly every empty square playable, and removals are red.
    val borderWidth = when (mark) {
        CellMark.SELECTED_PLACE, CellMark.SELECTED_REMOVE -> (size * 0.10f).coerceIn(3.dp, 6.dp)
        CellMark.PLAY -> (size * 0.06f).coerceIn(2.dp, 3.dp)
        CellMark.JACK_PLACE, CellMark.JACK_REMOVE -> 1.5.dp
        CellMark.NONE -> 0.75.dp
    }
    val borderColor = when (mark) {
        CellMark.SELECTED_PLACE -> HighlightAmber
        CellMark.PLAY -> HighlightAmber.copy(alpha = 0.85f)
        CellMark.JACK_PLACE -> HighlightAmber.copy(alpha = 0.45f)
        CellMark.SELECTED_REMOVE -> HighlightRemove
        CellMark.JACK_REMOVE -> HighlightRemove.copy(alpha = 0.6f)
        CellMark.NONE -> if (card == null) WallaceGold.copy(alpha = 0.7f) else Color(0x33000000)
    }
    val tint = when (mark) {
        CellMark.SELECTED_PLACE -> HighlightAmber.copy(alpha = 0.25f)
        CellMark.SELECTED_REMOVE -> HighlightRemove.copy(alpha = 0.2f)
        else -> Color.Transparent
    }

    Box(
        modifier = Modifier
            .size(size)
            .padding(0.5.dp)
            .clip(cornerShape)
            .background(baseColor)
            .background(tint)
            .border(
                // Playable squares are outlined heavily rather than tinted: the
                // outline has to read against a white card, a green corner and
                // a chip sitting on top of it. Scaled off the cell so it stays
                // visible on a small screen without swamping a large one.
                width = borderWidth,
                color = borderColor,
                shape = cornerShape,
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        if (card == null) {
            // Free corner crest, wild for every team.
            Image(
                painter = painterResource(Res.drawable.ic_crest_plg),
                contentDescription = stringResource(Str.gamesc_seq_free_corner),
                modifier = Modifier.size(size * 0.65f),
            )
        } else {
            val suitColor = if (card.suit.isRed) CardRed else CardBlack
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = card.rank.short,
                    fontSize = (size.value * 0.25f).sp,
                    lineHeight = (size.value * 0.26f).sp,
                    fontWeight = FontWeight.Bold,
                    color = suitColor,
                )
                Icon(
                    painter = painterResource(card.suit.iconRes()),
                    contentDescription = card.suit.name,
                    tint = suitColor,
                    modifier = Modifier.size(size * 0.28f),
                )
            }
        }
        if (team != NO_TEAM) {
            val chipColor = TeamColours.getOrElse(team) { Color.Gray }
            // A revealed chip fades to a ghost so the rank and suit beneath it read clearly.
            Canvas(modifier = Modifier.size(size * 0.68f).alpha(if (revealed) 0.12f else 1f)) {
                drawPokerChip(
                    center = center,
                    radius = this.size.minDimension * 0.48f,
                    teamColor = chipColor,
                    locked = locked,
                )
            }
        }
    }
}

/** Inline prompt in the side panel, so the board and the revealed square stay visible. */
@Composable
private fun RemovalConfirmBar(move: RemoveChip, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val under = SequenceBoard.cells.getOrNull(move.cell)?.label.orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(Str.gamesc_seq_confirm_remove, move.card.label, under),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryAction(stringResource(Str.gamesc_seq_confirm_yes)) { onConfirm() }
            TextButton(onClick = onCancel) { Text(stringResource(Str.gamesc_seq_confirm_cancel)) }
        }
    }
}

@Composable
private fun StatusPanel(state: SequenceState, localSeat: Int) {
    val myTeam = state.teamOf(localSeat)
    Column {
        Text(stringResource(Str.gamesc_seq_you_team, myTeam), fontWeight = FontWeight.Bold)
        state.sequencesByTeam.forEachIndexed { team, count ->
            Text(
                text = stringResource(Str.gamesc_seq_team_progress, team, count, state.options.sequencesToWin),
                style = MaterialTheme.typography.bodySmall,
                color = TeamColours.getOrElse(team) { Color.Gray },
            )
        }
        state.winner?.let {
            Text(stringResource(Str.gamesc_seq_team_wins, it), fontWeight = FontWeight.Bold)
        } ?: Text(
            text = if (state.turn == localSeat) {
                stringResource(Str.gamesc_your_turn)
            } else {
                stringResource(Str.gamesc_seat_playing, state.turn)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun HandStrip(
    state: SequenceState,
    seat: Int,
    legal: List<SequenceMove>,
    selected: Card?,
    cardWidth: Dp,
    onSelect: (Card) -> Unit,
    onExchange: (ExchangeDeadCard) -> Unit,
) {
    val hand = state.hands.getOrNull(seat).orEmpty()
    val playable = legal.mapNotNull {
        when (it) {
            is PlaceChip -> it.card
            is RemoveChip -> it.card
            is ExchangeDeadCard -> it.card
        }
    }.toSet()
    val exchanges = legal.filterIsInstance<ExchangeDeadCard>().associateBy { it.card }

    Column {
        Text(stringResource(Str.gamesc_seq_your_hand), style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            hand.forEach { card ->
                org.prolibertate.games.ui.common.PlayingCardView(
                    card = card,
                    width = cardWidth,
                    selected = card == selected,
                    enabled = card in playable,
                    // A jack's power comes from its artwork, which these cards
                    // do not have, so spell it out on the face instead.
                    caption = jackCaption(card),
                    onClick = {
                        val dead = exchanges[card]
                        if (dead != null) onExchange(dead) else onSelect(card)
                    },
                )
            }
        }
        selected?.let { card ->
            Text(
                text = when {
                    isTwoEyedJack(card) ->
                        stringResource(Str.gamesc_seq_hint_wild, card.label)

                    isOneEyedJack(card) ->
                        stringResource(Str.gamesc_seq_hint_remove, card.label)

                    else -> stringResource(Str.gamesc_seq_hint_play, card.label)
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
