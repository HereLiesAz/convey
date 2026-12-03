package compose.conveyance.tokens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import compose.conveyance.ConveyWeight

/**
 * Semantic color system for the Conveyance design system.
 *
 * The Manifesto says: "Dynamic color implicitly prioritizes. Primary/secondary/tertiary
 * contrast implicitly prioritizes actions without literal arrows."
 *
 * This is the implementation. Every color has a ROLE, not a value.
 * You do not pick colors because they are beautiful. You pick them because they
 * communicate a position in the hierarchy.
 *
 * The role system:
 *
 * PRIMARY - the lead interactive role on the surface: "what to do next." It carries the surface's
 *   [ConveyWeight.Heroic] element, which is singular, so it is rare by construction.
 *
 * SECONDARY - supporting interactive role. Available but not insistent: "you could also do this."
 *
 * TERTIARY - accent and emphasis. Not a third primary: the emotional color, for hero moments,
 *   delight states and key achievements. It earns its effect by being rare.
 *
 * Container colors (PrimaryContainer, etc.) are for lower-emphasis surfaces that are associated
 * with the role: not the action itself, but its context.
 *
 * Color follows emphasis, not the other way round: [containerFor] and [contentFor] map a
 * [ConveyWeight] onto these roles, and should be given the weight the outline *resolved* (see
 * [ConveyWeightClaim.resolved]) so a demoted element looks demoted.
 *
 * This class is intentionally not a CompositionLocal default.
 * Compose's MaterialTheme handles color theming. [ConveyColor] is a REFERENCE PALETTE —
 * a semantic vocabulary you implement in your product's actual color scheme.
 * Match your brand colors to these roles, not to arbitrary hex values.
 *
 * The values below are the Material Design 3 baseline dark color scheme (tonal palettes generated
 * from seed color `#6750A4`), checked against the androidx `ColorDarkTokens`/`PaletteTokens`
 * constants: dark surface is Neutral 6 (`#141218`), the surface containers are the published
 * Neutral 10/12/17/22 steps rather than values derived here, and on-surface and inverse-surface are
 * Neutral 90. This is deliberate parity with
 * [conveyance-expressive](https://github.com/HereLiesAz/conveyance-expressive)'s own
 * `ExpressiveRole` container colors, one of the Conveyance ecosystem's style systems. `Warning`
 * and `Success` are the exception: M3 has no such roles, so those two families are hand-picked
 * amber and green tones, not derived from the scheme.
 */
object ConveyColor {

    // ── Reference palette (M3 baseline dark scheme, seed #6750A4) ─────────────
    // These are reference values. Your product will override them.
    // The names matter more than the hex codes.

    val Primary = Color(0xFFD0BCFF)
    val OnPrimary = Color(0xFF381E72)
    val PrimaryContainer = Color(0xFF4F378B)
    val OnPrimaryContainer = Color(0xFFEADDFF)
    val PrimaryFixed = Color(0xFFEADDFF)
    val PrimaryFixedDim = Color(0xFFD0BCFF)

    val Secondary = Color(0xFFCCC2DC)
    val OnSecondary = Color(0xFF332D41)
    val SecondaryContainer = Color(0xFF4A4458)
    val OnSecondaryContainer = Color(0xFFE8DEF8)

    val Tertiary = Color(0xFFEFB8C8)
    val OnTertiary = Color(0xFF492532)
    val TertiaryContainer = Color(0xFF633B48)
    val OnTertiaryContainer = Color(0xFFFFD8E4)

    val Error = Color(0xFFF2B8B5)
    val OnError = Color(0xFF601410)
    val ErrorContainer = Color(0xFF8C1D18)
    val OnErrorContainer = Color(0xFFF9DEDC)

    // M3's baseline scheme has no Warning or Success roles. These two families are hand-picked
    // amber and green tones at M3's tonal steps, not derived from the scheme; an app with a brand
    // palette should replace them.
    val Warning = Color(0xFFFFCA85)
    val OnWarning = Color(0xFF4A2F00)
    val WarningContainer = Color(0xFF6B4700)
    val OnWarningContainer = Color(0xFFFFDDB3)

    val Success = Color(0xFFA6D6A6)
    val OnSuccess = Color(0xFF0F3D14)
    val SuccessContainer = Color(0xFF255128)
    val OnSuccessContainer = Color(0xFFC2F0C2)

    val Surface = Color(0xFF141218)
    val SurfaceDim = Color(0xFF141218)
    val SurfaceBright = Color(0xFF3B383E)
    val OnSurface = Color(0xFFE6E0E9)
    val SurfaceVariant = Color(0xFF49454F)
    val OnSurfaceVariant = Color(0xFFCAC4D0)
    val SurfaceContainerLowest = Color(0xFF0F0D13)
    val SurfaceContainerLow = Color(0xFF1D1B20)
    val SurfaceContainer = Color(0xFF211F26)
    val SurfaceContainerHigh = Color(0xFF2B2930)
    val SurfaceContainerHighest = Color(0xFF36343B)

    val Outline = Color(0xFF938F99)
    val OutlineVariant = Color(0xFF49454F)

    val InverseSurface = Color(0xFFE6E0E9)
    val InverseOnSurface = Color(0xFF322F35)
    val InversePrimary = Color(0xFF6750A4)

    val Scrim = Color(0xFF000000)
    val Shadow = Color(0xFF000000)

    // ── Semantic role helpers ──────────────────────────────────────────────────

    /**
     * The container color for an element of the given [ConveyWeight]: Heroic is the solid
     * [Primary], Primary, Secondary and Tertiary take their role's container, and Supporting sits
     * on [SurfaceContainer].
     *
     * Pass the *resolved* weight, not the declared one. This mapping is one product choice, not a
     * rule of the framework; your product will override it.
     */
    fun containerFor(weight: ConveyWeight): Color = when (weight) {
        ConveyWeight.Heroic -> Primary
        ConveyWeight.Primary -> PrimaryContainer
        ConveyWeight.Secondary -> SecondaryContainer
        ConveyWeight.Tertiary -> TertiaryContainer
        ConveyWeight.Supporting -> SurfaceContainer
    }

    /** The color for content on [containerFor]'s container; every pair meets WCAG AA (4.5:1) text contrast. */
    fun contentFor(weight: ConveyWeight): Color = when (weight) {
        ConveyWeight.Heroic -> OnPrimary
        ConveyWeight.Primary -> OnPrimaryContainer
        ConveyWeight.Secondary -> OnSecondaryContainer
        ConveyWeight.Tertiary -> OnTertiaryContainer
        ConveyWeight.Supporting -> OnSurfaceVariant
    }

    /** WCAG contrast ratio between two opaque colors, from 1 (identical) to 21 (black on white). */
    fun contrastRatio(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }

    /**
     * Black or white, whichever reads better on [background]. For content that has no declared
     * on-color of its own, so it is never the same color as the surface it sits on.
     */
    fun onColor(background: Color): Color =
        if (contrastRatio(background, Color.Black) >= contrastRatio(background, Color.White)) Color.Black else Color.White
}
