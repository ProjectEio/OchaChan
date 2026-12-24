import 'dart:convert';
import 'dart:io';

import 'archive_path.dart';

const pluginAbi = 8;
const pluginKinds = {'engine', 'plugin'};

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

String pluginId(String value) {
  if (!validPluginId(value)) {
    throw const FormatException('插件 ID 无效');
  }
  return value;
}

/// The signature verifier and installer must interpret ocha.ini identically.
class PluginManifest {
  PluginManifest._(this.fields)
    : id = pluginId(fields['id'] ?? ''),
      name = fields['name'] ?? '',
      description = fields['description'] ?? '',
      kind = fields['kind'] ?? '',
      version = fields['version'] ?? '',
      entry = fields['entry'] ?? '' {
    if (fields['abi'] != '$pluginAbi') {
      throw const FormatException('插件需要 ABI $pluginAbi');
    }
    if (!pluginKinds.contains(kind) ||
        version.trim().isEmpty ||
        name.trim().isEmpty) {
      throw const FormatException('请检查插件类型、名称和版本');
    }
  }

  final Map<String, String> fields;
  final String id, name, description, kind, version, entry;

  factory PluginManifest.read(Directory directory, {bool allowPath = false}) {
    final file = File('${directory.path}/ocha.ini');
    if (!file.existsSync()) throw const FormatException('插件包根目录缺少 ocha.ini');
    return PluginManifest.parse(file.readAsStringSync(), allowPath: allowPath);
  }

  factory PluginManifest.parse(String text, {bool allowPath = false}) {
    final fields = <String, String>{};
    for (final line in const LineSplitter().convert(text)) {
      if (line.isEmpty) continue;
      final split = line.indexOf('=');
      if (split <= 0) throw const FormatException('插件清单格式错误');
      final key = line.substring(0, split);
      if (key.trim() != key || fields.containsKey(key)) {
        throw FormatException('插件清单含有重复或不允许的字段 $key');
      }
      fields[key] = line.substring(split + 1);
    }
    final path = fields['path'];
    if (path == null) {
      if (!validArchivePath(fields['entry'] ?? '')) {
        throw const FormatException('插件入口路径无效');
      }
    } else if (!allowPath ||
        fields.containsKey('entry') ||
        !File(path).isAbsolute) {
      throw const FormatException('插件不能指定外部入口');
    }
    return PluginManifest._(Map.unmodifiable(fields));
  }
}
