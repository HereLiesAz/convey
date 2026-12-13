package compose.conveyance.foundation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import compose.conveyance.LocalConveyStyle
import compose.conveyance.ConveyWeight
import compose.conveyance.LocalConveyResolvedWeight
import compose.conveyance.presentedConveyWeight
import compose.conveyance.tokens.ConveySize

/**
 * Structural chrome for a screen's top edge: a leading slot (typically back/menu), a
 * weight-declared title, and a trailing action row. Deliberately thin — this is layout and
 * hierarchy, not a new interaction pattern; the leading/action controls inside it should be
 * ordinary pressable content (an icon button wired to [compose.conveyance.conveyPress], say),
 * not something this composable invents its own version of.
 *
 * ```kotlin
 * ConveyTopBar(
 *     title = { Text("Inbox") },
 *     leading = { Icon(Icons.Default.Menu, contentDescription = null, modifier = Modifier.conveyPress(onClick = ::openDrawer)) },
 *     actions = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.conveyPress(onClick = ::search)) },
 * )
 * ```
 *
 * @param titleWeight The title's declared emphasis, kept for compatibility. Defaults to
 *   [compose.conveyance.ConveyWeight.Primary]. Emphasis belongs to Acts ([ConveyOffer]), not to a
 *   title region; the bar still claims it in the surrounding system, and what it presents is the
 *   resolved level: [title] reads it from [compose.conveyance.LocalConveyResolvedWeight] and the
 *   title region publishes it as [compose.conveyance.ConveyResolvedWeightKey]. The bar draws
 *   nothing from it.
 */
@Composable
fun ConveyTopBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    height: Dp = ConveySize.Component.TopAppBar,
    color: Color = LocalConveyStyle.current.palette.surface,
    contentColor: Color = LocalConveyStyle.current.palette.onSurface,
    titleWeight: ConveyWeight = ConveyWeight.Primary,
) {
    // A compatibility claim: present only the resolved level, never the declaration.
    val emphasis = presentedConveyWeight(titleWeight)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(color)
            .padding(horizontal = ConveySize.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            leading?.invoke()

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = ConveySize.Small)
                    .then(emphasis.modifier),
            ) {
                CompositionLocalProvider(LocalConveyResolvedWeight provides emphasis.resolved) { title() }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ConveySize.XSmall),
                content = actions,
            )
        }
    }
}
