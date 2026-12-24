import 'package:material_ui/material_ui.dart';

import '../input/button_ids.dart';

export 'manifest.dart' show OchaPlugin, PluginKind;

part 'profile.dart';
part '../input/input_spec.dart';

extension StoredEnum<T extends Enum> on List<T> {
  T? named(Object? name) => where((value) => value.name == name).firstOrNull;
}

enum BootSceneTheme {
  matchaWave('matcha_wave', '茶雾波纹'),
  neonPulse('neon_pulse', '赛博脉动'),
  crtTerminal('crt_terminal', '复古终端'),
  sakuraDrift('sakura_drift', '樱落轻雾');

  const BootSceneTheme(this.id, this.label);
  final String id;
  final String label;

  static BootSceneTheme? fromId(Object? id) =>
      values.where((theme) => theme.id == id).firstOrNull;
}

enum ShelfSort {
  recent('最近打开'),
  added('最近添加'),
  name('按名称');

  const ShelfSort(this.label);
  final String label;
}

const appName = 'Ocha Chan';
const appVersion = '1.0.0';
const appBuild = 10000;

bool matchesPlugin(String query, String id, String name, String description) =>
    query.isEmpty || '$id $name $description'.toLowerCase().contains(query);

class OchaContainer {
  OchaContainer({
    required this.id,
    required this.name,
    required this.entry,
    required this.bootTheme,
    required this.accentColor,
    this.group,
    this.coverPath,
    this.favorite = false,
    this.lastOpened = 0,
    this.recognition = const {},
    ContainerProfile? profile,
  }) : profile = profile ?? ContainerProfile();

  final String id;
  String name;
  final String entry;
  final BootSceneTheme bootTheme;
  final Color accentColor;
  String? group;
  String? coverPath;
  bool favorite;
  int lastOpened;
  ContainerProfile profile;

  final Map<String, String> recognition;

  // Persist only the fields shown in the library and container details.
  static Map<String, String> _recognition(Object? data) {
    if (data is! Map) return const {};
    return Map.unmodifiable({
      for (final key in const [
        'engine_id',
        'engine',
        'format',
        'playable',
        'metadata',
        'reason',
      ])
        if (data[key] case final String value when value.isNotEmpty) key: value,
    });
  }

  factory OchaContainer.fromImport(Map<String, String> game, Color accent) =>
      OchaContainer(
        id: game['id']!,
        name: game['title']!,
        entry: game['entry']!,
        recognition: _recognition(game),
        bootTheme: BootSceneTheme.matchaWave,
        accentColor: accent,
        profile: ContainerProfile()
          ..ratio = ViewRatio.wide
          ..direction = ScreenDirection.landscape,
      );

  bool get entryVerified => recognition['playable'] == 'yes';

  String get importStatus {
    final engine = recognition['engine'];
    if (engine == null || !recognition.containsKey('engine_id')) {
      return '未识别引擎';
    }
    final status = entryVerified ? '入口已验证' : '仅索引';
    return '$engine · $status';
  }

  Map<String, dynamic> toJson() => {
    if (recognition.isNotEmpty) 'recognition': recognition,
    'id': id,
    'name': name,
    'entry': entry,
    'scene': bootTheme.id,
    'color': accentColor.toARGB32(),
    'group': ?group,
    'coverPath': ?coverPath,
    if (favorite) 'favorite': true,
    if (lastOpened != 0) 'lastOpened': lastOpened,
    'profile': profile.toJson(),
  };

  factory OchaContainer.fromJson(Map<String, dynamic> map) {
    return OchaContainer(
      id: map['id'],
      name: map['name'],
      coverPath: map['coverPath'],
      entry: map['entry'],
      bootTheme:
          BootSceneTheme.fromId(map['scene']) ?? BootSceneTheme.matchaWave,
      accentColor: Color(map['color']),
      group: map['group'],
      favorite: map['favorite'] ?? false,
      lastOpened: map['lastOpened'] ?? 0,
      recognition: _recognition(map['recognition']),
      profile: ContainerProfile.fromJson(map['profile']),
    );
  }
}
