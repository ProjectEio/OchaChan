import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/store.dart';
import '../core/theme.dart';
import '../input/button_ids.dart';
import '../input/button_layout.dart';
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
import '../widgets/session_controls.dart';

/// Preview and per-container design share an isolated instance of the editor.
/// Nothing is written to the user's global controls or usage history here.
Future<void> openContainerStage(
  BuildContext context,
  OchaStore store,
  OchaContainer item, {
  Set<OchaPlugin>? scope,
  bool design = false,
  bool testOnly = false,
}) async {
  final local = store.forPreview(item, scope: scope);
  final route = MaterialPageRoute<void>(
    builder: (_) => ListenableBuilder(
      listenable: local,
      builder: (_, _) => RuntimeStageScreen(
        container: item,
        store: local,
        design: design,
        testOnly: testOnly,
        onBindingsChanged: store.saveInputBindings,
      ),
    ),
  );
  final nav = Navigator.of(context);
  try {
    await nav.push(route);
    if (design && item.profile.inputMode == InputMode.preset) {
      local.captureLayout(item.profile);
    }
    await route.completed;
  } finally {
    local.dispose();
  }
}

class RuntimeStageScreen extends StatefulWidget {
  const RuntimeStageScreen({
    super.key,
    required this.container,
    required this.store,
    this.design = false,
    this.testOnly = false,
    this.onBindingsChanged,
  }) : assert(design || testOnly || onBindingsChanged != null);

  final OchaContainer container;
  final bool design;
  final bool testOnly;
  final VoidCallback? onBindingsChanged;
  final OchaStore store;

  @override
  State<RuntimeStageScreen> createState() => _RuntimeStageScreenState();
}

