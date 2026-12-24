# Ocha Chan

Android 14+ ARM64 本地游戏导入与运行宿主。Release APK 内置签名后的官方插件整合包，首次启动解压到标准插件目录，支持完全离线使用与本地 `.ocha` 导入。

- [正式版 APK](https://github.com/ProjectEio/OchaChan/releases/latest)
- [官方插件](https://github.com/ProjectEio/OchaChan-Builtin-Plugins/releases/latest)
- [插件商店索引](https://github.com/ProjectEio/OchaChan-Plugin/releases/latest/download/manifest.json)
- [投稿插件](https://github.com/ProjectEio/OchaChan-Plugin/issues/new?template=plugin.yml)

## 构建与检查（Windows）

依赖与工具版本见 [.github/workflows/demo.yml](.github/workflows/demo.yml)。

```powershell
flutter pub get --enforce-lockfile
python -B -m unittest tests.test_builtin_bundle tests.test_demo tests.test_release tests.test_signing
flutter analyze --no-pub
flutter test --no-pub --reporter expanded
./tools/package.ps1 -HostOnly -BundlePlugins
```

插件源码与回归测试位于 [OchaChan-Builtin-Plugins](https://github.com/ProjectEio/OchaChan-Builtin-Plugins)。

## 插件配置

插件和引擎通过 `ocha_ui`、`ocha_toggle`、`ocha_slider`、`ocha_select` 注册运行时控件。插件清单使用两个正式字段声明配置归属：

```ini
ui_global=101,102
ui_container=201,202
```

全局项保存在全局预设中，容器项保存在容器设置中。运行时侧栏调整控件值后会自动写入对应范围，插件和引擎使用同一套流程。
