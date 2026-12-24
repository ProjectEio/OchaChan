# Ocha 插件 SDK

正式分发可使用 `.ocha`，商店也接受附带 `.zip.sig` 的 ZIP。开发者证书、插件类型和签名命令见[签名规范](signing.md)。

插件只需包含 [ocha.h](include/ocha.h)。分发 SDK 时保留整个 `sdk/include/` 目录。公共接口支持 C11 和 C++20，插件无需链接宿主。

| 文件 | 责任 |
| --- | --- |
| [ocha/abi.h](include/ocha/abi.h) | ABI 8 结构布局、事件、输入常量 |
| [ocha/module.h](include/ocha/module.h) | 注册入口和生命周期回调 |
| [ocha/detector.h](include/ocha/detector.h) | 内置识别策略和参数校验 |
| [ocha/session.h](include/ocha/session.h) | 目录、文件索引、元数据、输入、窗口、通知和运行库 |
| [ocha/ui.h](include/ocha/ui.h) | 动态按钮、开关、滑块和选项 |
| [ocha_util.h](include/ocha_util.h) | 可选字符串工具 |

## 构建插件

特殊构建选项写在插件源码目录的 `build.toml` 中。该文件只在构建时读取，插件包内无需包含它。

| 选项 | 用途 |
| --- | --- |
| `android_ldflags` | Android 链接参数 |
| `android_builder` | `tools/` 下的 Python 模块名。独立构建器通过 `build(offline, jobs, output)` 输出 SO 和 ZIP |
| `runtime_files` | 将包内路径映射到 `build/<id>/` 下的依赖库或许可证。声明此项时，构建器用 `stage(jobs)` 准备依赖，再由通用流程编译插件 |
| `windows_builder`、`windows_runtime_files` | Windows 测试使用的构建器和依赖。构建器入口为 `stage(jobs, "windows")` |
| `builder_files`、`cache` | 独立构建测试所需的工具文件和离线缓存，分别相对于 `tools/` 和 `build/<id>/` |

## 导入文件类型

在 `ocha.ini` 中用 `singleFiles=py` 声明按原样保留的文件，用 `zipFiles=c3p` 声明需要解压的 ZIP 工程。扩展名省略前导点，多个值用英文逗号分隔。

导入时，宿主按引擎顺序读取本次启用且通过检查的清单。内建后缀优先，其他同名声明采用第一项。宿主负责保存文件或解包，引擎负责检查工程格式和入口。

## 注册

每个引擎在自己的目录中维护 `src/plugin.cpp` 和 `ocha.ini`。注册宏第一项直接写 ID 字符串，和源码目录、清单及模块定义一致。以 [Artemis](../plugins/artemis/src/plugin.cpp) 为例。

```cpp
OCHA_MODULE("artemis", OCHA_ENGINE, ocha_register_player<Runtime>)
```

宿主只加载 ABI 8 的 `ocha_module_register`。宏要求 ID 为字符串字面量，使用普通 CMake 构建时同样会检查。加载插件时，宿主复制各个识别策略的数据。注册环境和导出表只在初始化回调中使用。

## 声明识别策略

C++20 插件可以使用 [formats.hpp](../plugins/shared/formats.hpp) 的 `ModuleSpec`，把 `ocha_create_detector` 直接写在 `spec` 里。[SLG](../plugins/slg/src/plugin.cpp) 用文件签名兼作格式名。[Ink](../plugins/ink/src/plugin.cpp) 对两个文件类型分别声明条件。

```cpp
constexpr ModuleSpec spec{"ink", "Ink (inkle)", {
    ocha_create_detector(".json", "Ink compiled", ocha_contains("\"inkVersion\""), ocha_source()),
    ocha_create_detector(".ink", "Ink source", ocha_contains("==="), ocha_min_size(1),
                         ocha_preview()),
}, webPages};

OCHA_MODULE("ink", OCHA_ENGINE, ocha_register_player<Runtime>)
```

在 C11 中可直接调用注册函数。完整的生命周期、输入和配置示例见 [tests/pipeline.c](../tests/pipeline.c)。

```c
static int initialize(ocha_module_env env, ocha_exports out) {
    if (ocha_on_parse(out, "Example", parse) ||
        ocha_on_lifecycle(out, create, destroy) ||
        ocha_on_prepare(out, prepare) ||
        ocha_on_start(out, start) ||
        ocha_on_frame(out, frame) ||
        ocha_on_input(out, input) ||
        ocha_on_config(out, config))
        return OCHA_API_ERROR;
    return ocha_register_detector(env, ocha_create_detector(
        ".map", "Map", ocha_signature("MAP"), ocha_source(), ocha_preview()));
}

OCHA_MODULE("example", OCHA_ENGINE, initialize)
```

