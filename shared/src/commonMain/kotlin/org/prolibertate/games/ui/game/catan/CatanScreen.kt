package org.prolibertate.games.ui.game.catan

import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.Plr

import org.prolibertate.games.i18n.pluralStringResource
import org.prolibertate.games.i18n.stringResource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import org.prolibertate.games.game.catan.BuildRoad
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.catan.AcceptTrade
import org.prolibertate.games.game.catan.AqueductChore
import org.prolibertate.games.game.catan.BoostWagonWithGrain
import org.prolibertate.games.game.catan.BuildWonder
import org.prolibertate.games.game.catan.BuyDevCard
import org.prolibertate.games.game.catan.CatanCk
import org.prolibertate.games.game.catan.CatanMove
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.DeclineTrade
import org.prolibertate.games.game.catan.DiscardChore
import org.prolibertate.games.game.catan.DiscardGoods
import org.prolibertate.games.game.catan.DropProgress
import org.prolibertate.games.game.catan.DropProgressChore
import org.prolibertate.games.game.catan.DismissCounters
import org.prolibertate.games.game.catan.EndFreeRoads
import org.prolibertate.games.game.catan.EndSmith
import org.prolibertate.games.game.catan.EndTbKnightPhase
import org.prolibertate.games.game.catan.EndTurn
import org.prolibertate.games.game.catan.EndWagonPhase
import org.prolibertate.games.game.catan.GiveChore
import org.prolibertate.games.game.catan.GiveGoods
import org.prolibertate.games.game.catan.MoveBarbarianSeven
import org.prolibertate.games.game.catan.MoveKnight
import org.prolibertate.games.game.catan.MoveShip
import org.prolibertate.games.game.catan.MoveRobber
import org.prolibertate.games.game.catan.MoveTbKnight
import org.prolibertate.games.game.catan.PickDeckChore
import org.prolibertate.games.game.catan.PlaceNeutralSettlement
import org.prolibertate.games.game.catan.RollDice
import org.prolibertate.games.game.catan.SetupPlace
import org.prolibertate.games.game.catan.SpyChore
import org.prolibertate.games.game.catan.TbVariant
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.theme.LocalHighlightColor

/**
 * Katan, on the island.
 *
 * This composable is only wiring. It reads the match from the controller, holds
 * the handful of purely visual choices (which build mode is armed, which setup
 * settlement is waiting for its road, which dialog is open), and hands
 * everything else to single-purpose pieces:
 *
 * | Concern                        | Where it lives             |
 * | ------------------------------ | -------------------------- |
 * | Colours, sizes, shapes         | [CatanStyle]               |
 * | Every word on screen           | [CatanText]                |
 * | Island → pixels, taps → hexes  | [CatanGeometry]            |
 * | What is tappable, what a tap does | [CatanInteraction]      |
 * | Drawing the island             | [CatanBoardView]           |
 * | Cards, players, dice, buttons  | `CatanPanels.kt`           |
 * | Every dialog                   | `CatanDialogs.kt`          |
 *
 * There are no game rules here: the engine's legal-move list is the only source
 * of what the player may do, so the screen cannot offer a move the rules refuse.
 * See `docs/UI-catan.md` for how to adapt the look and feel.
 */
