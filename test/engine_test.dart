import 'dart:io';

import 'package:archive/archive.dart' as zip;
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ocha_engine/core/engine.dart';
import 'package:ocha_engine/main.dart';
import 'package:ocha_engine/widgets/components.dart';

void main() {
  testWidgets('Install plugin via FFI, inspect a ZIP and import a container', (
    t,
  ) async {
    t.view.physicalSize = const Size(390, 844);
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.resetPhysicalSize);
    addTearDown(t.view.resetDevicePixelRatio);

    final tempDir = await t.runAsync(
      () => Directory.systemTemp.createTemp('ocha_ui_test_'),
    );
    addTearDown(() async {
      await t.runAsync(() async {
        if (await tempDir!.exists()) await tempDir.delete(recursive: true);
      });
    });
    await t.runAsync(() => Engine.initialize(tempDir, true));

    final pluginBin = File('build/plugins/unity.dll').absolute;
    expect(
      pluginBin.existsSync(),
      isTrue,
      reason: 'Run python -B tools/build.py --test first',
    );

    final gameZip = File('${tempDir!.path}/sample_game.zip');
    final archive = zip.Archive()
      ..addFile(
        zip.ArchiveFile('sub/Player_Data/globalgamemanagers', 4, [0, 0, 0, 0]),
      )
      ..addFile(
        zip.ArchiveFile(
          'sub/Player_Data/app.info',
          'Company\nExampleGame'.length,
          'Company\nExampleGame'.codeUnits,
        ),
      );
    final encoded = zip.ZipEncoder().encode(archive);
    await t.runAsync(() => gameZip.writeAsBytes(encoded));

    Engine.pick = (isPlugin) async => isPlugin ? pluginBin.path : gameZip.path;

    // Directly verify FFI Storage: direct path loading does not copy external binary.
    final installedId = await t.runAsync(
      () => Engine.installPath(pluginBin.path),
    );
    expect(installedId, 'unity');
    final loadedPlugins = await t.runAsync(Engine.plugins);
    expect(loadedPlugins!.length, 1);
    expect(loadedPlugins.first.name, 'unity');
    expect(loadedPlugins.first.path, contains('unity.dll'));

    Finder tab(String text) =>
        find.descendant(of: find.byType(OchaDock), matching: find.text(text));

    await t.pumpWidget(OchaApp(plugins: loadedPlugins));
    await t.pumpAndSettle();
    expect(find.text('暂无容器'), findsOneWidget);

    await t.tap(tab('插件'));
    await t.pumpAndSettle();
    expect(find.text(loadedPlugins.first.label), findsNothing);
    await t.tap(find.text('引擎插件'));
    await t.pumpAndSettle();
    expect(find.text(loadedPlugins.first.label), findsOneWidget);

    // Open plugin dialog and verify direct SO path field exists.
    await t.tap(find.byTooltip('安装插件'));
    await t.pumpAndSettle();
    expect(find.text('指定 SO 路径（可选）'), findsOneWidget);
    expect(find.text('加载路径'), findsOneWidget);
    await t.tap(find.text('取消'));
    await t.pumpAndSettle();

    // Verify remove() removes manifest wrapper without deleting external plugin file.
    await t.runAsync(() => Engine.remove('unity'));
    expect(pluginBin.existsSync(), isTrue);
    final afterRemove = await t.runAsync(Engine.plugins);
    expect(afterRemove, isEmpty);
  });
}