每个引擎最多提交 128 条策略。识别只接受内置条件，不能传函数指针或 lambda。同一条策略中的条件要全部满足。路径以点开头时匹配后缀，也支持 `.p8.png` 这类复合后缀。其他路径从目录边界开始匹配，忽略 ASCII 大小写。

| 参数 | 行为 |
| --- | --- |
| `ocha_signature("...")` | 从文件头比对二进制字节，最多 64 字节，保留显式写入的 `\0` |
| `ocha_contains("...")` | 在前 16 KiB 内查找，区分大小写 |
| `ocha_min_size(n)` | 文件至少有 n 字节，默认 16 字节 |
| `ocha_tail(n)` | 改为检查最后 n 字节。签名从这段的开头比对，内容条件匹配文件结尾 |
| `ocha_companion("...")` | 用配套路径替换匹配到的路径部分，检查同一根目录下的非空文件 |
| `ocha_source()` | 标记为源文件，交给剧本解析器 |
| `ocha_preview()` 或 `ocha_preview_as("...")` | 为 ZIP 预览提供文件名和可选前缀 |
| `ocha_web_page(...)` | C++20 的本地网页导出条件，由宿主统一检查 HTML 和脚本依赖 |

如需额外校验网页资源，把第四个参数设为 `OCHA_HTML_PARSE`。宿主先匹配声明的条件，再按优先级调用该模块的 `parse`。解析时 `OCHA_FIELD_STAGE` 为 `"page"`，`OCHA_FIELD_ENTRY` 是候选页面的相对路径。校验通过返回 OCHA_READY。仅在页面不属于该插件时返回 OCHA_DECLINED。已确认入口缺少依赖时应报告具体错误并停止匹配。检查资源目录、配套文件及文件头的代码放在对应插件中。详见 [网页资源校验示例](../plugins/flash/src/web.hpp)。

[宿主匹配器](../native/detection.hpp) 在加载时按文件名和后缀分组。每次识别只遍历一遍 `index.tsv`。候选策略共用同一次文件打开和读取结果。配套文件出现的先后顺序不影响结果。同一引擎先按声明顺序和文件顺序检查原生入口。没有原生入口或插件明确判定不匹配时，才检查已声明的网页入口。

## 解析与运行

宿主依插件顺序调用命中项的 `parse`。用 `ocha_get(session, OCHA_FIELD_ENTRY)` 读取匹配入口。准备好可执行内容和事件回调后返回 `OCHA_READY`。插件确认格式后，资源损坏、依赖缺失或功能未实现必须通过 `ocha_index_only(session, reason)` 给出不可运行的原因。宿主保留该引擎和入口，停止整个匹配流程。只有确认不属于本插件时才返回 `OCHA_DECLINED`。负值会终止导入。用 `ocha_on_prepare` 注册首次导入回调，只有选中的引擎会收到它。

引擎识别出游戏封面时，可在 `parse` 或 `prepare` 调用 `ocha_set(session, OCHA_FIELD_COVER, "art/title.png")`。路径以容器 `data/` 为根，包含游戏包内原有的子目录。宿主只读取已导入的 PNG、JPEG 或 WebP 文件，手选图片优先。此字段不改变 ABI 8 已有字段的编号。旧宿主可能返回 `OCHA_API_ERROR`，请让游戏继续加载。

回调可以用 `ocha_list_files(session, ".gb")` 获取导入时建立的文件索引列表，再用 `ocha_next_path(&list, path, sizeof(path))` 逐条读取。路径保留原始大小写和顺序。列表只在导入回调期间借用。`ocha_data_dir` 和 `ocha_save_dir` 分别提供游戏和存档目录。

- 用 `ocha_set_entry` 设置相对入口、运行时、格式和元数据。跨回调使用 `ocha_get` 返回的字符串前需自行复制。
- 收到 `OCHA_SURFACE` 后检查窗口。窗口为空时释放渲染资源。需要连续刷新时在每次 `OCHA_FRAME` 回调中调用 `ocha_request_frames(session, 1)`。暂停时停止时钟与音频。
- 输入可以读取 `event->action`、`event->phase` 和 `event->code`。宿主只定义无动作、确认和返回的含义。其他动作由插件分配正整数 ID，通过 `ocha_input` 绑定。内置插件的按键约定见 [runtime/inputs.hpp](../plugins/shared/runtime/inputs.hpp)。
- 每次成功调用 `ocha_lib_open` 后须配对调用 `ocha_lib_close`。

## 生命周期和会话状态

插件只注册需要的回调。`ocha_on_lifecycle(out, create, destroy)` 成对注册创建与销毁函数。宿主在首次调用模块前创建实例，回调通过 `ocha_instance(session)` 取得本次会话的私有指针。候选被淘汰、启动失败或会话结束时，宿主释放该实例。正常停止时先发送 `ocha_on_stop`。导入和游戏运行使用独立的会话。

