import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../input/button_ids.dart';
import '../input/button_layout.dart';
import '../input/plugin_panel.dart';
import '../input/pointer_gestures.dart';
import '../input/runtime_input.dart';
import '../input/widgets/binding_editor.dart';
import '../input/widgets/button_manager.dart';
import '../input/widgets/direction_pad.dart';
import '../input/widgets/layout_tools.dart';
import '../input/widgets/plugin_sidebar.dart';
import '../input/widgets/runtime_keyboard.dart';
import '../widgets/boot_scene.dart';
import '../widgets/components.dart';
import '../widgets/game_canvas.dart';
import '../widgets/plugin_page.dart';
import '../widgets/session_controls.dart';

enum StageMode {
  play,
  preview,
  design,
  defaults,
  test;

  bool get editor => this == design || this == defaults;
  bool get isolated => editor || this == test;
}

Future<void> openContainerStage(
  BuildContext context,
  OchaStore store,
  OchaContainer item, {
  StageMode mode = StageMode.play,
  Set<OchaPlugin>? scope,
}) => Navigator.of(context).push<void>(
  PageRouteBuilder(
    transitionDuration: Duration.zero,
    reverseTransitionDuration: Duration.zero,
    pageBuilder: (_, _, _) => RuntimeStageScreen(
      container: item,
      store: store,
      mode: mode,
      scope: scope,
    ),
  ),
);

class RuntimeStageScreen extends StatefulWidget {
  const RuntimeStageScreen({
    super.key,
    required this.container,
    required this.store,
    this.mode = StageMode.play,
    this.scope,
  });

  final OchaContainer container;
  final OchaStore store;
  final StageMode mode;
  final Set<OchaPlugin>? scope;

  @override
  State<RuntimeStageScreen> createState() => _RuntimeStageScreenState();
}

enum _MenuAction { edit, bindings, keyboard, hide, restore, exit }

