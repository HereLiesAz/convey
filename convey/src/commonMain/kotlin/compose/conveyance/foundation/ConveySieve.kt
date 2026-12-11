package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.rememberConveyMotionPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * The framework's replacement for "No results found" empty states, greyed-out filter checkboxes,
 * and detached "(12)" count badges.
 *
 * Implements `benefit.principle`, `behavior.escort`, and `behavior.ghost`: a faceted collection
 * knows the intersection of every candidate filter before the person clicks it. Each facet chip
 * draws its surviving yield proportion inside its own body. Pressing a facet that would produce
 * zero results never dead-ends: the first press shakes (`refuse`) and escorts attention to the
 * conflicting active facet(s); pressing it a second time performs an atomic pivot — dropping only
 * the conflicting facet(s) into a 10 s in-place Ghost pill so the pivot is trivially reversible.
 */

/** Everything a sieve facet does (`employment.jobs`). */
val ConveySieveJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Group,
    ConveyJob.Warn,
    ConveyJob.Confirm,
    ConveyJob.Invite,
    ConveyJob.Locate,
)

private val ConveySieveDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Group, ConveyJob.Warn, ConveyJob.Confirm)
private val ConveySieveDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Locate)

/** One facet predicate over items of type [Item]. */
@Immutable
data class ConveyFacetSpec<Item, Key>(
    val key: Key,
    val label: String,
    val predicate: (Item) -> Boolean,
)

/** Live evaluation of one facet against the current active selection. */
@Immutable
data class ConveyFacetEvaluation<Key>(
    val key: Key,
    val label: String,
    val active: Boolean,
    val matchingCount: Int,
    val yieldFraction: Float,
    val conflictingActiveKeys: Set<Key>,
)

/** Outcome of pressing a facet in [ConveySieveState.toggleOrEscort]. */
sealed class ConveySievePressResult<out Key> {
    data class Activated<Key>(val key: Key) : ConveySievePressResult<Key>()
    data class Deactivated<Key>(val key: Key) : ConveySievePressResult<Key>()
    data class EscortedConflict<Key>(val key: Key, val conflicts: Set<Key>) : ConveySievePressResult<Key>()
    data class Pivoted<Key>(val activated: Key, val droppedToGhost: Set<Key>) : ConveySievePressResult<Key>()
}

