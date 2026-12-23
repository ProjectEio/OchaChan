import 'dart:io';

const pluginAbi = 8;

final _pluginId = RegExp(r'^[a-z][a-z0-9_-]{0,59}$');

bool validPluginId(String id) =>
    id != 'auto' && id != 'direct' && _pluginId.hasMatch(id);

Map<String, String> readPluginManifest(File file) {
  final fields = <String, String>{};
  for (final line in file.readAsLinesSync()) {
    if (line.isEmpty) continue;
    final split = line.indexOf('=');
    if (split <= 0) throw const FormatException('插件清单格式错误');
    final key = line.substring(0, split);
    if (key.trim() != key || fields.containsKey(key)) {
      throw FormatException('插件清单字段无效或重复「$key」');
    }
    fields[key] = line.substring(split + 1);
  }
  return fields;
}
