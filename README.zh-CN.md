<h1 align="center">🪟 Sill</h1>
<p align="center">屏幕展开，熟悉的设置还在原处。</p>
<p align="center">
  <a href="https://github.com/Hezric/Sill/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/Hezric/Sill/actions/workflows/ci.yml/badge.svg?branch=main"></a>
  <a href="https://github.com/Hezric/Sill/releases/latest"><img alt="Source ZIP" src="https://img.shields.io/badge/source-GitHub-blue"></a>
  <a href="LICENSE"><img alt="MIT" src="https://img.shields.io/badge/license-MIT-blue"></a><br>
  <a href="README.md">English</a> · <a href="README.zh-CN.md">简体中文</a>
</p>

Sill 是一套用 Java 写的 Android 原生设置页源码库。手机展开时，页面两侧留出更多空白，控件仍按原来的顺序排列。系统切换深浅色，页面也跟着变。

同一份设置，用户可以从文件里恢复，管理员也可以批量导入。应用只需定义一次哪些字段可以迁移，Sill 会在替换旧设置前对两条路径做同样的校验。界面组件可以单独使用，Shizuku 适配器按需接入。

## 接入

将[最新发布版本](https://github.com/Hezric/Sill/releases/latest)固定为 `vendor/sill` 子模块。按[构建契约](docs/features/contracts.md#l4--build)把资源和选用的 Java 源码编入应用。最低支持 Android 12。

## 交给助手

```text
将 https://github.com/Hezric/Sill 固定到经过验证的提交，按构建契约接入资源和接口，保留 MIT 声明。运行离线检查并验证应用能编译。不要启用额外权限。
```

## 使用

从[设计规范](DESIGN.md)选择布局尺寸和色彩角色。查看[接口契约](docs/features/contracts.md)了解设置白名单和权限边界。
本地验证需要 Python 3.11+、JDK 17、Android SDK 35 和构建工具 35.0.1。设置 `JAVA_HOME` 和 `ANDROID_HOME`，并将 `SILL_ORG_JSON_JAR` 指向 [JVM 测试包](https://repo.maven.apache.org/maven2/org/json/json/20240303/json-20240303.jar)。离线检查会核对它的 SHA-256。导出的 JSON 请保留紧凑格式，添加缩进或末尾换行都会导致导入失败。

在仓库根目录运行以下命令。

```sh
python -B tools/test_product_policy.py
python -B check.py
```
