import 'dart:ffi';
import 'dart:io';
import 'dart:math';
import 'dart:typed_data';

import 'package:archive/archive.dart' as zip;
import 'package:ffi/ffi.dart';

typedef _Progress = Void Function(Int64);
typedef _Extract = Int32 Function(
  Int32,
  Int64,
  Int64,
  Int64,
  Int32,
  Uint32,
  Pointer<Utf8>,
  Pointer<NativeFunction<_Progress>>,
);
typedef _Copy = int Function(
  int,
  int,
  int,
  int,
  int,
  int,
  Pointer<Utf8>,
  Pointer<NativeFunction<_Progress>>,
);

// Only Android picker results can own an open descriptor or a cache file.
Future<void> releasePickedFile(String path) async {
  if (!Platform.isAndroid) return;
  final doc = PickedArchive.parse(path);
  if (doc != null) {
    doc.release();
    return;
  }
  final file = File(path);
  if (!file.parent.path.split('/').last.startsWith('ocha-picked-')) return;
  try {
    await file.delete();
    await file.parent.delete();
  } on FileSystemException {
    // Android may already have evicted this cache file.
  }
}

/// Only a picker-owned URI can grant a document handle. It never gets persisted.
class PickedArchive {
  const PickedArchive(this.fd, this.length, this.name);
  final int fd, length;
  final String name;
  static bool matches(String path) =>
      Platform.isAndroid && path.startsWith('ocha-doc://');
  static PickedArchive? parse(String path) {
    if (!matches(path)) return null;
    final u = Uri.parse(path);
    return PickedArchive(
      int.parse(u.host),
      int.parse(u.pathSegments.first),
      u.pathSegments.last,
    );
  }

  static final _close = DynamicLibrary.process()
      .lookupFunction<Int32 Function(Int32), int Function(int)>('close');
  static final _extract = DynamicLibrary.open('libocha_import.so')
      .lookupFunction<_Extract, _Copy>('ocha_extract_entry');

  void release() => _close(fd);

  void extract(
    zip.ZipFileHeader file,
    String target,
    void Function(int) progress,
  ) {
    // A single native chunk needs no intermediate callbacks.
    final report = file.uncompressedSize > 1 << 20
        ? NativeCallable<_Progress>.isolateLocal(progress)
        : null;
    final dest = target.toNativeUtf8();
    try {
      final result = _extract(
        fd,
        file.localHeaderOffset,
        file.compressedSize,
        file.uncompressedSize,
        file.compressionMethod,
        file.crc32,
        dest,
        report?.nativeFunction ?? nullptr,
      );
      if (result != 0) {
        final message = switch (result) {
          1 => '读取原包失败',
          2 => '写入失败，请检查剩余空间',
          3 => 'ZIP 数据或 CRC 校验失败',
          _ => '无法分配导入缓冲区',
        };
        throw FormatException('$message  ${file.filename}');
      }
      if (report == null) progress(file.uncompressedSize);
    } finally {
      report?.close();
      malloc.free(dest);
    }
  }
}

/// Metadata reader. A view borrows the descriptor and uses positional reads so
/// inspecting a central directory never moves the position for the installer.
class DocumentHandle extends zip.AbstractFileHandle {
  DocumentHandle(this.source);
  final PickedArchive source;
  static final _read = DynamicLibrary.process()
      .lookupFunction<
        IntPtr Function(Int32, Pointer<Uint8>, IntPtr, Int64),
        int Function(int, Pointer<Uint8>, int, int)
      >('pread64');
  static const capacity = 32 * 1024;
  Pointer<Uint8> _scratch = malloc<Uint8>(capacity);
  @override
  int position = 0;
  @override
  int get length => source.length;
  @override
  bool get isOpen => _scratch != nullptr;
  @override
  int readInto(Uint8List buffer, [int? length]) {
    if (!isOpen || position < 0) throw StateError('无效的 ZIP 读取位置');
    final limit = min(length ?? buffer.length, source.length - position);
    int done = 0;
    while (done < limit) {
      final n = _read(
        source.fd,
        _scratch,
        min(capacity, limit - done),
        position,
      );
      if (n <= 0) throw const FormatException('ZIP 读取中断');
      buffer.setRange(done, done + n, _scratch.asTypedList(n));
      position += n;
      done += n;
    }
    return done;
  }

  @override
  void writeFromSync(List<int> buffer, [int start = 0, int? end]) =>
      throw UnsupportedError('只读文件');
  @override
  Future<void> close() async => closeSync();
  @override
  void closeSync() {
    if (!isOpen) return;
    malloc.free(_scratch);
    _scratch = nullptr;
  }
}
