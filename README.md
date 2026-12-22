<h1 align="center">🪟 Sill</h1>
<p align="center">A familiar place for settings, even as the screen unfolds.</p>
<p align="center">
  <a href="https://github.com/Hezric/Sill/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/Hezric/Sill/actions/workflows/ci.yml/badge.svg?branch=main"></a>
  <a href="https://github.com/Hezric/Sill/releases/latest"><img alt="Source ZIP" src="https://img.shields.io/badge/source-GitHub-blue"></a>
  <a href="LICENSE"><img alt="MIT" src="https://img.shields.io/badge/license-MIT-blue"></a><br>
  <a href="README.md">English</a> · <a href="README.zh-CN.md">简体中文</a>
</p>

Sill is a Java source library for Android settings screens. When a phone
unfolds, the controls stay in reading order. The page gains space at the
edges and follows the system theme.

An app can offer both a file picker and a managed import without maintaining
two sets of validation rules. The app defines which settings may travel.
Sill checks both routes against that list before replacing anything.
The UI works on its own, and Shizuku support is optional.

## Install

Pin the [latest release](https://github.com/Hezric/Sill/releases/latest) as a submodule at `vendor/sill`. Follow the
[build contract](docs/features/contracts.md#l4--build) to compile the resources
and selected Java sources into an Android 12 or later app.

## Use with an agent

```text
Pin https://github.com/Hezric/Sill to a verified commit. Integrate its resources and interfaces using the build contract, keep the MIT notice and run offline checks and the host build. Leave additional permissions disabled.
```

## Use

Choose spacing and color roles from the [design guide](DESIGN.md).
Read the [interface contract](docs/features/contracts.md) for settings and
permission boundaries. For offline verification use Python 3.11+, JDK 17,
Android SDK 35 and build tools 35.0.1. Set `JAVA_HOME` and `ANDROID_HOME`
and point `SILL_ORG_JSON_JAR` at the [JVM test jar](https://repo.maven.apache.org/maven2/org/json/json/20240303/json-20240303.jar).
The checks verify its SHA-256 offline. Keep exported JSON compact and unchanged.
Indentation or a final newline will invalidate the document.

Run these commands at the repository root.

```sh
python -B tools/test_product_policy.py
python -B check.py
```
