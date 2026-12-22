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

纯 Java 写的 Android 小应用，常常面临一个两难选择：为了画几页设置，背上 Jetpack Compose、Material 3 和臃肿的 Gradle 依赖；或者干脆把 XML 布局、配置校验和 Shizuku 胶水代码复制到每个仓库里，任由它们慢慢走样。

Sill 选择安静地托在下面。它是一套面向 Android 12 及以上的纯 Java 原生源码库。无论手机折叠还是展开，单列居中页面都保持原有阅读顺序，两侧随窗口舒展留白，色彩跟随系统深浅主题。应用只需定义一次允许迁移的字段，文件选择恢复和批量导入都会共用同一套校验，确认无误才替换旧设置。界面可以单独使用，Shizuku 适配器按需接入。

| | Sill | Compose / AndroidX 全家桶 | 各仓手工复制粘贴 |
| --- | :---: | :---: | :---: |
| 仅依赖纯 Java 与 Android SDK | ✓ | ✗ | ✓ |
| 多应用共用，不再各自走样 | ✓ | ✓ | ✗ |
| 文件恢复与批量导入共用一份白名单 | ✓ | ✗ | ✗ |
| 深浅主题与折叠屏单列自适应 | ✓ | ✓ | ✗ |
| 可选 Shizuku 接入，默认零额外权限 | ✓ | ✗ | ✗ |
| 复杂多屏设计系统与动效生态 | ✗ | ✓ | ✗ |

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

- [设计规范](DESIGN.md) — 布局尺寸、阅读顺序、色彩角色与无障碍要求。
- [接口与构建契约](docs/features/contracts.md) — 视图接口、[设置格式与校验边界](docs/features/contracts.md#l3--settings)、可选通道，以及 [SDK 与离线验证环境](docs/features/contracts.md#l4--build)。
