part of 'storage.dart';

/// Use the final engine selection. File names come from the validated archive,
/// never directly from a plugin, config file, or URL.
class _GameCover {
  _GameCover(_GameInput input) {
    for (var i = 0; i < input.count; i++) {
      final size = input.entrySize(i);
      if (size <= 0 || size > 24 << 20) continue;
      final name = input.filename(i);
      final key = name.toLowerCase();
      if (_image(key)) files[key] = name;
    }
  }

  final files = <String, String>{};
  static const extensions = ['.png', '.jpg', '.jpeg', '.webp'];
  static bool _image(String key) => extensions.any(key.endsWith);

  String? find(Map<String, String> info) {
    final engine = info['engine_id'] ?? '';
    final hint = info['cover']?.toLowerCase();
    if (hint != null && _image(hint) && files.containsKey(hint)) {
      return files[hint];
    }
    final entry = (info['entry'] ?? '').toLowerCase();
    final roots = <String>{};
    var parent = entry.substring(0, entry.lastIndexOf('/') + 1);
    while (parent.isNotEmpty) {
      roots.add(parent);
      parent = parent.substring(
        0,
        parent.lastIndexOf('/', parent.length - 2) + 1,
      );
    }
    roots.add('');
    for (final name in ['cover', if (engine.isNotEmpty) 'title']) {
      for (final root in roots) {
        for (final ext in extensions) {
          final key = '$root$name$ext';
          if (files.containsKey(key)) return files[key];
        }
      }
    }
    return null;
  }
}
