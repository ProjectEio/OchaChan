# Ocha Chan

Ocha Chan 是 Android 14 及以上设备上的 ARM64 应用宿主。引擎插件负责识别、导入和运行项目。功能插件可处理文字、输入及会话事件。具体能力取决于插件，识别出资源并不保证能完整运行。

## 安装与更新

1. 从[正式版发布页](https://github.com/ProjectEio/OchaChan/releases/latest) 下载 `Ocha.apk`。早期 demo 使用不同的开发签名，安装正式版前请先备份本地数据。
2. 在「插件」页打开商店，按类别或文件特征查找插件。也可以从[插件目录](https://github.com/ProjectEio/OchanChan-Plugin/releases/latest)下载单个 `.ocha`，直接在应用内导入。
3. 启动时应用会查询更新、检查开发者证书吊销记录，再加载已验证的插件。可在「设置 → 检查更新」手动刷新。发现新版后由用户确认下载，安装前会校验摘要、包名、版本号及 Android 签名，再打开系统安装器。

首次使用插件需联网。更新源不可用时，最多沿用最近 7 天内验证过且尚未过期的签名清单。没有可用清单时暂停加载签名插件，恢复网络后请重新检查更新。开发者模式只对手动导入的本地 ZIP、动态库和指定路径开放，商店始终验签。应用不会替用户安装游戏资源。

## 开发与发布

- [官方插件源码和发行包](https://github.com/ProjectEio/OchaChan-Builtin-Plugins) · [商店清单](https://github.com/ProjectEio/OchanChan-Plugin/releases/latest/download/manifest.json) · [投稿表单](https://github.com/ProjectEio/OchanChan-Plugin/issues/new?template=plugin.yml)
- [插件 SDK](sdk/README.md) 和[开发者证书申请、签名格式](sdk/signing.md)
- [发布和吊销操作说明](tools/RELEASE.md)
- [Ocha CI](https://github.com/ProjectEio/OchaChan/actions/workflows/demo.yml) 在 PR 和主分支推送时执行检查。手动构建生成保留 14 天的 `Ocha-demo-arm64`，使用临时开发签名。推送 `v*-demo*` 标签额外生成预发布草稿。生产密钥只在本机使用。

### 运行技术

项目探索引擎重写、FEX-Emu 与 LibShim、AOT 与 LibShim，以及从 IDA Pro 导出 C 后重编译的运行路径。
