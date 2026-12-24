import 'dart:async';
import 'dart:collection';
import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'background.dart';
import 'cover_api.dart';
import 'engine.dart';
import 'manifest.dart';
import 'models.dart';
import 'theme.dart';

// Keep only the containers that differ from the policy for future imports.
class _PluginScope {
  _PluginScope.only(this.exceptions) : includeNew = false;
  _PluginScope.except(this.exceptions) : includeNew = true;

  final Set<String> exceptions;
  final bool includeNew;

  bool includes(String id) => includeNew != exceptions.contains(id);

  void set(String id, bool selected) {
    if (selected == includeNew) {
      exceptions.remove(id);
    } else {
      exceptions.add(id);
    }
  }

  Iterable<String> selected(Iterable<OchaContainer> items) =>
      includeNew ? items.map((item) => item.id).where(includes) : exceptions;
}

class OchaStore extends ChangeNotifier {
  OchaStore(
    this.engine, {
    SharedPreferences? preferences,
    this.available = const [],
    Future<CoverArt?> Function(OchaContainer, Uri?)? loadCover,
  }) : _preferences = preferences,
       _loadCover = loadCover ?? engine.covers.automatic {
    final savedMirror = _preferences?.getString('ocha.mirror');
    engine.updates.preferredMirror =
        (savedMirror == null || savedMirror.isEmpty) ? null : savedMirror;
    final saved = _preferences?.getString(_key);
    if (saved == null) return;
    try {
      if (jsonDecode(saved) case final Map<String, dynamic> state) {
        _restore(state);
      }
    } on FormatException {
      debugPrint('无法解析本地偏好设置');
    }
  }

  void _restore(Map<String, dynamic> state) {
    if (state['groups'] case final List groups) {
      _groups.addAll(groups.whereType<String>());
    }
    final ids = <String>{};
    if (state['items'] case final List items) {
      final groups = _groups.toSet();
      for (final item in items.whereType<Map<String, dynamic>>()) {
        try {
          final container = OchaContainer.fromJson(item);
          if (!ids.add(container.id)) continue;
          if (!groups.contains(container.group)) container.group = null;
          _containers.add(container);
        } on FormatException {
          // A damaged entry must not hide the other games or reset their settings.
          continue;
        }
      }
    }
    if (state['scope'] case final String saved when tabs.contains(saved)) {
      if (state['fromFolders'] == true) _section = folders;
      _select(saved);
    }
    _sort = ShelfSort.values.named(state['sort']) ?? _sort;
    _listMode = state['list'] == true;
    if (state['haptics'] case final bool enabled) haptics = enabled;
    _restorePluginConfig(state);
    _restorePlugins(state, ids);
    coverApi = CoverApi.values.named(state['coverApi']) ?? coverApi;
    if (state['customCoverUrl'] case final String url) customCoverUrl = url;
    if (state['backgroundPath'] case final String path when path.isNotEmpty) {
      backgroundPath = path;
      backgroundType = switch (state['backgroundType']) {
        'video' => OchaBackgroundType.video,
        _ => OchaBackgroundType.image,
      };
    }
    if (state['backgroundOpacity'] case final num opacity
        when opacity.isFinite) {
      backgroundOpacity = opacity.toDouble().clamp(.08, .9);
    }
    _accent.value = OchaAccentPreset.values.named(state['accent']) ?? accent;
    globalPreset =
        GlobalPreset.values.named(state['globalPreset']) ?? globalPreset;
    touchLayout = PresetLayout.fromJson(
      TouchPreset.values.named(state['preset']) ?? touchLayout.preset,
      state['positions'],
    );
    if (state['opacity'] case final num opacity when opacity.isFinite) {
      setTouchOpacity(opacity.toDouble());
    }
  }

  void _restorePluginConfig(Map<String, dynamic> state) {
    if (state['globalPluginConfig'] case final Map config) {
      for (final entry in config.entries) {
        if (entry.key is! String || entry.value is! Map) continue;
        final values = <int, int>{};
        for (final item in (entry.value as Map).entries) {
          final id = int.tryParse(item.key.toString());
          if (id != null && id > 0 && item.value is int) {
            values[id] = item.value as int;
          }
        }
        if (values.isNotEmpty)
          _globalPluginConfig[entry.key as String] = values;
      }
    }
  }

