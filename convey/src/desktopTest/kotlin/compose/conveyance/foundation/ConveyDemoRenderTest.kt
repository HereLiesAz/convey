package compose.conveyance.foundation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import compose.conveyance.ConveyKineticSentence
import compose.conveyance.ConveyKineticText
import compose.conveyance.ConveyLife
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveyShapeSet
import compose.conveyance.ConveyStyle
import compose.conveyance.ConveySvoScene
import compose.conveyance.ConveySystem
import compose.conveyance.ConveyTone
import compose.conveyance.ConveyWeight
import compose.conveyance.LocalConveyStyle
import compose.conveyance.tokens.ConveyColor
import compose.conveyance.tokens.ConveyExpressiveShape
import compose.conveyance.tokens.ConveyShape
import compose.conveyance.tokens.ConveySize
import compose.conveyance.tokens.ConveyTypePreset
import compose.conveyance.tokens.ConveyTypeVariation
import compose.conveyance.tokens.conveyExpressiveType
import compose.conveyance.tokens.conveyTypeFontFamily
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Renders animated GIF demos of the entire Convey library into `docs/demos/`, strictly using
 * Convey's full visual design language:
 * - `ConveyStyle` (`ConveyTone`, `ConveyShapeSet`, `ConveyDensity`)
 * - `ConveyColor` tonal surface elevation & semantic emphasis roles
 * - `ConveySize` curated spacing & component-size ladder
 * - `ConveyShape` & `ConveyExpressiveShape` polygon vocabulary
 * - `ConveyExpressiveType` 15-step scale paired with Azrienoch (`conveyTypeFontFamily`)
 * - `ConveyMotionPolicy.Full`
 */
class ConveyDemoRenderTest {

    private val outDir = File("../docs/demos")

    private val conveyColorScheme = darkColorScheme(
        primary = ConveyColor.Primary,
        onPrimary = ConveyColor.OnPrimary,
        primaryContainer = ConveyColor.PrimaryContainer,
        onPrimaryContainer = ConveyColor.OnPrimaryContainer,
        secondary = ConveyColor.Secondary,
        onSecondary = ConveyColor.OnSecondary,
        secondaryContainer = ConveyColor.SecondaryContainer,
        onSecondaryContainer = ConveyColor.OnSecondaryContainer,
        tertiary = ConveyColor.Tertiary,
        onTertiary = ConveyColor.OnTertiary,
        tertiaryContainer = ConveyColor.TertiaryContainer,
        onTertiaryContainer = ConveyColor.OnTertiaryContainer,
        error = ConveyColor.Error,
        onError = ConveyColor.OnError,
        errorContainer = ConveyColor.ErrorContainer,
        onErrorContainer = ConveyColor.OnErrorContainer,
        background = ConveyColor.Surface,
        onBackground = ConveyColor.OnSurface,
        surface = ConveyColor.Surface,
        onSurface = ConveyColor.OnSurface,
        surfaceVariant = ConveyColor.SurfaceVariant,
        onSurfaceVariant = ConveyColor.OnSurfaceVariant,
        outline = ConveyColor.Outline,
        outlineVariant = ConveyColor.OutlineVariant,
    )

