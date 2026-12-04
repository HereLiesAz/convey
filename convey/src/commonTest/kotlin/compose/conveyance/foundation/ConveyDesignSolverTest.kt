package compose.conveyance.foundation

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConveyDesignSolverTest {

    private fun assertClose(expected: Float, actual: Float, tolerance: Float = 0.01f) {
        assertTrue(abs(expected - actual) <= tolerance, "expected $expected, got $actual (tolerance $tolerance)")
    }

    @Test
    fun nominalSizeIsMonotonicAcrossLevels() {
        val sizes = ConveyDesignLevel.entries.associateWith { ConveyDesignSolver.nominalSize(it) }
        assertTrue(sizes[ConveyDesignLevel.Body]!! < sizes[ConveyDesignLevel.Header3]!!)
        assertTrue(sizes[ConveyDesignLevel.Header3]!! < sizes[ConveyDesignLevel.Header2]!!)
        assertTrue(sizes[ConveyDesignLevel.Header2]!! < sizes[ConveyDesignLevel.Header1]!!)
        assertTrue(sizes[ConveyDesignLevel.Header1]!! < sizes[ConveyDesignLevel.Title]!!)
    }

    @Test
    fun nominalSizeFallsOutOfOneModularScaleRatio() {
        val base = 16f
        val ratio = 1.333f
        assertEquals(base, ConveyDesignSolver.nominalSize(ConveyDesignLevel.Body, base, ratio))
        assertClose(base * ratio, ConveyDesignSolver.nominalSize(ConveyDesignLevel.Header3, base, ratio))
        assertClose(base * ratio * ratio * ratio * ratio, ConveyDesignSolver.nominalSize(ConveyDesignLevel.Title, base, ratio), tolerance = 0.05f)
    }

    @Test
    fun nominalWeightIsMonotonicAcrossLevels() {
        assertTrue(ConveyDesignSolver.nominalWeight(ConveyDesignLevel.Body) < ConveyDesignSolver.nominalWeight(ConveyDesignLevel.Header3))
        assertTrue(ConveyDesignSolver.nominalWeight(ConveyDesignLevel.Header1) < ConveyDesignSolver.nominalWeight(ConveyDesignLevel.Title))
    }

    @Test
    fun inkScoreScalesWithSquareOfFontSize() {
        val small = ConveyDesignSolver.inkScore("hello", 10f, 400f)
        val big = ConveyDesignSolver.inkScore("hello", 20f, 400f)
        // fontSize doubled -> inkScore should roughly quadruple.
        assertClose(4f, big / small, tolerance = 0.01f)
    }

    @Test
    fun inkScoreScalesWithStrokeWeightFactor() {
        val regular = ConveyDesignSolver.inkScore("hello", 16f, 400f)
        val bold = ConveyDesignSolver.inkScore("hello", 16f, 800f)
        assertClose(2f, bold / regular, tolerance = 0.01f)
    }

    @Test
    fun naturalWidthGrowsLinearlyWithFontSize() {
        val narrow = ConveyDesignSolver.naturalWidth("hello world", 10f)
        val wide = ConveyDesignSolver.naturalWidth("hello world", 20f)
        assertClose(2f, wide / narrow, tolerance = 0.01f)
    }

    @Test
    fun naturalWidthShrinksWithCondensation() {
        val normal = ConveyDesignSolver.naturalWidth("hello world", 16f, condensation = 100f)
        val condensed = ConveyDesignSolver.naturalWidth("hello world", 16f, condensation = 75f)
        assertTrue(condensed < normal)
    }

    @Test
    fun solveToWidthReachesACloseWidthWithinLeverBounds() {
        val nominal = ConveyDesignAxes(fontSizeSp = 16f, weight = 400f, condensation = 100f, trackingSp = 0f)
        val target = 180f
        val fit = ConveyDesignSolver.solveToWidth("a modest headline", nominal, target)
        assertTrue(fit != null)
        val actual = ConveyDesignSolver.naturalWidth("a modest headline", fit!!.fontSizeSp, fit.condensation, fit.trackingSp)
        assertTrue(abs(actual - target) <= target * 0.12f)
    }

    @Test
    fun solveBlockRendersASingleFreestandingLineAtNominalAxes() {
        val lines = listOf(ConveyDesignLine("Only line", ConveyDesignLevel.Title, ConveyDesignAlignment.Left))
        val solved = ConveyDesignSolver.solveBlock(lines, fullWidth = 400f)

        assertEquals(1, solved.size)
        assertEquals(ConveyDesignSolver.nominalSize(ConveyDesignLevel.Title), solved[0].axes.fontSizeSp)
        assertFalse(solved[0].mirrored)
    }

    @Test
    fun secondLineInheritsTheLeftoverColumnFromALeftAlignedDefiningLine() {
        // A short, left-aligned defining line leaves most of a wide block empty; a second line long
        // enough to reach it (within the size/condensation/tracking levers) fills that leftover
        // column, not the full width.
        val lines = listOf(
            ConveyDesignLine("Co", ConveyDesignLevel.Header1, ConveyDesignAlignment.Left),
            ConveyDesignLine("Another full sentence of real content", ConveyDesignLevel.Body, ConveyDesignAlignment.Left),
        )
        val fullWidth = 500f
        val solved = ConveyDesignSolver.solveBlock(lines, fullWidth)

        val definingColumn = solved[0].column
        val second = solved[1]
        assertFalse(second.mirrored, "the leftover column is large, so the line must fill it, not mirror")
        assertClose(definingColumn.end, second.column.start)
        assertClose(fullWidth, second.column.end)
    }

    @Test
    fun aShortLineThatCannotReachAMuchWiderColumnMirrorsToTheOppositeEdge() {
        // The levers (size up to 1.5x, condensation, +-2sp tracking) cannot stretch a short body
        // line across a column five times its width, so it takes the mirror placement instead.
        val lines = listOf(
            ConveyDesignLine("Co", ConveyDesignLevel.Header1, ConveyDesignAlignment.Left),
            ConveyDesignLine("A modest name", ConveyDesignLevel.Body, ConveyDesignAlignment.Left),
        )
        val solved = ConveyDesignSolver.solveBlock(lines, fullWidth = 500f)
        assertTrue(solved[1].mirrored)
        assertClose(500f - solved[0].column.end, solved[1].column.start)
        assertClose(500f, solved[1].column.end)
    }

    @Test
    fun tooNarrowLeftoverColumnTriggersMirrorFallback() {
        // A wide, nearly-full-width defining line leaves almost no leftover column; a second
        // line with real content cannot fit it even at minimum size, so it must mirror instead.
        val lines = listOf(
            ConveyDesignLine(
                "A rather long title that spans most of the available width already",
                ConveyDesignLevel.Title,
                ConveyDesignAlignment.Left,
            ),
            ConveyDesignLine("Another full sentence of real content", ConveyDesignLevel.Body, ConveyDesignAlignment.Left),
        )
        val fullWidth = 320f
        val solved = ConveyDesignSolver.solveBlock(lines, fullWidth)

        val second = solved[1]
        assertTrue(second.mirrored)
        val definingColumn = solved[0].column
        assertClose(fullWidth - definingColumn.end, second.column.start)
        assertClose(fullWidth - definingColumn.start, second.column.end)
    }

    @Test
    fun justifiedDefiningLineMakesTheNextLineFillFullWidthToo() {
        val lines = listOf(
            ConveyDesignLine("A full-width justified headline here", ConveyDesignLevel.Title, ConveyDesignAlignment.Justify),
            ConveyDesignLine("A subtitle that stretches across it", ConveyDesignLevel.Body, ConveyDesignAlignment.Left),
        )
        val fullWidth = 400f
        val solved = ConveyDesignSolver.solveBlock(lines, fullWidth)

        assertEquals(0f, solved[0].column.start)
        assertEquals(fullWidth, solved[0].column.end)
        assertFalse(solved[1].mirrored)
        assertClose(0f, solved[1].column.start)
        assertClose(fullWidth, solved[1].column.end)
    }

    @Test
    fun explicitColumnOverridesInheritance() {
        val explicit = ConveyDesignColumn(50f, 150f)
        val lines = listOf(
            ConveyDesignLine("Tag", ConveyDesignLevel.Header1, ConveyDesignAlignment.Left),
            ConveyDesignLine("Explicit", ConveyDesignLevel.Body, ConveyDesignAlignment.Left, explicitColumn = explicit),
        )
        val solved = ConveyDesignSolver.solveBlock(lines, fullWidth = 400f)

        assertFalse(solved[1].mirrored)
        assertEquals(explicit, solved[1].column)
    }

    @Test
    fun theDefiningLinesExplicitColumnIsUsedInsteadOfACarvedOne() {
        val explicit = ConveyDesignColumn(120f, 380f)
        val solved = ConveyDesignSolver.solveBlock(
            listOf(ConveyDesignLine("Tag", ConveyDesignLevel.Header1, ConveyDesignAlignment.Left, explicitColumn = explicit)),
            fullWidth = 400f,
        )
        assertEquals(explicit, solved[0].column)
    }

    @Test
    fun aLaterLineIsNeverMirroredAwayFromItsExplicitColumnEvenOneTooNarrowToFill() {
        val explicit = ConveyDesignColumn(10f, 14f)
        val lines = listOf(
            ConveyDesignLine("Tag", ConveyDesignLevel.Header1, ConveyDesignAlignment.Left),
            ConveyDesignLine("A sentence far too long for four pixels", ConveyDesignLevel.Body, ConveyDesignAlignment.Left, explicitColumn = explicit),
        )
        val solved = ConveyDesignSolver.solveBlock(lines, fullWidth = 400f)
        assertFalse(solved[1].mirrored)
        assertEquals(explicit, solved[1].column)
    }

    @Test
    fun solvePageMakesTheSecondBlockTreatTheFullScreenAsItsMeasureWhenTheFirstBlockDoesNotSpanIt() {
        // Block 1 is a short, left-aligned tagline that leaves most of the screen empty. Per
        // `design.cross-block`, block 2 should target that leftover the same way a second LINE would.
        val fullWidth = 500f
        val block1 = listOf(ConveyDesignLine("Co", ConveyDesignLevel.Header1, ConveyDesignAlignment.Left))
        val block2 = listOf(ConveyDesignLine("A modest location name", ConveyDesignLevel.Body, ConveyDesignAlignment.Left))

        val solved = ConveyDesignSolver.solvePage(listOf(block1, block2), fullWidth)
        assertEquals(2, solved.size)

        val block1RightEdge = solved[0].maxOf { it.column.end }
        val secondBlockFirstLine = solved[1].first()
        assertFalse(secondBlockFirstLine.mirrored)
        assertClose(secondBlockFirstLine.column.start, block1RightEdge)
    }

    @Test
    fun solvePageMirrorsTheWholePriorBlockWhenTheLeftoverIsTooNarrow() {
        // Chosen so block 1's own natural width leaves a real but small (<15% of fullWidth)
        // leftover -- large enough that block 1 doesn't already span the full width outright
        // (which would take a different, non-mirroring path), small enough to trigger the
        // too-narrow mirror-fallback rather than the ordinary column-fill path.
        val fullWidth = 320f
        val block1 = listOf(ConveyDesignLine("A short line", ConveyDesignLevel.Title, ConveyDesignAlignment.Left))
        val block2 = listOf(ConveyDesignLine("Another full sentence of real content", ConveyDesignLevel.Body, ConveyDesignAlignment.Left))

        val solved = ConveyDesignSolver.solvePage(listOf(block1, block2), fullWidth)

        assertTrue(solved[1].first().mirrored)
    }

    @Test
    fun solvePageBalancesAShorterBlocksHeightTowardThePriorBlocksHeight() {
        val fullWidth = 400f
        val threeLineBlock = listOf(
            ConveyDesignLine("Tagline here", ConveyDesignLevel.Header2, ConveyDesignAlignment.Justify),
            ConveyDesignLine("Company Name", ConveyDesignLevel.Title, ConveyDesignAlignment.Justify),
            ConveyDesignLine("Location", ConveyDesignLevel.Body, ConveyDesignAlignment.Justify),
        )
        val twoLineBlock = listOf(
            ConveyDesignLine("Short", ConveyDesignLevel.Body, ConveyDesignAlignment.Justify),
            ConveyDesignLine("Two", ConveyDesignLevel.Body, ConveyDesignAlignment.Justify),
        )

        val solved = ConveyDesignSolver.solvePage(listOf(threeLineBlock, twoLineBlock), fullWidth)
        val threeLineHeight = solved[0].sumOf { it.axes.fontSizeSp.toDouble() }.toFloat()
        val twoLineHeightUnbalanced = twoLineBlock.sumOf { ConveyDesignSolver.nominalSize(it.level).toDouble() }.toFloat()
        val twoLineHeightBalanced = solved[1].sumOf { it.axes.fontSizeSp.toDouble() }.toFloat()

        // The balanced height should move closer to the three-line block's height than the
        // unbalanced nominal total was.
        assertTrue(abs(twoLineHeightBalanced - threeLineHeight) < abs(twoLineHeightUnbalanced - threeLineHeight))
    }

    @Test
    fun solvePageOnASingleBlockMatchesSolveBlock() {
        val fullWidth = 400f
        val lines = listOf(ConveyDesignLine("Only block", ConveyDesignLevel.Title, ConveyDesignAlignment.Left))
        val page = ConveyDesignSolver.solvePage(listOf(lines), fullWidth)
        val block = ConveyDesignSolver.solveBlock(lines, fullWidth)

        assertEquals(1, page.size)
        assertEquals(block, page[0])
    }

    // An injected measure that ignores text/condensation/tracking and returns fontSizeSp
    // verbatim -- chosen so its output is trivially distinguishable from naturalWidth's (which
    // scales with both character count and fontSize together), proving the solver actually used
    // the injected function rather than silently falling back to the default.
    private val identityMeasure: ConveyDesignMeasure = { _, fontSizeSp, _, _, _ -> fontSizeSp }

    @Test
    fun solveToWidthUsesAnInjectedMeasureInsteadOfNaturalWidth() {
        val nominal = ConveyDesignAxes(fontSizeSp = 16f, weight = 400f, condensation = 100f, trackingSp = 0f)
        val fit = ConveyDesignSolver.solveToWidth("hello world", nominal, targetWidth = 20f, maxSizeSp = 40f, measure = identityMeasure)

        assertTrue(fit != null)
        assertClose(20f, fit!!.fontSizeSp, tolerance = 1f)
    }

    @Test
    fun solveBlockUsesAnInjectedMeasureForColumnCarvingAndColumnFillAlike() {
        val lines = listOf(
            ConveyDesignLine("Defining", ConveyDesignLevel.Header1, ConveyDesignAlignment.Left),
            ConveyDesignLine("Second line", ConveyDesignLevel.Body, ConveyDesignAlignment.Left),
        )
        val fullWidth = 200f
        val solved = ConveyDesignSolver.solveBlock(lines, fullWidth, measure = identityMeasure)

        // The defining line's column should equal identityMeasure's output (its own nominal
        // fontSize), not naturalWidth's much larger character-scaled estimate.
        val definingNominalSize = ConveyDesignSolver.nominalSize(ConveyDesignLevel.Header1)
        assertClose(minOf(definingNominalSize, fullWidth), solved[0].column.end, tolerance = 1f)
    }

    @Test
    fun solvePageThreadsTheInjectedMeasureThroughEveryBlock() {
        val block1 = listOf(ConveyDesignLine("Short", ConveyDesignLevel.Header1, ConveyDesignAlignment.Left))
        val block2 = listOf(ConveyDesignLine("Also short", ConveyDesignLevel.Body, ConveyDesignAlignment.Left))
        val fullWidth = 200f

        val solved = ConveyDesignSolver.solvePage(listOf(block1, block2), fullWidth, measure = identityMeasure)
        val definingNominalSize = ConveyDesignSolver.nominalSize(ConveyDesignLevel.Header1)
        assertClose(minOf(definingNominalSize, fullWidth), solved[0][0].column.end, tolerance = 1f)
    }
    // ── Geometry the renderer depends on ─────────────────────────────────────

    private fun mirrorFixture(): List<ConveyDesignSolvedLine> = ConveyDesignSolver.solveBlock(
        listOf(
            ConveyDesignLine(
                "A rather long title that spans most of the available width already",
                ConveyDesignLevel.Title,
                ConveyDesignAlignment.Left,
            ),
            ConveyDesignLine("Short body", ConveyDesignLevel.Body, ConveyDesignAlignment.Left),
        ),
        fullWidth = 320f,
    )

    @Test
    fun aMirroredLineKeepsItsOwnLevelsSizeAndWeightNotTheDefiningLines() {
        val solved = mirrorFixture()
        val second = solved[1]
        assertTrue(second.mirrored)
        assertEquals(ConveyDesignSolver.nominalSize(ConveyDesignLevel.Body), second.axes.fontSizeSp)
        assertEquals(ConveyDesignSolver.nominalWeight(ConveyDesignLevel.Body), second.axes.weight)
        assertTrue(second.axes.fontSizeSp < solved[0].axes.fontSizeSp)
        assertTrue(second.axes.weight < solved[0].axes.weight)
    }

    @Test
    fun aMirroredLinesNaturalWidthIsItsOwnNotTheDefiningLines() {
        val solved = mirrorFixture()
        val expected = ConveyDesignSolver.naturalWidth("Short body", ConveyDesignSolver.nominalSize(ConveyDesignLevel.Body))
        assertClose(expected, solved[1].naturalWidth)
        assertTrue(solved[1].naturalWidth != solved[0].naturalWidth)
    }

    @Test
    fun aMirroredLineAlignsTheOppositeWayFromItsOwnAlignment() {
        val solved = mirrorFixture()
        assertEquals(ConveyDesignAlignment.Left, solved[1].line.alignment)
        assertEquals(ConveyDesignAlignment.Right, solved[1].alignment)
        // A line that was not mirrored keeps its own.
        assertEquals(ConveyDesignAlignment.Left, solved[0].alignment)
    }

    @Test
    fun aMirroredLineWiderThanItsColumnIsFittedOrKeepsItsNominalSizeButNeverTheDefiningLinesSize() {
        val lines = listOf(
            ConveyDesignLine("Title that fills it", ConveyDesignLevel.Title, ConveyDesignAlignment.Left),
            ConveyDesignLine(
                "A body sentence that is much longer than the title it mirrors and cannot fit anywhere",
                ConveyDesignLevel.Body,
                ConveyDesignAlignment.Left,
            ),
        )
        val solved = ConveyDesignSolver.solveBlock(lines, fullWidth = 300f)
        val second = solved[1]
        assertTrue(second.mirrored)
        assertTrue(second.axes.fontSizeSp <= ConveyDesignSolver.nominalSize(ConveyDesignLevel.Body) * 1.5f)
        assertTrue(second.axes.fontSizeSp < solved[0].axes.fontSizeSp)
    }

    @Test
    fun everySolvedColumnStaysInsideTheBlock() {
        val fullWidth = 360f
        val lines = listOf(
            ConveyDesignLine("Heading", ConveyDesignLevel.Header1, ConveyDesignAlignment.Right),
            ConveyDesignLine("Body text here", ConveyDesignLevel.Body, ConveyDesignAlignment.Left),
            ConveyDesignLine("Centered", ConveyDesignLevel.Header3, ConveyDesignAlignment.Center),
            ConveyDesignLine("Pinned", ConveyDesignLevel.Body, ConveyDesignAlignment.Left, explicitColumn = ConveyDesignColumn(40f, 120f)),
        )
        for (line in ConveyDesignSolver.solveBlock(lines, fullWidth)) {
            assertTrue(line.column.start >= -0.01f, "${line.line.text} starts at ${line.column.start}")
            assertTrue(line.column.end <= fullWidth + 0.01f, "${line.line.text} ends at ${line.column.end}")
        }
    }

    @Test
    fun aRightAlignedDefiningLineLeavesTheLeftoverOnTheLeft() {
        val lines = listOf(
            ConveyDesignLine("Co", ConveyDesignLevel.Header1, ConveyDesignAlignment.Right),
            ConveyDesignLine("Another full sentence of real content", ConveyDesignLevel.Body, ConveyDesignAlignment.Left),
        )
        val solved = ConveyDesignSolver.solveBlock(lines, fullWidth = 500f)
        assertFalse(solved[1].mirrored)
        assertClose(0f, solved[1].column.start)
        assertClose(solved[0].column.start, solved[1].column.end)
    }

    // ── Weight-aware measuring ───────────────────────────────────────────────

    @Test
    fun theSolverHandsTheLinesWeightToTheMeasure() {
        val weights = mutableSetOf<Float>()
        val recording: ConveyDesignMeasure = { text, size, condensation, tracking, weight ->
            weights.add(weight)
            ConveyDesignSolver.naturalWidth(text, size, condensation, tracking)
        }
        ConveyDesignSolver.solveBlock(
            listOf(
                ConveyDesignLine("Title", ConveyDesignLevel.Title),
                ConveyDesignLine("Body line", ConveyDesignLevel.Body),
            ),
            fullWidth = 400f,
            measure = recording,
        )
        assertTrue(ConveyDesignSolver.nominalWeight(ConveyDesignLevel.Title) in weights)
        assertTrue(ConveyDesignSolver.nominalWeight(ConveyDesignLevel.Body) in weights)
    }

    @Test
    fun aHeavierMeasureProducesAWiderDefiningColumn() {
        val heavyIsWider: ConveyDesignMeasure = { text, size, condensation, tracking, weight ->
            ConveyDesignSolver.naturalWidth(text, size, condensation, tracking) * (1f + (weight - 400f) / 1000f)
        }
        val lines = listOf(ConveyDesignLine("Heavy title", ConveyDesignLevel.Title, ConveyDesignAlignment.Left))
        val plain = ConveyDesignSolver.solveBlock(lines, 600f)[0].column.end
        val weighted = ConveyDesignSolver.solveBlock(lines, 600f, measure = heavyIsWider)[0].column.end
        assertTrue(weighted > plain)
    }

    // ── Validation ───────────────────────────────────────────────────────────

    @Test
    fun anUnusableWidthIsRejectedInsteadOfProducingNaNColumns() {
        val lines = listOf(ConveyDesignLine("x"))
        assertFailsWith<IllegalArgumentException> { ConveyDesignSolver.solveBlock(lines, Float.NaN) }
        assertFailsWith<IllegalArgumentException> { ConveyDesignSolver.solveBlock(lines, 0f) }
        assertFailsWith<IllegalArgumentException> { ConveyDesignSolver.solveBlock(lines, -5f) }
        assertFailsWith<IllegalArgumentException> { ConveyDesignSolver.solvePage(listOf(lines), Float.POSITIVE_INFINITY) }
        assertFailsWith<IllegalArgumentException> { ConveyDesignSolver.solveBlock(lines, 100f, baseSizeSp = 0f) }
        assertFailsWith<IllegalArgumentException> { ConveyDesignSolver.solveBlock(lines, 100f, ratio = Float.NaN) }
    }

    @Test
    fun anEmptyBlockSolvesToNothing() {
        assertEquals(emptyList(), ConveyDesignSolver.solveBlock(emptyList(), 100f))
        assertEquals(emptyList(), ConveyDesignSolver.solvePage(emptyList(), 100f))
    }

    @Test
    fun anEmptyBlockInThePageDoesNotCrashTheBlocksAfterIt() {
        val page = ConveyDesignSolver.solvePage(
            listOf(listOf(ConveyDesignLine("First")), emptyList(), listOf(ConveyDesignLine("Third"))),
            fullWidth = 400f,
        )
        assertEquals(3, page.size)
        assertTrue(page[1].isEmpty())
        assertEquals(1, page[2].size)
    }

    @Test
    fun aNonFiniteExplicitColumnIsRejected() {
        assertFailsWith<IllegalArgumentException> { ConveyDesignColumn(Float.NaN, 10f) }
    }

    @Test
    fun anActLineWithoutAHandlerCannotBeBuilt() {
        assertFailsWith<IllegalArgumentException> { ConveyDesignLine("Terms", isAct = true) }
        val ok = ConveyDesignLine("Terms", isAct = true, onClick = {})
        assertTrue(ok.isAct)
        // A non-Act line needs no handler.
        assertEquals(null, ConveyDesignLine("Plain").onClick)
    }

    @Test
    fun mirroringSwapsLeftAndRightOnly() {
        assertEquals(ConveyDesignAlignment.Right, ConveyDesignAlignment.Left.mirrored())
        assertEquals(ConveyDesignAlignment.Left, ConveyDesignAlignment.Right.mirrored())
        assertEquals(ConveyDesignAlignment.Center, ConveyDesignAlignment.Center.mirrored())
        assertEquals(ConveyDesignAlignment.Justify, ConveyDesignAlignment.Justify.mirrored())
    }

    // ── Width resolution for the composables ─────────────────────────────────

    @Test
    fun designWidthIsTheRequestedWidthClampedToWhatTheLayoutGives() {
        assertEquals(300f, conveyDesignWidth(requested = 300f, available = 500f))
        assertEquals(500f, conveyDesignWidth(requested = 900f, available = 500f))
        assertEquals(300f, conveyDesignWidth(requested = 300f, available = null))
        assertEquals(500f, conveyDesignWidth(requested = null, available = 500f))
        assertEquals(UNBOUNDED_FALLBACK_DP, conveyDesignWidth(requested = null, available = null))
    }
}
