<div align="center">
  <h1>🪟 Sill</h1>
  <p>A quiet native sill for Android settings—steady as the screen unfolds.</p>
  <p>
    <a href="https://github.com/Hezric/Sill/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/Hezric/Sill/actions/workflows/ci.yml/badge.svg?branch=main"></a>
    <a href="https://github.com/Hezric/Sill/releases/latest"><img alt="Source ZIP" src="https://img.shields.io/badge/source-GitHub-blue"></a>
    <a href="LICENSE"><img alt="MIT" src="https://img.shields.io/badge/license-MIT-blue"></a>
  </p>
  <p>English · <a href="README.zh-CN.md">简体中文</a></p>
</div>

Sill is a small Java source library for Android 12 and later. It gives native
settings apps one calm, consistent foundation—without pulling in a heavy UI
framework or duplicating validation and system glue across repositories.

## Core modules

An app pins Sill as a source submodule and includes only the layers it needs:

```mermaid
flowchart LR
  App["Your Android app · allowlist & state"] --> UI["Native UI · adaptive stage and controls"]
  App --> Codec["JsonCodec · strict org.json rules"]
  SAF["File picker (SAF)"] --> Codec
  Dump["Managed broadcast (DUMP)"] --> Codec
  App -. "optional" .-> Shizuku["ShizukuAccess · shell UID 2000"]
```

| Module | What it provides | What it brings to your app |
| --- | --- | --- |
| Native UI (`AdaptiveScreen`, `Expressive`, `NativeComponents`) | A stage, quick controls and a settings sheet that opens into a second pane | Keep the preview in view while choosing a mode, adjusting a stepped value or managing access |
| Settings codec (`JsonCodec`, `Settings`) | Strict compact `org.json` encoder/decoder with an application-owned allowlist | Rejects unknown keys, invalid ranges, and malformed input before replacing state; failed imports leave previous settings intact |
| Transports (`SafTransfer`, `ConfigBroadcast`) | File-picker restore/export (SAF) and optional `DUMP`-gated managed broadcast | Both user-picked files and managed imports pass the exact same allowlist check, with atomic replacement and no storage permissions |
| Optional Shizuku bridge (`ShizukuAccess`) | Typed lifecycle adapter for shell UID `2000` | Opt-in only—apps that don't need Shizuku omit it completely and carry zero extra permissions |
| Shared gates (`tools/product_policy.py`, `check.py`) | Offline checks for `org.json` usage, build metadata, device timezone, and shared `sill_*` resources | Keeps sibling apps aligned on the same contracts and prevents copied resources from drifting |

## Install

Pin the [latest release](https://github.com/Hezric/Sill/releases/latest) as a
submodule at `vendor/sill`. Follow the
[build contract](docs/features/contracts.md#l4--build) to compile its resources
and selected Java sources into an Android 12 or later app.

## Use with an agent

Give your coding agent this prompt.

```text
Pin https://github.com/Hezric/Sill to a verified commit. Integrate its resources and interfaces using the build contract, keep the MIT notice, and run offline checks and the host build. Leave additional permissions disabled.
```

## Verify

Run these commands from the repository root once your local toolchain is set up.

```sh
python -B tools/test_product_policy.py
python -B check.py
```

## Go deeper

- [Design guide](DESIGN.md) — reading order, visual hierarchy and accessibility.
- [Interface & build contract](docs/features/contracts.md) — view APIs, [settings format and validation](docs/features/contracts.md#l3--settings), optional transports, and [SDK / offline check setup](docs/features/contracts.md#l4--build).
- [Foldable emulator](docs/emulator.md) — run both window sizes with optional Shizuku.
