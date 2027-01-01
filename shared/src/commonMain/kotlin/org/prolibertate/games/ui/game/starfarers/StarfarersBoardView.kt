package org.prolibertate.games.ui.game.starfarers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.starfarers.NO_PLAYER
import org.prolibertate.games.game.starfarers.NodeKind
import org.prolibertate.games.game.starfarers.PlanetTokenKind
import org.prolibertate.games.game.starfarers.SfBoardState
import org.prolibertate.games.game.starfarers.SfOutpost
import org.prolibertate.games.game.starfarers.SfPlanet
import org.prolibertate.games.game.starfarers.SfShip
import org.prolibertate.games.game.starfarers.ShipKind
import org.prolibertate.games.game.starfarers.StarfarersState
import org.prolibertate.games.game.starfarers.SystemKind
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.stringResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private data class StarSpec(val x: Float, val y: Float, val r: Float, val a: Float)

private val GALAXY_STARS: List<StarSpec> = buildList {
    var s = 1337L
    fun next(): Float {
        s = (s * 6364136223846793005L + 1442695040888963407L)
        return ((s ushr 40).toInt() and 0xFFFF) / 65535f
    }
    repeat(110) {
        add(StarSpec(next(), next(), 0.7f + next() * 1.9f, 0.22f + next() * 0.65f))
    }
}

/**
 * Interactive galaxy map Canvas for Starfarers of Katan.
 * Draws starfield, flight lanes, planetary clusters, face-down/face-up discs,
 * Pirate Bases, Ice Planets, 4 Alien Outposts (with station slots, pod requirements,
 * and remaining card counts), colonies, spaceports, dummy blocked sites, active ships,
 * and legal-move highlight rings.
 */
@Composable
fun StarfarersBoardView(
    state: StarfarersState,
    highlights: StarfarersInteraction.BoardHighlights,
    onNodeTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
    style: StarfarersStyle = LocalStarfarersStyle.current,
    guideFocus: StarfarersTutorial.BoardFocus = StarfarersTutorial.BoardFocus.NONE,
    localSeat: Int = 0,
) {
    val measurer = rememberTextMeasurer()
    val cd = stringResource(Str.sf_lbl_board_cd)
    val density = LocalDensity.current
    val minReachPx = with(density) { 18.dp.toPx() }
    val maxReachPx = with(density) { 30.dp.toPx() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val layout = remember(size, state.board) {
        if (size.width > 0 && size.height > 0) {
            StarfarersGeometry.fit(size.width.toFloat(), size.height.toFloat(), state.board)
        } else {
            null
        }
    }
    val latestTap by rememberUpdatedState(onNodeTap)
    val latestHighlights by rememberUpdatedState(highlights)
    val latestState by rememberUpdatedState(state)

    Box(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size = it }
                .semantics { contentDescription = cd }
                .pointerInput(layout, style, minReachPx, maxReachPx) {
                    detectTapGestures { offset ->
                        val l = layout ?: return@detectTapGestures
                        val tap = SfPt(offset.x, offset.y)
                        // Density-aware reach clamped so tightly spaced home spaceport <-> launch nodes
                        // remain distinguishable on narrow portrait phones.
                        val reach = min((l.unit * style.tapReach), maxReachPx).coerceAtLeast(minReachPx)
                        val nodeReach = min(reach, l.unit * 0.056f).coerceAtLeast(minReachPx * 0.85f)
                        val h = latestHighlights
                        val st = latestState

                        // Priority 1: tappable target nodes (move/land/hazard/spawn/upgrade).
                        val targetHit = if (h.allTappableNodes.isNotEmpty()) {
                            l.nearestNode(tap, nodeReach, h.allTappableNodes)
                        } else {
                            null
                        }
                        if (targetHit != null) {
                            latestTap(targetHit)
                            return@detectTapGestures
                        }

                        // Priority 2: actionable ships (checking visual center offset).
                        val actionableShips = st.ships.filter { it.id in h.actionableShipIds }
                        if (actionableShips.isNotEmpty()) {
                            var bestShip: SfShip? = null
                            var bestDist = reach
                            for (ship in actionableShips) {
                                val hasBuilding = st.siteOwner(ship.nodeId) != NO_PLAYER ||
                                    st.board.node(ship.nodeId).kind == NodeKind.OUTPOST_DOCK
                                val center = StarfarersGeometry.shipVisualCenter(l, ship.nodeId, hasBuilding)
                                val d = tap.distanceTo(center)
                                if (d <= bestDist) {
                                    bestDist = d
                                    bestShip = ship
                                }
                            }
                            if (bestShip != null) {
                                latestTap(bestShip.nodeId)
                                return@detectTapGestures
                            }
                        }

                        // Priority 3: any graph node within reach (allows clearing selection on empty space).
                        val anyNode = l.nearestNode(tap, nodeReach)
                        latestTap(anyNode ?: -1)
                    }
                },
        ) {
            val l = layout ?: return@Canvas
            drawGalaxyBackdrop(style)
            drawSystemHalos(state, l, style, measurer)
            drawGuideFocusBackdrop(state, l, guideFocus, localSeat, style)
            drawFlightLanes(state, l, highlights, style, guideFocus, localSeat)
            drawRelayNodes(state.board, l, style)
            drawPlanets(state, l, style, measurer)
            drawOutposts(state, l, style, measurer)
            drawBuildings(state, l, style)
            drawHighlights(state, l, highlights, style)
            drawGuideFocusForeground(state, l, guideFocus, localSeat, style)
            drawShips(state, l, highlights, style, measurer)
        }
    }
}

