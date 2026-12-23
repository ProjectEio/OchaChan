import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'cover_api.dart';
import 'cover_files.dart';
import 'engine.dart';
import 'models.dart';
import 'theme.dart';

class OchaStore extends ChangeNotifier {
  OchaStore([
    this._preferences,
    this.available = const [],
    this._loadCover = CoverFiles.automatic,
  ]) {
    final saved = _preferences?.getString(_key);
    if (saved == null) {
      _plugins = {for (final p in available) p.name};
      return;
    }
    try {
      _restore(jsonDecode(saved) as Map<String, dynamic>);
    } catch (error) {
      debugPrint('Could not restore UI preferences: $error');
    }
  }

  void _restore(Map<String, dynamic> state) {
    _containers = [
      for (final item in state['items']) OchaContainer.fromJson(item),
    ];
    _groups.addAll(List<String>.from(state['groups'] ?? []));
    final groups = _groups.toSet();
    for (final container in _containers) {
      if (!groups.contains(container.group)) container.group = null;
    }
    if (tabs.contains(state['scope'])) _scope = state['scope'];
    _sort = ShelfSort.values.named(state['sort']) ?? _sort;
    _listMode = state['list'] == true;
    coverApi = CoverApi.values.named(state['coverApi']) ?? coverApi;
    if (state['customCoverUrl'] case final String url) customCoverUrl = url;
    _fromFolders = state['fromFolders'] == true;
    if (state['haptics'] case final bool enabled) haptics = enabled;
    _restorePlugins(state);
    accent = OchaAccentPreset.values.named(state['accent']) ?? accent;
    touchPreset = TouchPreset.values.named(state['preset']) ?? touchPreset;
    if (state['opacity'] case final num opacity when opacity.isFinite) {
      touchOpacity = opacity.toDouble().clamp(.25, 1);
    }
    _positions = readPositions(state['positions']);
  }

  // Keep selections by ID. A temporarily unavailable certificate list can hide
  // the catalog without uninstalling anything or resetting container permissions.
  void _restorePlugins(Map<String, dynamic> state) {
    if (state['plugins'] case final List enabled) {
      _plugins = enabled.whereType<String>().toSet();
    }
    final scopes = state['pluginScopes'];
    if (scopes is! Map) return;
    final containers = {for (final item in _containers) item.id};
    for (final entry in scopes.entries) {
      final ids = entry.value;
      if (entry.key is! String || ids is! List) continue;
      _pluginScopes[entry.key] = ids
          .whereType<String>()
          .where(containers.contains)
          .toSet();
    }
    if (state['includeNew'] case final List automatic) {
      _includeNew.addAll(
        automatic.whereType<String>().where(_pluginScopes.containsKey),
      );
    }
  }

  List<OchaPlugin> available;

  Future<void> setDeveloperMode(bool value) async {
    await _preferences?.setBool('ocha.developer', value);
    Engine.storage.developerMode = value;
    await reloadPlugins();
  }

  Future<void> checkUpdates() async {
    await Engine.refresh();
    await reloadPlugins();
  }

  Future<void> reloadPlugins({String? installed}) async {
    available = await Engine.plugins();
    if (installed == null) {
      notifyListeners();
      return;
    }
    _plugins.add(installed);
    _save();
  }

  Future<void> removePlugin(OchaPlugin plugin) async {
    final id = plugin.name;
    await Engine.remove(id);
    available = available.where((p) => p.name != id).toList();
    _plugins.remove(id);
    _pluginScopes.remove(id);
    _includeNew.remove(id);
    _save();
  }

