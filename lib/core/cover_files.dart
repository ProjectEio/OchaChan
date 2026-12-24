import 'dart:io';
import 'dart:typed_data';
import 'dart:ui' as ui;

import 'package:file_selector/file_selector.dart';

import 'cover_api.dart';
import 'document.dart';
import 'models.dart';
import 'storage.dart';

/// Only normalized app-private thumbnails are kept in the library.
final class CoverFiles {
  CoverFiles(String base) : _storage = Storage(base);
  final Storage _storage;
  static const _limit = 24 << 20;
  Directory get _directory => Directory('${_storage.base}/covers');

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
    try {
      return await _fromFile(File(source.path));
    } finally {
      await releasePickedFile(source.path);
    }
  }

  Future<String> _fromFile(File file) async {
    if (await file.length() > _limit) {
      throw const FormatException('图片不能超过 24 MB');
    }
    return _save(await file.readAsBytes());
  }

  Future<CoverArt?> automatic(
    OchaContainer item,
    Uri? api, {
    Future<Uint8List> Function(Uri) download = fetchCover,
  }) async {
    if (!item.needsCover) return null;
    final recognition = item.recognition;
    if (recognition case {'cover': final String relative}) {
      try {
        final file = await _storage.gameCover(item.id, relative);
        if (file != null) {
          return (path: await _fromFile(file), origin: CoverOrigin.game);
        }
      } on Exception {
        // A missing or undecodable game image can still use the selected API.
      }
    }
    if (api == null || !item.needsCover) return null;
    try {
      final bytes = await download(api);
      return (path: await _save(bytes), origin: CoverOrigin.online);
    } on Exception {
      // Network artwork is optional. The shelf already paints the default.
      return null;
    }
  }

  Future<String> _save(Uint8List bytes) async {
    if (bytes.isEmpty || bytes.length > _limit) {
      throw const FormatException('图片内容无效');
    }
    final data = await _thumbnail(bytes);
    final directory = _directory;
    await directory.create(recursive: true);
    final file = File(
      '${directory.path}/${DateTime.now().microsecondsSinceEpoch}.png',
    );
    try {
      await file.writeAsBytes(data, flush: true);
      return file.path;
    } on FileSystemException {
      await discard(file.path);
      rethrow;
    }
  }

  Future<Uint8List> _thumbnail(Uint8List bytes) async {
    final buffer = await ui.ImmutableBuffer.fromUint8List(bytes);
    ui.ImageDescriptor? descriptor;
    ui.Codec? codec;
    ui.Image? image;
    try {
      descriptor = await ui.ImageDescriptor.encoded(buffer);
      final w = descriptor.width, h = descriptor.height;
      if (w < 1 || h < 1 || w * h > 32 << 20) {
        throw const FormatException('图片尺寸过大或无效');
      }
      codec = await descriptor.instantiateCodec(
        targetWidth: w >= h && w > 960 ? 960 : null,
        targetHeight: h > w && h > 960 ? 960 : null,
      );
      image = (await codec.getNextFrame()).image;
      final data = await image.toByteData(format: ui.ImageByteFormat.png);
      if (data == null) throw const FormatException('无法读取图片');
      return Uint8List.sublistView(data);
    } finally {
      image?.dispose();
      codec?.dispose();
      descriptor?.dispose();
      buffer.dispose();
    }
  }

  Future<void> discard(String? path) async {
    if (path == null) return;
    final prefix = '${_directory.path}/';
    if (!path.startsWith(prefix) || !path.endsWith('.png')) return;
    final stem = path.substring(prefix.length, path.length - 4);
    final timestamp = int.tryParse(stem);
    if (timestamp == null || timestamp <= 0 || timestamp.toString() != stem)
      return;
    try {
      await File(path).delete();
    } on FileSystemException {
      // An evicted thumbnail need not block library edits.
    }
  }
}
