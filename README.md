# Ocha Chan

Ocha Chan 可在 **Android 14 及以上的 ARM64 设备**上导入和运行本地游戏。引擎插件负责识别文件和运行游戏，功能插件可处理文字、输入和会话事件。游戏文件需自行准备。

## 首次使用

1. 从[正式版发布页](https://github.com/ProjectEio/OchaChan/releases/latest) 下载 `Ocha.apk`。早期 demo 使用不同的开发签名，安装正式版前请先备份本地数据。
2. 联网打开「插件 → 插件商店」，按游戏引擎或文件特征查找并安装插件。也可从[插件仓库](https://github.com/ProjectEio/OchanChan-Plugin) 下载 `.ocha`，在「安装插件」中直接选择文件，无需解压。
3. 导入游戏文件，查看容器的导入结果。「入口已验证」表示引擎找到了可启动的入口，实际支持范围见插件说明。「仅索引」表示已识别资源，当前无法启动游戏。

## 更新与离线使用

启动时会检查更新和证书吊销记录，再加载通过验证的插件。更新源不可用时，可用最近 7 天内验证过且仍有效的签名清单。清单不可用时会暂停加载签名插件。联网后，可在「设置 → 检查更新」重试。

应用更新需确认下载。打开系统安装器前会校验文件摘要、包名、版本号和 Android 签名。插件商店始终验签。开发者模式允许手动加载未签名的本地 ZIP 或动态库，请只加载可信文件。

## 开发与发布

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