  static const _key = 'ocha.ui.v1';
  static const all = '全部', favorites = '收藏', folders = '分组', ungrouped = '未分组';
  static const sections = [all, favorites, folders];
  bool _fromFolders = false;
  final Map<String, Set<String>> _pluginScopes = {};
  // An exception made in a single container should not change the default for
  // future imports. Explicit plugin-wide selections remain allowlists.
  final _includeNew = <String>{};
  bool includesNew(OchaPlugin p) =>
      appliesToAll(p) || _includeNew.contains(p.name);
  final SharedPreferences? _preferences;
  List<OchaContainer> _containers = [];
  final List<String> _groups = [];
  String _scope = all;
  ShelfSort _sort = ShelfSort.recent;
  bool _listMode = false;
  Set<String> _plugins = {};
  Map<String, dynamic> _positions = {};
  late List<TouchButtonConfig> _touchButtons = _layoutFor(touchPreset);
  OchaAccentPreset accent = OchaAccentPreset.blue;
  TouchPreset touchPreset = TouchPreset.gamepad;
  double touchOpacity = .72;
  bool haptics = true;
  CoverApi coverApi = CoverApi.portrait;
  String customCoverUrl = '';
  Uri? get coverEndpoint => coverApi.endpoint(customCoverUrl);
  final Future<CoverArt?> Function(OchaContainer, Uri?) _loadCover;
  final _pendingCovers = <OchaContainer>{};

  @override
  void dispose() {
    _pendingCovers.clear();
    super.dispose();
  }

  void setCoverApi(CoverApi api, {String? url}) {
    if (api == CoverApi.custom) {
      final endpoint = parseCoverUrl((url ?? customCoverUrl).trim());
      if (endpoint == null) throw const FormatException('请填写有效的 HTTPS 图片地址');
      customCoverUrl = endpoint.toString();
    }
    coverApi = api;
    _save();
  }

  List<OchaContainer> get allContainers => List.unmodifiable(_containers);
  List<String> get groups => List.unmodifiable(_groups);
  List<String> get tabs => [...sections, ..._groups, ungrouped];
  bool get inGroup => !sections.contains(_scope);
  String get groupParent => _fromFolders ? folders : all;
  List<TouchButtonConfig> get touchButtons => _touchButtons;
  String get scope => _scope;
  ShelfSort get sort => _sort;
  bool get listMode => _listMode;
  bool enabled(OchaPlugin p) => _plugins.contains(p.name);
  bool appliesToAll(OchaPlugin p) => !_pluginScopes.containsKey(p.name);
  bool includes(OchaPlugin p, String id) =>
      _pluginScopes[p.name]?.contains(id) ?? true;
  bool enabledFor(OchaPlugin p, String id) => enabled(p) && includes(p, id);
  int scopeCount(OchaPlugin p) =>
      _pluginScopes[p.name]?.length ?? _containers.length;

  void applyToAll(OchaPlugin plugin, bool all) {
    _includeNew.remove(plugin.name);
    if (all) {
      _pluginScopes.remove(plugin.name);
    } else {
      _pluginScopes[plugin.name] = {for (final item in _containers) item.id};
    }
    _save();
  }

  void include(OchaPlugin plugin, String id, bool selected) {
    if (!containsId(id)) return;
    _includeNew.remove(plugin.name);
    _setScopeMember(plugin, id, selected);
    _save();
  }

  void _setScopeMember(OchaPlugin plugin, String id, bool selected) {
    if (includes(plugin, id) == selected) return;
    final ids = _pluginScopes.putIfAbsent(
      plugin.name,
      () => {for (final c in _containers) c.id},
    );
    selected ? ids.add(id) : ids.remove(id);
  }

  Set<OchaPlugin> scopeOf(String id) => {
    for (final p in available)
      if (includes(p, id)) p,
  };

  void saveContainerSettings(OchaContainer draft, Set<OchaPlugin> scope) {
    final current = _containers.firstWhere((c) => c.id == draft.id);
    final name = draft.name.trim();
    if (name.isEmpty) throw ArgumentError('请输入容器名称');
    final group = draft.group;
    if (group != null &&
        !_groups.contains(group) &&
        validateGroup(group) == null) {
      _groups.add(group);
    }
    final previousCover = current.chosenCover;
    current
      ..name = name
      ..group = _groups.contains(draft.group) ? draft.group : null
      ..favorite = draft.favorite
      ..chosenCover = draft.chosenCover
      ..profile = ContainerProfile.fromJson(draft.profile.toJson());
    for (final plugin in available) {
      final selected = scope.contains(plugin);
      if (!selected && appliesToAll(plugin)) _includeNew.add(plugin.name);
      _setScopeMember(plugin, current.id, selected);
    }
    _save();
    if (previousCover != current.chosenCover) {
      unawaited(CoverFiles.discard(previousCover?.path));
      if (current.needsCover) unawaited(fillCover(current));
    }
  }

