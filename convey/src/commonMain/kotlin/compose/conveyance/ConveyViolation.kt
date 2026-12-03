package compose.conveyance

/**
 * Thrown by a [ConveySystem] created with `strict = true` after it has reported a violation.
 * Nothing in the library throws it otherwise: a shipped app never crashes over a design finding.
 */
class ConveyViolationException(message: String) : IllegalStateException(message)

/** Where a violation goes when nobody supplied `onViolation`: the platform's log, on every target. */
internal fun defaultViolationHandler(): (String) -> Unit = { message -> logConveyViolation(message) }

/**
 * The handler a [ConveySystem] hands its registries. The sink is looked up per call, so a new
 * `onViolation` lambda on a later recomposition takes effect without replacing the handler (which
 * would recompose everything reading [LocalConveyViolationHandler]). A null sink falls back to the
 * log. With [strict] the violation is still reported first, then thrown.
 */
internal fun conveyViolationHandler(
    onViolation: () -> ((String) -> Unit)?,
    strict: Boolean,
): (String) -> Unit = { message ->
    val sink = onViolation()
    if (sink != null) sink(message) else logConveyViolation(message)
    if (strict) throw ConveyViolationException(message)
}
