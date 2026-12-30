package org.prolibertate.games.ui.game.starfarers

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import org.prolibertate.games.game.starfarers.AlienCiv
import org.prolibertate.games.game.starfarers.SfBall
import org.prolibertate.games.game.starfarers.SfResource

/**
 * Every visual decision for the Starfarers of Katan screen in one place.
 *
 * The board defaults to a rich deep-space palette even in light app theme
 * (with slightly brighter rim lighting in light mode and deeper blacks in dark mode)
 * so glowing flight lanes, planets, and ships pop crisply at any viewport size.
 */
@Immutable
data class StarfarersStyle(
    // --- Galaxy backdrop ----------------------------------------------------
    val spaceTop: Color,
    val spaceBottom: Color,
    val nebulaA: Color,
    val nebulaB: Color,
    val starColor: Color,
    val lane: Color,
    val laneActive: Color,
    val systemHalo: Color,
    val systemLabel: Color,

    // --- Planets & discs ----------------------------------------------------
    val faceDownFill: Color,
    val faceDownRim: Color,
    val tokenFill: Color,
    val tokenRim: Color,
    val tokenInk: Color,
    val tokenHotInk: Color,
    val pirateFill: Color,
    val pirateRim: Color,
    val iceFill: Color,
    val iceRim: Color,
    val dummyColor: Color,

    // --- Resources ----------------------------------------------------------
    val resource: Map<SfResource, Color>,
    val resourceInk: Color,

    // --- Alien civilizations ------------------------------------------------
    val alien: Map<AlienCiv, Color>,
    val alienInk: Color,

    // --- Mothership balls ---------------------------------------------------
    val ball: Map<SfBall, Color>,
    val ballInk: Map<SfBall, Color>,

    // --- Players ------------------------------------------------------------
    val seats: List<Color>,
    val pieceOutline: Color,

    // --- Interaction feedback ----------------------------------------------
    val target: Color,
    val targetSelected: Color,
    val hazardTarget: Color,
    val landTarget: Color,
    val hudSurface: Color,
    val hudBorder: Color,

    // --- Metrics (fractions of board min dimension) ------------------------
    val nodeRadius: Float = 0.013f,
    val planetRadius: Float = 0.036f,
    val outpostRadius: Float = 0.044f,
    val shipRadius: Float = 0.024f,
    val laneWidth: Float = 0.0045f,
    val tapReach: Float = 0.068f,
)

private val ResourceColors = mapOf(
    SfResource.FUEL to Color(0xFFE65100),   // vivid amber-orange fuel
    SfResource.FOOD to Color(0xFF43A047),   // hydroponic green food
    SfResource.ORE to Color(0xFF5C6BC0),    // crystalline indigo-steel ore
    SfResource.CARBON to Color(0xFF455A64), // dark slate carbon
    SfResource.GOODS to Color(0xFFAB47BC),  // luxury magenta-violet goods
)

private val AlienColors = mapOf(
    AlienCiv.GREEN_FOLK to Color(0xFF2E7D32),
    AlienCiv.MERCHANTS to Color(0xFFF9A825),
    AlienCiv.SCIENTISTS to Color(0xFF00ACC1),
    AlienCiv.DIPLOMATS to Color(0xFFEC407A),
)

private val BallColors = mapOf(
    SfBall.YELLOW to Color(0xFFFDD835),
    SfBall.RED to Color(0xFFE53935),
    SfBall.BLUE to Color(0xFF1E88E5),
    SfBall.BLACK to Color(0xFF212121),
)

private val BallInks = mapOf(
    SfBall.YELLOW to Color(0xFF212121),
    SfBall.RED to Color(0xFFFFFFFF),
    SfBall.BLUE to Color(0xFFFFFFFF),
    SfBall.BLACK to Color(0xFFFFFFFF),
)

private val SeatColors = listOf(
    Color(0xFF2979FF), // Blue
    Color(0xFFFF6D00), // Orange
    Color(0xFFF5F5F5), // White
    Color(0xFFAB47BC), // Purple
)

private val LightStyle = StarfarersStyle(
    spaceTop = Color(0xFF0F1B33),
    spaceBottom = Color(0xFF1B2B4B),
    nebulaA = Color(0xFF3949AB),
    nebulaB = Color(0xFF00838F),
    starColor = Color(0xFFE3F2FD),
    lane = Color(0xFF5C7AA8),
    laneActive = Color(0xFF00E5FF),
    systemHalo = Color(0xFF7997C6),
    systemLabel = Color(0xFFD6E4FF),
    faceDownFill = Color(0xFF2A3A59),
    faceDownRim = Color(0xFF7E96BF),
    tokenFill = Color(0xFFF7F0DC),
    tokenRim = Color(0xFFB59B6B),
    tokenInk = Color(0xFF1E222A),
    tokenHotInk = Color(0xFFC62828),
    pirateFill = Color(0xFF4A141C),
    pirateRim = Color(0xFFFF5252),
    iceFill = Color(0xFF143D52),
    iceRim = Color(0xFF80D8FF),
    dummyColor = Color(0xFF546E7A),
    resource = ResourceColors,
    resourceInk = Color(0xFFFFFFFF),
    alien = AlienColors,
    alienInk = Color(0xFFFFFFFF),
    ball = BallColors,
    ballInk = BallInks,
    seats = SeatColors,
    pieceOutline = Color(0xFF0B101C),
    target = Color(0xFFFFEB3B),
    targetSelected = Color(0xFF00E5FF),
    hazardTarget = Color(0xFFFF5252),
    landTarget = Color(0xFF69F0AE),
    hudSurface = Color(0xFF13223D),
    hudBorder = Color(0xFF2E4770),
)

private val DarkStyle = LightStyle.copy(
    spaceTop = Color(0xFF060B16),
    spaceBottom = Color(0xFF0E172A),
    nebulaA = Color(0xFF283593),
    nebulaB = Color(0xFF006064),
    lane = Color(0xFF3E557A),
    faceDownFill = Color(0xFF1E2A42),
    tokenFill = Color(0xFFEAE0C8),
    hudSurface = Color(0xFF0C1526),
    hudBorder = Color(0xFF223557),
)

/** Returns the Starfarers style matching the app's light or dark theme. */
fun starfarersStyle(dark: Boolean): StarfarersStyle = if (dark) DarkStyle else LightStyle

val LocalStarfarersStyle = staticCompositionLocalOf { LightStyle }

/** High-contrast color helper for seat badges. */
fun StarfarersStyle.seatColor(seat: Int): Color =
    seats[((seat % seats.size) + seats.size) % seats.size]
