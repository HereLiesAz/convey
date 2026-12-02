package compose.conveyance.foundation

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import compose.conveyance.ConveyKineticText
import compose.conveyance.ConveyPracticeRegistry
import compose.conveyance.LocalConveyPracticeRegistry
import kotlinx.coroutines.delay

/**
 * Text that is itself an Act: a span of text you can act on, marked so that it reads differently
 * from the static text around it. This is this library's own convention, not a section of the
 * Conveyance Manifesto: plain text should never borrow the mark for emphasis, because the moment it
 * does, the mark stops meaning "you can act on this."
 *
 * The persistent marker is a literal `TextDecoration.Underline`. The taught half is one Tell: an
 * instance nobody has used yet plays a single burst through the kinetic-typography engine
 * ([ConveyKineticText]) shortly after it first appears, using the grammar's `confirm` meaning rather
 * than a bespoke gesture. [ConveyPracticeRegistry] remembers "already taught": once [key] has
 * recorded a real operation (a click), the burst never plays again for it, and a click that lands
 * before the burst cancels it. The burst is skipped under [compose.conveyance.ConveyMotionPolicy.Rest].
 *
 * The text is announced as a button and its [onClick] is the only way to trigger it; there is no
 * default, because an underlined span that does nothing is a lie the marker would be telling.
 *
 * ```kotlin
 * ConveyActText(text = "terms of service", onClick = { openTerms() })
 * ```
 */
@Composable
fun ConveyActText(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
    key: Any = text,
    registry: ConveyPracticeRegistry? = null,
) {
    val resolvedRegistry = registry ?: LocalConveyPracticeRegistry.current
    var burstTrigger by remember(key) { mutableIntStateOf(0) }
    val alreadyTaught = !conveyActTellDue(resolvedRegistry, key)

    LaunchedEffect(key, alreadyTaught) {
        if (!alreadyTaught) {
            delay(TELL_DELAY_MS)
            burstTrigger++
        }
    }

    ConveyKineticText(
        text = text,
        triggerKey = burstTrigger,
        burstMeaning = "confirm",
        style = style.merge(TextStyle(textDecoration = TextDecoration.Underline)),
        modifier = modifier,
        onClick = conveyActClick(resolvedRegistry, key, onClick),
    )
}

/** True while [key] has never been operated, which is when the Tell is still owed. */
internal fun conveyActTellDue(registry: ConveyPracticeRegistry, key: Any): Boolean =
    registry.operationCount(key) == 0

/** The click handler: record one genuine operation first, then do what the caller asked. */
internal fun conveyActClick(registry: ConveyPracticeRegistry, key: Any, onClick: () -> Unit): () -> Unit = {
    registry.recordOperation(key)
    onClick()
}

/**
 * The underline alone, no Tell and no click handling: for a text Act rendered inside a context
 * (like [compose.conveyance.foundation.ConveyDesign]) that already drives its own motion and owns the
 * click. Not for plain, non-interactive text, which is exactly the borrowed-emphasis failure
 * [ConveyActText] describes.
 */
@Composable
fun ConveyDecoratedText(text: String, modifier: Modifier = Modifier, style: TextStyle = TextStyle.Default) {
    Text(text = text, modifier = modifier, style = style.merge(TextStyle(textDecoration = TextDecoration.Underline)))
}

private const val TELL_DELAY_MS = 400L
