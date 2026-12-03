package compose.conveyance

internal actual fun logConveyViolation(message: String) {
    System.err.println("Convey: $message")
}
