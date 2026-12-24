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

const isPreview = bool.fromEnvironment('OCHA_PREVIEW');
const appName = isPreview ? 'Ocha 预览' : 'Ocha Chan';
const appVersion = '1.0.5';
const appBuild = 10005;
const displayVersion = isPreview ? '$appVersion-preview' : appVersion;

List<T> searchPlugins<T>(
  Iterable<T> plugins,
  String query,
  (String, String, String) Function(T) fields,
) {
  final text = query.trim().toLowerCase();
  if (text.isEmpty) return plugins.toList();
  final exact = <T>[], prefixes = <T>[], matches = <T>[];
  for (final plugin in plugins) {
    final (id, label, description) = fields(plugin);
    final name = label.toLowerCase();
    if (id == text || name == text) {
      exact.add(plugin);
    } else if (id.startsWith(text) || name.startsWith(text)) {
      prefixes.add(plugin);
    } else if (id.contains(text) ||
        name.contains(text) ||
        description.toLowerCase().contains(text)) {
      matches.add(plugin);
    }
  }
  return [...exact, ...prefixes, ...matches];
}

enum CoverOrigin {
  manual('手动选择'),
  game('游戏封面'),
  online('随机插画'),
  illustration('默认封面');

  const CoverOrigin(this.label);
  final String label;
}

typedef CoverArt = ({String? path, CoverOrigin origin});
const CoverArt defaultCover = (path: null, origin: CoverOrigin.illustration);
CoverArt manualCover(String path) => (path: path, origin: CoverOrigin.manual);

class OchaContainer {
  OchaContainer({
    required this.id,
    required this.name,
    required this.entry,
    required this.bootTheme,
    required this.accentColor,
    this.group,
    this.chosenCover,
    this.automaticCover,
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
  // An explicit choice, including the built-in illustration, wins over cache.
  CoverArt? chosenCover;
  CoverArt? automaticCover;
  bool get needsCover => chosenCover == null && automaticCover == null;
  CoverArt get cover => chosenCover ?? automaticCover ?? defaultCover;
  String? get coverPath => cover.path;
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
        'cover',
        'metadata',
        'reason',
      ])
        if (data[key] case final String value when value.isNotEmpty) key: value,
    });
  }

  factory OchaContainer.fromImport(
    Map<String, String> game,
    Color accent, {
    String? cover,
  }) => OchaContainer(
    id: game['id']!,
    name: game['title']!,
    entry: game['entry']!,
    chosenCover: cover == null ? null : manualCover(cover),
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
    'coverPath': ?chosenCover?.path,
    if (chosenCover == defaultCover) 'useDefaultCover': true,
    if (automaticCover case final cover?) ...{
      'automaticCover': cover.path,
      'coverOrigin': cover.origin.name,
    },
    if (favorite) 'favorite': true,
    if (lastOpened != 0) 'lastOpened': lastOpened,
    'profile': profile.toJson(),
  };

  factory OchaContainer.fromJson(Map<String, dynamic> map) {
    if (map
        case {
          'id': final String id,
          'name': final String name,
          'entry': final String entry,
          'color': final int color,
        }
        when id.isNotEmpty) {
      final group = map['group'];
      final opened = map['lastOpened'];
      return OchaContainer(
        id: id,
        name: name,
        entry: entry,
        bootTheme:
            BootSceneTheme.fromId(map['scene']) ?? BootSceneTheme.matchaWave,
        accentColor: Color(color),
        chosenCover: switch (map) {
          {'coverPath': final String path} when path.isNotEmpty => manualCover(
            path,
          ),
          {'useDefaultCover': true} => defaultCover,
          _ => null,
        },
        automaticCover: switch (map) {
          {'automaticCover': final String path, 'coverOrigin': 'game'} => (
            path: path,
            origin: CoverOrigin.game,
          ),
          {'automaticCover': final String path, 'coverOrigin': 'online'} => (
            path: path,
            origin: CoverOrigin.online,
          ),
          _ => null,
        },
        group: group is String ? group : null,
        favorite: map['favorite'] == true,
        lastOpened: opened is int ? opened : 0,
        recognition: _recognition(map['recognition']),
        profile: ContainerProfile.fromJson(map['profile']),
      );
    }
    throw const FormatException('容器记录缺少必要信息');
  }
}
