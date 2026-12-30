package compose.conveyance.foundation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyJobEvidence
import compose.conveyance.rememberConveyMotionPolicy

/*
 * ConveyStrata — local in-place revision depth for Authoring / Composition UIs.
 *
 * Replaces blind Ctrl+Z and disconnected Version History drawers: every editable block carries its
 * own revision stack directly behind it. Scrubbing through strata live-morphs that single block
 * without touching the rest of the document; promoting an older stratum holds the discarded newer
 * ones as a recoverable Ghost stratum.
 */

/** Everything a strata block does (`employment.jobs`). */
val ConveyStrataJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Navigate,
    ConveyJob.Confirm,
    ConveyJob.Invite,
    ConveyJob.Identify,
)

private val ConveyStrataDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Navigate, ConveyJob.Confirm)
private val ConveyStrataDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Identify)

/** One revision layer of an editable block. */
@Immutable
data class ConveyStratum<T>(
    val id: String,
    val label: String,
    val value: T,
)

/** State holder for [ConveyStrata]. */
@Stable
class ConveyStrataState<T>(initial: ConveyStratum<T>) {
    private val _layers = mutableStateListOf(initial)

    /** All strata from oldest (`0`) to newest (`lastIndex`). */
    val layers: List<ConveyStratum<T>> get() = _layers

    var activeIndex by mutableIntStateOf(0)
        private set

    var fanned by mutableStateOf(false)
        private set

    private var _ghostNewer by mutableStateOf<List<ConveyStratum<T>>>(emptyList())

    /** Newer strata held as a recoverable Ghost after promoting an older stratum. */
    val ghostNewer: List<ConveyStratum<T>> get() = _ghostNewer

    val current: ConveyStratum<T> get() = _layers[activeIndex.coerceIn(0, _layers.lastIndex)]

    fun commitRevision(stratum: ConveyStratum<T>) {
        _ghostNewer = emptyList()
        _layers.add(stratum)
        activeIndex = _layers.lastIndex
    }

    fun toggleFan() {
        fanned = !fanned
    }

    /** Scrubs to [index] and promotes it, holding any newer strata as a recoverable Ghost. */
    fun promote(index: Int) {
        val target = index.coerceIn(0, _layers.lastIndex)
        if (target < _layers.lastIndex) {
            _ghostNewer = _layers.subList(target + 1, _layers.size).toList()
        }
        activeIndex = target
        fanned = false
    }

    /** Restores the Ghost newer strata back to the top of the stack. */
    fun restoreGhostNewer(): Boolean {
        if (_ghostNewer.isEmpty()) return false
        activeIndex = _layers.lastIndex
        _ghostNewer = emptyList()
        return true
    }
}

/** Remembers a [ConveyStrataState] across recompositions. */
@Composable
fun <T> rememberConveyStrataState(initial: ConveyStratum<T>): ConveyStrataState<T> =
    remember(initial.id) { ConveyStrataState(initial) }

/**
 * Renders an editable block with an expandable in-place revision stack behind it.
 */
@Composable
fun <T> ConveyStrata(
    state: ConveyStrataState<T>,
    content: @Composable (ConveyStratum<T>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val grammar = LocalConveyGrammar.current
    val policy = rememberConveyMotionPolicy()
    val scale by animateFloatAsState(
        targetValue = if (state.fanned && policy != ConveyMotionPolicy.Rest) 0.985f else 1f,
        animationSpec = if (state.fanned) grammar["reveal"] else grammar["morph"],
        label = "conveyStrataScale",
    )
    val shape = RoundedCornerShape(12.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .conveyEmploymentOf(
                declared = ConveyStrataDeclaredJobs,
                derived = ConveyStrataDerivedJobs,
                ambient = false,
            )
            .conveyJobEvidence(if (state.ghostNewer.isNotEmpty()) setOf(ConveyJob.Confirm) else emptySet())
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .border(1.dp, LocalContentColor.current.copy(alpha = 0.25f), shape)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "Revision ${state.current.label}, ${state.layers.size} strata"
            }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Strata (${state.activeIndex + 1}/${state.layers.size})",
                fontSize = 11.sp,
                color = LocalConveyStyle.current.palette.primary,
                modifier = Modifier
                    .clickable { state.toggleFan() }
                    .semantics {
                        role = Role.Button
                        contentDescription = if (state.fanned) "Fold strata" else "Fan revision strata"
                    },
            )
            if (state.ghostNewer.isNotEmpty()) {
                Text(
                    text = "Restore newer (${state.ghostNewer.size})",
                    fontSize = 11.sp,
                    color = LocalConveyStyle.current.palette.primary,
                    modifier = Modifier.clickable(role = Role.Button) { state.restoreGhostNewer() },
                )
            }
        }

        AnimatedContent(targetState = state.current, transitionSpec = conveyBecome(), label = "conveyStrataContent") { layer ->
            content(layer)
        }

        if (state.fanned) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                state.layers.forEachIndexed { idx, layer ->
                    val isCurrent = idx == state.activeIndex
                    Text(
                        text = if (isCurrent) "● ${layer.label}" else "○ ${layer.label}",
                        fontSize = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (isCurrent) LocalConveyStyle.current.palette.primary.copy(alpha = 0.14f)
                                else LocalConveyStyle.current.palette.surfaceContainerLow,
                            )
                            .clickable(role = Role.RadioButton) { state.promote(idx) }
                            .semantics { selected = isCurrent }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}
