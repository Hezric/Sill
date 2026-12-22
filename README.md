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

Small Android apps written in pure Java often face an awkward choice: pull in
Jetpack Compose, Material 3, and a heavy Gradle stack just to draw a settings
screen, or copy-paste XML layouts, import validation, and Shizuku glue across
every repository until they drift apart.

Sill sits quietly underneath instead. It is a small Java source library for
Android 12 and later. On a phone or unfolded screen, one centered column keeps
controls in reading order, breathes more at the edges, and follows the system
theme. One application-owned allowlist checks both file-picker restores and
managed imports before anything is replaced. The UI stands on its own; Shizuku
support stays optional.

| | Sill | Compose / AndroidX stack | Copy-paste per repo |
| --- | :---: | :---: | :---: |
| Pure Java + Android SDK only | ✓ | ✗ | ✓ |
| Shared across apps without drift | ✓ | ✓ | ✗ |
| One allowlist for file & managed imports | ✓ | ✗ | ✗ |
| Adaptive light/dark & foldable column | ✓ | ✓ | ✗ |
| Optional Shizuku glue, zero perms by default | ✓ | ✗ | ✗ |
| Rich multi-screen design system | ✗ | ✓ | ✗ |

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

- [Design guide](DESIGN.md) — layout tokens, reading order, color roles, and accessibility rules.
- [Interface & build contract](docs/features/contracts.md) — view APIs, [settings format and validation](docs/features/contracts.md#l3--settings), optional transports, and [SDK / offline check setup](docs/features/contracts.md#l4--build).
