package compose.conveyance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@JsFun(
    "() => { try { return window.matchMedia('(prefers-reduced-motion: reduce)').matches; } catch (e) { return false; } }",
)
private external fun prefersReducedMotion(): Boolean

/** The browser's `prefers-reduced-motion` media query, read when the composition starts. */
@Composable
internal actual fun platformMotionPolicy(): ConveyMotionPolicy =
    remember { if (prefersReducedMotion()) ConveyMotionPolicy.Rest else ConveyMotionPolicy.Full }
