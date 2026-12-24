part of 'storage.dart';

void _copyBlocks(zip.InputStream input, void Function(List<int>) write) {
  while (!input.isEOS) {
    final length = min(1 << 20, input.length);
    final data = input.readBytes(length).toUint8List();
    if (data.length != length) throw const FormatException('文件被截断');
    write(data);
  }
}

class _Output implements Sink<List<int>> {
  _Output(this.out, this.header, this.progress);
  final RandomAccessFile out;
  final zip.ZipFileHeader header;
  final void Function(int) progress;
  int written = 0, crc = 0;
  @override
  void add(List<int> data) {
    written += data.length;
    if (written > header.uncompressedSize)
      throw const FormatException('解压数据超过声明大小');
    out.writeFromSync(data);
    crc = zip.getCrc32(data, crc);
    progress(data.length);
  }

  @override
  void close() {
    if (written != header.uncompressedSize || crc != header.crc32) {
      throw FormatException('文件完整性校验失败  ${header.filename}');
    }
  }
}

abstract class _GameInput {
  int get size;
  int get count;
  String filename(int i);
  int entrySize(int i);
  List<int> prefixAt(int i);
  void extractEntry(int index, File file, void Function(int) report);

  void extract(String dir, {void Function(ImportProgress)? onProgress}) {
    late final watch = Stopwatch()..start();
    int done = 0, nextReport = 0;
    late String name;
    void report(int bytes) {
      if (onProgress == null) return;
      done += bytes;
      final now = watch.elapsedMilliseconds;
      if (now < nextReport && done != size) return;
      onProgress((bytes: done, total: size, file: name));
      nextReport = now + 100;
    }

    for (var i = 0; i < count; i++) {
      name = filename(i);
      final file = File('$dir/$name');
      file.parent.createSync(recursive: true);
      extractEntry(i, file, report);
    }
  }

  String get index {
    final text = StringBuffer();
    for (int i = 0; i < count; ++i) {
      text.writeln('${entrySize(i)}\t${filename(i)}');
    }
    return text.toString();
  }

  EngineHint? preview(List<FormatRule> rules) {
    if (rules.isEmpty) return null;
    // Index only requested names and suffixes. Keep the rule order independent
    // of archive order, including compound extensions such as .tar.gz.
    final matches = {for (final rule in rules) rule.file: <int>[]};
    for (var i = 0; i < count; i++) {
      final name = filename(i);
      final leaf = name.substring(name.lastIndexOf('/') + 1).toLowerCase();
      matches[leaf]?.add(i);
      for (
        var dot = leaf.indexOf('.', 1);
        dot >= 0;
        dot = leaf.indexOf('.', dot + 1)
      ) {
        matches[leaf.substring(dot)]?.add(i);
      }
    }

    final cache = <int, List<int>>{};
    for (final rule in rules) {
      final prefix = rule.prefix;
      for (final i in matches[rule.file]!) {
        if (prefix.isNotEmpty) {
          if (entrySize(i) < prefix.length) continue;
          if (cache.length >= 64 && !cache.containsKey(i)) continue;
          final bytes = cache.putIfAbsent(i, () => prefixAt(i));
          if (bytes.length < prefix.length ||
              !prefix.indexed.every((p) => p.$2 == bytes[p.$1]))
            continue;
        }
        return (id: rule.id, name: rule.name);
      }
    }
    return null;
  }
}

// Copy a standalone original directly, preserving its contents and extension.
class _SingleFile extends _GameInput {
  _SingleFile(this.input, this.name) : size = input.length {
    if (name.length > 255 ||
        name.contains('/') ||
        !validArchivePath(name) ||
        size <= 0 ||
        size > (32 << 30)) {
      throw const FormatException('文件名或文件大小无效');
    }
  }

  final zip.InputFileStream input;
  final String name;
  @override
  final int size;
  @override
  int get count => 1;
  @override
  String filename(int i) => name;
  @override
  int entrySize(int i) => size;
  @override
  List<int> prefixAt(int i) => input.readBytes(min(size, 64)).toUint8List();

  @override
  void extractEntry(int index, File file, void Function(int) report) {
    final out = file.openSync(mode: FileMode.write);
    try {
      _copyBlocks(input, (data) {
        out.writeFromSync(data);
        report(data.length);
      });
    } finally {
      out.closeSync();
    }
  }
}

// archive 4.0.7 falls back to one character per byte for non-UTF-8 names.
// Older Chinese Windows ZIPs use GBK. Check the local filename byte count
// first so that valid UTF-8 (including unflagged Latin text) stays intact.
String _gameZipName(zip.InputStream input, zip.ZipFileHeader entry) {
  final name = entry.filename;
  if (entry.generalPurposeBitFlag & 0x800 != 0 ||
      entry.file!.flags & 0x800 != 0 ||
      name.length > 2048 ||
      !name.codeUnits.any((c) => c >= 0x80) ||
      name.codeUnits.any((c) => c > 0xff)) {
    return name;
  }
  final local = input.subset(position: entry.localHeaderOffset + 26, length: 2);
  if (local.readUint16() != name.length) return name;
  try {
    final decoded = gbk.decode(name.codeUnits);
    return decoded.codeUnits.any((c) => c >= 0x3400 && c <= 0x9fff)
        ? decoded
        : name;
  } on FormatException {
    return name;
  }
}

