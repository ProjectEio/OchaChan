# 17 个资源插件的原生执行验证

本轮在 Windows 上测试，四个插件合计 19 个可启动的自建场景、69 个拒绝用例。测试按原格式独立构造，未包含原作资源。未取得这批引擎的完整游戏通关证据。Android 已验证独立编译、导出和打包，设备断开后未完成最终的真机回归。

## 原生场景

| 插件 | 入口和行为 | 已知边界 | 执行 / 拒绝 |
| --- | --- | --- | --- |
| [Cherry](cherry.hpp) | SCW 5、DataPack5、CHERRY PACK 内的单脚本。按指令引用字符串，支持 LZSS、BMP 头像、默认参数的 PCM WAV 配音和读档 | 头像位置由播放器安排。未实现选择和跨脚本跳转。媒体测试使用单像素图和静音帧，仅验证读取、解码和恢复 | 7 / 20 |
| [Giga / GXP](giga.hpp) | 直接读取 moacode.mwb 或明文 GXP 中的 ZMOA。按大端命令流解释 text、endtext、姓名和正文分页 | 仅支持单脚本。未实现脚本跳转、宏、场景、配音及受保护的包 | 2 / 15 |
| [ISM](ism.hpp) | SYSTEM.ISM 或 ISA 0、1 明文目录。支持整数、浮点、字符串栈、全局变量、条件跳转、连续和稀疏跳转表 | 初始函数从块首跳转指令之后进入，显示指令的栈参数按当前资料推断，尚需原作核验。未实现脚本导入调用、线程和复杂音画 | 7 / 21 |
| [Xuse](xuse.hpp) | 单场景 CD 对话和链接，独立 CD3 与 XARC 中的单个 SMK。可分别保存正文和选择页 | 链接按数字文件名核对场景号，不支持跨场景调度。未实现完整音画与注音排版 | 3 / 13 |

每个引擎保留自己的解析器、执行器和字面量注册名。遇到不支持的脚本或无效目标时停止。拒绝用例会加入其他可执行文件类型，检查导入顺序不把错误切换到另一个插件。每个成功用例均推进至结尾，使用快存和快读检查恢复后的剧情状态。

## 资源验证

[包级用例](package_imports.hpp)覆盖 17 个插件的 22 个结构及相应截断输入。无脚本的完整资源包也必须返回不可玩。DenSDK 新增明文 DAF2 和 zlib 目录，KScript 开始检查 SCRPACK1 的实际目录记录，Winters 区分空槽、ISD、图像及蒙版。

仍无剧本运行时的 13 个插件为 ActiveSoft、Caramel BOX、DenSDK、DJSYSTEM、E3、Flying Shine、GEM、KScript、Lambda、NEKOPACK、Super NekoX、Taskforce 和 Winters。格式资料中的文件名、原文表或资源编号不足以决定实际执行顺序。

## 验证入口

- [Windows 与 Android 引擎矩阵](engine_matrix.cpp)生成原始输入和成功用例列表。导入测试只从本次列表生成样例 ZIP。
- [头像和音轨验证](cherry_media.cpp)以矩阵生成的 `build/independent-test/fixtures/cherry-native/media0/data/Game` 为参数，检查恢复后的精灵、位图和 PCM 采样。
- [隔离构建](plugin_isolation.py)在没有其他引擎的目录里编译单个 ARM64 插件。本轮运行参数为 `cherry den giga ism kscript winters xuse`。
- [Flutter 导入回归](../test/engine_pack_test.dart)检查整包安装、自动识别和 ZIP 入口。已导出场景的操作说明位于 `dist/engine-samples-17/samples.csv`。

## 格式和交叉验证

- Cherry 参考 [SCW 参数与指令](https://github.com/regomne/chinesize/tree/0c7be6eed8e1a0c5ab7b25024fc5e21125967c7f/GsWin)、[GsWin 5 表结构](https://github.com/regomne/lneditor/tree/925356f553f7befb73d10437b54cbfd644af60b7/lnMels/GsWin)和 [GsPack 目录](https://github.com/morkt/GARbro/blob/b09ee4570ccb1daf6ac56710ee8934dc0b8baeb0/ArcFormats/GsPack/ArcGsPack.cs)。
- GXP 参考 [AVGEngineV2 类型化列表](https://github.com/akiWagashi/AVGEngineV2_Tool/tree/a507ee77737d001a675954392ba89011d35af329/AVGEngineV2/src/gxp)。[独立 MWB 解析器](https://github.com/SuQiandYing/MyVisualNovelTransTools/tree/0157acf6570ce2fa36469815ac04729956f1247f/Astronauts)读出 4 个命令、2 组正文及 1 个说话人，重建的载荷与测试输入一致。
- ISM 参考 [指令表](https://github.com/regomne/chinesize/tree/0c7be6eed8e1a0c5ab7b25024fc5e21125967c7f/ISM)及 [启动流程](https://github.com/yy487/VisualNoveltools/tree/d5df8524610d11c08ee8f5c4aa42a7e8772d8fd9/ISM)。[独立反汇编器](https://github.com/moyu15645/Game-reverse-engineering/tree/195a4481d62e6cce16a77d008d89a05b7cae2fe6/ISM%20Engine/collection/tools)已识别四个 switch 用例的表和相对跳转。
- [Xuse 工具](https://github.com/yy487/VisualNoveltools/tree/d5df8524610d11c08ee8f5c4aa42a7e8772d8fd9/xuse)校验出 3 个正文记录和 2 个链接。CD3 测试文件经反编译与重编译后 153 字节完全相同。另参考 [SMK 指令说明](https://github.com/regomne/chinesize/tree/0c7be6eed8e1a0c5ab7b25024fc5e21125967c7f/Xuse)。
