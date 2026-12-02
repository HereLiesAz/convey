package compose.conveyance

import android.util.Log

/**
 * Whether the host application is a debuggable build, and so whether a violation throws.
 *
 * AGP 9's `com.android.kotlin.multiplatform.library` plugin produces a single, variant-less
 * artifact with no generated `BuildConfig`, so the library can no longer know at compile time
 * whether it ships into a debug or a release app. The host's own `ApplicationInfo.FLAG_DEBUGGABLE`
 * is the equivalent runtime signal; [ConveyInitProvider] reads it once at process start. Until
 * that has run (a unit test with no `Application`, say) it stays `false`, the release-safe side:
 * log, never throw.
 */
internal object ConveyBuild {
    @Volatile
    var debuggable: Boolean = false
}

internal actual fun defaultViolationHandler(): (String) -> Unit = { message ->
    if (ConveyBuild.debuggable) {
        throw ConveyViolationException(message)
    } else {
        Log.w("Convey", message)
    }
}

internal actual fun conveyViolation(message: String) {
    defaultViolationHandler()(message)
}
