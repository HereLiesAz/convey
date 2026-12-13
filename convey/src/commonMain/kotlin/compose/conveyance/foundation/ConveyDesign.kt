package compose.conveyance.foundation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.LocalConveyStyle
import compose.conveyance.ConveyKineticSentence
import compose.conveyance.ConveyKineticText
import compose.conveyance.ConveyLife
import compose.conveyance.tokens.ConveyTypeVariation
import compose.conveyance.tokens.conveyTypeFontFamily
import kotlin.math.abs

/**
 * Automatic composition for a block of text lines: this library's own "Design block". It is not a
 * section of the Conveyance Manifesto (the canon has no such part); the rules below are named for
 * what they do.
 *
 * A [ConveyDesign] is a container of [ConveyDesignLine]s, each carrying a semantic
 * [ConveyDesignLevel] (`Title`/`Header1`/`Header2`/`Header3`/`Body`, analogous to an HTML
 * heading level) and an alignment. [ConveyDesignSolver] adjusts size, weight, condensation and
 * tracking across the block so its silhouette reads as an intentionally balanced, not necessarily
 * symmetric, composition:
 *
 * - **Hierarchy balance.** The first line is the defining line. It takes its nominal,
 *   modular-scale size (one ratio, raised to the level's step) and carves a column from its own
 *   measured width and alignment.
 * - **Column fill.** Every later line inherits a target column from the defining line (or takes
 *   its own [ConveyDesignLine.explicitColumn]) and resizes to fill it: size first, then
 *   condensation, then tracking.
 * - **Mirror fallback.** A line that cannot reach its column even at every lever's extreme is
 *   placed in the mirror image of the defining line's column, at the opposite edge, aligned the
 *   opposite way, at its own nominal axes (or fitted to that mirrored column when it is wider).
 *
 * [ConveyDesignPage] applies the same rules one level up: blocks relate to each other the way
 * lines within one block do. A block that does not span the full width becomes the measure the
 * next block balances against, a shorter block's height pulls toward the accumulated height of the
 * blocks before it, and the same column targeting and mirror fallback are reused unchanged.
 *
 * **What the solve decides, and what draws it.** [ConveyDesignSolvedLine.column] is where a line
 * is placed, in dp from the block's left edge; the composables below honour it, together with the
 * line's own solved axes and its effective [ConveyDesignSolvedLine.alignment]. A mirrored line
 * therefore really does sit at the opposite edge, and a Body line that mirrors keeps Body's size
 * and weight.
 *
 * **Measurement.** The solver is pure math and, called directly, defaults to
 * [ConveyDesignSolver.approximateMeasure], a fixed per-character advance-width approximation.
 * [ConveyDesign]/[ConveyDesignPage] instead default to [rememberConveyDesignMeasure], a real
 * `TextMeasurer` bound to Azrienoch. That measurer is weight-aware (one family per level weight,
 * since weight changes advance widths) and varies size and tracking for real; condensation is
 * still a linear scale on the measured width, because the `wdth` axis can only be applied by
 * rebuilding a font family, which cannot run inside a solver loop. Widths are in dp.
 *
 * **Motion.** Every [ConveyDesignLine] defaults to [ConveyDesignMotion.None]: static, solved
 * layout only. A line may opt into [ConveyDesignMotion.Kinetic] (per-glyph, via
 * [ConveyKineticText]) or [ConveyDesignMotion.Sentence] (per-word, verb-driven, via
 * [ConveyKineticSentence]); this block never picks one for you. That is a deliberate contrast with
 * [ConveyBody], whose per-word motion is part of what that block is (and is bounded by the motion
 * policy); the two are different primitives, not an inconsistency. Solved axes apply identically
 * whatever the motion. A line with [ConveyDesignLine.isAct] set ignores `motion` and renders
 * through [ConveyActText].
 *
 * **Accessibility.** `Title` and `Header*` lines are announced as headings.
 */
enum class ConveyDesignLevel(internal val scaleStep: Int) {
    Title(4),
    Header1(3),
    Header2(2),
    Header3(1),
    Body(0),
}

enum class ConveyDesignAlignment {
    Left, Right, Center, Justify;

