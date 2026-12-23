# Ocha

Ocha Chan 是一款 通用 Android ARM64 的各种软件宿主。

# 四大方向
## 1. 重写引擎
## 2. Fex-Emu + LibShim
## 3. Aot + LibShim
## 4. Ida Pro 导出C，重编译 + LibShim

## Demo 构建与分发

在 [Ocha CI](https://github.com/ProjectEio/OchaChan/actions/workflows/demo.yml) 选择 `main`，点击 **Run workflow**。测试通过后，下载 `Ocha-demo-arm64`，构建产物保留 14 天。手动构建不会创建 Release。

- `Ocha.apk` 适用于 Android 14 及以上的 ARM64 设备。CI 每次生成临时开发签名，不同构建可能无法覆盖安装。卸载前请备份数据。
- 解压 `plugins.zip`，查看 `plugins.csv` 中的支持范围，再在应用内导入需要的单个插件 ZIP。`remaining.csv` 列出尚未提供原生运行路径的插件。
- `sdk.zip` 包含插件 SDK 头文件和说明。`SHA256SUMS.txt` 用于校验下载内容，插件合集内另有逐包校验值。

PR 和 `main` 推送会运行构建工具测试、静态分析、原生测试和 Flutter 测试。推送形如 `v0.3.0-demo.1` 的 `v*-demo*` 标签会额外打包并创建预发布草稿。审核并发布主仓版本后，在 [插件仓库](https://github.com/ProjectEio/OchanChan-Plugin) 按相同标签导入单独的插件包。

CI 缓存 EasyRPG 和 TIC-80 的 ARM64 文件并在每次使用时检查 SHA-256。如果上游每日构建变化且缓存已过期，需核对新版本并更新 `tools/native_ports.py` 中的固定摘要，或在本地恢复已验证的缓存。
