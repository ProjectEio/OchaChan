import 'dart:io';

import 'package:file_selector/file_selector.dart';

import 'document.dart';

enum OchaBackgroundType { image, video }

class BackgroundFiles {
  BackgroundFiles(String base) : _directory = Directory('$base/backgrounds');

  final Directory _directory;
  static const _imageLimit = 24 << 20;
  static const _videoLimit = 256 << 20;

  Future<({String path, OchaBackgroundType type})?> pick() async {
    final source = await openFile(
      acceptedTypeGroups: const [
        XTypeGroup(
          label: '图片或视频',
          extensions: [
            'png',
            'jpg',
            'jpeg',
            'webp',
            'gif',
            'mp4',
            'mov',
            'm4v',
            'webm',
          ],
          mimeTypes: ['image/*', 'video/mp4', 'video/quicktime', 'video/webm'],
        ),
      ],
    );
    if (source == null) return null;
    try {
      final extension = source.name.split('.').last.toLowerCase();
      final type = switch (extension) {
        'mp4' || 'mov' || 'm4v' || 'webm' => OchaBackgroundType.video,
        _ => OchaBackgroundType.image,
      };
      return (
        path: await _copy(File(source.path), extension, type),
        type: type,
      );
    } finally {
      await releasePickedFile(source.path);
    }
  }

  Future<String> _copy(
    File source,
    String extension,
    OchaBackgroundType type,
  ) async {
    final size = await source.length();
    final limit = type == OchaBackgroundType.video ? _videoLimit : _imageLimit;
    if (size == 0 || size > limit) {
      throw FormatException(
        type == OchaBackgroundType.video ? '视频不能超过 256 MB' : '图片不能超过 24 MB',
      );
    }
    await _directory.create(recursive: true);
    final target = File(
      '${_directory.path}/${DateTime.now().microsecondsSinceEpoch}.$extension',
    );
    try {
      await source.copy(target.path);
      return target.path;
    } on FileSystemException {
      await discard(target.path);
      rethrow;
    }
  }

  Future<void> discard(String? path) async {
    if (path == null) return;
    final prefix = '${_directory.path}/';
    if (!path.startsWith(prefix)) return;
    final file = File(path);
    try {
      await file.delete();
    } on FileSystemException {
      // A missing background should not block settings changes.
    }
  }
}
