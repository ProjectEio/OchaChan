part of 'storage.dart';

/// Use the final engine selection. File names come from the validated archive,
/// never directly from a plugin, config file, or URL.
class _GameCover {
  _GameCover(this.directory, _GameInput input) {
    for (var i = 0; i < input.count; i++) {
      final size = input.entrySize(i);
      if (size <= 0 || size > 24 << 20) continue;
      final name = input.filename(i);
      final key = name.toLowerCase();
      if (_image(key) ||
          key.endsWith('system.json') ||
          key.endsWith('config.txt') ||
          key.endsWith('project.godot')) {
        files[key] = name;
      }
    }
  }

  final String directory;
  final files = <String, String>{};
  static const extensions = ['.png', '.jpg', '.jpeg', '.webp'];
  static bool _image(String key) => extensions.any(key.endsWith);

  String? find(Map<String, String> info) {
    final engine = info['engine_id'] ?? '';
    final hint = info['cover']?.toLowerCase();
    if (hint != null && _image(hint) && files.containsKey(hint))
      return files[hint];
    final entry = (info['entry'] ?? '').toLowerCase();
    if (engine == 'pico8' && entry.endsWith('.p8.png')) return files[entry];

    final parent = entry.substring(0, entry.lastIndexOf('/') + 1);
    final roots = <String>{parent};
    if (engine == 'webgal' && parent.endsWith('game/scene/')) {
      roots.add(parent.substring(0, parent.length - 'game/scene/'.length));
    } else if (parent.endsWith('js/') || parent.endsWith('game/')) {
      roots.add(
        parent.substring(0, parent.lastIndexOf('/', parent.length - 2) + 1),
      );
    }
    roots.add('');
    for (final root in roots) {
      final image = _configured(engine, root);
      if (image != null) return image;
    }
    for (final name in [
      'cover',
      if (engine == 'renpy') ...['gui/main_menu', 'game/gui/main_menu'],
      if (engine == 'majiro') 'title_base',
      if (engine.isNotEmpty) 'title',
    ]) {
      for (final root in roots) {
        for (final ext in extensions) {
          final key = '$root$name$ext';
          if (files.containsKey(key)) return files[key];
        }
      }
    }
    return null;
  }

  String? _config(String key) {
    final name = files[key];
    if (name == null) return null;
    final config = File('$directory/$name');
    if (config.lengthSync() > 1 << 20) return null;
    return config.readAsStringSync();
  }

  String? _configured(String engine, String root) {
    try {
      switch (engine) {
        case 'rpgmaker':
          final config = _config('${root}data/system.json');
          if (config == null) return null;
          final system = jsonDecode(config);
          if (system case {'title1Name': final String title}
              when title.isNotEmpty) {
            return files['${root}img/titles1/${title.toLowerCase()}.png'];
          }
        case 'webgal':
          final config =
              _config('${root}config.txt') ?? _config('${root}game/config.txt');
          final art = _setting(config, 'title_img:')?.split(';').first.trim();
          if (art == null || !_image(art)) return null;
          return files['$root$art'] ?? files['${root}game/background/$art'];
        case 'godot':
          final icon = _setting(
            _config('${root}project.godot'),
            'config/icon=',
          );
          if (icon == null ||
              !icon.startsWith('"res://') ||
              !icon.endsWith('"'))
            return null;
          final art = icon.substring(7, icon.length - 1);
          if (_image(art)) return files['$root$art'];
      }
    } on FormatException {
      // A malformed optional config should not invalidate a successful import.
    } on FileSystemException {
      return null;
    }
    return null;
  }

  String? _setting(String? config, String key) {
    if (config == null) return null;
    for (final line in const LineSplitter().convert(config)) {
      final field = line.trim().toLowerCase();
      if (field.startsWith(key)) return field.substring(key.length).trim();
    }
    return null;
  }
}