  void _restorePlugins(Map<String, dynamic> state, Set<String> containers) {
    // Offline and developer-mode filtering can temporarily hide installed plugins.
    // Their preferences never grant permission to load a module.
    final scopes = state['pluginScopes'];
    if (scopes is! Map || scopes.isEmpty) return;
    final automatic = state['includeNew'];
    final include = automatic is List ? automatic.toSet() : const <String>{};
    for (final MapEntry(key: name, value: ids) in scopes.entries) {
      if (name is! String || !validPluginId(name) || ids is! List) continue;
      final selected = ids
          .whereType<String>()
          .where(containers.contains)
          .toSet();
      if (!include.contains(name)) {
        _pluginScopes[name] = _PluginScope.only(selected);
      } else {
        _pluginScopes[name] = _PluginScope.except(
          containers.difference(selected),
        );
      }
    }
  }

  List<OchaPlugin> available;

  Future<void> setDeveloperMode(bool value) async {
    if (engine.developerMode == value) return;
    await _preferences?.setBool('ocha.developer', value);
    engine.developerMode = value;
    await reloadPlugins();
  }

  Future<void> setMirror(String? id) async {
    final normalized = (id == null || id.isEmpty) ? null : id;
    if (engine.updates.preferredMirror == normalized) return;
    if (normalized == null) {
      await _preferences?.remove('ocha.mirror');
    } else {
      await _preferences?.setString('ocha.mirror', normalized);
    }
    engine.updates.preferredMirror = normalized;
    notifyListeners();
  }

  Future<void> checkUpdates() async {
    final updates = engine.updates;
    final previous = updates.revoked;
    await updates.refresh();
    if (!setEquals(previous, updates.revoked)) return reloadPlugins();
    notifyListeners();
  }

  Future<void> reloadPlugins() async {
    available = await engine.plugins();
    notifyListeners();
  }

  Future<void> uninstallPlugin(String id) async {
    await engine.remove(id);
    available = available.where((plugin) => plugin.id != id).toList();
    _pluginScopes.remove(id);
    _save();
  }

  Future<void> moveEngine(String id, int delta) async {
    available = await engine.moveEngine(id, delta);
    notifyListeners();
  }

  static const _key = 'ocha.ui.v1';
  static const all = '全部', folders = '分组', ungrouped = '未分组';
  static const sections = [all, folders];
  final _pluginScopes = <String, _PluginScope>{};
  final _globalPluginConfig = <String, Map<int, int>>{};
  final Engine engine;
  final SharedPreferences? _preferences;
  final List<OchaContainer> _containers = [];
  final List<String> _groups = [];
  String _section = all;
  String? _group;
  ShelfSort _sort = ShelfSort.recent;
  bool _listMode = false;
  final _accent = ValueNotifier(OchaAccentPreset.blue);
  ValueListenable<OchaAccentPreset> get accentChanges => _accent;
  OchaAccentPreset get accent => _accent.value;
  PresetLayout touchLayout = const PresetLayout();
  double touchOpacity = .72;
  bool haptics = true;
  GlobalPreset globalPreset = GlobalPreset.touch;
  String? backgroundPath;
  OchaBackgroundType? backgroundType;
  double backgroundOpacity = .34;

  Map<int, int> globalPluginConfig(String pluginId) =>
      Map.unmodifiable(_globalPluginConfig[pluginId] ?? const {});

  Map<int, int> containerPluginConfig(OchaContainer item, String pluginId) =>
      Map.unmodifiable(
        item.profile.pluginConfig[pluginId]?.map(
              (key, value) => MapEntry(int.parse(key), value),
            ) ??
            const {},
      );

  void setGlobalPluginConfig(String pluginId, int id, int value) {
    (_globalPluginConfig[pluginId] ??= {})[id] = value;
    _save();
  }

  void clearGlobalPluginConfig(String pluginId) {
    if (_globalPluginConfig.remove(pluginId) == null) return;
    _save();
  }

  void setContainerPluginConfig(
    OchaContainer item,
    String pluginId,
    int id,
    int value,
  ) {
    final values = item.profile.pluginConfig.putIfAbsent(pluginId, () => {});
    values['$id'] = value;
    _save();
  }

  void setGlobalPreset(GlobalPreset preset, {bool applyToExisting = false}) {
    if (globalPreset == preset && !applyToExisting) return;
    globalPreset = preset;
    if (applyToExisting) {
      for (final item in _containers) {
        final old = item.profile;
        final next = preset.create()..recordHistory = old.recordHistory;
        next.pluginConfig.addAll(old.pluginConfig);
        item.profile = next;
      }
    }
    _save();
  }

  void setBackground(String? path, OchaBackgroundType? type) {
    backgroundPath = path;
    backgroundType = path == null ? null : type;
    _save();
  }

  void setBackgroundOpacity(double value) {
    final next = value.clamp(.08, .9).toDouble();
    if (backgroundOpacity == next) return;
    backgroundOpacity = next;
    _save();
  }