    /** The alignment of a line placed in the mirror image of this one's column. */
    fun mirrored(): ConveyDesignAlignment = when (this) {
        Left -> Right
        Right -> Left
        Center -> Center
        Justify -> Justify
    }
}

/**
 * A line's motion, chosen from the library's existing kinetic-typography vocabulary rather than a
 * bespoke gesture. Offered, never assumed: every line defaults to [None], and static `Body` text
 * with nothing to teach or signal stays that way.
 */
enum class ConveyDesignMotion {
    /** Plain, static text. The default for every line, [ConveyDesignLevel.Body] included. */
    None,
    /** Per-glyph motion via [ConveyKineticText] — a Tell-scale gesture, suited to short lines. */
    Kinetic,
    /** Per-word, verb-driven motion via [ConveyKineticSentence] — suited to sentence-length lines. */
    Sentence,
}

/** A horizontal span within a [ConveyDesign] block's full width, in dp from the block's left edge. */
@Immutable
data class ConveyDesignColumn(val start: Float, val end: Float) {
    init {
        require(start.isFinite() && end.isFinite()) { "column bounds must be finite, was $start..$end" }
    }

    val width: Float get() = (end - start).coerceAtLeast(0f)
}

/**
 * One line of a design block.
 *
 * @property explicitColumn an explicit column always wins over the one inherited from the defining line.
 * @property motion see [ConveyDesignMotion]; ignored when [isAct] is set.
 * @property idle idle motion [ConveyKineticText] falls back to between Kinetic bursts; ignored otherwise.
 * @property isAct this line is itself an Act, not merely descriptive text. It renders via
 *   [ConveyActText] and so requires [onClick]; an underlined line that does nothing would be
 *   lying, so building one without a handler fails here, at construction.
 */
@Immutable
data class ConveyDesignLine(
    val text: String,
    val level: ConveyDesignLevel = ConveyDesignLevel.Body,
    val alignment: ConveyDesignAlignment = ConveyDesignAlignment.Left,
    val explicitColumn: ConveyDesignColumn? = null,
    val motion: ConveyDesignMotion = ConveyDesignMotion.None,
    val idle: ConveyLife = ConveyLife.None,
    val isAct: Boolean = false,
    val onClick: (() -> Unit)? = null,
) {
    init {
        require(!isAct || onClick != null) { "an Act line ('$text') needs an onClick" }
    }
}

/** The levers the solver adjusts, in priority order: size, weight, condensation, tracking. */
@Immutable
data class ConveyDesignAxes(
    val fontSizeSp: Float,
    val weight: Float,
    /** Percent; 100 = normal width, below 100 = condensed. */
    val condensation: Float,
    val trackingSp: Float,
)

/**
 * One solved line.
 *
 * @property column where the line is placed, in dp from the block's left edge.
 * @property mirrored true when the mirror fallback fired for this line.
 * @property alignment how the line aligns inside [column]: its own alignment, or the opposite one
 *   when it was mirrored to the other edge.
 */
@Immutable
data class ConveyDesignSolvedLine(
    val line: ConveyDesignLine,
    val axes: ConveyDesignAxes,
    val naturalWidth: Float,
    val column: ConveyDesignColumn,
    val mirrored: Boolean,
    val alignment: ConveyDesignAlignment = line.alignment,
)

/**
 * A pluggable width measurement for the column-fill solve, in dp. [weight] is the `wght` value
 * the line will render at; a measurer that cannot see it (like [ConveyDesignSolver.approximateMeasure])
 * ignores it. See [rememberConveyDesignMeasure] for a real, `TextMeasurer`-based one.
 */
typealias ConveyDesignMeasure =
    (text: String, fontSizeSp: Float, condensation: Float, trackingSp: Float, weight: Float) -> Float

/**
 * Pure, platform-independent solver math for the Design block. Kept free of any Composable/UI
 * dependency so it is directly unit-testable.
 */
object ConveyDesignSolver {

    /** A perfect fourth: Bringhurst's modular scale, the default hierarchy ratio. */
    const val DEFAULT_RATIO = 1.333f
    const val DEFAULT_BASE_SIZE_SP = 16f
    const val MIN_REASONABLE_SIZE_SP = 9f

    /** Azrienoch's Condensed `wdth` (75) — condensation stops here; `wdth` 0 is the monospaced setting, not a condensation. */
    const val MIN_CONDENSATION = 75f

