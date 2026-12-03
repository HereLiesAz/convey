package compose.conveyance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.floor

/**
 * The breakpoints [steppedWindowWidth] and [steppedWindowHeight] snap to: the window is clamped
 * into the min/max range, then rounded down to a multiple of [stepDp]. Provide a different one
 * for a subtree with [LocalConveySteppedConfig]; nothing is mutable, so two screens can never
 * disagree about the step because one of them changed a global at startup.
 */
@Immutable
data class ConveySteppedConfig(
    val stepDp: Float = 40f,
    val minWidthDp: Float = 320f,
    val maxWidthDp: Float = 840f,
    val minHeightDp: Float = 480f,
    val maxHeightDp: Float = 1000f,
) {
    init {
        require(stepDp > 0f) { "stepDp must be > 0, was $stepDp" }
        require(minWidthDp <= maxWidthDp) { "minWidthDp $minWidthDp exceeds maxWidthDp $maxWidthDp" }
        require(minHeightDp <= maxHeightDp) { "minHeightDp $minHeightDp exceeds maxHeightDp $maxHeightDp" }
    }
}

val LocalConveySteppedConfig: ProvidableCompositionLocal<ConveySteppedConfig> =
    staticCompositionLocalOf { ConveySteppedConfig() }

/** [rawDp] clamped into `min..max`, then rounded down to a multiple of [step]. */
internal fun conveySnapDp(rawDp: Float, min: Float, max: Float, step: Float): Float =
    floor(rawDp.coerceIn(min, max) / step) * step

@Composable
fun steppedWindowWidth(): Dp {
    val config = LocalConveySteppedConfig.current
    val rawWidthDp = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.width.toDp().value
    }
    return conveySnapDp(rawWidthDp, config.minWidthDp, config.maxWidthDp, config.stepDp).dp
}

@Composable
fun steppedWindowHeight(): Dp {
    val config = LocalConveySteppedConfig.current
    val rawHeightDp = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.height.toDp().value
    }
    return conveySnapDp(rawHeightDp, config.minHeightDp, config.maxHeightDp, config.stepDp).dp
}

/** Percentage of the stepped, clamped window width (e.g., 50.pw = 50% width). */
val Number.pw: Dp
    @Composable get() = steppedWindowWidth() * (this.toFloat() / 100f)

/** Percentage of the stepped, clamped window height (e.g., 10.ph = 10% height). */
val Number.ph: Dp
    @Composable get() = steppedWindowHeight() * (this.toFloat() / 100f)

/** Text unit scaled by percentage of the stepped width (e.g., 4.psp = 4% of width). */
val Number.psp: TextUnit
    @Composable get() = (steppedWindowWidth().value * (this.toFloat() / 100f)).sp

/** Percentage width clamped between [min] and [max] Dp bounds. */
@Composable
fun Number.pw(min: Dp = 0.dp, max: Dp = Dp.Infinity): Dp =
    this.pw.coerceIn(min, max)

/** Percentage height clamped between [min] and [max] Dp bounds. */
@Composable
fun Number.ph(min: Dp = 0.dp, max: Dp = Dp.Infinity): Dp =
    this.ph.coerceIn(min, max)

/** Percentage font size clamped between [min] and [max] TextUnit bounds. */
@Composable
fun Number.psp(min: TextUnit = 12.sp, max: TextUnit = 48.sp): TextUnit =
    this.psp.value.coerceIn(min.value, max.value).sp
