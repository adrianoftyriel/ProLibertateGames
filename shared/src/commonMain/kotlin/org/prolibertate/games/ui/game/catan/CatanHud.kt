package org.prolibertate.games.ui.game.catan

import org.prolibertate.games.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.prolibertate.games.i18n.Str

import org.prolibertate.games.i18n.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * The heads-up display pieces of the landscape Katan screen: the controls the
 * Catan Universe match screen uses (see docs/RE-catan-universe.md), redrawn in
 * 2D. Stateless, like everything in CatanPanels.kt: values in, lambdas out.
 */

/** A round HUD button: a glyph or short word, optionally with a one-word caption. */
@Composable
fun HudRoundButton(
    glyph: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    enabled: Boolean = true,
    primary: Boolean = false,
    tint: Color = Color.Unspecified,
    diameter: Dp = 56.dp,
    onClick: () -> Unit,
) {
    HudRoundButtonShell(
        modifier = modifier,
        caption = caption,
        enabled = enabled,
        primary = primary,
        tint = tint,
        diameter = diameter,
        onClick = onClick,
    ) { ink ->
        Text(glyph, color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

/** A round HUD button rendered with a vector drawable [iconRes]. */
@Composable
fun HudRoundButton(
    iconRes: DrawableResource,
    modifier: Modifier = Modifier,
    caption: String? = null,
    enabled: Boolean = true,
    primary: Boolean = false,
    tint: Color = Color.Unspecified,
    diameter: Dp = 56.dp,
    onClick: () -> Unit,
) {
    HudRoundButtonShell(
        modifier = modifier,
        caption = caption,
        enabled = enabled,
        primary = primary,
        tint = tint,
        diameter = diameter,
        onClick = onClick,
    ) { ink ->
        Icon(
            painter = painterResource(iconRes),
            contentDescription = caption,
            tint = ink,
            modifier = Modifier.size(diameter * 0.48f),
        )
    }
}

@Composable
private fun HudRoundButtonShell(
    modifier: Modifier,
    caption: String?,
    enabled: Boolean,
    primary: Boolean,
    tint: Color,
    diameter: Dp,
    onClick: () -> Unit,
    content: @Composable (ink: Color) -> Unit,
) {
    val base = when {
        tint != Color.Unspecified -> tint
        primary -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val alpha = if (enabled) 1f else 0.35f
    val ink = (if (primary || tint != Color.Unspecified) Color.White else MaterialTheme.colorScheme.onSecondaryContainer)
        .copy(alpha = if (enabled) 1f else 0.6f)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(diameter)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            lerp(base, Color.White, 0.14f).copy(alpha = alpha),
                            base.copy(alpha = alpha),
                            lerp(base, Color.Black, 0.16f).copy(alpha = alpha),
                        ),
                    ),
                )
                .border(2.dp, Color(0x55000000), CircleShape)
                .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            content(ink)
        }
        // Always laid out, so the button column never changes height.
        Text(caption ?: "\u00A0", fontSize = 10.sp, maxLines = 1)
    }
}

/**
 * The left-hand build column: one icon per piece. **Drag one onto the board** and
 * release over a lit spot to stage it; or tap to arm the board and tap a spot. The
 * column reports pointer positions in window coordinates so the screen can find the
 * spot under the finger whatever the board's zoom and pan.
 */
@Composable
fun HudBuildColumn(
    kinds: List<BuildKind>,
    canBuild: Set<BuildKind>,
    armed: BuildKind?,
    modifier: Modifier = Modifier,
    onTap: (BuildKind) -> Unit,
    onDragStart: (BuildKind, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        kinds.forEach { kind ->
            BuildChip(kind, enabled = kind in canBuild, armed = armed == kind, onTap, onDragStart, onDrag, onDragEnd)
        }
    }
}

