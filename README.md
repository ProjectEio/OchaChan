# Ocha Chan

Ocha Chan 是 Android 14 及以上设备上的 ARM64 应用宿主。引擎插件负责识别、导入和运行项目。功能插件可处理文字、输入及会话事件。具体能力取决于插件，识别出资源并不保证能完整运行。

## 安装与更新

1. 从[正式版发布页](https://github.com/ProjectEio/OchaChan/releases/latest) 下载 `Ocha.apk`。早期 demo 使用不同的开发签名，安装正式版前请先备份本地数据。
2. 在「工坊」按名称、引擎或文件特征查找插件。使用 1.0.1 正式版时，从「插件」页进入商店。也可以从[官方插件发布页](https://github.com/ProjectEio/OchaChan-Builtin-Plugins/releases/latest)下载单个 `.ocha`，在「插件」页点右上角的加号安装。
3. 启动时应用会查询更新、检查开发者证书吊销记录，再加载已验证的插件。可在「设置 → 检查更新」手动刷新。发现新版后由用户确认下载，安装前会校验摘要、包名、版本号及 Android 签名，再打开系统安装器。

首次使用插件需联网。更新源不可用时，最多沿用最近 7 天内验证过且尚未过期的签名清单。没有可用清单时暂停加载签名插件，恢复网络后请重新检查更新。开发者模式只对手动导入的本地 ZIP、动态库和指定路径开放，工坊下载始终验签。应用不会替用户安装游戏资源。

## 容器与插件（开发版）

- **容器**　导入游戏 ZIP 时可以手选封面。长按容器，点「封面来源」可更换图片、恢复自动匹配或固定使用默认封面。
- **插件**　已安装的引擎插件和功能插件按类别折叠。展开后可切换开关，点插件名称设置作用范围或卸载。安装了多个引擎时还可调整识别顺序。
- **工坊**　从[索引](https://github.com/ProjectEio/OchanChan-Plugin/releases/latest/download/manifest.json)查找、安装和更新插件。回到「插件」可以管理已安装的版本。
- **设置**　可调整主题、游戏封面来源、容器方案、按键布局和触感反馈，也可检查应用更新与证书状态。

导入时先用手选图片，再查找引擎指定的封面、游戏配置中的标题图或包内约定的封面文件。找不到可用图片时，应用会在后台请求随机插画。获取失败时显示本地默认封面，导入和启动游戏无需等待下载完成。

「设置 → 游戏封面」提供[栗次元](https://t.alcy.cc/)的竖屏、萌系和风景接口，以及[樱花二次元](https://www.dmoe.cc/)。默认使用竖屏接口。也可选择「仅使用本地图片」或填写直接返回 PNG、JPEG 或 WebP 的 HTTPS 地址（最多 8 MiB）。请求不会附加游戏名称或文件。图片缩略图保存在本机，切换来源不改变已保存的封面。

## 开发与发布

- [官方插件源码和发行包](https://github.com/ProjectEio/OchaChan-Builtin-Plugins) · [商店清单](https://github.com/ProjectEio/OchanChan-Plugin/releases/latest/download/manifest.json) · [投稿表单](https://github.com/ProjectEio/OchanChan-Plugin/issues/new?template=plugin.yml)
- [插件 SDK](sdk/README.md) 和[开发者证书申请、签名格式](sdk/signing.md)
- [发布和吊销操作说明](tools/RELEASE.md)
- [Ocha CI](https://github.com/ProjectEio/OchaChan/actions/workflows/demo.yml) 在 PR 和主分支推送时执行检查。手动构建生成保留 14 天的 `Ocha-demo-arm64`，使用临时开发签名。推送 `v*-demo*` 标签额外生成预发布草稿。生产密钥只在本机使用。

### 运行技术

项目探索引擎重写、FEX-Emu 与 LibShim、AOT 与 LibShim，以及从 IDA Pro 导出 C 后重编译的运行路径。
