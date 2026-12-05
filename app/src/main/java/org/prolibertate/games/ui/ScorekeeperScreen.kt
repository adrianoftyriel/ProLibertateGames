package org.prolibertate.games.ui

import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.prolibertate.games.R
import org.prolibertate.games.net.ScorekeeperSession
import org.prolibertate.games.net.ScorekeeperSession.Role
import org.prolibertate.games.score.AddPlayer
import org.prolibertate.games.score.AddRound
import org.prolibertate.games.score.ClearSheet
import org.prolibertate.games.score.DeleteRound
import org.prolibertate.games.score.EditRound
import org.prolibertate.games.score.MovePlayer
import org.prolibertate.games.score.RemovePlayer
import org.prolibertate.games.score.RenamePlayer
import org.prolibertate.games.score.ScorePlayer
import org.prolibertate.games.score.ScoreSheet
import org.prolibertate.games.score.ScoringMode
import org.prolibertate.games.score.ScorekeeperRepository
import org.prolibertate.games.score.SheetOp
import org.prolibertate.games.score.StartSheet
import org.prolibertate.games.ui.theme.IconBadge
import org.prolibertate.games.ui.theme.ScoreNegativeDark
import org.prolibertate.games.ui.theme.ScoreNegativeLight
import org.prolibertate.games.ui.theme.ScorePositiveDark
import org.prolibertate.games.ui.theme.ScorePositiveLight
import kotlin.math.roundToInt

/**
 * A pencil for games the app does not deal, laid out as the paper it replaces:
 * a column per player with their name at the head, a row per round running down
 * the page, and the running total ruled off at the foot.
 *
 * The bottom row is always the one being filled in. Finish it and it is written
 * down, and a fresh empty row opens above the totals for the next round.
 *
 * The sheet can be shared. Sharing makes this device the host of a
 * [ScorekeeperSession]; joining makes it a guest of somebody else's. Either way
 * every change is a [SheetOp] — applied here when the sheet is only this
 * device's, and handed to the session when it is not — so the grid below does
 * not need to know which of the three it is drawing.
 */
