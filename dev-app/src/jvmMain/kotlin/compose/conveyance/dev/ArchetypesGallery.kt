package compose.conveyance.dev

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hereliesaz.conveyance.SubjectId
import com.hereliesaz.conveyance.Verb
import compose.conveyance.foundation.ConveyBatonDock
import compose.conveyance.foundation.ConveyBatonHost
import compose.conveyance.foundation.ConveyBench
import compose.conveyance.foundation.ConveyBenchItem
import compose.conveyance.foundation.ConveyBurnEdge
import compose.conveyance.foundation.ConveyBurnItem
import compose.conveyance.foundation.ConveyChemistryHost
import compose.conveyance.foundation.ConveyFacetSpec
import compose.conveyance.foundation.ConveyPleat
import compose.conveyance.foundation.ConveyPosture
import compose.conveyance.foundation.ConveyProse
import compose.conveyance.foundation.ConveyProseToken
import compose.conveyance.foundation.ConveyReaction
import compose.conveyance.foundation.ConveyReturnPinRail
import compose.conveyance.foundation.ConveySieve
import compose.conveyance.foundation.ConveySweep
import compose.conveyance.foundation.ConveyThreadLink
import compose.conveyance.foundation.ConveyTugHost
import compose.conveyance.foundation.ConveyValence
import compose.conveyance.foundation.conveyDependent
import compose.conveyance.foundation.conveyOrigin
import compose.conveyance.foundation.conveyReagent
import compose.conveyance.foundation.conveySweepRowPadding
import compose.conveyance.foundation.conveyThreadItem
import compose.conveyance.foundation.conveyTugSource
import compose.conveyance.foundation.rememberConveyBatonState
import compose.conveyance.foundation.rememberConveyBenchState
import compose.conveyance.foundation.rememberConveyBurnState
import compose.conveyance.foundation.rememberConveyChemistryState
import compose.conveyance.foundation.rememberConveyPleatState
import compose.conveyance.foundation.rememberConveyReturnPinState
import compose.conveyance.foundation.rememberConveySieveState
import compose.conveyance.foundation.rememberConveySweepState
import compose.conveyance.foundation.rememberConveyThreadState
import compose.conveyance.foundation.rememberConveyTugState
import compose.conveyance.rememberConveyHabitState
import compose.conveyance.tokens.ConveyColor

private data class DemoWorkItem(
    val id: String,
    val title: String,
    val summary: String,
    val open: Boolean,
    val urgent: Boolean,
)

/**
 * Interactive playground combining the Master-Detail archetype (Pleat, Bench, Thread, Sweep,
 * ReturnPin) with the cross-archetype substrates (Baton, Tug, Sieve, Chemistry, Habit, Prose,
 * Nucleation, Burn) in one playable surface.
 */