@Composable
private fun BuildChip(
    kind: BuildKind,
    enabled: Boolean,
    armed: Boolean,
    onTap: (BuildKind) -> Unit,
    onDragStart: (BuildKind, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
) {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val start by rememberUpdatedState(onDragStart)
    val move by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onDragEnd)
    val tap by rememberUpdatedState(onTap)
    val shape = RoundedCornerShape(12.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(shape)
                .background(
                    when {
                        armed -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (enabled) 1f else 0.35f)
                    },
                )
                .border(2.dp, Color(0x55000000), shape)
                .onGloballyPositioned { coords = it }
                .pointerInput(enabled, kind) {
                    if (!enabled) return@pointerInput
                    detectDragGestures(
                        onDragStart = { local ->
                            coords?.localToWindow(local)?.let { start(kind, it) }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            coords?.localToWindow(change.position)?.let { move(it) }
                        },
                        onDragEnd = { end() },
                        onDragCancel = { end() },
                    )
                }
                .then(if (enabled) Modifier.clickable { tap(kind) } else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(kind.iconRes()),
                contentDescription = CatanHudGlyphs.label(kind),
                tint = (if (armed) Color.White else MaterialTheme.colorScheme.onSecondaryContainer)
                    .copy(alpha = if (enabled) 1f else 0.45f),
                modifier = Modifier.size(24.dp),
            )
        }
        Text(CatanHudGlyphs.label(kind), fontSize = 10.sp, maxLines = 1)
    }
}

/** Vector icons and captions of the build column. */
object CatanHudGlyphs {
        fun iconRes(kind: BuildKind): DrawableResource = kind.iconRes()

    fun of(kind: BuildKind): String = when (kind) {
        BuildKind.ROAD -> "━"
        BuildKind.SETTLEMENT -> "⌂"
        BuildKind.CITY -> "▲"
        BuildKind.WALL -> "▦"
        BuildKind.KNIGHT -> "♞"
        BuildKind.SHIP -> "⛵"
        BuildKind.RAID -> "⚔"
        BuildKind.DIG -> "⛏"
        BuildKind.WONDER -> "✦"
        BuildKind.BRIDGE -> "🌉"
    }

    fun label(kind: BuildKind): String = when (kind) {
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
}

/** ✓ beside ✗: confirm or cancel a staged placement. Always laid out; enabled only while something is staged. */
@Composable
fun HudConfirmButtons(
    staged: Boolean,
    modifier: Modifier = Modifier,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        HudRoundButton(Res.drawable.ic_catan_hud_confirm, caption = CatanText.CONFIRM_BUILD, enabled = staged, tint = Color(0xFF2E7D32), diameter = 48.dp, onClick = onConfirm)
        HudRoundButton(Res.drawable.ic_catan_hud_cancel, caption = CatanText.CANCEL_BUILD, enabled = staged, tint = Color(0xFFC62828), diameter = 48.dp, onClick = onCancel)
    }
}

/**
 * Pan with one finger, pinch to zoom, like the Universe board camera. The content
 * is drawn through a graphics layer, so taps inside it arrive already in the
 * content's own coordinates and the board's hit-testing needs no changes.
 */
@Composable
fun ZoomPanBox(
    modifier: Modifier = Modifier,
    minScale: Float = 1f,
    maxScale: Float = 6f,
    content: @Composable () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(0.dp))
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(minScale, maxScale)
                    val centre = Offset(size.width / 2f, size.height / 2f)
                    // The content point under the fingers stays under them while zooming; then pan.
                    val world = (centroid - centre - offset) / scale
                    val next = centroid - centre - world * newScale + pan
                    val maxX = size.width * (newScale - 1f) / 2f
                    val maxY = size.height * (newScale - 1f) / 2f
                    offset = Offset(next.x.coerceIn(-maxX, maxX), next.y.coerceIn(-maxY, maxY))
                    scale = newScale
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

/** A small caption pill, for the drag hint and the staged-move text. */
@Composable
fun HudPill(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Color.White,
        fontSize = 12.sp,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xCC000000))
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

/**
 * The landscape screen, laid out like the Catan Universe match view:
 *
 * ```
 * ┌ player strip ───────────────────────────────────────────────┐
 * │ prompt + dice                                               │
 * │ [build]            the island (pinch / pan)        [✓] [✕]  │
 * │ [column]                                                    │
 * │ [log]       ┌ your cards ┐                  [buy][play] [⇄][●]│
 * └─────────────┴────────────┴───────────────────────────────────┘
 * ```
 *
 * Everything here is wiring around the existing panels; the island is handed in as [board].
 */
