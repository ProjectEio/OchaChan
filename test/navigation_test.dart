import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ocha_engine/core/models.dart';
import 'package:ocha_engine/core/store.dart';
import 'package:ocha_engine/main.dart';
import 'package:ocha_engine/widgets/components.dart';

import 'support/test_engine.dart';

void main() {
  testWidgets(
    'Back closes the current search or selection before leaving its tab or group',
    (tester) async {
      final store = OchaStore(TestEngine())
        ..haptics = false
        ..saveGroup('阅读')
        ..showGroup(OchaStore.folders)
        ..showGroup('阅读')
        ..addContainer(
          OchaContainer(
            id: 'book',
            name: 'Book',
            entry: 'main.ink',
            bootTheme: BootSceneTheme.matchaWave,
            accentColor: Colors.blue,
          ),
        );
      addTearDown(store.dispose);
      await tester.pumpWidget(OchaApp(store: store));
      await tester.pumpAndSettle();
      final dock = find.byType(OchaDock);
      Future<void> tap(Finder target) async {
        await tester.tap(target);
        await tester.pumpAndSettle();
      }

      Future<void> back() async {
        await tester.binding.handlePopRoute();
        await tester.pumpAndSettle();
      }

      expect(dock, findsOneWidget);
      await tap(find.byTooltip('搜索'));
      expect(dock, findsNothing);
      await tester.enterText(find.byType(TextField), 'book');
      await back();
      expect(store.scope, '阅读');
      expect(dock, findsOneWidget);
      await tap(find.byTooltip('更多选项'));
      await tap(find.text('批量管理'));
      expect(dock, findsNothing);
      await tap(find.text('全选'));
      expect(find.text('已选 1'), findsOneWidget);
      await back();
      expect(dock, findsOneWidget);
      expect(store.scope, '阅读');
      await back();
      expect(store.scope, OchaStore.folders);

      await tap(find.descendant(of: dock, matching: find.text('插件')));
      await tap(find.byTooltip('搜索插件'));
      expect(dock, findsNothing);
      await back();
      expect(tester.widget<OchaDock>(dock).index, 1);
      await tap(find.byTooltip('搜索插件'));
      await tap(find.text('取消'));
      expect(tester.widget<OchaDock>(dock).index, 1);
      await back();
      expect(tester.widget<OchaDock>(dock).index, 0);
      expect(store.scope, OchaStore.folders);
    },
  );
}
