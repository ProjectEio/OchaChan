# 植物大战僵尸融合版 4.2

独立插件 ID 为 `pvzfusion`。目标包为带有 PlantsVsZombiesRH.exe 的 Windows x64 版，Unity 2022.3.62f1c1，IL2CPP 元数据版本 31。

**当前插件只识别游戏，不能启动游戏。** 没有替代战斗、图鉴、模拟主循环或空的游戏依赖。导出的单个函数能在 ARM64 运行，完整游戏仍然需要成功链接的原生方法、元数据注册、Unity Player 和对应的平台调用。

## 一次处理整个包

在仓库根目录运行。需要本机可用的 IDA Pro 9.3 和 Hex-Rays x64、Il2CppDumper 6.7.46、.NET、Python 和 Android NDK。用本机实际路径替换示例参数。

~~~powershell
python -B plugins/pvzfusion/tools/all.py "C:\Games\植物大战僵尸融合版4.2.zip" --ida "E:\APPD\IDA9.3\idat.exe" --dumper "C:\Tools\Il2CppDumper\Il2CppDumper.dll" --llvm "E:\APPD\SDK\ndk\28.2.13676358\toolchains\llvm\prebuilt\windows-x86_64\bin" --jobs 4
~~~

1. 从 ZIP 提取 GameAssembly.dll 和 global-metadata.dat，校验该版本的文件摘要。原包保持不变。
2. Il2CppDumper 提供地址和名称。IDA 给 6 个可独立测试的函数设置原型，然后按地址处理完整的方法表与其他调用入口。相同原生地址只反编译一次，所有别名均保留在方法清单中。
3. 第一轮按 Hex-Rays 的 C++ 类型环境直接编译。第二轮用 NDK 的 C11 前端，附加来自 IDA 的函数声明及外部数据声明。两轮都保留函数原文。编译失败的函数记录在清单中，不生成替代实现。
4. 以可重定位目标文件保留外部引用，再用严格链接选项尝试生成共享库。导出、编译或链接未完成时命令返回非零，逐项结果仍保留。

同一版本中断后可重跑该命令。若改动了导出原型、编译配置或 IDA 版本，先把本地工作目录另存到其他位置，再重新生成。请使用自己持有的游戏文件，仅在本机保留导出物。

## 本地产物

所有提取数据和编译中间文件都位于仓库忽略的 build/pvzfusion 下。插件 ZIP 不携带游戏、反编译源码、IDA 数据库或不完整的动态库。

| 相对路径 | 内容 |
| --- | --- |
| dump/script.json | 原始方法名与相对虚拟地址 |
| full/source、invokers/source | 按批次保存的 IDA 函数原文 |
| libpvzfusion_direct.so | 首轮能够独立链接的原生函数子集，仅供验证 |
| resolved/source、resolved/headers | 全量直编输入和对应外部声明 |
| resolved/arm64 | 通过编译的原文、目标文件和分组诊断 |
| resolved/GameAssembly.arm64.o | 可重定位目标文件，不能作为 SO 加载 |
| resolved/REPORT.md | 编译统计和关键方法状态 |
| resolved/methods.tsv、resolved/results.tsv | 按名称和地址检索的结果 |
| resolved/link.log、resolved/undefined.txt | 最终链接诊断与目标文件外部引用 |

## 验证

~~~powershell
python -B tools/build.py --plugin pvzfusion
python -B tests/plugin_isolation.py pvzfusion
python -B tests/pvzfusion.py --device
~~~

最后一条命令需要完整解压目录 build/pvzfusion/fixture/data、首轮生成的 libpvzfusion_direct.so 和一台已连接的 ARM64 Android 设备。它检查原包识别，再从动态库调用 GridManager、Zombie 和 Brain 的 6 个函数并执行断言。测试结束后从设备移除测试程序与库。省略 --device 可只检查包识别。