@Composable
fun CatanHud(
    state: org.prolibertate.games.game.catan.CatanState,
    seats: CatanSeats,
    style: CatanStyle,
    actions: CatanActions,
    prompt: String,
    notice: String?,
    legal: List<org.prolibertate.games.game.catan.CatanMove>,
    localSeat: Int,
    targets: BoardTargets,
    pointsOf: (Int) -> Int,
    staged: org.prolibertate.games.game.catan.CatanMove?,
    dragKind: BuildKind?,
    dragAt: Offset?,
    showLog: Boolean,
    boardCoords: LayoutCoordinates?,
    building: BuildKind?,
    onBoardCoords: (LayoutCoordinates) -> Unit,
    onToggleLog: () -> Unit,
    onArm: (BuildKind) -> Unit,
    onDragStart: (BuildKind, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onConfirm: () -> Unit,
    onCancelStaged: () -> Unit,
    onRoll: () -> Unit,
    onEndTurn: () -> Unit,
    onEndFreeRoads: () -> Unit,
    onEndSmith: () -> Unit,
    onRepickSetup: () -> Unit,
    onBuyCard: () -> Unit,
    onPlayCard: () -> Unit,
    onTrade: () -> Unit,
    onImprove: () -> Unit,
    onProgress: () -> Unit,
    onTbActions: () -> Unit = {},
    onEndTbKnights: () -> Unit = {},
    onEndWagon: () -> Unit = {},
    onBoostWagon: () -> Unit = {},
    board: @Composable (Modifier) -> Unit,
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        HudPlayerStrip(state, seats, pointsOf, style)
        // Cities & Knights: the ship and the improvement levels are as much part
        // of the game as the scores, so they sit with them rather than in a panel
        // this layout does not have room for.
        if (state.isCk) CatanBarbarians(state, Modifier.padding(horizontal = 8.dp), style)
        if (state.isTb) CatanTbStrip(state, localSeat, Modifier.padding(horizontal = 8.dp), style)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // The island fills the whole area; controls float over its sea margin.
            ZoomPanBox(Modifier.fillMaxSize().padding(start = 64.dp, end = 64.dp, top = 30.dp, bottom = 44.dp)) {
                board(Modifier.onGloballyPositioned(onBoardCoords))
            }

            // What is going on, and the dice. Two lines, always.
            Row(
                Modifier.align(Alignment.TopCenter).padding(horizontal = 64.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
                    .padding(horizontal = 8.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = notice ?: prompt,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (notice != null) MaterialTheme.colorScheme.error else Color.Unspecified,
                    minLines = 2,
                    maxLines = 2,
                    modifier = Modifier.weight(1f),
                )
                CatanDice(state.lastDice, ck = state.isCk, event = state.ck?.eventDie)
            }

            // Left: pieces to drag onto the island.
            HudBuildColumn(
                kinds = actions.buildKinds,
                canBuild = actions.canBuild,
                armed = building,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 6.dp),
                onTap = onArm,
                onDragStart = onDragStart,
                onDrag = onDrag,
                onDragEnd = onDragEnd,
            )

            // Right, middle: the card actions.
            Column(
                Modifier.align(Alignment.CenterEnd).padding(end = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (actions.ck) {
                    HudRoundButton(Res.drawable.ic_catan_hud_improve, caption = CatanText.IMPROVE, enabled = actions.canImprove, diameter = 44.dp, onClick = onImprove)
                    HudRoundButton(Res.drawable.ic_catan_hud_cards, caption = CatanText.CARDS_SHORT, enabled = actions.canPlayProgress, diameter = 44.dp, onClick = onProgress)
                } else {
                    HudRoundButton(Res.drawable.ic_ui_add, caption = CatanText.BUY_SHORT, enabled = actions.canBuyCard, diameter = 44.dp, onClick = onBuyCard)
                    HudRoundButton(Res.drawable.ic_catan_hud_cards, caption = CatanText.CARDS_SHORT, enabled = actions.canPlayCard, diameter = 44.dp, onClick = onPlayCard)
                }
                if (actions.tb) {
                    HudRoundButton("★", caption = CatanText.TB_ACTIONS_SHORT, enabled = actions.canTbActions, diameter = 44.dp, onClick = onTbActions)
                }
                if (actions.canBoostWagon) {
                    HudRoundButton("+2", caption = CatanText.BOOST, enabled = true, diameter = 44.dp, onClick = onBoostWagon)
                }
            }

            // Bottom centre: your cards.
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp, start = 80.dp, end = 270.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                    .horizontalScroll(rememberScrollState())
                    .padding(6.dp),
            ) { CatanHand(state, localSeat) }

            // Bottom left: the log.
            Column(Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = 4.dp)) {
                if (showLog) {
                    Surface(
                        modifier = Modifier.padding(bottom = 6.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        tonalElevation = 4.dp,
                    ) {
                        CatanLog(state, Modifier.padding(8.dp).height(150.dp).width(260.dp))
                    }
                }
                HudRoundButton(Res.drawable.ic_catan_hud_log, caption = CatanText.LOG_BUTTON, diameter = 40.dp, onClick = onToggleLog)
            }

            // Bottom right: place / cancel a lined-up piece, trade, and the turn button.
            Row(
                Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                HudConfirmButtons(staged = staged != null, onConfirm = onConfirm, onCancel = onCancelStaged)
                HudRoundButton(Res.drawable.ic_catan_hud_trade, caption = CatanText.TRADE, enabled = actions.canTrade, diameter = 48.dp, onClick = onTrade)
                PrimaryTurnButton(actions, onRoll, onEndTurn, onEndFreeRoads, onEndSmith, onEndTbKnights, onEndWagon, onRepickSetup)
            }

            if (dragKind != null && dragAt == null) HudPill(CatanText.DRAG_HINT, Modifier.align(Alignment.TopCenter))
        }
    }
}