class _RuntimeStageScreenState extends State<RuntimeStageScreen>
    with TickerProviderStateMixin {
  GameCanvas? _game;
  bool _firstFrame = false;
  String? _launchMessage;
  String? _toastMessage;
  Timer? _toastTimer;
  bool _finished = false;
  late final AnimationController _sceneCtrl;
  late final AnimationController _rippleCtrl;
  bool _trial = false;
  bool _rotated = false;
  bool get _isolated => widget.design || widget.testOnly;
  bool get _testing => widget.testOnly || _trial;
  bool get _editControls => (widget.design || _liveDraft != null) && !_trial;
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
  double? _draftOpacity;
  late InputMode _beforeEdit;
  List<OverlayKey> get _keys => _liveDraft ?? profile.customKeys;
  ButtonLayout get _layout => ButtonLayout(_keys);
  bool get _separate => _layout.separate;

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
    if (_isolated || _liveDraft != null || _game == null) return;
    // Copy a preset only the first time. Editing must never replace an existing
    // container layout or mutate global defaults.
    var layout = _layout;
    _draftOpacity = null;
    if (_baseMode == InputMode.preset && layout.items.isEmpty) {
      layout = ButtonLayout.preset(
        widget.store.touchPreset,
        widget.store.touchButtons,
        _router.bindings,
      );
      _draftOpacity = widget.store.touchOpacity;
    }
    if (keys != null && !layout.canAdd) {
      ScaffoldMessenger.of(context)
          .showSnackBar(const SnackBar(content: Text('布局已满，请先移除一个按键')));
      return;
    }
    _resetInput();
    _game!.setPaused(true);
    setState(() {
      _beforeEdit = _mode;
      _mode = InputMode.layout;
      _history.clear();
      _future.clear();
      _liveDraft = layout.items;
      if (keys != null) {
        _remember();
        final name = (label ?? '').trim().characters.take(24).toString();
        final button = layout.create(
          label: name.isEmpty ? '按键' : name,
          keys: InputSpec.chord(keys),
        );
        _liveDraft = layout.add(button).items;
      }
    });
  }

  void _endLiveEdit({required bool save}) {
    _resetInput();
    setState(() {
      if (save) {
        _layout.saveTo(profile, opacity: _draftOpacity);
        _baseMode = _mode = InputMode.layout;
        _beforeKeyboard = _mode;
      } else {
        _mode = _beforeEdit;
      }
      _liveDraft = null;
      _draftOpacity = null;
      _history.clear();
      _future.clear();
    });
    _game?.setPaused(_paused);
    if (save) widget.onBindingsChanged!();
  }

  void _remember() {
    _future.clear();
    if (_history.length >= 40) _history.removeAt(0);
    _history.add(_keys);
  }

  bool _confirming = false;
  bool _menuOpen = false;
  bool _bindingSheet = false;
  bool _paused = false;
  int _generation = 0;
  Offset? _lastTouch;
  AppLifecycleListener? _lifecycle;
  late final _router = InputRouter(profile.bindings, (event) {
    if (!_isolated && _liveDraft == null) {
      _game?.input(event);
    } else if (_testing) {
      _inputMonitor.accept(event);
    }
  });
  late InputMode _baseMode = profile.inputMode;
  late InputMode _mode = _baseMode;
  late final _surface = PointerGestures(
    _router,
    profile.pointer,
    profile.pointerSpeed,
  );
  InputMode _beforeKeyboard = InputMode.direct;
  bool get _typing => _mode == InputMode.keyboard || _mode == InputMode.strip;
  void _enterImmersive() {
    if (!_isolated) {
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
    _lifecycle = AppLifecycleListener(
      onStateChange: (state) {
        final nextPaused = state != AppLifecycleState.resumed;
        final wasPaused = _paused;
        _paused = nextPaused;
        if (nextPaused) _resetInput();
        _game?.setPaused(nextPaused || _liveDraft != null || _bindingSheet);
        if (!nextPaused && wasPaused) {
          _enterImmersive();
        }
      },
    );
    _rippleCtrl = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 440),
    );
    _sceneCtrl = AnimationController(
      vsync: this,
      duration: Duration(
        milliseconds: (7200 / math.max(profile.speed, .1)).round(),
      ),
    );
    if (profile.speed > 0) _sceneCtrl.repeat();
    if (!_isolated) unawaited(_start());
    if (profile.direction != ScreenDirection.auto) {
      SystemChrome.setPreferredOrientations(
        profile.direction == ScreenDirection.landscape
            ? [
                DeviceOrientation.landscapeLeft,
                DeviceOrientation.landscapeRight,
              ]
            : [DeviceOrientation.portraitUp, DeviceOrientation.portraitDown],
      );
    }
  }

  Future<void> _start() async {
    final item = widget.container;
    try {
      final enabled = widget.store.available.where(
        (p) => widget.store.enabledFor(p, item.id),
      );
      final view = await GameCanvas.open(item.id, enabled.map((p) => p.name), (
        message,
      ) {
        if (!mounted) return;
        _toastTimer?.cancel();
        setState(() => _toastMessage = message);
        _toastTimer = Timer(const Duration(milliseconds: 1800), () {
          if (mounted) setState(() => _toastMessage = null);
        });
      });
      if (!mounted) {
        view.dispose();
        return;
      }
      void firstFrame() {
        if (!mounted || _game != view || _firstFrame) return;
        _sceneCtrl.stop();
        setState(() => _firstFrame = true);
      }

      void syncPanel() => _router.panel = view.panel.value;
      view.panel.addListener(syncPanel);
      syncPanel();
      setState(() => _game = view);
      view.onCloseGame = () {
        if (mounted &&
            _game == view &&
            ModalRoute.of(context)?.isCurrent == true) {
          unawaited(_exit());
        }
      };
      view.onDisplayMode = () {
        if (mounted &&
            _game == view &&
            ModalRoute.of(context)?.isCurrent == true) {
          _enterImmersive();
        }
      };
      if (view.fullscreen != null) _enterImmersive();
      if (view.playerEntry != null) {
        await view.runPlayer(item.id, firstFrame);
        if (mounted) Navigator.pop(context);
      } else if (view.webEntry == null) {
        firstFrame();
      } else {
        view.onWebFrame = firstFrame;
      }
    } catch (error) {
      if (mounted)
        setState(() {
          _finished = true;
          _launchMessage = error is PlatformException
              ? error.message ?? error.code
              : '$error';
        });
    }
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
    if (!_isolated) {
      SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
    }
    if (_rotated || profile.direction != ScreenDirection.auto) {
      SystemChrome.setPreferredOrientations([]);
    }
    HardwareKeyboard.instance.removeHandler(_hardware);
    _lifecycle?.dispose();
    _toastTimer?.cancel();
    _game?.dispose();
    _surface.dispose();
    _router.reset();
    _inputMonitor.dispose();

    _sceneCtrl.dispose();
    _rippleCtrl.dispose();
    super.dispose();
  }

  void _resetInput() {
    _surface.reset();
    _router.reset();
    if (mounted) setState(() => _generation++);
  }

  bool _hardware(KeyEvent event) {
    if (!mounted ||
        _editControls ||
        _paused ||
        _menuOpen ||
        ModalRoute.of(context)?.isCurrent != true) {
      return false;
    }
    return _router.hardware(event);
  }

  Future<void> _exit() async {
    if (_confirming) return;
    if (profile.confirmExit) {
      _confirming = true;
      final yes = await showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          title: Text(_isolated ? '退出预览？' : '退出容器？'),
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
      _confirming = false;
      if (!mounted || yes != true) return;
    }
    if (mounted) Navigator.pop(context);
  }

  Future<void> _manageBindings() async {
    final game = _game;
    if (game == null || _bindingSheet || _liveDraft != null) return;
    _resetInput();
    _bindingSheet = true;
    game.setPaused(true);
    try {
      await editBindings(
        context,
        widget.container,
        panel: _router.panel,
        onChanged: widget.onBindingsChanged,
      );
    } finally {
      _bindingSheet = false;
      if (mounted) game.setPaused(_paused);
    }
  }

  Future<void> _menu() async {
    if (_menuOpen || _confirming) return;
    _menuOpen = true;
    _resetInput();

    final selection = await showModalBottomSheet<String>(
      context: context,
      useSafeArea: true,
      isScrollControlled: true,
      showDragHandle: false,
      backgroundColor: Colors.transparent,
      barrierColor: Colors.black26,
      elevation: 0,
      builder: (ctx) {
        Widget action(
          String id,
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
                      child: Row(
                        children: [
                          Expanded(
                            child: Text(
                              profile.showTitle
                                  ? widget.container.name
                                  : '本次时长',
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: const TextStyle(
                                color: Colors.white70,
                                fontSize: 13,
                                fontWeight: FontWeight.w500,
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                  Padding(
                    padding: const EdgeInsets.fromLTRB(4, 0, 4, 12),
                    child: SurfaceSelector(
                      mode: _surface.mode,
                      dark: true,
                      onSelect: (m) => Navigator.pop(ctx, 'pointer-${m.name}'),
                    ),
                  ),
                  Row(
                    children: [
                      action(
                        'continue',
                        Icons.play_arrow_rounded,
                        '继续',
                        primary: true,
                      ),
                      if (!_isolated &&
                          _game != null &&
                          _game!.playerEntry == null) ...[
                        action('edit', Icons.open_with_rounded, '编辑布局'),
                        action('bindings', Icons.swap_horiz_rounded, '输入绑定'),
                      ],
                      if (!_typing)
                        action('keyboard', Icons.keyboard_outlined, '显示键盘'),
                      if (_mode != InputMode.direct)
                        action('hide', Icons.visibility_off_outlined, '隐藏按键'),
                      if (_mode != _baseMode &&
                          _baseMode != InputMode.direct &&
                          _baseMode != InputMode.keyboard)
                        action('restore', Icons.gamepad_outlined, '恢复按键布局'),
                      action(
                        'exit',
                        Icons.logout_rounded,
                        _isolated ? '退出预览' : '退出容器',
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
    _menuOpen = false;
    if (selection == 'exit') {
      await _exit();
      return;
    }
    if (selection != null && selection.startsWith('pointer-')) {
      setState(
        () => _surface.mode = SurfaceMode.values.byName(selection.substring(8)),
      );
      return;
    }
    if (selection == 'edit') {
      _beginLiveEdit();
      return;
    }
    if (selection == 'bindings') {
      await _manageBindings();
      return;
    }
    if (selection == 'keyboard') _beforeKeyboard = _mode;
    if (selection != null && selection != 'continue') {
      setState(
        () => _mode = switch (selection) {
          'keyboard' => InputMode.keyboard,
          'hide' => InputMode.direct,
          _ => _baseMode,
        },
      );
    }
  }

  void _hideKeyboard() {
    if (widget.testOnly) return _endTest();
    _resetInput();
    setState(() => _mode = _beforeKeyboard);
  }

  Widget _backdrop(OchaContainer item) {
    final scene = LayoutBuilder(
      builder: (context, box) {
        void pointer(PointerEvent e) {
          if (_editControls || _paused || _menuOpen || _confirming) return;
          if (_game?.webEntry != null && _surface.mode == SurfaceMode.touch) {
            return;
          }
          _surface.handle(e, box.biggest);
          if (e is PointerDownEvent &&
              _surface.mode == SurfaceMode.touch &&
              _mode != InputMode.direct &&
              _isolated) {
            setState(() => _lastTouch = e.localPosition);
            _rippleCtrl.forward(from: 0);
          }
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
                if (!_firstFrame)
                  BootSceneBackdrop(
                    theme: profile.scene ?? item.bootTheme,
                    accent: item.accentColor,
                    animation: _sceneCtrl,
                    intensity: profile.intensity,
                    touchPoint: _lastTouch,
                    ripple: _rippleCtrl,
                  ),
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
                                  _editControls ||
                                  _paused ||
                                  _menuOpen ||
                                  _confirming,
                              child: AndroidView(
                                key: ValueKey(game.id),
                                viewType: 'dev.ocha/local-web',
                                creationParams: {
                                  'game': item.id,
                                  'entry': entry,
                                },
                                creationParamsCodec:
                                    const StandardMessageCodec(),
                                onPlatformViewCreated: game.connectWeb,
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
        (_game != null &&
                _game!.webEntry == null &&
                _game!.playerEntry == null &&
                _game!.width > 0 &&
                _game!.height > 0
            ? _game!.width / _game!.height
            : null);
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
    if (_mode == InputMode.preset) widget.store.saveLayout();
    Navigator.pop(context);
  }

  @override
  Widget build(BuildContext context) {
    final show = widget.design || _mode != InputMode.direct;
    final alignWithKeyboard = _typing && show;
    final feedbackBelow = alignWithKeyboard ? _keyboardTop : _editorBelow;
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
              if (_toastMessage case final toast?)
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
                          toast,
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
                          if (!_finished) const CircularProgressIndicator(),
                          const SizedBox(height: 16),
                          Text(
                            message,
                            textAlign: TextAlign.center,
                            style: const TextStyle(color: Colors.white),
                          ),
                          if (_finished)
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
                          child: _typing
                              ? RuntimeKeyboard(
                                  top: _keyboardTop,
                                  onMove: _moveKeyboard,
                                  compact: _mode == InputMode.strip,
                                  shortcuts: profile.shortcuts,
                                  labels: _router.panel?.targets ?? const {},
                                  onCompact: (compact) => setState(
                                    () => _mode = compact
                                        ? InputMode.strip
                                        : InputMode.keyboard,
                                  ),
                                  router: _router,
                                  onHide: _hideKeyboard,
                                  feedback: widget.store.lightHaptic,
                                )
                              : _isolated || _liveDraft != null
                              ? _controls(widget.container)
                              : IdleControls(
                                  delay: profile.fadeDelay,
                                  child:
                                      _game == null || _mode != InputMode.layout
                                      ? _controls(widget.container)
                                      : ValueListenableBuilder(
                                          valueListenable: _game!.panel,
                                          builder: (_, _, _) =>
                                              _controls(widget.container),
                                        ),
                                ),
                        ),
                      if (_testing)
                        Align(
                          alignment: feedbackBelow
                              ? Alignment.bottomCenter
                              : Alignment.topCenter,
                          child: InputFeedbackBar(
                            monitor: _inputMonitor,
                            below: feedbackBelow,
                            onFlip: alignWithKeyboard
                                ? _moveKeyboard
                                : _flipTools,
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
              if (!_isolated &&
                  _liveDraft == null &&
                  _game != null &&
                  !_finished &&
                  _launchMessage == null &&
                  _game!.webEntry == null &&
                  _game!.playerEntry == null)
                SafeArea(
                  child: Align(
                    alignment: Alignment.centerRight,
                    child: PluginSidebar(
                      panel: _game!.panel,
                      router: _router,
                      profile: profile,
                      onConfig: _game!.configure,
                      onPlace: (label, keys) =>
                          _beginLiveEdit(label: label, keys: keys),
                      onEditLayout: _beginLiveEdit,
                      onBindingsChanged: widget.onBindingsChanged!,
                    ),
                  ),
                ),
            ],
          ),
        ),
      ),
    );
  }

  Future<void> _editCustom({String? id, bool pad = false}) async {
    final before = _layout;
    final old = id == null ? null : before.byId[id];
    if (id != null && old == null || old == null && !before.canAdd) return;
    final next = await editOverlayKey(
      context,
      widget.container,
      old ?? before.create(pad: pad),
      adding: old == null,
      usedIds: before.byId.keys.toSet(),
      panel: _router.panel,
    );
    if (next == null || !mounted || !_editControls) return;
    final current = _layout;
    if (old == null) {
      if (current.canAdd && !current.byId.containsKey(next.id))
        _commit(current.add(next));
    } else if (next.id.isEmpty) {
      _commit(current.remove(old.id));
    } else {
      _commit(current.update(old.id, (_) => next));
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
      for (final key in _layout.items)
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
    SystemChrome.setPreferredOrientations(
      wide
          ? [DeviceOrientation.portraitUp, DeviceOrientation.portraitDown]
          : [DeviceOrientation.landscapeLeft, DeviceOrientation.landscapeRight],
    );
  }

  Widget _customBar() {
    final keys = _layout.items;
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
      add: canAdd ? () => _editCustom() : null,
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

  Widget _controls(OchaContainer c) => LayoutBuilder(
    builder: (context, box) {
      final custom = _mode == InputMode.layout;
      final keys = custom
          ? _layout.items.where((key) => !key.hidden).toList()
          : [
              for (final b in widget.store.touchButtons)
                OverlayKey(
                  id: b.id,
                  label: b.label,
                  x: b.xFrac,
                  y: b.yFrac,
                  width: b.size,
                  height: b.isCircle ? b.size : 40,
                  circle: b.isCircle,
                  keys: [b.code],
                ),
            ];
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
              _button(c, b, box.biggest, custom),
        ],
      );
    },
  );

  Widget _button(OchaContainer c, OverlayKey b, Size area, bool custom) {
    final buttonId = custom
        ? b.buttonId
        : ButtonId.preset(widget.store.touchPreset.name, b.id);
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
    Widget face(bool held) => Opacity(
      opacity: held || _editControls
          ? 1
          : custom
          ? _draftOpacity ?? profile.opacity
          : widget.store.touchOpacity,
      child: DecoratedBox(
        decoration: BoxDecoration(
          color: held ? widget.store.accent.deep : Colors.black45,
          borderRadius: BorderRadius.circular(b.circle ? 200 : 12),
          border: Border.all(
            color: _editControls ? c.accentColor : Colors.white60,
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
            opacity: _editControls ? 1 : _draftOpacity ?? profile.opacity,
            editing: _editControls,
            accent: widget.store.accent.primary,
            feedback: widget.store.lightHaptic,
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
                final separated = key.landscape == null && _separate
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
                final key = widget.store.touchButtons
                    .where((k) => k.id == b.id)
                    .firstOrNull;
                if (key == null) return;
                widget.store.moveTouchButton(
                  key.id,
                  key.xFrac + x,
                  key.yFrac + y,
                );
              }
            }),
            onPanEnd: (_) {
              if (!custom) {
                widget.store.saveLayout();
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
                  widget.store.lightHaptic();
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

  Widget _editor() => ConstrainedBox(
    constraints: BoxConstraints(
      maxHeight: MediaQuery.sizeOf(context).height * .46,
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
                    child: Text('按键布局', style: titleStyle),
                  ),
                ),
                IconButton(
                  tooltip: '重置位置',
                  onPressed: widget.store.resetLayout,
                  icon: const Icon(Icons.restore_rounded),
                ),
                IconButton(
                  tooltip: '试按',
                  icon: const Icon(Icons.touch_app_outlined),
                  onPressed: _toggleTrial,
                ),
                _flipBar(),
                TextButton(onPressed: _finishEditing, child: const Text('完成')),
              ],
            ),
            if (!_collapsed) TouchSelector(store: widget.store),
            if (!_collapsed)
              Row(
                children: [
                  const Text('透明度', style: noteStyle),
                  Expanded(
                    child: Slider(
                      value: widget.store.touchOpacity,
                      min: .25,
                      max: 1,
                      onChanged: (value) =>
                          setState(() => widget.store.setTouchOpacity(value)),
                      onChangeEnd: (_) => widget.store.saveLayout(),
                    ),
                  ),
                  Text(
                    '${(widget.store.touchOpacity * 100).round()}%',
                    style: noteStyle,
                  ),
                ],
              ),
          ],
        ),
      ),
    ),
  );
}
