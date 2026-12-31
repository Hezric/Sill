# Foldable emulator

Use Python 3.11+ and a standard Android SDK with command-line tools,
platform-tools, the emulator, Java and accepted image licenses. Set
`ANDROID_SDK_ROOT` or `ANDROID_HOME`, in that order, or pass `--sdk DIR`
to any device command. Enable host virtualization and GPU acceleration.

```sh
python tools/emulator.py validate qa/emulator.json --design-md DESIGN.md
python tools/emulator.py up qa/emulator.json --cores 4 --memory 4096 --port 5580 --json
python tools/emulator.py status qa/emulator.json --json
python tools/emulator.py down qa/emulator.json
```

In a consuming checkout, copy the [example](../qa/emulator.json), set
`name` to the consuming project/repository name exactly, and invoke
`vendor/sill/tools/emulator.py` with your spec. The [validator](../tools/emulator.py)
defines version 1. Unknown fields and duplicate keys fail. Validation is offline.

- `name` uses ASCII letters, digits, underscores and hyphens, starting with
  a letter or digit, and must exactly match the canonical project name.
  Suffixes such as `QA`, `UI`, `_UI`, or `-Fold*` are rejected; keep one
  declared AVD per project and serialize operations. The shared resolver
  gives explicit `--expected-name NAME` first priority, then the tracked
  `qa/project-name` declaration, then the `git` `origin` URL repository name;
  declaration and origin must agree when both exist. It never falls back to
  the checkout directory or branch name, which may be renamed or a worktree,
  and fails closed when no trusted name is available. `product_policy.py --sources`
  accepts `--expected-name` and enforces the same check. The
  declaration is one project name line in `qa/project-name`; Sill tracks
  `Sill`. `system_image` is the SDK package ID. Select an ABI compatible with
  the host (use `arm64-v8a` on Apple silicon). Missing images download on
  first use.
