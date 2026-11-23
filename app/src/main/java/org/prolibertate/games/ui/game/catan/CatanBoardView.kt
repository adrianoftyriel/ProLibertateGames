package org.prolibertate.games.ui.game.catan

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import org.prolibertate.games.game.catan.BuildingType
import org.prolibertate.games.game.catan.CatanBoard
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.NO_PLAYER
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.catan.SeaRules
import org.prolibertate.games.game.catan.Terrain
import org.prolibertate.games.game.catan.TribeChip

/**
 * The island, drawn and tappable.
 *
 * A stateless view: it is handed the state, the parts of the board that are
 * currently tappable ([targets]) and the one setup settlement that is waiting
 * for its road ([selectedVertex]), and it reports taps. It knows no rules; what
 * a tap *means* is decided by [CatanInteraction]. Where things are is decided by
 * [BoardLayout], and what they look like by [CatanStyle], so this file is only
 * the glue between the three.
 *
 * To change how a piece is drawn, edit the matching `draw…` function below. To
 * change a colour or a proportion, edit [CatanStyle] instead.
 */
@Composable
fun CatanBoardView(
    state: CatanState,
    targets: BoardTargets,
    selectedVertex: Int?,
    onVertexTap: (Int) -> Unit,
    onEdgeTap: (Int) -> Unit,
    onHexTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
    style: CatanStyle = LocalCatanStyle.current,
    /** Hexes to light up as having produced on the latest roll. */
    rolledHexes: Set<Int> = emptySet(),
    /** Cities & Knights: the knight whose menu is open or that is about to move. */
    selectedKnight: Int? = null,
    /** A placement lined up but not yet confirmed (or being dragged over): drawn as a solid ghost. */
    stagedVertex: Int? = null,
    stagedEdge: Int? = null,
    /** The seat that will own the staged piece, for its colour. */
    stagedSeat: Int? = null,
    /** Spots that open a context menu when tapped, the one whose menu is open, and its entries. */
    menuSpots: CatanInteraction.MenuSpots = CatanInteraction.MenuSpots(),
    menuSpot: CatanInteraction.Spot? = null,
    menuOptions: List<CatanInteraction.SpotOption> = emptyList(),
    onSpotTap: (CatanInteraction.Spot) -> Unit = {},
    onMenuPick: (CatanInteraction.SpotOption) -> Unit = {},
    onMenuDismiss: () -> Unit = {},
) {
    val measurer = rememberTextMeasurer()
    var size by remember { mutableStateOf(IntSize.Zero) }
    val topo = state.topo
    val layout = remember(size, topo) {
        if (size.width > 0 && size.height > 0) {
            CatanGeometry.fit(size.width.toFloat(), size.height.toFloat(), topo)
        } else {
            null
        }
    }

    // Held in State so the gesture detector, which is only restarted when the
    // layout or targets change, always calls the latest callbacks.
    val vertexTap by rememberUpdatedState(onVertexTap)
    val edgeTap by rememberUpdatedState(onEdgeTap)
    val hexTap by rememberUpdatedState(onHexTap)
    val spotTap by rememberUpdatedState(onSpotTap)

    Box(modifier = modifier.aspectRatio(CatanGeometry.aspect(topo))) {
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .semantics { contentDescription = "Katan island board" }
            .pointerInput(layout, targets, style, menuSpots) {
                detectTapGestures { tap ->
                    val board = layout ?: return@detectTapGestures
                    val at = Pt(tap.x, tap.y)
                    val reach = board.radius * style.tapReach
                    // The pieces that already answer a tap (knights, ships, a build mode's
                    // spots) come first; a tap that misses them opens the spot's menu.
                    val taken = when {
                        targets.tappableVertices.isNotEmpty() ->
                            board.nearestVertex(at, reach, targets.tappableVertices)?.also { vertexTap(it) }

                        targets.edges.isNotEmpty() || targets.ships.isNotEmpty() ->
                            board.nearestEdge(at, reach, targets.edges + targets.ships)?.also { edgeTap(it) }

                        targets.hexes.isNotEmpty() ->
                            // A hex is big: accept a tap anywhere near its middle.
                            board.nearestHex(at, board.radius * 0.95f, targets.hexes)?.also { hexTap(it) }

                        else -> null
                    }
                    if (taken == null) {
                        board.nearestVertex(at, reach, menuSpots.vertices)?.let { spotTap(CatanInteraction.Spot(vertex = it)) }
                            ?: board.nearestEdge(at, reach, menuSpots.edges)?.let { spotTap(CatanInteraction.Spot(edge = it)) }
                            ?: onMenuDismiss()
                    }
                }
            },
    ) {
        val board = layout ?: return@Canvas
        drawRect(color = style.sea)
        drawPorts(state, board, style, measurer)
        drawHexes(state, board, style, measurer)
        drawRolled(rolledHexes, board, style)
        drawRobber(state, board, style)
        drawPirate(state, board, style)
        drawMerchant(state, board, style, measurer)
        drawRoads(state, board, style)
        drawShips(state, board, style)
        drawEdgeTargets(targets, board, style)
        drawShipTargets(targets, board, style)
        drawBuildings(state, board, style)
        drawWalls(state, board, style)
        drawMetropolises(state, board, style)
        drawKnights(state, board, style)
        drawKnightTargets(targets, board, style)
        drawVertexTargets(targets, selectedVertex ?: selectedKnight, board, style)
        drawHexTargets(targets, board, style)
        drawStaged(stagedVertex, stagedEdge, stagedSeat, board, style)
        if (menuSpot != null) drawMenuSpot(menuSpot, board, style)
    }
    val board = layout
    if (board != null && menuSpot != null && menuOptions.isNotEmpty()) {
        val anchor = menuSpot.vertex?.let { board.vertex(it) } ?: menuSpot.edge?.let { board.edgeMidpoint(it) }
        if (anchor != null) {
            // The menu hangs just below the spot, so the finger that tapped it does not cover the entries.
            Box(Modifier.offset { IntOffset(anchor.x.roundToInt(), anchor.y.roundToInt()) }) {
                DropdownMenu(expanded = true, onDismissRequest = onMenuDismiss) {
                    for (option in menuOptions) {
                        DropdownMenuItem(
                            text = { Text("${option.label}  ·  ${option.cost}") },
                            onClick = { onMenuPick(option) },
                        )
                    }
                }
            }
        }
    }
    }
}