    private const val SPACE_ADVANCE = 0.28f
    private const val AVG_ADVANCE = 0.52f

    /** The default measurer: [naturalWidth]'s fixed advance-width approximation. Ignores weight. */
    val approximateMeasure: ConveyDesignMeasure =
        { text, fontSizeSp, condensation, trackingSp, _ -> naturalWidth(text, fontSizeSp, condensation, trackingSp) }

    /** `advanceWidth(char)`, approximated as a fixed per-em average for latin text. */
    private fun advanceUnits(text: String): Float =
        text.sumOf { (if (it == ' ') SPACE_ADVANCE else AVG_ADVANCE).toDouble() }.toFloat()

    /** `base × ratio^n` — one constant produces the whole scale. */
    fun nominalSize(level: ConveyDesignLevel, baseSizeSp: Float = DEFAULT_BASE_SIZE_SP, ratio: Float = DEFAULT_RATIO): Float {
        var r = 1f
        repeat(level.scaleStep) { r *= ratio }
        return baseSizeSp * r
    }

    /** Nominal weight per level. Monotonic with [ConveyDesignLevel] ordering. */
    fun nominalWeight(level: ConveyDesignLevel): Float = when (level) {
        ConveyDesignLevel.Title -> 700f
        ConveyDesignLevel.Header1 -> 650f
        ConveyDesignLevel.Header2 -> 600f
        ConveyDesignLevel.Header3 -> 550f
        ConveyDesignLevel.Body -> 400f
    }

    /** `Σ advanceWidth(char) × fontSize² × strokeWeightFactor(weight)`. A ratio tool, not a literal ink-coverage measurement. */
    fun inkScore(text: String, fontSizeSp: Float, weight: Float): Float {
        val strokeWeightFactor = weight / 400f
        return advanceUnits(text) * fontSizeSp * fontSizeSp * strokeWeightFactor
    }

    /**
     * A line's approximate rendered width at the given axes. Weight does not appear here: in this
     * approximation weight changes a glyph's ink but not its advance. A real font's advances do
     * change with `wght`, which is why [rememberConveyDesignMeasure] takes the weight.
     */
    fun naturalWidth(text: String, fontSizeSp: Float, condensation: Float = 100f, trackingSp: Float = 0f): Float {
        val base = advanceUnits(text) * fontSizeSp * (condensation / 100f)
        val gaps = (text.length - 1).coerceAtLeast(0)
        return base + trackingSp * gaps
    }

    /**
     * Solves one line toward [targetWidth] (column-fill mode), walking size → condensation →
     * tracking at [nominal]'s weight. Returns `null` when even the most extreme settings on every
     * lever cannot reasonably reach the target; the caller applies the mirror fallback then.
     */
    fun solveToWidth(
        text: String,
        nominal: ConveyDesignAxes,
        targetWidth: Float,
        minSizeSp: Float = MIN_REASONABLE_SIZE_SP,
        maxSizeSp: Float = nominal.fontSizeSp * 1.5f,
        minCondensation: Float = MIN_CONDENSATION,
        maxCondensation: Float = 100f,
        maxTrackingSp: Float = 2f,
        measure: ConveyDesignMeasure = approximateMeasure,
    ): ConveyDesignAxes? {
        val weight = nominal.weight

        val size = binarySearchForTarget(minSizeSp, maxSizeSp, targetWidth) { s ->
            measure(text, s, nominal.condensation, nominal.trackingSp, weight)
        }
        var width = measure(text, size, nominal.condensation, nominal.trackingSp, weight)
        if (closeEnough(width, targetWidth)) return ConveyDesignAxes(size, weight, nominal.condensation, nominal.trackingSp)

        val condensation = binarySearchForTarget(minCondensation, maxCondensation, targetWidth) { c ->
            measure(text, size, c, nominal.trackingSp, weight)
        }
        width = measure(text, size, condensation, nominal.trackingSp, weight)
        if (closeEnough(width, targetWidth)) return ConveyDesignAxes(size, weight, condensation, nominal.trackingSp)

        val remaining = targetWidth - width
        val gaps = (text.length - 1).coerceAtLeast(1)
        val tracking = (nominal.trackingSp + remaining / gaps).coerceIn(-maxTrackingSp, maxTrackingSp)
        width = measure(text, size, condensation, tracking, weight)

        return if (closeEnough(width, targetWidth, toleranceRatio = 0.12f)) {
            ConveyDesignAxes(size, weight, condensation, tracking)
        } else {
            null
        }
    }

