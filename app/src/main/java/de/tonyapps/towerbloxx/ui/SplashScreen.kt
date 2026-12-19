package de.tonyapps.towerbloxx.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import de.tonyapps.towerbloxx.R
import kotlinx.coroutines.delay

/**
 * Logo von TJMJS Game Publishing beim Start, gut zwei Sekunden. Ein Tipp ueberspringt es.
 * Der Hintergrund ist schwarz wie der Rand des Logos, damit keine Kante zu sehen ist.
 */
@Composable
fun SplashScreen(onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
    val show = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        show.animateTo(1f, tween(800, easing = FastOutSlowInEasing))
        delay(1500)
        done()
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { done() },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(R.drawable.tjmjs_logo),
            contentDescription = "TJMJS Game Publishing",
            contentScale = ContentScale.Fit,
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().graphicsLayer {
                alpha = show.value
                val s = 0.9f + 0.1f * show.value
                scaleX = s
                scaleY = s
            },
        )
    }
}
