import 'dart:io';

const pluginAbi = 8;

final _pluginId = RegExp(r'^[a-z][a-z0-9_-]{0,59}$');

bool validPluginId(String id) =>
    id != 'auto' && id != 'direct' && _pluginId.hasMatch(id);

enum PluginKind {
  engines('engine', '引擎插件'),
  plugins('plugin', '功能插件');

  const PluginKind(this.id, this.label);
  final String id, label;
}

class OchaPlugin {
  const OchaPlugin(
    this.id,
    this.label,
    this.description,
    this.version,
    this.kind, {
    required this.path,
  });

  factory OchaPlugin.fromCatalogRow(String row) {
    final [group, id, label, description, version, path] = row.split('\t');
    return OchaPlugin(
      id,
      label,
      description,
      version,
      PluginKind.values.byName(group),
      path: path,
    );
  }

  final String id, label, description, version, path;
  final PluginKind kind;
  @override
  bool operator ==(Object other) => other is OchaPlugin && other.id == id;
  @override
  int get hashCode => id.hashCode;
}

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
  if (fields['name']?.trim().isNotEmpty != true ||
      fields['version']?.trim().isNotEmpty != true ||
      !const {'engine', 'plugin'}.contains(fields['kind'])) {
    throw const FormatException('插件清单需要有效的名称、版本和类型');
  }
  if (fields.containsKey('entry') == fields.containsKey('path')) {
    throw const FormatException('插件清单必须指定唯一入口');
  }
  return fields;
}