    /**
     * Bisects [lo, hi] for the input whose [widthOf] is closest to the implicit target already
     * baked into the caller's closure — used to invert a width that is monotonic in both size and
     * condensation, without a closed-form inverse.
     */
    private fun binarySearchForTarget(lo: Float, hi: Float, target: Float, widthOf: (Float) -> Float): Float {
        var low = lo
        var high = hi
        val ascending = widthOf(hi) >= widthOf(lo)
        repeat(24) {
            val mid = (low + high) / 2f
            val tooNarrow = if (ascending) widthOf(mid) < target else widthOf(mid) > target
            if (tooNarrow) low = mid else high = mid
        }
        return (low + high) / 2f
    }

    private fun closeEnough(width: Float, target: Float, toleranceRatio: Float = 0.04f): Boolean =
        abs(width - target) <= target * toleranceRatio

    private fun carveDefiningColumn(line: ConveyDesignLine, naturalWidth: Float, fullWidth: Float): ConveyDesignColumn =
        when (line.alignment) {
            ConveyDesignAlignment.Justify -> ConveyDesignColumn(0f, fullWidth)
            ConveyDesignAlignment.Left -> ConveyDesignColumn(0f, naturalWidth.coerceAtMost(fullWidth))
            ConveyDesignAlignment.Right -> ConveyDesignColumn(fullWidth - naturalWidth.coerceAtMost(fullWidth), fullWidth)
            ConveyDesignAlignment.Center -> {
                val margin = ((fullWidth - naturalWidth) / 2f).coerceAtLeast(0f)
                ConveyDesignColumn(margin, fullWidth - margin)
            }
        }

    /** The column-targeting decision tree (an explicit column override is handled by the caller). Reused unchanged at block level by [solvePage]. */
    private fun targetColumnFor(definingLine: ConveyDesignLine, definingColumn: ConveyDesignColumn, fullWidth: Float): ConveyDesignColumn? =
        when (definingLine.alignment) {
            ConveyDesignAlignment.Justify -> ConveyDesignColumn(0f, fullWidth)
            ConveyDesignAlignment.Left -> ConveyDesignColumn(definingColumn.end, fullWidth)
            ConveyDesignAlignment.Right -> ConveyDesignColumn(0f, definingColumn.start)
            ConveyDesignAlignment.Center -> {
                val leftSlot = definingColumn.start
                val rightSlot = fullWidth - definingColumn.end
                if (leftSlot <= 0f && rightSlot <= 0f) null else ConveyDesignColumn(0f, fullWidth)
            }
        }

    /**
     * A mirrored line keeps its own nominal axes. It is placed in [mirroredColumn] with the
     * opposite alignment; only when its natural width exceeds that column does it try to fit the
     * column, and if it cannot, it keeps its nominal size and wraps at the column's width.
     */
    private fun mirroredLine(
        line: ConveyDesignLine,
        nominal: ConveyDesignAxes,
        naturalWidth: Float,
        mirroredColumn: ConveyDesignColumn,
        measure: ConveyDesignMeasure,
    ): ConveyDesignSolvedLine {
        val alignment = line.alignment.mirrored()
        if (naturalWidth <= mirroredColumn.width) {
            return ConveyDesignSolvedLine(line, nominal, naturalWidth, mirroredColumn, mirrored = true, alignment = alignment)
        }
        val fit = if (mirroredColumn.width > 0f) solveToWidth(line.text, nominal, mirroredColumn.width, measure = measure) else null
        return if (fit != null) {
            val width = measure(line.text, fit.fontSizeSp, fit.condensation, fit.trackingSp, fit.weight)
            ConveyDesignSolvedLine(line, fit, width, mirroredColumn, mirrored = true, alignment = alignment)
        } else {
            ConveyDesignSolvedLine(line, nominal, naturalWidth, mirroredColumn, mirrored = true, alignment = alignment)
        }
    }

