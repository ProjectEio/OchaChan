# Ocha Chan

Ocha Chan 可在 **Android 14 及以上的 ARM64 设备**上导入和运行本地游戏。引擎插件负责识别文件和运行游戏，功能插件可处理文字、输入和会话事件。游戏文件需自行准备。

## 首次使用

1. 从[正式版发布页](https://github.com/ProjectEio/OchaChan/releases/latest) 下载 `Ocha.apk`。早期 demo 使用不同的开发签名，安装正式版前请先备份本地数据。
2. 在「工坊」按名称、引擎或文件特征查找插件。使用 1.0.1 正式版时，从「插件」页进入商店。也可以从[官方插件发布页](https://github.com/ProjectEio/OchaChan-Builtin-Plugins/releases/latest)下载单个 `.ocha`，在「插件」页点右上角的加号安装。
3. 导入游戏文件。「入口已验证」表示引擎找到了可启动的入口，实际支持范围见插件说明。「仅索引」表示已识别资源，当前无法启动游戏。

## 更新与离线使用

启动后，应用在后台检查更新并刷新吊销列表。已安装插件可以离线使用。应用只比对安装时保存的证书编号，命中吊销列表的插件会停用。打开插件页、导入游戏和运行游戏时都不重复验签。

安装或更新插件时，应用会验证开发者证书、包签名和文件摘要。更新服务不可用时，可使用最近 7 天内验证过且尚未过期的清单。没有可用清单时，请先联网，在「设置」中检查更新。开发者模式允许手动加载未签名的本地 ZIP 和动态库，工坊下载始终验签。

发现应用新版后，用户确认才会下载。应用会先校验文件摘要、包名、版本号和 Android 签名，再打开系统安装器。

## 容器与插件（开发版）

- **容器**　导入游戏 ZIP 时可以手选封面。长按容器，点「封面来源」可更换图片、恢复自动匹配或固定使用默认封面。
- **插件**　已安装的引擎插件和功能插件按类别折叠。展开后可切换开关，点插件名称设置作用范围或卸载。安装了多个引擎时还可调整识别顺序。
- **工坊**　从[索引](https://github.com/ProjectEio/OchanChan-Plugin/releases/latest/download/manifest.json)查找、安装和更新插件。回到「插件」可以管理已安装的版本。
- **设置**　可调整主题、游戏封面来源、容器方案、按键布局和触感反馈，也可检查应用更新与吊销记录。

导入时先用手选图片，再查找引擎指定的封面、游戏配置中的标题图或包内约定的封面文件。找不到可用图片时，应用会在后台请求随机插画。获取失败时显示本地默认封面，导入和启动游戏无需等待下载完成。

「设置 → 游戏封面」提供[栗次元](https://t.alcy.cc/)的竖屏、萌系和风景接口，以及[樱花二次元](https://www.dmoe.cc/)。默认使用竖屏接口。也可选择「仅使用本地图片」或填写直接返回 PNG、JPEG 或 WebP 的 HTTPS 地址（最多 8 MiB）。请求不会附加游戏名称或文件。图片缩略图保存在本机，切换来源不改变已保存的封面。

## 开发与发布

- [官方插件源码和发行包](https://github.com/ProjectEio/OchaChan-Builtin-Plugins) · [商店清单](https://github.com/ProjectEio/OchanChan-Plugin/releases/latest/download/manifest.json) · [投稿表单](https://github.com/ProjectEio/OchanChan-Plugin/issues/new?template=plugin.yml)
- [插件 SDK](sdk/README.md) 和[开发者证书申请、签名格式](sdk/signing.md)
- [发布和吊销操作说明](tools/RELEASE.md)
- [Ocha CI](https://github.com/ProjectEio/OchaChan/actions/workflows/demo.yml) 在 PR 和主分支推送时执行检查。手动构建生成保留 14 天的 `Ocha-demo-arm64`，使用临时开发签名。推送 `v*-demo*` 标签额外生成预发布草稿。生产密钥只在本机使用。

### Windows 本地检查

工具版本和依赖见 [CI 配置](.github/workflows/demo.yml)。原生测试会生成 Flutter 测试需要的动态库、插件包和样例文件，请按顺序运行。

```powershell
flutter pub get --enforce-lockfile
python -B -m unittest discover -s tests -p 'test_*.py'
flutter analyze --no-pub
python -B tools/build.py --test
flutter test --no-pub --reporter expanded
```
