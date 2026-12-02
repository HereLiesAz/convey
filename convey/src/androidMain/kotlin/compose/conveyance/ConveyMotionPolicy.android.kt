package compose.conveyance

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Android's "remove animations" setting is an animator duration scale of 0; it is observed, so
 * toggling it while the app is running changes the policy without a restart.
 */
@Composable
internal actual fun platformMotionPolicy(): ConveyMotionPolicy {
    val resolver = LocalContext.current.contentResolver
    val policy = remember(resolver) { mutableStateOf(readPolicy(resolver)) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                policy.value = readPolicy(resolver)
            }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return policy.value
}

private fun readPolicy(resolver: ContentResolver): ConveyMotionPolicy {
    val scale = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    return if (scale == 0f) ConveyMotionPolicy.Rest else ConveyMotionPolicy.Full
}