private fun DrawScope.drawGalaxyBackdrop(style: StarfarersStyle) {
    drawRect(
        brush = Brush.verticalGradient(listOf(style.spaceTop, style.spaceBottom)),
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(style.nebulaA.copy(alpha = 0.24f), Color.Transparent),
            center = Offset(size.width * 0.26f, size.height * 0.34f),
            radius = size.minDimension * 0.45f,
        ),
        radius = size.minDimension * 0.45f,
        center = Offset(size.width * 0.26f, size.height * 0.34f),
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(style.nebulaB.copy(alpha = 0.20f), Color.Transparent),
            center = Offset(size.width * 0.76f, size.height * 0.56f),
            radius = size.minDimension * 0.42f,
        ),
        radius = size.minDimension * 0.42f,
        center = Offset(size.width * 0.76f, size.height * 0.56f),
    )
    for (star in GALAXY_STARS) {
        drawCircle(
            color = style.starColor.copy(alpha = star.a),
            radius = star.r,
            center = Offset(star.x * size.width, star.y * size.height),
        )
    }
}

private fun DrawScope.drawSystemHalos(
    state: StarfarersState,
    l: SfLayout,
    style: StarfarersStyle,
    measurer: TextMeasurer,
) {
    val haloRadius = l.unit * 0.105f
    val labelSize = (l.unit * 0.022f).coerceAtLeast(8f).toSp()
    for (sys in state.board.systems) {
        val c = l.project(sys.cx, sys.cy)
        val colCount = state.coloniesInSystem(sys.id)
        val maxCol = state.options.maxColoniesPerSystem
        val haloColor = if (sys.kind == SystemKind.HOME) style.systemHalo.copy(alpha = 0.24f) else style.systemHalo.copy(alpha = 0.18f)
        drawCircle(
            color = haloColor,
            radius = haloRadius,
            center = Offset(c.x, c.y),
            style = Stroke(
                width = (l.unit * 0.0025f).coerceAtLeast(1f),
                pathEffect = if (sys.kind == SystemKind.DEEP_SPACE) PathEffect.dashPathEffect(floatArrayOf(6f, 6f)) else null,
            ),
        )
        drawCircle(
            color = if (sys.kind == SystemKind.HOME) style.nebulaA.copy(alpha = 0.10f) else style.nebulaB.copy(alpha = 0.08f),
            radius = haloRadius,
            center = Offset(c.x, c.y),
        )
        val caption = if (sys.kind == SystemKind.HOME) {
            "${sys.greek} · $colCount/$maxCol"
        } else {
            val shortName = sys.name.substringBefore(" ")
            "$shortName $colCount/$maxCol"
        }
        val measured = measurer.measure(
            caption,
            TextStyle(color = style.systemLabel.copy(alpha = 0.85f), fontSize = labelSize, fontWeight = FontWeight.Medium),
        )
        // Positioned clearly below the bottom planet rims and colony badges.
        val labelY = c.y + haloRadius * 0.90f
        drawText(
            measured,
            topLeft = Offset(c.x - measured.size.width / 2f, labelY),
        )
    }
}

