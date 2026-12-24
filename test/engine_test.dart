import 'dart:io';

import 'package:archive/archive.dart' as zip;
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ocha_engine/core/store.dart';
import 'package:ocha_engine/main.dart';
import 'package:ocha_engine/widgets/components.dart';

import 'support/test_engine.dart';

void main() {
  testWidgets('Install plugin via FFI, inspect a ZIP and import a container', (
    t,
  ) async {
    t.view.physicalSize = const Size(390, 844);
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.resetPhysicalSize);
    addTearDown(t.view.resetDevicePixelRatio);

    final tempDir = Directory.systemTemp.createTempSync('ocha-ui-');
    addTearDown(() => tempDir.deleteSync(recursive: true));

    final pluginBin = File('build/plugins/unity.dll').absolute;
    expect(
      pluginBin.existsSync(),
      isTrue,
      reason: 'Run python -B tools/build.py --test first',
    );

    final gameZip = File('${tempDir.path}/sample_game.zip');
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

    final engine = TestEngine(
      home: tempDir,
      developerMode: true,
      select: (isPlugin) async => isPlugin ? pluginBin.path : gameZip.path,
    );

    // Directly verify FFI Storage: direct path loading does not copy external binary.
    final installedId = await t.runAsync(
      () => engine.installPath(pluginBin.path),
    );
    expect(installedId, 'unity');
    final loadedPlugins = await t.runAsync(engine.plugins);
    expect(loadedPlugins!.length, 1);
    expect(loadedPlugins.first.id, 'unity');
    expect(loadedPlugins.first.path, contains('unity.dll'));

    Finder tab(String text) =>
        find.descendant(of: find.byType(OchaDock), matching: find.text(text));

    final store = OchaStore(engine, available: loadedPlugins);
    addTearDown(store.dispose);
    await t.pumpWidget(OchaApp(store: store));
    await t.pumpAndSettle();
    expect(find.text('暂无容器'), findsOneWidget);

    Future<void> waitFor(Finder target) async {
      for (var i = 0; i < 150 && target.evaluate().isEmpty; i++) {
        await t.runAsync(
          () => Future<void>.delayed(const Duration(milliseconds: 10)),
        );
        await t.pump(const Duration(milliseconds: 16));
      }
      expect(target, findsWidgets);
    }

    await t.tap(find.byTooltip('导入容器'));
    await t.pumpAndSettle();
    await t.tap(find.text('输入路径'));
    await t.pumpAndSettle();
    await t.tap(find.text('读取'));
    await t.pump();
    expect(find.text('请输入文件路径'), findsOneWidget);
    await t.tap(find.text('选择文件'));
    await waitFor(find.text('确认导入'));
    expect(find.text('请输入文件路径'), findsNothing);
    expect(find.text('sample_game'), findsOneWidget);
    await t.tap(find.text('确认导入'));
    await waitFor(find.textContaining('已导入 '));
    await t.pumpAndSettle();
    expect(find.text('暂无容器'), findsNothing);
    final library = Directory('${tempDir.path}/library');
    final imported = library.listSync().whereType<Directory>().single;
    expect(
      File('${imported.path}/data/sub/Player_Data/app.info').readAsStringSync(),
      'Company\nExampleGame',
    );
    expect(gameZip.existsSync(), isTrue);

    final tile = find.byKey(
      ValueKey(imported.uri.pathSegments.where((p) => p.isNotEmpty).last),
    );
    expect(tile, findsOneWidget);
    await t.tap(find.byTooltip('搜索'));
    await t.pumpAndSettle();
    expect(find.byType(OchaDock), findsNothing);
    await t.enterText(find.byType(TextField), 'unknown-title');
    await t.pump();
    expect(tile, findsNothing);
    await t.tap(find.byTooltip('清空搜索'));
    await t.pumpAndSettle();
    expect(tile, findsOneWidget);
    await t.tap(find.text('取消'));
    await t.pumpAndSettle();
    expect(find.byType(OchaDock), findsOneWidget);
    await t.tap(find.byTooltip('更多选项'));
    await t.pumpAndSettle();
    await t.tap(find.text('批量管理'));
    await t.pumpAndSettle();
    expect(find.text('已选 0'), findsOneWidget);
    await t.tap(find.text('全选'));
    await t.pumpAndSettle();
    expect(find.text('已选 1'), findsOneWidget);
    await t.tap(find.text('取消全选'));
    await t.pumpAndSettle();
    expect(find.text('已选 0'), findsOneWidget);
    await t.tap(find.text('完成'));
    await t.pumpAndSettle();

    await t.tap(tab('插件'));
    await t.pumpAndSettle();
    expect(find.text(loadedPlugins.first.label), findsNothing);
    await t.tap(find.text('引擎插件'));
    await t.pumpAndSettle();
    expect(find.text(loadedPlugins.first.label), findsOneWidget);

    await t.tap(find.byTooltip('搜索插件'));
    await t.pumpAndSettle();
    await t.enterText(find.byType(TextField), 'UNitY');
    await t.pump();
    expect(find.text(loadedPlugins.first.label), findsOneWidget);
    await t.binding.handlePopRoute();
    await t.pumpAndSettle();
    expect(find.byType(OchaDock), findsOneWidget);

    // Open plugin dialog and verify direct SO path field exists.
    await t.tap(find.byTooltip('安装插件'));
    await t.pumpAndSettle();
    expect(find.text('动态库路径（可选）'), findsOneWidget);
    expect(find.text('从路径加载'), findsOneWidget);
    await t.tap(find.text('取消'));
    await t.pumpAndSettle();

    // Uninstall the wrapper from its detail sheet without deleting the linked file.
    await t.tap(find.text(loadedPlugins.first.label));
    await t.pumpAndSettle();
    final uninstall = find.text('卸载插件');
    await t.ensureVisible(uninstall);
    await t.pumpAndSettle();
    await t.tap(uninstall);
    await t.pumpAndSettle();
    await t.tap(find.text('卸载'));
    await waitFor(find.text('还没有安装插件'));
    await t.pumpAndSettle();
    expect(pluginBin.existsSync(), isTrue);
    final afterRemove = await t.runAsync(engine.plugins);
    expect(afterRemove, isEmpty);
  });
}
