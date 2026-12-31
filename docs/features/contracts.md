# Sill source contract

This revision supplies the native components, settings codec and optional transports.
The sample manifest exists only for link tests. No permission or receiver is
added to a consuming app implicitly.

## L1 · Resources

[Design](../../DESIGN.md) owns the visual rules. All resource entries, IDs and
filenames outside values use the sill_ prefix. The shell layout sill_shell
contains a vertical sill_column. Drawable names are sill_card, sill_status,
sill_dot, sill_primary, sill_tonal, sill_settings, sill_close,
sill_chevron, sill_github and sill_external. Use the shared day and night palette on API 31+.

## L2 · Views

NativeComponents implements [Components](../../api/com/hezric/sill/Components.java).
On the UI thread each method attaches exactly once and returns the new view
(shell returns its column). Inflate the shell once per screen. Create children
directly with the parent's themed context. The caller supplies localized labels,
actions and state. Never retain an Activity in a static field.

Call heading(column, text) before the first card of a group. For a row of
buttons, pass distinct views from action(card, label, primary) to
actions(card, buttons...) on that same card. It moves them into the returned
container in argument order. Buttons fill the width in a vertical stack at
200% font scale or when their natural widths and gaps exceed the available
width. Re-measurement restores the row when space permits. Custom Components
implementations must supply both new methods.

### Adaptive screens

Use [AdaptiveScreen](../../ui/com/hezric/sill/AdaptiveScreen.java) in an
Activity with an edge-to-edge root. Append children to its vertical slots.
Use the simple shell above for a standalone list.

```java
AdaptiveScreen screen = new AdaptiveScreen(root, settingsTitle, closeLabel);
Expressive.title(screen.stage, subject);
Expressive.segments(screen.primary, modes, selectedIndex, this::selectMode);
Expressive.StepperRow counter = Expressive.stepperRow(
        screen.settings, countLabel, 1, 32, count, true, true, this::saveCount);
Expressive.footer(screen.pinFooter(), backupLabel, importLabel, this::restore,
        exportLabel, this::export, aboutLabel, version, this::showAbout);
settingsButton.setOnClickListener(v -> screen.openSettings());
```

Read isSplit() after layout. At 600dp the window divides into equal panes. In wide mode openSettings() scrolls the panel.
Activity-backed shells request the fastest same-resolution mode on attachment
or resize. An absent display leaves the window unchanged. settingsAction()
pairs a compact gear with a wide heading. openPanel() presents an independent
scrolling sheet. Expressive.tile() exposes selection without changing text metrics. Pass animate only for tiles changing selection. With motion enabled, colors and corners transition over 280 ms. Sheet headers use a 20 dp downward chevron in a 48 dp target with a transparent resting state; press or focus reveals only a 32 dp circular ripple.
All sheets, including About, fill the window width below 600dp. At 600dp
and above they occupy the trailing half (right in LTR, left in RTL).
Animate the entire rounded scroll container, including its header, from the bottom on entry and back down on user dismissal. Skip motion when animators are disabled.
Tap the dimmed backdrop or the close control to dismiss a sheet.
Sheets extend to the bottom of the window. The scrolling surface reserves
the bottom bar inset or 16dp inside its square base, whichever is larger.
The settings gear turns on open and returns on dismissal when motion is enabled.
On Activity recreation restore app state and scroll offsets from saved state.
Keep Dialog ownership with the screen. Removing it dismisses the sheet.

[Expressive](../../ui/com/hezric/sill/Expressive.java) methods attach on
the UI thread. Pass localized labels and unattached rows to items(). Add
your own artwork inside the FrameLayout returned by petals(). Render badge()
with the current label and success flag. Use backup() with import and export
callbacks that launch the corresponding SAF requests.

segments() reports a zero-based index. stepper() accepts an inclusive integer
range with a positive span fitting in an int. Its SeekBar reports actual values
in unit steps, including programmatic changes. Ticks appear for up to 64 steps.
Invalid bounds and initial selections fail before attachment. toggle() reports
changes after binding. access() returns effective enablement. Apply this result
to the feature whenever binding, including after a confirmed grant or revocation.
Pass null for an unset preference and save only explicit switch changes.
Use Expressive.action for a trailing text action with a 48dp minimum target. Without a grant, a text action initiates authorization through the request callback. Rebind from the verified result.
Rendering never requests permission or writes a preference.
Activities implementing
Expressive.BluePalette opt into calibrated roles for blue wallpaper accents.

### Settings rows and notices

`Expressive.choiceDialog(context, heading, message, primary, accept, secondary, alternate)`
shows and returns a scrollable Dialog with two stacked actions. Supply an activity
context, localized labels and both callbacks. Each action dismisses the dialog
before running its callback. Back cancels without choosing. The card leaves
24dp on each side and caps its width at 400dp.

