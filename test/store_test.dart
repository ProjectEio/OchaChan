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
  test(
    'Unknown display settings cannot reset other preferences or mappings',
    () async {
      final container = item('g-1', 'Demo');
      final saved = container.toJson()
        ..['profile'] = {
          'pointer': 'trackpad',
          'pointerSpeed': 8,
          'inputMode': 'unknown',
          'opacity': 'broken',
          'positions': {
            'desktop': {
              'key': [.3, .4],
              'bad': [null, 1],
            },
          },
        };
      SharedPreferences.setMockInitialValues({
        'ocha.ui.v1': jsonEncode({
          'items': [saved],
          'sort': 'missing',
          'list': true,
          'haptics': false,
          'accent': 'invalid',
          'preset': 'novel',
        }),
      });
      final store = OchaStore(await SharedPreferences.getInstance());
      addTearDown(store.dispose);
      expect(store.haptics, isFalse);
      expect(store.touchPreset, TouchPreset.novel);
      final profile = store.allContainers.single.profile;
      expect(profile.pointer, SurfaceMode.trackpad);
      expect(profile.pointerSpeed, 2.5);
      expect(profile.inputMode, InputMode.direct);
      expect(profile.positions['desktop'], {
        'key': [.3, .4],
      });
    },
  );

  test('A missing catalog does not reset plugin permissions', () async {
    const ink = OchaPlugin('ink', 'Ink', '', '1', PluginKind.engines, path: '');
    SharedPreferences.setMockInitialValues({});
    final prefs = await SharedPreferences.getInstance();
    final live = OchaStore(prefs, [ink]);
    addTearDown(live.dispose);
    live.addContainer(item('g-1', 'First'));
    live.addContainer(item('g-2', 'Second'));
    live.include(ink, 'g-1', false);

    final offline = OchaStore(prefs);
    addTearDown(offline.dispose);
    expect(offline.available, isEmpty);
    offline.toggleView();

    final online = OchaStore(prefs, [ink]);
    addTearDown(online.dispose);
    expect(online.enabledFor(ink, 'g-1'), isFalse);
    expect(online.enabledFor(ink, 'g-2'), isTrue);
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
      expect(preview.touchButtons.first.xFrac, .3);
      preview.moveTouchButton('auto', .7, .8);
      expect(store.touchButtons.first.xFrac, .3);
    },
  );
}
