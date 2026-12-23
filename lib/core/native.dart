import 'dart:async';
import 'dart:convert';
import 'dart:ffi';
import 'dart:io';
import 'dart:typed_data';

import 'package:ffi/ffi.dart';

part 'frame.dart';

typedef _Call = Pointer<Utf8> Function(
  Pointer<Utf8>,
  Pointer<Utf8>,
  Pointer<Utf8>,
  Pointer<Utf8>,
);
typedef _Invoke = Pointer<Utf8> Function(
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
  static final _call = _lib.lookupFunction<_Call, _Invoke>('ocha_call');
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
  Completer<Map<String, dynamic>>? _pending;
  Future<void> Function(Map<String, dynamic>)? _present;
  void Function(String)? _error;
  int _id = 0, _events = 0, _postMask = 0;
  bool _needsClock = false, _closing = false;
  List _texts = const [];
  Map? _panel;

  Future<Map<String, dynamic>> open(String code, String game, String enabled) {
    _sink = NativeCallable<_Sink>.listener(_receive);
    final ready = _pending = Completer<Map<String, dynamic>>();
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

  Map<String, dynamic> _decode(int flags, Pointer<Uint8> data, int n) {
    if (flags < 0) {
      throw StateError(n == 0 ? '原生会话失败' : utf8.decode(data.asTypedList(n)));
    }
    if (flags == 64) return const {'stale': true};
    if (n == 0) return _states[flags & 3];
    final reader = _FrameReader(data.asTypedList(n));
    final result = reader.read(flags, _texts, _panel);
    if (result['texts'] case final List rows) _texts = rows;
    if (result['panel'] case final Map panel) _panel = panel;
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
    Completer<Map<String, dynamic>>? pending;
    if (delivery != _Delivery.update) {
      pending = _pending;
      _pending = null;
    }
    try {
      final frame = _decode(flags, data, length);
      switch (delivery) {
        case _Delivery.opened:
          _events = events;
          _needsClock = flags & 0x101 != 0;
          pending!.complete({
            'id': id,
            'width': 1280,
            'height': 720,
            'events': events,
            'texts': const [],
            'notifications': const [],
            ...frame,
          });
        case _Delivery.update:
          if (_present case final present? when !_closing) {
            unawaited(
              present(frame)
                  .catchError((Object e) => _error?.call(e.toString())),
            );
          }
        case _Delivery.response:
          pending!.complete(frame);
        case _Delivery.closed:
          pending?.complete(const {});
      }
    } catch (error, stack) {
      if (delivery == _Delivery.opened) {
        _submit(const SessionEvent(NativeEvent.stop), _Request.post);
      }
      if (pending != null) {
        pending.completeError(error, stack);
      } else {
        _error?.call(error.toString());
      }
    } finally {
      if (data != nullptr) Native._free(data.cast());
      if (delivery == _Delivery.closed) _dispose();
    }
  }

  void _dispose() {
    _closing = true;
    _id = 0;
    _sink.close();
    for (final p in _keys.values) {
      malloc.free(p);
    }
    _keys.clear();
    _panel = null;
    _texts = const [];
    _present = null;
    _error = null;
  }

  void drive(
    Future<void> Function(Map<String, dynamic>) present,
    void Function(String) error,
  ) {
    _present = present;
    _error = error;
    // Back may be bound as input. Pause and resume also own the native clock.
    _postMask = _events & ~NativeEvent.stop.bit;
    if (handles(NativeEvent.input)) _postMask |= NativeEvent.back.bit;
    if (handles(NativeEvent.frame) || handles(NativeEvent.timer)) {
      _postMask |= NativeEvent.pause.bit | NativeEvent.resume.bit;
      if (_needsClock) {
        _submit(const SessionEvent(NativeEvent._startClock), _Request.post);
      }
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
    if (_closing || _postMask & event.type.bit == 0) return;
    if (!_submit(event, _Request.post)) _error?.call('会话已关闭');
  }

  Future<Map<String, dynamic>> send(SessionEvent event) {
    if (_closing || _id == 0 || _pending != null)
      throw StateError('游戏会话已结束或请求尚未完成');
    final mode = _present == null ? _Request.request : _Request.drivenRequest;
    if (!_submit(event, mode)) throw StateError('会话已关闭');
    _closing = event.type == NativeEvent.stop;
    final pending = _pending = Completer<Map<String, dynamic>>();
    return pending.future;
  }
}