Call pinFooter() once after populating settings. The weighted gap uses spare
pane height and collapses to 12dp as the pane fills. footer() pairs Backup
and About with matching medium labels and a 2dp seam. The version and
chevron open the same sheet as the rest of the About row. In the callback use
`Expressive.aboutSheet(context, app, version, subtitle, iconRes,
repository, close, noBrowser)`. It shows and returns a Dialog. Use 0 for
no emblem. The footer and both About views omit a leading `v` or `V`
from the displayed version. The repository button follows the subtitle.
The original aboutDialog(context, app, version, subtitle, repository, githubLabel,
close, noBrowser) keeps its AlertDialog return type and link label with the same
sheet layout. Use the sheet's close control or dismiss() to close it.
Pass a trusted HTTPS repository URL without credentials. Only the GitHub
button launches an external viewer. A missing handler shows the supplied
notice. No Internet permission is needed.

Use shizukuNotice(context, title, message, close, actionLabel, action) for
unavailable, stopped or denied access. Supply both action arguments or
pass null for both. The notice shows and returns an AlertDialog. Use an activity
context for all dialogs. The host owns localized copy and permission requests.

stepperRow() uses the same bounds as stepper() with two 32dp circles in 48dp targets
and a tabular value. The first and last flags select group corners. A tap
reports one step, with each action disabled at its limit. Call setValue()
to restore state silently. [SettingsViewsTest](../../tests/ui/SettingsViewsTest.java)
checks the rows, callbacks, bounds and dialog actions.

### UI geometry gate

[UiGeometry](../../instrumentation/com/hezric/sill/UiGeometry.java) provides
platform-only instrumentation assertions with no Gradle or AndroidX dependency.
[UiGateInstrumentation](../../instrumentation/com/hezric/sill/UiGateInstrumentation.java)
runs them from a scenario and reports actual window configuration and anchor
geometry. Consumers compile their instrumentation test source with `aapt2`,
`javac`, and `d8` plus the shared instrumentation sources into an independent
test APK. [ui_gate.py](../../tools/ui_gate.py) signs temp copies of the app
and test APKs with one temporary debug certificate, runs the four mandatory
cells `cover-light`, `cover-dark`, `inner-light`, and `inner-dark`, rechecks
the emulator runtime display gates after every fold or unfold switch, and
verifies the actual window width, night mode, full-screen PNG capture, and
geometry assertions, including complete per-anchor and per-overlap evidence. It writes `app-ui-matrix.png` and `report.json` only to
the requested output directory outside Git. The delivered app APK receives
no probe code or extra permission, and its original bytes stay unchanged.

Software-only CI uses `--allow-software-gpu` with the same
`qa/emulator.json` profile. The declarative AVD `name` must exactly match the
canonical project name; suffix variants such as `QA`, `UI`, `_UI`, or
`-Fold*` fail closed in the emulator validator and in
`product_policy.py --sources`. Project name resolution is shared by
`product_policy.py`, `check.py`, `emulator.py`, and `ui_gate.py`: explicit
`--expected-name` wins, then the tracked `qa/project-name` declaration, then
the Git `origin` URL repository name; conflicting sources fail closed and
the checkout directory or branch name is never used.

The runner gives `emulator.py`, `avdmanager`, and the emulator an isolated
temporary `ANDROID_AVD_HOME` (with matching user and emulator homes), never
reads or writes `~/.android/avd`, and gracefully stops and confirms shutdown
before deleting the temporary AVD directory on success or failure. It tracks
the started emulator PID and port, treats ADB `offline` or `unauthorized`
entries as active, and preserves the temporary directory with path, serial,
port, and PID recovery details if shutdown times out. The instrumentation
waits for the first draw and composited frames, captures the full-screen PNG
while the measured activity is still foreground, and the runner pulls and
validates it.
It refuses a booted AVD that already contains the target or test
package instead of uninstalling existing data, and removes only packages
installed by that run before shutting down the AVD it started.

[ui_lint.py](../../tools/ui_lint.py) rejects
horizontal `LinearLayout` layouts that mix a `match_parent` child with a
positive-`weight` sibling. See [the emulator guide](../emulator.md) for the
command, scenario fields, and verification behavior.

## L3 · Settings

JsonCodec implements [Codec](../../api/com/hezric/sill/Codec.java).
The complete UTF-8 document is one object with exactly these keys.

```json
{"schemaVersion":1,"app":"org.example.clock","settings":{"enabled":true,"times":{"start":480,"end":1080}}}
```

[Settings](../../api/com/hezric/sill/Settings.java) supplies the application ID,
positive integer schema version and exact recursive field allowlist. The example
uses integer local minutes in [0,1439]. Consumers may define booleans, bounded
integers, enum strings, bounded lists and nested objects with cross-field rules.
Reject unknown or missing keys, nulls, coercion, fractional integers, invalid
ranges, mismatched app or version, malformed UTF-8, trailing content and payloads
outside 1..Codec.MAX_BYTES. Use Android org.json only. Android JSONTokener
accepts lenient syntax and collapses duplicate names. Require compact canonical
input equal to the parsed object's toString() UTF-8 bytes on Android, with no
BOM or final newline. Generate exports the same way. Preserve insertion order
on Android. JVM org.json may reorder keys, so test platform round trips on
Android and use a test-only org.json jar for JVM semantic checks. Never ship
a parser or a second JSON library. Enforce a maximum of eight object or array levels after parsing,
handle parser stack exhaustion as invalid input and test adversarial depth.

