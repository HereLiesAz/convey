package compose.conveyance

import android.util.Log

internal actual fun logConveyViolation(message: String) {
    Log.w("Convey", message)
}
