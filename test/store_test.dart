import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ocha_engine/core/models.dart';
import 'package:ocha_engine/core/store.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'support/test_engine.dart';

OchaContainer item(String id, String name) => OchaContainer(
  id: id,
  name: name,
  entry: 'script',
  bootTheme: BootSceneTheme.matchaWave,
  accentColor: Colors.blue,
);

void main() {
  test(
    'Only changed preferences notify and unset overrides are omitted',
    () async {
      SharedPreferences.setMockInitialValues({});
      final prefs = await SharedPreferences.getInstance();
      final store = OchaStore(TestEngine(), preferences: prefs);
      addTearDown(store.dispose);
      var changes = 0;
      store.addListener(() => changes++);
      store.setSort(store.sort);
      store.setHaptics(store.haptics);
      expect(store.touchLayout.reset(), same(store.touchLayout));
      expect(changes, 0);
      store.addContainer(item('g-1', 'Book'));
      expect(changes, 1);
      final state = jsonDecode(prefs.getString('ocha.ui.v1')!) as Map;
      expect(state.keys, isNot(contains('pluginScopes')));
      final saved = state['items'].single as Map;
      expect(saved.keys, isNot(contains('coverPath')));
      expect((saved['profile'] as Map).keys, isNot(contains('haptics')));
      final restored = OchaStore(TestEngine(), preferences: prefs);
      addTearDown(restored.dispose);
      final book = restored.allContainers.single;
      expect(book.favorite, isFalse);
      expect(book.profile.haptics, isNull);
      expect(book.profile.bindings, isEmpty);
    },
  );

  test(
    'Import details survive settings edits without storing the selected path',
    () {
      final game = OchaContainer.fromImport({
        'id': 'g-1',
        'title': 'Book',
        'entry': 'story.ink',
        'engine_id': 'ink',
        'engine': 'Ink',
        'playable': 'yes',
        'runtime': 'WebView',
        'reason': '',
        'path': '/temporary/archive.zip',
      }, Colors.blue);
      final saved = jsonDecode(jsonEncode(game));
      saved['recognition']['path'] = '/temporary/old-entry';
      final restored = OchaContainer.fromJson(saved);
      expect(restored.recognition, {
        'engine': 'Ink',
        'engine_id': 'ink',
        'playable': 'yes',
      });
      expect(restored.importStatus, 'Ink · 入口已验证');
      expect(restored.profile.direction, ScreenDirection.landscape);
      expect(restored.profile.ratio, ViewRatio.wide);
      expect(jsonEncode(restored), isNot(contains('/temporary/')));
      expect(item('g-2', 'Other').importStatus, '未识别引擎');
    },
  );

  test(
    'Broken and repeated records do not reset the rest of the shelf',
    () async {
      SharedPreferences.setMockInitialValues({
        'ocha.ui.v1': jsonEncode({
          'items': [
            item('g-1', 'One'),
            {'id': 'g-2', 'name': 'Broken', 'entry': 42, 'color': 0},
            item('g-1', 'Old copy'),
            {...item('g-3', 'Three').toJson(), 'group': 42, 'favorite': true},
          ],
          'sort': ShelfSort.name.name,
          'haptics': false,
          'plugins': ['ink'],
        }),
      });
      final store = OchaStore(
        TestEngine(),
        preferences: await SharedPreferences.getInstance(),
      );
      addTearDown(store.dispose);
      expect(store.allContainers.map((item) => item.name), ['One', 'Three']);
      expect(store.allContainers.last.group, isNull);
      expect(store.allContainers.last.favorite, isTrue);
      expect(store.sort, ShelfSort.name);
      expect(store.haptics, isFalse);
    },
  );

  test(
    'Unknown preferences leave unrelated settings and valid positions intact',
    () async {
      SharedPreferences.setMockInitialValues({
        'ocha.ui.v1': jsonEncode({
          'items': [item('g-1', 'Book')],
          'sort': 'obsolete',
          'accent': 'obsolete',
          'preset': 'minimal',
          'opacity': 10,
          'haptics': false,
          'positions': {
            'minimal': {
              'a': [-1, 2],
              'b': ['x', 0],
              'deleted': [0.1, 0.1],
            },
            'novel': {
              'menu': [0.96, 0.8],
            },
          },
        }),
      });
      final store = OchaStore(
        TestEngine(),
        preferences: await SharedPreferences.getInstance(),
      );
      addTearDown(store.dispose);
      expect(store.sort, ShelfSort.recent);
      expect(store.allContainers.single.id, 'g-1');
      expect(store.haptics, isFalse);
      expect(store.touchLayout.preset, TouchPreset.minimal);
      expect(store.touchOpacity, 1);
      expect(store.touchLayout.toJson()['positions'], {
        'minimal': {
          'a': [0, 1],
        },
      });
      expect(
        identical(
          store.touchLayout.buttons.last,
          store.touchLayout.buttons.last,
        ),
        isTrue,
      );
      expect(
        store.touchLayout.buttons.last.position(false),
        const Offset(.75, .86),
      );
    },
  );

  test(
    'Preset layouts store only changed positions and preserve snapshots',
    () {
      const layout = PresetLayout(TouchPreset.minimal);
      final button = layout.buttons.last;
      expect(layout.move(button.id, 0, 0), same(layout));
      expect(layout.reset(), same(layout));
      expect(layout.select(layout.preset), same(layout));
      final moved = layout.move(button.id, .125, 0);
      expect(moved.buttons.last.x, .875);
      expect(moved.buttons.first, same(layout.buttons.first));
      expect(layout.buttons.last, same(button));
      final saved = moved.select(TouchPreset.novel).move('auto', .2, 0);
      final restored = ContainerProfile.fromJson(jsonDecode(jsonEncode(saved)))
          .layout!;
      expect(restored.preset, TouchPreset.novel);
      expect(restored.buttons.first.x, closeTo(.24, 1e-12));
      final other = restored.reset().select(TouchPreset.minimal);
      expect(other.toJson(), moved.toJson());
      expect(other.move(button.id, -.125, 0).toJson(), {'preset': 'minimal'});
      expect(saved.buttons.first.x, closeTo(.24, 1e-12));
    },
  );

  test(
    'Inherited layouts ignore stale positions and resolve global opacity',
    () {
      final store = OchaStore(TestEngine())..touchOpacity = .85;
      addTearDown(store.dispose);
      final profile = ContainerProfile.fromJson({
        'positions': {
          'minimal': {
            'b': [.2, .4],
          },
        },
        'opacity': .6,
      });
      expect(profile.layout, isNull);
      expect(profile.toJson(), isNot(contains('positions')));
      expect(store.presetOpacity(profile), .85);
      profile.layout = store.touchLayout;
      expect(store.presetOpacity(profile), .6);
      final clean = PresetLayout.fromJson(TouchPreset.minimal, {
        'unknown': {
          'b': [0, 0],
        },
        'minimal': {
          'b': [.75, .86],
          'a': [double.nan, 0],
          'stale': [.1, .3],
        },
      });
      expect(clean.toJson(), {'preset': 'minimal'});
    },
  );

  test('Unchanged shelf and plugin actions do not notify or save', () {
    const plugin = OchaPlugin(
      'ink',
      'Ink',
      '',
      '',
      PluginKind.engines,
      path: '',
    );
    final store = OchaStore(TestEngine(), available: [plugin])
      ..saveGroup('Books')
      ..showGroup('Books')
      ..addContainer(item('g-1', 'Book'));
    addTearDown(store.dispose);
    var changes = 0;
    store.addListener(() => changes++);
    store.showGroup('Books');
    expect(store.saveGroup('Books', original: 'Books'), isTrue);
    store.moveItems({'g-1'}, 'Books');
    store.favoriteItems({'g-1'}, false);
    store.removeItems({'missing'});
    store.applyToAll(plugin, false);
    store.include(plugin, 'g-1', false);
    expect(changes, 0);
    store.favoriteItems({'g-1'}, true);
    store.include(plugin, 'g-1', true);
    store.include(plugin, 'g-1', true);
    expect(changes, 2);
    expect(store.scopeCount(plugin), 1);
    expect(store.includesNew(plugin), isFalse);
  });

  test('All plugins default off per container and import binds only its recognized engine', () {
    const ink = OchaPlugin('ink', 'Ink', '', '', PluginKind.engines, path: '');
    const webgal = OchaPlugin('webgal', 'WebGAL', '', '', PluginKind.engines, path: '');
    const helper = OchaPlugin('helper', 'Helper', '', '', PluginKind.plugins, path: '');
    final store = OchaStore(TestEngine(), available: [ink, webgal, helper]);
    addTearDown(store.dispose);

    // Unrecognized container has ALL plugins off by default.
    final unknown = item('g-2', 'Unknown');
    store.addContainer(unknown);
    expect(store.scopeOf('g-2'), isEmpty);

    // Importing a container with a recognized engine enables ONLY that engine;
    // feature plugins remain off until explicitly enabled for that container.
    final game = OchaContainer.fromImport({
      'id': 'g-1',
      'title': 'Demo',
      'entry': 'index.html',
      'engine_id': 'webgal',
      'engine': 'WebGAL',
    }, const Color(0xFF336699));
    store.addContainer(game);
    expect(store.scopeOf('g-1'), {webgal});
    expect(store.includes(helper, 'g-1'), isFalse);

    // Manually switching engine via include() replaces the previous engine.
    store.include(ink, 'g-1', true);
    expect(store.includes(ink, 'g-1'), isTrue);
    expect(store.includes(webgal, 'g-1'), isFalse);
    expect(store.includes(helper, 'g-1'), isFalse);

    // Feature plugins toggle independently per container.
    store.include(helper, 'g-1', true);
    expect(store.scopeOf('g-1'), {ink, helper});
    expect(store.scopeOf('g-2'), isEmpty);

    // saveContainerSettings strictly rejects multiple engines without silent fallback.
    expect(
      () => store.saveContainerSettings(game, {ink, webgal, helper}),
      throwsArgumentError,
    );
  });

  test(
    'Explicit opt-in selections survive reload and keep new containers off',
    () async {
      const plugin = OchaPlugin(
        'ink',
        'Ink',
        '',
        '',
        PluginKind.engines,
        path: '',
      );
      SharedPreferences.setMockInitialValues({});
      final prefs = await SharedPreferences.getInstance();
      OchaStore open() {
        final store = OchaStore(
          TestEngine(),
          preferences: prefs,
          available: [plugin],
        );
        addTearDown(store.dispose);
        return store;
      }

      final first = item('g-1', 'One');
      final store = open()
        ..addContainer(first)
        ..addContainer(item('g-2', 'Two'));
      expect(store.scopeCount(plugin), 0);
      store.include(plugin, 'g-2', true);
      expect(store.scopeCount(plugin), 1);
      final saved = jsonDecode(prefs.getString('ocha.ui.v1')!);
      expect(saved['pluginScopes'], {
        'ink': ['g-2'],
      });
      expect(saved['includeNew'], isEmpty);
      final restored = open()..addContainer(item('g-3', 'Three'));
      expect(restored.scopeCount(plugin), 1);
      expect(restored.includes(plugin, 'g-1'), isFalse);
      expect(restored.includes(plugin, 'g-2'), isTrue);
      expect(restored.includes(plugin, 'g-3'), isFalse);
      expect(restored.includesNew(plugin), isFalse);
    },
  );

  test(
    'Group navigation restores its parent across rename, removal and restart',
    () async {
      SharedPreferences.setMockInitialValues({});
      final prefs = await SharedPreferences.getInstance();
      final store = OchaStore(TestEngine(), preferences: prefs)
        ..saveGroup('Books')
        ..showGroup(OchaStore.folders)
        ..showGroup('Books')
        ..saveGroup('Reading', original: 'Books');
      addTearDown(store.dispose);
      final restored = OchaStore(TestEngine(), preferences: prefs);
      addTearDown(restored.dispose);
      expect(restored.scope, 'Reading');
      expect(restored.groupParent, OchaStore.folders);
      restored.deleteGroup('Reading');
      expect(restored.scope, OchaStore.ungrouped);
      expect(restored.groupParent, OchaStore.folders);
      restored.showGroup(OchaStore.favorites);
      restored.showGroup(OchaStore.ungrouped);
      expect(restored.groupParent, OchaStore.all);
    },
  );

  test(
    'Unknown display settings cannot reset other preferences or mappings',
    () async {
      final container = item('g-1', 'Demo');
      final saved = container.toJson()
        ..['profile'] = {
          'pointer': 'trackpad',
          'pointerSpeed': 8,
          'inputMode': 'unknown',
          'preset': 'desktop',
          'opacity': 'broken',
          'positions': {
            'desktop': {
              'key_Tab': [.3, .4],
              'key_Space': [null, 1],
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
      final store = OchaStore(
        TestEngine(),
        preferences: await SharedPreferences.getInstance(),
      );
      addTearDown(store.dispose);
      expect(store.haptics, isFalse);
      expect(store.touchLayout.preset, TouchPreset.novel);
      final profile = store.allContainers.single.profile;
      expect(profile.pointer, SurfaceMode.trackpad);
      expect(profile.pointerSpeed, 2.5);
      expect(profile.inputMode, InputMode.direct);
      expect(profile.layout!.toJson()['positions'], {
        'desktop': {
          'key_Tab': [.3, .4],
        },
      });
    },
  );

  test('A missing catalog does not reset plugin permissions', () async {
    const ink = OchaPlugin('ink', 'Ink', '', '1', PluginKind.engines, path: '');
    SharedPreferences.setMockInitialValues({});
    final prefs = await SharedPreferences.getInstance();
    final live = OchaStore(TestEngine(), preferences: prefs, available: [ink]);
    addTearDown(live.dispose);
    live.addContainer(item('g-1', 'First'));
    live.addContainer(item('g-2', 'Second'));
    live.include(ink, 'g-2', true);

    final offline = OchaStore(TestEngine(), preferences: prefs);
    addTearDown(offline.dispose);
    expect(offline.available, isEmpty);
    offline.toggleView();

    final online = OchaStore(
      TestEngine(),
      preferences: prefs,
      available: [ink],
    );
    addTearDown(online.dispose);
    expect(online.enabledFor(ink, 'g-1'), isFalse);
    expect(online.enabledFor(ink, 'g-2'), isTrue);
  });

  test('Shelf ties keep insertion order across sorts and search', () {
    final store = OchaStore(TestEngine());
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
    'Container exceptions and explicit plugin selections survive reload',
    () async {
      const plugin = OchaPlugin(
        'ink',
        'Ink',
        '',
        '1',
        PluginKind.engines,
        path: '',
      );
      SharedPreferences.setMockInitialValues({});
      final prefs = await SharedPreferences.getInstance();
      final store = OchaStore(
        TestEngine(),
        preferences: prefs,
        available: [plugin],
      );
      addTearDown(store.dispose);
      final first = item('g-1', 'First');
      store.addContainer(first);
      expect(store.appliesToAll(plugin), isFalse);
      expect(store.includesNew(plugin), isFalse);
      store.saveContainerSettings(first, {plugin});
      store.addContainer(item('g-2', 'Second'));
      expect(store.scopeOf('g-2'), isEmpty);
      expect(store.includes(plugin, 'g-1'), isTrue);
      final offline = OchaStore(TestEngine(), preferences: prefs);
      addTearDown(offline.dispose);
      expect(offline.available, isEmpty);
      expect(offline.scopeOf('g-1'), isEmpty);
      offline.addContainer(item('g-3', 'Offline import'));
      const updated = OchaPlugin(
        'ink',
        'Ink 2',
        '',
        '2',
        PluginKind.engines,
        path: '',
      );
      final restored = OchaStore(
        TestEngine(),
        preferences: prefs,
        available: [updated],
      );
      addTearDown(restored.dispose);
      expect(restored.includesNew(updated), isFalse);
      expect(restored.enabledFor(updated, 'g-1'), isTrue);
      expect(restored.scopeCount(updated), 1);
      expect(restored.scopeOf('g-3'), isEmpty);
      restored.applyToAll(updated, true);
      expect(restored.scopeCount(updated), 3);
      expect(restored.includesNew(updated), isTrue);
    },
  );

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
      final store = OchaStore(
        TestEngine(),
        preferences: await SharedPreferences.getInstance(),
        available: [plugin],
      );
      addTearDown(store.dispose);
      expect(store.scopeCount(plugin), 1);
      expect(store.enabledFor(plugin, 'g-1'), isTrue);
      expect(store.enabledFor(plugin, 'g-2'), isFalse);
      store.addContainer(item('g-3', 'Third'));
      expect(store.enabledFor(plugin, 'g-3'), isTrue);
      var preview = store.touchLayout;
      expect(preview.buttons.first.x, .3);
      final id = preview.buttons.first.id;
      preview = preview.move(id, .2, .2).move(id, .2, .2);
      expect(preview.buttons.first.x, closeTo(.7, 1e-9));
      expect(preview.buttons.first.y, 1);
      preview = preview.select(TouchPreset.desktop).select(TouchPreset.novel);
      expect(preview.buttons.first.x, closeTo(.7, 1e-9));
      preview = preview.reset();
      expect(preview.buttons.first.x, .04);
      expect(store.touchLayout.buttons.first.x, .3);
    },
  );
}