@Composable
fun ScorekeeperScreen(
    repository: ScorekeeperRepository,
    session: ScorekeeperSession,
    playerName: String,
    keepScreenOn: Boolean = false,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()

    // The flag lives on the view, so it is set for exactly as long as this
    // screen is composed and cleared on the way out.
    val view = LocalView.current
    DisposableEffect(view, keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    // Read once, then held here and written through. Reading the sheet back out
    // of storage on every change would put a DataStore round trip between a
    // keystroke and the digit appearing, which is how a field loses characters.
    var loaded by remember { mutableStateOf(false) }
    var local by remember { mutableStateOf(ScoreSheet()) }
    LaunchedEffect(Unit) {
        local = repository.sheet.first()
        loaded = true
    }
    val recentNames by repository.recentNames.collectAsState(initial = emptyList())
    val nameUsed: (String) -> Unit = { name -> scope.launch { repository.rememberName(name) } }

    val shared by session.state.collectAsState()
    val role = shared.role
    var joining by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    var confirmNewGame by remember { mutableStateOf(false) }

    // A session lives exactly as long as this screen does: leaving it ends the
    // sharing, and with it the links.
    DisposableEffect(Unit) { onDispose { session.stop() } }

    // What the host shares is the host's own sheet, so it is the one kept. A
    // phone killed mid-game comes back to the sheet as the guests last saw it.
    LaunchedEffect(shared.sheet, role) {
        if (role == Role.HOST) repository.save(shared.sheet)
    }

    // Coming back to the screen after the phone was put down. A guest has missed
    // whatever the host did in the meantime, and may have lost its link while the
    // radio slept, so it asks again — the same thing a game table does.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) session.sync()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val sheet = if (role == Role.NONE) local else shared.sheet

    val change: (SheetOp) -> Unit = { op ->
        if (role == Role.NONE) {
            val next = op.applyTo(local)
            local = next
            scope.launch { repository.save(next) }
        } else {
            session.edit(op)
        }
    }

    // Stops whatever is going on with the network and goes back to this
    // device's own sheet — which, for a host, is the one it has been keeping.
    val leaveSharing: () -> Unit = {
        if (role == Role.HOST) local = shared.sheet
        session.stop()
        joining = false
        showShare = false
    }

    BackHandler(enabled = role == Role.GUEST || joining) { leaveSharing() }

    ScreenScaffold(
        title = when (role) {
            Role.GUEST -> stringResource(R.string.score_title_guest, shared.hostName)
            Role.HOST -> stringResource(R.string.score_title_host)
            Role.NONE -> stringResource(R.string.score_title)
        },
        onBack = { if (role == Role.GUEST || joining) leaveSharing() else onBack() },
        actions = {
            when (role) {
                Role.NONE -> if (sheet.started && !joining) {
                    // A sheet already on the go is no reason to hide the way to
                    // somebody else's.
                    IconButton(onClick = { joining = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ui_wifi),
                            contentDescription = stringResource(R.string.score_cd_join_shared),
                        )
                    }
                    IconButton(onClick = {
                        session.startHosting(playerName, local)
                        showShare = true
                    }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ui_share),
                            contentDescription = stringResource(R.string.score_cd_share_sheet),
                        )
                    }
                    IconButton(onClick = { confirmNewGame = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ui_delete),
                            contentDescription = stringResource(R.string.score_cd_new_game),
                        )
                    }
                }

                Role.HOST -> {
                    TextButton(onClick = { showShare = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ui_share),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            when {
                                shared.requests.isNotEmpty() -> stringResource(R.string.score_host_waiting, shared.requests.size)
                                shared.guests.isNotEmpty() -> "${shared.guests.size}"
                                else -> stringResource(R.string.score_host_sharing)
                            }
                        )
                    }
                    if (sheet.started) {
                        IconButton(onClick = { confirmNewGame = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ui_delete),
                                contentDescription = stringResource(R.string.score_cd_new_game),
                            )
                        }
                    }
                }

                // Rubbing out the sheet is the host's to do; a guest can leave
                // and nothing more drastic.
                Role.GUEST -> {
                    IconButton(onClick = { session.sync() }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ui_sync),
                            contentDescription = stringResource(R.string.score_cd_sync),
                        )
                    }
                    IconButton(onClick = leaveSharing) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ui_leave),
                            contentDescription = stringResource(R.string.score_cd_leave),
                        )
                    }
                }
            }
        },
    ) { modifier ->
        // Nothing is drawn until the stored sheet has been read, so a game in
        // progress does not flash the "how many are playing" pane first.
        when {
            !loaded -> Box(modifier = modifier)

            role == Role.GUEST && (shared.awaiting || shared.refused || !sheet.started) ->
                WaitingPane(modifier = modifier, shared = shared, onLeave = leaveSharing)

            role == Role.GUEST -> Column(modifier = modifier) {
                ConnectionBanner(shared = shared, onSync = { session.sync() })
                Scoring(Modifier.weight(1f), sheet, change, recentNames, nameUsed)
            }

            joining && role == Role.NONE ->
                JoinPane(modifier = modifier, session = session, shared = shared, playerName = playerName)

            !sheet.started -> SetupPane(
                modifier = modifier,
                recentNames = recentNames,
                onStart = { count, mode, names ->
                    change(StartSheet(count, mode, names))
                    // Last first, so the list reads in seating order.
                    names.reversed().forEach(nameUsed)
                },
                onJoin = { joining = true },
            )

            else -> Scoring(modifier, sheet, change, recentNames, nameUsed)
        }
    }

    if (confirmNewGame) {
        AlertDialog(
            onDismissRequest = { confirmNewGame = false },
            title = { Text(stringResource(R.string.score_new_game_title)) },
            text = {
                Text(
                    stringResource(
                        if (role == Role.HOST) R.string.score_new_game_body_host else R.string.score_new_game_body
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmNewGame = false
                    change(ClearSheet)
                }) { Text(stringResource(R.string.score_new_game_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmNewGame = false }) { Text(stringResource(R.string.score_new_game_cancel)) }
            },
        )
    }

    // Asked over whatever else is on screen, one at a time.
    if (role == Role.HOST) {
        shared.requests.firstOrNull()?.let { request ->
            JoinRequestDialog(
                request = request,
                onAllow = { session.allow(request.id) },
                onDeny = { session.deny(request.id) },
            )
        }
        // Not under a request: two dialogs stacked is how an answer gets missed.
        if (showShare && shared.requests.isEmpty()) {
            ShareDialog(
                shared = shared,
                onRemove = { session.remove(it) },
                onStop = leaveSharing,
                onClose = { showShare = false },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Setting the table
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetupPane(
    modifier: Modifier,
    recentNames: List<String>,
    onStart: (Int, ScoringMode, List<String>) -> Unit,
    onJoin: () -> Unit,
) {
    var count by remember { mutableStateOf(ScoreSheet.DEFAULT_PLAYERS) }
    var mode by remember { mutableStateOf(ScoringMode.ROUNDS) }
    // -1 while the options are showing; otherwise the seat being named.
    var naming by remember { mutableStateOf(-1) }
    val names = remember { mutableStateListOf<String>() }

    if (naming >= 0) {
        NamePane(
            modifier = modifier,
            seat = naming,
            count = count,
            name = names.getOrElse(naming) { "" },
            // Offered once only: two players on one sheet with the same name
            // are indistinguishable.
            suggestions = recentNames.filter { recent ->
                names.withIndex().none { (seat, taken) ->
                    seat != naming && taken.trim().equals(recent.trim(), ignoreCase = true)
                }
            },
            onName = { typed ->
                while (names.size <= naming) names.add("")
                names[naming] = typed
            },
            onBack = { naming -= 1 },
            onNext = {
                if (naming + 1 < count) {
                    naming += 1
                } else {
                    onStart(count, mode, List(count) { names.getOrElse(it) { "" }.trim() })
                }
            },
        )
        return
    }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.score_setup_intro),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(stringResource(R.string.score_setup_how), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = mode == ScoringMode.ROUNDS,
                onClick = { mode = ScoringMode.ROUNDS },
                label = { Text(stringResource(R.string.score_mode_rounds)) },
            )
            FilterChip(
                selected = mode == ScoringMode.TALLY,
                onClick = { mode = ScoringMode.TALLY },
                label = { Text(stringResource(R.string.score_mode_tally)) },
            )
            FilterChip(
                selected = mode == ScoringMode.YAHTZEE,
                onClick = { mode = ScoringMode.YAHTZEE },
                label = { Text(stringResource(R.string.score_mode_yahtzee)) },
            )
        }
        Text(
            text = stringResource(
                when (mode) {
                    ScoringMode.ROUNDS -> R.string.score_mode_rounds_desc
                    ScoringMode.TALLY -> R.string.score_mode_tally_desc
                    ScoringMode.YAHTZEE -> R.string.score_mode_yahtzee_desc
                }
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(stringResource(R.string.score_setup_how_many), style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            (ScoreSheet.MIN_PLAYERS..ScoreSheet.MAX_PLAYERS).forEach { value ->
                FilterChip(
                    selected = value == count,
                    onClick = { count = value },
                    label = { Text("$value") },
                )
            }
        }
        Text(
            text = stringResource(R.string.score_setup_names_hint),
            style = MaterialTheme.typography.bodySmall,
        )
        PrimaryAction(text = stringResource(R.string.score_setup_next)) { naming = 0 }
        OutlinedButton(onClick = onJoin, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.score_setup_join))
        }
    }
}

/** One seat's name, asked for on its own; a blank leaves the seat as "Player N". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NamePane(
    modifier: Modifier,
    seat: Int,
    count: Int,
    name: String,
    suggestions: List<String>,
    onName: (String) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(seat) { focus.requestFocus() }
    val last = seat + 1 >= count
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.score_name_seat, seat + 1, count), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = name,
            onValueChange = onName,
            placeholder = { Text(stringResource(R.string.score_player_n, seat + 1)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = if (last) ImeAction.Done else ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { onNext() }, onDone = { onNext() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
        if (suggestions.isNotEmpty()) {
            Text(stringResource(R.string.score_recent_names), style = MaterialTheme.typography.labelMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                suggestions.forEach { recent ->
                    FilterChip(
                        selected = recent.equals(name.trim(), ignoreCase = true),
                        onClick = { onName(recent) },
                        label = { Text(recent) },
                    )
                }
            }
        }
        PrimaryAction(text = stringResource(if (last) R.string.score_start_scoring else R.string.score_next)) { onNext() }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.score_back)) }
            TextButton(onClick = { onName(""); onNext() }) { Text(stringResource(if (last) R.string.score_skip_start else R.string.score_skip)) }
        }
    }
}

// ---------------------------------------------------------------------------
// The sheet: a column per player, a row per round, totals ruled off at the foot
// ---------------------------------------------------------------------------

@Composable
private fun Scoring(
    modifier: Modifier,
    sheet: ScoreSheet,
    onOp: (SheetOp) -> Unit,
    recentNames: List<String>,
    onNameUsed: (String) -> Unit,
) {
    when (sheet.mode) {
        ScoringMode.TALLY -> TallySheet(modifier, sheet, onOp, recentNames, onNameUsed)
        ScoringMode.YAHTZEE -> YahtzeeScoreSheet(modifier, sheet, onOp, recentNames, onNameUsed)
        ScoringMode.ROUNDS -> Sheet(modifier, sheet, onOp, recentNames, onNameUsed)
    }
}

@Composable
private fun Sheet(
    modifier: Modifier,
    sheet: ScoreSheet,
    onOp: (SheetOp) -> Unit,
    recentNames: List<String>,
    onNameUsed: (String) -> Unit,
) {
    // One scroll state shared by the head, the rows and the totals, so all three
    // move together: a column and the name over it must never come apart. Every
    // row is built the same way and is therefore exactly the same width, which
    // is what lets them share it.
    val columns = rememberScrollState()
    val rows = rememberScrollState()

    // The row being filled in, and — when a round is being corrected instead —
    // the one under correction. Points are held as the text that was typed
    // until the row is finished, so a half-typed "-" is not a number yet.
    val pending = remember { mutableStateMapOf<Int, String>() }
    val correction = remember { mutableStateMapOf<Int, String>() }
    var correcting by remember { mutableStateOf(-1) }
    var renaming by remember { mutableStateOf(-1) }
    // Which cell the ± button flips: the last one typed into.
    var lastTyped by remember { mutableStateOf(-1) }
    // The cell to put the cursor in when a round is opened by tapping it.
    var focusPlayer by remember { mutableStateOf(-1) }
    // Bumped when a round is finished, to put the cursor back in the first cell
    // of the row that is now being filled in.
    var nextRoundFocus by remember { mutableStateOf(0) }

    val editing = if (correcting >= 0) correction else pending

    // Opens a round for correction. Both the round number and any of its cells
    // come through here, so tapping a score edits that score directly.
    val startCorrection: (Int, Int) -> Unit = { index, focus ->
        correcting = index
        correction.clear()
        sheet.rounds[index].deltas.forEach { (id, points) -> correction[id] = points.toString() }
        lastTyped = -1
        focusPlayer = focus
    }

    // Keep the row being filled in in view when a round is written down.
    LaunchedEffect(sheet.rounds.size) { rows.animateScrollTo(rows.maxValue) }

    // On a shared sheet somebody else can delete the round being corrected from
    // under it. There is then nothing to correct, and the row it was in is gone.
    LaunchedEffect(sheet.rounds.size) {
        if (correcting >= sheet.rounds.size) {
            correcting = -1
            correction.clear()
        }
    }

    val drag = rememberColumnDrag(sheet = sheet, onOp = onOp)
    val leaderScore = leaderScoreOf(sheet)

    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.score_sheet_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 6.dp),
        )

        // The head: names, and a column to add another player.
        GridRow(
            sheet = sheet,
            scroll = columns,
            height = HEAD_HEIGHT,
            drag = drag,
            leading = {
                HeadCell(text = "", modifier = Modifier.width(ROUND_COLUMN).height(HEAD_HEIGHT))
            },
            trailing = {
                AddColumnCell(
                    enabled = sheet.players.size < ScoreSheet.MAX_PLAYERS,
                    onClick = { onOp(AddPlayer) },
                )
            },
        ) { index, player ->
            HeadCell(
                text = sheet.displayName(player),
                dragging = index == drag.index,
                showDragHandle = true,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { renaming = player.id }
                    .pointerInput(player.id) {
                        detectDragGestures(
                            onDragStart = { drag.start(player.id) },
                            onDragEnd = { drag.end() },
                            onDragCancel = { drag.cancel() },
                            onDrag = { change, delta ->
                                // Consumed here so the sheet does not scroll
                                // sideways under the finger as well.
                                change.consume()
                                drag.move(delta.x)
                            },
                        )
                    },
            )
        }

        // The rounds, and the row being filled in at the bottom of them.
        Box(modifier = Modifier.weight(1f).verticalScroll(rows)) {
            Column(modifier = Modifier.horizontalScroll(columns)) {
                sheet.rounds.forEachIndexed { index, round ->
                    val underCorrection = index == correcting
                    val striped = index % 2 == 1
                    GridRow(
                        sheet = sheet,
                        scroll = null,
                        height = ROW_HEIGHT,
                        drag = drag,
                        leading = {
                            RoundLabel(
                                text = "${index + 1}",
                                selected = underCorrection,
                                onClick = {
                                    if (underCorrection) {
                                        correcting = -1
                                    } else {
                                        startCorrection(index, -1)
                                    }
                                },
                            )
                        },
                        trailing = { EmptyCell(width = ADD_COLUMN, height = ROW_HEIGHT) },
                    ) { _, player ->
                        if (underCorrection) {
                            PointsField(
                                text = correction[player.id].orEmpty(),
                                autoFocus = focusPlayer == player.id,
                                onText = {
                                    correction[player.id] = it
                                    lastTyped = player.id
                                },
                            )
                        } else {
                            PointsCell(
                                text = signed(round.deltas[player.id]),
                                striped = striped,
                                onClick = { startCorrection(index, player.id) },
                            )
                        }
                    }
                }

                // Always the last row: what has not been written down yet.
                val pendingStriped = sheet.rounds.size % 2 == 1
                GridRow(
                    sheet = sheet,
                    scroll = null,
                    height = ROW_HEIGHT,
                    drag = drag,
                    leading = {
                        RoundLabel(
                            text = "${sheet.rounds.size + 1}",
                            selected = correcting < 0,
                            onClick = { correcting = -1 },
                        )
                    },
                    trailing = { EmptyCell(width = ADD_COLUMN, height = ROW_HEIGHT) },
                ) { index, player ->
                    if (correcting >= 0) {
                        // A round is being corrected above; what is typed here
                        // is kept, but only one row is edited at a time.
                        PointsCell(
                            text = pending[player.id].orEmpty(),
                            muted = true,
                            striped = pendingStriped,
                        )
                    } else {
                        PointsField(
                            text = pending[player.id].orEmpty(),
                            autoFocus = index == 0 && nextRoundFocus > 0,
                            focusRequest = nextRoundFocus,
                            onText = {
                                pending[player.id] = it
                                lastTyped = player.id
                            },
                        )
                    }
                }
            }
        }

        // Ruled off at the foot, where the one number anybody looks up lives.
        GridRow(
            sheet = sheet,
            scroll = columns,
            height = TOTAL_HEIGHT,
            drag = drag,
            leading = {
                HeadCell(
                    text = "Σ",
                    modifier = Modifier.width(ROUND_COLUMN).height(TOTAL_HEIGHT),
                )
            },
            trailing = { EmptyCell(width = ADD_COLUMN, height = TOTAL_HEIGHT) },
        ) { _, player ->
            val total = sheet.total(player.id)
            TotalCell(total = total, isLeader = leaderScore != null && total == leaderScore)
        }

        ActionBar(
            roundNumber = if (correcting >= 0) correcting + 1 else sheet.rounds.size + 1,
            correcting = correcting >= 0,
            canFinish = amountsAsPoints(editing).isNotEmpty(),
            canFlip = editing[lastTyped].orEmpty().toIntOrNull() != null,
            onFlip = { editing[lastTyped] = flipSign(editing[lastTyped].orEmpty()) },
            onFinish = {
                if (correcting >= 0) {
                    onOp(EditRound(correcting, amountsAsPoints(correction)))
                    correcting = -1
                    correction.clear()
                } else {
                    onOp(AddRound(amountsAsPoints(pending)))
                    pending.clear()
                }
                nextRoundFocus += 1
                lastTyped = -1
                focusPlayer = -1
            },
            onDelete = {
                onOp(DeleteRound(correcting))
                correcting = -1
                correction.clear()
                lastTyped = -1
                focusPlayer = -1
            },
            onCancel = {
                correcting = -1
                correction.clear()
                lastTyped = -1
                focusPlayer = -1
            },
        )
    }

    val renamed = sheet.players.firstOrNull { it.id == renaming }
    if (renamed != null) {
        RenameDialog(
            sheet = sheet,
            player = renamed,
            recentNames = recentNames,
            onNameUsed = onNameUsed,
            onName = { onOp(RenamePlayer(renamed.id, it)) },
            onRemove = {
                onOp(RemovePlayer(renamed.id))
                renaming = -1
            },
            onDismiss = { renaming = -1 },
        )
    }
}

// ---------------------------------------------------------------------------
// Tally: points scored by anybody, whenever
// ---------------------------------------------------------------------------

/**
 * A card per player with their running total and quick buttons, and the entries
 * so far listed underneath, newest first. Each entry is a one-player row on the
 * sheet, so tapping one in the list takes it back off.
 */
@Composable
private fun TallySheet(
    modifier: Modifier,
    sheet: ScoreSheet,
    onOp: (SheetOp) -> Unit,
    recentNames: List<String>,
    onNameUsed: (String) -> Unit,
) {
    var renaming by remember { mutableStateOf(-1) }
    val leaderScore = leaderScoreOf(sheet)
    val dark = isSystemInDarkTheme()

    Column(modifier = modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.score_tally_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        sheet.players.forEach { player ->
            val total = sheet.total(player.id)
            val isLeader = leaderScore != null && total == leaderScore
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (isLeader) {
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                ),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isLeader) {
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f).clickable { renaming = player.id },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (isLeader) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ui_crown),
                                contentDescription = stringResource(R.string.score_cd_leader),
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = sheet.displayName(player),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = total.toString(),
                        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(56.dp),
                        textAlign = TextAlign.Center,
                    )
                    OutlinedButton(onClick = { onOp(AddRound(mapOf(player.id to -1))) }) { Text("−1") }
                    Button(onClick = { onOp(AddRound(mapOf(player.id to 1))) }) { Text("+1") }
                    AmountBox(onAmount = { onOp(AddRound(mapOf(player.id to it))) })
                }
            }
        }
        OutlinedButton(
            onClick = { onOp(AddPlayer) },
            enabled = sheet.players.size < ScoreSheet.MAX_PLAYERS,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_ui_add),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.score_add_player))
        }

        Text(stringResource(R.string.score_entries), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        if (sheet.rounds.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconBadge(
                        iconRes = R.drawable.ic_ui_scorepad,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        size = 40.dp,
                        iconSize = 20.dp,
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.score_nothing_yet),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.score_nothing_yet_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        sheet.rounds.indices.reversed().forEach { index ->
            val entry = sheet.rounds[index].deltas.entries.firstOrNull()
            val who = entry?.let { e -> sheet.players.firstOrNull { it.id == e.key } }
            if (entry != null && who != null) {
                val deltaText = signed(entry.value)
                val deltaColor = when {
                    entry.value > 0 -> if (dark) ScorePositiveDark else ScorePositiveLight
                    entry.value < 0 -> if (dark) ScoreNegativeDark else ScoreNegativeLight
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOp(DeleteRound(index)) }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${index + 1}. ${sheet.displayName(who)}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = deltaText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = deltaColor,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_ui_undo),
                            contentDescription = stringResource(R.string.score_cd_undo_entry),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }

    val renamed = sheet.players.firstOrNull { it.id == renaming }
    if (renamed != null) {
        RenameDialog(
            sheet = sheet,
            player = renamed,
            recentNames = recentNames,
            onNameUsed = onNameUsed,
            onName = { onOp(RenamePlayer(renamed.id, it)) },
            onRemove = {
                onOp(RemovePlayer(renamed.id))
                renaming = -1
            },
            onDismiss = { renaming = -1 },
        )
    }
}

/**
 * A number box that scores whatever is typed into it. Tapping it brings up the
 * number pad at once; Done on the pad adds the amount and clears the box. The
 * ± inside flips the sign, since not every number pad has a minus.
 */
@Composable
private fun AmountBox(onAmount: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val submit = {
        text.toIntOrNull()?.let(onAmount)
        text = ""
    }
    Row(
        modifier = Modifier
            .width(96.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = text,
            onValueChange = { text = sanitiseAmount(it) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.weight(1f),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.Center) {
                    if (text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.score_pts),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                        )
                    }
                    field()
                }
            },
        )
        if (text.toIntOrNull() != null) {
            Text(
                text = "±",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.clickable { text = flipSign(text) }.padding(horizontal = 6.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Dragging a column into a different place
// ---------------------------------------------------------------------------

/**
 * A column being dragged along the head of the sheet.
 *
 * The sheet is deliberately left alone until the finger lifts: the columns move
 * on screen as the drag passes them, but the positions the gesture is working
 * from cannot shift underneath it. The sheet and the callback are read through
 * [rememberUpdatedState] because the gesture handlers outlive the composition
 * that created them — without that, a drag would be applied to whatever the
 * sheet looked like when the head was first drawn, throwing away a name typed
 * since.
 */
@Composable
private fun rememberColumnDrag(sheet: ScoreSheet, onOp: (SheetOp) -> Unit): ColumnDrag {
    val widthPx = with(LocalDensity.current) { PLAYER_COLUMN.toPx() }
    val currentSheet by rememberUpdatedState(sheet)
    val commit by rememberUpdatedState(onOp)
    return remember { ColumnDrag(widthPx, { currentSheet }, { commit(it) }) }
}

private class ColumnDrag(
    private val widthPx: Float,
    private val sheet: () -> ScoreSheet,
    private val commit: (SheetOp) -> Unit,
) {
    /** Which column is under the finger, or -1 when nothing is being dragged. */
    var index by mutableStateOf(-1)
        private set
    private var offset by mutableStateOf(0f)

    private fun landing(): Int {
        val last = sheet().players.lastIndex
        if (index < 0 || last < 0) return -1
        return (index + (offset / widthPx).roundToInt()).coerceIn(0, last)
    }

    fun start(playerId: Int) {
        index = sheet().players.indexOfFirst { it.id == playerId }
        offset = 0f
    }

    fun move(dx: Float) {
        offset += dx
    }

    fun end() {
        val from = index
        val to = landing()
        index = -1
        offset = 0f
        val moved = sheet().players.getOrNull(from)
        if (moved != null && to >= 0 && to != from) commit(MovePlayer(moved.id, to))
    }

    fun cancel() {
        index = -1
        offset = 0f
    }

    /**
     * How far a column sits from where it belongs. The dragged one follows the
     * finger; the ones it has passed step aside to show where it would land.
     */
    fun shiftOf(column: Int): Float {
        if (index < 0) return 0f
        if (column == index) return offset
        val to = landing()
        return when {
            index < to && column in (index + 1)..to -> -widthPx
            index > to && column in to until index -> widthPx
            else -> 0f
        }
    }
}

// ---------------------------------------------------------------------------
// The grid itself
// ---------------------------------------------------------------------------

/**
 * One line of the sheet: a leading cell, a cell per player, a trailing cell.
 *
 * Head, rounds and totals all come through here, which is what guarantees they
 * are the same width — they share a scroll state, and a row that measured
 * differently would slide out of step with the rest.
 *
 * [scroll] is null for rows that already sit inside a scrolling column.
 */
@Composable
private fun GridRow(
    sheet: ScoreSheet,
    scroll: ScrollState?,
    height: Dp,
    drag: ColumnDrag,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    cell: @Composable (index: Int, player: ScorePlayer) -> Unit,
) {
    Row(
        modifier = Modifier
            .height(height)
            .then(if (scroll != null) Modifier.horizontalScroll(scroll) else Modifier),
    ) {
        leading()
        sheet.players.forEachIndexed { index, player ->
            Box(
                modifier = Modifier
                    .width(PLAYER_COLUMN)
                    .height(height)
                    // Over its neighbours while it is being dragged, so it
                    // passes across them rather than under.
                    .zIndex(if (index == drag.index) 1f else 0f)
                    .graphicsLayer { translationX = drag.shiftOf(index) },
            ) {
                cell(index, player)
            }
        }
        trailing()
    }
}

@Composable
private fun HeadCell(
    text: String,
    modifier: Modifier = Modifier,
    dragging: Boolean = false,
    showDragHandle: Boolean = false,
) {
    Box(
        modifier = modifier
            .then(if (dragging) Modifier.shadow(4.dp) else Modifier)
            .background(
                if (dragging) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            )
            .border(Dp.Hairline, MaterialTheme.colorScheme.outline)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (showDragHandle) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_ui_drag_handle),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(12.dp).alpha(0.45f),
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun AddColumnCell(enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .width(ADD_COLUMN)
            .height(HEAD_HEIGHT)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(Dp.Hairline, MaterialTheme.colorScheme.outline)
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_ui_add),
            contentDescription = stringResource(R.string.score_cd_add_player),
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
            },
            modifier = Modifier.size(20.dp),
        )
    }
}

