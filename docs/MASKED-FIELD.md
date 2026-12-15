# Masked entry in `ConveyField`

`ConveyField(masked = true)` is a field for text that should not be read over a shoulder or by a
screen reader: a passphrase, a PIN, a token. Every parameter below is new and defaulted, so an
existing call renders and behaves exactly as before. Shown live in the dev apps' `ElementGallery`
([`dev-app`](../dev-app/src/jvmMain/kotlin/compose/conveyance/dev/ElementGallery.kt),
[`android-dev-app`](../android-dev-app/src/main/kotlin/compose/conveyance/devapp/ElementGallery.kt))
and, under every shape family, in their `ShapesGallery`.

~~~kotlin
var phrase by remember { mutableStateOf("") }
ConveyField(
    value = phrase,
    onValueChange = { phrase = it },
    label = "Passphrase",
    masked = true,
)
~~~

## Parameters

| Parameter | Default | Meaning |
| --- | --- | --- |
| `masked` | `false` | Draw each character as the mask glyph and apply the hygiene below. |
| `maskCharacter` | `ConveyDefaultMaskCharacter` (a bullet) | The glyph drawn per character. |
| `revealable` | `true` | While masked, show the trailing show/hide control. |
| `revealLabels` | `ConveyRevealLabels()` | The control's spoken words (`show` "Show text", `hide` "Hide text", `shown`, `hidden`). |
| `lastCharacterMillis` | `null` | How long the just-typed character stays clear. `null`: the grammar's time. `0`: never. A positive number replaces the grammar's time. |

The new parameters sit between `keyboardOptions` and `onSubmit`, so a trailing lambda still binds
to `onRefuse`.

## What it draws

The text is a `VisualTransformation`: one mask glyph per UTF-16 unit, so the cursor, selection and
IME work on the real text. The field's height, shape, palette and `fontFamily` are untouched.
Under every state (Blocked, Yielding, Settled, Refused...) it behaves as the field always did;
the in-place reason lines are unchanged.

## Last-character reveal

While masked and typing, the one character just appended to the end stays in the clear, then
masks, as on a phone keyboard. It happens only when exactly one character (one code point) was
appended: deleting, replacing, typing in the middle, or pasting several characters reveal nothing.
Losing focus ends it at once.

The time is not hardcoded. It is the period of the grammar's `yield` meaning (1100 ms by default),
so a product tunes it where it tunes every other duration; `lastCharacterMillis` overrides it for
one field. Under reduced motion (a `Rest` motion policy, or the platform's reduced-motion setting)
the grammar's `yield` is a snap, the time is 0 and nothing is revealed, whatever
`lastCharacterMillis` says.

## Show/hide control

With `revealable`, a trailing control sits inside the field: an eye, crossed out while the text is
shown. It is a 48 dp target in `style.shape.control`, drawn in the palette's colours (no fixed
colours), with the library's press and focus-ring motion, and it answers Enter and Space when
focused. Pressing it toggles the whole text between masked and clear.

For a screen reader it is its own button, not part of the field's merged node:

- description: the action it takes (`labels.show` while hidden, `labels.hide` while shown),
- state description: `labels.hidden` or `labels.shown`.

It never says the value. A blocked field answers a press on the control as it answers one on the
field: it refuses.

## Secret-entry hygiene

- **Keyboard.** The keyboard type is `Password` (unless `keyboardOptions` chose another, such as
  `NumberPassword`) and autocorrect is off, so a keyboard neither suggests from nor learns the
  text. This holds while the text is shown too, so toggling does not restart the keyboard.
- **Copy and cut.** The text field withholds copy and cut while masked (the semantics actions are
  absent; paste still works), and nothing from a masked field is written to the clipboard. The text
  field settles this when it is first composed, so a field that starts masked stays copy-free even
  while shown, and changing `masked` after the first composition starts the field afresh (it loses
  focus).
- **Accessibility.** The text field is marked as a password, so services do not read the
  characters, and its input-text property says only the masked text. The value is never in a
  `contentDescription`, `stateDescription`, error text or `toString` this field makes.
- **Screenshots.** On Android, `ConveyField` does not touch `FLAG_SECURE`. Hiding the screen from
  screenshots, screen recording and the recents thumbnail is the app's decision, made on its
  `Window`.
- **Not done here.** Autofill and password managers (the platform's own fill hooks are left as
  the text field has them), and clearing the clipboard after paste.

## Verification

Unit tests cover the mask text and offset mapping, the reveal rules, the reveal time under the
default and a reduced grammar, the keyboard options and the toggle's words
(`ConveyFieldMaskTest`). Desktop UI tests cover: the value absent from every unmerged semantics
property in all nine states, the password mark, copy and cut absent while masked and during a
reveal (with an unmasked control that offers them), the toggle revealing and hiding, no reveal
under reduced motion, a zero time and a multi-character paste (`ConveyFieldMaskDesktopTest`). The
gallery additions compile in CI's `:android-dev-app:assembleDebug`; the Android keyboard type,
autocorrect and the pressed look have not been checked on a device.
