package compose.conveyance.foundation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import compose.conveyance.ConveyJob
import compose.conveyance.LocalConveyStyle
import compose.conveyance.*
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.tokens.*

/**
 * The morphing FAB — the Manifesto's canonical example of one element across states. It declares
 * no [compose.conveyance.ConveyWeight] of its own.
 *
 * The Manifesto's central example: "A FAB expanding into a menu doesn't just look alive —
 * it shows you what just happened and where to go next."
 *
 * [ConveyFab] is not a FAB that spawns a bottom sheet. It IS the bottom sheet.
 * When expanded, the FAB's own bounds grow to contain the actions.
 * The user sees one element that contains different amounts of information.
 * The expansion teaches: "everything you saw is still here, and there is more."
 *
 * This is the difference between Conveyance and conventional modal overlays:
 * a modal replaces the surface. The ConveyFab extends it.
 * The user never loses track of where they were. The element teaches its own range.
 *
 * Implementation:
 * - Collapsed: Circle, [collapsedSize], shows [collapsedIcon]
 * - Expanded: [expandedShape], [expandedWidth] × [expandedHeight], shows [actions]. When
 *   [expandedHeight] is [Dp.Unspecified] (the default) the expanded height is the actions' own
 *   height (never less than [collapsedSize]), so no action is clipped; that height is not animated.
 * - Each action is a row with its icon and its [ConveyFabAction.label], one button each for
 *   accessibility services, labelled with that label
 * - Morphs use the "morph" grammar meaning between these two states
 * - The icon stays through both states and turns 45 degrees (+ → ×); expanded, it is the button that
 *   closes the FAB, named by `closeLabel`
 *
 * ```kotlin
 * var fabExpanded by remember { mutableStateOf(false) }
 *
 * ConveyFab(
 *     expanded = fabExpanded,
 *     onToggle = { fabExpanded = !fabExpanded },
 *     color = ConveyColor.Primary,
 *     contentColor = ConveyColor.OnPrimary,
 *     actions = listOf(
 *         ConveyFabAction("New note",    Icons.Default.Edit,     { createNote() }),
 *         ConveyFabAction("New folder",  Icons.Default.Folder,   { createFolder() }),
 *         ConveyFabAction("Import file", Icons.Default.Upload,   { importFile() }),
 *     ),
 * )
 * ```
 */
@Composable
fun ConveyFab(
    expanded: Boolean,
    onToggle: () -> Unit,
    color: Color = LocalConveyStyle.current.palette.primary,
    contentColor: Color = LocalConveyStyle.current.palette.onPrimary,
    collapsedSize: Dp = ConveySize.Component.Fab,
    expandedWidth: Dp = 240.dp,
    expandedHeight: Dp = Dp.Unspecified,
    collapsedShape: Shape = ConveyShape.Circle,
    expandedShape: Shape = ConveyShape.ExtraLarge,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    modifier: Modifier = Modifier,
    collapsedIcon: @Composable () -> Unit,
    actions: List<ConveyFabAction> = emptyList(),
    closeLabel: String = "Close",
) {
    val morphSpec = grammar["morph"]

    val animatedWidth by animateFloatAsState(
        targetValue = if (expanded) expandedWidth.value else collapsedSize.value,
        animationSpec = morphSpec,
        label = "ConveyFab.width",
    )

    val animatedHeight by animateFloatAsState(
        targetValue = if (expanded && expandedHeight.isSpecified) expandedHeight.value else collapsedSize.value,
        animationSpec = morphSpec,
        label = "ConveyFab.height",
    )
    // An unspecified expanded height sizes the surface to its actions instead of clipping them.
    val sized = if (expanded && !expandedHeight.isSpecified) {
        Modifier.width(animatedWidth.dp).heightIn(min = collapsedSize)
    } else {
        Modifier.size(width = animatedWidth.dp, height = animatedHeight.dp)
    }

    val morphShape = rememberAnimatedMorphShape(
        targetShape = if (expanded) expandedShape else collapsedShape,
        spec = morphSpec,
    )

    val animatedColor by animateColorAsState(
        targetValue = color,
        animationSpec = morphSpec.retyped(),
        label = "ConveyFab.color",
    )

    val iconRotation by animateFloatAsState(
        targetValue = if (expanded) 45f else 0f,
        animationSpec = morphSpec,
        label = "ConveyFab.iconRotation",
    )

    val actionsAlpha by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = if (expanded) grammar["reveal"] else grammar["dismiss"],
        label = "ConveyFab.actionsAlpha",
    )

    val toggle by rememberUpdatedState(onToggle)

    Box(
        modifier = modifier
            .conveyEmploymentOf(
                declared = setOf(ConveyJob.Report, ConveyJob.Interrupt, ConveyJob.Group),
                derived = setOf(ConveyJob.Invite),
                ambient = false,
            )
            .then(sized)
            .clip(morphShape)
            .drawBehind { drawRect(animatedColor) }
            // Collapsed, the whole surface is the button. Expanded, its actions and the turned icon are:
            // a press on the surface between them still closes it, without being a tab stop of its own.
            .then(
                if (expanded) {
                    Modifier.pointerInput(Unit) { detectTapGestures { toggle() } }
                } else {
                    Modifier.clickable(role = Role.Button, onClick = onToggle)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(actionsAlpha),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.Start,
            ) {
                actions.forEachIndexed { index, action ->
                    FabActionRow(
                        action = action,
                        contentColor = contentColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClickLabel = action.label, role = Role.Button) {
                                action.onClick()
                                onToggle()
                            }
                            .padding(horizontal = ConveySize.Medium, vertical = ConveySize.Small)
                            // The turned icon sits at the end of the first row.
                            .padding(end = if (index == 0) collapsedSize - ConveySize.Medium else 0.dp),
                    )
                    if (index < actions.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(ConveySize.Hairline)
                                .alpha(0.15f)
                                .drawBehind { drawRect(contentColor) },
                        )
                    }
                }
            }
        }
        // One icon in both forms, so it is seen turning into the thing that closes what it opened.
        Box(
            modifier = Modifier
                .align(if (expanded) Alignment.TopEnd else Alignment.Center)
                .then(
                    if (expanded) {
                        Modifier
                            .size(collapsedSize)
                            .clip(collapsedShape)
                            .clickable(onClickLabel = closeLabel, role = Role.Button, onClick = onToggle)
                            .semantics { contentDescription = closeLabel }
                    } else {
                        Modifier
                    },
                )
                .graphicsLayer { rotationZ = iconRotation },
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                collapsedIcon()
            }
        }
    }
}

@Composable
private fun FabActionRow(
    action: ConveyFabAction,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(ConveySize.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            action.icon?.let { icon ->
                Box(
                    modifier = Modifier.size(ConveySize.Component.IconMedium),
                    contentAlignment = Alignment.Center,
                ) { icon() }
            }
            Text(action.label)
        }
    }
}

/**
 * A single action inside an expanded [ConveyFab].
 *
 * @param label What this action does. A verb phrase. Short.
 * @param icon Optional composable icon. Use [androidx.compose.material.icons].
 * @param onClick Called when the user selects this action. The FAB will close automatically.
 */
data class ConveyFabAction(
    val label: String,
    val icon: (@Composable () -> Unit)? = null,
    val onClick: () -> Unit,
)