@Composable
fun ArchetypesGallery() {
    val allItems = remember {
        listOf(
            DemoWorkItem("i1", "Invoice #41 — Maya", "Awaiting wire confirmation (\$450)", open = true, urgent = true),
            DemoWorkItem("i2", "PR #72 — Environment setup", "Adds .agents/environment.json", open = true, urgent = false),
            DemoWorkItem("i3", "Release 0.6.0 notes", "Draft changelog ready for review", open = false, urgent = false),
        )
    }
    val links = remember {
        listOf(
            ConveyThreadLink("i1", "i2", "blocks"),
            ConveyThreadLink("i2", "i3", "relates"),
        )
    }

    val sweepState = rememberConveySweepState(ConveyPosture.Deep)
    val pleatState = rememberConveyPleatState()
    val benchState = rememberConveyBenchState<DemoWorkItem>(capacity = 2)
    val threadState = rememberConveyThreadState(links)
    val tugState = rememberConveyTugState().also { it.importThreadLinks(links) { id -> id } }
    val pinState = rememberConveyReturnPinState()
    val batonState = rememberConveyBatonState(handoffAfterMillis = 800L)
    val burnState = rememberConveyBurnState<DemoWorkItem>(coldAfterMillis = 1000L)
    val habitState = rememberConveyHabitState("demo.disposition", "Keep")

    val facets = remember {
        listOf(
            ConveyFacetSpec<DemoWorkItem, String>("open", "Open") { it.open },
            ConveyFacetSpec<DemoWorkItem, String>("closed", "Closed") { !it.open },
            ConveyFacetSpec<DemoWorkItem, String>("urgent", "Urgent") { it.urgent },
        )
    }
    val sieveState = rememberConveySieveState(allItems, facets)

    var proseAmount by remember { mutableFloatStateOf(450f) }
    var proseRecipient by remember { mutableIntStateOf(0) }
    var chemistryStatus by remember { mutableStateOf("Drag Photo onto Maya to Send") }
    val chemistryState = rememberConveyChemistryState(
        listOf(
            ConveyReaction("photo", "person", Verb.Send, "Send") { src, tgt ->
                chemistryStatus = "Sent ${src.label} to ${tgt.label}"
            },
        ),
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF1C1C28))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Master-Detail & Substrates Playground",
            color = ConveyColor.OnSurface,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
        )

        // ConveyProse — executable living sentence
        ConveyProse(
            tokens = listOf(
                ConveyProseToken.Action("send", "Send") {
                    batonState.start("exp-${proseAmount.toInt()}", "Send \$${proseAmount.toInt()}", "prose.send")
                },
                ConveyProseToken.Quantity(
                    id = "amt",
                    value = proseAmount,
                    range = 50f..1000f,
                    step = 50f,
                    format = { "\$${it.toInt()}" },
                    onChange = { proseAmount = it },
                ),
                ConveyProseToken.Literal("to"),
                ConveyProseToken.Choice("who", listOf("Maya", "Devon", "Sam"), proseRecipient) {
                    proseRecipient = it
                },
            ),
            modifier = Modifier.conveyOrigin("prose.send"),
        )

        // ConveyBatonHost + ConveyBatonDock
        ConveyBatonHost(state = batonState) {
            ConveyBatonDock(state = batonState)
        }

        // ConveySieve — zero-dead-end faceted filtering
        ConveySieve(state = sieveState)

        // ConveySweep (Nucleation) + ConveyBench + ConveyPleat + ConveyThread + ConveyTug + ReturnPin
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Posture: ${sweepState.posture.name} (tap to shift)",
                color = ConveyColor.Primary,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, ConveyColor.Primary, RoundedCornerShape(8.dp))
                    .clickable { sweepState.toggle(Offset(40f, 40f)) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
            Text(
                text = "Habit default: ${habitState.effectiveDefault}",
                color = ConveyColor.OnSurface,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                    .clickable { habitState.record("Archive") }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
            Text(
                text = "Burn cold",
                color = ConveyColor.OnSurface,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                    .clickable {
                        burnState.runBurn(
                            allItems.map { ConveyBurnItem(it.id, it, it.title, if (it.open) 9500L else 1000L) },
                            nowMillis = 10_000L,
                        )
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }

        ConveyBench(
            state = benchState,
            itemContent = { item, _ ->
                Text(text = item.label, color = ConveyColor.OnSurface, fontSize = 13.sp)
            },
        )

        ConveySweep(state = sweepState) { posture ->
            ConveyTugHost(state = tugState) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(conveySweepRowPadding(posture)),
                    ) {
                        sieveState.filteredItems.forEach { item ->
                            ConveyPleat(
                                id = item.id,
                                state = pleatState,
                                header = { depth ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${item.title} [${depth.name}]",
                                            color = ConveyColor.OnSurface,
                                            fontSize = 14.sp,
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = "Bench",
                                                color = ConveyColor.Primary,
                                                fontSize = 11.sp,
                                                modifier = Modifier.clickable {
                                                    benchState.place(ConveyBenchItem(item.id, item.title, item))
                                                },
                                            )
                                            Text(
                                                text = "Thread",
                                                color = ConveyColor.Primary,
                                                fontSize = 11.sp,
                                                modifier = Modifier.clickable {
                                                    if (threadState.anchorId == item.id) threadState.release() else threadState.gather(item.id)
                                                },
                                            )
                                            Text(
                                                text = "Pin",
                                                color = ConveyColor.Primary,
                                                fontSize = 11.sp,
                                                modifier = Modifier.clickable {
                                                    pinState.pin(item.id, item.title, 0.5f)
                                                },
                                            )
                                        }
                                    }
                                },
                                peek = {
                                    Text(item.summary, color = ConveyColor.OnSurface.copy(alpha = 0.8f), fontSize = 12.sp)
                                },
                                full = {
                                    Text(
                                        "${item.summary} — full inline view in place.",
                                        color = ConveyColor.OnSurface,
                                        fontSize = 13.sp,
                                    )
                                },
                                modifier = Modifier
                                    .conveyThreadItem(threadState, item.id)
                                    .conveyTugSource(tugState, item.id)
                                    .conveyDependent(tugState, item.id, of = "i1", label = item.title),
                            )
                        }
                    }

                    ConveyReturnPinRail(
                        state = pinState,
                        onReturnTo = { pin ->
                            pleatState.setDepth(pin.id, compose.conveyance.foundation.ConveyPleatDepth.Full)
                            pinState.flatten(pin.id)
                        },
                    )
                }
            }
        }

        // ConveyChemistry — drag Photo onto Maya
        ConveyChemistryHost(state = chemistryState) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .conveyReagent(chemistryState, ConveyValence(SubjectId("p1"), "photo", "Sunset"))
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF2B2B3C))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text("Photo: Sunset", color = ConveyColor.OnSurface, fontSize = 13.sp)
                }
                Box(
                    modifier = Modifier
                        .conveyReagent(chemistryState, ConveyValence(SubjectId("u1"), "person", "Maya"))
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF2B2B3C))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text("Person: Maya", color = ConveyColor.OnSurface, fontSize = 13.sp)
                }
                Text(chemistryStatus, color = ConveyColor.OnSurface.copy(alpha = 0.75f), fontSize = 12.sp)
            }
        }

        // ConveyBurnEdge — reversible compost strip
        ConveyBurnEdge(
            state = burnState,
            onRestore = { /* restored */ },
        )
    }
}