/** A ring round the spot whose context menu is open. */
private fun DrawScope.drawMenuSpot(spot: CatanInteraction.Spot, board: BoardLayout, style: CatanStyle) {
    spot.vertex?.let {
        drawCircle(style.targetSelected, board.radius * style.targetRadius * 1.9f, board.vertex(it).offset(), style = Stroke(width = board.radius * 0.1f))
    }
    spot.edge?.let {
        val (a, b) = board.edgeEnds(it)
        drawLine(style.targetSelected, lerp(a, b, 0.1f).offset(), lerp(a, b, 0.9f).offset(), board.radius * style.roadWidth * 2.1f, StrokeCap.Round)
    }
}

// ---------------------------------------------------------------------------
// Terrain and tokens
// ---------------------------------------------------------------------------

private fun DrawScope.drawHexes(
    state: CatanState,
    board: BoardLayout,
    style: CatanStyle,
    measurer: TextMeasurer,
) {
    for (hex in 0 until state.topo.HEX_COUNT) {
        val centre = board.hexCenter(hex)
        val corners = board.hexCorners(hex).map { insetToward(it, centre, style.hexInset) }
        val path = polygon(corners)
        if (state.terrains[hex] == Terrain.SEA) {
            // Open water: only a faint outline, so ships have a grid to sail on.
            drawPath(path, color = style.hexEdge.copy(alpha = 0.12f), style = Stroke(width = board.radius * 0.02f))
            continue
        }
        drawPath(path, color = style.terrain.getValue(state.terrains[hex]))
        drawPath(path, color = style.hexEdge, style = Stroke(width = board.radius * 0.03f))

        val number = state.numbers[hex]
        if (number != 0) drawToken(number, centre, board, style, measurer)
        if (state.terrains[hex] == Terrain.FOG) {
            drawCentered(
                measurer = measurer,
                text = "?",
                at = centre,
                fontPx = board.radius * 0.9f,
                color = style.hexEdge.copy(alpha = 0.7f),
                weight = FontWeight.Bold,
            )
        }
        val sea = state.sea
        val note = when {
            state.terrains[hex] == Terrain.VILLAGE && sea != null -> "${sea.villageCloth.getOrElse(hex) { 0 }} cloth"
            sea != null && sea.canalNumbers.getOrElse(hex) { 0 } != 0 && state.terrains[hex] == Terrain.DESERT ->
                "dug ${sea.canalUnits.getOrElse(hex) { 0 }}/${SeaRules.CANAL_TILE_UNITS}"
            state.terrains[hex] == Terrain.FORTRESS && sea != null -> "fort ${sea.fortress.getOrElse(hex) { 0 }}"
            else -> when (sea?.chips?.getOrNull(hex)) {
                TribeChip.POINT -> "+1 VP"
                TribeChip.HARBOUR -> "3:1"
                TribeChip.GOLD -> "gold"
                else -> null
            }
        }
        if (note != null) {
            drawCentered(
                measurer = measurer,
                text = note,
                at = Pt(centre.x, centre.y + board.radius * 0.62f),
                fontPx = board.radius * 0.26f,
                color = style.tokenInk,
                weight = FontWeight.Bold,
            )
        }
    }
}

