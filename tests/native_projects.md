# 三种原生工程的回归测试

三个插件分别注册、编译和打包。导入时保留原工程目录结构。加载失败时，插件返回具体原因并停止，不会改用网页入口、外部进程或其他插件。独立的 HTML5 导出仍沿用原有识别规则。

| 插件 | 可读取的入口与范围 | 暂未覆盖 |
| --- | --- | --- |
| [Defold](../plugins/defold/src/) | `game.project` 指定的主集合和输入绑定，外置和内嵌游戏对象、Lua 脚本、父子变换、消息、精灵图集、标签和单个字体。支持静态和运动学的轴对齐矩形与圆形碰撞 | 编译后的 `.arci/.arcd`、嵌套集合、动态刚体、3D、着色器和声音 |
| [GameMaker](../plugins/gamemaker/src/) | `.yyp` 指定的首个房间、`.yy` 对象与精灵、GML 创建和逐步更新、矩形碰撞、绘制事件、键盘、分数和房间重启。GML 按词法和运算符优先级解析，表达式以实例为作用域 | `data.win`、`game.droid`、跨房间流程、继承对象、完整 GML、精确像素碰撞、原字体图集和音频 |
| [Cocos2d-x](../plugins/cocos2d/src/) | 根目录含 `.cocos-project.json` 且声明 Lua，执行 `src/main.lua`。支持 2D 场景树、图片、文本、按钮、触摸、定时器、组合动作、逐帧动画与整数偏好存储 | Creator、JS、C++、Lua 字节码、第三方扩展、广告服务、音频和完整拖动轨迹。宿主提供按下和松开坐标 |

## 测试工程

| 原始仓库 | 验收动作 |
| --- | --- |
| [britzl/pong](https://github.com/britzl/pong) | 读取原工程字体、按键控制球拍、等待碰撞改变原脚本的计分。Android 读取球拍所在位置的像素 |
| [britzl/breakout](https://github.com/britzl/breakout) 和 [ludobits](https://github.com/britzl/ludobits/tree/1.1.1) | 加载项目依赖，移动球拍，松开空格发球。Android 检查球的跟随、脱离和砖块区域的像素变化 |
| [randalthor17/pong-gamemaker](https://github.com/randalthor17/pong-gamemaker) | 键盘控制球拍，等待原事件计到 10 分，按空格重开并检查双方清零 |
| [skyhacker2/SnakeGameLua](https://github.com/skyhacker2/SnakeGameLua) | 触摸选关，定时转向和碰撞，检查分数、重玩按钮和重开后的场景切换 |

## 复现

先构建对应平台的三个插件。使用项目现有的 Android SDK、NDK 和 Clang 环境。在仓库根目录运行以下命令。

```powershell
python -B tests/native_projects.py
python -B tests/native_projects.py --offline --flutter
python -B tests/native_projects.py --offline --serial <Android设备序列号>
python -B tests/plugin_isolation.py defold gamemaker cocos2d
```

第一次运行按 [版本清单](native_projects.py) 从 GitHub 获取工程输入，用 [SHA-256 清单](native_projects.tsv) 逐文件验证。缓存仅写在 `build/engine-research/native26`。两端都可以用 `--offline` 复测。拒绝用例修改临时副本，检查资源缺失、语法截断、无效字节码、越界引用、递归和执行预算等情况。其中三个残缺工程还带有有效的网页入口，用于检查导入顺序和禁止回退。Flutter 回归需要已生成的完整 Windows 插件包和导入样例。插件 ZIP 不含测试游戏。

插件分别静态编译 [Lua 5.4.8](https://www.lua.org/ftp/) 和 [stb_image](https://github.com/nothings/stb/tree/21866938dc8288aec83f31bb02e655a0d3847cd7)。各插件自行实现资源语义、脚本绑定和事件循环。Lua 只打开基础、字符串、数学、表和 UTF-8 库。游戏脚本只能通过限定的工程接口访问资源。不同版本的 Lua 或引擎特有的原生扩展可能无法运行。