/** The one big button: roll, end the turn, finish roads, or step back from a setup choice. */
@Composable
private fun PrimaryTurnButton(
    actions: CatanActions,
    onRoll: () -> Unit,
    onEndTurn: () -> Unit,
    onEndFreeRoads: () -> Unit,
    onEndSmith: () -> Unit,
    onEndTbKnights: () -> Unit,
    onEndWagon: () -> Unit,
    onRepickSetup: () -> Unit,
) {
    val (iconRes, caption, enabled, click) = when {
        actions.canRoll -> TurnActionSpec(Res.drawable.ic_catan_hud_dice, CatanText.ROLL_SHORT, true, onRoll)
        actions.canEndFreeRoads -> TurnActionSpec(Res.drawable.ic_catan_hud_confirm, CatanText.DONE_SHORT, true, onEndFreeRoads)
        actions.canEndSmith -> TurnActionSpec(Res.drawable.ic_catan_hud_confirm, CatanText.DONE_SHORT, true, onEndSmith)
        actions.canEndTbKnights -> TurnActionSpec(Res.drawable.ic_catan_hud_confirm, CatanText.DONE_SHORT, true, onEndTbKnights)
        actions.canEndWagon -> TurnActionSpec(Res.drawable.ic_catan_hud_confirm, CatanText.DONE_SHORT, true, onEndWagon)
        actions.canRepickSetup -> TurnActionSpec(Res.drawable.ic_ui_undo, CatanText.CANCEL, true, onRepickSetup)
        else -> TurnActionSpec(Res.drawable.ic_catan_hud_end_turn, CatanText.END_SHORT, actions.canEndTurn, onEndTurn)
    }
    HudRoundButton(iconRes, caption = caption, enabled = enabled, primary = true, diameter = 72.dp, onClick = click)
}

private data class TurnActionSpec(
    val iconRes: DrawableResource,
    val caption: String,
    val enabled: Boolean,
    val click: () -> Unit,
)

/** Everyone's colour, name, points and card count in one thin row across the top. */
@Composable
private fun HudPlayerStrip(
    state: org.prolibertate.games.game.catan.CatanState,
    seats: CatanSeats,
    pointsOf: (Int) -> Int,
    style: CatanStyle,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (0 until state.playerCount).forEach { seat ->
            val onTurn = seat == state.turn
            val shape = RoundedCornerShape(10.dp)
            Row(
                Modifier.weight(1f)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(if (onTurn) 2.dp else 1.dp, if (onTurn) MaterialTheme.colorScheme.primary else Color(0x33000000), shape)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SeatCrestBadge(
                    seat = seat,
                    seatColor = style.seats[seat % style.seats.size],
                    outline = style.pieceOutline,
                    size = 15.dp,
                )
                Text(seats.label(seat), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
                // Trade, politics, science: the three improvement levels.
                if (state.isCk) {
                    Text(
                        text = org.prolibertate.games.game.catan.Track.entries.joinToString(" ") {
                            "${CatanText.trackInitial(it)}${org.prolibertate.games.game.catan.CatanCk.improvement(state, seat, it)}"
                        },
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(stringResource(Str.katan_hud_points_cards, pointsOf(seat), state.resourceCount(seat)), fontSize = 12.sp, maxLines = 1)
                    Icon(
                        painter = painterResource(Res.drawable.ic_catan_hud_cards),
                        contentDescription = stringResource(Str.katan_cd_cards),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
    }
}
