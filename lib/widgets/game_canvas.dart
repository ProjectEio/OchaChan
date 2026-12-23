import 'dart:async';
import 'dart:io';

import 'package:flutter/scheduler.dart';
import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../core/engine.dart';
import '../core/native.dart';
import '../input/plugin_panel.dart';
import '../input/runtime_input.dart';

typedef _Launch = ({String entry, String? engine});

/// Zero-copy GPU session controller.
/// On Android, attaches a SurfaceProducer's ANativeWindow* straight to the plugin
/// so EGL/GLES3 renders directly into Flutter's External Texture BufferQueue.
class GameCanvas extends ChangeNotifier {
  static const _surfaceChannel = MethodChannel('dev.ocha/surface');
  static final _dimensions = RegExp(r'^(\d{1,4})x(\d{1,4})$');

  // The native input bridge and scene painter share a fixed logical canvas.
  static const width = 1280, height = 720;
  static const aspectRatio = width / height;

  final NativeSession _session;
  final _Launch? _launch;
  int get id => _session.id;
  bool get isNative => _launch == null;
  String? get playerEntry => _launch?.engine != null ? _launch?.entry : null;
  String? get webEntry => _launch?.engine == null ? _launch?.entry : null;

  final panel = ValueNotifier<PluginPanel?>(null);
  final ValueChanged<String> notify;
  ({int id, (int, int) size})? _texture;
  int? get textureId => _texture?.id;
  VoidCallback? onCloseGame;
  VoidCallback? onDisplayMode;
  bool? fullscreen;
  MethodChannel? _web;
  List<List> _texts = const [];
  Future<void>? _pending;
  Future<void> _display = Future.value();
  bool _closed = false, paused = false, modal = false;
  InputPacket? _move;
  int? _moveCallback;
  String? _font;
  int _fontVersion = 0;

  GameCanvas._(this._session, this._launch, this.notify);

  void connectWeb(int viewId, VoidCallback firstFrame) {
    if (_closed) return;
    _web?.setMethodCallHandler(null);
    _web = MethodChannel('dev.ocha/local-web/$viewId')
      ..setMethodCallHandler((call) async {
        if (_closed) return;
        switch (call.method) {
          case 'error':
            notify('${call.arguments}');
          case 'ready':
            firstFrame();
        }
      });
    if (paused) unawaited(_webEvent('pause', true));
  }

  Future<void> _webEvent(String method, Object value) async {
    try {
      await _web?.invokeMethod<void>(method, value);
    } on MissingPluginException catch (error) {
      _report(error.toString());
    } on PlatformException catch (error) {
      if (!_closed) notify(error.message ?? error.code);
    }
  }

  void setPaused(bool value) {
    if (paused == value || _closed) return;
    _flushMove();
    paused = value;
    if (webEntry != null) {
      unawaited(_webEvent('pause', paused));
      return;
    }
    if (playerEntry != null) return;
    _post(
      value
          ? const SessionEvent(NativeEvent.pause)
          : const SessionEvent(NativeEvent.resume),
    );
  }

  static Future<GameCanvas> open(
    String game,
    Iterable<String> plugins,
    ValueChanged<String> notify,
  ) async {
    final (session, result) = await Engine.start(game, plugins);
    final view = GameCanvas._(session, _destination(result['notifications']), notify);
    try {
      if (view.isNative && Platform.isAndroid) await view._attachSurface();
      await view._present(result);
      if (view.isNative) session.drive(view._show, view._report);
      return view;
    } catch (_) {
      view.dispose();
      rethrow;
    }
  }

  static _Launch? _destination(Object? notifications) {
    if (!Platform.isAndroid || notifications is! List) return null;
    for (final event in notifications) {
      switch (event) {
        case ['local_web', final String entry]:
          return (entry: entry, engine: null);
        case ['open_player', final String entry, final String engine]:
          return (entry: entry, engine: engine);
      }
    }
    return null;
  }

  Future<void> runPlayer(String game, VoidCallback firstFrame) async {
    final launch = _launch!;
    const channel = MethodChannel('dev.ocha/player');
    channel.setMethodCallHandler((call) async {
      if (!_closed && call.method == 'firstFrame') firstFrame();
    });
    try {
      await channel.invokeMethod<void>('run', {
        'game': game,
        'engine': launch.engine,
        'entry': launch.entry,
      });
    } finally {
      channel.setMethodCallHandler(null);
    }
  }

