package org.prolibertate.games.ui.game.catan

import androidx.compose.ui.res.stringResource
import org.prolibertate.games.R
import org.prolibertate.games.i18n.AppText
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp as colorLerp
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
    val boardDescription = stringResource(R.string.katan_cd_board)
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
            .semantics { contentDescription = boardDescription }
            .pointerInput(layout, targets, style, menuSpots) {
                detectTapGestures { tap ->
                    val board = layout ?: return@detectTapGestures
                    val at = Pt(tap.x, tap.y)
                    val reach = board.radius * style.tapReach
                    // The pieces that already answer a tap (knights, ships, a build mode's
                    // spots) come first; a tap that misses them opens the spot's menu.
                    val allEdges = targets.edges + targets.ships + targets.tbKnights + targets.barbarianEdges
                    val taken =
                        (if (targets.tappableVertices.isNotEmpty()) board.nearestVertex(at, reach, targets.tappableVertices)?.also { vertexTap(it) } else null)
                            ?: (if (allEdges.isNotEmpty()) board.nearestEdge(at, reach, allEdges)?.also { edgeTap(it) } else null)
                            ?: (if (targets.hexes.isNotEmpty()) board.nearestHex(at, board.radius * 0.95f, targets.hexes)?.also { hexTap(it) } else null)
                    if (taken == null) {
                        board.nearestVertex(at, reach, menuSpots.vertices)?.let { spotTap(CatanInteraction.Spot(vertex = it)) }
                            ?: board.nearestEdge(at, reach, menuSpots.edges)?.let { spotTap(CatanInteraction.Spot(edge = it)) }
                            ?: onMenuDismiss()
                    }
                }
            },
    ) {
        val board = layout ?: return@Canvas
        drawSeaBackdrop(style)
        drawPorts(state, board, style, measurer)
        drawHexes(state, board, style, measurer)
        drawRolled(rolledHexes, board, style)
        drawTbUnderPieces(state, board, style, measurer)
        drawRobber(state, board, style)
        drawPirate(state, board, style)
        drawMerchant(state, board, style, measurer)
        drawRoads(state, board, style)
        drawShips(state, board, style)
        drawTbOverPieces(state, targets, board, style, measurer)
        drawEdgeTargets(targets, board, style)
        drawShipTargets(targets, board, style)
        drawBuildings(state, board, style)
        drawTbWagonsAndNeutrals(state, board, style, measurer)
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

private fun DrawScope.drawSeaBackdrop(style: CatanStyle) {
    drawRect(
        brush = Brush.verticalGradient(listOf(style.sea, style.seaDeep)),
    )
    // Subtle wave ripples across the water.
    val stepY = (size.height / 10f).coerceAtLeast(36f)
    val stepX = (size.width / 7f).coerceAtLeast(56f)
    val waveColor = style.seaFoam.copy(alpha = 0.14f)
    var row = 0
    var y = stepY * 0.5f
    while (y < size.height) {
        var x = if (row % 2 == 0) stepX * 0.2f else stepX * 0.65f
        while (x < size.width) {
            val w = stepX * 0.42f
            val h = stepY * 0.14f
            val wave = Path().apply {
                moveTo(x - w, y)
                quadraticBezierTo(x - w * 0.5f, y - h, x, y)
                quadraticBezierTo(x + w * 0.5f, y + h, x + w, y)
            }
            drawPath(wave, color = waveColor, style = Stroke(width = 2f, cap = StrokeCap.Round))
            x += stepX
        }
        y += stepY
        row++
    }
}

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
        val terrain = state.terrains[hex]
        if (terrain == Terrain.SEA) {
            // Open water: only a faint outline, so ships have a grid to sail on.
            drawPath(path, color = style.hexEdge.copy(alpha = 0.14f), style = Stroke(width = board.radius * 0.02f))
            continue
        }
        // Subtle coastal foam halo around land hexes.
        val outerPath = polygon(board.hexCorners(hex))
        drawPath(outerPath, color = style.seaFoam.copy(alpha = 0.24f), style = Stroke(width = board.radius * 0.11f))

        val base = style.terrain.getValue(terrain)
        val accent = style.terrainAccent.getValue(terrain)
        val r = board.radius
        drawPath(
            path = path,
            brush = Brush.linearGradient(
                colors = listOf(
                    colorLerp(base, Color.White, 0.14f),
                    base,
                    colorLerp(base, accent, 0.24f),
                ),
                start = Offset(centre.x - r, centre.y - r),
                end = Offset(centre.x + r, centre.y + r),
            ),
        )
        clipPath(path) {
            drawTerrainIllustration(terrain, centre, r, accent, style)
        }
        drawPath(
            path = polygon(board.hexCorners(hex).map { insetToward(it, centre, style.hexInset + 0.03f) }),
            color = Color.White.copy(alpha = 0.18f),
            style = Stroke(width = r * 0.022f),
        )
        drawPath(path, color = style.hexEdge, style = Stroke(width = r * 0.035f))

        val number = state.numbers[hex]
        if (number != 0) drawToken(number, centre, board, style, measurer)
        if (terrain == Terrain.FOG) {
            drawCentered(
                measurer = measurer,
                text = "?",
                at = centre,
                fontPx = r * 0.9f,
                color = style.hexEdge.copy(alpha = 0.7f),
                weight = FontWeight.Bold,
            )
        }
        val sea = state.sea
        val note = when {
            terrain == Terrain.VILLAGE && sea != null -> AppText.get(R.string.katan_board_cloth, sea.villageCloth.getOrElse(hex) { 0 })
            sea != null && sea.canalNumbers.getOrElse(hex) { 0 } != 0 && terrain == Terrain.DESERT ->
                AppText.get(R.string.katan_board_dug, sea.canalUnits.getOrElse(hex) { 0 }, SeaRules.CANAL_TILE_UNITS)
            terrain == Terrain.FORTRESS && sea != null -> AppText.get(R.string.katan_board_fort, sea.fortress.getOrElse(hex) { 0 })
            else -> when (sea?.chips?.getOrNull(hex)) {
                TribeChip.POINT -> AppText.get(R.string.katan_board_chip_point)
                TribeChip.HARBOUR -> "3:1"
                TribeChip.GOLD -> AppText.get(R.string.katan_board_chip_gold)
                else -> null
            }
        }
        if (note != null) {
            drawCentered(
                measurer = measurer,
                text = note,
                at = Pt(centre.x, centre.y + r * 0.62f),
                fontPx = r * 0.26f,
                color = style.tokenInk,
                weight = FontWeight.Bold,
            )
        }
    }
}