- `ocha_on_prepare` 在新容器导入时调用。重扫和打开已有容器会跳过该阶段。需要解包或建索引的插件自行决定产物路径、有效性检查、版本更新和失败恢复。导入目录会在成功后改名，插件应保存相对路径。
- `ocha_on_start`、`ocha_on_surface`、`ocha_on_frame`、`ocha_on_timer`、`ocha_on_pause`、`ocha_on_resume` 和 `ocha_on_stop` 分别对应运行阶段。触摸按下、抬起、取消和返回可用 `ocha_on_down`、`ocha_on_touch`、`ocha_on_cancel` 和 `ocha_on_back`。拖动通过 `ocha_on_input` 的 `OCHA_PHASE_MOVE` 传递。
- C++20 使用 `ocha_register_player<Runtime>` 时，直接实现 `onParse`、`onStart`、`onInput`、`onConfig` 等成员。每个回调在注册时绑定到独立的函数指针槽位，未实现的槽位留空。示例见 [Bitsy](../plugins/bitsy/src/player.hpp)。

## 输入与配置

`ocha_input` 按设备和键名登记动作，同一动作可绑定多个键。重复登记同一个设备和键会替换目标。`ocha_unbind_input(session, id)` 移除该动作的全部默认绑定。`ocha_ui` 一次声明当前完整面板，传空列表可清除面板。下面是 C++20 播放器中的成员示例。

```cpp
enum { Next = OCHA_ACT_USER, Sound, Volume, Mode };
bool sound = true;
int volume = 80, mode = 0;

int publish(ocha_session s) {
    const char *modes[] = {"手动", "自动"};
    return ocha_ui(s, {
        ocha_button(Next, "继续"),
        ocha_toggle(Sound, "音效", sound),
        ocha_slider(Volume, "音量", volume, 0, 100, 5),
        ocha_select(Mode, "播放方式", mode, modes),
    });
}

int onStart(ocha_session s, ocha_event) {
    if (ocha_input(s, Next, OCHA_DEV_KEY, "Enter", "继续") ||
        ocha_input(s, Next, OCHA_DEV_GAMEPAD, "GamepadA", "继续"))
        return OCHA_API_ERROR;
    return publish(s);
}

int onConfig(ocha_session s, ocha_event e) {
    switch (e->action) {
    case Sound:  sound = e->value != 0; break;
    case Volume: volume = e->value; break;
    case Mode:   mode = e->value; break;
    default:     return OCHA_API_ERROR;
    }
    return publish(s);
}
```

按钮和用户改键都走 `onInput`。插件根据 `e->action` 与 `e->phase` 处理按下、抬起和取消。如果按住的动作从面板和绑定中同时消失，宿主会发送 `OCHA_PHASE_CANCEL`。动作可由侧栏直接触发，此时 `e->code` 可以为空。键盘、手柄、指针和系统设备分别用 `OCHA_DEV_KEY`、`OCHA_DEV_GAMEPAD`、`OCHA_DEV_POINTER`、`OCHA_DEV_SYSTEM` 表示。指针可绑定 `MouseLeft`、`MouseRight`、`MouseMiddle`、`WheelUp` 和 `WheelDown`。侧栏改键按容器保存，移除覆盖后恢复默认映射。

创建按钮时传入稳定的正整数 ID，例如 `ocha_button(Next, "继续")`。面板刷新、排序、改名时保留同一动作的 ID，不要将旧 ID 分配给另一动作。Flutter 按容器保存 `button:<插件名>:<ID>` 的个性化设置。屏幕按键必须显式指定 `keys`，插件动作使用 `action:<插件名>:<ID>`。布局 ID 只标识按钮，复制后可独立改键。绑定的任一插件动作不可用时，整组输入都不派发。

C11 使用 `OchaControl items[]` 和 `ocha_ui(s, items, count)`。字符串和选项数组只需在调用过程中有效。每个面板最多 128 项，ID 必须为正且唯一。开关取 0 或 1，滑块的当前值和上限都要落在步长上，选项从 0 开始编号。插件决定如何应用和保存配置，处理完变更后重新发布当前值。宿主验证面板版本、范围和步长，拒绝旧面板的提交。重复发布相同内容不会重复向 Flutter 发送面板。

## ELF 加载与依赖

Android 宿主通过系统的 `dlopen(RTLD_NOW | RTLD_LOCAL)` 加载插件，按名字查找 `ocha_module_register`。编译时照常链接依赖即可。系统链接器处理 `DT_NEEDED`、符号版本、重定位、TLS 和构造析构。`memset` 等标准库函数无需向 Ocha 注册。普通 CMake 和 NDK 构建可以使用工具链默认的重定位格式。