- `display` gives the open pixel width and height, shared DPI and a folded
  rectangle starting at the top left. Width in dp equals pixels × 160 / DPI.
  `--design-md` checks both widths against [QA widths](../DESIGN.md#look-and-feel).
- `resources` sets inclusive CPU and RAM bounds and the data partition size
  in GiB. Defaults use the minima. Choose an even console port or omit it
  for automatic allocation. Startup defaults to `--no-window`. Use `--window`
  for interactive folding. Reuse requires the same
  image, display configuration and any requested port. CPU, RAM and window
  overrides take effect on the next cold start.
- `gpu` defaults to `hardware-required`. Every up checks the runtime hardware
  file and SurfaceFlinger, including on reuse. For software-only CI, explicitly
  pass `--allow-software-gpu`. A failed check never shuts down a reused AVD.
- Omit `provisions` to skip Shizuku. The example installs an official release
  after SHA-256 verification and starts its shell daemon. Review the URL and
  digest before use. Cache files live under `~/.cache/sill` or `--cache-dir DIR`
  outside the checkout. Pass `--apk FILE` to install a trusted app afterward.
  No app grants are issued.
- Optional `settings` apply on every up. Set `night` to `yes`, `no` or `auto`,
  `font_scale` to 0.5–2 and animation scales listed in `SCALES` to 0–10.

## Switching displays

The SDK's `pixel_fold` hardware profile creates two physical displays on the
API 35 example image. A generic hinge can report CLOSED while the application
still occupies the inner display. Delete and recreate the project AVD when
migrating an older hinge profile. Changing the hardware name alone can leave
a stale guest state map with both panels active. Configuration checks reject a
conflicting `hw.device.name` and `hw.sensor.hinge.resizable.*` keys; only the
SDK default `hw.sensor.hinge.resizable.config=1` is accepted. On API 35, `up`
checks the supported state map maps `CLOSED=0` and `OPENED=2` and requires the
current posture to be `CLOSED` or `OPENED`, rejecting half-open/rear modes and
legacy mappings. Every `up`, including reuse, requires exactly one physical
display with `state ON` and a `Physical size:` matching the folded or unfolded
spec with no `Override size:`.
These checks run before installing apps; a conflict leaves existing data intact.
Use the device panel's fold button or the same emulator console commands, with
the serial returned by `up`:

```sh
adb -s emulator-5580 emu fold
adb -s emulator-5580 shell wm size
adb -s emulator-5580 emu unfold
adb -s emulator-5580 shell wm size
```

Wait for the transition to settle before each read. Check the physical size
against the spec (1080×2520 closed and 2040×2520 open in the example) and
check that there is no override. A forced window size can center the app
on the wrong display and clip its edges in a panel stream. Reject that
capture and use a clean profile. Reacquire window coordinates after folding.

## Status and shutdown

Status reads the exact online AVD only. JSON reports `avd`, `serial` (null
when offline), `gpu_renderer` and `shizuku_running`. Up adds `reused`.
Down requests shutdown of a unique matching instance and preserves its data.
Errors go to stderr with nonzero exit. Run the [offline suite](../tests/emulator/check.py)
with `python -B tests/emulator/check.py`.

## Four-form UI geometry gate

The [UI gate runner](../tools/ui_gate.py) reuses the same `qa/emulator.json`
`pixel_fold` profile and `tools/emulator.py`, without network provisioning or
interactive folding. It accepts an unsigned app APK, either instrumentation
test source (`--test-source`) or a prebuilt unsigned test APK (`--test-apk`),
and a scenario JSON declaration. The run refuses to reuse an already running
AVD. It creates a temporary debug certificate, signs temp copies of both the
app APK and the independent instrumentation APK with that same certificate,
installs them, and removes its temporary directory afterward. The original
unsigned app APK is untouched; no probe code or extra permission enters the
delivered app.

```sh
python tools/ui_gate.py \
  --spec qa/emulator.json \
  --apk build/app-unsigned.apk \
  --test-source path/to/instrumentation \
  --scenario scenario.json \
  --out-dir "$QA_OUT"
```

Use `--test-apk build/test-unsigned.apk` instead of `--test-source` when the
test APK is already built. `--sdk`, `--cores`, `--memory`, `--port`, and
`--expected-name` pass through to the emulator tool. Software-only CI adds
`--allow-software-gpu`; local runs use hardware GPU acceleration by default.
The scenario's
`target_package`, `test_package`, `instrumentation`, `activity`, `anchors`,
and `non_overlapping` fields are validated strictly. Text anchors require
`max_lines`; `text` is an optional exact expected label, and `allow_ellipsis`
relaxes only the ellipsis check. View anchors accept only `id` and `kind`.
The [synthetic fixture](../tests/ui_gate/fixture/scenario.json) is a complete
example.

The gate always runs the four mandatory cells in order: `cover-light`,
`cover-dark`, `inner-light`, and `inner-dark` (`CLOSED` 1080×2520, `OPENED`
2040×2520, night no/yes for the example profile). After each fold or unfold
switch it reruns the emulator runtime gates for one active physical display,
posture mapping, and no `Override size`. Each cell runs the instrumentation
assertions on the main thread, verifies the actual window width in dp and
pixels plus the actual night mode match the cell, and cross-checks that every
declared anchor and non-overlap pair appears in the returned evidence with
passing geometry; missing, extra, duplicate, or failed evidence fails the
cell. It then captures a full-screen PNG and checks that it decodes, matches
the current form factor, and is not blank. Any missing cell, wrong posture,
wrong theme, blank image, or geometry failure exits nonzero. The
instrumentation waits for layout, the first draw, and composited frames, then
captures the full-screen PNG while the measured activity is still foreground;
the runner pulls and validates that capture. Success writes per-cell PNGs,
`app-ui-matrix.png` with labelled cells, and `report.json` to `--out-dir`;
keep those artifacts outside Git.

The runner creates an isolated temporary `ANDROID_AVD_HOME` (with matching
isolated Android user and emulator homes) inside its temporary work
directory and passes that environment to `emulator.py`, `avdmanager`, and the
emulator process. The AVD is created and booted there, so the user's global
`~/.android/avd` is never read or modified and no `*QA` or `*_UI` ghost AVDs
are created. It records the started emulator PID and port, treats `offline`
or `unauthorized` ADB entries as active, and waits for both the ADB entry and
process to exit. In its finalizer, the runner gracefully stops the AVD and
confirms shutdown before removing the temporary directory on success or
failure. If shutdown times out, it preserves the temporary AVD directory and
reports its path, serial, port, and PID instead of deleting it while a
process may still be running. It still lists active and retained packages on
the booted AVD and fails closed if either the scenario target package or test
package is already present, leaving existing app data untouched. Packages
installed by this run are uninstalled before the AVD it started is shut down.

The reusable platform-only base lives in
[`instrumentation/com/hezric/sill/UiGeometry.java`](../instrumentation/com/hezric/sill/UiGeometry.java)
and
[`UiGateInstrumentation.java`](../instrumentation/com/hezric/sill/UiGateInstrumentation.java).
It requires no Gradle or AndroidX dependency. Every required anchor must
exist uniquely, be attached and shown, have a positive alpha chain, positive
width, height, and padded content area, and have a visible rectangle equal to
its full bounds inside the window safe area. TextView anchors also require a
layout, no line count beyond `max_lines` or the view's own limit, no ellipsis
unless allowed, no clipped line bounds, and no truncated final line. Declared
non-overlapping pairs must not intersect; ancestor containment is allowed and
expected overlays are simply not declared as non-overlapping pairs. The
instrumentation reports the actual `screen_width_dp`, night mode, display and
window sizes, density, and every anchor's geometry for the runner and report.

Run the [static layout lint](../tools/ui_lint.py) on shared or app layouts to
flag horizontal `LinearLayout` nodes that mix a `match_parent` child with a
positive-`weight` sibling. The offline
[helper suite](../tests/ui_gate/check.py) covers lint rules, scenario
validation, PNG decoding, and matrix composition; `check.py` runs it and the
lint automatically.
