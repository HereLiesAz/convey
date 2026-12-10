package compose.conveyance.foundation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveySystem
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Renders real Compose Desktop snapshots of the four UI archetypes into `docs/demos/` for README.md.
 */
class ConveyDemoRenderTest {

    private val outDir = File("../docs/demos")

    private fun renderPng(name: String, width: Int = 720, height: Int = 420, content: @Composable () -> Unit) {
        outDir.mkdirs()
        val scene = ImageComposeScene(width = width, height = height) {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF14141C),
                    contentColor = Color(0xFFF2F2F7),
                ) {
                    ConveySystem(motionPolicy = ConveyMotionPolicy.Rest) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            content()
                        }
                    }
                }
            }
        }
        try {
            val image = scene.render(0L)
            val bytes = image.encodeToData(EncodedImageFormat.PNG)?.bytes
                ?: error("Failed to encode $name.png")
            val file = File(outDir, "$name.png")
            file.writeBytes(bytes)
            assertTrue(file.length() > 1000L, "$name.png should be non-empty")
        } finally {
            scene.close()
        }
    }

    @Test
    fun renderAllFourArchetypeDemos() {
        // 1. Master-Detail / Triage-and-Work
        renderPng("archetype-master-detail") {
            val pleat = ConveyPleatState().apply { setDepth("m1", ConveyPleatDepth.Full) }
            val bench = ConveyBenchState<String>().apply {
                place(ConveyBenchItem("b1", "Invoice #41", "v1"))
                place(ConveyBenchItem("b2", "PR #73", "v2"))
            }
            val pins = ConveyReturnPinState().apply { pin("m2", "Release notes", 0.4f) }
            Text("Master-Detail Archetype · Pleat + Bench + ReturnPin", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            ConveyBench(bench, itemContent = { item, _ -> Text(item.label, fontSize = 13.sp) })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ConveyPleat(
                        id = "m1",
                        state = pleat,
                        header = { Text("Invoice #41 — Maya [Full]", fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                        peek = { Text("Awaiting wire confirmation") },
                        full = { Text("Unfolded in place — surrounding rows stay visible above and below.", fontSize = 13.sp) },
                    )
                    ConveyPleat(
                        id = "m2",
                        state = pleat,
                        header = { Text("Release 0.6.0 notes [Folded]", fontSize = 14.sp) },
                        peek = {},
                        full = {},
                    )
                }
                ConveyReturnPinRail(pins, onReturnTo = {})
            }
        }

        // 2. Multi-Step Commitment
        renderPng("archetype-commitment") {
            val ledger = ConveyLedgerState(
                listOf(
                    ConveyLedgerEntry("sub", "Subtotal", "\$400"),
                    ConveyLedgerEntry("ship", "2-Day Delivery", "\$50"),
                    ConveyLedgerEntry("tot", "Total", "\$450", emphasized = true),
                ),
            )
            val cp = ConveyCheckpointState(initialOpenId = "pay")
            val staging = ConveyStagingState(
                listOf(
                    ConveyStagingItem("a", "API Service", "a", ready = true),
                    ConveyStagingItem("b", "Worker", "b", ready = false, blockedReason = "Missing secret"),
                ),
            )
            val sendAct = Act.send("pay", SubjectId("inv.41"), to = ElementId("bank"))
            Text("Multi-Step Commitment · Ledger + Checkpoint + Staging + Seal", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            ConveyLedger(ledger)
            ConveyCheckpoint(
                stage = ConveyCheckpointStage("addr", "Destination", satisfied = true, committedSummary = "Portland, OR"),
                state = cp,
            ) {}
            ConveyStaging(staging, onResolveHeld = {})
            ConveySeal(act = sendAct, label = "Commit Ready (1)", state = ConveySealState(), onSeal = {})
        }

        // 3. Exploration / Comparison / Discovery
        renderPng("archetype-exploration") {
            val axes = listOf(
                ConveyTradeoffAxis<String>("price", "Price") { 0.8f },
                ConveyTradeoffAxis<String>("speed", "Speed") { 0.9f },
                ConveyTradeoffAxis<String>("rating", "Rating") { 0.7f },
            )
            val tradeoff = ConveyTradeoffState(axes).apply { setWeight("speed", 3f) }
            val shortlist = ConveyShortlistState<String>().apply {
                add(ConveyShortlistItem("a", "Plan A", "a"))
                add(ConveyShortlistItem("b", "Plan B", "b"))
                knockOut("b")
            }
            val lens = ConveyLensState().apply { focus("Speed") }
            Text("Exploration / Comparison · Tradeoff + Delta + Shortlist + Lens + Horizon", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            ConveyTradeoff(tradeoff)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ConveyDeltaReadout(candidate = 160f, baseline = 200f, prefix = "\$")
                ConveyDeltaReadout(candidate = 42f, baseline = 30f, suffix = " min")
            }
            ConveyShortlist(shortlist)
            ConveyLensBar(listOf("Price", "Speed", "Rating"), lens)
            ConveyHorizonLine(belowCount = 42, state = ConveyHorizonLineState())
        }

        // 4. Authoring / Editing / Composition
        renderPng("archetype-authoring") {
            val strata = ConveyStrataState(ConveyStratum("r1", "Initial", "Draft v1")).apply {
                commitRevision(ConveyStratum("r2", "Revised", "Refined prose in place."))
                toggleFan()
            }
            val margin = ConveyMarginState().apply { toggle("p1") }
            val scope = ConveyScopeState(initialFocusedId = "p1")
            Text("Authoring / Composition · Strata + Margin + Fidelity + Scope", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            ConveyScopeBlock("intro", landmark = "§1 Introduction (landmark)", state = scope) {}
            ConveyMargin(
                blockId = "p1",
                notes = listOf(ConveyMarginNote("n1", "Az", "Parts vertically in place — zero yellow highlight soup.")),
                state = margin,
            ) {
                ConveyStrata(strata, content = { layer -> Text(layer.value, fontSize = 14.sp) })
            }
            ConveyFidelity(
                state = ConveyFidelityState(initial = 0f),
                raw = { Text("## Raw markdown source peeked in place", fontSize = 13.sp) },
                rendered = { Text("Rendered heading", fontSize = 16.sp) },
            )
        }
    }
}