/** A bright wash and rim on each hex that paid out, drawn over the terrain and under the pieces. */
private fun DrawScope.drawRolled(hexes: Set<Int>, board: BoardLayout, style: CatanStyle) {
    for (hex in hexes) {
        val centre = board.hexCenter(hex)
        val path = polygon(board.hexCorners(hex).map { insetToward(it, centre, style.hexInset + 0.04f) })
        drawPath(path, color = style.rolled.copy(alpha = 0.28f))
        drawPath(path, color = style.pieceOutline, style = Stroke(width = board.radius * 0.13f))
        drawPath(path, color = style.rolled, style = Stroke(width = board.radius * 0.075f))
    }
}

private fun DrawScope.drawToken(
    number: Int,
    at: Pt,
    board: BoardLayout,
    style: CatanStyle,
    measurer: TextMeasurer,
) {
    val radius = board.radius * style.tokenRadius
    drawCircle(color = style.token, radius = radius, center = at.offset())
    drawCircle(
        color = style.hexEdge,
        radius = radius,
        center = at.offset(),
        style = Stroke(width = board.radius * 0.02f),
    )
    val hot = number == 6 || number == 8
    drawCentered(
        measurer = measurer,
        text = number.toString(),
        at = Pt(at.x, at.y - radius * 0.12f),
        fontPx = board.radius * style.tokenText,
        color = if (hot) style.tokenHotInk else style.tokenInk,
        weight = if (hot) FontWeight.ExtraBold else FontWeight.Bold,
    )
    // One pip per thirty-sixth of the odds, so the likelier numbers read at a glance.
    val pips = CatanBoard.numberOdds(number)
    val pipRadius = radius * 0.075f
    val gap = pipRadius * 2.6f
    val startX = at.x - gap * (pips - 1) / 2f
    for (i in 0 until pips) {
        drawCircle(
            color = if (hot) style.tokenHotInk else style.tokenInk,
            radius = pipRadius,
            center = Offset(startX + i * gap, at.y + radius * 0.52f),
        )
    }
}

private fun DrawScope.drawRobber(state: CatanState, board: BoardLayout, style: CatanStyle) {
    // In Cities & Knights the robber sleeps, drawn faintly, until the barbarians first land.
    val asleep = state.ck?.attacked == false
    val tint = if (asleep) style.robber.copy(alpha = 0.3f) else style.robber
    val rim = Color.White.copy(alpha = if (asleep) 0.25f else 0.7f)
    val hex = board.hexCenter(state.robber)
    // Beside the number token rather than on it, so the number stays readable.
    val x = hex.x + board.radius * 0.5f
    val y = hex.y + board.radius * 0.3f
    val s = board.radius * style.robberSize
    val pawn = Path().apply {
        moveTo(x - s * 0.55f, y + s * 0.9f)
        lineTo(x - s * 0.25f, y - s * 0.15f)
        lineTo(x + s * 0.25f, y - s * 0.15f)
        lineTo(x + s * 0.55f, y + s * 0.9f)
        close()
    }
    drawPath(pawn, color = tint)
    drawCircle(color = tint, radius = s * 0.38f, center = Offset(x, y - s * 0.42f))
    drawPath(pawn, color = rim, style = Stroke(width = s * 0.07f))
    drawCircle(
        color = rim,
        radius = s * 0.38f,
        center = Offset(x, y - s * 0.42f),
        style = Stroke(width = s * 0.07f),
    )
}