/** Procedural terrain illustration kept toward the hex edges so the centre token stays clean. */
private fun DrawScope.drawTerrainIllustration(
    terrain: Terrain,
    centre: Pt,
    r: Float,
    accent: Color,
    style: CatanStyle,
) {
    when (terrain) {
        Terrain.FOREST -> {
            val trees = listOf(
                Offset(centre.x - r * 0.42f, centre.y - r * 0.36f) to 0.26f,
                Offset(centre.x + r * 0.42f, centre.y - r * 0.34f) to 0.24f,
                Offset(centre.x - r * 0.38f, centre.y + r * 0.42f) to 0.25f,
                Offset(centre.x + r * 0.36f, centre.y + r * 0.44f) to 0.22f,
            )
            for ((pos, scale) in trees) {
                val h = r * scale
                val w = h * 0.85f
                drawCircle(color = accent.copy(alpha = 0.28f), radius = w * 0.72f, center = Offset(pos.x + h * 0.1f, pos.y + h * 0.35f))
                val pine = Path().apply {
                    moveTo(pos.x, pos.y - h)
                    lineTo(pos.x + w, pos.y + h * 0.35f)
                    lineTo(pos.x - w, pos.y + h * 0.35f)
                    close()
                }
                drawPath(pine, color = accent.copy(alpha = 0.75f))
                drawPath(pine, color = Color.White.copy(alpha = 0.12f), style = Stroke(width = r * 0.015f))
            }
        }

        Terrain.PASTURE -> {
            val hill1 = Path().apply {
                moveTo(centre.x - r, centre.y - r * 0.28f)
                quadraticBezierTo(centre.x - r * 0.25f, centre.y - r * 0.72f, centre.x + r * 0.55f, centre.y - r * 0.32f)
            }
            val hill2 = Path().apply {
                moveTo(centre.x - r * 0.5f, centre.y + r * 0.45f)
                quadraticBezierTo(centre.x + r * 0.2f, centre.y + r * 0.18f, centre.x + r, centre.y + r * 0.48f)
            }
            drawPath(hill1, color = accent.copy(alpha = 0.4f), style = Stroke(width = r * 0.045f, cap = StrokeCap.Round))
            drawPath(hill2, color = accent.copy(alpha = 0.4f), style = Stroke(width = r * 0.045f, cap = StrokeCap.Round))
            for ((dx, dy) in listOf(-0.44f to -0.35f, 0.42f to 0.36f)) {
                val sx = centre.x + r * dx
                val sy = centre.y + r * dy
                drawCircle(Color(0xFFFDFBF7), radius = r * 0.065f, center = Offset(sx, sy))
                drawCircle(Color(0xFFFDFBF7), radius = r * 0.055f, center = Offset(sx + r * 0.06f, sy - r * 0.02f))
                drawCircle(Color(0xFF3E2723), radius = r * 0.032f, center = Offset(sx - r * 0.07f, sy - r * 0.01f))
            }
        }

        Terrain.FIELDS -> {
            val furrow = accent.copy(alpha = 0.42f)
            for (row in listOf(-0.56f, -0.44f, 0.44f, 0.56f)) {
                val y = centre.y + r * row
                val p = Path().apply {
                    moveTo(centre.x - r * 0.78f, y + r * 0.06f)
                    quadraticBezierTo(centre.x, y - r * 0.08f, centre.x + r * 0.78f, y + r * 0.05f)
                }
                drawPath(p, color = furrow, style = Stroke(width = r * 0.032f, cap = StrokeCap.Round))
            }
        }

        Terrain.HILLS -> {
            val ridges = listOf(
                Triple(-0.36f, -0.42f, 0.36f),
                Triple(0.38f, -0.35f, 0.28f),
                Triple(-0.32f, 0.46f, 0.30f),
            )
            for ((dx, dy, s) in ridges) {
                val p = Path().apply {
                    moveTo(centre.x + (dx - s) * r, centre.y + (dy + s * 0.45f) * r)
                    quadraticBezierTo(
                        centre.x + dx * r,
                        centre.y + (dy - s * 0.55f) * r,
                        centre.x + (dx + s) * r,
                        centre.y + (dy + s * 0.45f) * r,
                    )
                }
                drawPath(p, color = accent.copy(alpha = 0.48f), style = Stroke(width = r * 0.048f, cap = StrokeCap.Round))
            }
        }

        Terrain.MOUNTAINS -> {
            val peaks = listOf(
                Triple(-0.46f, -0.18f, 0.36f),
                Triple(0.34f, -0.22f, 0.40f),
                Triple(0.0f, 0.52f, 0.32f),
            )
            for ((dx, dy, wFrac) in peaks) {
                val px = centre.x + dx * r
                val py = centre.y + dy * r
                val hw = wFrac * r
                val peak = Path().apply {
                    moveTo(px - hw, py + hw * 0.8f)
                    lineTo(px, py - hw * 0.75f)
                    lineTo(px + hw, py + hw * 0.8f)
                    close()
                }
                val snow = Path().apply {
                    moveTo(px - hw * 0.38f, py - hw * 0.16f)
                    lineTo(px, py - hw * 0.75f)
                    lineTo(px + hw * 0.38f, py - hw * 0.16f)
                    lineTo(px + hw * 0.14f, py - hw * 0.04f)
                    lineTo(px, py - hw * 0.2f)
                    lineTo(px - hw * 0.16f, py - hw * 0.04f)
                    close()
                }
                drawPath(peak, color = accent.copy(alpha = 0.65f))
                drawPath(snow, color = Color(0xFFF5F8FA).copy(alpha = 0.82f))
            }
        }

        Terrain.DESERT -> {
            for (dy in listOf(-0.42f, 0.10f, 0.46f)) {
                val y = centre.y + dy * r
                val dune = Path().apply {
                    moveTo(centre.x - r * 0.8f, y)
                    quadraticBezierTo(centre.x - r * 0.25f, y - r * 0.16f, centre.x + r * 0.25f, y)
                    quadraticBezierTo(centre.x + r * 0.58f, y + r * 0.11f, centre.x + r * 0.82f, y - r * 0.04f)
                }
                drawPath(dune, color = accent.copy(alpha = 0.5f), style = Stroke(width = r * 0.036f, cap = StrokeCap.Round))
            }
        }

        Terrain.GOLD -> {
            val stream = Path().apply {
                moveTo(centre.x - r * 0.75f, centre.y - r * 0.5f)
                quadraticBezierTo(centre.x - r * 0.1f, centre.y - r * 0.1f, centre.x - r * 0.5f, centre.y + r * 0.55f)
            }
            drawPath(stream, color = Color(0xFF81D4FA).copy(alpha = 0.45f), style = Stroke(width = r * 0.09f, cap = StrokeCap.Round))
            for ((dx, dy) in listOf(0.45f to -0.35f, -0.45f to 0.38f, 0.42f to 0.42f)) {
                val gx = centre.x + dx * r
                val gy = centre.y + dy * r
                val d = r * 0.08f
                val diamond = Path().apply {
                    moveTo(gx, gy - d)
                    lineTo(gx + d, gy)
                    lineTo(gx, gy + d)
                    lineTo(gx - d, gy)
                    close()
                }
                drawPath(diamond, color = Color(0xFFFFF8E1).copy(alpha = 0.75f))
            }
        }

        Terrain.FOG -> {
            for (dy in listOf(-0.44f, 0.44f)) {
                val y = centre.y + dy * r
                drawLine(
                    color = accent.copy(alpha = 0.32f),
                    start = Offset(centre.x - r * 0.58f, y),
                    end = Offset(centre.x + r * 0.58f, y),
                    strokeWidth = r * 0.08f,
                    cap = StrokeCap.Round,
                )
            }
        }

        Terrain.VILLAGE -> {
            for (dx in listOf(-0.42f, 0.42f)) {
                val hx = centre.x + dx * r
                val hy = centre.y - r * 0.38f
                val s = r * 0.14f
                val roof = Path().apply {
                    moveTo(hx - s, hy + s * 0.4f)
                    lineTo(hx, hy - s * 0.7f)
                    lineTo(hx + s, hy + s * 0.4f)
                    close()
                }
                drawPath(roof, color = accent.copy(alpha = 0.7f))
            }
        }

        Terrain.FORTRESS -> {
            val top = centre.y - r * 0.52f
            drawRect(
                color = accent.copy(alpha = 0.55f),
                topLeft = Offset(centre.x - r * 0.45f, top),
                size = Size(r * 0.9f, r * 0.16f),
            )
        }

        Terrain.LAKE -> {
            for (dy in listOf(-0.32f, 0.0f, 0.34f)) {
                val y = centre.y + dy * r
                val wave = Path().apply {
                    moveTo(centre.x - r * 0.6f, y)
                    quadraticBezierTo(centre.x - r * 0.2f, y - r * 0.12f, centre.x + r * 0.1f, y)
                    quadraticBezierTo(centre.x + r * 0.4f, y + r * 0.12f, centre.x + r * 0.6f, y)
                }
                drawPath(wave, color = Color.White.copy(alpha = 0.45f), style = Stroke(width = r * 0.04f, cap = StrokeCap.Round))
            }
        }

        Terrain.SWAMP -> {
            for ((dx, dy) in listOf(-0.35f to -0.25f, 0.35f to 0.25f, -0.2f to 0.4f)) {
                drawCircle(color = accent.copy(alpha = 0.45f), radius = r * 0.16f, center = Offset(centre.x + dx * r, centre.y + dy * r))
            }
        }

        Terrain.OASIS -> {
            drawCircle(color = style.river.copy(alpha = 0.65f), radius = r * 0.36f, center = centre.offset())
            drawCircle(color = accent.copy(alpha = 0.7f), radius = r * 0.14f, center = Offset(centre.x - r * 0.34f, centre.y - r * 0.28f))
            drawCircle(color = accent.copy(alpha = 0.7f), radius = r * 0.12f, center = Offset(centre.x + r * 0.32f, centre.y - r * 0.24f))
        }

        Terrain.CASTLE -> {
            val s = r * 0.42f
            drawRect(color = accent.copy(alpha = 0.75f), topLeft = Offset(centre.x - s, centre.y - s * 0.6f), size = Size(s * 2f, s * 1.4f))
            for (k in -1..1) {
                drawRect(color = Color.White.copy(alpha = 0.5f), topLeft = Offset(centre.x + k * s * 0.7f - s * 0.2f, centre.y - s * 0.85f), size = Size(s * 0.4f, s * 0.3f))
            }
        }

        Terrain.GLASSWORKS -> {
            val d = r * 0.34f
            val gem = Path().apply {
                moveTo(centre.x, centre.y - d)
                lineTo(centre.x + d * 0.8f, centre.y)
                lineTo(centre.x, centre.y + d)
                lineTo(centre.x - d * 0.8f, centre.y)
                close()
            }
            drawPath(gem, color = Color.White.copy(alpha = 0.55f))
            drawPath(gem, color = accent, style = Stroke(width = r * 0.04f))
        }

        Terrain.QUARRY -> {
            val s = r * 0.36f
            drawRect(color = accent.copy(alpha = 0.55f), topLeft = Offset(centre.x - s, centre.y - s * 0.5f), size = Size(s * 1.2f, s * 0.8f))
            drawRect(color = Color.White.copy(alpha = 0.55f), topLeft = Offset(centre.x - s * 0.2f, centre.y - s * 0.1f), size = Size(s * 1.1f, s * 0.75f))
        }

        Terrain.SEA -> Unit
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
    drawCircle(
        color = Color(0x44000000),
        radius = radius * 1.03f,
        center = Offset(at.x + board.radius * 0.03f, at.y + board.radius * 0.05f),
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(style.token, colorLerp(style.token, style.tokenRim, 0.35f)),
            center = Offset(at.x - radius * 0.2f, at.y - radius * 0.2f),
            radius = radius * 1.2f,
        ),
        radius = radius,
        center = at.offset(),
    )
    drawCircle(
        color = style.tokenRim,
        radius = radius,
        center = at.offset(),
        style = Stroke(width = board.radius * 0.032f),
    )
    drawCircle(
        color = style.hexEdge.copy(alpha = 0.25f),
        radius = radius * 0.84f,
        center = at.offset(),
        style = Stroke(width = board.radius * 0.015f),
    )
    val is212 = number == org.prolibertate.games.game.catan.CatanTbBoard.TOKEN_2_12
    val hot = number == 6 || number == 8
    drawCentered(
        measurer = measurer,
        text = if (is212) "2/12" else number.toString(),
        at = Pt(at.x, at.y - radius * 0.12f),
        fontPx = board.radius * style.tokenText * (if (is212) 0.74f else 1f),
        color = if (hot) style.tokenHotInk else style.tokenInk,
        weight = if (hot) FontWeight.ExtraBold else FontWeight.Bold,
    )
    // One pip per thirty-sixth of the odds, so the likelier numbers read at a glance.
    val pips = if (is212) 2 else CatanBoard.numberOdds(number)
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
    if (state.robber !in 0 until state.topo.HEX_COUNT) return
    if (state.tb?.scenario == org.prolibertate.games.game.catan.TbScenario.TRADERS_AND_BARBARIANS) return
    // In Cities & Knights the robber sleeps, drawn faintly, until the barbarians first land.
    val asleep = state.ck?.attacked == false
    val alphaScale = if (asleep) 0.3f else 1f
    val tint = style.robber.copy(alpha = alphaScale)
    val highlight = style.robberHighlight.copy(alpha = 0.85f * alphaScale)
    val rim = Color.White.copy(alpha = if (asleep) 0.25f else 0.72f)
    val hex = board.hexCenter(state.robber)
    // Beside the number token rather than on it, so the number stays readable.
    val x = hex.x + board.radius * 0.5f
    val y = hex.y + board.radius * 0.3f
    val s = board.radius * style.robberSize
    if (!asleep) {
        drawOval(
            color = Color(0x55000000),
            topLeft = Offset(x - s * 0.65f, y + s * 0.72f),
            size = Size(s * 1.4f, s * 0.42f),
        )
    }
    val cloak = Path().apply {
        moveTo(x - s * 0.62f, y + s * 0.92f)
        quadraticBezierTo(x - s * 0.45f, y + s * 0.1f, x - s * 0.36f, y - s * 0.28f)
        quadraticBezierTo(x, y - s * 0.96f, x + s * 0.38f, y - s * 0.28f)
        quadraticBezierTo(x + s * 0.48f, y + s * 0.1f, x + s * 0.62f, y + s * 0.92f)
        close()
    }
    val foldHighlight = Path().apply {
        moveTo(x - s * 0.32f, y + s * 0.76f)
        quadraticBezierTo(x - s * 0.12f, y + s * 0.05f, x - s * 0.08f, y - s * 0.55f)
        lineTo(x + s * 0.08f, y - s * 0.42f)
        quadraticBezierTo(x - s * 0.02f, y + s * 0.18f, x - s * 0.12f, y + s * 0.76f)
        close()
    }
    drawPath(cloak, color = tint)
    drawPath(foldHighlight, color = highlight)
    drawCircle(color = style.pieceOutline.copy(alpha = alphaScale), radius = s * 0.24f, center = Offset(x, y - s * 0.26f))
    drawPath(cloak, color = rim, style = Stroke(width = s * 0.075f))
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
        // Two wooden piers from the marker to the vertices that can use the harbour.
        for (end in listOf(a, b)) {
            drawLine(
                color = style.pieceOutline.copy(alpha = 0.7f),
                start = anchor.offset(),
                end = end.offset(),
                strokeWidth = board.radius * 0.10f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = style.wall,
                start = anchor.offset(),
                end = end.offset(),
                strokeWidth = board.radius * 0.06f,
                cap = StrokeCap.Round,
            )
        }
        val radius = board.radius * style.portRadius
        drawCircle(
            color = Color(0x44000000),
            radius = radius * 1.04f,
            center = Offset(anchor.x + board.radius * 0.03f, anchor.y + board.radius * 0.05f),
        )
        drawCircle(color = style.portMarker, radius = radius, center = anchor.offset())
        drawCircle(
            color = tint,
            radius = radius,
            center = anchor.offset(),
            style = Stroke(width = board.radius * 0.075f),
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
        val seatColor = style.seats[owner % style.seats.size]
        val shadow = Offset(board.radius * 0.03f, board.radius * 0.045f)
        drawLine(
            color = Color(0x44000000),
            start = from.offset() + shadow,
            end = to.offset() + shadow,
            strokeWidth = width * 1.45f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = style.pieceOutline,
            start = from.offset(),
            end = to.offset(),
            strokeWidth = width * 1.45f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = seatColor,
            start = from.offset(),
            end = to.offset(),
            strokeWidth = width,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = Color.White.copy(alpha = 0.28f),
            start = from.offset(),
            end = to.offset(),
            strokeWidth = width * 0.3f,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawBuildings(state: CatanState, board: BoardLayout, style: CatanStyle) {
    for (vertex in 0 until state.topo.VERTEX_COUNT) {
        val building = state.buildings[vertex] ?: continue
        val at = board.vertex(vertex)
        val fill = style.seats[building.owner % style.seats.size]
        val ink = seatInkColor(fill)
        val shade = colorLerp(fill, style.pieceOutline, 0.2f)
        val roof = colorLerp(fill, Color.White, 0.18f)
        val shadowOffset = Pt(at.x + board.radius * 0.04f, at.y + board.radius * 0.06f)
        when (building.type) {
            BuildingType.SETTLEMENT -> {
                val s = board.radius * style.settlementSize
                val shadowPath = housePath(shadowOffset, s)
                drawPath(shadowPath, color = Color(0x4A000000))
                val path = housePath(at, s)
                drawPath(path, color = fill)
                val gable = Path().apply {
                    moveTo(at.x - s, at.y - s * 0.1f)
                    lineTo(at.x, at.y - s)
                    lineTo(at.x + s, at.y - s * 0.1f)
                    close()
                }
                drawPath(gable, color = roof)
                drawPath(path, color = style.pieceOutline, style = Stroke(width = board.radius * 0.045f))
                drawSeatCrest(building.owner, Offset(at.x, at.y + s * 0.26f), s * 0.28f, ink)
            }

            BuildingType.CITY -> {
                val s = board.radius * style.citySize * 0.8f
                val shadowPath = cityPath(shadowOffset, s)
                drawPath(shadowPath, color = Color(0x4A000000))
                val path = cityPath(at, s)
                drawPath(path, color = fill)
                val wing = Path().apply {
                    moveTo(at.x + s * 0.1f, at.y - s * 0.1f)
                    lineTo(at.x + s * 0.55f, at.y - s * 0.55f)
                    lineTo(at.x + s * 1.1f, at.y - s * 0.1f)
                    lineTo(at.x + s * 1.1f, at.y + s * 0.7f)
                    lineTo(at.x + s * 0.1f, at.y + s * 0.7f)
                    close()
                }
                drawPath(wing, color = shade)
                drawPath(path, color = style.pieceOutline, style = Stroke(width = board.radius * 0.045f))
                drawSeatCrest(building.owner, Offset(at.x - s * 0.45f, at.y + s * 0.16f), s * 0.25f, ink)
            }
        }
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
            color = Color(0x44000000),
            radius = radius,
            center = Offset(at.x + board.radius * 0.025f, at.y + board.radius * 0.035f),
            style = Stroke(width = board.radius * 0.13f, pathEffect = dash),
        )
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
            strokeWidth = board.radius * 0.055f,
        )
        val flag = Path().apply {
            moveTo(poleTop.x, poleTop.y)
            lineTo(poleTop.x + unit * 1.15f, poleTop.y + unit * 0.2f)
            lineTo(poleTop.x + unit * 0.85f, poleTop.y + unit * 0.38f)
            lineTo(poleTop.x + unit * 1.15f, poleTop.y + unit * 0.56f)
            lineTo(poleTop.x, poleTop.y + unit * 0.72f)
            close()
        }
        val trackColor = style.track.getValue(track)
        drawPath(flag, color = trackColor)
        drawPath(flag, color = style.pieceOutline, style = Stroke(width = board.radius * 0.035f))
        drawCircle(color = Color(0xFFFFD54F), radius = unit * 0.14f, center = poleTop.offset())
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
        val alphaScale = if (knight.active) 1f else 0.58f
        val leftFill = seat.copy(alpha = alphaScale)
        val rightFill = colorLerp(seat, style.pieceOutline, 0.16f).copy(alpha = alphaScale)
        val path = shieldPath(at, s)
        drawPath(
            shieldPath(Pt(at.x + s * 0.08f, at.y + s * 0.12f), s),
            color = Color(0x44000000),
        )
        if (knight.active) {
            drawPath(path, color = style.knightReady, style = Stroke(width = s * 0.55f))
        }
        drawPath(path, color = leftFill)
        val rightHalf = Path().apply {
            moveTo(at.x, at.y - s)
            lineTo(at.x + s * 0.8f, at.y - s)
            lineTo(at.x + s * 0.8f, at.y + s * 0.1f)
            quadraticBezierTo(at.x + s * 0.8f, at.y + s * 0.9f, at.x, at.y + s * 1.25f)
            close()
        }
        drawPath(rightHalf, color = rightFill)
        drawPath(path, color = style.pieceOutline, style = Stroke(width = s * 0.16f))
        val pipColor = seatInkColor(seat)
        val pip = s * 0.15f
        val gap = pip * 2.8f
        val startX = at.x - gap * (knight.level - 1) / 2f
        for (i in 0 until knight.level) {
            val c = Offset(startX + i * gap, at.y - s * 0.05f)
            drawCircle(color = style.pieceOutline, radius = pip * 1.25f, center = c)
            drawCircle(color = pipColor, radius = pip * 0.85f, center = c)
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
    val r = board.radius * 0.21f
    val seatColor = style.seats[merchant.seat % style.seats.size]
    drawCircle(
        color = Color(0x4A000000),
        radius = r * 1.05f,
        center = Offset(at.x + r * 0.15f, at.y + r * 0.2f),
    )
    drawCircle(color = Color(0xFFFFD54F), radius = r * 1.08f, center = at.offset())
    drawCircle(color = seatColor, radius = r * 0.88f, center = at.offset())
    drawCircle(color = style.pieceOutline, radius = r * 1.08f, center = at.offset(), style = Stroke(width = r * 0.22f))
    drawCentered(
        measurer = measurer,
        text = "M",
        at = at,
        fontPx = r * 1.25f,
        color = seatInkColor(seatColor),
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

/** A ship on each sea edge that has one: a hull along the edge with a 2-tone sail amidships. */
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
        val shadow = Offset(board.radius * 0.03f, board.radius * 0.045f)
        drawLine(Color(0x44000000), from.offset() + shadow, to.offset() + shadow, width * 1.45f, StrokeCap.Round)
        drawLine(style.pieceOutline, from.offset(), to.offset(), width * 1.5f, StrokeCap.Round)
        drawLine(colour, from.offset(), to.offset(), width, StrokeCap.Round)
        // The sail: a two-tone billowing sail with an owner-colour trim stripe.
        val mid = lerp(a, b, 0.5f)
        val s = board.radius * 0.18f
        val mainSail = Path().apply {
            moveTo(mid.x - s * 0.15f, mid.y - s * 1.95f)
            quadraticBezierTo(mid.x + s * 0.7f, mid.y - s * 1.1f, mid.x + s * 1.15f, mid.y - s * 0.2f)
            lineTo(mid.x - s * 0.15f, mid.y - s * 0.2f)
            close()
        }
        val trim = Path().apply {
            moveTo(mid.x - s * 0.15f, mid.y - s * 0.55f)
            lineTo(mid.x + s * 0.92f, mid.y - s * 0.55f)
            lineTo(mid.x + s * 1.15f, mid.y - s * 0.2f)
            lineTo(mid.x - s * 0.15f, mid.y - s * 0.2f)
            close()
        }
        drawPath(mainSail, style.shipSail)
        drawPath(trim, colour.copy(alpha = 0.85f))
        drawPath(mainSail, style.pieceOutline, style = Stroke(width = board.radius * 0.03f))
    }
}

/** A ring round each of the player's ships that can sail, so they read as tappable. */
private fun DrawScope.drawShipTargets(targets: BoardTargets, board: BoardLayout, style: CatanStyle) {
    for (edge in targets.ships) {
        val mid = board.edgeMidpoint(edge).offset()
        drawCircle(style.target, board.radius * 0.38f, mid, style = Stroke(width = board.radius * 0.07f))
    }
}

/** The pirate: a black vessel with a Jolly Roger flag beside the middle of its sea hex. */
private fun DrawScope.drawPirate(state: CatanState, board: BoardLayout, style: CatanStyle) {
    val sea = state.sea ?: return
    val hex = board.hexCenter(sea.pirate)
    val x = hex.x
    val y = hex.y + board.radius * 0.12f
    val s = board.radius * style.robberSize
    drawLine(
        color = style.seaFoam.copy(alpha = 0.45f),
        start = Offset(x - s * 0.9f, y + s * 0.82f),
        end = Offset(x + s * 0.9f, y + s * 0.82f),
        strokeWidth = s * 0.1f,
        cap = StrokeCap.Round,
    )
    val hull = Path().apply {
        moveTo(x - s * 1.05f, y - s * 0.05f)
        lineTo(x + s * 1.05f, y - s * 0.05f)
        quadraticBezierTo(x + s * 0.78f, y + s * 0.65f, x + s * 0.5f, y + s * 0.7f)
        lineTo(x - s * 0.5f, y + s * 0.7f)
        quadraticBezierTo(x - s * 0.78f, y + s * 0.65f, x - s * 1.05f, y - s * 0.05f)
        close()
    }
    drawPath(hull, style.pirate)
    drawLine(style.pirate, Offset(x, y), Offset(x, y - s * 1.55f), strokeWidth = s * 0.13f)
    val flag = Path().apply {
        moveTo(x, y - s * 1.55f)
        lineTo(x + s * 0.95f, y - s * 1.2f)
        lineTo(x, y - s * 0.82f)
        close()
    }
    drawPath(flag, style.pirate)
    // Miniature cross emblem on the pirate pennant.
    drawLine(
        color = Color.White.copy(alpha = 0.85f),
        start = Offset(x + s * 0.18f, y - s * 1.32f),
        end = Offset(x + s * 0.48f, y - s * 1.08f),
        strokeWidth = s * 0.08f,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = Color.White.copy(alpha = 0.85f),
        start = Offset(x + s * 0.48f, y - s * 1.32f),
        end = Offset(x + s * 0.18f, y - s * 1.08f),
        strokeWidth = s * 0.08f,
        cap = StrokeCap.Round,
    )
    drawPath(hull, Color.White.copy(alpha = 0.72f), style = Stroke(width = s * 0.07f))
}

// ---------------------------------------------------------------------------
// Traders & Barbarians overlays
// ---------------------------------------------------------------------------

private fun DrawScope.drawTbUnderPieces(
    state: CatanState,
    board: BoardLayout,
    style: CatanStyle,
    measurer: TextMeasurer,
) {
    val tb = state.tb ?: return
    val r = board.radius

    // Rivers: blue ribbon connecting consecutive river hexes + dashed bridge crossings
    if (tb.riverHexes.isNotEmpty()) {
        for (h in tb.riverHexes) {
            val c = board.hexCenter(h)
            drawCircle(color = style.river.copy(alpha = 0.35f), radius = r * 0.32f, center = c.offset())
        }
        for (edge in tb.bridgeEdges) {
            val mid = board.edgeMidpoint(edge)
            val (a, b) = board.edgeEnds(edge)
            val dx = b.x - a.x
            val dy = b.y - a.y
            // Draw perpendicular river channel across the bridge edge
            val nx = -dy * 0.35f
            val ny = dx * 0.35f
            drawLine(
                color = style.river.copy(alpha = 0.75f),
                start = Offset(mid.x - nx, mid.y - ny),
                end = Offset(mid.x + nx, mid.y + ny),
                strokeWidth = r * 0.18f,
                cap = StrokeCap.Round,
            )
            // Dotted outline marking where only a bridge can cross
            drawLine(
                color = Color.White.copy(alpha = 0.75f),
                start = lerp(a, b, 0.18f).offset(),
                end = lerp(a, b, 0.82f).offset(),
                strokeWidth = r * 0.06f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(r * 0.12f, r * 0.10f)),
            )
        }
    }

    // Fishing Grounds: coastal shoal badge with number
    for (fg in tb.fishingGrounds) {
        val e1 = fg.edges.firstOrNull() ?: continue
        val anchor = board.portAnchor(e1)
        val radius = r * 0.30f
        drawCircle(color = style.fish, radius = radius, center = anchor.offset())
        drawCircle(color = Color.White, radius = radius, center = anchor.offset(), style = Stroke(width = r * 0.04f))
        drawCentered(
            measurer = measurer,
            text = "${fg.number}",
            at = anchor,
            fontPx = r * 0.34f,
            color = Color.White,
            weight = FontWeight.ExtraBold,
        )
    }

    // Barbarian Attack: coastal barbarian counts & conquered hex rims
    for ((h, count) in tb.barbariansOnHex) {
        if (count <= 0) continue
        val centre = board.hexCenter(h)
        if (h in tb.conqueredHexes) {
            val path = polygon(board.hexCorners(h).map { insetToward(it, centre, style.hexInset + 0.05f) })
            drawPath(path, color = style.barbarian.copy(alpha = 0.25f))
            drawPath(path, color = style.barbarian, style = Stroke(width = r * 0.07f))
        }
        val badgeAt = Pt(centre.x - r * 0.48f, centre.y - r * 0.34f)
        drawCircle(color = style.barbarian, radius = r * 0.22f, center = badgeAt.offset())
        drawCircle(color = style.pieceOutline, radius = r * 0.22f, center = badgeAt.offset(), style = Stroke(width = r * 0.03f))
        drawCentered(
            measurer = measurer,
            text = "B$count",
            at = badgeAt,
            fontPx = r * 0.24f,
            color = Color.White,
            weight = FontWeight.ExtraBold,
        )
    }
}

private fun DrawScope.drawTbOverPieces(
    state: CatanState,
    targets: BoardTargets,
    board: BoardLayout,
    style: CatanStyle,
    measurer: TextMeasurer,
) {
    val tb = state.tb ?: return
    val r = board.radius

    // Built bridges
    for (edge in tb.bridges.indices) {
        val owner = tb.bridges[edge]
        if (owner == NO_PLAYER) continue
        val (a, b) = board.edgeEnds(edge)
        val from = lerp(a, b, 0.14f)
        val to = lerp(a, b, 0.86f)
        val seatColor = style.seats[owner % style.seats.size]
        drawLine(color = style.bridge, start = from.offset(), end = to.offset(), strokeWidth = r * style.roadWidth * 1.65f, cap = StrokeCap.Butt)
        drawLine(color = seatColor, start = from.offset(), end = to.offset(), strokeWidth = r * style.roadWidth * 0.95f, cap = StrokeCap.Round)
    }

    // Neutral roads
    for (edge in tb.neutralRoads.indices) {
        if (tb.neutralRoads[edge] == NO_PLAYER) continue
        val (a, b) = board.edgeEnds(edge)
        val from = lerp(a, b, 0.16f)
        val to = lerp(a, b, 0.84f)
        drawLine(color = style.pieceOutline, start = from.offset(), end = to.offset(), strokeWidth = r * style.roadWidth * 1.3f, cap = StrokeCap.Round)
        drawLine(color = style.neutralSeat, start = from.offset(), end = to.offset(), strokeWidth = r * style.roadWidth * 0.85f, cap = StrokeCap.Round)
    }

    // Caravans: camels along edges
    for (trail in tb.caravans) {
        for (edge in trail) {
            val mid = board.edgeMidpoint(edge)
            val s = r * 0.18f
            val diamond = Path().apply {
                moveTo(mid.x, mid.y - s)
                lineTo(mid.x + s * 1.2f, mid.y)
                lineTo(mid.x, mid.y + s)
                lineTo(mid.x - s * 1.2f, mid.y)
                close()
            }
            drawPath(diamond, color = style.camel)
            drawPath(diamond, color = style.pieceOutline, style = Stroke(width = r * 0.03f))
        }
    }

    // Barbarian Attack knights on edges
    for (k in tb.tbKnights) {
        val mid = board.edgeMidpoint(k.edge)
        val seatColor = style.seats[k.owner % style.seats.size]
        val rad = r * 0.21f
        drawCircle(color = seatColor, radius = rad, center = mid.offset())
        drawCircle(color = style.pieceOutline, radius = rad, center = mid.offset(), style = Stroke(width = r * 0.04f))
        drawCentered(
            measurer = measurer,
            text = "K",
            at = mid,
            fontPx = r * 0.25f,
            color = seatInkColor(seatColor),
            weight = FontWeight.ExtraBold,
        )
    }

    // Flagship T&B barbarians on edges
    for (edge in tb.barbariansOnEdge) {
        val mid = board.edgeMidpoint(edge)
        val rad = r * 0.20f
        drawCircle(color = style.barbarian, radius = rad, center = mid.offset())
        drawCircle(color = Color.White, radius = rad, center = mid.offset(), style = Stroke(width = r * 0.035f))
        drawCentered(
            measurer = measurer,
            text = "B",
            at = mid,
            fontPx = r * 0.24f,
            color = Color.White,
            weight = FontWeight.ExtraBold,
        )
    }

    // Target rings for selectable T&B knights or barbarian edges
    for (edge in targets.tbKnights + targets.barbarianEdges) {
        val mid = board.edgeMidpoint(edge)
        drawCircle(color = style.target, radius = r * 0.34f, center = mid.offset(), style = Stroke(width = r * 0.07f))
    }
}

private fun DrawScope.drawTbWagonsAndNeutrals(
    state: CatanState,
    board: BoardLayout,
    style: CatanStyle,
    measurer: TextMeasurer,
) {
    val tb = state.tb ?: return
    val r = board.radius

    // Neutral settlements
    for (v in tb.neutralBuildings.indices) {
        if (tb.neutralBuildings[v] == null) continue
        val at = board.vertex(v)
        val s = r * style.settlementSize * 0.92f
        val path = housePath(at, s)
        drawPath(path, color = style.neutralSeat)
        drawPath(path, color = style.pieceOutline, style = Stroke(width = r * 0.045f))
    }

    // Baggage train wagons (slightly offset if multiple share a vertex)
    val byVertex = tb.wagons.withIndex().groupBy { it.value.vertex }
    for ((vertex, group) in byVertex) {
        val base = board.vertex(vertex)
        group.forEachIndexed { idx, (seat, wagon) ->
            val offsetAngle = idx * 1.4f
            val ox = if (group.size > 1) kotlin.math.cos(offsetAngle) * r * 0.22f else 0f
            val oy = if (group.size > 1) kotlin.math.sin(offsetAngle) * r * 0.22f else -r * 0.08f
            val at = Pt(base.x + ox, base.y + oy)
            val s = r * 0.22f
            val seatColor = style.seats[seat % style.seats.size]
            drawRect(color = seatColor, topLeft = Offset(at.x - s, at.y - s * 0.7f), size = Size(s * 2f, s * 1.4f))
            drawRect(color = style.pieceOutline, topLeft = Offset(at.x - s, at.y - s * 0.7f), size = Size(s * 2f, s * 1.4f), style = Stroke(width = r * 0.04f))
            drawCircle(color = style.pieceOutline, radius = s * 0.32f, center = Offset(at.x - s * 0.55f, at.y + s * 0.75f))
            drawCircle(color = style.pieceOutline, radius = s * 0.32f, center = Offset(at.x + s * 0.55f, at.y + s * 0.75f))
            drawCentered(
                measurer = measurer,
                text = wagon.cargo?.name?.take(1) ?: "W",
                at = at,
                fontPx = r * 0.24f,
                color = seatInkColor(seatColor),
                weight = FontWeight.ExtraBold,
            )
        }
    }
}
