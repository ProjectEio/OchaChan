# 正式版与证书维护

## 构建

在独立、干净的工作目录中使用 Windows、Flutter 3.50.3、JDK 21、Python 3.14、Clang 22、SCons 4.9.1 和 MSYS2。Android 组件版本、原生依赖和 CI 测试步骤见 [demo.yml](../.github/workflows/demo.yml)。仓库内仅保留公钥。签名目录应仅允许签名人员访问，并单独做加密离线备份。

```powershell
$env:OCHA_SIGNING_DIR = Join-Path $HOME '.ocha-chan/release'
python -m pip install cryptography==50.0.2 SCons==4.9.1
./tools/package.ps1 -HostOnly
python tools/release.py dist/stable --previous ../OchanChan-Plugin/channel.json
dart run tools/check_release.dart dist/stable
```

在发布前同步插件索引仓，保持其 `channel.json` 中的吊销记录和 1.0.0 客户端使用的插件列表。更新 `pubspec.yaml` 与 `lib/core/models.dart` 中的版本和构建号。打包命令检查 APK 的正式签名、包名和版本。将 `dist/stable/app/` 内的 APK、SDK、校验摘要上传到宿主的 `v<版本>` Release。核对远端附件后，将 `dist/stable/channel.json` 提交到索引仓主分支。

## 本机预览

在未设置 `OCHA_SIGNING_DIR` 的终端运行 `./tools/package.ps1 -Preview`，生成 `dist/preview/Ocha-preview.apk`。它使用开发签名和独立包名 `dev.ocha.preview`，可与正式版并排安装。预览版会刷新吊销列表，安装或更新插件时验签，只能用同一开发签名的预览包覆盖安装。此命令不会改写 `dist/Ocha.apk`。

## 插件发布

[官方插件仓](https://github.com/ProjectEio/OchaChan-Builtin-Plugins) 独立编译、签名、发布并提交上架 PR。第三方可通过[标准表单](https://github.com/ProjectEio/OchanChan-Plugin/issues/new?template=plugin.yml)或 PR 提交版本和下载直链。索引仓验签后发布[最新目录](https://github.com/ProjectEio/OchanChan-Plugin/releases/latest)，客户端自动为 GitHub 上的清单、APK、插件包选择下载线路。

持有当前清单和全部附件的本地副本时，还可以离线复核每个插件及其解压文件。

```powershell
dart run tools/check_store.dart ../OchanChan-Plugin/channel.json manifest.json ./packages
```

设备冒烟测试使用单独的开发签名 APK 和空白测试设备。将 Flutter 入口设为 `tests/android/store_smoke.dart`，在当前签名清单已经包含本版宿主时运行。测试会从公开索引下载 Ink，在临时目录验证 ZIP 分离签名、离线加载、重复更新拦截、安装包篡改检测和证书吊销。日志标记为 `OCHA_STORE_TEST`。正式版始终使用 `lib/main.dart`。

## 密钥与授权

- `android.p12`、`android.pass` 用于 APK 更新，别名为 `ocha`。不要替换已发布应用的签名身份。
- `root.key` 负责签发二级证书和更新清单。核对 `root.pub`、SDK 公钥和 `lib/core/release_key.dart` 一致。
- `official.key` 与 `official.cert` 只签署经授权的官方插件 ID。新增 ID 或更换证书前确认授权范围。不要向开发者发送私钥或把签名目录放进 CI。

收到申请后核对开发者身份、源码、ID 所有权和类别。功能插件使用 `plugin`，引擎插件使用 `engine`。证书可重复传入 `--id` 指定多个授权 ID。只返回生成的证书。

```powershell
$keys = $env:OCHA_SIGNING_DIR
python tools/signing.py issue --root "$keys/root.key" --public developer.pub --name Example --id example --kind plugin --days 365 developer.cert
```

## 更新吊销列表

清单有效期为 180 天，过期前用 `--refresh` 续签并提交插件仓库。吊销时将下列占位序列号换成真实 32 位小写十六进制值。吊销记录在后续清单中永久保留，已安装的插件会在下次成功检查时被禁用。

```powershell
$channel = '../OchanChan-Plugin/channel.json'
python tools/release.py $channel --previous $channel --revoke 0123456789abcdef0123456789abcdef
python tools/release.py $channel --previous $channel --refresh
```

如仅需续签，只运行第二条 Python 命令。发布前确认没有从旧版本恢复已经吊销的证书。
