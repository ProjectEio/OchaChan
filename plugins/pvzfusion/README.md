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
4. 从已校验的 DLL 读取被引用的数据槽，保留段内偏移、别名和零初始化范围。跳过包含原生指针重定位的数据。元数据槽只恢复初始标记，游戏运行时仍须将其解析成对象。逐段校验 ARM64 目标文件的字节。
5. 在独立的 IDA 数据库副本中给启动、棋盘、植物、僵尸和融合等方法设置原型，再次导出原文。根据 ELF 重定位记录筛选出不依赖缺失符号的函数，严格链接出单独的验证库。不同签名的两批目标文件分开检查，避免误用同名函数。
6. 生成报告和独立插件。完整编译或严格链接未通过时，命令返回非零。验证库可加载只说明它导出的子集能链接。

完成过全量编译且原包、Dumper 输出、NDK 和基础编译配置没有变化时，追加 `--from-objects` 可复用两轮全量目标文件。追加 `--device` 会在返回完整构建状态前运行设备测试，要求已连接 ARM64 Android 设备。测试程序不会安装进宿主。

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
| resolved/link.log、resolved/undefined.txt | 数据绑定前的链接诊断与目标文件外部引用 |
| mapped/data.tsv、mapped/missing-symbols.txt | 已绑定的原始数据和绑定后缺失的符号 |
| typed/methods.tsv、typed/startup.tsv | 按签名重新编译的结果及启动路径中可见的外部调用 |
| typed/mapped/link.log | 按签名编译的那批目标文件单独链接的诊断 |
| libpvzfusion_native.so、native-symbols.txt | 可独立链接的验证库及实际导出清单 |

## 验证

~~~powershell
python -B tools/build.py --plugin pvzfusion
python -B tests/plugin_isolation.py pvzfusion
python -B tests/pvzfusion.py --device --mix
~~~

最后一条命令需要完整解压目录 build/pvzfusion/fixture/data、上述本地产物和一台已连接的 ARM64 Android 设备。只检查包识别时可省略两个选项。

- `--device` 加载两轮生成的验证库，在真机上检查 GridManager、Zombie、Brain、Plant 和 Board 共 20 个函数。
- `--mix` 将 IDA 导出的融合函数和原始数据槽链接到独立测试程序。测试代码在空集合中提供字典、集合、元数据槽和静态字段，调用六组原版注册函数，再验证有序查询、逆序查询和反向查表。预期值仅从本地导出物提取。这里没有执行完整的类构造、Unity 场景初始化或关卡循环，集合内容不能用作完整的游戏配方表。

测试后会删除设备上的临时程序和库。测试使用的集合与元数据适配代码仅存在于 tests，插件包和两份验证库均不包含这些实现。
