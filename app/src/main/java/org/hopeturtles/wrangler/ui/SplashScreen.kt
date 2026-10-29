package org.hopeturtles.wrangler.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.hopeturtles.wrangler.R

/**
 * Swim (logo-2, logo-3) twice at 0.5 s a frame, then hold the smile
 * (turtles-ascii-logo.txt) for a second. Frames cut, like the OLED.
 */
private val SEQUENCE: List<Pair<String, Long>> = listOf(
    TurtleAscii.SWIM_2 to 500L,
    TurtleAscii.SWIM_3 to 500L,
    TurtleAscii.SWIM_2 to 500L,
    TurtleAscii.SWIM_3 to 500L,
    TurtleAscii.SMILE to 1_000L,
)
private const val FADE_MS = 300

/**
 * A faint drop shadow that lifts the green icon off the green contours.
 * Drawn as a blurred rounded rect (wrangler-app-icon.svg's corners: 20.12
 * on a 100.59 square) because elevation shadows don't show inside the
 * splash's alpha layers.
 */
internal fun Modifier.iconShadow() = drawBehind {
    val r = size.minDimension * 0.2f
    val paint = Paint().asFrameworkPaint().apply {
        color = android.graphics.Color.BLACK
        setShadowLayer(14.dp.toPx(), 0f, 6.dp.toPx(), Color.Black.copy(alpha = 0.45f).toArgb())
    }
    drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint) }
}

/**
 * Full-screen splash over the topographic contours
 * (`res/drawable-nodpi/splash_background.webp`, rendered from
 * `resources/splash-background.svg` at 1620×2880: a raster, because the
 * vector took ~2 s to parse on the main thread. Two shadings: brighter on
 * #017919 for light mode, darker on #004400 in `drawable-night-nodpi`;
 * the system launch splash colours in values(-night)-v31 match them). The app icon and the Wrangler wordmark sit in the centre
 * (the swimming turtle is set aside for now, but [SEQUENCE] still sets how
 * long the splash shows); the small h2h logo, the motto (40% of the
 * width) and the version sit at the bottom. Then the whole splash fades
 * away to reveal the app (which has been starting underneath it).
 * [AboutScreen] reuses the centre and the bottom.
 */
@Composable
fun SplashScreen(onDone: () -> Unit) {
    var frame by remember { mutableStateOf(SEQUENCE.first().first) }
    val screen = remember { Animatable(1f) }      // whole-splash opacity (fade-out)
    val turtle = remember { Animatable(0f) }      // content opacity (fade-in)
    // Swimming turtle set aside for now; H2H shows instead (see below).
    // val bob by rememberInfiniteTransition(label = "bob").animateFloat(
    //     initialValue = -2f, targetValue = 2f,
    //     animationSpec = infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
    //     label = "bob",
    // )

    LaunchedEffect(Unit) {
        launch { turtle.animateTo(1f, tween(FADE_MS)) }
        for ((f, ms) in SEQUENCE) {
            frame = f
            delay(ms)
        }
        screen.animateTo(0f, tween(FADE_MS))
        onDone()
    }

    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = screen.value }
            // Swallow taps so they don't reach the app underneath.
            .clickable(interactionSource = null, indication = null, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(R.drawable.splash_background), contentDescription = null,
            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
        )
        // AsciiTurtle(
        //     frame,
        //     Modifier.graphicsLayer {
        //         alpha = turtle.value
        //         translationY = bob * density
        //     },
        // )
        // The frame sequence still sets how long the splash shows.
        AppIconAndWordmark(Modifier.graphicsLayer { alpha = turtle.value })
        H2hFooter(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                .padding(bottom = 32.dp).graphicsLayer { alpha = turtle.value },
        )
    }
}

/** The app icon (with its faint shadow) over the Wrangler wordmark. */
@Composable
internal fun AppIconAndWordmark(modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Image(
            painterResource(R.drawable.wrangler_app_icon), contentDescription = null,
            modifier = Modifier.size(120.dp).iconShadow(),
        )
        Image(
            painterResource(R.drawable.wrangler_wordmark), contentDescription = "Wrangler",
            modifier = Modifier.padding(top = 24.dp).width(260.dp),
        )
    }
}

/** The small h2h logo, the motto (40% of the width) and the version. */
@Composable
internal fun H2hFooter(modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Image(
            painterResource(R.drawable.h2h_logo), contentDescription = "h2h human to human project",
            modifier = Modifier.height(40.dp),
        )
        Image(
            painterResource(R.drawable.h2h_motto), contentDescription = "human to human hope delivery",
            modifier = Modifier.padding(top = 12.dp).fillMaxWidth(0.4f),
            contentScale = ContentScale.FillWidth,
        )
        Text("v${appVersion()}", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp,
            modifier = Modifier.padding(top = 8.dp))
    }
}

/** This app's versionName ("0.3.0"), or "?" if the package manager won't say. */
@Composable
internal fun appVersion(): String {
    val ctx = LocalContext.current
    return remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
    }
}