    private fun requireUsable(fullWidth: Float, baseSizeSp: Float, ratio: Float) {
        require(fullWidth.isFinite() && fullWidth > 0f) { "fullWidth must be finite and > 0, was $fullWidth" }
        require(baseSizeSp.isFinite() && baseSizeSp > 0f) { "baseSizeSp must be finite and > 0, was $baseSizeSp" }
        require(ratio.isFinite() && ratio > 0f) { "ratio must be finite and > 0, was $ratio" }
    }

    /**
     * Solves an entire block: the first line is the defining line (hierarchy-balance mode,
     * nominal axes, carves the column grid from its own natural width and alignment, or takes its
     * [ConveyDesignLine.explicitColumn]); every other
     * line without its own [ConveyDesignLine.explicitColumn] inherits a target column from it and
     * either fills it (column-fill mode) or, if too narrow even at every lever's extreme, is
     * mirrored to the opposite edge. A line with its own explicit column is never mirrored: an
     * explicit column always wins, so the line fills it when it can and otherwise keeps its nominal
     * axes there. [measure] defaults to [approximateMeasure]; pass a real one
     * (see [rememberConveyDesignMeasure]) to size against actual rendered glyph metrics instead —
     * column carving and column-fill both use whichever is given, so the two stay consistent.
     *
     * @throws IllegalArgumentException when [fullWidth], [baseSizeSp] or [ratio] is not a finite
     *   positive number.
     */
    fun solveBlock(
        lines: List<ConveyDesignLine>,
        fullWidth: Float,
        baseSizeSp: Float = DEFAULT_BASE_SIZE_SP,
        ratio: Float = DEFAULT_RATIO,
        measure: ConveyDesignMeasure = approximateMeasure,
    ): List<ConveyDesignSolvedLine> {
        requireUsable(fullWidth, baseSizeSp, ratio)
        if (lines.isEmpty()) return emptyList()

        val nominals = lines.map { line ->
            ConveyDesignAxes(
                fontSizeSp = nominalSize(line.level, baseSizeSp, ratio),
                weight = nominalWeight(line.level),
                condensation = 100f,
                trackingSp = 0f,
            )
        }
        val naturalWidths = lines.mapIndexed { i, line -> measure(line.text, nominals[i].fontSizeSp, 100f, 0f, nominals[i].weight) }

        val definingLine = lines[0]
        val definingWidth = naturalWidths[0]
        val definingColumn = definingLine.explicitColumn ?: carveDefiningColumn(definingLine, definingWidth, fullWidth)
        val mirroredDefiningColumn = ConveyDesignColumn(fullWidth - definingColumn.end, fullWidth - definingColumn.start)

        val solved = ArrayList<ConveyDesignSolvedLine>(lines.size)
        solved.add(ConveyDesignSolvedLine(definingLine, nominals[0], definingWidth, definingColumn, mirrored = false))

        for (i in 1 until lines.size) {
            val line = lines[i]
            val nominal = nominals[i]
            val naturalW = naturalWidths[i]
            val target = line.explicitColumn ?: targetColumnFor(definingLine, definingColumn, fullWidth)

            if (target == null) {
                solved.add(ConveyDesignSolvedLine(line, nominal, naturalW, ConveyDesignColumn(0f, fullWidth), mirrored = false))
                continue
            }

            if (line.explicitColumn != null) {
                // An explicit column always wins, so the mirror fallback never moves it. The line
                // fills the column when it can and otherwise keeps its nominal axes there.
                val fit = solveToWidth(line.text, nominal, target.width, measure = measure)
                solved.add(
                    if (fit == null) {
                        ConveyDesignSolvedLine(line, nominal, naturalW, target, mirrored = false)
                    } else {
                        ConveyDesignSolvedLine(line, fit, measure(line.text, fit.fontSizeSp, fit.condensation, fit.trackingSp, fit.weight), target, mirrored = false)
                    }
                )
                continue
            }

            val obviouslyTooNarrow = target.width < naturalW * (MIN_REASONABLE_SIZE_SP / nominal.fontSizeSp)
            if (obviouslyTooNarrow) {
                solved.add(mirroredLine(line, nominal, naturalW, mirroredDefiningColumn, measure))
                continue
            }

            val fit = solveToWidth(line.text, nominal, target.width, measure = measure)
            solved.add(
                if (fit == null) {
                    mirroredLine(line, nominal, naturalW, mirroredDefiningColumn, measure)
                } else {
                    ConveyDesignSolvedLine(line, fit, measure(line.text, fit.fontSizeSp, fit.condensation, fit.trackingSp, fit.weight), target, mirrored = false)
                }
            )
        }

        return solved
    }