@Composable
fun CatanScreen(
    controller: MatchController<CatanState, CatanMove>,
    localSeat: Int,
    onExit: () -> Unit,
    seatNames: List<String> = emptyList(),
) {
    val state by controller.state.collectAsState()
    val legal by controller.legalMoves.collectAsState()
    val abandoned by controller.abandoned.collectAsState()
    val notice by controller.notice.collectAsState()

    // Purely visual state. Anything that affects the game goes through submit().
    var building by remember { mutableStateOf<BuildKind?>(null) }
    var setupVertex by remember { mutableStateOf<Int?>(null) }
    var victimChoice by remember { mutableStateOf<TapOutcome.PickRobberVictim?>(null) }
    var showCards by remember { mutableStateOf(false) }
    var showTrade by remember { mutableStateOf(false) }
    var confirmingEnd by remember { mutableStateOf(false) }
    var resultDismissed by remember { mutableStateOf(false) }
    // Cities & Knights: the knight whose menu is open, the one about to move,
    // a progress card waiting for a tap on the board, and the two list dialogs.
    var knightMenu by remember { mutableStateOf<Int?>(null) }
    var movingKnight by remember { mutableStateOf<Int?>(null) }
    var armed by remember { mutableStateOf<ArmedCard?>(null) }
    // Seafarers: the ship that has been picked up and is waiting for somewhere to sail.
    var movingShip by remember { mutableStateOf<Int?>(null) }
    var showImprove by remember { mutableStateOf(false) }
    var showProgress by remember { mutableStateOf(false) }
    // Traders & Barbarians: knight/barbarian movement, actions hub, rules reference, and tutorial.
    var movingTbKnight by remember { mutableStateOf<Int?>(null) }
    var movingBarbarian by remember { mutableStateOf<Int?>(null) }
    var barbarianVictim by remember { mutableStateOf<TapOutcome.PickBarbarianVictim?>(null) }
    var showTbActions by remember { mutableStateOf(false) }
    var showRules by remember { mutableStateOf(false) }
    var tutorialOverride by remember { mutableStateOf<Boolean?>(null) }
    var introDismissed by remember { mutableStateOf(false) }
    var seenTips by remember { mutableStateOf<Set<String>>(emptySet()) }
    // The landscape HUD: a placement waiting for its ✓, the piece being dragged from the
    // build column (and where the finger is, in window pixels), the log popup, and the board.
    var staged by remember { mutableStateOf<CatanMove?>(null) }
    var dragKind by remember { mutableStateOf<BuildKind?>(null) }
    var dragAt by remember { mutableStateOf<Offset?>(null) }
    var showLog by remember { mutableStateOf(false) }
    var boardCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // Catan Universe style: tap a spot on the board and a menu lists what can be built there.
    var menuSpot by remember { mutableStateOf<CatanInteraction.Spot?>(null) }

    val dark = isSystemInDarkTheme()
    val highlight = LocalHighlightColor.current
    val style = remember(dark, highlight) {
        catanStyle(dark).copy(target = highlight, targetSelected = highlight)
    }
    val seats = remember(localSeat, seatNames) { CatanSeats(localSeat, seatNames) }

    // The engine's list changes after every move; drop any selection it no
    // longer supports (a build mode the player can no longer afford, a setup
    // settlement that is no longer pending).
    LaunchedEffect(legal) {
        if (building != null && building !in CatanInteraction.canBuild(legal)) building = null
        if (staged != null && staged !in legal) staged = null
        if (menuSpot != null && CatanInteraction.spotOptions(legal, menuSpot!!).isEmpty()) menuSpot = null
        if (setupVertex != null && legal.none { (it is SetupPlace && it.vertex == setupVertex) || (it is PlaceNeutralSettlement && it.vertex == setupVertex) }) {
            setupVertex = null
        }
        if (movingKnight != null && legal.none { it is MoveKnight && it.from == movingKnight }) movingKnight = null
        if (movingShip != null && legal.none { it is MoveShip && it.from == movingShip }) movingShip = null
        if (movingTbKnight != null && legal.none { it is MoveTbKnight && it.knightId == movingTbKnight }) movingTbKnight = null
        if (movingBarbarian != null && legal.none { it is MoveBarbarianSeven && it.fromEdge == movingBarbarian }) movingBarbarian = null
        armed?.let { card -> if (card.plays.none { it in legal }) armed = null }
        if (legal.isEmpty()) {
            showCards = false
            showTrade = false
            victimChoice = null
            barbarianVictim = null
            showImprove = false
            showProgress = false
            showTbActions = false
            knightMenu = null
            movingKnight = null
            movingTbKnight = null
            movingBarbarian = null
            armed = null
            staged = null
        }
    }

    // A wonder stage needs no tap on the board: choosing it from the menu builds it.
    LaunchedEffect(building) {
        if (building == BuildKind.WONDER) {
            legal.firstOrNull { it is BuildWonder }?.let { controller.submit(it) }
            building = null
        }
    }

    val submit: (CatanMove) -> Unit = { move ->
        controller.submit(move)
        building = null
        setupVertex = null
        victimChoice = null
        barbarianVictim = null
        showCards = false
        showTrade = false
        showImprove = false
        showProgress = false
        showTbActions = false
        knightMenu = null
        movingKnight = null
        movingShip = null
        movingTbKnight = null
        movingBarbarian = null
        armed = null
        staged = null
        dragKind = null
        dragAt = null
        menuSpot = null
    }

    val current = state
    val tutorialEnabled = tutorialOverride ?: (current?.options?.tutorial == true)

    val topBarActions: @Composable () -> Unit = {
        if (current != null) {
            TextButton(
                onClick = {
                    val next = !tutorialEnabled
                    tutorialOverride = next
                    if (next) {
                        seenTips = emptySet()
                        introDismissed = false
                    }
                },
            ) {
                Text(if (tutorialEnabled) CatanText.GUIDE_ON else CatanText.GUIDE_BUTTON)
            }
            TextButton(onClick = { showRules = true }) { Text(CatanText.RULES_BUTTON) }
        }
        TextButton(onClick = { confirmingEnd = true }) { Text(CatanText.END_GAME) }
    }

    if (current == null) {
        ScreenScaffold(title = CatanText.TITLE, onBack = onExit, actions = topBarActions) { modifier ->
            Box(modifier, contentAlignment = Alignment.Center) { Text(CatanText.SETTING_UP) }
            abandoned?.let { CatanAbandonedDialog(it, onExit, controller::dismissAbandoned) }
            if (confirmingEnd) CatanEndGameDialog(onExit) { confirmingEnd = false }
        }
        return
    }

    val targets = CatanInteraction.targets(
        current, legal, building, setupVertex, movingKnight, armed, localSeat, movingShip,
        movingTbKnight = movingTbKnight,
        movingBarbarian = movingBarbarian,
    )
    val ownKnights = current.ck?.knights?.filter { it.owner == localSeat }?.map { it.vertex }?.toSet().orEmpty()
    val devHand = CatanInteraction.devHand(current, localSeat, legal)
    val progressHand = CatanInteraction.progressHand(current, localSeat, legal)
    val playing = current.phase == CatanPhase.PLAYING && legal.isNotEmpty()
    val actions = CatanActions(
        buildKinds = BuildKind.of(current),
        ck = current.isCk,
        canImprove = CatanInteraction.improvable(legal).isNotEmpty(),
        canPlayProgress = progressHand.any { it.playable },
        progressCount = progressHand.size,
        canEndSmith = CatanInteraction.canEndSmith(legal),
        canRoll = CatanInteraction.canRoll(legal),
        canBuild = CatanInteraction.canBuild(legal),
        building = building,
        canBuyCard = CatanInteraction.canBuyDevCard(legal),
        canPlayCard = devHand.any { it.playable },
        canTrade = playing,
        canEndTurn = CatanInteraction.canEndTurn(legal),
        canEndFreeRoads = CatanInteraction.canEndFreeRoads(legal),
        canRepickSetup = setupVertex != null,
        tb = current.isTb,
        canTbActions = current.isTb && (CatanInteraction.hasTbDialogActions(legal) || playing),
        canEndTbKnights = CatanInteraction.canEndTbKnights(legal),
        canEndWagon = CatanInteraction.canEndWagon(legal),
        canBoostWagon = CatanInteraction.canBoostWagon(legal),
        useEventCards = current.tb?.variants?.contains(TbVariant.EVENT_CARDS) == true && !current.isCk,
    )
    val rolledHexes = CatanInteraction.rolledHexes(current)
    val prompt = CatanText.prompt(
        current,
        seats,
        setupVertexChosen = setupVertex != null,
        building = building,
        movingKnight = movingKnight != null || movingTbKnight != null,
        armed = armed?.kind,
        movingShip = movingShip != null || movingBarbarian != null,
    )

    // The context menu only exists in free play with no build mode, move or card in hand.
    val menuIdle = building == null && setupVertex == null && movingKnight == null && movingShip == null &&
        movingTbKnight == null && movingBarbarian == null && armed == null
    val menuSpots = if (menuIdle) CatanInteraction.menuSpots(legal) else CatanInteraction.MenuSpots()
    val menuOptions = menuSpot?.let { if (menuIdle) CatanInteraction.spotOptions(legal, it) else emptyList() }.orEmpty()

    val publicPoints = CatanRules.publicVictoryPoints(current)
    val pointsOf: (Int) -> Int = { seat ->
        if (seat == localSeat) CatanRules.victoryPoints(current, seat) else publicPoints[seat]
    }
    val showTutorialIntro = tutorialEnabled && !introDismissed && current.turnNumber == 0 && !showRules
    val activeTip = if (tutorialEnabled && !showTutorialIntro && !showRules) {
        CatanTutorial.contextualTip(current, localSeat, seenTips)
    } else {
        null
    }

    CompositionLocalProvider(LocalCatanStyle provides style) {
        ScreenScaffold(title = CatanText.TITLE, onBack = onExit, actions = topBarActions) { modifier ->
            BoxWithConstraints(modifier = modifier) {
                // Landscape gets the heads-up display; portrait keeps the stacked layout.
                val wide = maxWidth > maxHeight * 1.1f
                val staging = wide
                // Phones (either way up) get the one-button build menu.
                val compactBuild = !wide || maxWidth < 600.dp

                val pickFromMenu: (CatanInteraction.SpotOption) -> Unit = { option ->
                    menuSpot = null
                    // Landscape lines the piece up for its ✓; portrait builds at once, as a tap in build mode does.
                    if (staging && CatanInteraction.stageableMove(option.move)) staged = option.move else submit(option.move)
                }

                val handle: (TapOutcome) -> Unit = { outcome ->
                    val wait = if (staging) CatanInteraction.stageable(outcome, building) else null
                    when {
                        wait != null -> staged = wait
                        else -> when (outcome) {
                            TapOutcome.Ignored -> Unit
                            is TapOutcome.Submit -> submit(outcome.move)
                            is TapOutcome.PickSetupVertex -> setupVertex = outcome.vertex
                            is TapOutcome.PickRobberVictim -> victimChoice = outcome
                            is TapOutcome.PickKnight -> knightMenu = outcome.vertex
                            is TapOutcome.PickShip -> movingShip = outcome.edge
                            is TapOutcome.PickFirstHex -> armed = armed?.copy(firstHex = outcome.hex)
                            is TapOutcome.PickTbKnight -> movingTbKnight = outcome.knightId
                            is TapOutcome.PickBarbarianEdge -> movingBarbarian = outcome.edge
                            is TapOutcome.PickBarbarianVictim -> barbarianVictim = outcome
                        }
                    }
                }

                val hoverSpot = if (dragKind != null) dragSpot(boardCoords, dragAt, targets) else null
                val stagedSpot = CatanInteraction.spotOf(staged)
                val ghostVertex = hoverSpot?.vertex ?: stagedSpot.vertex
                val ghostEdge = hoverSpot?.edge ?: stagedSpot.edge

                val board: @Composable (Modifier) -> Unit = { boardModifier ->
                    CatanBoardView(
                        state = current,
                        targets = targets,
                        selectedVertex = setupVertex,
                        onVertexTap = {
                            handle(
                                CatanInteraction.onVertexTap(
                                    it, legal, building, setupVertex, movingKnight, armed,
                                    ownKnights = if (legal.isNotEmpty()) ownKnights else emptySet(),
                                ),
                            )
                        },
                        onEdgeTap = {
                            handle(
                                CatanInteraction.onEdgeTap(
                                    it, legal, building, setupVertex, armed, movingShip,
                                    movingTbKnight = movingTbKnight,
                                    movingBarbarian = movingBarbarian,
                                    state = current,
                                ),
                            )
                        },
                        onHexTap = { handle(CatanInteraction.onHexTap(it, legal, armed, current.topo)) },
                        modifier = boardModifier,
                        style = style,
                        rolledHexes = rolledHexes,
                        selectedKnight = movingKnight ?: knightMenu,
                        stagedVertex = ghostVertex,
                        stagedEdge = ghostEdge,
                        stagedSeat = localSeat,
                        menuSpots = menuSpots,
                        menuSpot = menuSpot.takeIf { menuOptions.isNotEmpty() },
                        menuOptions = menuOptions,
                        onSpotTap = { menuSpot = it; staged = null },
                        onMenuPick = pickFromMenu,
                        onMenuDismiss = { menuSpot = null },
                    )
                }
                val players: @Composable (Boolean) -> Unit = { grid ->
                    PlayerCards(current, seats, pointsOf, style, twoPerRow = grid)
                }
                val promptRow: @Composable () -> Unit = {
                    PromptRow(prompt, notice, current)
                }
                val handAndActions: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CatanHand(current, localSeat)
                        CatanActionBar(
                            actions = actions,
                            onRoll = { submit(RollDice()) },
                            onBuild = { building = it },
                            onBuyCard = { legal.firstOrNull { m -> m is BuyDevCard }?.let(submit) },
                            onPlayCard = { showCards = true },
                            onTrade = { showTrade = true },
                            onEndTurn = { legal.firstOrNull { m -> m is EndTurn }?.let(submit) },
                            onEndFreeRoads = {
                                legal.firstOrNull { m -> m is EndFreeRoads }?.let(submit)
                            },
                            onRepickSetup = { setupVertex = null },
                            compact = compactBuild,
                            onImprove = { showImprove = true },
                            onProgress = { showProgress = true },
                            onEndSmith = { legal.firstOrNull { m -> m is EndSmith }?.let(submit) },
                            onTbActions = { showTbActions = true },
                            onEndTbKnights = { legal.firstOrNull { m -> m is EndTbKnightPhase }?.let(submit) },
                            onEndWagon = { legal.firstOrNull { m -> m is EndWagonPhase }?.let(submit) },
                            onBoostWagon = { legal.firstOrNull { m -> m is BoostWagonWithGrain }?.let(submit) },
                        )
                    }
                }

                if (wide) {
                    CatanHud(
                        state = current,
                        seats = seats,
                        style = style,
                        actions = actions,
                        prompt = prompt,
                        notice = notice,
                        legal = legal,
                        localSeat = localSeat,
                        targets = targets,
                        pointsOf = pointsOf,
                        staged = staged,
                        dragKind = dragKind,
                        dragAt = dragAt,
                        showLog = showLog,
                        boardCoords = boardCoords,
                        building = building,
                        onBoardCoords = { boardCoords = it },
                        onToggleLog = { showLog = !showLog },
                        onArm = { kind -> building = if (building == kind) null else kind; staged = null },
                        onDragStart = { kind, at ->
                            building = kind
                            staged = null
                            dragKind = kind
                            dragAt = at
                        },
                        onDrag = { dragAt = it },
                        onDragEnd = {
                            val spot = dragSpot(boardCoords, dragAt, targets)
                            dragKind = null
                            dragAt = null
                            val outcome = when {
                                spot?.vertex != null -> CatanInteraction.onVertexTap(
                                    spot.vertex, legal, building, setupVertex,
                                    ownKnights = if (legal.isNotEmpty()) ownKnights else emptySet(),
                                )
                                spot?.edge != null -> CatanInteraction.onEdgeTap(
                                    spot.edge, legal, building, setupVertex, armed, movingShip,
                                    movingTbKnight = movingTbKnight,
                                    movingBarbarian = movingBarbarian,
                                    state = current,
                                )
                                else -> TapOutcome.Ignored
                            }
                            handle(outcome)
                        },
                        onConfirm = { staged?.let(submit) },
                        onCancelStaged = { staged = null; building = null },
                        onRoll = { submit(RollDice()) },
                        onEndTurn = { legal.firstOrNull { m -> m is EndTurn }?.let(submit) },
                        onEndFreeRoads = { legal.firstOrNull { m -> m is EndFreeRoads }?.let(submit) },
                        onEndSmith = { legal.firstOrNull { m -> m is EndSmith }?.let(submit) },
                        onRepickSetup = { setupVertex = null },
                        onBuyCard = { legal.firstOrNull { m -> m is BuyDevCard }?.let(submit) },
                        onPlayCard = { showCards = true },
                        onTrade = { showTrade = true },
                        onImprove = { showImprove = true },
                        onProgress = { showProgress = true },
                        onTbActions = { showTbActions = true },
                        onEndTbKnights = { legal.firstOrNull { m -> m is EndTbKnightPhase }?.let(submit) },
                        onEndWagon = { legal.firstOrNull { m -> m is EndWagonPhase }?.let(submit) },
                        onBoostWagon = { legal.firstOrNull { m -> m is BoostWagonWithGrain }?.let(submit) },
                        board = { m -> board(m) },
                    )
                } else {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        players(false)
                        if (current.isCk) CatanBarbarians(current, style = style)
                        if (current.isTb) CatanTbStrip(current, localSeat, style = style)
                        promptRow()
                        // Pinch to zoom and drag to pan, as in landscape: a wide Seafarers map is small at fit.
                        ZoomPanBox(Modifier.weight(1f).fillMaxWidth()) {
                            board(Modifier)
                        }
                        handAndActions()
                    }
                }

                if (activeTip != null && abandoned == null && !confirmingEnd && current.phase != CatanPhase.GAME_OVER) {
                    CatanTutorialCoachOverlay(
                        tip = activeTip,
                        onDismiss = { seenTips = seenTips + activeTip.id },
                        onOpenRules = { showRules = true },
                        onDisableTutorial = { tutorialOverride = false },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }

                // The trade board slides up over the bottom of the island (base game; Cities &
                // Knights trades goods and still uses its dialogs).
                val offerToMe = current.pendingTrade?.takeIf {
                    current.phase == CatanPhase.TRADE_PENDING && it.asking == localSeat && !current.isCk
                }
                val boardsAllowed = abandoned == null && !confirmingEnd && current.phase != CatanPhase.GAME_OVER
                if (boardsAllowed && offerToMe != null) {
                    CatanTradeReplyBoard(
                        state = current,
                        seat = localSeat,
                        offer = offerToMe,
                        seats = seats,
                        canAccept = CatanInteraction.tradeResponses(legal).first,
                        onAccept = { submit(AcceptTrade) },
                        onDecline = { submit(DeclineTrade) },
                        onCounter = submit,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        style = style,
                    )
                } else if (boardsAllowed && showTrade && !current.isCk) {
                    CatanTradeBoard(
                        state = current,
                        seat = localSeat,
                        seats = seats,
                        legal = legal,
                        onBank = submit,
                        onOffer = submit,
                        onClose = { showTrade = false },
                        modifier = Modifier.align(Alignment.BottomCenter),
                        style = style,
                    )
                }
            }

            CatanDialogHost(
                state = current,
                seats = seats,
                localSeat = localSeat,
                legal = legal,
                abandoned = abandoned,
                confirmingEnd = confirmingEnd,
                resultDismissed = resultDismissed,
                victimChoice = victimChoice,
                barbarianVictim = barbarianVictim,
                showCards = showCards,
                showTrade = showTrade,
                devHand = devHand,
                knightMenu = knightMenu,
                showImprove = showImprove,
                showProgress = showProgress,
                showTbActions = showTbActions,
                showRules = showRules,
                showTutorialIntro = showTutorialIntro,
                progressHand = progressHand,
                onMoveKnight = { from ->
                    knightMenu = null
                    movingKnight = from
                },
                onArmCard = { card ->
                    showProgress = false
                    armed = card
                },
                onCancelKnight = { knightMenu = null },
                onCancelImprove = { showImprove = false },
                onCancelProgress = { showProgress = false },
                onCancelTbActions = { showTbActions = false },
                onDismissRules = { showRules = false },
                onOpenRules = { showRules = true },
                onFinishIntro = { introDismissed = true },
                onExit = onExit,
                onSubmit = submit,
                onStay = controller::dismissAbandoned,
                onKeepPlaying = { confirmingEnd = false },
                onDismissResult = { resultDismissed = true },
                onCancelVictim = { victimChoice = null },
                onCancelBarbarianVictim = { barbarianVictim = null },
                onCancelCards = { showCards = false },
                onCancelTrade = { showTrade = false },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Layout pieces
// ---------------------------------------------------------------------------

@Composable
private fun PlayerCards(
    state: CatanState,
    seats: CatanSeats,
    pointsOf: (Int) -> Int,
    style: CatanStyle,
    twoPerRow: Boolean,
) {
    val order = (0 until state.playerCount).toList()
    val rows = if (twoPerRow) order.chunked(2) else listOf(order)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { seat ->
                    CatanPlayerCard(
                        state = state,
                        seat = seat,
                        seats = seats,
                        points = pointsOf(seat),
                        modifier = Modifier.weight(1f),
                        style = style,
                        compact = !twoPerRow,
                    )
                }
                // Keep an odd last row's card the same width as the others.
                if (twoPerRow && row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

/**
 * The one line telling the player what is going on, and the dice.
 *
 * **Fixed height.** The text always occupies exactly two lines (padded when it is
 * shorter, clipped when it is longer) and a refused move replaces the prompt
 * rather than adding to it, so this row is the same height whatever is said and
 * the board below it never moves.
 */
@Composable
private fun PromptRow(prompt: String, notice: String?, state: CatanState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = notice ?: prompt,
            style = MaterialTheme.typography.bodyMedium,
            color = if (notice != null) MaterialTheme.colorScheme.error else Color.Unspecified,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        CatanDice(state.lastDice, ck = state.isCk, event = state.ck?.eventDie)
    }
}

/**
 * Chooses which dialog, if any, is showing. Pulled out of [CatanScreen] so the
 * priority order — an ended table beats a result beats a forced discard beats
 * an optional picker — is in one readable place.
 */
@Composable
private fun CatanDialogHost(
    state: CatanState,
    seats: CatanSeats,
    localSeat: Int,
    legal: List<CatanMove>,
    abandoned: String?,
    confirmingEnd: Boolean,
    resultDismissed: Boolean,
    victimChoice: TapOutcome.PickRobberVictim?,
    barbarianVictim: TapOutcome.PickBarbarianVictim?,
    showCards: Boolean,
    showTrade: Boolean,
    devHand: List<DevCardInHand>,
    knightMenu: Int?,
    showImprove: Boolean,
    showProgress: Boolean,
    showTbActions: Boolean,
    showRules: Boolean,
    showTutorialIntro: Boolean,
    progressHand: List<ProgressInHand>,
    onMoveKnight: (Int) -> Unit,
    onArmCard: (ArmedCard) -> Unit,
    onCancelKnight: () -> Unit,
    onCancelImprove: () -> Unit,
    onCancelProgress: () -> Unit,
    onCancelTbActions: () -> Unit,
    onDismissRules: () -> Unit,
    onOpenRules: () -> Unit,
    onFinishIntro: () -> Unit,
    onExit: () -> Unit,
    onSubmit: (CatanMove) -> Unit,
    onStay: () -> Unit,
    onKeepPlaying: () -> Unit,
    onDismissResult: () -> Unit,
    onCancelVictim: () -> Unit,
    onCancelBarbarianVictim: () -> Unit,
    onCancelCards: () -> Unit,
    onCancelTrade: () -> Unit,
) {
    val goodsOffer = state.ck?.goodsOffer
    val tbSeat = CatanRules.currentSeat(state)
    when {
        abandoned != null -> CatanAbandonedDialog(abandoned, onExit, onStay)

        confirmingEnd -> CatanEndGameDialog(onEnd = onExit, onKeepPlaying = onKeepPlaying)

        showRules -> CatanRulesDialog(state.options, onDismissRules)

        showTutorialIntro -> CatanTutorialIntroDialog(state.options, onOpenRules, onFinishIntro)

        state.phase == CatanPhase.GAME_OVER ->
            if (!resultDismissed) CatanGameOverDialog(state, seats, onExit, onDismissResult)

        state.phase == CatanPhase.DISCARDING && state.discardSeat == localSeat ->
            CatanDiscardDialog(
                held = state.resources[localSeat],
                quota = CatanInteraction.discardQuota(state.resourceCount(localSeat)),
                legal = legal,
                onSubmit = onSubmit,
            )

        state.phase == CatanPhase.GOLD && CatanRules.currentSeat(state) == localSeat && legal.isNotEmpty() ->
            CatanGoldDialog(legal, onSubmit)

        state.phase == CatanPhase.TB_CARAVAN_BID && tbSeat == localSeat && legal.isNotEmpty() ->
            CatanCaravanBidDialog(state, localSeat, seats, legal, onSubmit)

        state.phase == CatanPhase.TB_FORCED_TRADE && tbSeat == localSeat ->
            CatanForcedTradeDialog(state, localSeat, onSubmit)

        state.phase == CatanPhase.TB_EVENT_CHOICE && tbSeat == localSeat && legal.isNotEmpty() ->
            CatanEventChoiceDialog(state, seats, legal, onSubmit)

        state.phase == CatanPhase.CHORE && CatanRules.currentSeat(state) == localSeat ->
            ChoreDialog(state, localSeat, legal, onSubmit)

        state.phase == CatanPhase.TRADE_PENDING && goodsOffer != null && goodsOffer.asking == localSeat ->
            CatanGoodsTradeResponseDialog(
                state = state,
                seat = localSeat,
                offer = goodsOffer,
                seats = seats,
                canAccept = CatanInteraction.tradeResponses(legal).first,
                onAccept = { onSubmit(AcceptTrade) },
                onDecline = { onSubmit(DeclineTrade) },
                onCounter = onSubmit,
            )

        state.phase == CatanPhase.TRADE_COUNTERS && goodsOffer != null && state.turn == localSeat && legal.isNotEmpty() ->
            CatanGoodsCounterChoiceDialog(
                counters = CatanInteraction.goodsCounterChoices(state, legal),
                seats = seats,
                onTake = onSubmit,
                onNoDeal = { onSubmit(DismissCounters) },
            )

        state.phase == CatanPhase.TRADE_COUNTERS && state.turn == localSeat && legal.isNotEmpty() ->
            CatanCounterChoiceDialog(
                counters = CatanInteraction.counterChoices(state, legal),
                seats = seats,
                onTake = onSubmit,
                onNoDeal = { onSubmit(DismissCounters) },
            )

        barbarianVictim != null ->
            CatanBarbarianVictimDialog(
                fromEdge = barbarianVictim.fromEdge,
                toEdge = barbarianVictim.toEdge,
                victims = barbarianVictim.victims,
                seats = seats,
                onPick = onSubmit,
                onCancel = onCancelBarbarianVictim,
            )

        victimChoice != null ->
            CatanVictimDialog(
                victims = victimChoice.victims,
                seats = seats,
                onPick = { victim ->
                    onSubmit(
                        if (victimChoice.pirate) {
                            org.prolibertate.games.game.catan.MovePirate(victimChoice.hex, victim)
                        } else {
                            MoveRobber(victimChoice.hex, victim)
                        },
                    )
                },
                onCancel = onCancelVictim,
            )

        knightMenu != null ->
            CatanKnightDialog(
                state = state,
                vertex = knightMenu,
                actions = CatanInteraction.knightActions(legal, knightMenu),
                onDo = onSubmit,
                onMove = onMoveKnight,
                onCancel = onCancelKnight,
            )

        showTbActions ->
            CatanTbActionsDialog(
                state = state,
                localSeat = localSeat,
                seats = seats,
                legal = legal,
                onDo = onSubmit,
                onCancel = onCancelTbActions,
            )

        showImprove ->
            CatanImproveDialog(
                state = state,
                seat = localSeat,
                legal = legal,
                onBuy = onSubmit,
                onCancel = onCancelImprove,
            )

        showProgress ->
            CatanProgressDialog(
                hand = progressHand,
                seats = seats,
                onPlay = onSubmit,
                onArm = onArmCard,
                onCancel = onCancelProgress,
            )

        showCards -> CatanPlayCardDialog(devHand, onPlay = onSubmit, onCancel = onCancelCards)

        showTrade && state.isCk ->
            CatanGoodsTradeDialog(
                state = state,
                seat = localSeat,
                seats = seats,
                legal = legal,
                onBank = onSubmit,
                onOffer = onSubmit,
                onCancel = onCancelTrade,
            )
    }
}

/**
 * The dialog for the chore at the front of the queue, when it is the local
 * player's. Chores that are answered by tapping the board (a city to lose, a
 * metropolis site, a knight to place) have no dialog: the prompt line tells the
 * player what to tap.
 */
@Composable
private fun ChoreDialog(
    state: CatanState,
    localSeat: Int,
    legal: List<CatanMove>,
    onSubmit: (CatanMove) -> Unit,
) {
    val ck = state.ck ?: return
    val check: (List<org.prolibertate.games.game.catan.Good>, (List<org.prolibertate.games.game.catan.Good>) -> CatanMove) -> Boolean =
        { cards, make -> CatanRules.isLegalMove(state, localSeat, make(cards)) }
    when (val chore = ck.chores.firstOrNull()) {
        is DiscardChore -> {
            val quota = minOf(chore.count, CatanCk.goodsCount(state, localSeat))
            CatanGoodsPickDialog(
                title = pluralStringResource(Plr.katan_discard_title, quota, quota),
                intro = pluralStringResource(Plr.katan_discard_intro, quota, quota),
                held = CatanCk.goodsOf(state, localSeat),
                quota = quota,
                confirmLabel = stringResource(Str.katan_discard_confirm),
                selectable = { true },
                allowed = { check(it, ::DiscardGoods) },
                onConfirm = { onSubmit(DiscardGoods(it)) },
            )
        }

        is GiveChore -> {
            val pool = CatanCk.goodsOf(state, localSeat).filterKeys { !chore.commoditiesOnly || it.isCommodity }
            val quota = minOf(chore.count, pool.values.sum())
            CatanGoodsPickDialog(
                title = pluralStringResource(Plr.katan_give_title, quota, quota),
                intro = stringResource(if (chore.commoditiesOnly) Str.katan_give_intro_commodity else Str.katan_give_intro),
                held = pool,
                quota = quota,
                confirmLabel = stringResource(Str.katan_give_confirm),
                selectable = { !chore.commoditiesOnly || it.isCommodity },
                allowed = { check(it, ::GiveGoods) },
                onConfirm = { onSubmit(GiveGoods(it)) },
            )
        }

        is PickDeckChore -> CatanPickDeckDialog(legal) { onSubmit(it) }

        is DropProgressChore -> CatanDropProgressDialog(ck.progressHands[localSeat]) { onSubmit(it) }

        is AqueductChore -> CatanAqueductDialog(legal) { onSubmit(it) }

        is SpyChore -> CatanSpyDialog(ck.progressHands[chore.target], legal) { onSubmit(it) }

        else -> Unit
    }
}

/** The board spot under a dragged finger ([at], in window pixels), or null off the board. */
private fun dragSpot(coords: LayoutCoordinates?, at: Offset?, targets: BoardTargets): CatanInteraction.Spot? {
    if (coords == null || at == null || !coords.isAttached) return null
    val local = coords.windowToLocal(at)
    val layout = CatanGeometry.fit(coords.size.width.toFloat(), coords.size.height.toFloat())
    return CatanInteraction.snap(layout, targets, Pt(local.x, local.y), layout.radius * 1.2f)
}