/** Pure yield proportion (`0f..1f`) for a facet chip's in-body fill. */
fun conveySieveYield(matchingCount: Int, totalCount: Int): Float {
    if (totalCount <= 0 || matchingCount <= 0) return 0f
    return (matchingCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
}

/**
 * Pure state engine for [ConveySieve]. Computes live intersection counts, identifies minimal
 * conflicting active facets, and manages atomic pivots with recoverable Ghost facets.
 */
@Stable
class ConveySieveState<Item, Key>(
    items: List<Item>,
    facets: List<ConveyFacetSpec<Item, Key>>,
    val ghostWindowMillis: Long = 10_000L,
) {
    private var _items by mutableStateOf(items)
    private var _facets by mutableStateOf(facets)

    var activeKeys by mutableStateOf<Set<Key>>(emptySet())
        private set

    var pendingPivotKey by mutableStateOf<Key?>(null)
        private set

    var escortedConflicts by mutableStateOf<Set<Key>>(emptySet())
        private set

    private val _ghostDropped = mutableStateMapOf<Key, Set<Key>>() // droppedKey -> keys that replaced it

    /** Facet keys currently held as recoverable Ghosts after an atomic pivot. */
    val ghostDroppedKeys: Set<Key> get() = _ghostDropped.keys.toSet()

    fun updateData(items: List<Item>, facets: List<ConveyFacetSpec<Item, Key>> = _facets) {
        _items = items
        _facets = facets
    }

    /** Items matching all currently active facets. */
    val filteredItems: List<Item>
        get() {
            if (activeKeys.isEmpty()) return _items
            val activeSpecs = _facets.filter { it.key in activeKeys }
            return _items.filter { item -> activeSpecs.all { it.predicate(item) } }
        }

    /** Live evaluation of every declared facet. */
    val evaluations: Map<Key, ConveyFacetEvaluation<Key>>
        get() {
            val total = _items.size
            val specByKey = _facets.associateBy { it.key }
            return _facets.associate { spec ->
                val isActive = spec.key in activeKeys
                val candidateKeys = if (isActive) activeKeys else activeKeys + spec.key
                val candidateSpecs = candidateKeys.mapNotNull { specByKey[it] }
                val matches = _items.count { item -> candidateSpecs.all { it.predicate(item) } }
                val conflicts = if (!isActive && matches == 0 && activeKeys.isNotEmpty()) {
                    // Find active keys that individually leave 0 overlap with this facet,
                    // or all active keys if the contradiction is joint.
                    val direct = activeKeys.filter { activeKey ->
                        val activeSpec = specByKey[activeKey] ?: return@filter false
                        _items.none { spec.predicate(it) && activeSpec.predicate(it) }
                    }.toSet()
                    if (direct.isNotEmpty()) direct else activeKeys
                } else {
                    emptySet()
                }
                spec.key to ConveyFacetEvaluation(
                    key = spec.key,
                    label = spec.label,
                    active = isActive,
                    matchingCount = matches,
                    yieldFraction = conveySieveYield(matches, total),
                    conflictingActiveKeys = conflicts,
                )
            }
        }

    /**
     * Toggles [key]. If activating [key] would yield 0 items:
     * - First press records [pendingPivotKey] and [escortedConflicts], returning [ConveySievePressResult.EscortedConflict].
     * - Second press atomically drops the conflicting active key(s) into [ghostDroppedKeys] and activates [key],
     *   returning [ConveySievePressResult.Pivoted].
     */
    fun toggleOrEscort(key: Key): ConveySievePressResult<Key> {
        val eval = evaluations[key] ?: return ConveySievePressResult.Deactivated(key)
        if (eval.active) {
            activeKeys = activeKeys - key
            pendingPivotKey = null
            escortedConflicts = emptySet()
            return ConveySievePressResult.Deactivated(key)
        }
        if (eval.conflictingActiveKeys.isNotEmpty()) {
            if (pendingPivotKey == key) {
                val dropped = eval.conflictingActiveKeys
                activeKeys = (activeKeys - dropped) + key
                dropped.forEach { _ghostDropped[it] = setOf(key) }
                pendingPivotKey = null
                escortedConflicts = emptySet()
                return ConveySievePressResult.Pivoted(activated = key, droppedToGhost = dropped)
            } else {
                pendingPivotKey = key
                escortedConflicts = eval.conflictingActiveKeys
                return ConveySievePressResult.EscortedConflict(key = key, conflicts = eval.conflictingActiveKeys)
            }
        }
        activeKeys = activeKeys + key
        pendingPivotKey = null
        escortedConflicts = emptySet()
        _ghostDropped.remove(key)
        return ConveySievePressResult.Activated(key)
    }

    /** Restores a Ghost-dropped facet, reversing the atomic pivot that dropped it. */
    fun restoreGhost(key: Key) {
        val replacedBy = _ghostDropped.remove(key) ?: return
        activeKeys = (activeKeys - replacedBy) + key
        pendingPivotKey = null
        escortedConflicts = emptySet()
    }

    /** Lets a Ghost expire once its reversal window ends. */
    fun expireGhost(key: Key) {
        _ghostDropped.remove(key)
    }
}

/** Remembers a [ConveySieveState] across recompositions. */
@Composable
fun <Item, Key> rememberConveySieveState(
    items: List<Item>,
    facets: List<ConveyFacetSpec<Item, Key>>,
): ConveySieveState<Item, Key> {
    val state = remember { ConveySieveState(items, facets) }
    state.updateData(items, facets)
    return state
}

/**
 * Faceted filter bar with in-body yield fills, contradiction escort, and atomic pivot Ghosts.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <Item, Key> ConveySieve(
    state: ConveySieveState<Item, Key>,
    modifier: Modifier = Modifier,
) {
    val grammar = LocalConveyGrammar.current
    val policy = rememberConveyMotionPolicy()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val shakeAmpPx = with(density) { 5.dp.toPx() }
    val evals = state.evaluations
    val ghostKeys = state.ghostDroppedKeys

    // Auto-expire Ghosts after ghostWindowMillis.
    ghostKeys.forEach { key ->
        LaunchedEffect(key) {
            delay(state.ghostWindowMillis)
            state.expireGhost(key)
        }
    }

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        evals.values.forEach { eval ->
            val isGhost = eval.key in ghostKeys && !eval.active
            val isConflictHighlighted = eval.key in state.escortedConflicts
            val shake = remember(eval.key) { Animatable(0f) }
            val shape = RoundedCornerShape(12.dp)
            val fillColor = MaterialTheme.colorScheme.primary.copy(
                alpha = if (eval.active) 0.24f else 0.12f,
            )
            val borderColor = when {
                isConflictHighlighted -> MaterialTheme.colorScheme.error
                eval.active -> MaterialTheme.colorScheme.primary
                isGhost -> LocalContentColor.current.copy(alpha = 0.45f)
                else -> LocalContentColor.current.copy(alpha = 0.22f)
            }

            Box(
                modifier = Modifier
                    .conveyEmploymentOf(
                        declared = ConveySieveDeclaredJobs,
                        derived = ConveySieveDerivedJobs,
                        ambient = false,
                    )
                    .graphicsLayer {
                        translationX = conveyRefuseShakeOffset(shake.value, shakeAmpPx)
                    }
                    .clip(shape)
                    .drawBehind {
                        if (eval.yieldFraction > 0f && !isGhost) {
                            drawRect(
                                color = fillColor,
                                topLeft = Offset.Zero,
                                size = Size(size.width * eval.yieldFraction, size.height),
                            )
                        }
                    }
                    .border(1.dp, borderColor, shape)
                    .clickable {
                        if (isGhost) {
                            state.restoreGhost(eval.key)
                        } else {
                            val res = state.toggleOrEscort(eval.key)
                            if (res is ConveySievePressResult.EscortedConflict && policy != ConveyMotionPolicy.Rest) {
                                scope.launch { shake.playRefuseShake(grammar) }
                            }
                        }
                    }
                    .semantics(mergeDescendants = true) {
                        role = Role.Checkbox
                        contentDescription = if (isGhost) {
                            "Restore ${eval.label} filter"
                        } else {
                            "${eval.label}, ${eval.matchingCount} matching"
                        }
                        stateDescription = when {
                            isGhost -> "dropped, press to undo"
                            eval.active -> "selected"
                            eval.conflictingActiveKeys.isNotEmpty() -> "conflicts with active filter, press twice to switch"
                            else -> "not selected"
                        }
                        if (isConflictHighlighted || isGhost) {
                            liveRegion = LiveRegionMode.Polite
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = if (isGhost) "Undo ${eval.label}" else eval.label,
                    fontSize = 13.sp,
                )
            }
        }
    }
}