private fun DrawScope.drawFlightLanes(
    state: StarfarersState,
    l: SfLayout,
    highlights: StarfarersInteraction.BoardHighlights,
    style: StarfarersStyle,
    guideFocus: StarfarersTutorial.BoardFocus,
    localSeat: Int,
) {
    val laneW = (l.unit * style.laneWidth).coerceAtLeast(1.5f)
    val selectedShip = highlights.selectedShipId?.let { id -> state.ships.firstOrNull { it.id == id } }
    val activeNodes = highlights.moveTargetNodes + (selectedShip?.nodeId?.let { setOf(it) } ?: emptySet())
    val guideFlightNodes = if (guideFocus == StarfarersTutorial.BoardFocus.FLIGHT_LANES) {
        buildSet {
            state.ships.filter { it.owner == localSeat }.forEach { ship ->
                add(ship.nodeId)
                addAll(state.board.neighborsOf(ship.nodeId))
            }
            state.players.getOrNull(localSeat)?.spaceports?.forEach { port ->
                add(port)
                addAll(state.board.neighborsOf(port))
            }
        }
    } else {
        emptySet()
    }
    for ((a, b) in state.board.edges) {
        val pa = l.nodeAt(a)
        val pb = l.nodeAt(b)
        val isActive = selectedShip != null && a in activeNodes && b in activeNodes
        val isGuideLane = guideFocus == StarfarersTutorial.BoardFocus.FLIGHT_LANES &&
            a in guideFlightNodes && b in guideFlightNodes
        drawLine(
            color = when {
                isActive -> style.laneActive.copy(alpha = 0.85f)
                isGuideLane -> style.target.copy(alpha = 0.92f)
                else -> style.lane.copy(alpha = 0.58f)
            },
            start = Offset(pa.x, pa.y),
            end = Offset(pb.x, pb.y),
            strokeWidth = when {
                isActive || isGuideLane -> laneW * 2.0f
                else -> laneW
            },
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawRelayNodes(
    board: SfBoardState,
    l: SfLayout,
    style: StarfarersStyle,
) {
    val r = (l.unit * style.nodeRadius).coerceAtLeast(3.5f)
    for (node in board.nodes) {
        if (node.kind != NodeKind.SPACE) continue
        val p = l.nodeAt(node.id)
        drawCircle(color = style.spaceTop, radius = r, center = Offset(p.x, p.y))
        drawCircle(color = style.lane, radius = r, center = Offset(p.x, p.y), style = Stroke((r * 0.35f).coerceAtLeast(1f)))
    }
}

private fun DrawScope.drawPlanets(
    state: StarfarersState,
    l: SfLayout,
    style: StarfarersStyle,
    measurer: TextMeasurer,
) {
    val outerR = (l.unit * style.planetRadius).coerceAtLeast(11f)
    val innerR = outerR * 0.68f
    val numSize = (outerR * 0.72f).coerceAtLeast(8f).toSp()
    val badgeSize = (outerR * 0.50f).coerceAtLeast(7f).toSp()
    val tagSize = (outerR * 0.36f).coerceAtLeast(6f).toSp()

    for (planet in state.board.planets) {
        // Draw each planet at its own disc center (separate from colony sites between worlds).
        val pt = l.project(planet.cx, planet.cy)
        val center = Offset(pt.x, pt.y)
        val resColor = style.resource[planet.resource] ?: Color.Gray

        drawCircle(color = style.pieceOutline, radius = outerR + 1.5f, center = center)
        drawCircle(color = resColor, radius = outerR, center = center)

        // Localized short resource tag at top edge so colorblind players can identify resources cleanly.
        val resTag = StarfarersText.resourceAbbr(planet.resource)
        val tagM = measurer.measure(
            resTag,
            TextStyle(color = Color.White, fontSize = tagSize, fontWeight = FontWeight.Bold),
        )
        drawText(tagM, topLeft = Offset(center.x - tagM.size.width / 2f, center.y - outerR - tagM.size.height * 0.25f))

        drawPlanetCenter(planet, center, innerR, style, measurer, numSize, badgeSize)
    }
}

private fun DrawScope.drawPlanetCenter(
    planet: SfPlanet,
    center: Offset,
    innerR: Float,
    style: StarfarersStyle,
    measurer: TextMeasurer,
    numSize: TextUnit,
    badgeSize: TextUnit,
) {
    when {
        planet.faceDown || planet.tokenKind == PlanetTokenKind.FACE_DOWN -> {
            drawCircle(color = style.faceDownFill, radius = innerR, center = center)
            drawCircle(color = style.faceDownRim, radius = innerR, center = center, style = Stroke(1.5f))
            val m = measurer.measure("?", TextStyle(color = style.systemLabel, fontSize = numSize, fontWeight = FontWeight.Bold))
            drawText(m, topLeft = Offset(center.x - m.size.width / 2f, center.y - m.size.height / 2f))
        }
        planet.tokenKind == PlanetTokenKind.PIRATE_BASE -> {
            drawCircle(color = style.pirateFill, radius = innerR * 1.15f, center = center)
            drawCircle(color = style.pirateRim, radius = innerR * 1.15f, center = center, style = Stroke(2f))
            val txt = StarfarersText.pirateAbbr(planet.challengeThreshold)
            val m = measurer.measure(txt, TextStyle(color = Color.White, fontSize = badgeSize, fontWeight = FontWeight.ExtraBold))
            drawText(m, topLeft = Offset(center.x - m.size.width / 2f, center.y - m.size.height / 2f))
        }
        planet.tokenKind == PlanetTokenKind.ICE_PLANET -> {
            drawCircle(color = style.iceFill, radius = innerR * 1.15f, center = center)
            drawCircle(color = style.iceRim, radius = innerR * 1.15f, center = center, style = Stroke(2f))
            val txt = StarfarersText.iceAbbr(planet.challengeThreshold)
            val m = measurer.measure(txt, TextStyle(color = Color.White, fontSize = badgeSize, fontWeight = FontWeight.ExtraBold))
            drawText(m, topLeft = Offset(center.x - m.size.width / 2f, center.y - m.size.height / 2f))
        }
        else -> {
            val isHot = planet.number == 6 || planet.number == 8
            val isCleared = planet.tokenKind == PlanetTokenKind.CLEARED_NUMBER
            drawCircle(color = style.tokenFill, radius = innerR, center = center)
            drawCircle(
                color = if (isCleared) style.landTarget else style.tokenRim,
                radius = innerR,
                center = center,
                style = Stroke(if (isCleared) 2f else 1.2f),
            )
            val m = measurer.measure(
                planet.number.toString(),
                TextStyle(
                    color = if (isHot) style.tokenHotInk else style.tokenInk,
                    fontSize = numSize,
                    fontWeight = if (isHot) FontWeight.ExtraBold else FontWeight.Bold,
                ),
            )
            drawText(m, topLeft = Offset(center.x - m.size.width / 2f, center.y - m.size.height / 2f))
        }
    }
}

private fun DrawScope.drawOutposts(
    state: StarfarersState,
    l: SfLayout,
    style: StarfarersStyle,
    measurer: TextMeasurer,
) {
    val r = (l.unit * style.outpostRadius).coerceAtLeast(16f)
    val titleSize = (r * 0.36f).coerceAtLeast(8f).toSp()
    val countSize = (r * 0.42f).coerceAtLeast(8f).toSp()
    val metaSize = (r * 0.27f).coerceAtLeast(6.5f).toSp()

    for (outpost in state.board.outposts) {
        drawSingleOutpost(state, outpost, l, r, style, measurer, titleSize, countSize, metaSize)
    }
}

private fun DrawScope.drawSingleOutpost(
    state: StarfarersState,
    outpost: SfOutpost,
    l: SfLayout,
    r: Float,
    style: StarfarersStyle,
    measurer: TextMeasurer,
    titleSize: TextUnit,
    countSize: TextUnit,
    metaSize: TextUnit,
) {
    val pt = l.nodeAt(outpost.dockNodeId)
    val center = Offset(pt.x, pt.y)
    val civColor = style.alien[outpost.civ] ?: Color.Cyan
    val markerHolder = state.friendshipMarkers[outpost.civ] ?: NO_PLAYER
    val totalStations = state.totalStationsAt(outpost.civ)
    val cardsLeft = state.friendshipDeckCounts[outpost.civ] ?: 0

    // Octagonal alien dock pad
    val oct = Path().apply {
        for (i in 0 until 8) {
            val angle = (PI / 8.0) + i * (PI / 4.0)
            val vx = center.x + (r * cos(angle)).toFloat()
            val vy = center.y + (r * sin(angle)).toFloat()
            if (i == 0) moveTo(vx, vy) else lineTo(vx, vy)
        }
        close()
    }
    drawPath(oct, color = style.spaceTop)
    drawPath(oct, color = civColor, style = Stroke((r * 0.16f).coerceAtLeast(2.2f)))
    drawPath(oct, color = civColor.copy(alpha = 0.25f))

    if (markerHolder != NO_PLAYER) {
        val holderColor = style.seatColor(markerHolder)
        drawCircle(
            color = holderColor,
            radius = r * 1.15f,
            center = center,
            style = Stroke(width = (r * 0.13f).coerceAtLeast(2f)),
        )
    }

    val countM = measurer.measure(
        "$totalStations/${outpost.maxStations}",
        TextStyle(color = Color.White, fontSize = countSize, fontWeight = FontWeight.ExtraBold),
    )
    drawText(countM, topLeft = Offset(center.x - countM.size.width / 2f, center.y - countM.size.height / 2f - r * 0.10f))

    val slotOwners = buildList {
        for (p in state.players) {
            val cnt = p.stations[outpost.civ] ?: 0
            repeat(cnt) { add(p.seat) }
        }
    }
    val pipR = (r * 0.12f).coerceAtLeast(2.2f)
    val pipGap = pipR * 2.55f
    val startX = center.x - pipGap * 2f
    val pipY = center.y + r * 0.34f
    for (i in 0 until outpost.maxStations) {
        val px = startX + i * pipGap
        val owner = slotOwners.getOrNull(i)
        if (owner != null) {
            drawCircle(color = style.pieceOutline, radius = pipR + 1f, center = Offset(px, pipY))
            drawCircle(color = style.seatColor(owner), radius = pipR, center = Offset(px, pipY))
        } else {
            drawCircle(color = Color.White.copy(alpha = 0.35f), radius = pipR, center = Offset(px, pipY), style = Stroke(1f))
        }
    }

    // Short localized civ name above dock
    val name = StarfarersText.alienShort(outpost.civ)
    val nameM = measurer.measure(
        name,
        TextStyle(color = style.systemLabel, fontSize = titleSize, fontWeight = FontWeight.Bold),
    )
    drawText(nameM, topLeft = Offset(center.x - nameM.size.width / 2f, center.y - r - nameM.size.height * 1.15f))

    // Freight Pods needed & Friendship Cards remaining below dock
    val podsNeeded = (totalStations + 1).coerceAtMost(outpost.maxStations)
    val meta = StarfarersText.outpostPodsInfo(podsNeeded, cardsLeft)
    val metaM = measurer.measure(
        meta,
        TextStyle(color = style.systemLabel.copy(alpha = 0.90f), fontSize = metaSize, fontWeight = FontWeight.Medium),
    )
    drawText(metaM, topLeft = Offset(center.x - metaM.size.width / 2f, center.y + r * 1.18f))
}

private fun DrawScope.drawBuildings(
    state: StarfarersState,
    l: SfLayout,
    style: StarfarersStyle,
) {
    val planetR = (l.unit * style.planetRadius).coerceAtLeast(11f)
    val colonyR = (l.unit * 0.0125f).coerceAtLeast(6.5f)
    val siteR = (colonyR * 0.72f).coerceAtLeast(4.5f)

    // Draw open colony-site sockets directly BETWEEN worlds so buildable intersections are unmistakable.
    for (node in state.board.nodes) {
        if (node.kind != NodeKind.HOME_SITE && node.kind != NodeKind.PLANET_SITE) continue
        if (state.siteOwner(node.id) != NO_PLAYER) continue
        val p = l.nodeAt(node.id)
        val blocked = state.isBlockedByHazard(node.id)
        drawCircle(color = style.spaceTop, radius = siteR, center = Offset(p.x, p.y))
        drawCircle(
            color = if (blocked) style.hazardTarget.copy(alpha = 0.75f) else style.systemLabel.copy(alpha = 0.55f),
            radius = siteR,
            center = Offset(p.x, p.y),
            style = Stroke(width = 1.5f),
        )
    }

    // 3-player blocked 4th home sites sit directly on the colony-site intersections.
    for (siteId in state.dummySites) {
        val p = l.nodeAt(siteId)
        drawCircle(color = style.pieceOutline, radius = colonyR + 1f, center = Offset(p.x, p.y))
        drawCircle(color = style.dummyColor, radius = colonyR, center = Offset(p.x, p.y))
        val d = colonyR * 0.45f
        drawLine(Color.White, Offset(p.x - d, p.y - d), Offset(p.x + d, p.y + d), 1.8f, StrokeCap.Round)
        drawLine(Color.White, Offset(p.x - d, p.y + d), Offset(p.x + d, p.y - d), 1.8f, StrokeCap.Round)
    }

    // Colonies and Spaceports sit squarely on the colony-site intersections between worlds.
    for (player in state.players) {
        val color = style.seatColor(player.seat)
        val ink = sfSeatInk(color)

        for (siteId in player.colonies) {
            val p = l.nodeAt(siteId)
            drawCircle(color = style.pieceOutline, radius = colonyR + 1.8f, center = Offset(p.x, p.y))
            drawCircle(color = color, radius = colonyR, center = Offset(p.x, p.y))
            drawSfSeatCrest(player.seat, Offset(p.x, p.y), colonyR * 0.55f, ink)
        }

        for (siteId in player.spaceports) {
            val p = l.nodeAt(siteId)
            val spR = colonyR * 1.18f
            // Outer orbital docking ring marks a Spaceport clearly without covering neighboring worlds.
            drawCircle(
                color = color,
                radius = spR * 1.42f,
                center = Offset(p.x, p.y),
                style = Stroke(width = (planetR * 0.14f).coerceAtLeast(2.2f)),
            )
            drawRoundRect(
                color = style.pieceOutline,
                topLeft = Offset(p.x - spR - 1.5f, p.y - spR - 1.5f),
                size = Size((spR + 1.5f) * 2f, (spR + 1.5f) * 2f),
                cornerRadius = CornerRadius(4f, 4f),
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(p.x - spR, p.y - spR),
                size = Size(spR * 2f, spR * 2f),
                cornerRadius = CornerRadius(3f, 3f),
            )
            drawSfSeatCrest(player.seat, Offset(p.x, p.y), spR * 0.58f, ink)
        }
    }
}

private fun DrawScope.drawHighlights(
    state: StarfarersState,
    l: SfLayout,
    highlights: StarfarersInteraction.BoardHighlights,
    style: StarfarersStyle,
) {
    val planetR = (l.unit * style.planetRadius).coerceAtLeast(11f)
    val baseRing = (l.unit * 0.022f).coerceAtLeast(9f)

    fun ringAt(x: Float, y: Float, radius: Float, color: Color, dashed: Boolean = false) {
        drawCircle(
            color = color.copy(alpha = 0.22f),
            radius = radius,
            center = Offset(x, y),
        )
        drawCircle(
            color = color,
            radius = radius,
            center = Offset(x, y),
            style = Stroke(
                width = (l.unit * 0.0055f).coerceAtLeast(2.2f),
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6f, 4f)) else null,
            ),
        )
    }

    fun ring(nodeId: Int, radius: Float, color: Color, dashed: Boolean = false) {
        val p = l.nodeAt(nodeId)
        ringAt(p.x, p.y, radius, color, dashed)
    }

    for (nodeId in highlights.spawnNodes) {
        ring(nodeId, baseRing * 1.15f, style.targetSelected)
    }
    for (nodeId in highlights.spaceportUpgradeNodes) {
        ring(nodeId, baseRing * 1.25f, style.target)
    }
    for (nodeId in highlights.moveTargetNodes) {
        val hasOutpost = state.board.node(nodeId).kind == NodeKind.OUTPOST_DOCK
        val r = if (hasOutpost) (l.unit * style.outpostRadius).coerceAtLeast(16f) * 1.24f else baseRing * 1.12f
        ring(nodeId, r, style.targetSelected, dashed = true)
    }
    for (planetId in highlights.hazardPlanetIds) {
        val pl = state.board.planets.getOrNull(planetId) ?: continue
        val pt = l.project(pl.cx, pl.cy)
        ringAt(pt.x, pt.y, planetR * 1.38f, style.hazardTarget)
    }
    for (nodeId in highlights.landColonyNodes) {
        ring(nodeId, baseRing * 1.28f, style.landTarget)
    }
    for (nodeId in highlights.landTradeNodes) {
        ring(nodeId, (l.unit * style.outpostRadius).coerceAtLeast(16f) * 1.30f, style.landTarget)
    }
}

private fun DrawScope.drawGuideFocusBackdrop(
    state: StarfarersState,
    l: SfLayout,
    focus: StarfarersTutorial.BoardFocus,
    localSeat: Int,
    style: StarfarersStyle,
) {
    if (focus == StarfarersTutorial.BoardFocus.NONE) return
    val haloRadius = l.unit * 0.118f
    val ringColor = style.target
    val strokeW = (l.unit * 0.006f).coerceAtLeast(2.5f)
    when (focus) {
        StarfarersTutorial.BoardFocus.HOME_SYSTEMS -> {
            for (sys in state.board.systems.filter { it.kind == SystemKind.HOME }) {
                val c = l.project(sys.cx, sys.cy)
                drawCircle(color = ringColor.copy(alpha = 0.18f), radius = haloRadius, center = Offset(c.x, c.y))
                drawCircle(color = ringColor, radius = haloRadius, center = Offset(c.x, c.y), style = Stroke(strokeW))
            }
        }
        StarfarersTutorial.BoardFocus.DEEP_SPACE -> {
            for (sys in state.board.systems.filter { it.kind == SystemKind.DEEP_SPACE }) {
                val c = l.project(sys.cx, sys.cy)
                drawCircle(color = ringColor.copy(alpha = 0.16f), radius = haloRadius, center = Offset(c.x, c.y))
                drawCircle(
                    color = ringColor,
                    radius = haloRadius,
                    center = Offset(c.x, c.y),
                    style = Stroke(strokeW, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))),
                )
            }
        }
        StarfarersTutorial.BoardFocus.HAZARDS -> {
            val revealedHazards = state.board.planets.filter {
                !it.faceDown && (it.tokenKind == PlanetTokenKind.PIRATE_BASE || it.tokenKind == PlanetTokenKind.ICE_PLANET)
            }
            if (revealedHazards.isEmpty()) {
                for (sys in state.board.systems.filter { it.kind == SystemKind.DEEP_SPACE }) {
                    val c = l.project(sys.cx, sys.cy)
                    drawCircle(color = style.hazardTarget.copy(alpha = 0.14f), radius = haloRadius, center = Offset(c.x, c.y))
                    drawCircle(
                        color = style.hazardTarget.copy(alpha = 0.85f),
                        radius = haloRadius,
                        center = Offset(c.x, c.y),
                        style = Stroke(strokeW, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))),
                    )
                }
            }
        }
        else -> Unit
    }
}