  Future<void> _attachSurface({(int, int)? size}) async {
    final dims = size ?? (width, height);
    if (_texture?.size == dims) return;
    final next = await _surfaceChannel.invokeMethod<int>('attach', {
      'session': id,
      'width': dims.$1,
      'height': dims.$2,
    });
    if (next == null) throw StateError('Android 未返回游戏画面纹理');
    if (_closed) {
      await _surfaceChannel.invokeMethod<void>('detach', {'session': id});
      return;
    }
    _texture = (id: next, size: dims);
    if (size != null) notifyListeners();
  }

  // Keep hit testing and the Flutter text overlay in logical units.
  // The renderer can change its pixel density without changing aspect ratio.
  Future<void> _resizeSurface(String value) async {
    if (!Platform.isAndroid || textureId == null) return;
    final match = _dimensions.firstMatch(value);
    if (match == null) return;
    final w = int.parse(match[1]!);
    final h = int.parse(match[2]!);
    if (w < 1 ||
        h < 1 ||
        w > 4096 ||
        h > 4096 ||
        w * h > 4096 * 2160 ||
        w * height != h * width)
      return;
    await _attachSurface(size: (w, h));
  }

  Future<void> _detachSurface() async {
    if (textureId == null) return;
    _texture = null;
    await _surfaceChannel.invokeMethod<void>('detach', {'session': id});
  }

  void input(InputPacket packet) {
    if (_closed || paused || (!isNative && _web == null)) return;
    final kind = packet['kind'];
    final phase = packet['phase'];
    if (phase == 'hover') return;
    if (phase == 'move') return _queueMove(packet);

    _flushMove();
    if (_web != null) {
      if (kind == 'pointer' || kind == 'key') {
        unawaited(_webEvent('input', packet));
      }
      return;
    }
    if (phase == 'repeat') return;
    switch (kind) {
      case 'action':
        final current = panel.value;
        if (current == null) return;
        final action = current.action(packet['code'] as String);
        if (action == null) return;
        _post(
          SessionEvent(
            NativeEvent.input,
            phase: _phase(phase as String),
            device: packet['device'] as int,
            action: action,
            revision: current.revision,
          ),
        );
      case 'key':
        _post(
          SessionEvent(
            NativeEvent.input,
            code: packet['code'] as String,
            phase: _phase(phase as String),
            device: packet['device'] as int,
          ),
        );
      case 'pointer':
        if (phase == 'cancel') {
          _post(const SessionEvent(NativeEvent.cancel, device: 1, phase: 3));
        } else if (phase == 'up' || phase == 'down') {
          _post(
            SessionEvent(
              phase == 'up' ? NativeEvent.touch : NativeEvent.down,
              device: 1,
              phase: _phase(phase as String),
              x: (packet['x'] as num).toDouble(),
              y: (packet['y'] as num).toDouble(),
            ),
          );
        }
    }
  }

  void _queueMove(InputPacket packet) {
    if (_web == null &&
        ((packet['buttons'] ?? 0) == 0 ||
            !_session.handles(NativeEvent.input))) {
      return;
    }
    _move = packet;
    _moveCallback ??= SchedulerBinding.instance.scheduleFrameCallback((_) {
      _moveCallback = null;
      _flushMove();
    });
  }

  // Keep only the last drag sample per display frame. A release, cancellation
  // or other command is an ordering boundary and must follow that last sample.
  void _flushMove() {
    if (_moveCallback case final int id) {
      SchedulerBinding.instance.cancelFrameCallbackWithId(id);
      _moveCallback = null;
    }
    final event = _move;
    _move = null;
    if (event == null || _closed) return;
    if (_web != null) {
      unawaited(_webEvent('input', event));
    } else {
      _post(
        SessionEvent(
          NativeEvent.input,
          device: 1,
          phase: 4,
          x: (event['x'] as num).toDouble(),
          y: (event['y'] as num).toDouble(),
        ),
      );
    }
  }

  void _post(SessionEvent event) {
    final pending = _pending;
    if (pending == null) {
      _session.post(event);
    } else {
      pending.then((_) {
        if (!_closed) _session.post(event);
      });
    }
  }

  static int _phase(String phase) => switch (phase) {
    'down' => 1,
    'up' => 2,
    'cancel' => 3,
    'move' => 4,
    _ => throw ArgumentError.value(phase),
  };

  void back() {
    if (_closed || paused) return;
    _flushMove();
    _post(const SessionEvent(NativeEvent.back, device: 4, phase: 2));
  }

  void configure(int id, int value) {
    final current = panel.value;
    if (current == null || paused || _closed) return;
    _flushMove();
    _post(
      SessionEvent(
        NativeEvent.config,
        device: 1,
        action: id,
        value: value,
        revision: current.revision,
      ),
    );
  }

