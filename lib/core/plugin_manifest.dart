import 'dart:convert';
import 'dart:io';

const pluginAbi = 8;
const pluginKinds = {'engine', 'plugin'};
final _pluginId = RegExp(r'^[a-z][a-z0-9_-]{0,59}$');

String pluginId(String value) {
  if (value == 'auto' || value == 'direct' || !_pluginId.hasMatch(value)) {
    throw const FormatException('插件 ID 无效');
  }
  return value;
}

/// The signature verifier and installer must interpret ocha.ini identically.
class PluginManifest {
  PluginManifest._(Map<String, String> fields)
    : id = pluginId(fields['id'] ?? ''),
      name = fields['name'] ?? '',
      description = fields['description'] ?? '',
      kind = fields['kind'] ?? '',
      version = fields['version'] ?? '',
      entry = fields['entry'] ?? '' {
    if (fields['abi'] != '$pluginAbi') {
      throw const FormatException('插件需要 ABI $pluginAbi');
    }
    if (!pluginKinds.contains(kind) || version.isEmpty || name.isEmpty) {
      throw const FormatException('请检查插件类型、名称和版本');
    }
  }

  final String id, name, description, kind, version, entry;

  factory PluginManifest.read(Directory directory) {
    final file = File('${directory.path}/ocha.ini');
    if (!file.existsSync()) throw const FormatException('插件包根目录缺少 ocha.ini');
    return PluginManifest.parse(file.readAsStringSync());
  }

  factory PluginManifest.parse(String text) {
    final fields = <String, String>{};
    for (final line in const LineSplitter().convert(text)) {
      if (line.isEmpty) continue;
      final split = line.indexOf('=');
      if (split <= 0) throw const FormatException('插件清单格式错误');
      final key = line.substring(0, split);
      if (key.trim() != key || key == 'path' || fields.containsKey(key)) {
        throw FormatException('插件清单含有重复或不允许的字段 $key');
      }
      fields[key] = line.substring(split + 1);
    }
    return PluginManifest._(fields);
  }
}