    /** Solves [lines] against [column]'s own width, then offsets every result back into [column]'s absolute position — the block-level counterpart of a line filling an inherited column. */
    private fun solveBlockWithinColumn(
        lines: List<ConveyDesignLine>,
        column: ConveyDesignColumn,
        baseSizeSp: Float,
        ratio: Float,
        measure: ConveyDesignMeasure,
    ): List<ConveyDesignSolvedLine> {
        val relative = solveBlock(lines, column.width, baseSizeSp, ratio, measure)
        return relative.map { it.copy(column = ConveyDesignColumn(column.start + it.column.start, column.start + it.column.end)) }
    }

    /** The smallest column spanning every line's own column in [block] — that block's "whole shape," for the mirror fallback promoted to block level. */
    private fun boundingColumn(block: List<ConveyDesignSolvedLine>): ConveyDesignColumn =
        ConveyDesignColumn(block.minOf { it.column.start }, block.maxOf { it.column.end })

    /**
     * Cross-block (page-level) propagation, promoted one level from the line rules rather than a
     * separate mechanism — blocks share the same full-width coordinate space lines within one
     * block do, so [targetColumnFor] and the mirror fallback apply unchanged, one level up. Each
     * block after the first relates to the *accumulated* shape of every block before it (running
     * max right edge, running total height), while column targeting anchors off the nearest (most
     * recent) block.
     *
     * @throws IllegalArgumentException as for [solveBlock].
     */
    fun solvePage(
        blocks: List<List<ConveyDesignLine>>,
        fullWidth: Float,
        baseSizeSp: Float = DEFAULT_BASE_SIZE_SP,
        ratio: Float = DEFAULT_RATIO,
        measure: ConveyDesignMeasure = approximateMeasure,
    ): List<List<ConveyDesignSolvedLine>> {
        requireUsable(fullWidth, baseSizeSp, ratio)
        if (blocks.isEmpty()) return emptyList()

        val solvedBlocks = ArrayList<List<ConveyDesignSolvedLine>>(blocks.size)
        var referenceBlock = solveBlock(blocks[0], fullWidth, baseSizeSp, ratio, measure)
        solvedBlocks.add(referenceBlock)
        var accumulatedRightEdge = referenceBlock.maxOfOrNull { it.column.end } ?: 0f
        var accumulatedHeight = referenceBlock.sumOf { it.axes.fontSizeSp.toDouble() }.toFloat()

        for (i in 1 until blocks.size) {
            val blockLines = blocks[i]
            if (blockLines.isEmpty() || referenceBlock.isEmpty()) {
                solvedBlocks.add(emptyList())
                continue
            }
            val spansFull = accumulatedRightEdge >= fullWidth * 0.999f

            var solved = if (spansFull) {
                solveBlock(blockLines, fullWidth, baseSizeSp, ratio, measure)
            } else {
                val anchorLine = referenceBlock.first().line
                val anchorColumn = referenceBlock.first().column
                val target = targetColumnFor(anchorLine, anchorColumn, fullWidth)
                val tooNarrow = target == null || target.width < fullWidth * 0.15f
                if (tooNarrow) {
                    val mirroredColumn = boundingColumn(referenceBlock).let { ConveyDesignColumn(fullWidth - it.end, fullWidth - it.start) }
                    solveBlockWithinColumn(blockLines, mirroredColumn, baseSizeSp, ratio, measure).map { it.copy(mirrored = true) }
                } else {
                    solveBlockWithinColumn(blockLines, target!!, baseSizeSp, ratio, measure)
                }
            }

            // Height-balancing: a block with fewer lines than its reference scales its lines'
            // sizes so its own total height approaches (never forced exactly to) the accumulated
            // height so far -- the same hierarchy-pull idea used within a block, one level up.
            if (blockLines.size < referenceBlock.size) {
                val ownHeight = solved.sumOf { it.axes.fontSizeSp.toDouble() }.toFloat()
                val targetHeight = accumulatedHeight / solvedBlocks.size
                if (ownHeight > 0f) {
                    val scale = (targetHeight / ownHeight).coerceIn(0.6f, 1.8f)
                    solved = solved.map { it.copy(axes = it.axes.copy(fontSizeSp = it.axes.fontSizeSp * scale)) }
                }
            }

            solvedBlocks.add(solved)
            accumulatedRightEdge = maxOf(accumulatedRightEdge, solved.maxOf { it.column.end })
            accumulatedHeight += solved.sumOf { it.axes.fontSizeSp.toDouble() }.toFloat()
            referenceBlock = solved
        }

        return solvedBlocks
    }
}

