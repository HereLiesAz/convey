package compose.conveyance

import androidx.compose.runtime.Composable

/** The JVM exposes no portable reduced-motion setting, so the platform never asks for less. */
@Composable
internal actual fun platformMotionPolicy(): ConveyMotionPolicy = ConveyMotionPolicy.Full