Serialize writers per store. Validate a detached full snapshot on both paths.
Export only fields approved for disclosure. Exclude credentials, tokens, keys,
location, grants, caches and inferred state. For user-authored per-device rules,
allow only the documented matching key, with explicit format and count limits.
Treat it as personal data and disclose its inclusion before export.
After all checks call replace exactly once. The app commits one transaction
(e.g. AtomicFile with finishWrite/failWrite and synchronized readers), then
publishes new state. Any failure leaves the old state visible and durable.
Never clear preferences before validating. Migrate old formats in the consumer.

### Human transport

SafTransfer(Codec, Settings) implements [Transfer](../../api/com/hezric/sill/Transfer.java).
Use ACTION_CREATE_DOCUMENT (suggest settings.json) or ACTION_OPEN_DOCUMENT,
CATEGORY_OPENABLE and application/json. Accept only the returned content URI
for the pending request. Cancellation has no effect. Close streams on all
paths, cap reads at MAX_BYTES + 1 and validate before opening output.
Use a worker thread. Report provider failures including partial writes.
Keep no persistent URI grant and request no storage permission.

### Managed transport

The app registers a concrete subclass of ConfigBroadcast (BroadcastReceiver)
with android:exported="true" and android:permission="android.permission.DUMP".
The permission gates senders including privileged system clients. Do not add
a uses-permission for the receiver. Require explicit component, ordered delivery,
no data, extras or ClipData and exact actions <applicationId>.config.EXPORT
or <applicationId>.config.IMPORT. Implement protected Settings settings(Context).
Use JsonCodec with fixed settings.json (out) and import.json (in) directly in
getExternalFilesDir(null). Reject unavailable storage, links and nonregular
files. Never accept paths, commands or settings in intents. Stage exports
atomically. After writing and before the atomic rename, set the temporary
file to mode 0640 on POSIX providers so the storage group can read it via
adb pull. Keep the provider default when no POSIX view exists. A permission
write failure aborts publication. Consume input once by moving to a unique processing name
on the same filesystem and clean it in finally. A stale output is invalid
unless this invocation succeeds. Use goAsync with bounded worker execution,
finish in finally, return result code 0 on success, 1 for invalid requests
or documents and 2 for I/O failure. Emit no payload in logs or results.
Verify a non-DUMP sender is denied before enabling this optional entry point.

### Optional shell integration

ShizukuAccess implements [ShellAccess](../../api/com/hezric/sill/ShellAccess.java).
Only this optional adapter depends on Shizuku API and provider. The app adds
its own provider and dedicated UserService. Observe sticky binder arrival,
death and permission changes, notify a Runnable supplied at construction.
Report READY only for a live, granted shell UID 2000. Reject root and unknown
UIDs. Request permission only on user action. Bind a fixed app-owned service
only while ready. On death invalidate connections. On close unbind, terminate
owned services and remove listeners idempotently. Each service checks callers
and exposes typed operations only. Never provide command execution or a generic
Binder relay. Treat missing platform support as unavailable.

## L4 · Build

Pin a clean Git submodule at vendor/sill. Check the gitlink against HEAD in
that directory and reject dirty trees. Compile api and selected source trees
alongside the app with Java 11 or later. Compile res separately with aapt2
compile --dir and pass both archives to one link without overlay precedence.
Generate com.hezric.sill.R with --extra-packages com.hezric.sill when linking
the host package. Reject name collisions before linking. Include classes in D8
and keep the MIT notice. Never package the test manifest or JVM test jars.

Build unsigned artifacts locally. Sign releases only in GitHub Actions
using managed secrets. Use only Android debug signing for device QA.
Build both variants in CI. Run the shared policy with `--debug-badging FILE`
on the UTF-8 output of `aapt2 dump badging` for the debug APK. It requires a
distinct .debug ID, a debuggable APK and distinct English and Chinese launcher
labels. Keep localized strings in values and values-zh-rCN with matching
keys and placeholders. Shared views accept labels from the host.

Run [check.py](../../check.py) in the pinned checkout. Compile consumer fixtures
and run consumer behavior checks before advancing the gitlink. The shared
[policy](../../tools/product_policy.py) runs from each product root. Keep local
product rules in the app and verify bot provenance with the policy tests.
Run `python -B vendor/sill/tools/product_policy.py --sources` from the consumer
root to check production sources, build scripts and shared resource ownership
without imposing Sill's documentation checks. Use the platform JSON parser,
build metadata, the device time zone and portable tool paths. The source check
flags recognizable character scanners in JSON readers, version literals,
fixed region IDs and copied Sill resources. Review other parsing logic manually.
Review token changes on both window sizes before propagating a new pin.
