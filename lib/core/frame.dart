part of 'native.dart';

// The native buffer is borrowed only during the callback. Keep decoded values only.
const _states = <Map<String, dynamic>>[
  {'animating': false, 'modal': false},
  {'animating': true, 'modal': false},
  {'animating': false, 'modal': true},
  {'animating': true, 'modal': true},
];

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

  Map<String, dynamic> panel() => {
    'plugin': text(),
    'revision': unsigned(),
    'bindings': List.generate(
      unsigned(),
      (_) => {
        'action': integer(),
        'device': integer(),
        'code': text(),
        'label': text(),
      },
      growable: false,
    ),
    'items': List.generate(
      unsigned(),
      (_) => {
        'id': integer(),
        'kind': integer(),
        'label': text(),
        'value': integer(),
        'min': integer(),
        'max': integer(),
        'step': integer(),
        'options': List.generate(unsigned(), (_) => text(), growable: false),
      },
      growable: false,
    ),
  };

  List row(List previous, int i) {
    final mask = bytes[offset++];
    if (mask == 0) return previous[i] as List;
    final old = mask == 0x7f ? const [] : previous[i] as List;
    return [
      mask & 1 != 0 ? integer() : old[0],
      mask & 2 != 0 ? scalar() : old[1],
      mask & 4 != 0 ? scalar() : old[2],
      mask & 8 != 0 ? scalar() : old[3],
      mask & 16 != 0 ? scalar() : old[4],
      mask & 32 != 0 ? unsigned() : old[5],
      mask & 64 != 0 ? text() : old[6],
    ];
  }

  Map<String, dynamic> values(Map previous) {
    final revision = unsigned();
    final items = previous['items'] as List;
    return <String, dynamic>{
      ...previous.cast<String, dynamic>(),
      'revision': revision,
      'items': List.generate(items.length, (i) {
        final value = integer();
        final item = items[i] as Map;
        return item['value'] == value ? item : {...item, 'value': value};
      }, growable: false),
    };
  }

  Map<String, dynamic> read(int flags, List previous, Map? controls) {
    final result = <String, dynamic>{..._states[flags & 3]};
    if (flags & 4 != 0) {
      result['texts'] = List.generate(
        unsigned(),
        (i) => row(previous, i),
        growable: false,
      );
    }
    if (flags & 8 != 0) {
      final position = data.getUint64(offset, Endian.host);
      offset += 8;
      final length = unsigned();
      final file = text();
      result['font'] = length == 0
          ? null
          : {'file': file, 'offset': position, 'length': length};
    }
    if (flags & 16 != 0) result['panel'] = panel();
    if (flags & 128 != 0) result['panel'] = values(controls!);
    if (flags & 32 != 0) {
      result['notifications'] = List.generate(unsigned(), (_) {
        final name = text();
        return [name, text(), if (name == 'open_player') text()];
      }, growable: false);
    }
    if (offset != bytes.length) throw const FormatException('帧数据长度不匹配');
    return result;
  }
}