  CoverApi coverApi = CoverApi.portrait;
  String customCoverUrl = '';
  Uri? get coverEndpoint => coverApi.endpoint(customCoverUrl);
  final Future<CoverArt?> Function(OchaContainer, Uri?) _loadCover;
  final _pendingCovers = <OchaContainer>{};

  void setCoverApi(CoverApi api, {String? url}) {
    if (api == CoverApi.custom) {
      final endpoint = parseCoverUrl((url ?? customCoverUrl).trim());
      if (endpoint == null) throw const FormatException('请填写有效的 HTTPS 图片地址');
      customCoverUrl = endpoint.toString();
    }
    coverApi = api;
    _save();
  }

  List<OchaContainer> get allContainers => UnmodifiableListView(_containers);
  List<String> get groups => UnmodifiableListView(_groups);
  List<String> get tabs => [...sections, ..._groups, ungrouped];
  bool get inGroup => _group != null;
  String get groupParent => _section;
  String get scope => _group ?? _section;
  ShelfSort get sort => _sort;
  bool get listMode => _listMode;
  bool appliesToAll(OchaPlugin p) {
    final scope = _pluginScopes[p.id];
    return scope != null && scope.includeNew && scope.exceptions.isEmpty;
  }

  bool includesNew(OchaPlugin p) => _pluginScopes[p.id]?.includeNew ?? false;
  bool includes(OchaPlugin p, String id) =>
      _pluginScopes[p.id]?.includes(id) ?? false;
  int scopeCount(OchaPlugin p) {
    final scope = _pluginScopes[p.id];
    if (scope == null) return 0;
    final count = scope.exceptions.length;
    return scope.includeNew ? _containers.length - count : count;
  }

  Set<String> get _containerIds => {for (final item in _containers) item.id};

  void applyToAll(OchaPlugin plugin, bool all) {
    if (appliesToAll(plugin) == all) return;
    if (all) {
      _pluginScopes[plugin.id] = _PluginScope.except({});
    } else {
      _pluginScopes[plugin.id] = _PluginScope.only(_containerIds);
    }
    _save();
  }

  bool _selectSingleEngine(String id, String keepEngineId) {
    var changed = false;
    for (final other in available) {
      if (other.kind != PluginKind.engines || other.id == keepEngineId)
        continue;
      if (!includes(other, id)) continue;
      _pluginScopes[other.id]?.set(id, false);
      changed = true;
    }
    return changed;
  }

  void include(OchaPlugin plugin, String id, bool selected) {
    if (!containsId(id)) return;
    final clearedOther =
        selected &&
        plugin.kind == PluginKind.engines &&
        _selectSingleEngine(id, plugin.id);
    if (includes(plugin, id) == selected) {
      if (clearedOther) _save();
      return;
    }
    final scope = _pluginScopes[plugin.id] ??= _PluginScope.only({});
    scope.set(id, selected);
    _save();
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
    if (group != null && !_groups.contains(group)) {
      final error = validateGroup(group);
      if (error != null) throw ArgumentError(error);
      _groups.add(group);
    }
    final previousCover = current.chosenCover;
    current
      ..name = name
      ..group = group
      ..chosenCover = draft.chosenCover
      ..profile = draft.profile;
    final selectedEngines = scope
        .where((p) => p.kind == PluginKind.engines)
        .toList();
    if (selectedEngines.length > 1) {
      throw ArgumentError('一个容器只能启用一个引擎插件');
    }
    for (final plugin in available) {
      final selected = scope.contains(plugin);
      if (includes(plugin, current.id) == selected) continue;
      final policy = _pluginScopes[plugin.id] ??= _PluginScope.only({});
      policy.set(current.id, selected);
    }
    _save();
    if (previousCover != current.chosenCover) {
      unawaited(engine.covers.discard(previousCover?.path));
      if (current.needsCover) unawaited(fillCover(current));
    }
  }

  double presetOpacity(ContainerProfile profile) =>
      profile.layout == null ? touchOpacity : profile.opacity;

  bool containsId(String id) => _containers.any((item) => item.id == id);

  void saveControls() => _save();

