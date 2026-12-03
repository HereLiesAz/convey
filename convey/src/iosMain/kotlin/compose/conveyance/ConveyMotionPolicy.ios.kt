package compose.conveyance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIAccessibilityReduceMotionStatusDidChangeNotification

/** iOS's Reduce Motion accessibility setting, observed so toggling it takes effect immediately. */
@Composable
internal actual fun platformMotionPolicy(): ConveyMotionPolicy {
    val policy = remember { mutableStateOf(read()) }
    DisposableEffect(Unit) {
        val token = NSNotificationCenter.defaultCenter.addObserverForName(
            name = UIAccessibilityReduceMotionStatusDidChangeNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { _ -> policy.value = read() }
        onDispose { NSNotificationCenter.defaultCenter.removeObserver(token) }
    }
    return policy.value
}

private fun read(): ConveyMotionPolicy =
    if (UIAccessibilityIsReduceMotionEnabled()) ConveyMotionPolicy.Rest else ConveyMotionPolicy.Full