/** The width a design block lays out against: [requested] clamped to what the layout [available]ly gives, [UNBOUNDED_FALLBACK_DP] when neither is known. */
internal fun conveyDesignWidth(requested: Float?, available: Float?): Float = when {
    requested != null && available != null -> minOf(requested, available)
    requested != null -> requested
    available != null -> available
    else -> UNBOUNDED_FALLBACK_DP
}

internal const val UNBOUNDED_FALLBACK_DP = 360f

/**
 * A real, [androidx.compose.ui.text.TextMeasurer]-backed [ConveyDesignMeasure]. It binds one
 * Azrienoch [androidx.compose.ui.text.font.FontFamily] per distinct level weight (at `wdth=100`)
 * and picks the family nearest to the weight the solver asks about, because `wght` changes
 * advance widths: measuring a weight-700 Title at the default weight would under-measure it and
 * let it wrap. Size and tracking are varied per call for real, which is cheap since neither needs
 * a family rebuilt.
 *
 * Condensation is the one lever that stays an approximation: it is a linear scale on the real
 * measured width. Rebuilding a `FontFamily` at a different `wdth` per candidate would need
 * [conveyTypeFontFamily]'s underlying `Font()` resolved fresh each time, which takes a `Composer`
 * and loads asynchronously, so it cannot run synchronously inside a solver's binary search.
 *
 * Returns width in dp (`pixels / density`). `sp` text sizes already include the user's font scale
 * when they become pixels, so the dp width reflects it.
 */
@Composable
fun rememberConveyDesignMeasure(): ConveyDesignMeasure {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val weights = remember { ConveyDesignLevel.entries.map { ConveyDesignSolver.nominalWeight(it) }.distinct().sorted() }
    val families = weights.map { conveyTypeFontFamily(ConveyTypeVariation(weight = it, width = 100f)) }
    return remember(textMeasurer, density, families) {
        { text: String, fontSizeSp: Float, condensation: Float, trackingSp: Float, weight: Float ->
            if (text.isEmpty()) {
                0f
            } else {
                val nearest = weights.indices.minByOrNull { abs(weights[it] - weight) } ?: 0
                val result = textMeasurer.measure(
                    text = text,
                    style = TextStyle(fontSize = fontSizeSp.sp, fontFamily = families[nearest], letterSpacing = trackingSp.sp),
                )
                result.size.width.toFloat() / density.density * (condensation / 100f)
            }
        }
    }
}

/** Builds the real Azrienoch [TextStyle] for one solved line's axes -- `wght`/`wdth` via [conveyTypeFontFamily], never a `graphicsLayer` approximation. */
@Composable
private fun conveyDesignTextStyle(axes: ConveyDesignAxes, color: Color, alignment: ConveyDesignAlignment): TextStyle = TextStyle(
    color = color,
    fontSize = axes.fontSizeSp.sp,
    fontFamily = conveyTypeFontFamily(ConveyTypeVariation(weight = axes.weight, width = axes.condensation)),
    letterSpacing = axes.trackingSp.sp,
    textAlign = when (alignment) {
        ConveyDesignAlignment.Left -> TextAlign.Start
        ConveyDesignAlignment.Right -> TextAlign.End
        ConveyDesignAlignment.Center -> TextAlign.Center
        ConveyDesignAlignment.Justify -> TextAlign.Justify
    },
)

