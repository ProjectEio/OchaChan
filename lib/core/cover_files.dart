import 'dart:io';
import 'dart:ui' as ui;

import 'package:file_selector/file_selector.dart';

import 'document.dart';

/// Use app-private thumbnails, never persist temporary document-provider paths.
final class CoverFiles {
  CoverFiles(String base) : _directory = Directory('$base/covers');

  final Directory _directory;
  static final _thumbnail = RegExp(r'^\d+\.png$');

  Future<String?> pick() async {
    final source = await openFile(
      acceptedTypeGroups: const [
        XTypeGroup(
          label: '图片',
          extensions: ['png', 'jpg', 'jpeg', 'webp'],
          mimeTypes: ['image/png', 'image/jpeg', 'image/webp'],
        ),
      ],
    );
    if (source == null) return null;
    final ui.ImmutableBuffer buffer;
    try {
      if (await source.length() > 24 << 20) {
        throw const FormatException('图片不能超过 24 MB');
      }
      buffer = await ui.ImmutableBuffer.fromUint8List(
        await source.readAsBytes(),
      );
    } finally {
      await releasePickedFile(source.path);
    }
    final codec = await ui.instantiateImageCodecWithSize(
      buffer,
      getTargetSize: (w, h) => w > h
          ? ui.TargetImageSize(width: w.clamp(1, 960))
          : ui.TargetImageSize(height: h.clamp(1, 960)),
    );
    try {
      final frame = await codec.getNextFrame();
      try {
        final data = await frame.image.toByteData(
          format: ui.ImageByteFormat.png,
        );
        if (data == null) throw const FormatException('无法读取图片');
        await _directory.create(recursive: true);
        final file = File(
          '${_directory.path}/${DateTime.now().microsecondsSinceEpoch}.png',
        );
        await file.writeAsBytes(data.buffer.asUint8List(), flush: true);
        return file.path;
      } finally {
        frame.image.dispose();
      }
    } finally {
      codec.dispose();
    }
  }

  Future<void> discard(String? path) async {
    if (path == null) return;
    try {
      if (!path.startsWith('${_directory.path}/')) return;
      final name = path.substring(_directory.path.length + 1);
      if (!_thumbnail.hasMatch(name)) return;
      await File(path).delete();
    } on FileSystemException {
      // A removed thumbnail should not block library edits.
    }
  }
}