// ---------------------------------------------------------------------------
// Harbours
// ---------------------------------------------------------------------------

private fun DrawScope.drawPorts(
    state: CatanState,
    board: BoardLayout,
    style: CatanStyle,
    measurer: TextMeasurer,
) {
    for (port in state.ports) {
        val anchor = board.portAnchor(port.edge)
        val (a, b) = board.edgeEnds(port.edge)
        val tint = port.resource?.let { style.resource.getValue(it) } ?: style.portInk
        // Two piers from the marker to the vertices that can use the harbour.
        for (end in listOf(a, b)) {
            drawLine(
                color = style.portMarker.copy(alpha = 0.9f),
                start = anchor.offset(),
                end = end.offset(),
                strokeWidth = board.radius * 0.07f,
                cap = StrokeCap.Round,
            )
        }
        val radius = board.radius * style.portRadius
        drawCircle(color = style.portMarker, radius = radius, center = anchor.offset())
        drawCircle(
            color = tint,
            radius = radius,
            center = anchor.offset(),
            style = Stroke(width = board.radius * 0.07f),
        )
        // What the harbour trades: a picture of the resource, or "?" for any.
        val iconAt = Pt(anchor.x, anchor.y - radius * 0.27f)
        val iconSize = radius * 0.5f
        val resource = port.resource
        if (resource != null) {
            drawResourceIcon(resource, iconAt, iconSize, tint, style.pieceOutline)
        } else {
            drawCentered(
                measurer = measurer,
                text = "?",
                at = iconAt,
                fontPx = board.radius * style.portText * 1.5f,
                color = style.portInk,
                weight = FontWeight.ExtraBold,
            )
        }
        drawCentered(
            measurer = measurer,
            text = "${port.ratio}:1",
            at = Pt(anchor.x, anchor.y + radius * 0.5f),
            fontPx = board.radius * style.portText,
            color = style.portInk,
            weight = FontWeight.Bold,
        )
    }
}

/**
 * A small pictogram of [resource] centred on [at], about 2·[s] across: a tree,
 * bricks, a sheep, an ear of wheat or a rock. Drawn with paths so there are no
 * image assets to ship or scale.
 */
