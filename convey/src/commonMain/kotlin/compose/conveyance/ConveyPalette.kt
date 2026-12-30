package compose.conveyance

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import compose.conveyance.tokens.ConveyColor

/**
 * The colours the palette-aware surfaces draw with, one per role of [ConveyColor]. The default is
 * [ConveyColor]'s reference palette (the Material 3 baseline dark scheme), so a style without a
 * palette looks as it always did. Override any role with `copy`:
 *
 * ~~~kotlin
 * val noir = ConveyPalette.Default.copy(
 *     surfaceContainer = Color(0xFF111111),
 *     surfaceContainerHigh = Color(0xFF1A1A1A),
 *     inverseSurface = Color(0xFF0B0B0B),
 *     inverseOnSurface = Color(0xFFEDEDED),
 * )
 * ConveySystem(style = ConveyStyle(palette = noir)) { /* ... */ }
 * ~~~
 *
 * Read from [ConveyStyle.palette]. Every element in `compose.conveyance.foundation` draws from it,
 * and so does the keyboard focus ring of `Modifier.conveyPress`. The one exception is the Mono
 * tone's accent ([ConveyTone.Mono]), which stays the reference on-surface and surface colours;
 * to make the accent follow the palette, use `ConveyTone.Accent(palette.onSurface, palette.surface)`.
 * Contrast is the caller's job: [ConveyColor.contrastRatio] checks a pair.
 */
@Immutable
data class ConveyPalette(
    val primary: Color = ConveyColor.Primary,
    val onPrimary: Color = ConveyColor.OnPrimary,
    val primaryContainer: Color = ConveyColor.PrimaryContainer,
    val onPrimaryContainer: Color = ConveyColor.OnPrimaryContainer,
    val primaryFixed: Color = ConveyColor.PrimaryFixed,
    val primaryFixedDim: Color = ConveyColor.PrimaryFixedDim,
    val secondary: Color = ConveyColor.Secondary,
    val onSecondary: Color = ConveyColor.OnSecondary,
    val secondaryContainer: Color = ConveyColor.SecondaryContainer,
    val onSecondaryContainer: Color = ConveyColor.OnSecondaryContainer,
    val tertiary: Color = ConveyColor.Tertiary,
    val onTertiary: Color = ConveyColor.OnTertiary,
    val tertiaryContainer: Color = ConveyColor.TertiaryContainer,
    val onTertiaryContainer: Color = ConveyColor.OnTertiaryContainer,
    val error: Color = ConveyColor.Error,
    val onError: Color = ConveyColor.OnError,
    val errorContainer: Color = ConveyColor.ErrorContainer,
    val onErrorContainer: Color = ConveyColor.OnErrorContainer,
    val warning: Color = ConveyColor.Warning,
    val onWarning: Color = ConveyColor.OnWarning,
    val warningContainer: Color = ConveyColor.WarningContainer,
    val onWarningContainer: Color = ConveyColor.OnWarningContainer,
    val success: Color = ConveyColor.Success,
    val onSuccess: Color = ConveyColor.OnSuccess,
    val successContainer: Color = ConveyColor.SuccessContainer,
    val onSuccessContainer: Color = ConveyColor.OnSuccessContainer,
    val surface: Color = ConveyColor.Surface,
    val surfaceDim: Color = ConveyColor.SurfaceDim,
    val surfaceBright: Color = ConveyColor.SurfaceBright,
    val onSurface: Color = ConveyColor.OnSurface,
    val surfaceVariant: Color = ConveyColor.SurfaceVariant,
    val onSurfaceVariant: Color = ConveyColor.OnSurfaceVariant,
    val surfaceContainerLowest: Color = ConveyColor.SurfaceContainerLowest,
    val surfaceContainerLow: Color = ConveyColor.SurfaceContainerLow,
    val surfaceContainer: Color = ConveyColor.SurfaceContainer,
    val surfaceContainerHigh: Color = ConveyColor.SurfaceContainerHigh,
    val surfaceContainerHighest: Color = ConveyColor.SurfaceContainerHighest,
    val outline: Color = ConveyColor.Outline,
    val outlineVariant: Color = ConveyColor.OutlineVariant,
    val inverseSurface: Color = ConveyColor.InverseSurface,
    val inverseOnSurface: Color = ConveyColor.InverseOnSurface,
    val inversePrimary: Color = ConveyColor.InversePrimary,
    val scrim: Color = ConveyColor.Scrim,
    val shadow: Color = ConveyColor.Shadow,
) {
    /** [ConveyColor.containerFor]'s mapping, in this palette's colours. */
    internal fun containerFor(weight: ConveyWeight): Color = when (weight) {
        ConveyWeight.Heroic -> primary
        ConveyWeight.Primary -> primaryContainer
        ConveyWeight.Secondary -> secondaryContainer
        ConveyWeight.Tertiary -> tertiaryContainer
        ConveyWeight.Supporting -> surfaceContainer
    }

    /** [ConveyColor.contentFor]'s mapping, in this palette's colours. */
    internal fun contentFor(weight: ConveyWeight): Color = when (weight) {
        ConveyWeight.Heroic -> onPrimary
        ConveyWeight.Primary -> onPrimaryContainer
        ConveyWeight.Secondary -> onSecondaryContainer
        ConveyWeight.Tertiary -> onTertiaryContainer
        ConveyWeight.Supporting -> onSurfaceVariant
    }

    companion object {
        /** [ConveyColor]'s reference palette. */
        val Default = ConveyPalette()
    }
}