/** Draws one solved line inside its solved column, at its own axes and effective alignment. */
@Composable
private fun ConveyDesignSolvedLineRow(solvedLine: ConveyDesignSolvedLine, color: Color) {
    val line = solvedLine.line
    val contentAlignment = when (solvedLine.alignment) {
        ConveyDesignAlignment.Left, ConveyDesignAlignment.Justify -> Alignment.CenterStart
        ConveyDesignAlignment.Right -> Alignment.CenterEnd
        ConveyDesignAlignment.Center -> Alignment.Center
    }
    val style = conveyDesignTextStyle(solvedLine.axes, color, solvedLine.alignment)
    val semantics = if (line.level == ConveyDesignLevel.Body) {
        Modifier
    } else {
        Modifier.semantics(mergeDescendants = true) { heading() }
    }

    Box(Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .padding(start = solvedLine.column.start.dp)
                .width(solvedLine.column.width.dp)
                .then(semantics),
            contentAlignment = contentAlignment,
        ) {
            when {
                line.isAct -> ConveyActText(text = line.text, onClick = checkNotNull(line.onClick), style = style)
                line.motion == ConveyDesignMotion.Kinetic -> ConveyKineticText(text = line.text, idle = line.idle, style = style)
                line.motion == ConveyDesignMotion.Sentence -> ConveyKineticSentence(text = line.text, style = style)
                else -> Text(text = line.text, style = style, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/**
 * Renders a [ConveyDesign] block, solving it against [fullWidth] (clamped to the width the layout
 * actually gives it), or against that width when [fullWidth] is unspecified. A block laid out with
 * no bounded width falls back to 360 dp. See this file's top-level doc for what the solve decides.
 */
@Composable
fun ConveyDesign(
    lines: List<ConveyDesignLine>,
    modifier: Modifier = Modifier,
    fullWidth: Dp = Dp.Unspecified,
    color: Color = LocalConveyStyle.current.palette.onSurface,
    baseSizeSp: Float = ConveyDesignSolver.DEFAULT_BASE_SIZE_SP,
    ratio: Float = ConveyDesignSolver.DEFAULT_RATIO,
    measure: ConveyDesignMeasure = rememberConveyDesignMeasure(),
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = conveyDesignWidth(
            requested = fullWidth.takeIf { it != Dp.Unspecified }?.value,
            available = if (constraints.hasBoundedWidth) maxWidth.value else null,
        )
        if (width > 0f && width.isFinite()) {
            val solved = remember(lines, width, baseSizeSp, ratio, measure) {
                ConveyDesignSolver.solveBlock(lines, width, baseSizeSp, ratio, measure)
            }
            Column(Modifier.fillMaxWidth()) {
                for (solvedLine in solved) ConveyDesignSolvedLineRow(solvedLine, color)
            }
        }
    }
}

/**
 * Renders multiple design blocks as one page, solved together — see [ConveyDesignSolver.solvePage].
 * [fullWidth] is resolved as for [ConveyDesign].
 */
@Composable
fun ConveyDesignPage(
    blocks: List<List<ConveyDesignLine>>,
    modifier: Modifier = Modifier,
    fullWidth: Dp = Dp.Unspecified,
    color: Color = LocalConveyStyle.current.palette.onSurface,
    baseSizeSp: Float = ConveyDesignSolver.DEFAULT_BASE_SIZE_SP,
    ratio: Float = ConveyDesignSolver.DEFAULT_RATIO,
    blockSpacing: Dp = 24.dp,
    measure: ConveyDesignMeasure = rememberConveyDesignMeasure(),
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = conveyDesignWidth(
            requested = fullWidth.takeIf { it != Dp.Unspecified }?.value,
            available = if (constraints.hasBoundedWidth) maxWidth.value else null,
        )
        if (width > 0f && width.isFinite()) {
            val solvedBlocks = remember(blocks, width, baseSizeSp, ratio, measure) {
                ConveyDesignSolver.solvePage(blocks, width, baseSizeSp, ratio, measure)
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(blockSpacing)) {
                for (solvedBlock in solvedBlocks) {
                    Column(Modifier.fillMaxWidth()) {
                        for (solvedLine in solvedBlock) ConveyDesignSolvedLineRow(solvedLine, color)
                    }
                }
            }
        }
    }
}
