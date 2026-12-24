import 'dart:async';
import 'dart:convert';
import 'dart:ffi';
import 'dart:io';
import 'dart:typed_data';

import 'package:ffi/ffi.dart';

import '../input/plugin_panel.dart';

part 'frame.dart';

typedef _Call = Pointer<Utf8> Function(
  Pointer<Utf8>,
  Pointer<Utf8>,
  Pointer<Utf8>,
  Pointer<Utf8>,
);
typedef _Sink = Void Function(
  Int64,
  Int32,
  Int32,
  Uint32,
  Pointer<Uint8>,
  Size,
);
typedef _Start = Int64 Function(
  Pointer<Utf8>,
  Pointer<Utf8>,
  Pointer<Utf8>,
  Pointer<NativeFunction<_Sink>>,
);
typedef _Open = int Function(
  Pointer<Utf8>,
  Pointer<Utf8>,
  Pointer<Utf8>,
  Pointer<NativeFunction<_Sink>>,
);
typedef _Submit = Int32 Function(
  Int64,
  Int32,
  Int32,
  Int32,
  Int32,
  Int32,
  Uint32,
  Pointer<Utf8>,
  Float,
  Float,
  Int32,
);
typedef _Send = int Function(
  int,
  int,
  int,
  int,
  int,
  int,
  int,
  Pointer<Utf8>,
  double,
  double,
  int,
);

/// Plugin event IDs match sdk/include/ocha/abi.h. Zero is a host-only command.
enum NativeEvent {
  _startClock(0),
  frame(2),
  touch(3),
  pause(4),
  resume(5),
  stop(6),
  down(7),
  cancel(8),
  timer(9),
  back(10),
  input(11),
  config(13);

  const NativeEvent(this.id);
  final int id;
  int get bit => 1 << id;

  static int _dispatchMask(int requested) {
    // Stop is sent explicitly. Back may be bound to input, and lifecycle
    // changes must pause and resume the host clock.
    var mask = requested & ~stop.bit;
    if (mask & input.bit != 0) mask |= back.bit;
    if (mask & (frame.bit | timer.bit) != 0) mask |= pause.bit | resume.bit;
    return mask;
  }
}

class SessionEvent {
  const SessionEvent(
    this.type, {
    this.phase = 0,
    this.device = 0,
    this.action = 0,
    this.value = 0,
    this.revision = 0,
    this.code,
    this.x = 0,
    this.y = 0,
  });
  final NativeEvent type;
  final int phase, device, action, value, revision;
  final String? code;
  final double x, y;
}

/// Pure control & notification FFI bridge. ZERO pixel buffers cross FFI.
abstract final class Native {
  static final _lib = DynamicLibrary.open(
    Platform.isWindows ? File('build/ocha.dll').absolute.path : 'libocha.so',
  );
  static final _call = _lib.lookupFunction<_Call, _Call>('ocha_call');
  static final _free = _lib
      .lookupFunction<
        Void Function(Pointer<Void>),
        void Function(Pointer<Void>)
      >('ocha_release');

  static final _start = _lib.lookupFunction<_Start, _Open>('ocha_start');
  static final _submit = _lib.lookupFunction<_Submit, _Send>('ocha_submit');

  static Map<String, dynamic> _decode(Pointer<Utf8> p) {
    if (p == nullptr) throw StateError('引擎无法分配内存');
    try {
      final result = jsonDecode(p.toDartString()) as Map<String, dynamic>;
      if (result['error'] case final String msg) throw StateError(msg);
      return result;
    } finally {
      _free(p.cast());
    }
  }

  static Map<String, dynamic> call(
    String op, {
    String code = '',
    String game = '',
    String enabled = '',
  }) => using((arena) {
    Pointer<Utf8> utf(String s) =>
        s.isEmpty ? nullptr : s.toNativeUtf8(allocator: arena);
    return _decode(_call(utf(op), utf(code), utf(game), utf(enabled)));
  });
}

enum _Delivery { opened, update, response, closed }

enum _Request { post, request, drivenRequest }

/// The native engine owns its clock. Flutter only posts commands and consumes
/// actual UI changes. Explicit requests are also available for deterministic stepping.
class NativeSession {
  late final NativeCallable<_Sink> _sink;
  final _keys = <String, Pointer<Utf8>>{};
  Completer<NativeFrame>? _pending;
  ({Future<void> Function(NativeFrame) present, void Function(String) error})?
  _driver;
  int _id = 0;
  int get id => _id;
  late final int _events;
  List<FrameText> _texts = const [];
  PluginPanel? _panel;