private fun DrawScope.drawResourceIcon(resource: Resource, at: Pt, s: Float, fill: Color, line: Color) {
    val outline = Stroke(width = s * 0.12f)
    when (resource) {
        Resource.LUMBER -> {
            val crown = Path().apply {
                moveTo(at.x, at.y - s)
                lineTo(at.x + s * 0.8f, at.y + s * 0.3f)
                lineTo(at.x - s * 0.8f, at.y + s * 0.3f)
                close()
            }
            drawRect(color = line, topLeft = Offset(at.x - s * 0.14f, at.y + s * 0.3f), size = Size(s * 0.28f, s * 0.6f))
            drawPath(crown, color = fill)
            drawPath(crown, color = line, style = outline)
        }

        Resource.BRICK -> {
            val w = s * 0.9f
            val h = s * 0.42f
            for ((row, shift) in listOf(0f to 0f, 1f to w * 0.5f)) {
                val top = at.y - h + row * h
                val left = at.x - w + shift - w * 0.25f
                for (col in 0..1) {
                    val x = left + col * w
                    drawRect(color = fill, topLeft = Offset(x, top), size = Size(w, h))
                    drawRect(color = line, topLeft = Offset(x, top), size = Size(w, h), style = outline)
                }
            }
        }

        Resource.WOOL -> {
            for ((dx, dy) in listOf(-0.45f to 0f, 0.1f to -0.25f, 0.5f to 0.05f, 0f to 0.2f)) {
                drawCircle(color = fill, radius = s * 0.42f, center = Offset(at.x + dx * s, at.y + dy * s))
            }
            drawCircle(color = line, radius = s * 0.24f, center = Offset(at.x - s * 0.85f, at.y + s * 0.15f))
            drawRect(color = line, topLeft = Offset(at.x - s * 0.5f, at.y + s * 0.5f), size = Size(s * 0.14f, s * 0.45f))
            drawRect(color = line, topLeft = Offset(at.x + s * 0.3f, at.y + s * 0.5f), size = Size(s * 0.14f, s * 0.45f))
        }

        Resource.GRAIN -> {
            drawLine(color = line, start = Offset(at.x, at.y + s), end = Offset(at.x, at.y - s * 0.7f), strokeWidth = s * 0.14f)
            for (i in 0..2) {
                val y = at.y - s * 0.7f + i * s * 0.5f
                for (side in listOf(-1f, 1f)) {
                    val kernel = Path().apply {
                        moveTo(at.x, y + s * 0.3f)
                        lineTo(at.x + side * s * 0.6f, y - s * 0.05f)
                        lineTo(at.x + side * s * 0.15f, y - s * 0.2f)
                        close()
                    }
                    drawPath(kernel, color = fill)
                    drawPath(kernel, color = line, style = Stroke(width = s * 0.08f))
                }
            }
        }

        Resource.ORE -> {
            val peak = Path().apply {
                moveTo(at.x - s, at.y + s * 0.8f)
                lineTo(at.x - s * 0.3f, at.y - s * 0.6f)
                lineTo(at.x + s * 0.1f, at.y + s * 0.05f)
                lineTo(at.x + s * 0.45f, at.y - s * 0.3f)
                lineTo(at.x + s, at.y + s * 0.8f)
                close()
            }
            drawPath(peak, color = fill)
            drawPath(peak, color = line, style = outline)
        }
    }
}

// ---------------------------------------------------------------------------
// Pieces
// ---------------------------------------------------------------------------

