import 'package:material_ui/material_ui.dart';

import '../input/button_ids.dart';

part 'profile.dart';
part '../input/input_spec.dart';

enum BootSceneTheme {
  matchaWave('matcha_wave', '茶雾波纹'),
  neonPulse('neon_pulse', '赛博脉动'),
  crtTerminal('crt_terminal', '复古终端'),
  sakuraDrift('sakura_drift', '樱落轻雾');

  const BootSceneTheme(this.id, this.label);
  final String id;
  final String label;

  static BootSceneTheme fromId(String? id) =>
      values.firstWhere((t) => t.id == id, orElse: () => matchaWave);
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
const appVersion = '1.0.1';
const appBuild = 10001;
const displayVersion = isPreview ? '$appVersion-preview' : appVersion;

enum PluginKind {
  engines('engine', '引擎插件'),
  plugins('plugin', '功能插件');

  const PluginKind(this.id, this.label);
  final String id, label;
}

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

class OchaPlugin {
  const OchaPlugin(
    this.name,
    this.label,
    this.description,
    this.version,
    this.kind, {
    required this.path,
  });
  final String name, label, description, version, path;
  final PluginKind kind;
  Color get color => switch (kind) {
    PluginKind.engines => const Color(0xff2876f6),
    PluginKind.plugins => const Color(0xff8453df),
  };
  @override
  bool operator ==(Object other) => other is OchaPlugin && other.name == name;
  @override
  int get hashCode => name.hashCode;
}

enum TouchPreset {
  gamepad('标准手柄', Icons.gamepad_outlined),
  desktop('桌面键盘', Icons.keyboard_alt_outlined),
  novel('阅读翻页', Icons.auto_stories_outlined),
  minimal('极简', Icons.adjust_rounded);

  const TouchPreset(this.label, this.icon);
  final String label;
  final IconData icon;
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
    this.metadata = const {},
    ContainerProfile? profile,
  }) : profile = profile ?? ContainerProfile();

  factory OchaContainer.imported(
    Map<String, String> game, {
    required Color accent,
    String? cover,
  }) => OchaContainer(
    id: game['id']!,
    name: game['title']!,
    entry: game['entry']!,
    bootTheme: BootSceneTheme.matchaWave,
    accentColor: accent,
    chosenCover: cover == null ? null : manualCover(cover),
    profile: ContainerProfile()
      ..ratio = ViewRatio.wide
      ..direction = ScreenDirection.landscape,
    metadata: {
      'recognition': {
        for (final key in const [
          'engine_id',
          'engine',
          'runtime',
          'format',
          'playable',
          'metadata',
          'cover',
          'reason',
        ])
          if (game[key]?.isNotEmpty == true) key: game[key],
      },
    },
  );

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

  final Map<String, dynamic> metadata;

  Map<String, dynamic> toJson() => {
    ...metadata,
    'id': id,
    'name': name,
    'entry': entry,
    'scene': bootTheme.id,
    'color': accentColor.toARGB32(),
    'group': group,
    'coverPath': chosenCover?.path,
    if (chosenCover == defaultCover) 'useDefaultCover': true,
    if (automaticCover case final cover?) ...{
      'automaticCover': cover.path,
      'coverOrigin': cover.origin.name,
    },
    'favorite': favorite,
    'lastOpened': lastOpened,
    'profile': profile.toJson(),
  };

  factory OchaContainer.fromJson(Map<String, dynamic> map) {
    final String id = map['id'];
    final String name = map['name'];
    return OchaContainer(
      id: id,
      name: name,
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
      entry: map['entry'],
      bootTheme: BootSceneTheme.fromId(map['scene']),
      accentColor: Color(map['color']),
      group: map['group'],
      favorite: map['favorite'] ?? false,
      lastOpened: map['lastOpened'] ?? 0,
      metadata: {
        if (map['recognition'] case final Map info) 'recognition': info,
      },
      profile: ContainerProfile.fromJson(map['profile']),
    );
  }
}

class TouchButtonConfig {
  TouchButtonConfig({
    required this.id,
    required this.code,
    required this.label,
    required this.xFrac,
    required this.yFrac,
    this.size = 54,
    this.isCircle = true,
  });

  final String id;
  final String code;
  final String label;
  double xFrac;
  double yFrac;
  final double size;
  final bool isCircle;
}
