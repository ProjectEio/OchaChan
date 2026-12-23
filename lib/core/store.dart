import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'cover_files.dart';
import 'engine.dart';
import 'models.dart';
import 'theme.dart';

// A per-container exception keeps the default for future imports. Choosing
// containers in the plugin screen instead limits it to the explicit selection.
class _PluginScope {
  _PluginScope(this.ids, {required this.includeNew});

  final Set<String> ids;
  bool includeNew;
}

class OchaStore extends ChangeNotifier {
  OchaStore([this._preferences, this.available = const []]) {
    final saved = _preferences?.getString(_key);
    if (saved == null) {
      _enabled = available.map((plugin) => plugin.name).toSet();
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
    _fromFolders = state['fromFolders'] == true;
    if (state['haptics'] case final bool enabled) haptics = enabled;
    _restorePlugins(state);
    accent = OchaAccentPreset.values.named(state['accent']) ?? accent;
    touchPreset = TouchPreset.values.named(state['preset']) ?? touchPreset;
    if (state['opacity'] case final num opacity when opacity.isFinite) {
      setTouchOpacity(opacity.toDouble());
    }
    _positions = readPositions(state['positions']);
  }

  void _restorePlugins(Map<String, dynamic> state) {
    if (state['plugins'] case final List enabled) {
      final names = enabled.toSet();
      _enabled = {
        for (final plugin in available)
          if (names.contains(plugin.name)) plugin.name,
      };
    }
    final scopes = state['pluginScopes'];
    if (scopes is! Map || scopes.isEmpty) return;
    final containers = _containerIds;
    final automatic = state['includeNew'];
    final include = automatic is List ? automatic.toSet() : const <String>{};
    for (final plugin in available) {
      final ids = scopes[plugin.name];
      if (ids is! List) continue;
      _pluginScopes[plugin.name] = _PluginScope(
        ids.whereType<String>().where(containers.contains).toSet(),
        includeNew: include.contains(plugin.name),
      );
    }
  }

  List<OchaPlugin> available;

  Future<void> setDeveloperMode(bool value) async {
    await _preferences?.setBool('ocha.developer', value);
    Engine.developerMode = value;
    await reloadPlugins();
  }

  Future<void> checkUpdates() async {
    await Engine.updates!.refresh();
    await reloadPlugins();
  }

  Future<void> reloadPlugins({String? installed}) async {
    available = await Engine.plugins();
    final keep = {for (final plugin in available) plugin.name};
    _enabled.retainAll(keep);
    _pluginScopes.removeWhere((key, _) => !keep.contains(key));
    if (installed != null && keep.contains(installed)) _enabled.add(installed);
    _save();
  }

  static const _key = 'ocha.ui.v1';
  static const all = '全部', favorites = '收藏', folders = '分组', ungrouped = '未分组';
  static const sections = [all, favorites, folders];
  bool _fromFolders = false;
  final _pluginScopes = <String, _PluginScope>{};
  final SharedPreferences? _preferences;
  List<OchaContainer> _containers = [];
  final List<String> _groups = [];
  String _scope = all;
  ShelfSort _sort = ShelfSort.recent;
  bool _listMode = false;
  Set<String> _enabled = {};
  ButtonPositions _positions = {};
  OchaAccentPreset accent = OchaAccentPreset.blue;
  TouchPreset touchPreset = TouchPreset.gamepad;
  double touchOpacity = .72;
  bool haptics = true;

  List<OchaContainer> get allContainers => List.unmodifiable(_containers);
  List<String> get groups => List.unmodifiable(_groups);
  List<String> get tabs => [...sections, ..._groups, ungrouped];
  bool get inGroup => !sections.contains(_scope);
  String get groupParent => _fromFolders ? folders : all;
  Iterable<OverlayKey> get touchButtons => touchPreset.buttons(_positions);
  String get scope => _scope;
  ShelfSort get sort => _sort;
  bool get listMode => _listMode;
  bool enabled(OchaPlugin p) => _enabled.contains(p.name);
  bool appliesToAll(OchaPlugin p) => !_pluginScopes.containsKey(p.name);
  bool includesNew(OchaPlugin p) => _pluginScopes[p.name]?.includeNew ?? true;
  bool includes(OchaPlugin p, String id) =>
      _pluginScopes[p.name]?.ids.contains(id) ?? true;
  bool enabledFor(OchaPlugin p, String id) => enabled(p) && includes(p, id);
  int scopeCount(OchaPlugin p) =>
      _pluginScopes[p.name]?.ids.length ?? _containers.length;

  Set<String> get _containerIds => {for (final item in _containers) item.id};

  void applyToAll(OchaPlugin plugin, bool all) {
    if (all) {
      _pluginScopes.remove(plugin.name);
    } else {
      _pluginScopes[plugin.name] = _PluginScope(_containerIds, includeNew: false);
    }
    _save();
  }

  void include(OchaPlugin plugin, String id, bool selected) {
    if (!containsId(id)) return;
    _setScopeMember(plugin, id, selected);
    _pluginScopes[plugin.name]?.includeNew = false;
    _save();
  }

  void _setScopeMember(OchaPlugin plugin, String id, bool selected) {
    if (includes(plugin, id) == selected) return;
    final scope = _pluginScopes[plugin.name] ??=
        _PluginScope(_containerIds, includeNew: true);
    selected ? scope.ids.add(id) : scope.ids.remove(id);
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
    final previousCover = current.coverPath;
    current
      ..name = name
      ..group = _groups.contains(draft.group) ? draft.group : null
      ..favorite = draft.favorite
      ..coverPath = draft.coverPath
      ..profile = ContainerProfile.fromJson(draft.profile.toJson());
    for (final plugin in available) {
      _setScopeMember(plugin, current.id, scope.contains(plugin));
    }
    _save();
    if (previousCover != current.coverPath) {
      unawaited(CoverFiles.discard(previousCover));
    }
  }

  // A private, non-persisting store lets the layout editor and preview use the
  // same controls as the global designer without writing to global settings.
  OchaStore forPreview(OchaContainer item, {Set<OchaPlugin>? scope}) {
    final profile = item.profile;
    return OchaStore(null, available)
      ..accent = accent
      ..haptics = profile.haptics ?? haptics
      .._enabled = {
        for (final plugin in scope ?? scopeOf(item.id))
          if (enabled(plugin)) plugin.name,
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
      ..positions = {..._positions};
  }

  bool containsId(String id) => _containers.any((item) => item.id == id);

  void saveControls() => _save();

  void _save() {
    _pluginScopes.removeWhere(
      (_, scope) => scope.includeNew && scope.ids.length == _containers.length,
    );
    _preferences?.setString(
      _key,
      jsonEncode({
        'items': _containers,
        'groups': _groups,
        'scope': _scope,
        'fromFolders': _fromFolders,
        'includeNew': [
          for (final entry in _pluginScopes.entries)
            if (entry.value.includeNew) entry.key,
        ],
        'pluginScopes': {
          for (final entry in _pluginScopes.entries)
            entry.key: entry.value.ids.toList(),
        },
        'sort': _sort.name,
        'list': _listMode,
        'accent': accent.name,
        'haptics': haptics,
        'preset': touchPreset.name,
        'opacity': touchOpacity,
        'positions': _positions,
        'plugins': _enabled.toList(),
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
      item.coverPath = old.coverPath;
      item.profile = old.profile;
      item.lastOpened = old.lastOpened;
      _containers.remove(old);
    } else {
      if (_groups.contains(_scope)) item.group = _scope;
      item.favorite = _scope == favorites;
      for (final scope in _pluginScopes.values) {
        if (scope.includeNew) scope.ids.add(item.id);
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
      unawaited(CoverFiles.discard(item.coverPath));
      return true;
    });
    for (final scope in _pluginScopes.values) {
      scope.ids.removeAll(ids);
    }
    _save();
  }

  void changeCover(OchaContainer item, String? path) {
    final previous = item.coverPath;
    if (previous == path) return;
    item.coverPath = path;
    _save();
    unawaited(CoverFiles.discard(previous));
  }

  void setPlugin(OchaPlugin plugin, bool value) {
    value ? _enabled.add(plugin.name) : _enabled.remove(plugin.name);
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
    _save();
  }

  void resetLayout() {
    _positions.remove(touchPreset.name);
    _save();
  }

  void moveTouchButton(OverlayKey button, double dx, double dy) {
    final layout = _positions[touchPreset.name];
    final point = layout?[button.id];
    // Preview stores can share the old map. Replace only the edited preset.
    _positions[touchPreset.name] = {
      ...?layout,
      button.id: [
        ((point?[0] ?? button.x) + dx).clamp(0.0, 1.0),
        ((point?[1] ?? button.y) + dy).clamp(0.0, 1.0),
      ],
    };
  }
}
