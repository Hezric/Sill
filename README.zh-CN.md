<div align="center">
  <h1>🪟 Sill</h1>
  <p>一方安静的原生窗台，屏幕展开，设置仍在原处。</p>
  <p>
    <a href="https://github.com/Hezric/Sill/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/Hezric/Sill/actions/workflows/ci.yml/badge.svg?branch=main"></a>
    <a href="https://github.com/Hezric/Sill/releases/latest"><img alt="源码包" src="https://img.shields.io/badge/source-GitHub-blue"></a>
    <a href="LICENSE"><img alt="MIT" src="https://img.shields.io/badge/license-MIT-blue"></a>
  </p>
  <p><a href="README.md">English</a> · 简体中文</p>
</div>

Sill 是一套面向 Android 12 及以上的纯 Java 原生源码库。它为小型设置应用提供安静、统一的基础——不必为了几页设置背上重型框架，也不必把校验逻辑和系统胶水代码到处复制粘贴。

## 核心组件与能力

应用将 Sill 固定为源码子模块，按需引入对应层次：

```mermaid
flowchart LR
  App["你的 Android 应用 · 白名单与状态"] --> UI["原生界面 · 自适应舞台与控制面板"]
  App --> Codec["JsonCodec · org.json 严格校验"]
  SAF["文件选择 (SAF)"] --> Codec
  Dump["受管广播 (DUMP)"] --> Codec
  App -. "可选接入" .-> Shizuku["ShizukuAccess · shell UID 2000"]
```

| 组件 | 提供的零件 | 落到应用里的体验与能力 |
| --- | --- | --- |
| 原生界面（`AdaptiveScreen`、`Expressive`、`NativeComponents`） | 主舞台、常用操作和底部抽屉，展开后设置常驻右栏 | 切换模式、逐格调节数值或管理授权时，仍能看见预览 |
| 设置编解码（`JsonCodec`、`Settings`） | 基于 `org.json` 的紧凑格式校验与读写，由应用定义字段白名单 | 在替换旧状态前拦住未知字段、越界值与损坏文档；导入失败时原样保留已有设置 |
| 导入导出通道（`SafTransfer`、`ConfigBroadcast`） | 用户文件选择器（SAF）与可选的 `DUMP` 权限受管广播 | 手动恢复与批量导入共用同一套白名单校验，原子替换、无需存储权限 |
| 可选 Shizuku 桥（`ShizukuAccess`） | 仅接受 shell UID `2000` 的生命周期适配层 | 完全按需接入——不需要的应用可以直接省略，默认零额外权限 |
| 共享门禁（`tools/product_policy.py`、`check.py`） | 离线校验 `org.json` 使用、构建版本、设备时区与 `sill_*` 资源归属 | 让各应用共享同一套契约，避免复制资源后逐渐走样 |

## 接入

将[最新发布版本](https://github.com/Hezric/Sill/releases/latest)固定为 `vendor/sill` 子模块，再按[构建契约](docs/features/contracts.md#l4--build)将资源和选用的 Java 源码编入 Android 12 及以上应用。

## 交给智能体

把下面这段话交给你的编程助手。

```text
将 https://github.com/Hezric/Sill 固定到经过验证的提交，按构建契约接入资源和接口，保留 MIT 声明。运行离线检查并验证应用能够编译。不要启用额外权限。
```

## 验证

准备好本地工具链后，在仓库根目录运行：

```sh
python -B tools/test_product_policy.py
python -B check.py
```

## 深入阅读

- [设计规范](DESIGN.md) — 阅读顺序、视觉层次与无障碍体验。
- [接口与构建契约](docs/features/contracts.md) — 视图接口、[设置格式与校验边界](docs/features/contracts.md#l3--settings)、可选通道，以及 [SDK 与离线验证环境](docs/features/contracts.md#l4--build)。
- [折叠屏模拟器](docs/emulator.md) — 在两种窗口宽度下验收，可选装 Shizuku。
