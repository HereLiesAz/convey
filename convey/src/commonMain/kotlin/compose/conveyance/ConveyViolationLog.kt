package compose.conveyance

/**
 * Writes a violation to the platform's log: Logcat on Android, standard error on desktop, the
 * console on wasmJs and standard output on iOS. It never throws, in any build type, because
 * none of those targets can tell a debug run from a shipped one reliably and a design finding is
 * not worth a crash in the field. Throwing is opt-in through `ConveySystem(strict = true)`.
 */
internal expect fun logConveyViolation(message: String)