class _RuntimeStageScreenState extends State<RuntimeStageScreen>
    with WidgetsBindingObserver {
  GameCanvas? _game;
  String? _launchMessage;
  ({String message, Timer timer})? _toast;
  bool _trial = false;
  bool _rotated = false;
  bool get _testing => widget.mode == StageMode.test || _trial;
  bool get _editControls =>
      (widget.mode.editor || _liveDraft != null) && !_trial;
  bool get _haptics => profile.haptics ?? widget.store.haptics;
  PresetLayout get _preset => profile.layout ?? widget.store.touchLayout;
  double get _presetOpacity => widget.store.presetOpacity(profile);

  void _feedback() {
    if (_haptics) HapticFeedback.lightImpact();
  }

  void _saveBindings() {
    if (widget.mode == StageMode.play) widget.store.saveControls();
  }

  void _saveDefaults() {
    if (widget.mode == StageMode.defaults) widget.store.saveControls();
  }

  set _preset(PresetLayout layout) {
    if (widget.mode == StageMode.defaults) {
      widget.store.touchLayout = layout;
    } else {
      profile.layout = layout;
    }
  }

  void _changePreset(PresetLayout layout) {
    if (identical(layout, _preset)) return;
    setState(() => _preset = layout);
    _saveDefaults();
  }

  final _inputMonitor = InputMonitor();
  ContainerProfile get profile => widget.container.profile;

  bool _collapsed = false;
  bool _editorBelow = false;
  bool _keyboardTop = false;
  void _moveKeyboard() => setState(() => _keyboardTop = !_keyboardTop);
  bool _snap = false;
  final _history = <List<OverlayKey>>[];
  final _future = <List<OverlayKey>>[];
  List<OverlayKey>? _liveDraft;
  bool get _inheritsPreset =>
      profile.inputMode == InputMode.preset && profile.customKeys.isEmpty;
  double? get _draftOpacity =>
      _liveDraft != null && _inheritsPreset ? _presetOpacity : null;
  List<OverlayKey> get _keys => _liveDraft ?? profile.customKeys;
  ButtonLayout get _layout => ButtonLayout(_keys);
  bool get _separate => _keys.any((key) => key.landscape != null);

  void _setKeys(List<OverlayKey> keys) {
    if (_liveDraft != null) {
      _liveDraft = keys;
    } else {
      profile.customKeys = keys;
    }
  }

  void _commit(ButtonLayout layout) {
    _remember();
    setState(() => _setKeys(layout.items));
  }

  void _beginLiveEdit({String? label, List<String>? keys}) {
    if (widget.mode.isolated || _liveDraft != null || _game == null) return;
    // Copy a preset only the first time. Editing must never replace an existing
    // container layout or mutate global defaults.
    var layout = _layout;
    if (_inheritsPreset) {
      layout = ButtonLayout.preset(_preset, _router.bindings);
    }
    if (keys != null && !layout.canAdd) {
      showNotice(context, '布局已满，请先移除一个按键');
      return;
    }
    _resetInput();
    setState(() {
      _history.clear();
      _future.clear();
      _liveDraft = layout.items;
      if (keys != null) {
        _remember();
        final name = (label ?? '')
            .trim()
            .characters
            .take(InputSpec.maxLabel)
            .toString();
        final button = layout.create(
          label: name.isEmpty ? '按键' : name,
          keys: InputSpec.chord(keys),
        );
        _liveDraft = layout.add(button).items;
      }
    });
    _syncPause();
  }

  void _endLiveEdit({required bool save}) {
    _resetInput();
    setState(() {
      if (save) {
        _layout.saveTo(profile, opacity: _draftOpacity);
        _restoreControls();
      }
      _liveDraft = null;
      _history.clear();
      _future.clear();
    });
    _syncPause();
    if (save) _saveBindings();
  }

  void _remember() {
    _future.clear();
    if (_history.length >= 40) _history.removeAt(0);
    _history.add(_keys);
  }

  bool _bindingSheet = false;
  bool get _current => mounted && ModalRoute.of(context)?.isCurrent == true;
  bool get _background => switch (WidgetsBinding.instance.lifecycleState) {
    null || AppLifecycleState.resumed => false,
    _ => true,
  };
  bool get _acceptsInput => !_editControls && !_background && _current;

  void _syncPause() =>
      _game?.setPaused(_background || _liveDraft != null || _bindingSheet);

  int _generation = 0;
  late final _router = InputRouter(profile.bindings, (event) {
    if (!widget.mode.isolated && _liveDraft == null) {
      _game?.input(event);
    } else if (_testing) {
      _inputMonitor.accept(event);
    }
  });
  bool _controlsHidden = false;
  InputMode? _keyboard;
  InputMode get _mode {
    if (_liveDraft != null) return InputMode.layout;
    return _keyboard ??
        (_controlsHidden ? InputMode.direct : profile.inputMode);
  }

  void _restoreControls() {
    _controlsHidden = false;
    _keyboard = null;
  }

  late final _surface = PointerGestures(
    _router,
    profile.pointer,
    profile.pointerSpeed,
  );
  bool get _typing => _mode.usesKeyboard;

  void _enterImmersive() {
    if (!widget.mode.isolated) {
      SystemChrome.setEnabledSystemUIMode(
        _game?.fullscreen == false
            ? SystemUiMode.edgeToEdge
            : SystemUiMode.immersiveSticky,
      );
    }
  }

  @override
  void initState() {
    super.initState();
    _enterImmersive();
    HardwareKeyboard.instance.addHandler(_hardware);
    WidgetsBinding.instance.addObserver(this);
    if (!widget.mode.isolated) {
      final engines = widget.store.available.where(
        (plugin) =>
            plugin.kind == PluginKind.engines &&
            (widget.scope?.contains(plugin) ??
                widget.store.includes(plugin, widget.container.id)),
      );
      _orient(
        engines.length == 1 ? profile.direction : ScreenDirection.portrait,
      );
      unawaited(_start());
    } else if (profile.direction != ScreenDirection.auto) {
      _orient(profile.direction);
    }
  }

  void _orient(ScreenDirection direction) {
    SystemChrome.setPreferredOrientations(switch (direction) {
      ScreenDirection.landscape => [
        DeviceOrientation.landscapeLeft,
        DeviceOrientation.landscapeRight,
      ],
      ScreenDirection.portrait => [
        DeviceOrientation.portraitUp,
        DeviceOrientation.portraitDown,
      ],
      ScreenDirection.auto => [],
    });
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _enterImmersive();
    } else {
      _resetInput();
    }
    _syncPause();
  }

  void _showToast(String message) {
    if (!mounted) return;
    _toast?.timer.cancel();
    final timer = Timer(const Duration(milliseconds: 1800), () {
      setState(() => _toast = null);
    });
    setState(() => _toast = (message: message, timer: timer));
  }

  Future<void> _start() async {
    final item = widget.container;
    try {
      final store = widget.store;
      final scope = widget.scope;
      final candidates = store.available
          .where(
            (plugin) => scope == null
                ? store.includes(plugin, item.id)
                : scope.contains(plugin),
          )
          .toList();
      final engines = candidates
          .where((p) => p.kind == PluginKind.engines)
          .toList();
      final installedEngines = store.available
          .where((p) => p.kind == PluginKind.engines)
          .toList();
      OchaPlugin? chosenEngine;
      if (engines.length == 1) {
        chosenEngine = engines.single;
      } else if (engines.isEmpty && installedEngines.length == 1) {
        // A container with one installed engine should start directly. The
        // picker is only useful when the user actually has a choice.
        chosenEngine = installedEngines.single;
        if (scope == null) store.include(chosenEngine, item.id, true);
      } else {
        final options = engines.isNotEmpty ? engines : installedEngines;
        if (options.isEmpty) {
          throw const FormatException('没有可用的引擎插件');
        }
        chosenEngine = await _pickEngine('选择引擎', options);
        if (!mounted) return;
        if (chosenEngine == null) {
          Navigator.pop(context);
          return;
        }
        if (scope == null) {
          store.include(chosenEngine, item.id, true);
        }
      }
      final enabled = [
        chosenEngine,
        ...candidates.where((p) => p.kind != PluginKind.engines),
      ];
      _orient(profile.direction);
      final view = await GameCanvas.open(
        widget.store.engine,
        item.id,
        enabled.map((p) => p.id),
        _showToast,
      );
      if (!mounted) {
        view.dispose();
        return;
      }
      _router.panels = view.panel;
      _applyPluginConfig(view, item, candidates);
      setState(() => _game = view);
      _syncPause();
      view.onCloseGame = () {
        if (_current) unawaited(_exit());
      };
      view.onDisplayMode = () {
        if (_current) _enterImmersive();
      };
      if (view.fullscreen != null) _enterImmersive();
      if (view.playerEntry != null) {
        await view.runPlayer(item.id, _showGame);
        if (mounted) Navigator.pop(context);
        return;
      }
      if (view.isNative) _showGame();
    } catch (error) {
      if (!mounted) return;
      setState(() {
        _launchMessage = operationError(error, '启动游戏');
      });
    }
  }

  void _applyPluginConfig(
    GameCanvas view,
    OchaContainer item,
    Iterable<OchaPlugin> plugins,
  ) {
    final panel = view.panel.value;
    if (panel == null) return;
    final byId = {for (final plugin in plugins) plugin.id: plugin};
    for (final control in panel.items) {
      final parts = control.buttonId.split(':');
      if (parts.length != 3) continue;
      final plugin = byId[parts[1]];
      if (plugin == null || control.kind == ControlKind.button) continue;
      final id = control.id;
      final value = plugin.globalConfigIds.contains(id)
          ? widget.store.globalPluginConfig(plugin.id)[id]
          : plugin.containerConfigIds.contains(id)
          ? widget.store.containerPluginConfig(item, plugin.id)[id]
          : null;
      if (value != null && value != control.value) view.configure(id, value);
    }
  }

  Future<OchaPlugin?> _pickEngine(
    String title,
    List<OchaPlugin> options,
  ) async {
    _orient(ScreenDirection.portrait);
    try {
      final picked = await pickEngineSheet(
        context,
        options,
        allowNone: false,
        title: title,
      );
      return picked?.engine;
    } finally {
      if (mounted) _orient(profile.direction);
    }
  }

  void _showGame() {
    if (!mounted) return;
    setState(() {});
  }

  Orientation? _orientation;
  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final current = MediaQuery.orientationOf(context);
    if (_orientation != null && _orientation != current) {
      // A rotating keyboard may reflow and lose the original pointer targets.
      _resetInput();
    }
    _orientation = current;
  }

  @override
  void dispose() {
    if (!widget.mode.isolated) {
      SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
    }
    if (_rotated || profile.direction != ScreenDirection.auto) {
      _orient(ScreenDirection.auto);
    }
    HardwareKeyboard.instance.removeHandler(_hardware);
    WidgetsBinding.instance.removeObserver(this);
    _toast?.timer.cancel();
    _surface.dispose();
    _router.reset();
    _router.panels = null;
    _game?.dispose();
    _inputMonitor.dispose();

    super.dispose();
  }

  void _resetInput() {
    _surface.reset();
    _router.reset();
    if (mounted) setState(() => _generation++);
  }

  bool _hardware(KeyEvent event) => _acceptsInput && _router.hardware(event);

  Future<void> _exit() async {
    if (!_current) return;
    if (profile.confirmExit) {
      final yes = await showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          title: Text(widget.mode.isolated ? '退出预览？' : '退出容器？'),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(ctx),
              child: const Text('继续'),
            ),
            FilledButton(
              onPressed: () => Navigator.pop(ctx, true),
              child: const Text('退出'),
            ),
          ],
        ),
      );
      if (yes != true) return;
    }
    _game?.setPaused(true);
    if (_rotated || profile.direction != ScreenDirection.auto) {
      _orient(ScreenDirection.auto);
    }
    if (mounted) Navigator.pop(context);
  }

  Future<void> _manageBindings() async {
    if (_game == null || !_current || _liveDraft != null) return;
    _resetInput();
    _bindingSheet = true;
    _syncPause();
    try {
      await editBindings(
        context,
        widget.container,
        panel: _router.panel,
        onChanged: _saveBindings,
      );
    } finally {
      _bindingSheet = false;
      if (mounted) _syncPause();
    }
  }

  Future<void> _menu() async {
    if (!_current) return;
    _resetInput();

    final selection = await showModalBottomSheet<_MenuAction>(
      context: context,
      useSafeArea: true,
      isScrollControlled: true,
      showDragHandle: false,
      backgroundColor: Colors.transparent,
      barrierColor: Colors.black26,
      elevation: 0,
      builder: (ctx) {
        Widget action(
          _MenuAction? id,
          IconData icon,
          String label, {
          bool primary = false,
        }) => Expanded(
          child: InkWell(
            borderRadius: BorderRadius.circular(16),
            onTap: () => Navigator.pop(ctx, id),
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 3, vertical: 6),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  CircleAvatar(
                    radius: 20,
                    backgroundColor: primary
                        ? widget.store.accent.primary
                        : Colors.white12,
                    child: Icon(icon, size: 21, color: Colors.white),
                  ),
                  const SizedBox(height: 6),
                  FittedBox(
                    fit: BoxFit.scaleDown,
                    child: Text(
                      label,
                      style: const TextStyle(
                        color: Colors.white,
                        fontSize: 12,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ),
        );
        return SafeArea(
          top: false,
          child: SingleChildScrollView(
            child: Container(
              constraints: const BoxConstraints(maxWidth: 400),
              margin: const EdgeInsets.fromLTRB(14, 0, 14, 16),
              padding: const EdgeInsets.fromLTRB(10, 12, 10, 10),
              decoration: BoxDecoration(
                color: const Color(0xf2252932),
                borderRadius: BorderRadius.circular(28),
              ),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  if (profile.showTitle)
                    Padding(
                      padding: const EdgeInsets.fromLTRB(12, 0, 12, 6),
                      child: Align(
                        alignment: Alignment.centerLeft,
                        child: Text(
                          widget.container.name,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(
                            color: Colors.white70,
                            fontSize: 13,
                            fontWeight: FontWeight.w500,
                          ),
                        ),
                      ),
                    ),
                  Padding(
                    padding: const EdgeInsets.fromLTRB(4, 0, 4, 12),
                    child: SurfaceSelector(
                      mode: _surface.mode,
                      dark: true,
                      onSelect: (mode) {
                        setState(() => _surface.mode = mode);
                        Navigator.pop(ctx);
                      },
                    ),
                  ),
                  Row(
                    children: [
                      action(
                        null,
                        Icons.play_arrow_rounded,
                        '继续',
                        primary: true,
                      ),
                      if (_game case GameCanvas(playerEntry: null)) ...[
                        action(
                          _MenuAction.edit,
                          Icons.open_with_rounded,
                          '编辑布局',
                        ),
                        action(
                          _MenuAction.bindings,
                          Icons.swap_horiz_rounded,
                          '输入绑定',
                        ),
                      ],
                      if (!_typing)
                        action(
                          _MenuAction.keyboard,
                          Icons.keyboard_outlined,
                          '显示键盘',
                        ),
                      if (_mode != InputMode.direct)
                        action(
                          _MenuAction.hide,
                          Icons.visibility_off_outlined,
                          '隐藏按键',
                        ),
                      if (_mode != profile.inputMode &&
                          profile.inputMode != InputMode.direct &&
                          profile.inputMode != InputMode.keyboard)
                        action(
                          _MenuAction.restore,
                          Icons.gamepad_outlined,
                          '恢复控件布局',
                        ),
                      action(
                        _MenuAction.exit,
                        Icons.logout_rounded,
                        widget.mode.isolated ? '退出预览' : '退出容器',
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ),
        );
      },
    );
    if (!mounted) return;
    switch (selection) {
      case null:
        return;
      case _MenuAction.exit:
        await _exit();
      case _MenuAction.edit:
        _beginLiveEdit();
      case _MenuAction.bindings:
        await _manageBindings();
      case _MenuAction.keyboard:
        setState(() => _keyboard = InputMode.keyboard);
      case _MenuAction.hide:
        setState(() {
          _keyboard = null;
          _controlsHidden = true;
        });
      case _MenuAction.restore:
        setState(_restoreControls);
    }
  }

  void _hideKeyboard() {
    if (widget.mode == StageMode.test) return _endTest();
    _resetInput();
    setState(() {
      _keyboard = null;
      if (profile.inputMode.usesKeyboard) _controlsHidden = true;
    });
  }

  Widget _backdrop(OchaContainer item) {
    final scene = LayoutBuilder(
      builder: (context, box) {
        void pointer(PointerEvent e) {
          if (!_acceptsInput) return;
          if (_game?.webEntry != null && _surface.mode == SurfaceMode.touch) {
            return;
          }
          _surface.handle(e, box.biggest);
        }

        return Listener(
          key: const ValueKey('runtime-viewport'),
          behavior: HitTestBehavior.opaque,
          onPointerDown: pointer,
          onPointerUp: pointer,
          onPointerCancel: pointer,
          onPointerHover: pointer,
          onPointerMove: pointer,
          onPointerSignal: pointer,
          child: ClipRect(
            child: Stack(
              fit: StackFit.expand,
              children: [
                if (_game == null) BootSceneBackdrop(accent: item.accentColor),
                if (_game case final game?)
                  RepaintBoundary(
                    child: ListenableBuilder(
                      listenable: game,
                      builder: (_, _) => Stack(
                        fit: StackFit.expand,
                        children: [
                          if (game.webEntry case final entry?)
                            IgnorePointer(
                              ignoring:
                                  _surface.mode != SurfaceMode.touch ||
                                  _liveDraft != null ||
                                  !_acceptsInput,
                              child: AndroidView(
                                key: ValueKey(game.id),
                                viewType: 'dev.ocha/local-web',
                                creationParams: {
                                  'game': item.id,
                                  'entry': entry,
                                },
                                creationParamsCodec:
                                    const StandardMessageCodec(),
                                onPlatformViewCreated: (id) =>
                                    game.connectWeb(id, _showGame),
                              ),
                            )
                          else ...[
                            if (game.textureId case final texId?)
                              Texture(textureId: texId),
                            CustomPaint(painter: ScenePainter(game)),
                          ],
                        ],
                      ),
                    ),
                  ),
                if (profile.dim > 0)
                  IgnorePointer(
                    child: ColoredBox(
                      color: alphaOf(Colors.black, profile.dim),
                    ),
                  ),
                if (!_editControls && _surface.mode != SurfaceMode.touch)
                  PreviewCursor(cursor: _surface.cursor),
              ],
            ),
          ),
        );
      },
    );
    final ratio =
        profile.ratio.value ??
        (_game?.isNative == true ? GameCanvas.aspectRatio : null);
    return ratio == null
        ? scene
        : Center(
            child: AspectRatio(aspectRatio: ratio, child: scene),
          );
  }

  void _toggleTrial() {
    _resetInput();
    setState(() => _trial = !_trial);
  }

  void _endTest() {
    if (_trial) {
      _toggleTrial();
    } else {
      Navigator.pop(context);
    }
  }

  void _flipTools() => setState(() => _editorBelow = !_editorBelow);

  void _finishEditing() {
    if (_liveDraft != null) {
      _endLiveEdit(save: true);
      return;
    }
    Navigator.pop(context);
  }

  @override
  Widget build(BuildContext context) {
    final show = widget.mode.editor || _mode != InputMode.direct;
    final feedbackBelow = _typing ? _keyboardTop : _editorBelow;
    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: SystemUiOverlayStyle.light.copyWith(
        statusBarColor: Colors.transparent,
        systemNavigationBarColor: Colors.transparent,
      ),
      child: PopScope(
        canPop: false,
        onPopInvokedWithResult: (popped, _) {
          if (popped) return;
          if (_testing) {
            _endTest();
          } else if (_liveDraft != null) {
            _endLiveEdit(save: false);
          } else if (_editControls) {
            _finishEditing();
          } else if (_game?.modal == true) {
            _game?.back();
          } else {
            _menu();
          }
        },
        child: Scaffold(
          backgroundColor: Colors.black,
          body: Stack(
            fit: StackFit.expand,
            children: [
              _backdrop(widget.container),
              if (_toast case final toast?)
                IgnorePointer(
                  child: SafeArea(
                    child: Align(
                      alignment: Alignment.topCenter,
                      child: Container(
                        margin: const EdgeInsets.only(top: 14),
                        padding: const EdgeInsets.symmetric(
                          horizontal: 16,
                          vertical: 8,
                        ),
                        decoration: BoxDecoration(
                          color: const Color(0xCC141820),
                          borderRadius: BorderRadius.circular(20),
                        ),
                        child: Text(
                          toast.message,
                          style: const TextStyle(
                            color: Colors.white,
                            fontSize: 13,
                            fontWeight: FontWeight.w500,
                          ),
                        ),
                      ),
                    ),
                  ),
                ),
              if (_launchMessage case final message?)
                SafeArea(
                  child: Center(
                    child: SingleChildScrollView(
                      padding: const EdgeInsets.all(28),
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Text(
                            message,
                            textAlign: TextAlign.center,
                            style: const TextStyle(color: Colors.white),
                          ),
                          TextButton(
                            onPressed: () => Navigator.pop(context),
                            child: const Text('返回容器库'),
                          ),
                        ],
                      ),
                    ),
                  ),
                )
              else if (show || _testing)
                SafeArea(
                  child: Stack(
                    fit: StackFit.expand,
                    children: [
                      if (show)
                        KeyedSubtree(
                          key: ValueKey(_generation),
                          child: _inputOverlay(),
                        ),
                      if (_testing)
                        Align(
                          alignment: feedbackBelow
                              ? Alignment.bottomCenter
                              : Alignment.topCenter,
                          child: InputFeedbackBar(
                            monitor: _inputMonitor,
                            below: feedbackBelow,
                            onFlip: _typing ? _moveKeyboard : _flipTools,
                            onClose: _endTest,
                            editing: _trial,
                          ),
                        ),
                      if (_editControls)
                        Align(
                          alignment: _editorBelow
                              ? Alignment.bottomCenter
                              : Alignment.topCenter,
                          child: _mode == InputMode.layout
                              ? _customBar()
                              : _editor(),
                        ),
                    ],
                  ),
                ),
              if (_game?.isNative == true &&
                  _liveDraft == null &&
                  _launchMessage == null)
                SafeArea(
                  child: Align(
                    alignment: Alignment.centerRight,
                    child: PluginSidebar(
                      router: _router,
                      profile: profile,
                      store: widget.store,
                      container: widget.container,
                      onConfig: _game!.configure,
                      onPlace: (label, keys) =>
                          _beginLiveEdit(label: label, keys: keys),
                      onEditLayout: _beginLiveEdit,
                      onBindingsChanged: _saveBindings,
                    ),
                  ),
                ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _inputOverlay() {
    final panel = _router.panels;
    if (panel == null || _liveDraft != null || _mode == InputMode.preset) {
      return _overlayControls();
    }
    return ListenableBuilder(
      listenable: panel,
      builder: (_, _) => _overlayControls(),
    );
  }

  Widget _overlayControls() {
    if (_typing) {
      return RuntimeKeyboard(
        top: _keyboardTop,
        onMove: _moveKeyboard,
        compact: _mode == InputMode.strip,
        shortcuts: profile.shortcuts,
        onCompact: (compact) => setState(
          () => _keyboard = compact ? InputMode.strip : InputMode.keyboard,
        ),
        router: _router,
        onHide: _hideKeyboard,
        feedback: _feedback,
      );
    }
    if (widget.mode.isolated || _liveDraft != null) return _controls();
    return IdleControls(delay: profile.fadeDelay, child: _controls());
  }

  Future<void> _editCustom({String? id, bool pad = false}) async {
    final before = _layout;
    final old = id == null ? null : before.byId[id];
    if (old == null && (id != null || !before.canAdd)) return;
    final change = await editOverlayKey(
      context,
      widget.container,
      old ?? before.create(pad: pad),
      usedIds: old == null ? before.byId.keys : null,
      panel: _router.panel,
    );
    if (change == null || !mounted || !_editControls) return;
    final current = _layout;
    final next = change.button;
    if (old != null) {
      _commit(
        next == null
            ? current.remove(old.id)
            : current.update(old.id, (_) => next),
      );
      return;
    }
    if (next != null && current.canAdd && !current.byId.containsKey(next.id)) {
      _commit(current.add(next));
    }
  }

  Future<void> _manageButtons() async {
    final operation = await manageButtons(context, _layout);
    if (operation == null || !mounted || !_editControls) return;
    final id = operation.id;
    final current = _layout;
    if (!current.byId.containsKey(id)) return;
    switch (operation.operation) {
      case ButtonOperation.edit:
        await _editCustom(id: id);
      case ButtonOperation.duplicate:
        _commit(current.duplicate(id));
      case ButtonOperation.visibility:
        _commit(
          current.update(
            id,
            (b) => b.withPositions(
              b.position(false),
              b.landscape,
              hidden: !b.hidden,
            ),
          ),
        );
      case ButtonOperation.front:
      case ButtonOperation.back:
        _commit(
          current.moveLayer(
            id,
            front: operation.operation == ButtonOperation.front,
          ),
        );
      case ButtonOperation.remove:
        _commit(current.remove(id));
    }
  }

  Widget _flipBar() => IconButton(
    tooltip: _editorBelow ? '工具栏置顶' : '工具栏置底',
    icon: Icon(
      _editorBelow
          ? Icons.vertical_align_top_rounded
          : Icons.vertical_align_bottom_rounded,
      size: 20,
    ),
    onPressed: _flipTools,
  );

  void _switchPositions() {
    final wide = MediaQuery.orientationOf(context) == Orientation.landscape;
    final split = !_separate;
    _remember();
    final keys = [
      for (final key in _keys)
        key.withPositions(
          key.position(wide),
          split ? key.position(wide) : null,
        ),
    ];
    setState(() => _setKeys(keys));
  }

  void _rotate() {
    _rotated = true;
    final wide = MediaQuery.orientationOf(context) == Orientation.landscape;
    _orient(wide ? ScreenDirection.portrait : ScreenDirection.landscape);
  }

  Widget _customBar() {
    final keys = _keys;
    final canAdd = keys.length < InputSpec.maxButtons;
    void restore(List<List<OverlayKey>> from, List<List<OverlayKey>> to) {
      setState(() {
        to.add(_keys);
        _setKeys(from.removeLast());
      });
    }

    return LayoutTools(
      below: _editorBelow,
      snap: _snap,
      separate: _separate,
      add: canAdd ? _editCustom : null,
      addPad: canAdd ? () => _editCustom(pad: true) : null,
      onManage: keys.isEmpty ? null : _manageButtons,
      onCancel: _liveDraft == null ? null : () => _endLiveEdit(save: false),
      undo: _history.isEmpty ? null : () => restore(_history, _future),
      redo: _future.isEmpty ? null : () => restore(_future, _history),
      onFlip: _flipTools,
      onSnap: () => setState(() => _snap = !_snap),
      onRotate: _rotate,
      onSeparate: keys.isEmpty ? null : _switchPositions,
      onTry: _toggleTrial,
      onDone: _finishEditing,
    );
  }

  Widget _controls() => LayoutBuilder(
    builder: (context, box) {
      final custom = _mode == InputMode.layout;
      final keys = custom ? _keys.where((key) => !key.hidden) : _preset.buttons;
      return Stack(
        children: [
          if (custom && _editControls && _snap)
            const Positioned.fill(
              child: IgnorePointer(
                child: RepaintBoundary(
                  child: CustomPaint(painter: AlignmentGrid()),
                ),
              ),
            ),
          if (custom && _editControls && keys.isEmpty)
            const Center(
              child: IgnorePointer(
                child: Text(
                  '点 + 添加按键，或在「管理按键」中显示隐藏的按键',
                  textAlign: TextAlign.center,
                  style: TextStyle(color: Colors.white70, fontSize: 14),
                ),
              ),
            ),
          for (final b in keys)
            if (!custom ||
                _editControls ||
                _testing ||
                b.pad != null ||
                _router.available(b.keys))
              _button(b, box.biggest, custom),
        ],
      );
    },
  );

  Widget _button(OverlayKey b, Size area, bool custom) {
    final buttonId = custom
        ? b.buttonId
        : ButtonId.preset(_preset.preset.name, b.id);
    final arrow = custom
        ? null
        : switch (b.id) {
            'up' => Icons.keyboard_arrow_up_rounded,
            'down' => Icons.keyboard_arrow_down_rounded,
            'left' => Icons.keyboard_arrow_left_rounded,
            'right' => Icons.keyboard_arrow_right_rounded,
            _ => null,
          };
    final wide = MediaQuery.orientationOf(context) == Orientation.landscape;
    final position = b.position(wide);
    final factor = profile.buttonScale;
    final size = custom
        ? b.width
        : math.min(
            b.width,
            math.min(area.width / (b.circle ? 7.6 : 5.3), area.height / 7),
          );
    final w = math.min(
      b.circle ? area.shortestSide : area.width,
      size * factor,
    );
    final h = math.min(
      area.height,
      b.circle
          ? w
          : custom
          ? b.height * factor
          : math.min(40.0, w),
    );
    final dx = math.max(1.0, area.width - w),
        dy = math.max(1.0, area.height - h);
    final opacity = custom ? _draftOpacity ?? profile.opacity : _presetOpacity;
    Widget face(bool held) => Opacity(
      opacity: held || _editControls ? 1 : opacity,
      child: DecoratedBox(
        decoration: BoxDecoration(
          color: held ? widget.store.accent.deep : Colors.black45,
          borderRadius: BorderRadius.circular(b.circle ? 200 : 12),
          border: Border.all(
            color: _editControls
                ? widget.container.accentColor
                : Colors.white60,
            width: _editControls ? 2 : 1,
          ),
        ),
        child: Center(
          child: Padding(
            padding: const EdgeInsets.all(4),
            child: FittedBox(
              fit: BoxFit.scaleDown,
              child: arrow == null
                  ? Text(
                      b.label,
                      style: const TextStyle(
                        color: Colors.white,
                        fontWeight: FontWeight.w700,
                      ),
                    )
                  : Icon(
                      arrow,
                      color: Colors.white,
                      size: 29,
                      semanticLabel: b.label,
                    ),
            ),
          ),
        ),
      ),
    );
    final pad = b.pad == null
        ? null
        : DirectionPad(
            button: b,
            preview: _testing,
            router: _router,
            opacity: _editControls ? 1 : opacity,
            editing: _editControls,
            accent: widget.store.accent.primary,
            feedback: _feedback,
          );
    final content = _editControls
        ? GestureDetector(
            onTap: custom ? () => _editCustom(id: b.id) : null,
            onPanStart: custom ? (_) => _remember() : null,
            onPanUpdate: (event) => setState(() {
              final x = event.delta.dx / dx, y = event.delta.dy / dy;
              if (custom) {
                final layout = _layout;
                final key = layout.byId[b.id];
                if (key == null) return;
                final separated = key.landscape == null && layout.separate
                    ? key.withPositions(
                        key.position(false),
                        key.position(false),
                      )
                    : key;
                _setKeys(
                  layout
                      .update(b.id, (_) => separated.move(x, y, wide: wide))
                      .items,
                );
              } else {
                _preset = _preset.move(b.id, x, y);
              }
            }),
            onPanEnd: (_) {
              if (!custom) {
                _saveDefaults();
              } else if (_snap) {
                final layout = _layout;
                final key = layout.byId[b.id];
                if (key == null) return;
                double align(double t, double length, double span) {
                  final center = t * length + span / 2;
                  return ((center / AlignmentGrid.spacing).round() *
                              AlignmentGrid.spacing -
                          center) /
                      length;
                }

                final next = key.move(
                  align(key.position(wide).dx, dx, w),
                  align(key.position(wide).dy, dy, h),
                  wide: wide,
                );
                setState(
                  () => _setKeys(layout.update(b.id, (_) => next).items),
                );
              }
            },
            child: pad ?? face(false),
          )
        : pad ??
              HeldKey(
                onDown: (id) {
                  _feedback();
                  if (custom) {
                    _router.pressButton(
                      buttonId,
                      id,
                      b.keys,
                      preview: _testing,
                    );
                  } else {
                    _router.press((buttonId, id), b.keys.single);
                  }
                },
                onUp: (id, cancel) =>
                    _router.releaseButton(buttonId, id, cancel: cancel),
                builder: face,
              );
    return Positioned(
      key: ValueKey(buttonId),
      left: position.dx * dx,
      top: position.dy * dy,
      width: w,
      height: h,
      child: b.circle ? ClipOval(child: content) : content,
    );
  }

  Widget _editor() {
    final size = MediaQuery.sizeOf(context);
    final landscape =
        MediaQuery.orientationOf(context) == Orientation.landscape;
    return ConstrainedBox(
      constraints: BoxConstraints(
        maxWidth: landscape ? math.min(size.width * .86, 760) : 680,
        maxHeight: size.height * (landscape ? .78 : .46),
      ),
      child: SingleChildScrollView(
        padding: EdgeInsets.fromLTRB(14, _collapsed ? 4 : 8, 14, 4),
        child: SurfaceCard(
          padding: EdgeInsets.fromLTRB(10, 0, 10, _collapsed ? 0 : 6),
          radius: 24,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Row(
                children: [
                  IconButton(
                    tooltip: _collapsed ? '展开' : '收起',
                    onPressed: () => setState(() => _collapsed = !_collapsed),
                    icon: Icon(
                      _collapsed
                          ? Icons.expand_more_rounded
                          : Icons.expand_less_rounded,
                    ),
                  ),
                  const Expanded(
                    child: FittedBox(
                      alignment: Alignment.centerLeft,
                      fit: BoxFit.scaleDown,
                      child: Text('控件布局', style: titleStyle),
                    ),
                  ),
                  IconButton(
                    tooltip: '重置位置',
                    onPressed: () => _changePreset(_preset.reset()),
                    icon: const Icon(Icons.restore_rounded),
                  ),
                  IconButton(
                    tooltip: '试按',
                    icon: const Icon(Icons.touch_app_outlined),
                    onPressed: _toggleTrial,
                  ),
                  _flipBar(),
                  TextButton(
                    onPressed: _finishEditing,
                    child: const Text('完成'),
                  ),
                ],
              ),
              if (!_collapsed) ...[
                TouchSelector(
                  preset: _preset.preset,
                  color: widget.store.accent.primary,
                  onChanged: (value) {
                    if (_haptics) HapticFeedback.selectionClick();
                    _changePreset(_preset.select(value));
                  },
                ),
                Row(
                  children: [
                    const Text('透明度', style: noteStyle),
                    Expanded(
                      child: Slider(
                        value: _presetOpacity,
                        min: .25,
                        max: 1,
                        onChanged: (value) => setState(() {
                          if (widget.mode == StageMode.defaults) {
                            widget.store.setTouchOpacity(value);
                          } else {
                            profile.opacity = value;
                          }
                        }),
                        onChangeEnd: (_) => _saveDefaults(),
                      ),
                    ),
                    Text(
                      '${(_presetOpacity * 100).round()}%',
                      style: noteStyle,
                    ),
                  ],
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}
