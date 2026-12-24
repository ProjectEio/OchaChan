# Ocha Chan 插件签名规范 v1

正式版适用于 Android 14 及以上的 ARM64 设备，插件 ABI 为 8。安装插件意味着允许其原生代码在宿主进程内运行。证书证明发布者身份和授权范围，无法隔离插件的运行权限。

## 申请开发者证书

使用 Python 3.12 及以上版本，在 SDK 解压目录运行以下命令。请将 `tools/signing.py` 和 `tools/plugin_manifest.py` 保留在同一目录。把密钥目录放在只有本人可以访问、不会同步到 Git 的位置。

```powershell
python -m pip install "cryptography>=41"
python tools/signing.py keygen "$HOME/.ocha-developer"
```

通过 [插件仓库的证书申请入口](https://github.com/ProjectEio/OchanChan-Plugin/issues/new?template=certificate.yml) 提交 `developer.pub`、开发者名称、插件 ID、类别及项目链接。请保留 `developer.key`，切勿上传私钥。维护者审核后提供根密钥签发的 `developer.cert`。证书只能签署获批的 ID 和类别，不能签发其他证书、宿主更新或吊销列表。

| 类别 | ocha.ini | SDK 注册类型 |
| --- | --- | --- |
| 引擎插件 | `kind=engine` | `OCHA_ENGINE` |
| 功能插件 | `kind=plugin` | `OCHA_EXTENSION` |

插件 ZIP 根目录需有 UTF-8 的 `ocha.ini` 和 `<id>.so`，可另含同目录依赖库及 `assets/`。不允许外部 `path`、路径跳转和链接。最多 512 项，展开后不超过 32 MiB。

ID 以小写英文字母开头，最多 60 个字符，可含小写英文字母、数字、连字符和下划线。`auto` 和 `direct` 是保留字。清单每行写一个 `字段=值`，字段名两侧不能有空白，同一字段只能出现一次。值里可以包含等号。

以下是功能插件的最小清单。

```ini
id=example
name=Example
kind=plugin
version=1.0.0
abi=8
entry=example.so
description=示例功能插件
```

## 签名与验证

从 [插件仓库](https://github.com/ProjectEio/OchanChan-Plugin) 获取当前的 `channel.json`。使用从官方 SDK 独立取得的 `sdk/root.pub` 校验证书，不接受插件作者自行提供的根公钥。

```powershell
python tools/signing.py sign --anchor sdk/root.pub --key "$HOME/.ocha-developer/developer.key" --cert developer.cert example.zip example.ocha
python tools/signing.py verify --anchor sdk/root.pub --channel channel.json example.ocha
```

保留标准 ZIP 格式时，使用当前仓库中的签名工具生成同名的 `.zip.sig`。1.0.0 发行包附带的旧 SDK 只提供 `.ocha` 命令。

```powershell
python tools/signing.py sign --detached --anchor sdk/root.pub --key "$HOME/.ocha-developer/developer.key" --cert developer.cert example.zip
python tools/signing.py verify --anchor sdk/root.pub --channel channel.json example.zip
```

## 发布和更新

在自己的仓库发布公开 Release，上传 `example.ocha` 或同时上传 `example.zip` 和 `example.zip.sig`。通过[上架表单](https://github.com/ProjectEio/OchanChan-Plugin/issues/new?template=plugin.yml)或 PR 提交插件 ID、`ocha.ini` 中的三段式版本及安装文件直链。更新时递增版本，保留原 Release 附件。索引仓会独立下载、验签并生成新的[商店清单](https://github.com/ProjectEio/OchanChan-Plugin/releases/latest/download/manifest.json)。

新版商店会自动为 GitHub 发行附件和索引选择线路。镜像仅负责传输，客户端在安装或更新插件时核验证书链、原始 `ocha.ini`、包签名、ZIP 和解压文件。保留 ZIP 格式时，签名材料随清单下发。需要离线传递单个安装文件时，请选用 `.ocha`。

本地调试时可在设置中开启开发者模式，手动导入 ZIP、动态库或指定路径。关闭后这些未签名项目将被隐藏。商店下载始终验签。

## 文件格式

| 偏移 | 长度 | 内容 |
| --- | --- | --- |
| 0 | 8 | 魔术头 `4F 43 48 41 01 0D 0A 1A` |
| 8 | 4 | 无符号小端头部长度 N，最大 256 KiB |
| 12 | N | UTF-8 JSON，包含 `certificate` 和 `package` 两个签名对象 |
| 12 + N | 剩余全部 | 原始 ZIP，最大 40 MiB |

`.zip.sig` 的内容与偏移 12 处的 N 字节头部相同。签名工具按字段名排序，使用无缩进、无额外空格的 UTF-8 JSON 编码。发布后不要重排头部或重新压缩 ZIP。

签名对象的 `data` 和 `signature` 分别是原始 UTF-8 JSON 字节和 Ed25519 签名的标准 Base64。签名输入为 ASCII 的 `OchaChan/v1/<role>`、一个零字节和原始数据字节。角色严格区分 `channel`、`certificate`、`package`。根密钥签署前两类，开发者密钥只签署最后一类。时间为 UTC Unix 秒，过期时间不包含端点。

证书绑定序列号、开发者公钥、授权 ID 和类别、起止时间。包签名绑定证书序列号、插件身份、ABI、版本、ZIP 大小和 SHA-256，以及每个解压文件的 SHA-256。撤销时请提交公开证书的序列号和原因。安装成功后，宿主在应用私有目录保存插件 ID、类别、版本和证书序列号。启动时使用本地记录加载插件，并随应用更新在后台刷新签名吊销列表。命中列表的插件不能再加载。证书有效期、包签名和解压文件摘要只在安装或更新插件时校验。