  // A private, non-persisting store lets the layout editor and preview use the
  // same controls as the global designer without writing to global settings.
  OchaStore forPreview(OchaContainer item, {Set<OchaPlugin>? scope}) {
    final profile = item.profile;
    return OchaStore(null, available)
      ..accent = accent
      ..haptics = profile.haptics ?? haptics
      .._plugins = {
        for (final p in scope ?? scopeOf(item.id))
          if (enabled(p)) p.name,
      }
      ..touchPreset = profile.preset ?? touchPreset
      ..touchOpacity = profile.preset == null ? touchOpacity : profile.opacity
      .._positions = {
        ...(profile.preset == null ? _positions : profile.positions),
      };
  }

  void captureLayout(ContainerProfile profile) {
    profile
      ..preset = touchPreset
      ..opacity = touchOpacity
      ..positions = {
        ..._positions,
        touchPreset.name: {
          for (final b in _touchButtons) b.id: [b.xFrac, b.yFrac],
        },
      };
  }

  bool containsId(String id) => _containers.any((item) => item.id == id);

  void saveInputBindings() => _save();

  void _save() {
    _includeNew.removeWhere((plugin) {
      if (_pluginScopes[plugin]?.length != _containers.length) return false;
      _pluginScopes.remove(plugin);
      return true;
    });
    _preferences?.setString(
      _key,
      jsonEncode({
        'items': _containers,
        'groups': _groups,
        'scope': _scope,
        'fromFolders': _fromFolders,
        'includeNew': _includeNew.toList(),
        'pluginScopes': {
          for (final entry in _pluginScopes.entries)
            entry.key: entry.value.toList(),
        },
        'sort': _sort.name,
        'list': _listMode,
        'coverApi': coverApi.name,
        'customCoverUrl': customCoverUrl,
        'accent': accent.name,
        'haptics': haptics,
        'preset': touchPreset.name,
        'opacity': touchOpacity,
        'positions': _positions,
        'plugins': _plugins.toList(),
      }),
    );
    notifyListeners();
  }

  List<OchaContainer> visibleItems({String? search}) {
    final query = search?.trim().toLowerCase();
    final items = _containers.where((item) {
      if (query != null) return item.name.toLowerCase().contains(query);
      return switch (_scope) {
        all || folders => true,
        favorites => item.favorite,
        ungrouped => item.group == null,
        _ => item.group == _scope,
      };
    }).toList();
    // Stable sorting preserves insertion order for equal names and timestamps.
    switch (_sort) {
      case ShelfSort.recent:
        mergeSort(
          items,
          compare: (a, b) => b.lastOpened.compareTo(a.lastOpened),
        );
      case ShelfSort.name:
        final names = {for (final item in items) item: item.name.toLowerCase()};
        mergeSort(items, compare: (a, b) => names[a]!.compareTo(names[b]!));
      case ShelfSort.added:
        break;
    }
    return items;
  }

  void showGroup(String group) {
    if (!tabs.contains(group) || _scope == group) return;
    if (!inGroup) _fromFolders = _scope == folders;
    _scope = group;
    _save();
  }

  void setSort(ShelfSort value) {
    _sort = value;
    _save();
  }

  void toggleView() {
    _listMode = !_listMode;
    _save();
  }

  void markOpened(OchaContainer item) {
    if (!item.profile.recordHistory) return;
    item.lastOpened = DateTime.now().millisecondsSinceEpoch;
    _save();
  }

