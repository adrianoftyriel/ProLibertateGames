package org.prolibertate.games.ui.game.catan

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import org.prolibertate.games.game.catan.Commodity
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.catan.Terrain
import org.prolibertate.games.game.catan.Track

/**
 * Every visual decision for the Katan screen, in one place.
 *
 * **To restyle Katan, edit this file.** Nothing else in `ui/game/catan/` hard-
 * codes a colour or a proportion: the board, the hand, the player strip and the
 * dialogs all read a [CatanStyle] from [LocalCatanStyle]. A different art
 * direction is a different [CatanStyle] value (see [catanStyle]); a new theme
 * can be supplied at the screen's root with
 * `CompositionLocalProvider(LocalCatanStyle provides myStyle)`.
 *
 * Wording is the same story in [CatanText]; geometry is in [CatanGeometry].
 *
 * Proportions are fractions of the *hex radius* (centre of a hex to one of its
 * corners), so they scale with the board whatever the screen size.
 */
@Immutable
data class CatanStyle(
    // --- Board surfaces -----------------------------------------------------
    /** The water around the island. */
    val sea: Color,
    /** Fill of each hex by terrain. */
    val terrain: Map<Terrain, Color>,
    /** Outline between hexes. */
    val hexEdge: Color,
    /** The number-token disc, and the ink for ordinary and hot (6 / 8) numbers. */
    val token: Color,
    val tokenInk: Color,
    val tokenHotInk: Color,
    /** The robber's pawn. */
    val robber: Color,
    /** Outline and wash on hexes that produced for the latest dice roll. */
    val rolled: Color,
    /** Harbour marker disc and its ink. */
    val portMarker: Color,
    val portInk: Color,

    // --- Resources (hand tiles, trade pickers, harbour markers) -------------
    val resource: Map<Resource, Color>,
    val resourceInk: Color,

    // --- Cities & Knights ---------------------------------------------------
    /** Commodity cards: cloth, coin and paper. */
    val commodity: Map<Commodity, Color> = LightCommodities,
    /** Ink on a commodity tile (paper is pale, so it is not white). */
    val commodityInk: Map<Commodity, Color> = LightCommodityInk,
    /** The colour of each improvement track, its city gate, its deck and its metropolis. */
    val track: Map<Track, Color> = LightTracks,
    /** Wall round a city, and the barbarian strip. */
    val wall: Color = Color(0xFF5D4037),
    val barbarian: Color = Color(0xFFB71C1C),
    /** The halo round a knight that is awake. White, so it is not mistaken for the yellow tap ring. */
    val knightReady: Color = Color(0xFFFFFFFF),

    // --- Players ------------------------------------------------------------
    /** One colour per seat, in seat order. Roads, settlements, cities, player strip. */
    val seats: List<Color>,
    /** Outline drawn round every piece so any seat colour reads on any terrain. */
    val pieceOutline: Color,

    // --- Interaction feedback ----------------------------------------------
    /** Marks where the player may build or move right now. */
    val target: Color,
    /** The setup settlement that has been chosen and is waiting for its road. */
    val targetSelected: Color,

    // --- Metrics (fractions of the hex radius) ------------------------------
    /** How far each tile polygon is pulled in from its corners, leaving a gap. */
    val hexInset: Float = 0.04f,
    val roadWidth: Float = 0.20f,
    val settlementSize: Float = 0.30f,
    val citySize: Float = 0.42f,
    val tokenRadius: Float = 0.36f,
    val robberSize: Float = 0.34f,
    /** Seafarers: the pirate's flag, and the hull and sail of a ship. */
    val pirate: Color = Color(0xFF000000),
    val shipSail: Color = Color(0xFFFFFFFF),
    val portRadius: Float = 0.46f,
    val targetRadius: Float = 0.20f,
    /** How close a tap must land to a vertex / edge / hex centre to count. */
    val tapReach: Float = 0.55f,
    val tokenText: Float = 0.34f,
    val portText: Float = 0.27f,
    val knightSize: Float = 0.30f,

    // --- Illustrated map & 2.5D shading accents -----------------------------
    val seaDeep: Color = Color(0xFF21547A),
    val seaFoam: Color = Color(0xFFE3F2FD),
    val terrainAccent: Map<Terrain, Color> = LightTerrainAccents,
    val tokenRim: Color = Color(0xFFB59B6B),
    val robberHighlight: Color = Color(0xFF546E7A),

    // --- Traders & Barbarians -----------------------------------------------
    val river: Color = Color(0xFF1E88E5),
    val bridge: Color = Color(0xFF6D4C41),
    val camel: Color = Color(0xFFD4A359),
    val wagon: Color = Color(0xFF5D4037),
    val neutralSeat: Color = Color(0xFF78909C),
    val fish: Color = Color(0xFF0288D1),
    val goldCoin: Color = Color(0xFFFFB300),
)

