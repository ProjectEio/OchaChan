import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ocha_engine/core/models.dart';
import 'package:ocha_engine/core/store.dart';
import 'package:shared_preferences/shared_preferences.dart';

OchaContainer item(String id, String name) => OchaContainer(
  id: id,
  name: name,
  entry: 'script',
  bootTheme: BootSceneTheme.matchaWave,
  accentColor: Colors.blue,
);

void main() {
  test('Import details survive settings edits without storing the selected path', () {
    final game = OchaContainer.fromImport({
      'id': 'g-1',
      'title': 'Book',
      'entry': 'story.ink',
      'engine_id': 'ink',
      'engine': 'Ink',
      'playable': 'yes',
      'reason': '',
      'path': '/temporary/archive.zip',
    }, Colors.blue);
    final restored = OchaContainer.fromJson(jsonDecode(jsonEncode(game)));
    expect(restored.recognition, {'engine': 'Ink', 'engine_id': 'ink', 'playable': 'yes'});
    expect(restored.importStatus, 'Ink · 入口已验证');
    expect(restored.profile.direction, ScreenDirection.landscape);
    expect(restored.profile.ratio, ViewRatio.wide);
    expect(jsonEncode(restored), isNot(contains('/temporary/')));
    expect(item('g-2', 'Other').importStatus, '未识别引擎');
  });

  test('Unknown preferences leave unrelated settings and valid positions intact', () async {
    SharedPreferences.setMockInitialValues({
      'ocha.ui.v1': jsonEncode({
        'items': [item('g-1', 'Book')],
        'sort': 'obsolete',
        'accent': 'obsolete',
        'preset': 'minimal',
        'opacity': 10,
        'haptics': false,
        'positions': {
          'minimal': {'a': [-1, 2], 'b': ['x', 0]},
        },
      }),
    });
    final store = OchaStore(await SharedPreferences.getInstance());
    addTearDown(store.dispose);
    expect(store.sort, ShelfSort.recent);
    expect(store.allContainers.single.id, 'g-1');
    expect(store.haptics, isFalse);
    expect(store.touchPreset, TouchPreset.minimal);
    expect(store.touchOpacity, 1);
    final profile = ContainerProfile();
    store.captureLayout(profile);
    expect(profile.positions['minimal']!['a'], [0, 1]);
    expect(profile.positions['minimal']!.containsKey('b'), isFalse);
    expect(store.touchButtons.last.position(false), const Offset(.75, .86));
  });

  test('Shelf ties keep insertion order across sorts and search', () {
    final store = OchaStore();
    addTearDown(store.dispose);
    for (var i = 0; i < 48; ++i) {
      store.addContainer(item('g-$i', i.isEven ? 'Book' : 'BOOK'));
    }
    final added = store.allContainers;
    for (final sort in ShelfSort.values) {
      store.setSort(sort);
      expect(store.visibleItems(search: 'boOk'), added);
    }
  });

  test('Container exceptions and explicit plugin selections survive reload', () async {
    const plugin = OchaPlugin('ink', 'Ink', '', '1', PluginKind.engines, path: '');
    SharedPreferences.setMockInitialValues({});
    final prefs = await SharedPreferences.getInstance();
    final store = OchaStore(prefs, [plugin]);
    addTearDown(store.dispose);
    final first = item('g-1', 'First');
    store.addContainer(first);
    store.saveContainerSettings(first, {});
    expect(store.appliesToAll(plugin), isFalse);
    expect(store.includesNew(plugin), isTrue);
    store.addContainer(item('g-2', 'Second'));
    expect(store.scopeOf('g-2'), {plugin});
    store.saveContainerSettings(first, {plugin});
    expect(store.appliesToAll(plugin), isTrue);
    store.applyToAll(plugin, false);
    store.include(plugin, 'g-2', false);
    const updated = OchaPlugin('ink', 'Ink 2', '', '2', PluginKind.engines, path: '');
    final restored = OchaStore(prefs, [updated]);
    addTearDown(restored.dispose);
    restored.addContainer(item('g-3', 'Third'));
    expect(restored.includesNew(updated), isFalse);
    expect(restored.enabledFor(updated, 'g-1'), isTrue);
    expect(restored.scopeCount(updated), 1);
    expect(restored.scopeOf('g-3'), isEmpty);
    restored.applyToAll(updated, true);
    expect(restored.scopeCount(updated), 3);
    expect(restored.includesNew(updated), isTrue);
  });

  test(
    'Restore scopes, remove missing IDs and keep preview positions local',
    () async {
      const plugin = OchaPlugin(
        'ink',
        'Ink',
        '',
        '',
        PluginKind.engines,
        path: '',
      );
      SharedPreferences.setMockInitialValues({
        'ocha.ui.v1': jsonEncode({
          'items': [item('g-1', 'First'), item('g-2', 'Second')],
          'plugins': ['ink'],
          'pluginScopes': {
            'ink': ['g-1', 'g-9'],
          },
          'includeNew': ['ink'],
          'preset': 'novel',
          'positions': {
            'novel': {
              'auto': [.3, .6],
            },
          },
        }),
      });
      final store = OchaStore(await SharedPreferences.getInstance(), [plugin]);
      addTearDown(store.dispose);
      expect(store.scopeCount(plugin), 1);
      expect(store.enabledFor(plugin, 'g-1'), isTrue);
      expect(store.enabledFor(plugin, 'g-2'), isFalse);
      store.addContainer(item('g-3', 'Third'));
      expect(store.enabledFor(plugin, 'g-3'), isTrue);
      final preview = store.forPreview(store.allContainers.first);
      addTearDown(preview.dispose);
      expect(preview.touchButtons.first.x, .3);
      final button = preview.touchButtons.first;
      preview.moveTouchButton(button, .2, .2);
      preview.moveTouchButton(button, .2, .2);
      expect(preview.touchButtons.first.x, closeTo(.7, 1e-9));
      expect(preview.touchButtons.first.y, 1);
      preview.applyTouchPreset(TouchPreset.desktop);
      preview.applyTouchPreset(TouchPreset.novel);
      expect(preview.touchButtons.first.x, closeTo(.7, 1e-9));
      preview.resetLayout();
      expect(preview.touchButtons.first.x, .04);
      expect(store.touchButtons.first.x, .3);
    },
  );
}
