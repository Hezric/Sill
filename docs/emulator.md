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

In a consuming checkout, copy the [example](../qa/emulator.json), choose
a dedicated AVD name and invoke `vendor/sill/tools/emulator.py` with your
spec. The [validator](../tools/emulator.py) defines version 1. Unknown
fields and duplicate keys fail. Validation is offline.

- `name` uses ASCII letters, digits, underscores and hyphens, starting with
  a letter or digit. Use a unique name per image and serialize operations.
  `system_image` is the SDK package ID. Select an ABI compatible with the
  host (use `arm64-v8a` on Apple silicon). Missing images download on first use.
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
still occupies the inner display. Choose a new AVD name when migrating an
older hinge profile. Changing the hardware name alone can leave a stale
guest state map with both panels active. Configuration checks reject a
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