private val LightTerrainAccents = mapOf(
    Terrain.FOREST to Color(0xFF194222),
    Terrain.PASTURE to Color(0xFF689F38),
    Terrain.FIELDS to Color(0xFFC49000),
    Terrain.HILLS to Color(0xFF7D2E15),
    Terrain.MOUNTAINS to Color(0xFF45515E),
    Terrain.DESERT to Color(0xFFC4A86B),
    Terrain.SEA to Color(0xFF21547A),
    Terrain.GOLD to Color(0xFFC47F00),
    Terrain.FOG to Color(0xFF8C97A1),
    Terrain.VILLAGE to Color(0xFF6B3E87),
    Terrain.FORTRESS to Color(0xFF262A30),
    Terrain.LAKE to Color(0xFF1565C0),
    Terrain.SWAMP to Color(0xFF33691E),
    Terrain.OASIS to Color(0xFF2E7D32),
    Terrain.CASTLE to Color(0xFF455A64),
    Terrain.GLASSWORKS to Color(0xFF00838F),
    Terrain.QUARRY to Color(0xFF546E7A),
)

private val LightCommodities = mapOf(
    Commodity.CLOTH to Color(0xFF7E57C2),
    Commodity.COIN to Color(0xFFF9A825),
    Commodity.PAPER to Color(0xFFECEFF1),
)

private val LightCommodityInk = mapOf(
    Commodity.CLOTH to Color(0xFFFFFFFF),
    Commodity.COIN to Color(0xFF3E2723),
    Commodity.PAPER to Color(0xFF263238),
)

private val LightTracks = mapOf(
    Track.TRADE to Color(0xFFF2C300),
    Track.POLITICS to Color(0xFF1E6FD9),
    Track.SCIENCE to Color(0xFF2E9E4F),
)

/** The light palette, which is also the reference for the dark one. */
private val LightStyle = CatanStyle(
    sea = Color(0xFF3A7CA5),
    terrain = mapOf(
        Terrain.FOREST to Color(0xFF2F6B3A),
        Terrain.PASTURE to Color(0xFF9CCC65),
        Terrain.FIELDS to Color(0xFFE8C84A),
        Terrain.HILLS to Color(0xFFB4532F),
        Terrain.MOUNTAINS to Color(0xFF7C8794),
        Terrain.DESERT to Color(0xFFE6D3A0),
        // Seafarers. Sea hexes are drawn as a faint wash over the water; gold is a rich yellow.
        Terrain.SEA to Color(0xFF3A7CA5),
        Terrain.GOLD to Color(0xFFF2B01E),
        // Land not yet found: a pale grey bank of fog with a question mark.
        Terrain.FOG to Color(0xFFB9C2C9),
        // Cloth villages: a dyed-cloth purple.
        Terrain.VILLAGE to Color(0xFF9B6BB5),
        // A pirate fortress: dark stone.
        Terrain.FORTRESS to Color(0xFF4A4F57),
        // Traders & Barbarians terrains.
        Terrain.LAKE to Color(0xFF2980B9),
        Terrain.SWAMP to Color(0xFF687F4A),
        Terrain.OASIS to Color(0xFFDFC88E),
        Terrain.CASTLE to Color(0xFF8D99AE),
        Terrain.GLASSWORKS to Color(0xFF4DD0E1),
        Terrain.QUARRY to Color(0xFFB0BEC5),
    ),
    hexEdge = Color(0x55000000),
    token = Color(0xFFF7EFD9),
    tokenInk = Color(0xFF2B2B2B),
    tokenHotInk = Color(0xFFC62828),
    robber = Color(0xFF263238),
    rolled = Color(0xFFFFFFFF),
    portMarker = Color(0xFFFFF8E1),
    portInk = Color(0xFF2B2B2B),
    resource = mapOf(
        Resource.LUMBER to Color(0xFF2F6B3A),
        Resource.BRICK to Color(0xFFB4532F),
        Resource.WOOL to Color(0xFF8BC34A),
        Resource.GRAIN to Color(0xFFE0B020),
        Resource.ORE to Color(0xFF6B7684),
    ),
    resourceInk = Color(0xFFFFFFFF),
    seats = listOf(
        Color(0xFF1565C0), // blue
        Color(0xFFEF6C00), // orange
        Color(0xFFF5F5F5), // white
        Color(0xFF8E24AA), // purple
    ),
    pieceOutline = Color(0xFF1B1B1B),
    target = Color(0xFFFFEB3B),
    targetSelected = Color(0xFF00E5FF),
)

/** Deeper sea and slightly dimmer land so the board is not a glare at night. */
private val DarkStyle = LightStyle.copy(
    sea = Color(0xFF14354D),
    seaDeep = Color(0xFF0A1F30),
    seaFoam = Color(0xFF7CB2D1),
    terrain = LightStyle.terrain.mapValues { (_, c) -> c.dim(0.82f) },
    terrainAccent = LightTerrainAccents.mapValues { (_, c) -> c.dim(0.80f) },
    token = Color(0xFFE9DFC4),
)

/** The style for the current light / dark setting. */
fun catanStyle(dark: Boolean): CatanStyle = if (dark) DarkStyle else LightStyle

/**
 * What the Katan composables read their look from. Defaults to the light style
 * so a preview or a test with no provider still draws something sensible;
 * [CatanScreen] provides the right one for the current theme.
 */
val LocalCatanStyle = staticCompositionLocalOf { LightStyle }

private fun Color.dim(factor: Float): Color =
    Color(red * factor, green * factor, blue * factor, alpha)