private fun DrawScope.drawGuideFocusForeground(
    state: StarfarersState,
    l: SfLayout,
    focus: StarfarersTutorial.BoardFocus,
    localSeat: Int,
    style: StarfarersStyle,
) {
    if (focus == StarfarersTutorial.BoardFocus.NONE) return
    val ringColor = style.target
    val strokeW = (l.unit * 0.0065f).coerceAtLeast(2.8f)
    val planetR = (l.unit * style.planetRadius).coerceAtLeast(11f)
    val siteRingR = (l.unit * 0.025f).coerceAtLeast(11f)
    when (focus) {
        StarfarersTutorial.BoardFocus.ALIEN_OUTPOSTS -> {
            val outR = (l.unit * style.outpostRadius).coerceAtLeast(16f) * 1.42f
            for (outpost in state.board.outposts) {
                val p = l.nodeAt(outpost.dockNodeId)
                drawCircle(color = ringColor.copy(alpha = 0.18f), radius = outR, center = Offset(p.x, p.y))
                drawCircle(color = ringColor, radius = outR, center = Offset(p.x, p.y), style = Stroke(strokeW))
            }
        }
        StarfarersTutorial.BoardFocus.SHIPS -> {
            val shipRingR = (l.unit * style.shipRadius).coerceAtLeast(9f) * 2.1f
            val targets = state.ships.filter { it.owner == localSeat }.ifEmpty { state.ships }
            for (ship in targets) {
                val hasBuilding = state.siteOwner(ship.nodeId) != NO_PLAYER ||
                    state.board.node(ship.nodeId).kind == NodeKind.OUTPOST_DOCK
                val c = StarfarersGeometry.shipVisualCenter(l, ship.nodeId, hasBuilding)
                drawCircle(color = ringColor.copy(alpha = 0.22f), radius = shipRingR, center = Offset(c.x, c.y))
                drawCircle(color = ringColor, radius = shipRingR, center = Offset(c.x, c.y), style = Stroke(strokeW))
            }
        }
        StarfarersTutorial.BoardFocus.SPACEPORTS -> {
            val ports = state.players.getOrNull(localSeat)?.spaceports.orEmpty()
            for (siteId in ports) {
                val p = l.nodeAt(siteId)
                drawCircle(color = ringColor.copy(alpha = 0.24f), radius = siteRingR * 1.35f, center = Offset(p.x, p.y))
                drawCircle(color = ringColor, radius = siteRingR * 1.35f, center = Offset(p.x, p.y), style = Stroke(strokeW))
            }
        }
        StarfarersTutorial.BoardFocus.COLONY_SITES -> {
            for (node in state.board.nodes) {
                if (node.kind != NodeKind.PLANET_SITE && node.kind != NodeKind.HOME_SITE) continue
                if (state.siteOwner(node.id) != NO_PLAYER) continue
                val p = l.nodeAt(node.id)
                drawCircle(color = style.landTarget.copy(alpha = 0.20f), radius = siteRingR, center = Offset(p.x, p.y))
                drawCircle(color = style.landTarget, radius = siteRingR, center = Offset(p.x, p.y), style = Stroke(strokeW * 0.85f))
            }
        }
        StarfarersTutorial.BoardFocus.HAZARDS -> {
            for (pl in state.board.planets) {
                if (pl.faceDown) continue
                if (pl.tokenKind != PlanetTokenKind.PIRATE_BASE && pl.tokenKind != PlanetTokenKind.ICE_PLANET) continue
                val pt = l.project(pl.cx, pl.cy)
                drawCircle(color = style.hazardTarget.copy(alpha = 0.25f), radius = planetR * 1.55f, center = Offset(pt.x, pt.y))
                drawCircle(color = style.hazardTarget, radius = planetR * 1.55f, center = Offset(pt.x, pt.y), style = Stroke(strokeW))
            }
        }
        else -> Unit
    }
}