private fun DrawScope.drawRoads(state: CatanState, board: BoardLayout, style: CatanStyle) {
    for (edge in 0 until state.topo.EDGE_COUNT) {
        val owner = state.roads[edge]
        if (owner == NO_PLAYER) continue
        val (a, b) = board.edgeEnds(edge)
        // Pulled in from the ends so adjacent roads do not fuse into a blob.
        val from = lerp(a, b, 0.12f)
        val to = lerp(a, b, 0.88f)
        val width = board.radius * style.roadWidth
        drawLine(
            color = style.pieceOutline,
            start = from.offset(),
            end = to.offset(),
            strokeWidth = width * 1.45f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = style.seats[owner % style.seats.size],
            start = from.offset(),
            end = to.offset(),
            strokeWidth = width,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawBuildings(state: CatanState, board: BoardLayout, style: CatanStyle) {
    for (vertex in 0 until state.topo.VERTEX_COUNT) {
        val building = state.buildings[vertex] ?: continue
        val at = board.vertex(vertex)
        val fill = style.seats[building.owner % style.seats.size]
        val path = when (building.type) {
            BuildingType.SETTLEMENT -> housePath(at, board.radius * style.settlementSize)
            BuildingType.CITY -> cityPath(at, board.radius * style.citySize * 0.8f)
        }
        drawPath(path, color = fill)
        drawPath(path, color = style.pieceOutline, style = Stroke(width = board.radius * 0.045f))
    }
}

/** One gable: a settlement. [s] is its half-width. */
private fun housePath(at: Pt, s: Float): Path = Path().apply {
    moveTo(at.x - s, at.y + s * 0.7f)
    lineTo(at.x - s, at.y - s * 0.1f)
    lineTo(at.x, at.y - s)
    lineTo(at.x + s, at.y - s * 0.1f)
    lineTo(at.x + s, at.y + s * 0.7f)
    close()
}

/** Two gables, the taller on the left: a city. [s] is the unit its outline is scaled by. */
private fun cityPath(at: Pt, s: Float): Path = Path().apply {
    moveTo(at.x - s, at.y + s * 0.7f)
    lineTo(at.x - s, at.y - s * 0.5f)
    lineTo(at.x - s * 0.45f, at.y - s * 1.1f)
    lineTo(at.x + s * 0.1f, at.y - s * 0.5f)
    lineTo(at.x + s * 0.1f, at.y - s * 0.1f)
    lineTo(at.x + s * 0.55f, at.y - s * 0.55f)
    lineTo(at.x + s * 1.1f, at.y - s * 0.1f)
    lineTo(at.x + s * 1.1f, at.y + s * 0.7f)
    close()
}

// ---------------------------------------------------------------------------
// Cities & Knights pieces
// ---------------------------------------------------------------------------

/** A dashed wall round each walled city, crenellated by the dashes. */
private fun DrawScope.drawWalls(state: CatanState, board: BoardLayout, style: CatanStyle) {
    val walls = state.ck?.walls ?: return
    for (vertex in walls) {
        val at = board.vertex(vertex).offset()
        val radius = board.radius * style.citySize * 1.25f
        val dash = PathEffect.dashPathEffect(floatArrayOf(radius * 0.38f, radius * 0.22f))
        drawCircle(
            color = style.pieceOutline,
            radius = radius,
            center = at,
            style = Stroke(width = board.radius * 0.13f, pathEffect = dash),
        )
        drawCircle(
            color = style.wall,
            radius = radius,
            center = at,
            style = Stroke(width = board.radius * 0.09f, pathEffect = dash),
        )
    }
}

/** A pennant in the track's colour flying over a city that carries its metropolis. */
private fun DrawScope.drawMetropolises(state: CatanState, board: BoardLayout, style: CatanStyle) {
    val metropolises = state.ck?.metropolises ?: return
    for ((track, at) in metropolises) {
        val base = board.vertex(at.vertex)
        val unit = board.radius * style.citySize
        val poleTop = Pt(base.x + unit * 0.9f, base.y - unit * 2.0f)
        val poleBottom = Pt(base.x + unit * 0.9f, base.y - unit * 0.4f)
        drawLine(
            color = style.pieceOutline,
            start = poleBottom.offset(),
            end = poleTop.offset(),
            strokeWidth = board.radius * 0.05f,
        )
        val flag = Path().apply {
            moveTo(poleTop.x, poleTop.y)
            lineTo(poleTop.x + unit * 1.1f, poleTop.y + unit * 0.35f)
            lineTo(poleTop.x, poleTop.y + unit * 0.7f)
            close()
        }
        drawPath(flag, color = style.track.getValue(track))
        drawPath(flag, color = style.pieceOutline, style = Stroke(width = board.radius * 0.035f))
    }
}

/**
 * Each knight is a shield in its owner's colour, marked with one, two or three
 * dots for its strength. A sleeping knight is drawn faded; an awake one has a
 * bright rim.
 */
private fun DrawScope.drawKnights(state: CatanState, board: BoardLayout, style: CatanStyle) {
    val knights = state.ck?.knights ?: return
    for (knight in knights) {
        val at = board.vertex(knight.vertex)
        val s = board.radius * style.knightSize
        val seat = style.seats[knight.owner % style.seats.size]
        val path = shieldPath(at, s)
        if (knight.active) {
            drawPath(path, color = style.knightReady, style = Stroke(width = s * 0.55f))
        }
        drawPath(path, color = if (knight.active) seat else seat.copy(alpha = 0.55f))
        drawPath(path, color = style.pieceOutline, style = Stroke(width = s * 0.16f))
        val pip = s * 0.14f
        val gap = pip * 2.8f
        val startX = at.x - gap * (knight.level - 1) / 2f
        for (i in 0 until knight.level) {
            drawCircle(
                color = style.pieceOutline,
                radius = pip,
                center = Offset(startX + i * gap, at.y - s * 0.05f),
            )
        }
    }
}

private fun shieldPath(at: Pt, s: Float): Path = Path().apply {
    moveTo(at.x - s * 0.8f, at.y - s)
    lineTo(at.x + s * 0.8f, at.y - s)
    lineTo(at.x + s * 0.8f, at.y + s * 0.1f)
    quadraticBezierTo(at.x + s * 0.8f, at.y + s * 0.9f, at.x, at.y + s * 1.25f)
    quadraticBezierTo(at.x - s * 0.8f, at.y + s * 0.9f, at.x - s * 0.8f, at.y + s * 0.1f)
    close()
}

/** A ring round each of the player's knights that can do something now. */
private fun DrawScope.drawKnightTargets(targets: BoardTargets, board: BoardLayout, style: CatanStyle) {
    for (vertex in targets.knights) {
        drawCircle(
            color = style.target,
            radius = board.radius * style.knightSize * 1.9f,
            center = board.vertex(vertex).offset(),
            style = Stroke(width = board.radius * 0.07f),
        )
    }
}

/** The merchant: a coin in its controller's colour, beside the hex it sits on. */
private fun DrawScope.drawMerchant(
    state: CatanState,
    board: BoardLayout,
    style: CatanStyle,
    measurer: TextMeasurer,
) {
    val merchant = state.ck?.merchant ?: return
    val hex = board.hexCenter(merchant.hex)
    val at = Pt(hex.x - board.radius * 0.5f, hex.y + board.radius * 0.3f)
    val r = board.radius * 0.2f
    drawCircle(color = style.seats[merchant.seat % style.seats.size], radius = r, center = at.offset())
    drawCircle(color = style.pieceOutline, radius = r, center = at.offset(), style = Stroke(width = r * 0.3f))
    drawCentered(
        measurer = measurer,
        text = "M",
        at = at,
        fontPx = r * 1.3f,
        color = style.pieceOutline,
        weight = FontWeight.ExtraBold,
    )
}

// ---------------------------------------------------------------------------
// Tap targets
// ---------------------------------------------------------------------------

private fun DrawScope.drawVertexTargets(
    targets: BoardTargets,
    selected: Int?,
    board: BoardLayout,
    style: CatanStyle,
) {
    val radius = board.radius * style.targetRadius
    for (vertex in targets.vertices) {
        val at = board.vertex(vertex).offset()
        drawCircle(color = style.target.copy(alpha = 0.85f), radius = radius, center = at)
        drawCircle(
            color = style.pieceOutline,
            radius = radius,
            center = at,
            style = Stroke(width = board.radius * 0.04f),
        )
    }
    if (selected != null) {
        val at = board.vertex(selected).offset()
        drawCircle(
            color = style.targetSelected,
            radius = radius * 1.6f,
            center = at,
            style = Stroke(width = board.radius * 0.09f),
        )
    }
}

private fun DrawScope.drawEdgeTargets(targets: BoardTargets, board: BoardLayout, style: CatanStyle) {
    for (edge in targets.edges) {
        val (a, b) = board.edgeEnds(edge)
        val from = lerp(a, b, 0.15f)
        val to = lerp(a, b, 0.85f)
        drawLine(
            color = style.pieceOutline,
            start = from.offset(),
            end = to.offset(),
            strokeWidth = board.radius * style.roadWidth * 1.5f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = style.target.copy(alpha = 0.9f),
            start = from.offset(),
            end = to.offset(),
            strokeWidth = board.radius * style.roadWidth,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawHexTargets(targets: BoardTargets, board: BoardLayout, style: CatanStyle) {
    for (hex in targets.hexes) {
        val centre = board.hexCenter(hex)
        val path = polygon(board.hexCorners(hex).map { insetToward(it, centre, style.hexInset + 0.08f) })
        drawPath(path, color = style.target.copy(alpha = 0.38f))
        drawPath(path, color = style.target, style = Stroke(width = board.radius * 0.07f))
    }
}

// ---------------------------------------------------------------------------
// Drawing helpers
// ---------------------------------------------------------------------------

private fun Pt.offset(): Offset = Offset(x, y)

private fun lerp(a: Pt, b: Pt, t: Float): Pt = Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

/** [p] moved [fraction] of the way toward [centre]. */
private fun insetToward(p: Pt, centre: Pt, fraction: Float): Pt = lerp(p, centre, fraction)

private fun polygon(points: List<Pt>): Path = Path().apply {
    points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
    close()
}

private fun DrawScope.drawCentered(
    measurer: TextMeasurer,
    text: String,
    at: Pt,
    fontPx: Float,
    color: Color,
    weight: FontWeight,
) {
    val layout = measurer.measure(
        text = text,
        style = TextStyle(fontSize = fontPx.toSp(), fontWeight = weight, color = color),
    )
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(at.x - layout.size.width / 2f, at.y - layout.size.height / 2f),
    )
}

/** The ghost of a placement waiting for ✓: a solid piece in the player's colour with a bright ring. */
private fun DrawScope.drawStaged(vertex: Int?, edge: Int?, seat: Int?, board: BoardLayout, style: CatanStyle) {
    val colour = seat?.let { style.seats.getOrNull(it) } ?: style.target
    if (edge != null) {
        val (a, b) = board.edgeEnds(edge)
        val from = lerp(a, b, 0.1f)
        val to = lerp(a, b, 0.9f)
        drawLine(style.targetSelected, from.offset(), to.offset(), board.radius * style.roadWidth * 2.1f, StrokeCap.Round)
        drawLine(colour, from.offset(), to.offset(), board.radius * style.roadWidth * 1.3f, StrokeCap.Round)
    }
    if (vertex != null) {
        val at = board.vertex(vertex).offset()
        val radius = board.radius * style.targetRadius
        drawCircle(colour, radius * 1.3f, at)
        drawCircle(style.targetSelected, radius * 1.9f, at, style = Stroke(width = board.radius * 0.1f))
    }
}

// ---------------------------------------------------------------------------
// Seafarers: ships, the pirate
// ---------------------------------------------------------------------------

/** A ship on each sea edge that has one: a hull along the edge with a sail amidships, in the owner's colour. */
private fun DrawScope.drawShips(state: CatanState, board: BoardLayout, style: CatanStyle) {
    val sea = state.sea ?: return
    for (edge in sea.ships.indices) {
        val owner = sea.ships[edge]
        if (owner == NO_PLAYER) continue
        val (a, b) = board.edgeEnds(edge)
        val from = lerp(a, b, 0.2f)
        val to = lerp(a, b, 0.8f)
        val width = board.radius * style.roadWidth * 1.15f
        val colour = style.seats[owner % style.seats.size]
        drawLine(style.pieceOutline, from.offset(), to.offset(), width * 1.5f, StrokeCap.Round)
        drawLine(colour, from.offset(), to.offset(), width, StrokeCap.Round)
        // The sail: a small triangle standing off the hull, on the screen's upper side.
        val mid = lerp(a, b, 0.5f)
        val s = board.radius * 0.17f
        val sail = Path().apply {
            moveTo(mid.x - s * 0.1f, mid.y - s * 1.9f)
            lineTo(mid.x + s * 1.1f, mid.y - s * 0.2f)
            lineTo(mid.x - s * 0.1f, mid.y - s * 0.2f)
            close()
        }
        drawPath(sail, style.shipSail)
        drawPath(sail, style.pieceOutline, style = Stroke(width = board.radius * 0.03f))
    }
}

/** A ring round each of the player's ships that can sail, so they read as tappable. */
private fun DrawScope.drawShipTargets(targets: BoardTargets, board: BoardLayout, style: CatanStyle) {
    for (edge in targets.ships) {
        val mid = board.edgeMidpoint(edge).offset()
        drawCircle(style.target, board.radius * 0.38f, mid, style = Stroke(width = board.radius * 0.07f))
    }
}

/** The pirate: a black pawn with a flag, drawn beside the middle of its sea hex like the robber. */
private fun DrawScope.drawPirate(state: CatanState, board: BoardLayout, style: CatanStyle) {
    val sea = state.sea ?: return
    val hex = board.hexCenter(sea.pirate)
    val x = hex.x
    val y = hex.y + board.radius * 0.1f
    val s = board.radius * style.robberSize
    val hull = Path().apply {
        moveTo(x - s * 1.0f, y)
        lineTo(x + s * 1.0f, y)
        lineTo(x + s * 0.6f, y + s * 0.7f)
        lineTo(x - s * 0.6f, y + s * 0.7f)
        close()
    }
    drawPath(hull, style.pirate)
    drawLine(style.pirate, Offset(x, y), Offset(x, y - s * 1.5f), strokeWidth = s * 0.12f)
    val flag = Path().apply {
        moveTo(x, y - s * 1.5f)
        lineTo(x + s * 0.9f, y - s * 1.15f)
        lineTo(x, y - s * 0.8f)
        close()
    }
    drawPath(flag, style.pirate)
    drawPath(hull, Color.White.copy(alpha = 0.7f), style = Stroke(width = s * 0.07f))
}