  void addContainer(OchaContainer item) {
    final old = _containers.where((c) => c.id == item.id).firstOrNull;
    if (old != null) {
      item.group = old.group;
      item.favorite = old.favorite;
      item.chosenCover ??= old.chosenCover;
      item.automaticCover ??= old.automaticCover;
      if (item.chosenCover != old.chosenCover) {
        unawaited(CoverFiles.discard(old.chosenCover?.path));
      }
      if (item.automaticCover?.path != old.automaticCover?.path) {
        unawaited(CoverFiles.discard(old.automaticCover?.path));
      }
      item.profile = old.profile;
      item.lastOpened = old.lastOpened;
      _containers.remove(old);
    } else {
      if (_groups.contains(_scope)) item.group = _scope;
      item.favorite = _scope == favorites;
      for (final plugin in _includeNew) {
        _pluginScopes[plugin]?.add(item.id);
      }
    }
    _containers.insert(0, item);
    if (old != null || _scope == folders) _scope = all;
    _save();
  }

  String? validateGroup(String name, {String? original}) {
    final value = name.trim();
    if (value.isEmpty) return '请输入分组名称';
    final key = value.toLowerCase();
    if (tabs.any((g) => g != original && g.toLowerCase() == key)) {
      return '分组已存在';
    }
    return null;
  }

  bool saveGroup(String name, {String? original}) {
    if (validateGroup(name, original: original) != null) return false;
    final value = name.trim();
    if (original == null) {
      _groups.add(value);
    } else {
      final index = _groups.indexOf(original);
      if (index < 0) return false;
      _groups[index] = value;
      for (final c in _containers) {
        if (c.group == original) c.group = value;
      }
      if (_scope == original) _scope = value;
    }
    _save();
    return true;
  }

  void deleteGroup(String group) {
    if (!_groups.remove(group)) return;
    for (final c in _containers) {
      if (c.group == group) c.group = null;
    }
    if (_scope == group) _scope = ungrouped;
    _save();
  }

  void moveItems(Set<String> ids, String target) {
    if (target != ungrouped && !_groups.contains(target)) return;
    for (final item in _containers) {
      if (ids.contains(item.id)) {
        item.group = target == ungrouped ? null : target;
      }
    }
    if (!inGroup) _fromFolders = _scope == folders;
    _scope = target;
    _save();
  }

  void favoriteItems(Set<String> ids, bool favorite) {
    for (final item in _containers) {
      if (ids.contains(item.id)) item.favorite = favorite;
    }
    _save();
  }

  void removeItems(Set<String> ids) {
    _containers.removeWhere((item) {
      if (!ids.contains(item.id)) return false;
      unawaited(Engine.discard(item.id));
      unawaited(CoverFiles.discard(item.chosenCover?.path));
      unawaited(CoverFiles.discard(item.automaticCover?.path));
      return true;
    });
    for (final scope in _pluginScopes.values) {
      scope.removeAll(ids);
    }
    _save();
  }

  Future<void> fillCover(OchaContainer item) async {
    if (!item.needsCover ||
        !_containers.contains(item) ||
        !_pendingCovers.add(item))
      return;
    final endpoint = coverEndpoint;
    try {
      final cover = await _loadCover(item, endpoint);
      if (cover == null) return;
      final stale =
          cover.origin == CoverOrigin.online && endpoint != coverEndpoint;
      if (stale ||
          !_pendingCovers.contains(item) ||
          !item.needsCover ||
          !_containers.contains(item)) {
        await CoverFiles.discard(cover.path);
        return;
      }
      item.automaticCover = cover;
      _save();
    } finally {
      _pendingCovers.remove(item);
    }
  }

  void changeCover(OchaContainer item, String path) {
    final previous = item.chosenCover?.path;
    if (previous == path) return;
    item.chosenCover = manualCover(path);
    _save();
    unawaited(CoverFiles.discard(previous));
  }

  void setPlugin(OchaPlugin plugin, bool value) {
    value ? _plugins.add(plugin.name) : _plugins.remove(plugin.name);
    _save();
  }

  void setAccent(OchaAccentPreset value) {
    accent = value;
    _save();
  }

  void setHaptics(bool value) {
    haptics = value;
    _save();
  }