/** The round number down the left edge. Tapping it opens that round for correction. */
@Composable
private fun RoundLabel(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .width(ROUND_COLUMN)
            .height(ROW_HEIGHT)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            )
            .border(Dp.Hairline, MaterialTheme.colorScheme.outline)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun PointsCell(
    text: String,
    muted: Boolean = false,
    striped: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val dark = isSystemInDarkTheme()
    val cellBg = if (striped) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surface
    }
    val textColor = when {
        muted -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
        text.startsWith("+") -> if (dark) ScorePositiveDark else ScorePositiveLight
        text.startsWith("-") || text.startsWith("−") -> if (dark) ScoreNegativeDark else ScoreNegativeLight
        else -> MaterialTheme.colorScheme.onSurface
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(cellBg)
            .border(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
            color = textColor,
            maxLines = 1,
        )
    }
}

/** A cell being typed into. Blank means nothing entered; a typed 0 is kept and shown. */
@Composable
private fun PointsField(
    text: String,
    onText: (String) -> Unit,
    autoFocus: Boolean = false,
    focusRequest: Int = 0,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(autoFocus, focusRequest) { if (autoFocus) focus.requestFocus() }
    BasicTextField(
        value = text,
        onValueChange = { onText(sanitiseAmount(it)) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            fontFeatureSettings = "tnum",
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxSize().focusRequester(focus),
        decorationBox = { field ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (text.isEmpty()) {
                    Text(
                        text = "0",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                    )
                }
                field()
            }
        },
    )
}

