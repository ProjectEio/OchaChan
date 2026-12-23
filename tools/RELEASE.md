# 正式版与证书维护

## 构建

在独立、干净的工作目录中使用 Windows、Flutter 3.50.3、JDK 21、Python 3.14、Clang 22、SCons 4.9.1 和 MSYS2。Android 组件版本、原生依赖和 CI 测试步骤见 [demo.yml](../.github/workflows/demo.yml)。仓库内仅保留公钥。签名目录应仅允许签名人员访问，并单独做加密离线备份。

```powershell
$env:OCHA_SIGNING_DIR = Join-Path $HOME '.ocha-chan/release'
python -m pip install cryptography==50.0.2 SCons==4.9.1
./tools/package.ps1
python tools/release.py dist/stable --previous ../OchanChan-Plugin/channel.json
dart run tools/check_release.dart dist/stable
```

初次发行 1.0.0 没有历史清单，省略 `--previous`。后续发布先同步插件仓库，保留所有吊销序列号。更新 `pubspec.yaml` 和 `lib/core/models.dart` 的版本及递增构建号。正式打包会检查 Android 签名和包版本。审核产物，主仓上传 `app/` 中的 APK、SDK 与摘要。插件仓同标签上传 `plugins/` 中的完整文件集。核对远端附件后将签名的 `channel.json` 同步至插件仓 main。应用只信任内置根公钥验证通过的清单。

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
