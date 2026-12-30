# Stepped units and Azrienoch kinetic text

Three small files in `compose.conveyance` (the same package as everything else in this module, so no
extra import path is needed). They predate the rest of the library and were first dropped in under a
different package name; that name is gone.

## What is here

1. **`SteppedUnits.kt`**
   - Snaps the window size down to a multiple of a step (40 dp by default) after clamping it into a
     min/max range, so layouts change at breakpoints instead of on every pixel of a window resize.
   - The step and ranges are an immutable `ConveySteppedConfig`. Change them for a subtree with
     `LocalConveySteppedConfig`; there is no global to mutate.
   - `.pw`, `.ph` and `.psp` turn a percentage into the stepped width, stepped height, or a text size
     scaled to the stepped width. `.pw(min, max)`, `.ph(min, max)` and `.psp(min, max)` clamp the result.
2. **`AzrienochFont.kt`**
   - `azrienochFontFamily(...)` builds a `FontFamily` from a Compose Multiplatform `FontResource`
     with `FontVariation.Settings`, and `axisSetting(tag, value)` adds one custom four-letter axis.
   - This is for a font resource you supply yourself. For the Azrienoch the library ships, use
     `conveyTypeFontFamily` from `tokens/ConveyType.kt`.
3. **`AzrienochKineticText.kt`**
   - Reserves the space the widest axis setting (`maxBoundsAxes`) would need in an invisible layer,
     and animates `activeAxes` in a visible one on top, so a line never rewraps mid-animation. The
     invisible layer is removed from the semantics tree; the text is announced once.

## Using it

The font file this library ships is `convey/src/commonMain/composeResources/font/azrienoch_vf.ttf`
(generated accessor `compose.conveyance.convey.generated.resources.Res.font.azrienoch_vf`). An app
of your own needs the font in its own `composeResources/font/` folder to reference it as a
`FontResource`.

The registered axes have these ranges in the shipped font: `wght` 100 to 900 and `wdth` 0 to 100
(0 is the monospaced setting).
`wdth` above 100 does nothing, so a reservation box built with `wdth` 125 reserves nothing extra.
`SERF` and `GRAD` are custom axes; see `tokens/ConveyType.kt` for what each platform does with them.

~~~kotlin
AzrienochKineticText(
    text = "Conveyance kinetic typography powered by Azrienoch.",
    fontResource = Res.font.azrienoch_vf,
    activeAxes = listOf(
        FontVariation.weight(animatedWeight.toInt()),
        axisSetting("wdth", animatedWidth),
    ),
    maxBoundsAxes = listOf(
        FontVariation.weight(900),
        axisSetting("wdth", 100f),
    ),
    containerWidth = 90.pw,
    horizontalPadding = 4.pw,
    fontSize = 5.psp(min = 18.sp, max = 42.sp),
)
~~~

To use a different step for one screen:

~~~kotlin
CompositionLocalProvider(LocalConveySteppedConfig provides ConveySteppedConfig(stepDp = 20f)) {
    Screen()
}
~~~
