part of 'native.dart';

typedef FrameText = ({
  bool centered,
  double x,
  double y,
  double size,
  double width,
  int color,
  String text,
});
typedef FrameFont = ({String file, int offset, int length});
typedef FrameNotice = ({String kind, String value, String? engine});

// Mirrors FrameFlags in native/frame_buffer.hpp. The timer bits stay in C++.
const _animating = 1, _modal = 2, _textChanged = 4, _fontChanged = 8;
const _panelChanged = 16, _notices = 32, _stale = 64, _panelValues = 128;

/// A delta. Null texts leave the scene alone, an empty list clears it.
/// A changed font with no file resets the font to the default.
final class NativeFrame {
  const NativeFrame._(
    this._flags, {
    this.texts,
    this.font,
    this.panel,
    this.notifications = const [],
  });

  final int _flags;
  final List<FrameText>? texts;
  final FrameFont? font;
  final PluginPanel? panel;
  final List<FrameNotice> notifications;
  bool get animating => _flags & _animating != 0;
  bool get modal => _flags & _modal != 0;
  bool get stale => _flags & _stale != 0;
  bool get fontChanged => _flags & _fontChanged != 0;

  static const _states = [
    NativeFrame._(0),
    NativeFrame._(_animating),
    NativeFrame._(_modal),
    NativeFrame._(_animating | _modal),
  ];
}

// The native buffer is borrowed only during the callback.
class _FrameReader {
  _FrameReader(this.bytes) : data = ByteData.sublistView(bytes);
  final Uint8List bytes;
  final ByteData data;
  int offset = 0;

  int unsigned() {
    final value = data.getUint32(offset, Endian.host);
    offset += 4;
    return value;
  }

  int integer() => unsigned().toSigned(32);

  double scalar() {
    final value = data.getFloat32(offset, Endian.host);
    offset += 4;
    return value;
  }

  String text() {
    final count = unsigned();
    final start = offset;
    offset += count;
    return utf8.decoder.convert(bytes, start, offset);
  }

  PluginPanel panel() {
    final plugin = text();
    final revision = unsigned();
    final bindings = List<PluginBinding>.generate(
      unsigned(),
      (_) =>
          (action: integer(), device: integer(), code: text(), label: text()),
      growable: false,
    );
    final items = List.generate(
      unsigned(),
      (_) => PluginControl(
        plugin,
        integer(),
        ControlKind.values[integer() - 1],
        text(),
        value: integer(),
        min: integer(),
        max: integer(),
        step: integer(),
        options: List.generate(unsigned(), (_) => text(), growable: false),
      ),
      growable: false,
    );
    return PluginPanel(
      plugin: plugin,
      revision: revision,
      bindings: bindings,
      items: items,
    );
  }

  FrameText row(List<FrameText> previous, int i) {
    final mask = bytes[offset++];
    if (mask == 0) return previous[i];
    return (
      centered: mask & 1 != 0 ? integer() != 0 : previous[i].centered,
      x: mask & 2 != 0 ? scalar() : previous[i].x,
      y: mask & 4 != 0 ? scalar() : previous[i].y,
      size: mask & 8 != 0 ? scalar() : previous[i].size,
      width: mask & 16 != 0 ? scalar() : previous[i].width,
      color: mask & 32 != 0 ? unsigned() : previous[i].color,
      text: mask & 64 != 0 ? text() : previous[i].text,
    );
  }

  FrameFont? font() {
    final position = data.getUint64(offset, Endian.host);
    offset += 8;
    final length = unsigned();
    final file = text();
    if (length == 0) return null;
    return (file: file, offset: position, length: length);
  }

  FrameNotice notice() {
    final kind = text();
    return (
      kind: kind,
      value: text(),
      engine: kind == 'open_player' ? text() : null,
    );
  }

  NativeFrame read(int flags, List<FrameText> previous, PluginPanel? controls) {
    final result = NativeFrame._(
      flags,
      texts: flags & _textChanged == 0
          ? null
          : List.generate(unsigned(), (i) => row(previous, i), growable: false),
      font: flags & _fontChanged == 0 ? null : font(),
      panel: switch (flags & (_panelChanged | _panelValues)) {
        _panelChanged => panel(),
        _panelValues => PluginPanel.withValues(controls!, unsigned(), integer),
        0 => null,
        _ => throw const FormatException('面板数据标记冲突'),
      },
      notifications: flags & _notices == 0
          ? const []
          : List.generate(unsigned(), (_) => notice(), growable: false),
    );
    if (offset != bytes.length) throw const FormatException('帧数据长度不匹配');
    return result;
  }
}