- 插件和依赖都要适配目标系统、CPU 架构及 API 级别，并能在应用的链接器命名空间中访问。缺少依赖时，宿主会返回系统链接器的错误。
- 自带的依赖可与入口 `.so` 一起放进插件 ZIP，根目录 `ocha.ini` 的 `entry` 指向入口。依赖与入口同目录时，可在链接入口时用 `-Wl,-rpath,'$ORIGIN'` 设置 `RUNPATH`。多级依赖也要分别设置好搜索路径。单文件导入只复制所选文件。
- `ocha_lib_path` 和 `ocha_lib_open` 接受短名或完整文件名。短名 `lzma` 在 Windows 对应 `lzma.dll`，在 Android 对应 `liblzma.so`。显式文件名按原名查找。Android 系统库可直接用 `ocha_lib_open` 打开，例如 `libc.so`。
- `ocha_lib_open`、`ocha_lib_sym` 和 `ocha_lib_close` 供插件按需使用可选库。运行时打开同一库会共享该库的全局状态。游戏状态应通过 `ocha_on_lifecycle` 分配到各自会话。

## 运行时开销

插件 ABI 8 使用 C 结构体和函数指针，事件按编号查表。识别时才编排检测策略，安装时只校验本次安装的插件。各会话分别同步事件、窗口和停止操作，其他会话和目录扫描可以并行。

Flutter、Android 平台代码和原生宿主需要一起构建。`ocha_start` 在原生线程打开会话，返回启动快照和已注册的事件列表。只注册启动回调的模块在交接后退出运行线程，实例保留到会话关闭。

- 调用 `ocha_request_frames(s, 1)` 后，原生宿主用单调时钟调度 `OCHA_FRAME`。插件直接向原生窗口提交像素。纯原生动画无需逐帧调用 Dart FFI、发送空通知或等待 Flutter 绘制回执。没有动画、定时器或外部事件时，会话线程休眠。
- `ocha_notify(s, OCHA_NOTICE_TIMER, "400")` 请求 400 毫秒后发送 `OCHA_TIMER`。连续动画帧重复请求相同间隔时，原定时间保持不变。下一帧不再请求即取消，定时器触发后可重新请求。暂停时停止调度，恢复后重新计时。
- 按键和触摸单向发送，未注册的输入在发送前过滤。拖动每个显示帧保留最后一个坐标，抬起或取消前先交付该坐标。显式请求结果的调用按顺序完成。
- 自动帧只在文字、字体、面板或模态状态变化，或有通知、错误时回调 Flutter。启动快照和后续增量都使用二进制。文字按行比较位置、大小、颜色和内容，只传变化的字段。面板结构和绑定未变时只传版本和数值。通知和侧栏更新无需重绘文字层。

[帧测试](../tests/frame_transport.cpp) 检查增量数据、双会话并发、单向输入和关闭。[会话测试](../test/session_clock_test.dart) 验证启动交接、原生调度、延迟处理通知、暂停恢复、拖动顺序和 WebView 消息。

## 调用平台播放器

在引擎的启动回调中调用 `ocha_open_player`，传入已校验的容器内相对路径。宿主从当前引擎的注册信息取得 ID。其他模块和其他阶段发出的启动请求会被忽略。

```c
static int start(ocha_session session, ocha_event event) {
    (void)event;
    return ocha_open_player(session, ocha_get(session, OCHA_FIELD_ENTRY));
}
```

Android 适配器放在插件的 `android/java/dev/ocha/` 下，参照 [Godot 的声明](../plugins/godot/android/player.xml) 在 `android/player.xml` 中指定注册类和私有 Activity。注册类通过 `static void registerPlayers(PlayerRegistry registry)` 绑定自己的引擎 ID。可选的 `android/runtimes` 每行填写一个构建目录名。构建会收集该目录下的 Java 源码、原生库、资源和同名 AAR。

注册表仅从项目源码生成。新增 Android 适配器需要重建 APK。运行时 ZIP 只能请求当前引擎已注册的播放器，无法指定 Android 类名。入口校验、运行参数、绘制、输入和存档逻辑归插件所有。

## 自检

```powershell
python -B tools/build.py --test
python -B tests/plugin_isolation.py artemis gbstudio
python -B tools/check_pack.py
```

最后一项需要已有 Android 发布包。构建和发布检查只读取并校验插件源码。

连接 ARM64 Android 测试设备后，可用 `python -B tests/elf_loader.py --modules build/cmake-arm` 验证系统链接、C++ 异常、TLS、重定位、插件注册及帧传输。`--modules` 指向已有的 Android CMake 输出目录，省略时只测独立样例与帧传输。测试使用设备上的临时目录，结束后清理。
