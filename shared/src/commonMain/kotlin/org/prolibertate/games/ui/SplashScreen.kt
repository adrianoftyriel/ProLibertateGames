package org.prolibertate.games.ui

import org.prolibertate.games.resources.*

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.prolibertate.games.ui.theme.celticFontFamily
import org.prolibertate.games.ui.theme.TartanBackground
import org.prolibertate.games.ui.theme.WallaceGold
import org.prolibertate.games.ui.theme.threadWidthFor

/** How long the splash holds at full opacity before fading. */
private const val SPLASH_HOLD_MILLIS = 2_000L

private const val SPLASH_FADE_MILLIS = 600

/**
 * The launch screen: Wallace tartan under the crest and name of the house.
 *
 * Drawn as an overlay rather than a separate destination, so the menu is
 * already composed and ready behind it and the fade reveals a live screen
 * instead of a blank one.
 */
@Composable
fun SplashScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var entered by remember { mutableStateOf(false) }
    var fading by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(
        targetValue = if (fading) 0f else 1f,
        animationSpec = tween(durationMillis = SPLASH_FADE_MILLIS),
        label = "splashFade",
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 350),
        label = "splashContentAlpha",
    )
    val contentScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.94f,
        animationSpec = tween(durationMillis = 350),
        label = "splashContentScale",
    )

    LaunchedEffect(Unit) {
        entered = true
        delay(SPLASH_HOLD_MILLIS)
        fading = true
    }

    LaunchedEffect(fading) {
        if (!fading) return@LaunchedEffect
        delay(SPLASH_FADE_MILLIS.toLong())
        onFinished()
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .alpha(alpha)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { fading = true },
    ) {
        // Read the constraints here and hold them in locals: inside Column the
        // implicit receiver becomes ColumnScope, and maxWidth/maxHeight are no
        // longer in scope.
        val shortestSide = minOf(maxWidth, maxHeight).value

        // Weave scale is derived from the sett, not a fixed fraction, so a
        // couple of full repeats are always on screen whatever the threadcount
        // says and whatever the display is.
        val threadWidth = threadWidthFor(across = shortestSide.dp, repeats = 2f)
        val titleSize = (shortestSide * 0.13f).sp
        val crestSize = minOf(shortestSide * 0.22f, 96f).dp
        TartanBackground(
            modifier = Modifier.fillMaxSize(),
            threadWidth = threadWidth,
            // On the bias, matching the icon.
            rotationDegrees = 45f,
        )

        // Radial vignette keeps the crest and lettering legible while letting the
        // tartan show at the edges.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.65f),
                            Color.Black.copy(alpha = 0.30f),
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp)
                .graphicsLayer {
                    this.alpha = contentAlpha
                    scaleX = contentScale
                    scaleY = contentScale
                },
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(Res.drawable.ic_crest_plg),
                contentDescription = null,
                modifier = Modifier.size(crestSize),
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Pro Libertate",
                style = TextStyle(
                    fontFamily = celticFontFamily(),
                    fontSize = titleSize,
                    color = Color(0xFFF7EFD8),
                    textAlign = TextAlign.Center,
                    shadow = Shadow(
                        color = Color.Black,
                        offset = Offset(0f, 3f),
                        blurRadius = 10f,
                    ),
                ),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(1.5.dp)
                    .background(WallaceGold.copy(alpha = 0.8f)),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Games",
                style = TextStyle(
                    fontFamily = celticFontFamily(),
                    fontSize = titleSize,
                    color = WallaceGold,
                    textAlign = TextAlign.Center,
                    shadow = Shadow(
                        color = Color.Black,
                        offset = Offset(0f, 3f),
                        blurRadius = 10f,
                    ),
                ),
            )
        }
    }
}