  Future<NativeFrame> open(String code, String game, String enabled) {
    _sink = NativeCallable<_Sink>.listener(_receive);
    final ready = _pending = Completer<NativeFrame>();
    try {
      _id = using(
        (arena) => Native._start(
          code.toNativeUtf8(allocator: arena),
          game.toNativeUtf8(allocator: arena),
          enabled.toNativeUtf8(allocator: arena),
          _sink.nativeFunction,
        ),
      );
      if (_id == 0) throw StateError('无法启动原生会话');
    } catch (error, stack) {
      _sink.close();
      _pending = null;
      ready.completeError(error, stack);
    }
    return ready.future;
  }

  NativeFrame _decode(int flags, Pointer<Uint8> data, int n) {
    if (flags < 0) {
      throw StateError(n == 0 ? '原生会话失败' : utf8.decode(data.asTypedList(n)));
    }
    if (flags == _stale) return const NativeFrame._(_stale);
    if (n == 0) return NativeFrame._states[flags];
    final reader = _FrameReader(data.asTypedList(n));
    final result = reader.read(flags, _texts, _panel);
    if (result.texts case final rows?) _texts = rows;
    if (result.panel case final panel?) _panel = panel;
    return result;
  }

  void _receive(
    int id,
    int kind,
    int flags,
    int events,
    Pointer<Uint8> data,
    int length,
  ) {
    final delivery = _Delivery.values[kind];
    Completer<NativeFrame>? pending;
    if (delivery != _Delivery.update) {
      pending = _pending;
      _pending = null;
    }
    try {
      final frame = _decode(flags, data, length);
      switch (delivery) {
        case _Delivery.opened:
          _events = NativeEvent._dispatchMask(events);
          pending!.complete(frame);
        case _Delivery.update:
          if (_driver case final driver? when _id != 0) {
            unawaited(
              driver
                  .present(frame)
                  .catchError((Object e) => _driver?.error(e.toString())),
            );
          }
        case _Delivery.response:
          pending!.complete(frame);
        case _Delivery.closed:
          pending?.complete(const NativeFrame._(0));
      }
    } catch (error, stack) {
      if (delivery == _Delivery.opened) {
        _submit(const SessionEvent(NativeEvent.stop), _Request.post);
      }
      if (pending != null) {
        pending.completeError(error, stack);
      } else {
        _driver?.error(error.toString());
      }
    } finally {
      if (data != nullptr) Native._free(data.cast());
      if (delivery == _Delivery.closed) _dispose();
    }
  }

  void _dispose() {
    _id = 0;
    _sink.close();
    for (final p in _keys.values) {
      malloc.free(p);
    }
    _keys.clear();
    _panel = null;
    _texts = const [];
    _driver = null;
  }

  void drive(
    Future<void> Function(NativeFrame) present,
    void Function(String) error,
  ) {
    _driver = (present: present, error: error);
    if (handles(NativeEvent.frame) || handles(NativeEvent.timer)) {
      _submit(const SessionEvent(NativeEvent._startClock), _Request.post);
    }
  }

  bool handles(NativeEvent event) => _events & event.bit != 0;

  Pointer<Utf8> _code(String? key) {
    if (key == null) return nullptr;
    final cached = _keys[key];
    if (cached != null) return cached;
    if (_keys.length == 128) malloc.free(_keys.remove(_keys.keys.first)!);
    return _keys[key] = key.toNativeUtf8();
  }

  bool _submit(SessionEvent event, _Request mode) =>
      Native._submit(
        _id,
        event.type.id,
        event.phase,
        event.device,
        event.action,
        event.value,
        event.revision,
        _code(event.code),
        event.x,
        event.y,
        mode.index,
      ) ==
      0;

  void post(SessionEvent event) {
    if (_id == 0 || _driver == null || !handles(event.type)) return;
    if (!_submit(event, _Request.post)) _driver!.error('会话已关闭');
  }

  Future<NativeFrame> send(SessionEvent event) {
    if (_id == 0 || _pending != null) throw StateError('游戏会话已结束或请求尚未完成');
    final mode = _driver == null ? _Request.request : _Request.drivenRequest;
    if (!_submit(event, mode)) throw StateError('会话已关闭');
    if (event.type == NativeEvent.stop) _id = 0;
    final pending = _pending = Completer<NativeFrame>();
    return pending.future;
  }
}
