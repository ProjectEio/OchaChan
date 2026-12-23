import 'dart:io';
import 'dart:ui' as ui;

import 'package:file_selector/file_selector.dart';
import 'package:path_provider/path_provider.dart';

/// Use app-private thumbnails, never persist temporary document-provider paths.
class CoverFiles {
  static final _thumbnail = RegExp(r'^\d+\.png$');

  static Future<Directory> _directory() async {
    final support = await getApplicationSupportDirectory();
    return Directory('${support.path}/covers');
  }

  static Future<String?> pick() async {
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
    if (await source.length() > 24 * 1024 * 1024) {
      throw const FormatException('请选择小于 24 MB 的图片');
    }
    final buffer = await ui.ImmutableBuffer.fromUint8List(
      await source.readAsBytes(),
    );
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
        final directory = await _directory();
        await directory.create(recursive: true);
        final file = File(
          '${directory.path}/${DateTime.now().microsecondsSinceEpoch}.png',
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

  static Future<void> discard(String? path) async {
    if (path == null) return;
    try {
      final root = await _directory();
      if (!path.startsWith('${root.path}/')) return;
      final name = path.substring(root.path.length + 1);
      if (!_thumbnail.hasMatch(name)) return;
      await File(path).delete();
    } on FileSystemException {
      // A removed thumbnail should not block library edits.
    }
  }
}
