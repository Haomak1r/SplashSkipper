package com.example.splashskipper.ui.components

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.splashskipper.R
import kotlin.math.roundToInt

/** Mascot "小清" (AI illustration generated with doubao-seedream-5.0-pro). */
@Composable
fun MascotImage(
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    contentDescription: String? = "看板娘小清"
) {
    Image(
        painter = painterResource(R.drawable.img_mascot_small),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size)
    )
}

/**
 * Mascot with a subtle 2.6s vertical float. When the system "remove animations" /
 * animator duration scale 0 setting is active, the mascot is shown completely static.
 */
@Composable
fun FloatingMascot(
    modifier: Modifier = Modifier,
    size: Dp = 92.dp,
    contentDescription: String? = "看板娘小清"
) {
    val context = LocalContext.current
    val animationsEnabled = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) > 0f
        }.getOrDefault(true)
    }
    if (!animationsEnabled) {
        MascotImage(modifier = modifier, size = size, contentDescription = contentDescription)
        return
    }
    val floatRangePx = with(LocalDensity.current) { 6.dp.toPx() }
    val transition = rememberInfiniteTransition(label = "mascot_float")
    val offsetY by transition.animateFloat(
        initialValue = 0f,
        targetValue = -floatRangePx,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "mascot_float_offset"
    )
    MascotImage(
        modifier = modifier.offset { IntOffset(0, offsetY.roundToInt()) },
        size = size,
        contentDescription = contentDescription
    )
}