class _Archive extends _GameInput {
  final List<zip.ZipFileHeader> files = [];
  @override
  int size = 0;
  final PickedArchive? document;
  _Archive(zip.InputStream input, bool plugin, this.document) {
    final dir = zip.ZipDirectory()..read(input);
    final seen = <String>{};
    if (dir.fileHeaders.length != dir.totalCentralDirectoryEntries ||
        (!plugin && dir.fileHeaders.length > 100000)) {
      throw const FormatException('ZIP 目录不完整或文件过多');
    }
    for (final e in dir.fileHeaders) {
      if (e.filename.endsWith('/')) continue;
      final name = plugin ? e.filename : _gameZipName(input, e);
      _checkEntry(e, name, seen);
      if (plugin && name == PackageProof.receipt) {
        throw const FormatException('插件包包含安装记录');
      }
      size += e.uncompressedSize;
      if (e.uncompressedSize < 0 || (!plugin && size > 32 << 30)) {
        throw const FormatException('ZIP 展开过大');
      }
      e.filename = name;
      files.add(e);
    }
    if (files.isEmpty) throw const FormatException('ZIP 没有可导入的文件');
  }

  static void _checkEntry(
    zip.ZipFileHeader entry,
    String name,
    Set<String> seen,
  ) {
    final file = entry.file;
    if (file == null || file.filename != entry.filename) {
      throw FormatException('ZIP 路径不一致  ${entry.filename}');
    }
    final link = (entry.externalFileAttributes >> 16) & 0xf000 == 0xa000;
    if (link || !validArchivePath(name) || !seen.add(name.toLowerCase())) {
      throw FormatException('ZIP 路径无效或重复  $name');
    }
    final encrypted = (entry.generalPurposeBitFlag | file.flags) & 1 != 0;
    if (encrypted || !const [0, 8].contains(entry.compressionMethod)) {
      throw const FormatException('仅支持未加密的存储或 Deflate 压缩包');
    }
  }

  // Preview reads at most one small compressed block per entry. The
  // ordered matching runs against all files after extraction and CRC checks.
  @override
  List<int> prefixAt(int i) {
    final e = files[i];
    final input = e.file!.getStream(decompress: false);
    final data = input
        .readBytes(min(input.length, e.compressionMethod == 8 ? 4096 : 64))
        .toUint8List();
    if (e.compressionMethod == 0 || data.isEmpty) return data;
    try {
      final inflater = RawZLibFilter.inflateFilter(raw: true);
      inflater.process(data, 0, data.length);
      return inflater.processed()?.take(64).toList() ?? const [];
    } on FormatException {
      return const [];
    }
  }

  @override
  int get count => files.length;
  @override
  String filename(int i) => files[i].filename;
  @override
  int entrySize(int i) => files[i].uncompressedSize;

  @override
  void extractEntry(int index, File file, void Function(int) report) {
    final e = files[index];
    if (document case final source?) {
      return source.extract(e, file.path, report);
    }
    final out = file.openSync(mode: FileMode.write);
    try {
      final sink = _Output(out, e, report);
      final target = e.compressionMethod == 8
          ? ZLibDecoder(raw: true).startChunkedConversion(sink)
          : sink;
      _copyBlocks(e.file!.getStream(decompress: false), target.add);
      target.close();
    } finally {
      out.closeSync();
    }
  }
}

typedef _GameSource = ({
  PickedArchive? document,
  String title,
  String? singleFile,
  int stamp,
});

/// Positional read-only view starting at [offset], allowing streaming reads of
/// signed `.ocha` ZIP payloads without buffering the archive in memory.
class _SliceFileHandle extends zip.AbstractFileHandle {
  _SliceFileHandle(this._file, this._offset)
    : _length = _file.lengthSync() - _offset {
    if (_offset < 0 || _length < 0) {
      throw const FormatException('插件包偏移无效');
    }
  }

  final RandomAccessFile _file;
  final int _offset;
  final int _length;
  bool _open = true;

  @override
  int position = 0;
  @override
  int get length => _length;
  @override
  bool get isOpen => _open;

  @override
  int readInto(Uint8List buffer, [int? length]) {
    if (!_open || position < 0) throw StateError('无效的 ZIP 读取位置');
    final limit = min(length ?? buffer.length, _length - position);
    if (limit <= 0) return 0;
    _file.setPositionSync(_offset + position);
    final read = _file.readIntoSync(buffer, 0, limit);
    position += read;
    return read;
  }

  @override
  void writeFromSync(List<int> buffer, [int start = 0, int? end]) =>
      throw UnsupportedError('只读文件');

  @override
  Future<void> close() async => closeSync();

  @override
  void closeSync() {
    if (!_open) return;
    _open = false;
    _file.closeSync();
  }
}

T _withPluginStream<T>(String path, int offset, T Function(_GameInput) fn) {
  final file = File(path).openSync();
  _SliceFileHandle? handle;
  zip.InputFileStream? input;
  try {
    handle = _SliceFileHandle(file, offset);
    input = zip.InputFileStream.withFileBuffer(
      zip.FileBuffer(handle, bufferSize: 64 * 1024),
    );
    return fn(_Archive(input, true, null));
  } finally {
    input?.closeSync();
    if (handle != null) {
      handle.closeSync();
    } else {
      file.closeSync();
    }
  }
}

T _withInput<T>(String path, T Function(_GameInput) fn, {_GameSource? game}) {
  final doc = game?.document;
  final handle = doc == null ? null : DocumentHandle(doc);
  zip.InputFileStream? input;
  try {
    input = handle == null
        ? zip.InputFileStream(path, bufferSize: 32768)
        : zip.InputFileStream.withFileBuffer(
            zip.FileBuffer(handle, bufferSize: DocumentHandle.capacity),
          );
    if (game?.singleFile case final name?) return fn(_SingleFile(input, name));
    return fn(_Archive(input, game == null, doc));
  } finally {
    input?.closeSync();
    handle?.closeSync();
  }
}
