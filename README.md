<h1 align="center">Sill</h1>
<p align="center">A familiar place for settings, even as the screen unfolds.</p>
<p align="center">
  <a href="https://github.com/Hezric/Sill/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/Hezric/Sill/actions/workflows/ci.yml/badge.svg?branch=main"></a>
  <a href="LICENSE"><img alt="MIT" src="https://img.shields.io/badge/license-MIT-blue"></a><br>
  <a href="README.md">English</a> · <a href="README.zh-CN.md">简体中文</a>
</p>

Sill gives native Android apps a shared palette and spacing that follow the
window and the system theme. The v0.1.0 foundation includes resources and Java
interfaces. Components, settings transfers and the optional Shizuku adapter
still await implementation.

## Install

Pin this repository as a submodule at `vendor/sill`. Follow the
[build contract](docs/features/contracts.md#l4--build) to compile the resources
and interfaces into an Android 12 or later app.

## Use with an agent

```text
Pin https://github.com/Hezric/Sill to a verified commit. Integrate its resources and interfaces using the build contract, keep the MIT notice and run offline checks and the host build. Leave additional permissions disabled.
```

## Use

Choose spacing and color roles from the [design guide](DESIGN.md).
Read the [interface contract](docs/features/contracts.md) for settings and
permission boundaries. For offline verification use Python 3.11+, JDK 17,
Android SDK 35 and build tools 35.0.1. Set `JAVA_HOME` and `ANDROID_HOME`
and run these commands at the repository root.

```sh
python -B tools/test_product_policy.py
python -B check.py
```