  void _save() {
    _pluginScopes.removeWhere(
      (_, scope) => !scope.includeNew && scope.exceptions.isEmpty,
    );
    _preferences?.setString(
      _key,
      jsonEncode({
        'items': _containers,
        if (_groups.isNotEmpty) 'groups': _groups,
        'scope': scope,
        if (inGroup && _section == folders) 'fromFolders': true,
        if (_pluginScopes.isNotEmpty) ...{
          'includeNew': [
            for (final entry in _pluginScopes.entries)
              if (entry.value.includeNew) entry.key,
          ],
          'pluginScopes': {
            for (final entry in _pluginScopes.entries)
              entry.key: entry.value.selected(_containers).toList(),
          },
        },
        if (_globalPluginConfig.isNotEmpty)
          'globalPluginConfig': {
            for (final entry in _globalPluginConfig.entries)
              entry.key: {
                for (final value in entry.value.entries)
                  '${value.key}': value.value,
              },
          },
        'sort': _sort.name,
        'list': _listMode,
        'accent': accent.name,
        'coverApi': coverApi.name,
        'customCoverUrl': customCoverUrl,
        'haptics': haptics,
        'globalPreset': globalPreset.name,
        if (backgroundPath case final path?) ...{
          'backgroundPath': path,
          'backgroundType':
              backgroundType?.name ?? OchaBackgroundType.image.name,
        },
        'backgroundOpacity': backgroundOpacity,
        ...touchLayout.toJson(),
        'opacity': touchOpacity,
      }),
    );
    notifyListeners();
  }

  List<OchaContainer> visibleItems({String? search}) {
    final query = search?.trim().toLowerCase();
    final items = _containers.where((item) {
      if (query != null) return item.name.toLowerCase().contains(query);
      return switch (scope) {
        all || folders => true,
        ungrouped => item.group == null,
        _ => item.group == _group,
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

  void _select(String target) {
    if (sections.contains(target)) {
      _section = target;
      _group = null;
      return;
    }
    _group = target;
  }

  void showGroup(String group) {
    if (scope == group || !tabs.contains(group)) return;
    _select(group);
    _save();
  }

  void setSort(ShelfSort value) {
    if (_sort == value) return;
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
    final index = _containers.indexWhere((c) => c.id == item.id);
    if (index >= 0) {
      final old = _containers.removeAt(index);
      item.group = old.group;
      item.chosenCover ??= old.chosenCover;
      item.automaticCover ??= old.automaticCover;
      if (item.chosenCover != old.chosenCover) {
        unawaited(engine.covers.discard(old.chosenCover?.path));
      }
      if (item.automaticCover?.path != old.automaticCover?.path) {
        unawaited(engine.covers.discard(old.automaticCover?.path));
      }
      item.profile = old.profile;
      item.lastOpened = old.lastOpened;
    } else {
      if (_group != null && _group != ungrouped) item.group = _group;
      final pristine = ContainerProfile().toJson();
      if (jsonEncode(item.profile.toJson()) == jsonEncode(pristine)) {
        item.profile = ContainerProfile.fromJson(
          globalPreset.create().toJson(),
        );
      }
    }
    _containers.insert(0, item);
    if (index < 0) {
      final matched = item.recognition['engine_id'];
      if (matched != null &&
          available.any(
            (p) => p.kind == PluginKind.engines && p.id == matched,
          )) {
        _selectSingleEngine(item.id, matched);
        final policy = _pluginScopes[matched] ??= _PluginScope.only({});
        policy.set(item.id, true);
      }
    }
    if (index >= 0 || scope == folders) _select(all);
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
    if (value == original) return _groups.contains(original);
    if (original == null) {
      _groups.add(value);
    } else {
      final index = _groups.indexOf(original);
      if (index < 0) return false;
      _groups[index] = value;
      for (final c in _containers) {
        if (c.group == original) c.group = value;
      }
      if (_group == original) _group = value;
    }
    _save();
    return true;
  }

  void deleteGroup(String group) {
    if (!_groups.remove(group)) return;
    for (final c in _containers) {
      if (c.group == group) c.group = null;
    }
    if (_group == group) _group = ungrouped;
    _save();
  }

  void moveItems(Set<String> ids, String target) {
    if (target != ungrouped && !_groups.contains(target)) return;
    final group = target == ungrouped ? null : target;
    var changed = scope != target;
    for (final item in _containers) {
      if (item.group == group || !ids.contains(item.id)) continue;
      item.group = group;
      changed = true;
    }
    if (!changed) return;
    _select(target);
    _save();
  }

  void removeItems(Set<String> ids) {
    final count = _containers.length;
    _containers.removeWhere((item) {
      if (!ids.contains(item.id)) return false;
      unawaited(engine.discard(item.id));
      unawaited(engine.covers.discard(item.chosenCover?.path));
      unawaited(engine.covers.discard(item.automaticCover?.path));
      return true;
    });
    if (count == _containers.length) return;
    for (final scope in _pluginScopes.values) {
      scope.exceptions.removeAll(ids);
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
        await engine.covers.discard(cover.path);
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
    unawaited(engine.covers.discard(previous));
  }

  @override
  void dispose() {
    _pendingCovers.clear();
    _accent.dispose();
    super.dispose();
  }

  void setAccent(OchaAccentPreset value) {
    if (accent == value) return;
    _accent.value = value;
    _save();
  }

  void setHaptics(bool value) {
    if (haptics == value) return;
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
}