private fun DrawScope.drawShips(
    state: StarfarersState,
    l: SfLayout,
    highlights: StarfarersInteraction.BoardHighlights,
    style: StarfarersStyle,
    measurer: TextMeasurer,
) {
    val r = (l.unit * style.shipRadius).coerceAtLeast(9f)
    val badgeSize = (r * 0.78f).coerceAtLeast(7f).toSp()

    for (ship in state.ships) {
        val hasBuilding = state.siteOwner(ship.nodeId) != NO_PLAYER ||
            state.board.node(ship.nodeId).kind == NodeKind.OUTPOST_DOCK
        val pos = StarfarersGeometry.shipVisualCenter(l, ship.nodeId, hasBuilding)
        val c = Offset(pos.x, pos.y)
        val seatColor = style.seatColor(ship.owner)
        val ink = sfSeatInk(seatColor)
        val isSelected = ship.id == highlights.selectedShipId
        val isActionable = ship.id in highlights.actionableShipIds

        if (isSelected || isActionable) {
            drawCircle(
                color = if (isSelected) style.targetSelected else style.target,
                radius = r * (if (isSelected) 1.55f else 1.35f),
                center = c,
                style = Stroke(width = if (isSelected) 3f else 2f),
            )
        }

        val hull = Path().apply {
            if (ship.kind == ShipKind.COLONY) {
                moveTo(c.x, c.y - r * 1.15f)
                lineTo(c.x + r * 0.92f, c.y + r * 0.85f)
                lineTo(c.x, c.y + r * 0.45f)
                lineTo(c.x - r * 0.92f, c.y + r * 0.85f)
                close()
            } else {
                moveTo(c.x, c.y - r * 1.05f)
                lineTo(c.x + r * 1.05f, c.y)
                lineTo(c.x + r * 0.65f, c.y + r * 0.85f)
                lineTo(c.x - r * 0.65f, c.y + r * 0.85f)
                lineTo(c.x - r * 1.05f, c.y)
                close()
            }
        }
        drawPath(hull, color = seatColor)
        drawPath(hull, color = style.pieceOutline, style = Stroke((r * 0.16f).coerceAtLeast(1.8f)))

        val kindTxt = StarfarersText.shipAbbr(ship.kind)
        val km = measurer.measure(kindTxt, TextStyle(color = ink, fontSize = badgeSize, fontWeight = FontWeight.ExtraBold))
        drawText(km, topLeft = Offset(c.x - km.size.width / 2f, c.y - km.size.height / 2f + r * 0.05f))

        if (ship.mpLeft > 0) {
            val mpCenter = Offset(c.x + r * 0.88f, c.y - r * 0.68f)
            val mpR = (r * 0.56f).coerceAtLeast(6.5f)
            drawCircle(color = style.pieceOutline, radius = mpR + 1f, center = mpCenter)
            drawCircle(color = style.targetSelected, radius = mpR, center = mpCenter)
            val mpM = measurer.measure(
                ship.mpLeft.toString(),
                TextStyle(color = Color(0xFF0A1220), fontSize = (mpR * 1.25f).coerceAtLeast(7f).toSp(), fontWeight = FontWeight.ExtraBold),
            )
            drawText(mpM, topLeft = Offset(mpCenter.x - mpM.size.width / 2f, mpCenter.y - mpM.size.height / 2f))
        }
    }
}
