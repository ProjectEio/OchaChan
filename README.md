# Ocha Chan

Android 14+ ARM64 本地游戏导入与运行宿主。

## 下载与使用

- [正式版 APK](https://github.com/ProjectEio/OchaChan/releases/latest)
- [官方插件](https://github.com/ProjectEio/OchaChan-Builtin-Plugins/releases/latest)
- [插件商店索引](https://github.com/ProjectEio/OchanChan-Plugin/releases/latest/download/manifest.json)
- [投稿插件](https://github.com/ProjectEio/OchanChan-Plugin/issues/new?template=plugin.yml)

安装 APK 后在「工坊」安装插件，或下载 `.ocha` 手动导入，再导入自行准备的游戏文件。

内置插件源码和插件构建均在 `F:\OchaChan\OchaChan-Builtin-Plugins` 维护，本仓库不再保存 `plugins` 源码目录。

## 本地检查（Windows）

依赖与工具版本见 [.github/workflows/demo.yml](.github/workflows/demo.yml)。

```powershell
flutter pub get --enforce-lockfile
python -B -m unittest discover -s tests -p 'test_*.py'
flutter analyze --no-pub
flutter test --no-pub --reporter expanded
```

插件源码和插件回归检查请在 `F:\OchaChan\OchaChan-Builtin-Plugins` 中执行。