  void lightHaptic() {
    if (haptics) HapticFeedback.lightImpact();
  }

  void selectionHaptic() {
    if (haptics) HapticFeedback.selectionClick();
  }

  void setTouchOpacity(double value) {
    touchOpacity = value.clamp(0.25, 1.0);
  }

  void applyTouchPreset(TouchPreset preset) {
    if (touchPreset == preset) return;
    touchPreset = preset;
    _touchButtons = _layoutFor(preset);
    _save();
  }

  void saveLayout() {
    _positions[touchPreset.name] = {
      for (final b in _touchButtons) b.id: [b.xFrac, b.yFrac],
    };
    _save();
  }

  void resetLayout() {
    _positions.remove(touchPreset.name);
    _touchButtons = _layoutFor(touchPreset);
    _save();
  }

  List<TouchButtonConfig> _layoutFor(TouchPreset preset) {
    final layout = _defaultLayout(preset);
    final positions = _positions[preset.name];
    if (positions is! Map) return layout;
    for (final b in layout) {
      if (positions[b.id] case [final num x, final num y]) {
        b.xFrac = x.toDouble().clamp(0, 1);
        b.yFrac = y.toDouble().clamp(0, 1);
      }
    }
    return layout;
  }

  static List<TouchButtonConfig> _defaultLayout(TouchPreset preset) {
    if (preset == TouchPreset.desktop) {
      const rows = [
        [
          ('Esc', 'Escape'),
          ('Tab', 'Tab'),
          ('Ctrl', 'ControlLeft'),
          ('Alt', 'AltLeft'),
        ],
        [
          ('Shift', 'ShiftLeft'),
          ('Space', 'Space'),
          ('Enter', 'Enter'),
          ('Del', 'Delete'),
        ],
      ];
      return [
        for (final (r, row) in rows.indexed)
          for (final (col, (label, code)) in row.indexed)
            TouchButtonConfig(
              id: 'key_$code',
              code: code,
              label: label,
              xFrac: .05 + col * .30,
              yFrac: r == 0 ? .69 : .91,
              size: 68,
              isCircle: false,
            ),
      ];
    }
    if (preset == TouchPreset.novel) {
      return [
        for (final (id, code, x) in const [
          ('auto', 'KeyA', .04),
          ('skip', 'Ctrl', .29),
          ('log', 'PageUp', .70),
          ('menu', 'Esc', .96),
        ])
          TouchButtonConfig(
            id: id,
            code: code,
            label: id.toUpperCase(),
            xFrac: x,
            yFrac: .80,
            size: 58,
            isCircle: false,
          ),
      ];
    }

    const minimal = [
      ('a', 'GamepadA', 'A', .97, .76, 60.0),
      ('b', 'GamepadB', 'B', .75, .86, 52.0),
    ];
    const gamepad = [
      ('up', 'ArrowUp', '上', .18, .63, 48.0),
      ('left', 'ArrowLeft', '左', .01, .72, 48.0),
      ('right', 'ArrowRight', '右', .35, .72, 48.0),
      ('down', 'ArrowDown', '下', .18, .81, 48.0),
      ('y', 'GamepadY', 'Y', .82, .63, 48.0),
      ('x', 'GamepadX', 'X', .65, .72, 48.0),
      ('b', 'GamepadB', 'B', .99, .72, 48.0),
      ('a', 'GamepadA', 'A', .82, .81, 54.0),
    ];
    final buttons = preset == TouchPreset.minimal ? minimal : gamepad;
    return [
      for (final (id, code, label, x, y, size) in buttons)
        TouchButtonConfig(
          id: id,
          code: code,
          label: label,
          xFrac: x,
          yFrac: y,
          size: size,
        ),
    ];
  }

  void moveTouchButton(String id, double xFrac, double yFrac) {
    for (final b in _touchButtons) {
      if (b.id == id) {
        b.xFrac = xFrac.clamp(0.0, 1.0);
        b.yFrac = yFrac.clamp(0.0, 1.0);
        break;
      }
    }
  }
}