@Composable
private fun TotalCell(total: Int, isLeader: Boolean = false) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (isLeader) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            )
            .border(Dp.Hairline, MaterialTheme.colorScheme.outline),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(MaterialTheme.colorScheme.outline)
                .align(Alignment.TopCenter),
        )
        Row(
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (isLeader) {
                Icon(
                    painter = painterResource(R.drawable.ic_ui_crown),
                    contentDescription = stringResource(R.string.score_cd_leader),
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = total.toString(),
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = if (isLeader) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun EmptyCell(width: Dp, height: Dp) {
    Box(modifier = Modifier.width(width).height(height).background(Color.Transparent))
}

// ---------------------------------------------------------------------------
// Below the sheet
// ---------------------------------------------------------------------------

@Composable
private fun ActionBar(
    roundNumber: Int,
    correcting: Boolean,
    canFinish: Boolean,
    canFlip: Boolean,
    onFlip: () -> Unit,
    onFinish: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Not every keyboard offers a minus on its number pad, and taking
            // points away has to work on all of them.
            OutlinedButton(onClick = onFlip, enabled = canFlip) { Text("±") }
            Button(
                onClick = onFinish,
                enabled = canFinish,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(if (correcting) R.string.score_save_round else R.string.score_finish_round, roundNumber))
            }
        }
        if (correcting) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.score_cancel)) }
                TextButton(onClick = onDelete) { Text(stringResource(R.string.score_delete_round, roundNumber)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RenameDialog(
    sheet: ScoreSheet,
    player: ScorePlayer,
    recentNames: List<String>,
    onNameUsed: (String) -> Unit,
    onName: (String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Closing the dialog is what files the name away, so a name is remembered
    // once rather than once per keystroke.
    val finish = {
        onNameUsed(player.name)
        onDismiss()
    }
    val taken = sheet.players.filter { it.id != player.id }.map { it.name.trim().lowercase() }
    val suggestions = recentNames.filter { it.trim().lowercase() !in taken }
    AlertDialog(
        onDismissRequest = finish,
        title = { Text(stringResource(R.string.score_rename_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = player.name,
                    onValueChange = onName,
                    placeholder = { Text(sheet.displayName(player)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (suggestions.isNotEmpty()) {
                    Text(stringResource(R.string.score_recent_names), style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        suggestions.forEach { name ->
                            FilterChip(
                                selected = name.equals(player.name.trim(), ignoreCase = true),
                                onClick = { onName(name) },
                                label = { Text(name) },
                            )
                        }
                    }
                }
                TextButton(
                    onClick = onRemove,
                    // The last two columns stay: a sheet needs somebody on it.
                    enabled = sheet.players.size > ScoreSheet.MIN_PLAYERS,
                ) { Text(stringResource(R.string.score_remove_player)) }
            }
        },
        confirmButton = { TextButton(onClick = finish) { Text(stringResource(R.string.score_done)) } },
    )
}

// ---------------------------------------------------------------------------

private val ROUND_COLUMN = 40.dp
private val PLAYER_COLUMN = 88.dp
private val ADD_COLUMN = 44.dp
private val HEAD_HEIGHT = 48.dp
private val ROW_HEIGHT = 44.dp
private val TOTAL_HEIGHT = 56.dp

/** Keeps a points field to a number, optionally negative, as it is typed. */
private fun sanitiseAmount(raw: String): String {
    val negative = raw.startsWith("-")
    val digits = raw.filter { it.isDigit() }.take(5)
    return if (negative) "-$digits" else digits
}

private fun flipSign(text: String): String {
    val value = text.toIntOrNull() ?: return text
    return (-value).toString()
}

/** The typed cells as points. Blanks and a lone minus drop out; a typed 0 stays. */
private fun amountsAsPoints(amounts: Map<Int, String>): Map<Int, Int> =
    amounts.mapNotNull { (id, text) -> text.toIntOrNull()?.let { id to it } }.toMap()

/** Not entered shows as an empty cell; an entered 0 shows as 0. */
private fun signed(points: Int?): String = when {
    points == null -> ""
    points > 0 -> "+$points"
    else -> points.toString()
}

private fun leaderScoreOf(sheet: ScoreSheet): Int? {
    if (sheet.rounds.isEmpty()) return null
    val totals = sheet.players.map { sheet.total(it.id) }
    val max = totals.maxOrNull() ?: return null
    return if (totals.any { it != max } || max > 0) max else null
}
