# hotswap

A from-scratch, free, on-device hot-swap tool for iterating on `convey`'s kinetic typography
composables on a real Android device. It is the counterpart to `:dev-app:hotRunJvm`'s desktop
Compose Hot Reload, which JetBrains documents as desktop-only ("While we explore adding support
for other targets, you can already use the desktop app as your sandbox").

## Why this exists

Android Studio has its own free **Apply Changes**, which Google documents as a separate mechanism
(see "Android Studio Project Marble: Apply Changes" and the Apply Changes section of
developer.android.com/studio/run). This tool does not claim to be that mechanism or to work as it
does. It exists because a save-triggered dev loop needs something scriptable from a file watcher,
and the underlying primitive is documented in the open: ART implements JVMTI class redefinition
(AOSP, `art/openjdkjvmti/ti_redefine.cc`), which takes class data in dex format. A paid tool,
HotSwan (`hotswan.dev`), does something similar.

## How it works

1. You edit a composable and your build recompiles the changed class (via Android Studio, or
   `./gradlew :android-dev-app:compileDebugKotlin`; this tool does not watch files itself).
2. `ClassRedefiner` runs the SDK's `d8` over the single changed `.class` file with the device's real
   API level (`--min-api`, read from `ro.build.version.sdk`) and the newest installed platform's
   `android.jar` (`--lib`). d8's default is API 1, which rewrites every lambda into extra synthetic
   classes. ART's redefinition refuses a dex that does not hold exactly one class definition (the
   check is in `ti_redefine.cc`), so the tool reads `class_defs_size` from the dex header and
   refuses up front, with the reason, when d8 produced more than one: that change needs a
   reinstall. On a device at API 26 or above lambdas are native and normally need no extra
   classes.
3. `JdwpClient` connects to the running debug process over `adb forward tcp:0 jdwp:<pid>` (adb
   chooses the local port, so two forwards cannot collide, and the forward is removed afterwards),
   looks up the class's `referenceTypeID` with `VirtualMachine.ClassesBySignature`, and sends
   `VirtualMachine.RedefineClasses` with the dex bytes.
4. `main()` then runs `adb shell am broadcast -a compose.conveyance.devapp.RELOAD -p <package>`.
   `android-dev-app`'s `MainActivity` bumps a `key(generation)` wrapper around the whole tree,
   because redefined method bodies only take effect for new stack frames. `am broadcast` runs as
   the shell uid, which a non-exported receiver rejects, so the receiver is exported, registered
   only when the app is debuggable, and requires the sender to hold `android.permission.DUMP`,
   which the shell uid has and an ordinary app does not normally hold.

Process selection: `pidof <package>` can report several processes (after a crash-restart, or with a
multi-process app). The tool attaches only when there is exactly one; otherwise it lists them and
asks for `--pid <pid>`.

Build-tools and platform directories are compared by number (`36.0.0` is newer than `9.0.0`, and a
release is newer than its `-rc`), not as strings.

Usage:

~~~
ANDROID_HOME=/path/to/sdk ./gradlew :hotswap:run --args="compose.conveyance.devapp compose.conveyance.devapp.MainActivity android-dev-app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes/compose/conveyance/devapp/MainActivity.class"
~~~

Add `--pid <pid>` when more than one process matches. This redefines **one class per invocation**;
pipe changed `.class` paths into it from a file watcher of your choice, for example with `entr`:

~~~
find android-dev-app/src convey/src dev-gallery -name '*.kt' | entr -s './gradlew :android-dev-app:compileDebugKotlin && ./gradlew :hotswap:run --args="..."'
~~~

## What is verified here, and what is not

Verified by `JdwpClientTest` and `ClassRedefinerTest`, which run without a device:

- The JDWP packets the client writes match the specification's layout and command numbers. The
  tests assert literal values from the specification (an 11-byte header; command set 1, commands 7,
  2 and 18), not bytes the client produced, and check that reply parsing uses the ID widths the VM
  reports, skips interleaved event packets, and fails on a JDWP error code or a malformed length.
- Version ordering, d8 argument construction, the dex class-count check, pid selection and
  argument parsing.

**Not verified, because this sandbox has no Android device or emulator:**

- Whether a device's JDWP transport forwards `RedefineClasses` to ART's JVMTI implementation, and
  whether ART accepts the dex built this way. Expect to debug on hardware before relying on it.
- That the pipeline works end to end: adb forward, attach, broadcast delivery to the exported
  receiver, and recomposition. In particular, the `android.permission.DUMP` guard has not been
  exercised: if a device rejects the broadcast, the receiver's permission is the first thing to
  check.
- `d8` flag behaviour across build-tools versions.

Limits shared by every JVMTI-style redefinition: only method bodies can change. Adding or removing
fields or methods, changing a class's hierarchy, or adding classes fails, and needs a reinstall.
