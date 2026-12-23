# ActiveSoft 和 NEKOPACK 的运行验证

本轮从上批 13 个只读资源的插件继续。Windows 新增 10 个能推进到结束的自建场景和 52 个拒绝用例。两个插件均已单独构建 ARM64 包。设备未连接，Android 真机运行尚未验证。

## ActiveSoft

引擎入口为 START.HGO 的 `$main`。支持直接读取文件、A98SYS.PAK 的 16 位目录和 ADPACK32 的 32 位目录。A98FAST.PAK 可提供同目录图像。两个包重复定义同一资源、选项链断裂、指令无法识别、跳转指向操作数、配音缺失等情况都会阻止启动。没有用游戏名选择实现。

- 解释常量、具名变量、赋值、函数调用与返回、条件跳转、静态菜单及按返回值选择的分支。进入页面时记录答案，读取存档时从初始状态重放。
- 合并 0301 和 0302 文本记录，在 0303 的 11、12 序列后换页。使用原始 EDT、ED8 和 SAL 资源以及 PCM WAV。测试包含图像解码、背景和头像、配音、音效、背景音乐及停止指令。
- 支持的表达式与资源操作有限。系统菜单、其他游戏版本的指令、跨脚本调度、差分图和复杂动画仍需实现。

[场景矩阵](activesoft.hpp)在三种入口下验证两条路线和读取存档。[媒体校验](activesoft_media.cpp)逐像素比较自建真彩和索引图，并检查音乐、头像、语音和音效的生命周期。它接收参数 `build/independent-test/fixtures/activesoft-native/media0/data/Game`。

[原脚本互操作测试](activesoft_selectors.cpp)直接读取外部 1STDAY.HGO，通过独立执行两个选择函数验证 5 个选项的返回值。在 PowerShell 中传入 HGO 文件路径以及 `'$masaka' 2 '$dinner' 3`。原作脚本未随插件或测试包分发。此测试只进入选择函数，不经过完整游戏的标题、启动和结局。

- 输入文件 SHA-256 为 `7b80f5d95ec7d32ee1a2f35057530b4be320e46b32f6d104cc32f3c824394d0f`。
- [HGO 指令与数值编码](https://github.com/jyxjyx1234/misc_game-chs/tree/f08856f6bf73f7e0b85c0891631c6e43bd3f29bd/ねがぽじ)提供了操作数类型、函数表和变长记录的参考。选择函数的赋值及分派顺序由样本核对。
- [A98SYS 包结构记录](https://github.com/monyarm/game-research/blob/964ea7326365ce2360326101a4959f89318a8c1b/docs/engines/a98sys/archives.md)说明了 16 位包目录和末项偏移。[GARbro 图像格式](https://github.com/morkt/GARbro/blob/b09ee4570ccb1daf6ac56710ee8934dc0b8baeb0/ArcFormats/ActiveSoft/ImageEDT.cs)和 [LuminousBlack 工具](https://github.com/nikita-crt/LuminousBlack/tree/d2d3afb06159fefd4c5b1a29b876ecd8bca0781d/tools)用于交叉核对压缩位流和媒体指令。

## NEKOPACK / Rosebleu

[独立脚本测试](nekopack.hpp)检查 CP932 角色行、正文、换行符、回放和存读档。按公开目录清单选取 `script/start.txt` 和同目录 `voicemap.txt` 作为组合识别条件。仅执行角色行和正文，voicemap 只用于识别。控制行、宏、带语音参数的角色行和无效编码都会返回不支持。未实现 DAT 内部脚本、Squirrel 系统脚本、分支、配音或画面调度，未以原作验证此入口组合。

- [RxNekoPack 的文本分类](https://github.com/ZQF-ReVN/RxNekoPack/blob/ef8577a90745aa408882388526c54481630edb06/lib/NekoPackTools/Text.cpp)给出了角色名和正文的区分方式。
- [文件清单](https://github.com/ZQF-ReVN/RxNekoPack/tree/ef8577a90745aa408882388526c54481630edb06/_other/NekoPackFileNameList)和 [目录名](https://github.com/morkt/GARbro/blob/b09ee4570ccb1daf6ac56710ee8934dc0b8baeb0/ArcFormats/Nekopack/ArcNEKO.cs)用于限定脚本识别范围。

## 仍只识别或索引

Caramel BOX、DenSDK、DJSYSTEM、E3、Flying Shine、GEM、KScript、Lambda、Super NekoX、Taskforce 和 Winters 共 11 个。尚未确认它们各自可靠的入口、指令执行规则及分支语义。纯目录或文本表不计入成功执行的游戏样例。
