# Flying Shine 和 Winters 原生运行测试

本轮 11 个原先仅识别资源的插件中，Flying Shine 和 Winters 已经能执行一部分脚本。另 9 个仍只识别或索引。两个新增运行路径都没有完成原作启动和通关验证。

## Flying Shine

[插件](../plugins/flyingshine/src/plugin.cpp)读取明文 PackOnly 或独立的 `start.dsf`。独立入口需要同目录的 `global.def` 或 `player.def`。可用多个同目录的 PackOnly 包分别提供脚本和媒体。发现重名、指令参数不合法、引用资源无法解码、分支目标缺失、循环超出执行限制时会拒绝运行。PackPlus 保留目录校验。

- [编译器](../plugins/flyingshine/src/dsf.hpp)按文件解析 CP932 文字、NUM 声明、变量运算、标签、IF、JMP、CALL、JF、RET 和 CSQ。支持 NOVEL 窗口的 640 × 480 布局、GL、GP、GS、WVP 和 WVS 的部分参数。TP 换页，TL 保留前一段文字。
- [执行器](../plugins/flyingshine/src/machine.hpp)将选项序号从 1 开始写入 `$B`。导入前逐条检查分支。读取存档时按已选答案重放变量、调用栈和场景。未覆盖 MOVIE、TITLE 窗口、完整的转场和时序指令。原版开场需要的电影与标题窗口会阻止启动。
- [子脚本测试](flyingshine_dsf.cpp)用[公开脚本库](https://github.com/twogiee/cc-tl-scripts/tree/feecdd0dc71092db06637371e516a69707831975/raw)的 Amaterasu 和 George Henry Shaft 两版各 6 份 DSF 验证菜单及翻页。每版覆盖 5 个菜单、11 个选项和一段 4 页正文。通过测试时，独立子程序作为测试入口，游戏运行时仍从 START.DSF 开始。
- [路线测试](flyingshine_routes.cpp)编译 3 份路线脚本中的 525 条指令，含 96 条条件判断。在原脚本的 3 处菜单调用点进入，共验证 7 次选项返回后请求的章节文件名。后续章节故意不提供，验证缺少依赖时不会回到第一个程序。未运行整部作品。
- [宿主测试](flyingshine.hpp)使用独立构造的 5 个可运行输入和 48 个拒绝输入。覆盖双包、单包、独立入口、嵌套调用、读档后改选路线和媒体检查。

## Winters

[插件](../plugins/winters/src/plugin.cpp)只执行 `SCR.IFP` 的第 0 号 ISD 脚本。其他 IFP 文件仍可识别和校验目录。菜单和图片等资源存在时，按入口名称先匹配脚本包。

- [ISD 解释器](../plugins/winters/src/isd.hpp)读取 IAGS_ISD_02、8 字节指令、结束标志及四个长度限定的表。支持 0060 对白和语音、004E 标签、0040 跳转及 0068 菜单。嵌套选择检查 0C70、007E、007F 的顺序和编号，按引用名查找真实标签。暂不接受有环控制流。
- 参考 [Winters 的官方修正页](https://winters.world.coocan.jp/newpage150.html)上的脚本和语音包。对原始 SCR.IFP 读取到 104 个 ISD，主脚本含 21,801 条指令。完整导入在偏移 0x10 遇到未实现的 0088 后明确拒绝运行。图像合成、音乐和事件状态等仍需实现。
- [原始资源测试](winters_isd.cpp)从 49 个实际菜单的指令位置分别进入，检查 106 个答案的跳转目标。37 个目标能直接显示下一页，其余 69 个目标首先遇到不支持的命令。另核对 328 个跳转和 5,572 条语音引用。仅对补丁提供的 3548 号语音实测了解码，得到 44.1 kHz 单声道 PCM。
- [宿主测试](winters.hpp)独立构造 9 个可运行输入和 45 个拒绝输入。覆盖二至四项选择、轮换引用表顺序、改选分支、保存和恢复、损坏脚本与语音文件。

## 原始文件的实际导入结果

Windows 宿主同时加载 98 个常规插件，将公开脚本和官方补丁分别导入。Flying Shine 的 30 个脚本与定义文件匹配到 `start.dsf`，开场的 `WOPEN 0 DEMO` 不属于已支持的 NOVEL 窗口。Winters 的 SCR.IFP 和补丁语音匹配到第 0 号脚本，停在 `0x0088`。两次都返回不可玩，未改选其他插件。这两个目录仅含用于局部验证的文件，不能代表完整游戏安装目录。

## 构建和复测

Windows 的原生矩阵通过 98 组插件正反例、42 组场景测试。其中 104 个输入可以启动，561 个不支持或损坏的输入被拒绝。17 个插件的 22 组纯目录或文件头以及各自的截断版本全部被判为不可玩。Flutter 导入测试通过 98 组正反例和 104 个可运行 ZIP。两个插件都已独立构建为 ARM64 包，Android 测试宿主交叉编译通过。运行时未连接 Android 设备。

下列命令在仓库根目录使用 PowerShell，`$includes` 中最后一个目录需包含构建生成的 cp932.inc。测试仅在本地读取指定的资源。发行样本只含自建数据。

```powershell
$includes = @('-I','sdk/include','-I','plugins/shared','-I','native','-I','third_party/vorbis','-I','build/independent-test/win23')
foreach ($test in 'flyingshine_routes','flyingshine_dsf','winters_isd') {
    clang++ -std=c++20 -O2 -D_CRT_SECURE_NO_WARNINGS @includes "tests/$test.cpp" -o "build/independent-test/$test.exe"
    if ($LASTEXITCODE) { throw $test }
}
$files = 'build/engine-research/native17'
$raw = "$files/twogiee--cc-tl-scripts/raw"
& build/independent-test/flyingshine_routes.exe "$raw/georgehenryshaft/scripts"
foreach ($edition in 'amaterasu','georgehenryshaft') {
    $s = "$raw/$edition/scripts"
    & build/independent-test/flyingshine_dsf.exe "$s/CCC0006c.dsf" 0 2 "$s/CCC0006d.dsf" 0 3 "$s/CCC0010a.dsf" 0 2 "$s/CCC0028.dsf" 1 2 "$s/CCC0030.dsf" 1 2 "$s/CCC0018b.dsf" 4 0
}
& build/independent-test/winters_isd.exe "$files/winters-patch/SCR.IFP" "$files/winters-patch/check.ogg"
python -B tests/plugin_isolation.py flyingshine winters
```

`check.ogg` 为官方语音包中的 `iza_0501.ogg`，未更改文件内容。原始脚本包 080725_SCR.zip 的 SHA-256 为 `611ff86f9568e388d94dd6d8421bd4a5c37777ae2f1dd972949af9a7cb5e91e8`。080726_ogg.zip 的 SHA-256 为 `b34b8367094a06b253e01b77a13f522640e88a33fe2ebcc94b0bffee4a8e621c`。

## 仍仅识别或索引

Caramel BOX、DenSDK、DJSYSTEM、E3、GEM、KScript、Lambda、Super NekoX、Taskforce。当前缺少可验证的原始剧本入口或控制流语义。详见 [11 个插件的分项结果](../dist/engine-11.csv)。