    private fun renderAnimatedGif(
        name: String,
        width: Int = 720,
        height: Int = 420,
        frames: Int = 36,
        frameDelayMs: Int = 75,
        style: ConveyStyle = ConveyStyle(),
        onFrame: (Int) -> Unit = {},
        content: @Composable (frame: Int) -> Unit,
    ) {
        outDir.mkdirs()
        val tmpDir = File(outDir, ".frames_$name").apply {
            deleteRecursively()
            mkdirs()
        }
        var currentFrame by mutableIntStateOf(0)
        val scene = ImageComposeScene(width = width, height = height) {
            MaterialTheme(colorScheme = conveyColorScheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = ConveyColor.Surface,
                    contentColor = ConveyColor.OnSurface,
                ) {
                    ConveySystem(motionPolicy = ConveyMotionPolicy.Full, style = style) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(ConveySize.Large),
                            verticalArrangement = Arrangement.spacedBy(ConveySize.Medium),
                        ) {
                            content(currentFrame)
                        }
                    }
                }
            }
        }
        try {
            val stepNanos = frameDelayMs * 1_000_000L
            for (i in 0 until frames) {
                currentFrame = i
                onFrame(i)
                val image = scene.render(i * stepNanos)
                val bytes = image.encodeToData(EncodedImageFormat.PNG)?.bytes
                    ?: error("Failed to encode frame $i for $name")
                File(tmpDir, "frame_${i.toString().padStart(3, '0')}.png").writeBytes(bytes)
            }
        } finally {
            scene.close()
        }

        val gifFile = File(outDir, "$name.gif")
        val pyScript = """
            import glob, sys
            from PIL import Image
            paths = sorted(glob.glob(sys.argv[1] + '/frame_*.png'))
            imgs = [Image.open(p).convert('RGBA').quantize(colors=128, method=Image.Quantize.FASTOCTREE) for p in paths]
            imgs[0].save(sys.argv[2], save_all=True, append_images=imgs[1:], duration=int(sys.argv[3]), loop=0, optimize=True)
        """.trimIndent()
        val proc = ProcessBuilder("python3", "-c", pyScript, tmpDir.absolutePath, gifFile.absolutePath, frameDelayMs.toString())
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText()
        val exit = proc.waitFor()
        tmpDir.deleteRecursively()
        assertTrue(exit == 0, "GIF encoding failed for $name: $output")
        assertTrue(gifFile.length() > 2000L, "$name.gif should be non-empty")
    }

    @Composable
    private fun DemoHeader(eyebrow: String, title: String) {
        val azTitle = conveyTypeFontFamily(ConveyTypePreset.SemiBold)
        val azMono = conveyTypeFontFamily(ConveyTypePreset.Mono)
        val type = conveyExpressiveType(azTitle)
        val monoType = conveyExpressiveType(azMono)
        Column(verticalArrangement = Arrangement.spacedBy(ConveySize.XSmall)) {
            Text(
                text = eyebrow.uppercase(),
                style = monoType.labelSmall.copy(color = ConveyColor.OnSurfaceVariant),
            )
            Text(
                text = title,
                style = type.titleLarge.copy(color = ConveyColor.OnSurface),
            )
        }
    }

    @Composable
    private fun TonalStage(
        modifier: Modifier = Modifier,
        content: @Composable () -> Unit,
    ) {
        val surfaceShape = LocalConveyStyle.current.shape.surface
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(surfaceShape)
                .background(ConveyColor.SurfaceContainerLow)
                .padding(ConveySize.Medium),
        ) {
            content()
        }
    }

    @Test
    fun renderAllAnimatedDemos() {
        // 1. Kinetic Typography & Azrienoch (all 4 axes + KineticText + KineticSentence + SvoScene)
        renderAnimatedGif("demo-kinetic-type", frames = 36, frameDelayMs = 75) { frame ->
            val phase = sin((frame / 35f) * PI).toFloat()
            val azLive = conveyTypeFontFamily(
                ConveyTypeVariation(
                    weight = 200f + 700f * phase,
                    width = 100f - 40f * phase,
                    serif = 100f * phase,
                ),
            )
            val type = conveyExpressiveType(azLive)
            DemoHeader("Azrienoch · wght / wdth / SERF / GRAD", "Kinetic Typography & Verb Physics")
            TonalStage {
                Column(verticalArrangement = Arrangement.spacedBy(ConveySize.Small)) {
                    Text("Azrienoch", style = type.displaySmall.copy(color = ConveyColor.OnSurface))
                    ConveyKineticText(
                        text = "CONVEY",
                        idle = ConveyLife.Wobble(period = 2400L),
                        triggerKey = frame / 18,
                        style = type.headlineSmall.copy(color = ConveyColor.Primary),
                    )
                    ConveyKineticSentence(
                        text = "The cheetah sprints and pounces",
                        style = type.titleMedium.copy(color = ConveyColor.OnSurface),
                    )
                    ConveySvoScene(
                        sentence = "The cheetah hunts the gazelle",
                        style = type.titleMedium.copy(color = ConveyColor.Tertiary),
                        sceneWidth = ConveySize.Hero * 2,
                    )
                }
            }
        }

        // 2. Core Acts: Offer, Yield & Reversal
        val revState = ConveyReversalState(listOf("Draft #41 — Q4 Roadmap"), windowMillis = 60_000L, scope = null, onCommit = {})
        renderAnimatedGif(
            name = "demo-core-acts",
            frames = 36,
            frameDelayMs = 80,
            onFrame = { f ->
                if (f == 14) revState.destroy("Draft #41 — Q4 Roadmap")
                if (f == 30) revState.restore()
            },
        ) { frame ->
            val az = conveyTypeFontFamily(ConveyTypePreset.Regular)
            val type = conveyExpressiveType(az)
            val offerPhase = when {
                frame < 10 -> ConveyOfferPhase.Invite
                frame < 24 -> ConveyOfferPhase.Progress
                else -> ConveyOfferPhase.Success
            }
            val offerState = if (offerPhase == ConveyOfferPhase.Progress) ConveyState.Yielding else ConveyState.Rest
            DemoHeader("ConveyOffer · ConveyYield · ConveyReversal", "In-Place Load & Reversible Residue")
            TonalStage {
                Column(verticalArrangement = Arrangement.spacedBy(ConveySize.Medium)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(ConveySize.Medium), verticalAlignment = Alignment.CenterVertically) {
                        ConveyOffer(
                            purpose = "Send invoice",
                            weight = ConveyWeight.Primary,
                            phase = offerPhase,
                            state = offerState,
                            onInvoke = {},
                        ) { p ->
                            Text(
                                when (p) {
                                    ConveyOfferPhase.Invite -> "Send Invoice"
                                    ConveyOfferPhase.Progress -> "Sending…"
                                    ConveyOfferPhase.Success -> "Sent ✓"
                                    ConveyOfferPhase.Failure -> "Retry"
                                    ConveyOfferPhase.Interrupted -> "Cancelled"
                                },
                                style = type.labelLarge.copy(color = ConveyColor.OnPrimaryContainer),
                            )
                        }
                        ConveyExpressiveOffer(
                            purpose = "Publish release",
                            weight = ConveyWeight.Heroic,
                            phase = offerPhase,
                            onInvoke = {},
                        ) { p ->
                            Text(
                                if (p == ConveyOfferPhase.Progress) "Publishing…" else "Publish 0.6.0",
                                style = type.labelLarge.copy(color = ConveyColor.OnPrimary),
                            )
                        }
                    }
                    ConveyReversal(item = "Draft #41 — Q4 Roadmap", state = revState) {
                        Text(
                            "Draft #41 — Q4 Roadmap",
                            style = type.bodyLarge.copy(color = ConveyColor.OnSurface),
                        )
                    }
                }
            }
        }

        // 3. Expressive Shapes, ConveyStyle & Hero-of-the-Hill Emphasis
        renderAnimatedGif("demo-expressive-morph", frames = 36, frameDelayMs = 80) { frame ->
            val secondHero = frame in 12..25
            val tileWeight = if (secondHero) ConveyWeight.Primary else ConveyWeight.Heroic
            DemoHeader("ConveyExpressiveShape · ConveyWeight", "Expressive Polygons & Hero-of-the-Hill Demotion")
            TonalStage {
                Column(verticalArrangement = Arrangement.spacedBy(ConveySize.Medium)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(ConveySize.Medium), verticalAlignment = Alignment.CenterVertically) {
                        ConveyExpressiveBadge(label = "9", shapeName = "cookie9Sided", weight = ConveyWeight.Heroic)
                        if (secondHero) {
                            ConveyExpressiveBadge(label = "2", shapeName = "clover4Leaf", weight = ConveyWeight.Heroic)
                        }
                        ConveyExpressiveTile(
                            label = if (secondHero) "Contested" else "Singular Hero",
                            shapeName = "clamShell",
                            subtitle = if (secondHero) "Outline demotes one rung" else "Full Primary role",
                            weight = tileWeight,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(ConveySize.Small)) {
                        for (shapeName in listOf("sunny", "pill", "heart", "burst", "cookie9Sided", "clover4Leaf")) {
                            Box(
                                modifier = Modifier
                                    .size(ConveySize.Component.FabSmall)
                                    .clip(ConveyExpressiveShape.shapeOf(shapeName))
                                    .background(if (secondHero) ConveyColor.SecondaryContainer else ConveyColor.PrimaryContainer),
                            )
                        }
                    }
                }
            }
        }

        // 4. Nine-State Elements (ConveyTone.Mono inversion + Pill shape family)
        renderAnimatedGif(
            name = "demo-elements",
            frames = 36,
            frameDelayMs = 90,
            style = ConveyStyle(tone = ConveyTone.Mono, shape = ConveyShapeSet.Pill),
        ) { frame ->
            val cycleStates = listOf(ConveyState.Rest, ConveyState.Yielding, ConveyState.Settled, ConveyState.Refused)
            val state = cycleStates[(frame / 9) % cycleStates.size]
            val labels = ConveyLabels(
                blocked = "Needs a name",
                yielding = "Saving…",
                settled = "Saved",
                refused = "Name is empty",
                residue = "Removed",
            )
            DemoHeader("ConveyStyle(Mono, Pill) · ConveyState", "Nine-State Elements in Motion")
            TonalStage {
                Column(verticalArrangement = Arrangement.spacedBy(ConveySize.Small)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(ConveySize.Small), verticalAlignment = Alignment.CenterVertically) {
                        ConveyChip(label = { Text(state.name) }, selected = true, state = state, labels = labels, onClick = {})
                        ConveySwitch(checked = frame % 18 >= 9, onCheckedChange = {}, state = state, labels = labels, contentDescription = "Toggle")
                        ConveyStepper(value = 2 + (frame / 9) % 3, onValueChange = {}, state = state, labels = labels, range = 0..5)
                    }
                    ConveyField(value = if (state == ConveyState.Refused) "" else "Azrienoch", onValueChange = {}, label = "Typeface", state = state, labels = labels)
                    ConveyNotice(state = state, labels = labels, actionLabel = "Fix", onAction = {})
                }
            }
        }

        // 5. Master-Detail Archetype
        val pleatState = ConveyPleatState()
        val benchState = ConveyBenchState<String>().apply {
            place(ConveyBenchItem("b1", "Invoice #41", "v1"))
            place(ConveyBenchItem("b2", "PR #74", "v2"))
        }
        val pinsState = ConveyReturnPinState().apply { pin("m2", "Release notes", 0.4f) }
        renderAnimatedGif(
            name = "demo-master-detail",
            frames = 36,
            frameDelayMs = 80,
            onFrame = { f ->
                pleatState.setDepth(
                    "m1",
                    when {
                        f < 10 -> ConveyPleatDepth.Folded
                        f < 22 -> ConveyPleatDepth.Peek
                        else -> ConveyPleatDepth.Full
                    },
                )
            },
        ) {
            val type = conveyExpressiveType(conveyTypeFontFamily(ConveyTypePreset.Regular))
            DemoHeader("ConveyPleat · ConveyBench · ConveyReturnPin", "Master-Detail Without Screen Switching")
            ConveyBench(benchState, itemContent = { item, _ -> Text(item.label, style = type.labelMedium.copy(color = ConveyColor.OnSurface)) })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ConveySize.Small)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ConveySize.Small)) {
                    ConveyPleat(
                        id = "m1",
                        state = pleatState,
                        header = { Text("Invoice #41 — Maya", style = type.titleSmall.copy(color = ConveyColor.OnSurface)) },
                        peek = { Text("Awaiting wire confirmation", style = type.bodySmall.copy(color = ConveyColor.OnSurfaceVariant)) },
                        full = { Text("Unfolded in place — surrounding rows remain visible above and below.", style = type.bodyMedium.copy(color = ConveyColor.OnSurface)) },
                    )
                    ConveyPleat(
                        id = "m2",
                        state = pleatState,
                        header = { Text("Release 0.6.0 notes", style = type.titleSmall.copy(color = ConveyColor.OnSurfaceVariant)) },
                        peek = {},
                        full = {},
                    )
                }
                ConveyReturnPinRail(pinsState, onReturnTo = {})
            }
        }

        // 6. Multi-Step Commitment Archetype
        val ledgerState = ConveyLedgerState(
            listOf(
                ConveyLedgerEntry("sub", "Subtotal", "\$400"),
                ConveyLedgerEntry("ship", "2-Day Delivery", "\$50"),
                ConveyLedgerEntry("tot", "Total", "\$450", emphasized = true),
            ),
        )
        val cpState = ConveyCheckpointState(initialOpenId = "pay")
        val stagingState = ConveyStagingState(
            listOf(
                ConveyStagingItem("a", "API Service", "a", ready = true),
                ConveyStagingItem("b", "Worker", "b", ready = false, blockedReason = "Missing secret"),
            ),
        )
        val sealState = ConveySealState()
        val sendAct = Act.send("pay", SubjectId("inv.41"), to = ElementId("bank"))
        renderAnimatedGif(
            name = "demo-commitment",
            frames = 36,
            frameDelayMs = 80,
            onFrame = { f ->
                if (f == 12) {
                    ledgerState.put(ConveyLedgerEntry("ship", "Overnight", "\$85"))
                    ledgerState.put(ConveyLedgerEntry("tot", "Total", "\$485", emphasized = true))
                }
                if (f == 0) {
                    ledgerState.put(ConveyLedgerEntry("ship", "2-Day Delivery", "\$50"))
                    ledgerState.put(ConveyLedgerEntry("tot", "Total", "\$450", emphasized = true))
                }
                sealState.updateProgress(((f - 16).coerceIn(0, 16)) / 16f)
            },
        ) {
            DemoHeader("ConveyLedger · ConveyCheckpoint · ConveyStaging · ConveySeal", "Multi-Step Commitment")
            ConveyLedger(ledgerState)
            ConveyCheckpoint(
                stage = ConveyCheckpointStage("addr", "Destination", satisfied = true, committedSummary = "Portland, OR"),
                state = cpState,
            ) {}
            ConveyStaging(stagingState, onResolveHeld = {})
            ConveySeal(act = sendAct, label = "Hold to Commit", state = sealState, onSeal = {})
        }

        // 7. Exploration / Comparison Archetype
        val axes = listOf(
            ConveyTradeoffAxis<String>("price", "Price") { 0.8f },
            ConveyTradeoffAxis<String>("speed", "Speed") { 0.9f },
            ConveyTradeoffAxis<String>("rating", "Rating") { 0.7f },
        )
        val tradeoffState = ConveyTradeoffState(axes)
        val shortlistState = ConveyShortlistState<String>().apply {
            add(ConveyShortlistItem("a", "Plan A", "a"))
            add(ConveyShortlistItem("b", "Plan B", "b"))
        }
        val lensState = ConveyLensState()
        renderAnimatedGif(
            name = "demo-exploration",
            frames = 36,
            frameDelayMs = 80,
            onFrame = { f ->
                tradeoffState.setWeight("speed", if (f in 10..26) 3f else 1f)
                tradeoffState.setWeight("price", if (f >= 22) 2f else 1f)
                if (f == 14) shortlistState.knockOut("b")
                if (f == 28) shortlistState.restoreGhost("b")
                lensState.focus(when { f < 12 -> "Price"; f < 24 -> "Speed"; else -> "Rating" })
            },
        ) {
            DemoHeader("ConveyTradeoff · ConveyDelta · ConveyShortlist · ConveyLens", "Exploration & Comparison")
            ConveyTradeoff(tradeoffState)
            Row(horizontalArrangement = Arrangement.spacedBy(ConveySize.Small)) {
                ConveyDeltaReadout(candidate = 160f, baseline = 200f, prefix = "\$")
                ConveyDeltaReadout(candidate = 42f, baseline = 30f, suffix = " min")
            }
            ConveyShortlist(shortlistState)
            ConveyLensBar(listOf("Price", "Speed", "Rating"), lensState)
            ConveyHorizonLine(belowCount = 42, state = ConveyHorizonLineState())
        }

        // 8. Authoring / Composition Archetype
        val strataState = ConveyStrataState(ConveyStratum("r1", "Initial", "Draft v1")).apply {
            commitRevision(ConveyStratum("r2", "Revised", "Refined prose in place."))
        }
        val marginState = ConveyMarginState()
        val fidelityState = ConveyFidelityState(initial = 1f)
        val scopeState = ConveyScopeState(initialFocusedId = "p1")
        renderAnimatedGif(
            name = "demo-authoring",
            frames = 36,
            frameDelayMs = 80,
            onFrame = { f ->
                if (f == 8 && !strataState.fanned) strataState.toggleFan()
                if (f == 24 && strataState.fanned) strataState.toggleFan()
                if (f == 12 && !marginState.isOpen("p1")) marginState.toggle("p1")
                if (f == 28 && marginState.isOpen("p1")) marginState.toggle("p1")
                fidelityState.adjustTo(if (f in 16..30) 0f else 1f)
            },
        ) {
            val type = conveyExpressiveType(conveyTypeFontFamily(ConveyTypePreset.Regular))
            val mono = conveyExpressiveType(conveyTypeFontFamily(ConveyTypePreset.Mono))
            DemoHeader("ConveyStrata · ConveyMargin · ConveyFidelity · ConveyScope", "Authoring & Composition")
            ConveyScopeBlock("intro", landmark = "§1 Introduction (landmark)", state = scopeState) {}
            ConveyMargin(
                blockId = "p1",
                notes = listOf(ConveyMarginNote("n1", "Az", "Parts vertically in place — zero yellow highlight soup.")),
                state = marginState,
            ) {
                ConveyStrata(strataState, content = { layer -> Text(layer.value, style = type.bodyMedium.copy(color = ConveyColor.OnSurface)) })
            }
            ConveyFidelity(
                state = fidelityState,
                raw = { Text("## Raw markdown source peeked in place", style = mono.bodyMedium.copy(color = ConveyColor.Primary)) },
                rendered = { Text("Rendered heading", style = type.titleMedium.copy(color = ConveyColor.OnSurface)) },
            )
        }

        // 9. Substrates & Spatial Layout: TopographicalLayout + BatonDock
        val batonState = ConveyBatonState()
        renderAnimatedGif(
            name = "demo-substrates",
            frames = 36,
            frameDelayMs = 80,
            onFrame = { f ->
                if (f == 4) {
                    batonState.start(id = "job1", originKey = "build", label = "Uploading build")
                    batonState.handoff("job1")
                    batonState.finishHandoff("job1")
                }
                if (f == 16) batonState.progress("job1", 0.65f)
                if (f == 26) batonState.complete("job1", detail = "Uploaded 0.6.0")
            },
        ) {
            val type = conveyExpressiveType(conveyTypeFontFamily(ConveyTypePreset.Regular))
            DemoHeader("ConveyTopographicalLayout · ConveyBatonDock", "Spatial Typography & Async Handoff")
            TonalStage {
                Column(verticalArrangement = Arrangement.spacedBy(ConveySize.Medium)) {
                    ConveyTopographicalLayout(
                        text = "The leaves fell to the ground",
                        style = type.titleMedium.copy(color = ConveyColor.OnSurface),
                    )
                    ConveyTopographicalLayout(
                        text = "The balloon rose into the sky",
                        style = type.titleMedium.copy(color = ConveyColor.Primary),
                    )
                }
            }
            ConveyBatonDock(state = batonState)
        }
    }
}
