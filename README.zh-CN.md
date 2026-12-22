<h1 align="center">Sill</h1>
<p align="center">屏幕展开，熟悉的设置还在原处。</p>
<p align="center">
  <a href="https://github.com/Hezric/Sill/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/Hezric/Sill/actions/workflows/ci.yml/badge.svg?branch=main"></a>
  <a href="LICENSE"><img alt="MIT" src="https://img.shields.io/badge/license-MIT-blue"></a><br>
  <a href="README.md">English</a> · <a href="README.zh-CN.md">简体中文</a>
</p>

Sill 为原生 Android 应用提供一套随窗口宽度和系统配色变化的设计资源。
v0.1.0 目前提供资源与 Java 接口。组件、设置传输和可选的 Shizuku 适配器尚待实现。

## 接入

将仓库固定为 `vendor/sill` 子模块。按[构建契约](docs/features/contracts.md#l4--build)把资源和接口编入应用。最低支持 Android 12。

## 交给助手

```text
将 https://github.com/Hezric/Sill 固定到经过验证的提交，按构建契约接入资源和接口，保留 MIT 声明。运行离线检查并验证应用能编译。不要启用额外权限。
```

## 使用

从[设计规范](DESIGN.md)选择布局尺寸和色彩角色。查看[接口契约](docs/features/contracts.md)了解设置白名单和权限边界。
本地验证需要 Python 3.11+、JDK 17、Android SDK 35 和构建工具 35.0.1。设置 `JAVA_HOME` 和 `ANDROID_HOME` 后，在仓库根目录运行以下命令。

```sh
python -B tools/test_product_policy.py
python -B check.py
```
