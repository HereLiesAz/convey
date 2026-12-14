# Menu: icons, rail and nested options

`ConveyMenu` takes icons on its items and trigger, can unfold as a rail of icons with floating
labels, and lets each item carry nested options. Every parameter below is new and defaulted, so an
existing call renders exactly as before. Shown live in the dev apps' `MenuGallery`
([`dev-app`](../dev-app/src/jvmMain/kotlin/compose/conveyance/dev/MenuGallery.kt),
[`android-dev-app`](../android-dev-app/src/main/kotlin/compose/conveyance/devapp/MenuGallery.kt)).

## Icons

~~~kotlin
ConveyMenu(
    label = "Actions",            // still required: the icon-only trigger's accessible label
    icon = { Icon(...) },         // trigger icon, drawn in tone.onAccent
    iconOnly = true,              // draw only the icon; label becomes its content description
    items = listOf(
        ConveyMenuItem("Open", icon = { Icon(...) }),
        ConveyMenuItem("Rename"), // text-only items mix freely with icon items
    ),
    ...
)
~~~

`ConveyMenuItem.icon` is a `@Composable () -> Unit`, as `ConveyFabAction.icon` is. It is drawn in
the item's content colour, before the label.

## Rail

`unfold = ConveyMenuUnfold.Down` or `.Up` unfolds the menu as a column of icons only. Each icon has
its label floating beside it in a pill (`style.shape.surface`, palette surface). The icon column is
centred over the trigger. An item with no icon shows its label's first letter. Opening and closing
use the same `reveal`/`dismiss` stagger as the list, so reduce-motion and motion speed apply, and
control sizes follow `style.density`. `direction` is ignored for a rail.

## Nested options

Chosen per item: `ConveyMenuItem(children = ..., nested = ...)`.

- `ConveyMenuNested.Expand` (default): the children unfold inline beneath the parent, indented.
  The parent reports `stateDescription` "expanded" or "collapsed".
- `ConveyMenuNested.Drill`: the list folds up and unfolds showing the children, with a back row at
  the top (`backLabel`, default "Back") that goes up one level. Any depth. In a rail the back row is
  an icon-only arrow with a floating label.

Pressing a parent never calls `onItemClick`; pressing a leaf does, and the caller closes the menu as
before. A closed menu reopens at its top level, folded. Sibling `key`s must be distinct.

Expanding grows the children in on `reveal`, staggered by sibling; collapsing is its mirror on
`dismiss`, in the reverse order, and the list closes up as they fold. A parent that collapses
while its own children are expanded folds all of them away together. The parent reports
"collapsed" at once, and children that are still folding are out of the accessibility tree and
cannot be focused or pressed. Under reduce-motion (a snapping `dismiss`) they are removed
immediately. This holds in the list and the rail, Up and Down.
