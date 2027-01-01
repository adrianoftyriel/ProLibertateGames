package org.prolibertate.games.ui.game.starfarers

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.starfarers.EncounterCategory
import org.prolibertate.games.game.starfarers.SfMove
import org.prolibertate.games.game.starfarers.SfPhase
import org.prolibertate.games.game.starfarers.StarfarersState
import org.prolibertate.games.i18n.LocalAppStrings
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.stringResource
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.game.catan.ZoomPanBox
import org.prolibertate.games.ui.theme.LocalHighlightColor

private data class PendingEncounterOutcome(
    val title: String,
    val category: EncounterCategory,
    val choiceLabel: String,
    val outcomeMessage: String,
    val flightSpeed: Int?,
)

/**
 * Top-level Starfarers of Katan match screen.
 *
 * Purely declarative wiring around [StarfarersBoardView], [StarfarersInteraction],
 * panels, dialogs, rules reference, and guided tutorial. Every legal action derives
 * directly from [MatchController.legalMoves].
 */
@Composable
fun StarfarersScreen(
    controller: MatchController<StarfarersState, SfMove>,
    localSeat: Int,
    onExit: () -> Unit,
    seatNames: List<String> = emptyList(),
) {
    val state by controller.state.collectAsState()
    val legal by controller.legalMoves.collectAsState()
    val abandoned by controller.abandoned.collectAsState()
    val notice by controller.notice.collectAsState()

    var selectedShipId by remember { mutableStateOf<Int?>(null) }
    var showShipDialog by remember { mutableStateOf(false) }
    var placementMode by remember { mutableStateOf<StarfarersInteraction.BuildPlacementMode?>(null) }
    var showBuildDialog by remember { mutableStateOf(false) }
    var showTradeDialog by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }
    var showRules by remember { mutableStateOf(false) }
    var showLegend by remember { mutableStateOf(false) }
    var introFocus by remember { mutableStateOf(StarfarersTutorial.BoardFocus.NONE) }
    var awaitingEncounterTitle by remember { mutableStateOf<String?>(null) }
    var awaitingEncounterCategory by remember { mutableStateOf<EncounterCategory?>(null) }
    var awaitingEncounterChoice by remember { mutableStateOf("") }
    var encounterOutcome by remember { mutableStateOf<PendingEncounterOutcome?>(null) }
    var inspectedSeat by remember { mutableStateOf<Int?>(null) }
    var confirmingEnd by remember { mutableStateOf(false) }
    var resultDismissed by remember { mutableStateOf(false) }
    var tutorialOverride by remember { mutableStateOf<Boolean?>(null) }
    var introDismissed by remember { mutableStateOf(false) }
    var seenTips by remember { mutableStateOf<Set<String>>(emptySet()) }

    val dark = isSystemInDarkTheme()
    val highlight = LocalHighlightColor.current
    val style = remember(dark, highlight) {
        starfarersStyle(dark).copy(target = highlight)
    }
    val effectiveNames = state?.seatNames?.takeIf { it.isNotEmpty() } ?: seatNames
    val seats = remember(localSeat, effectiveNames) { SfSeats(localSeat, effectiveNames) }

    val submit: (SfMove) -> Unit = { move ->
        controller.submit(move)
        placementMode = null
        showBuildDialog = false
        showTradeDialog = false
        showShipDialog = false
    }

    LaunchedEffect(legal) {
        if (placementMode != null && StarfarersInteraction.legalSpawnNodes(legal, placementMode!!).isEmpty()) {
            placementMode = null
        }
        val activeShips = legal.mapNotNull {
            when (it) {
                is SfMove.MoveShip -> it.shipId
                is SfMove.ResolveHazard -> it.shipId
                is SfMove.LandColonyShip -> it.shipId
                is SfMove.LandTradeShip -> it.shipId
                else -> null
            }
        }.toSet()
        if (selectedShipId != null && selectedShipId !in activeShips) {
            selectedShipId = null
            showShipDialog = false
        }
        if (legal.isEmpty()) {
            showBuildDialog = false
            showTradeDialog = false
            showShipDialog = false
            placementMode = null
        }
    }

    val current = state
    LaunchedEffect(current?.phase, current?.activeEncounter, current?.lastEvent, current?.log?.size) {
        val st = current ?: return@LaunchedEffect
        val title = awaitingEncounterTitle ?: return@LaunchedEffect
        val category = awaitingEncounterCategory ?: return@LaunchedEffect
        if (st.phase != SfPhase.ENCOUNTER && st.activeEncounter == null) {
            val outcome = if (st.phase == SfPhase.GAME_OVER && st.log.size >= 2) {
                // When an encounter wins the game, checkVictory appends a win line after the outcome.
                st.log.dropLast(1).lastOrNull() ?: st.lastEvent
            } else {
                st.lastEvent
            }
            encounterOutcome = PendingEncounterOutcome(
                title = title,
                category = category,
                choiceLabel = awaitingEncounterChoice,
                outcomeMessage = outcome,
                flightSpeed = if (st.phase == SfPhase.FLIGHT) st.lastTotalSpeed else null,
            )
            awaitingEncounterTitle = null
            awaitingEncounterCategory = null
            awaitingEncounterChoice = ""
        }
    }
    val tutorialEnabled = tutorialOverride ?: (current?.options?.tutorial == true)
    val guideLabel = stringResource(Str.sf_btn_guide)
    val rulesLabel = stringResource(Str.sf_btn_rules)
    val endLabel = stringResource(Str.sf_btn_end_game)
    val compactBtnPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)

    val topBarActions: @Composable () -> Unit = {
        if (current != null) {
            TextButton(
                contentPadding = compactBtnPadding,
                onClick = {
                    val next = !tutorialEnabled
                    tutorialOverride = next
                    if (next) {
                        seenTips = emptySet()
                        // On turn 1 reopen the intro carousel; mid-game show coach tips right away.
                        introDismissed = current.turnNumber > 1
                    }
                },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(guideLabel, maxLines = 1)
                    if (tutorialEnabled) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(LocalContentColor.current, CircleShape),
                        )
                    }
                }
            }
            TextButton(contentPadding = compactBtnPadding, onClick = { showLegend = true }) {
                Text("Legend", maxLines = 1)
            }
            TextButton(contentPadding = compactBtnPadding, onClick = { showRules = true }) {
                Text(rulesLabel, maxLines = 1)
            }
        }
        TextButton(contentPadding = compactBtnPadding, onClick = { confirmingEnd = true }) {
            Text(endLabel, maxLines = 1)
        }
    }

    CompositionLocalProvider(LocalStarfarersStyle provides style) {
        if (current == null) {
            ScreenScaffold(title = StarfarersText.title, onBack = onExit, actions = topBarActions) { modifier ->
                Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(Str.sf_lbl_setting_up))
                }
                abandoned?.let { StarfarersAbandonedDialog(it, onExit, controller::dismissAbandoned) }
                if (confirmingEnd) StarfarersEndGameDialog(onExit, { confirmingEnd = false })
            }
            return@CompositionLocalProvider
        }

        val availability = remember(current, localSeat, legal) {
            StarfarersInteraction.actions(current, localSeat, legal)
        }
        val highlights = remember(current, legal, selectedShipId, placementMode) {
            StarfarersInteraction.highlights(current, legal, selectedShipId, placementMode)
        }
        val strings = LocalAppStrings.current
        val prompt = remember(current, localSeat, seats, selectedShipId, strings) {
            StarfarersText.promptFor(current, localSeat, seats, selectedShipId)
        }
        val showIntro = tutorialEnabled && current.turnNumber <= 1 && !introDismissed && current.phase != SfPhase.GAME_OVER && abandoned == null
        val activeTip = remember(current, localSeat, seenTips, tutorialEnabled, introDismissed, strings) {
            if (tutorialEnabled && (introDismissed || current.turnNumber > 1)) {
                StarfarersTutorial.contextualTip(current, localSeat, seenTips)
            } else {
                null
            }
        }
        val activeGuideFocus = when {
            showIntro -> introFocus
            activeTip != null -> activeTip.focus
            else -> StarfarersTutorial.BoardFocus.NONE
        }

        val handleNodeTap: (Int) -> Unit = { nodeId ->
            if (nodeId < 0) {
                selectedShipId = null
                placementMode = null
                showShipDialog = false
            } else {
                when (val result = StarfarersInteraction.onNodeTap(current, legal, nodeId, selectedShipId, placementMode)) {
                    is StarfarersInteraction.TapResult.Submit -> {
                        submit(result.move)
                        if (result.move is SfMove.MoveShip) {
                            selectedShipId = result.move.shipId
                        } else {
                            selectedShipId = null
                        }
                    }
                    is StarfarersInteraction.TapResult.SelectShip -> {
                        selectedShipId = result.shipId
                        showShipDialog = result.openSheet
                    }
                    StarfarersInteraction.TapResult.ClearSelection -> {
                        selectedShipId = null
                        placementMode = null
                        showShipDialog = false
                    }
                    StarfarersInteraction.TapResult.Ignored -> Unit
                }
            }
        }

        ScreenScaffold(title = StarfarersText.title, onBack = onExit, actions = topBarActions) { modifier ->
            BoxWithConstraints(modifier = modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp)) {
                val wide = maxWidth > maxHeight && maxWidth >= 680.dp

                val boardBlock: @Composable (Modifier) -> Unit = { boardMod ->
                    Box(modifier = boardMod) {
                        ZoomPanBox(Modifier.fillMaxSize()) {
                            StarfarersBoardView(
                                state = current,
                                highlights = highlights,
                                onNodeTap = handleNodeTap,
                                modifier = Modifier.fillMaxSize(),
                                style = style,
                                guideFocus = activeGuideFocus,
                                localSeat = localSeat,
                            )
                        }
                        if (showIntro) {
                            StarfarersTutorialIntroDialog(
                                options = current.options,
                                onOpenRules = { showRules = true },
                                onFinish = {
                                    introDismissed = true
                                    introFocus = StarfarersTutorial.BoardFocus.NONE
                                },
                                onFocusChange = { introFocus = it },
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )
                        } else if (activeTip != null && abandoned == null && !confirmingEnd && current.phase != SfPhase.GAME_OVER) {
                            // Anchored BottomCenter so the 4 Alien Outposts along the top row remain visible.
                            StarfarersTutorialCoachOverlay(
                                tip = activeTip,
                                onDismiss = { seenTips = seenTips + activeTip.id },
                                onOpenRules = { showRules = true },
                                onDisableTutorial = { tutorialOverride = false },
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )
                        }
                    }
                }

                val actionBar: @Composable () -> Unit = {
                    StarfarersActionBar(
                        availability = availability,
                        placementMode = placementMode,
                        selectedShipId = selectedShipId,
                        onRoll = { submit(SfMove.RollProduction) },
                        onOpenTrade = { showTradeDialog = true },
                        onOpenBuild = { showBuildDialog = true },
                        onCancelPlacement = { placementMode = null },
                        onStartFlight = { submit(SfMove.StartFlight) },
                        onOpenShipActions = { if (selectedShipId != null) showShipDialog = true },
                        onCancelTrade = { submit(SfMove.CancelTrade) },
                        onEndTurn = { submit(SfMove.EndTurn) },
                    )
                }

                if (wide) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(
                            modifier = Modifier.width(220.dp).fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            StarfarersPlayerStrip(
                                current,
                                seats,
                                vertical = true,
                                onPlayerTap = { inspectedSeat = it },
                            )
                            StarfarersStatusStrip(current, localSeat, prompt, notice, onOpenLog = { showLog = true })
                            StarfarersEventStrip(current.lastEvent, onOpenLog = { showLog = true })
                        }
                        Column(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            boardBlock(Modifier.weight(1f).fillMaxWidth())
                            StarfarersResourceHandBar(current, localSeat)
                            actionBar()
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        StarfarersPlayerStrip(
                            current,
                            seats,
                            vertical = false,
                            onPlayerTap = { inspectedSeat = it },
                        )
                        StarfarersStatusStrip(current, localSeat, prompt, notice, onOpenLog = { showLog = true })
                        StarfarersEventStrip(current.lastEvent, onOpenLog = { showLog = true })
                        boardBlock(Modifier.weight(1f).fillMaxWidth())
                        StarfarersResourceHandBar(current, localSeat)
                        actionBar()
                    }
                }
            }

            // --- Auto-shown & informational dialogs ----------------------------------
            if (showLegend) {
                StarfarersLegendDialog(onDismiss = { showLegend = false }, style = style)
            }
            if (showRules) {
                StarfarersRulesDialog(activeOptions = current.options, onDismiss = { showRules = false })
            }
            if (showLog) {
                StarfarersLogDialog(log = current.log, onDismiss = { showLog = false })
            }
            inspectedSeat?.let { s ->
                StarfarersPlayerInfoDialog(
                    state = current,
                    seat = s,
                    seats = seats,
                    onDismiss = { inspectedSeat = null },
                )
            }
            if (confirmingEnd) {
                StarfarersEndGameDialog(
                    onEnd = onExit,
                    onKeepPlaying = { confirmingEnd = false },
                    isGameOver = current.phase == SfPhase.GAME_OVER,
                )
            }
            abandoned?.let {
                StarfarersAbandonedDialog(it, onExit = onExit, onStay = controller::dismissAbandoned)
            }
            encounterOutcome?.let { outcome ->
                StarfarersEncounterResultDialog(
                    title = outcome.title,
                    category = outcome.category,
                    choiceLabel = outcome.choiceLabel,
                    outcomeMessage = outcome.outcomeMessage,
                    flightSpeed = outcome.flightSpeed,
                    onContinue = { encounterOutcome = null },
                )
            }
            if (current.phase == SfPhase.GAME_OVER && !resultDismissed && abandoned == null && encounterOutcome == null) {
                StarfarersGameOverDialog(
                    state = current,
                    seats = seats,
                    onExit = onExit,
                    onLook = { resultDismissed = true },
                )
            }

            // Interactive phase dialogs (shown only when local seat must act)
            if (abandoned == null && !confirmingEnd && current.phase != SfPhase.GAME_OVER && !showRules && !showLegend && encounterOutcome == null && inspectedSeat == null) {
                when {
                    current.phase == SfPhase.DISCARDING && localSeat in current.pendingDiscards -> {
                        StarfarersDiscardDialog(current, localSeat, onConfirm = submit)
                    }
                    current.phase == SfPhase.STEAL && availability.canSteal -> {
                        StarfarersStealDialog(
                            state = current,
                            seats = seats,
                            targets = StarfarersInteraction.stealTargets(legal),
                            onSteal = submit,
                        )
                    }
                    current.phase == SfPhase.ENCOUNTER && availability.canEncounter -> {
                        StarfarersEncounterDialog(
                            state = current,
                            choices = StarfarersInteraction.encounterChoices(legal),
                            onChoose = { choice ->
                                val enc = current.activeEncounter
                                if (enc != null) {
                                    awaitingEncounterTitle = enc.title
                                    awaitingEncounterCategory = enc.category
                                    awaitingEncounterChoice = enc.choices.getOrElse(choice.choiceIndex) { "" }
                                }
                                submit(choice)
                            },
                        )
                    }
                    current.phase == SfPhase.TRADE_PENDING && availability.canRespondTrade -> {
                        StarfarersTradeReplyDialog(
                            state = current,
                            localSeat = localSeat,
                            seats = seats,
                            legal = legal,
                            onSubmit = submit,
                        )
                    }
                    current.phase == SfPhase.TRADE_COUNTERS && (availability.canAcceptCounter || availability.canCancelTrade) -> {
                        StarfarersTradeCountersDialog(
                            state = current,
                            seats = seats,
                            legal = legal,
                            onSubmit = submit,
                        )
                    }
                    showBuildDialog && current.phase == SfPhase.TRADE_BUILD -> {
                        StarfarersBuildDialog(
                            state = current,
                            localSeat = localSeat,
                            availability = availability,
                            legal = legal,
                            onStartPlacement = { mode ->
                                placementMode = mode
                                showBuildDialog = false
                            },
                            onSubmit = submit,
                            onDismiss = { showBuildDialog = false },
                        )
                    }
                    showTradeDialog && current.phase == SfPhase.TRADE_BUILD -> {
                        StarfarersTradeDialog(
                            state = current,
                            localSeat = localSeat,
                            seats = seats,
                            legal = legal,
                            onSubmit = submit,
                            onDismiss = { showTradeDialog = false },
                        )
                    }
                    showShipDialog && selectedShipId != null -> {
                        val ship = current.ships.firstOrNull { it.id == selectedShipId }
                        if (ship != null) {
                            StarfarersShipActionDialog(
                                state = current,
                                ship = ship,
                                actions = StarfarersInteraction.shipActions(legal, ship.id),
                                onSubmit = submit,
                                onDismiss = { showShipDialog = false },
                            )
                        }
                    }
                }
            }
        }
    }
}
