package org.prolibertate.games.ui.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import org.prolibertate.games.game.meowdoku.MeowdokuMove
import org.prolibertate.games.game.meowdoku.MeowdokuState
import org.prolibertate.games.game.meowdoku.PlaceCat
import org.prolibertate.games.game.meowdoku.Square
import org.prolibertate.games.game.meowdoku.TakeHint
import org.prolibertate.games.game.meowdoku.TogglePencil
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.LocalEndGameHandle
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.theme.CardRed

private const val TITLE = "Meowdoku"

/**
 * The region colours, one per cat the board can hold.
 *
 * The board never needs two regions of one colour — a side-ten board has ten
 * regions and the palette has ten — so a region's colour is just its id, and
 * nothing has to be computed to keep neighbours apart. The palette reads as
 * watercolour on purpose: cats are dark ink on top of it, and a square the
 * player has crossed over is too.
 */
private val RegionColours = listOf(
    Color(0xFFF2C6C2), // rose
    Color(0xFFF7E0A6), // butter
    Color(0xFFCDE8C5), // mint
    Color(0xFFC5E3F0), // sky
    Color(0xFFD8CDEB), // lilac
    Color(0xFFEBC9A0), // apricot
    Color(0xFFBFE3D0), // spruce
    Color(0xFFF0D7E3), // blossom
    Color(0xFFCFCFE8), // periwinkle
    Color(0xFFE3E7C1), // lime
)

/** What a tap does. The original game has a pencil tool too, and this is it. */
private enum class TapMode { CATS, PENCIL }

/**
 * The puzzle board.
 *
 * Cells are laid out by weight inside a square frame, which keeps the grid
 * exactly as wide as it is tall on any screen, and scales the glyphs with the
 * cell rather than the font setting: a cat is half a square no matter how big
 * the square is.
 */
@Composable
fun MeowdokuScreen(
    controller: MatchController<MeowdokuState, MeowdokuMove>,
    onNewPuzzle: () -> Unit,
    onExit: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val legal by controller.legalMoves.collectAsState()
    val abandoned by controller.abandoned.collectAsState()

    var mode by remember { mutableStateOf(TapMode.CATS) }
    var confirmingEnd by remember { mutableStateOf(false) }

    val endGameAction: @Composable () -> Unit = {
        TextButton(onClick = { confirmingEnd = true }) { Text("End game") }
    }

    val current = state
    if (current == null) {
        ScreenScaffold(title = TITLE, onBack = onExit, actions = endGameAction) { modifier ->
            Box(modifier, contentAlignment = Alignment.Center) { Text("Setting up…") }
            abandoned?.let { LeftBoardDialog(it, onExit, controller::dismissAbandoned) }
            if (confirmingEnd) EndBoardDialog(onExit) { confirmingEnd = false }
        }
        return
    }

    val places = legal.filterIsInstance<PlaceCat>().map { it.square }.toSet()
    val pencils = legal.filterIsInstance<TogglePencil>().map { it.square }.toSet()
    val finished by controller.finished.collectAsState()

    ScreenScaffold(title = TITLE, onBack = onExit, actions = endGameAction) { modifier ->
        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = when {
                    current.solved -> "Found every cat" +
                        if (current.wrongCats == 0) ", not one tap wasted." else ", with ${current.wrongCats} wrong taps."
                    current.lost -> "Out of hearts, with ${current.side - current.catsFound} cats still hiding."
                    mode == TapMode.CATS -> "${current.catsFound} of ${current.side} cats found. Tap where a cat lives."
                    else -> "Tap to cross a square over, or to erase a cross."
                },
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Hearts " + "♥".repeat(current.heartsLeft) +
                    " · Hints " + current.hintsLeft,
                style = MaterialTheme.typography.bodySmall,
            )

            Board(
                state = current,
                places = places,
                pencils = pencils,
                onTap = { square ->
                    when {
                        mode == TapMode.CATS && square in places ->
                            controller.submit(PlaceCat(square))

                        mode == TapMode.PENCIL && square in pencils ->
                            controller.submit(TogglePencil(square))
                    }
                },
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == TapMode.CATS,
                    onClick = { mode = TapMode.CATS },
                    label = { Text("Cats") },
                )
                FilterChip(
                    selected = mode == TapMode.PENCIL,
                    onClick = { mode = TapMode.PENCIL },
                    label = { Text("Pencil") },
                )
                if (TakeHint in legal) {
                    FilterChip(
                        selected = false,
                        onClick = { controller.submit(TakeHint) },
                        label = { Text("Hint") },
                    )
                }
            }

            if (finished) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onNewPuzzle) { Text("New puzzle") }
                    TextButton(onClick = onExit) { Text("Leave") }
                }
            }

            current.log.takeLast(2).forEach {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
        }

        abandoned?.let { LeftBoardDialog(it, onExit, controller::dismissAbandoned) }
        if (confirmingEnd) EndBoardDialog(onExit) { confirmingEnd = false }
    }
}

@Composable
private fun Board(
    state: MeowdokuState,
    places: Set<Square>,
    pencils: Set<Square>,
    onTap: (Square) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        // One cell's edge, so a cat is always about half a square whatever
        // board was dealt.
        val cell = maxWidth / state.side
        Column(modifier = Modifier.aspectRatio(1f)) {
            for (row in 0 until state.side) {
                Row(modifier = Modifier.weight(1f)) {
                    for (col in 0 until state.side) {
                        val square = Square(row, col)
                        CellView(
                            square = square,
                            state = state,
                            tappable = square in places || square in pencils,
                            glyphSize = (cell.value * 0.55f).sp,
                            modifier = Modifier.weight(1f),
                            onTap = { onTap(square) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CellView(
    square: Square,
    state: MeowdokuState,
    tappable: Boolean,
    glyphSize: TextUnit,
    modifier: Modifier,
    onTap: () -> Unit,
) {
    val isCat = square in state.cats
    val isMark = square in state.marks
    val justWrong = state.lastWrong && state.lastSquare == square
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .border(1.dp, Color(0x33000000))
            .background(RegionColours[state.regionOf(square) % RegionColours.size])
            .then(
                if (justWrong) Modifier.border(3.dp, CardRed) else Modifier
            )
            .clickable(enabled = tappable) { onTap() },
        contentAlignment = Alignment.Center,
    ) {
        when {
            isCat -> Text("🐱", fontSize = glyphSize)
            isMark -> Text(
                "✕",
                color = Color(0xAA1C1B1F),
                fontWeight = FontWeight.Bold,
                fontSize = glyphSize,
            )
        }
    }
}

@Composable
private fun EndBoardDialog(onEnd: () -> Unit, onKeepPlaying: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepPlaying,
        title = { Text("End this game?") },
        text = { Text("The board is left as it stands.") },
        confirmButton = {
            val handle = LocalEndGameHandle.current
            TextButton(onClick = { handle.end(); onEnd() }) { Text("End the game") }
        },
        dismissButton = { TextButton(onClick = onKeepPlaying) { Text("Keep playing") } },
    )
}

@Composable
private fun LeftBoardDialog(notice: String, onExit: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text("The game has ended") },
        text = { Text(notice) },
        confirmButton = { TextButton(onClick = onExit) { Text("Leave the game") } },
        dismissButton = { TextButton(onClick = onStay) { Text("Look at the board") } },
    )
}