  Future<void> send(SessionEvent event) {
    if (_closed) return Future.value();
    _flushMove();
    final previous = _pending;
    Future<void> dispatch() async {
      if (previous != null) await previous;
      if (_closed) return;
      try {
        final result = await _session.send(event);
        if (!_closed && result['stale'] != true) await _show(result);
      } catch (error) {
        _report(error.toString());
      }
    }

    final current = _pending = dispatch();
    return current.whenComplete(() {
      if (identical(_pending, current)) _pending = null;
    });
  }

  Future<void> _loadFont(Map<String, dynamic> spec) async {
    final name = 'OchaGame$id-${++_fontVersion}';
    final file = await File(spec['file'] as String).open();
    try {
      await file.setPosition((spec['offset'] as num).toInt());
      final bytes = await file.read((spec['length'] as num).toInt());
      final font = FontLoader(name)
        ..addFont(Future.value(ByteData.sublistView(bytes)));
      await font.load();
      _font = name;
    } finally {
      await file.close();
    }
  }

  void _report(String error) {
    if (!_closed) notify(error);
  }

  Future<void> _show(Map<String, dynamic> result) {
    // A font load may yield while a later input response is on the way.
    return _display = _display
        .then((_) async {
          if (!_closed) await _present(result);
        })
        .catchError((Object error) => _report(error.toString()));
  }

  Future<void> _present(Map<String, dynamic> result) async {
    if (result['panel'] case final Map data) panel.value = PluginPanel(data);

    if (result['font'] case final Map<String, dynamic> fontSpec) {
      await _loadFont(fontSpec);
    } else if (result.containsKey('font')) {
      _font = null;
    }

    if (result['notifications'] case final List notifications) {
      for (final event in notifications) {
        if (_closed) return;
        switch (event) {
          case ['message', final String message]:
            notify(message);
          case ['fullscreen', final String mode] when mode == '0' || mode == '1':
            fullscreen = mode == '1';
            onDisplayMode?.call();
          case ['surface_size', final String size]:
            await _resizeSurface(size);
          case ['close_game', '1']:
            onCloseGame?.call();
          case ['haptic', '1']:
            unawaited(HapticFeedback.lightImpact());
          case ['haptic', '2']:
            unawaited(HapticFeedback.mediumImpact());
          case ['haptic', '3']:
            unawaited(HapticFeedback.heavyImpact());
        }
      }
    }

    if (_closed) return;
    final texts = result['texts'];
    if (texts is List) _texts = texts.cast<List>();
    modal = result['modal'] == true;
    if (texts is List || result.containsKey('font')) notifyListeners();
  }

  Future<void> _shutdown() async {
    try {
      try {
        await _pending;
        await _detachSurface();
      } finally {
        await _session.send(const SessionEvent(NativeEvent.stop));
      }
    } catch (error, stack) {
      FlutterError.reportError(
        FlutterErrorDetails(
          exception: error,
          stack: stack,
          context: ErrorDescription('关闭游戏会话'),
        ),
      );
    }
  }

  @override
  void dispose() {
    _closed = true;
    onCloseGame = onDisplayMode = null;
    panel.dispose();
    _web?.setMethodCallHandler(null);
    _web = null;
    _flushMove();
    _texts = const [];
    unawaited(_shutdown());
    super.dispose();
  }
}

class ScenePainter extends CustomPainter {
  ScenePainter(this.game) : super(repaint: game);
  final GameCanvas game;

  @override
  void paint(Canvas canvas, Size size) {
    canvas.save();
    canvas.scale(size.width / GameCanvas.width, size.height / GameCanvas.height);
    for (final t in game._texts) {
      final centered = (t[0] as num).toInt() != 0;
      final x = (t[1] as num).toDouble();
      final y = (t[2] as num).toDouble();
      final fontSize = (t[3] as num).toDouble();
      final maxW = (t[4] as num).toDouble();
      final color = Color((t[5] as num).toInt());
      final text = t[6] as String;
      final painter = TextPainter(
        text: TextSpan(
          text: text,
          style: TextStyle(
            fontFamily: game._font,
            fontSize: fontSize,
            color: color,
            height: 1.16,
          ),
        ),
        textDirection: TextDirection.ltr,
        textAlign: centered ? TextAlign.center : TextAlign.left,
      );
      painter.layout(minWidth: maxW, maxWidth: maxW);
      painter.paint(canvas, Offset(x, y));
      painter.dispose();
    }
    canvas.restore();
  }

  @override
  bool shouldRepaint(ScenePainter old) => old.game != game;
}
