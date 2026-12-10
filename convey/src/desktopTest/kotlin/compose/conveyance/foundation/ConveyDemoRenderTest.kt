package compose.conveyance.foundation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import compose.conveyance.ConveyKineticSentence
import compose.conveyance.ConveyKineticText
import compose.conveyance.ConveyLife
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveySvoScene
import compose.conveyance.ConveySystem
import compose.conveyance.ConveyWeight
import compose.conveyance.tokens.ConveyColor
import compose.conveyance.tokens.ConveyExpressiveShape
import compose.conveyance.tokens.ConveyTypeAxis
import compose.conveyance.tokens.ConveyTypeVariation
import compose.conveyance.tokens.conveyTypeFontFamily
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Renders animated GIF demos of the entire Convey library into `docs/demos/` using Convey's
 * own visual design language (`ConveyColor` dark tonal palette, Azrienoch variable font,
 * `ConveyMotionPolicy.Full`).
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
        height: Int = 400,
        frames: Int = 36,
        frameDelayMs: Int = 70,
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
                    ConveySystem(motionPolicy = ConveyMotionPolicy.Full) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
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
    private fun DemoHeader(title: String, subtitle: String) {
        val azrienoch = conveyTypeFontFamily(ConveyTypeVariation(weight = 600f, width = 100f))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = TextStyle(
                    color = ConveyColor.Primary,
                    fontSize = 20.sp,
                    fontFamily = azrienoch,
                ),
            )
            Text(
                text = subtitle,
                style = TextStyle(
                    color = ConveyColor.OnSurfaceVariant,
                    fontSize = 12.sp,
                ),
            )
        }
    }

    @Test
    fun renderAllAnimatedDemos() {
        // 1. Kinetic Typography & Azrienoch
        renderAnimatedGif("demo-kinetic-type", frames = 36, frameDelayMs = 70) { frame ->
            val phase = frame / 35f
            val wght = 200f + 700f * kotlin.math.sin(phase * kotlin.math.PI).toFloat()
            val az = conveyTypeFontFamily(ConveyTypeVariation(weight = wght, width = 100f))
            DemoHeader("Kinetic Typography & Azrienoch", "Variable axes · ConveyKineticText · ConveyKineticSentence · ConveySvoScene")
            Text(
                text = "Azrienoch",
                style = TextStyle(color = ConveyColor.OnSurface, fontSize = 36.sp, fontFamily = az),
            )
            ConveyKineticText(
                text = "CONVEY",
                idle = ConveyLife.Wobble(period = 2400L),
                triggerKey = frame / 18,
                style = TextStyle(color = ConveyColor.Primary, fontSize = 28.sp),
            )
            ConveyKineticSentence(
                text = "The cheetah sprints and pounces",
                style = TextStyle(color = ConveyColor.OnSurface, fontSize = 18.sp),
            )
            ConveySvoScene(
                sentence = "The cheetah hunts the gazelle",
                style = TextStyle(color = ConveyColor.Tertiary, fontSize = 18.sp),
                sceneWidth = 220.dp,
            )
        }

        // 2. Core Acts: Offer, Yield, Reversal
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
            val offerPhase = when {
                frame < 10 -> ConveyOfferPhase.Invite
                frame < 24 -> ConveyOfferPhase.Progress
                else -> ConveyOfferPhase.Success
            }
            val offerState = if (offerPhase == ConveyOfferPhase.Progress) ConveyState.Yielding else ConveyState.Rest
            DemoHeader("Core Acts · Offer, Yield & Reversal", "In-place deformation under load + reversible residue instead of dialogs")
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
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
                        color = ConveyColor.OnPrimaryContainer,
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
                        color = ConveyColor.OnPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            ConveyReversal(
                item = "Draft #41 — Q4 Roadmap",
                state = revState,
            ) {
                Text("Draft #41 — Q4 Roadmap (collapses to in-place residue)", color = ConveyColor.OnSurface)
            }
        }

        // 3. Expressive Shapes, Morph & Emphasis
        renderAnimatedGif("demo-expressive-morph", frames = 36, frameDelayMs = 80) { frame ->
            val secondHero = frame in 12..25
            val tileWeight = if (secondHero) ConveyWeight.Primary else ConveyWeight.Heroic
            DemoHeader("Expressive Shapes & Emphasis", "Hero-of-the-Hill demotion · ConveyExpressiveBadge · ConveyExpressiveTile")
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                ConveyExpressiveBadge(
                    label = "9",
                    shapeName = "cookie9Sided",
                    weight = ConveyWeight.Heroic,
                )
                if (secondHero) {
                    ConveyExpressiveBadge(
                        label = "2",
                        shapeName = "clover4Leaf",
                        weight = ConveyWeight.Heroic,
                    )
                }
                ConveyExpressiveTile(
                    label = if (secondHero) "Contested" else "Singular Hero",
                    shapeName = "clamShell",
                    subtitle = if (secondHero) "Outline demotes one rung" else "Full Primary emphasis role",
                    weight = tileWeight,
                )
            }
        }

        // 4. Nine-State Elements
        renderAnimatedGif("demo-elements", frames = 36, frameDelayMs = 90) { frame ->
            val cycleStates = listOf(ConveyState.Rest, ConveyState.Yielding, ConveyState.Settled, ConveyState.Refused)
            val state = cycleStates[(frame / 9) % cycleStates.size]
            val labels = ConveyLabels(
                blocked = "Needs a name",
                yielding = "Saving…",
                settled = "Saved",
                refused = "Name is empty",
                residue = "Removed",
            )
            DemoHeader("Nine-State Elements", "ConveyChip · ConveySwitch · ConveyStepper · ConveyField · ConveyNotice")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                ConveyChip(label = { Text(state.name) }, selected = true, state = state, labels = labels, onClick = {})
                ConveySwitch(checked = frame % 18 >= 9, onCheckedChange = {}, state = state, labels = labels, contentDescription = "Toggle")
                ConveyStepper(value = 2 + (frame / 9) % 3, onValueChange = {}, state = state, labels = labels, range = 0..5)
            }
            ConveyField(value = if (state == ConveyState.Refused) "" else "Azrienoch", onValueChange = {}, label = "Typeface", state = state, labels = labels)
            ConveyNotice(state = state, labels = labels, actionLabel = "Fix", onAction = {})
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
                val depth = when {
                    f < 10 -> ConveyPleatDepth.Folded
                    f < 22 -> ConveyPleatDepth.Peek
                    else -> ConveyPleatDepth.Full
                }
                pleatState.setDepth("m1", depth)
            },
        ) {
            DemoHeader("Master-Detail Archetype", "ConveyPleat (Folded → Peek → Full) · ConveyBench · ConveyReturnPin")
            ConveyBench(benchState, itemContent = { item, _ -> Text(item.label, fontSize = 13.sp, color = ConveyColor.OnSurface) })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ConveyPleat(
                        id = "m1",
                        state = pleatState,
                        header = { Text("Invoice #41 — Maya", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = ConveyColor.OnSurface) },
                        peek = { Text("Awaiting wire confirmation", fontSize = 12.sp, color = ConveyColor.OnSurfaceVariant) },
                        full = { Text("Unfolded in place — surrounding rows remain visible above and below.", fontSize = 13.sp, color = ConveyColor.OnSurface) },
                    )
                    ConveyPleat(
                        id = "m2",
                        state = pleatState,
                        header = { Text("Release 0.6.0 notes", fontSize = 14.sp, color = ConveyColor.OnSurfaceVariant) },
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
                if (f == 12) ledgerState.put(ConveyLedgerEntry("ship", "Overnight", "\$85"))
                if (f == 12) ledgerState.put(ConveyLedgerEntry("tot", "Total", "\$485", emphasized = true))
                if (f == 0) {
                    ledgerState.put(ConveyLedgerEntry("ship", "2-Day Delivery", "\$50"))
                    ledgerState.put(ConveyLedgerEntry("tot", "Total", "\$450", emphasized = true))
                }
                val prog = ((f - 16).coerceIn(0, 16)) / 16f
                sealState.updateProgress(prog)
            },
        ) {
            DemoHeader("Multi-Step Commitment", "ConveyLedger · ConveyCheckpoint · ConveyStaging · ConveySeal")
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
            DemoHeader("Exploration & Comparison", "ConveyTradeoff · ConveyDeltaReadout · ConveyShortlist · ConveyLensBar")
            ConveyTradeoff(tradeoffState)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            DemoHeader("Authoring & Composition", "ConveyStrata · ConveyMargin · ConveyFidelity · ConveyScope")
            ConveyScopeBlock("intro", landmark = "§1 Introduction (landmark)", state = scopeState) {}
            ConveyMargin(
                blockId = "p1",
                notes = listOf(ConveyMarginNote("n1", "Az", "Parts vertically in place — zero yellow highlight soup.")),
                state = marginState,
            ) {
                ConveyStrata(strataState, content = { layer -> Text(layer.value, fontSize = 14.sp, color = ConveyColor.OnSurface) })
            }
            ConveyFidelity(
                state = fidelityState,
                raw = { Text("## Raw markdown source peeked in place", fontSize = 13.sp, color = ConveyColor.Primary) },
                rendered = { Text("Rendered heading", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ConveyColor.OnSurface) },
            )
        }

        // 9. Substrates: Topographical Layout & Baton Dock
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
            DemoHeader("Substrates & Spatial Layout", "ConveyTopographicalLayout · ConveyBatonDock (async handoff)")
            ConveyTopographicalLayout(
                text = "The leaves fell to the ground",
                style = TextStyle(color = ConveyColor.OnSurface, fontSize = 18.sp),
            )
            ConveyTopographicalLayout(
                text = "The balloon rose into the sky",
                style = TextStyle(color = ConveyColor.Primary, fontSize = 18.sp),
            )
            ConveyBatonDock(state = batonState)
        }
    }
}
