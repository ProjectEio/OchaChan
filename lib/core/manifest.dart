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
    this.globalConfigIds = const {},
    this.containerConfigIds = const {},
  });

  factory OchaPlugin.fromCatalogRow(String row) {
    final fields = row.split('\t');
    if (fields.length < 6) throw const FormatException('插件目录行无效');
    final group = fields[0], id = fields[1], label = fields[2];
    final description = fields[3], version = fields[4], path = fields[5];
    Set<int> ids(String? raw) => {
      for (final value in (raw ?? '').split(','))
        if (int.tryParse(value) case final id? when id > 0) id,
    };
    return OchaPlugin(
      id,
      label,
      description,
      version,
      PluginKind.values.byName(group),
      path: path,
      globalConfigIds: ids(fields.length > 6 ? fields[6] : null),
      containerConfigIds: ids(fields.length > 7 ? fields[7] : null),
    );
  }

  final String id, label, description, version, path;
  final PluginKind kind;

  /// Control IDs registered through `ocha_ui` that should be shared by all
  /// containers. The host keeps the values in its global preferences.
  final Set<int> globalConfigIds;

  /// Control IDs registered through `ocha_ui` that belong to one container.
  final Set<int> containerConfigIds;

  OchaPlugin withConfig({
    Set<int>? globalConfigIds,
    Set<int>? containerConfigIds,
  }) => OchaPlugin(
    id,
    label,
    description,
    version,
    kind,
    path: path,
    globalConfigIds: globalConfigIds ?? this.globalConfigIds,
    containerConfigIds: containerConfigIds ?? this.containerConfigIds,
  );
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

  Set<int> _controlIds(String key) {
    final raw = fields[key];
    if (raw == null || raw.trim().isEmpty) return const {};
    final result = <int>{};
    for (final token in raw.split(',')) {
      final id = int.tryParse(token.trim());
      if (id == null || id <= 0 || id > 0x7fffffff) {
        throw FormatException('插件配置 ID 无效 $token');
      }
      result.add(id);
    }
    return Set.unmodifiable(result);
  }

  /// IDs declared for values shared by every container.
  Set<int> get globalConfigIds => _controlIds('ui_global');

  /// IDs declared for values stored with one container.
  Set<int> get containerConfigIds => _controlIds('ui_container');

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
