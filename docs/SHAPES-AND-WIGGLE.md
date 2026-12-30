# Corner families and the slider wiggle

Two pieces of the style system, detailed here. Both are shown live in the dev apps'
`ShapesGallery` (see [Demonstration](#demonstration)).

## Corner families

`ConveyStyle.shape` is a `ConveyShapeSet`: any two shapes, one for things you press (`control`) and
one for things you read (`surface`).

~~~kotlin
ConveySystem(style = ConveyStyle(shape = ConveyShapeSet.Rectangle)) { /* ... */ }

// Any two shapes:
val set = ConveyShapeSet(control = CutCornerShape(8.dp), surface = RectangleShape)
~~~

| Preset | Control | Surface |
| --- | --- | --- |
| `ConveyShapeSet.Pill` (default) | `ConveyShape.Circle` | `ConveyShape.ExtraLarge` |
| `ConveyShapeSet.Soft` | `ConveyShape.Large` | `ConveyShape.Large` |
| `ConveyShapeSet.Organic` | `ConveyShape.Squircle` | `ConveyShape.Squircle` |
| `ConveyShapeSet.Rectangle` | `ConveyShape.None` | `ConveyShape.None` |

`ConveyShapeSet` is a data class, not an enum: nothing about a family has to be a circle or a
preset. Code that matched on the old enum exhaustively needs an `else` branch.

### Which components follow it

- Follow `ConveyStyle.shape`: Avatar, Badge, Card, Chip, Choice, Disclosure, Field, Hold,
  ListItem, Menu, NavigationBar, Notice, Offer, Rail, Seal, SegmentedControl, Sheet, Stepper, Switch, Tabs.
- The small round affordances (the chip's remove target, the navigation bar's pill, the notice
  dot, the rail segment, the tab badge) take the family's **control** shape.
- An explicit `shape` argument on a component always wins over the family; a component left at
  its own default follows the family unless the family is Pill (which keeps today's look).
- Components that take their own shape parameter and do not follow the family:
  `ConveyFab`/`ConveyStateHost` collapsed shape (default `Circle`), and
  `ConveyScrubField`/`ConveySlider` handles, whose options are `ConveyScrubShape`
  `Circle`, `Square` (a rectangle) and `Rounded`.

## The slider wiggle

Now and then, at rest, a `ConveySlider`'s handle wiggles back and forth along the slider's axis
(sideways for a horizontal slider, up and down for a vertical one), to remind that it moves.

- **One at a time, with a gap.** A shared `ConveyWiggleRegistry` hands out one turn at a time and
  keeps a quiet gap (default 2 seconds) after each, so sliders on one screen never wiggle
  together or in quick succession. A slider refused a turn tries again after its next wait.
- **Cadence.** Each slider waits a random 7 to 15 seconds between attempts. The motion is the
  grammar's `tell` spring, four legs (out, back past centre, out, settle), about 6 dp of travel.
- **Off when:** the slider is held or focused, in `Yielding`, `Blocked` or `Refused`, while the
  first-use Tell plays, or under reduced motion (the grammar's `tell` is a snap).
- **Controls:** `ConveySlider(wiggle = false)` turns it off for one slider.
  `wiggleRegistry` takes a registry of your own; the default is `LocalConveyWiggleRegistry`, one
  per process unless you provide another.

`ConveyWiggleRegistry(quiet, clock)` is usable by any element that wants an idle motion that
must not coincide with others: `tryBegin()` returns whether it may start now, `end()` gives the
turn back and starts the quiet gap. The wait helper is `conveyWiggleWaitMillis(0f..1f)`.

## Verification

The registry (turn-taking, the quiet gap with a fake clock, a harmless `end()`, the wait range),
the shape sets and `resolveShape` have unit tests in `commonTest`. How the wiggle looks and
moves has not been judged on a screen, and there is no rendered capture of it yet: the dev-app
gallery below is the demonstration.

## Demonstration

`ShapesGallery` (in `dev-app` and `android-dev-app`) draws a chip and a switch under each family,
including a custom one, then three sliders (two horizontal, one vertical) to leave alone and
watch. Run it with:

~~~
./gradlew :dev-app:hotRunJvm
~~~

(a live-reloadable window; `android-dev-app` runs the same gallery on a device or emulator).
