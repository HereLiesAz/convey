package compose.conveyance.devapp

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import compose.conveyance.ConveyKineticSentence
import compose.conveyance.ConveySvoScene
import compose.conveyance.ConveySystem
import compose.conveyance.ConveyWeight
import compose.conveyance.dev.ArchetypesGallery
import compose.conveyance.dev.CommissionScreen
import compose.conveyance.dev.ElementGallery
import compose.conveyance.dev.FileCommissionStore
import compose.conveyance.dev.InventionsGallery
import compose.conveyance.dev.MenuGallery
import compose.conveyance.dev.ScrubGallery
import compose.conveyance.dev.ShapesGallery
import compose.conveyance.dev.WorkGallery
import compose.conveyance.foundation.ConveyBody
import compose.conveyance.foundation.ConveyBodyLine
import compose.conveyance.foundation.ConveyBodyRole
import compose.conveyance.foundation.ConveyExpressiveBadge
import compose.conveyance.foundation.ConveyExpressiveCompoundBadge
import compose.conveyance.foundation.ConveyExpressiveOffer
import compose.conveyance.foundation.ConveyExpressiveTile
import compose.conveyance.foundation.ConveyOfferPhase
import compose.conveyance.foundation.ConveyTopographicalLayout
import compose.conveyance.tokens.ConveyColor
import compose.conveyance.tokens.ConveyExpressiveShape
import compose.conveyance.tokens.ConveyTypePreset
import compose.conveyance.tokens.conveyTypeFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * `./gradlew :android-dev-app:installDebug`, then the `:hotswap` tool (see its README) redefines
 * changed classes on this already-running process over JDWP and broadcasts [RELOAD_ACTION] to
 * force a full recomposition -- the on-device counterpart to `:dev-app:hotRunJvm`'s desktop Hot
 * Reload. Unlike JetBrains' Compose Hot Reload, this is not built into any tooling; it's this
 * repo's own mechanism, since Compose Hot Reload is explicitly desktop-only.
 */
const val RELOAD_ACTION = "compose.conveyance.devapp.RELOAD"

/** Held by the shell uid (so `adb shell am broadcast` is accepted) and not by ordinary apps. */
private const val RELOAD_SENDER_PERMISSION = "android.permission.DUMP"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var generation by remember { mutableIntStateOf(0) }
            val context = LocalContext.current
            // `adb shell am broadcast` runs as the shell uid, which a RECEIVER_NOT_EXPORTED
            // receiver rejects, so this one is exported. It is registered only in a debuggable
            // build, and only accepts senders holding android.permission.DUMP, which the shell uid
            // has and an ordinary app does not normally hold (its protection level is
            // signature|privileged|development).
            DisposableEffect(context) {
                val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
                if (!debuggable) return@DisposableEffect onDispose { }
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        generation++
                    }
                }
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    IntentFilter(RELOAD_ACTION),
                    RELOAD_SENDER_PERMISSION,
                    null,
                    ContextCompat.RECEIVER_EXPORTED,
                )
                onDispose { context.unregisterReceiver(receiver) }
            }

            // `key(generation)` forces Compose to throw away and re-run this whole subtree
            // (rather than merely recompose it) whenever a redefinition lands -- redefined method
            // bodies only take effect for *new* stack frames, so anything already-composed with
            // the old code needs to be freshly invoked to actually run the new bodies.
            key(generation) {
                ConveySystem {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF14141C))
                            .verticalScroll(rememberScrollState())
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(32.dp),
                    ) {
                        CommissionScreen(remember { FileCommissionStore(filesDir.resolve("commission")) })
                        ElementGallery()
                        ScrubGallery()
                        ShapesGallery()
                        MenuGallery()
                        InventionsGallery()
                        ArchetypesGallery()
                        WorkGallery()
                        Text(
                            text = "Azrienoch",
                            style = TextStyle(
                                color = ConveyColor.OnSurface,
                                fontSize = 40.sp,
                                fontFamily = conveyTypeFontFamily(ConveyTypePreset.Bold),
                            ),
                        )
                        ConveyKineticSentence(
                            text = "The cheetah sprints and pounces",
                            style = TextStyle(color = ConveyColor.OnSurface, fontSize = 26.sp),
                        )
                        ConveySvoScene(
                            sentence = "The cheetah hunts the gazelle",
                            style = TextStyle(color = ConveyColor.OnSurface, fontSize = 22.sp),
                            sceneWidth = 140.dp,
                        )
                        ConveyTopographicalLayout(
                            text = "The leaves fell to the ground",
                            style = TextStyle(color = ConveyColor.OnSurface, fontSize = 18.sp),
                        )
                        ConveyBody(
                            lines = listOf(
                                ConveyBodyLine(
                                    "The cheetah sprints across the plain, chasing the fleeing gazelle with relentless speed.",
                                    ConveyBodyRole.Paragraph,
                                ),
                                ConveyBodyLine(
                                    "Speed and grace are not opposites; they are the same motion, seen from two directions.",
                                    ConveyBodyRole.Quote,
                                ),
                            ),
                            modifier = Modifier.fillMaxWidth().height(220.dp),
                            color = ConveyColor.OnSurface,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            for (name in listOf("cookie9Sided", "sunny", "pill", "heart")) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(ConveyExpressiveShape.shapeOf(name))
                                        .background(ConveyColor.PrimaryContainer),
                                )
                            }
                        }
                        Text(
                            text = "The expressive composable gamut -- badge, compound badge, tile, morphing offer",
                            style = TextStyle(color = ConveyColor.OnSurfaceVariant, fontSize = 14.sp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                            ConveyExpressiveBadge(label = "9", shapeName = "cookie9Sided", weight = ConveyWeight.Primary)
                            ConveyExpressiveCompoundBadge(label = "!", shapeName = "sunny", weight = ConveyWeight.Hero)
                            ConveyExpressiveTile(label = "Shipment", shapeName = "clamShell", subtitle = "Out for delivery", weight = ConveyWeight.Secondary)
                            val offerScope = rememberCoroutineScope()
                            var offerPhase by remember { mutableStateOf(ConveyOfferPhase.Invite) }
                            ConveyExpressiveOffer(
                                purpose = "Demonstrate a morphing offer",
                                phase = offerPhase,
                                onInvoke = {
                                    offerScope.launch {
                                        offerPhase = ConveyOfferPhase.Progress
                                        delay(1200)
                                        offerPhase = ConveyOfferPhase.Success
                                        delay(1200)
                                        offerPhase = ConveyOfferPhase.Invite
                                    }
                                },
                                weight = ConveyWeight.Primary,
                                modifier = Modifier.size(64.dp),
                            ) { phase ->
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = when (phase) {
                                            ConveyOfferPhase.Invite -> "Go"
                                            ConveyOfferPhase.Progress -> "..."
                                            ConveyOfferPhase.Success -> "✓"
                                            ConveyOfferPhase.Failure -> "!"
                                            ConveyOfferPhase.Interrupted -> "x"
                                        },
                                        color = ConveyColor.OnPrimaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
