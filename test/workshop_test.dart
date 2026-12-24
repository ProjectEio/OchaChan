import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ocha_engine/core/cover_api.dart';
import 'package:ocha_engine/core/models.dart';
import 'package:ocha_engine/core/plugin_index.dart';
import 'package:ocha_engine/core/store.dart';
import 'package:ocha_engine/core/theme.dart';
import 'package:ocha_engine/core/updates.dart';
import 'package:ocha_engine/main.dart';
import 'package:ocha_engine/widgets/components.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'support/test_engine.dart';

const ink = OchaPlugin(
  'ink',
  'Ink',
  '交互故事',
  '1.1.0',
  PluginKind.engines,
  path: '',
);
const tool = OchaPlugin(
  'reader',
  '阅读辅助',
  '调整字号',
  '2.0.0',
  PluginKind.plugins,
  path: '',
);
const installed = [ink, tool];

class _Updates extends Updates {
  _Updates([this.plugins = const []]) : super('fixture');
  @override
  final List<StorePlugin> plugins;
  int requests = 0;

  @override
  Future<void> refreshStore() async {
    requests++;
    if (requests == 1) throw const FormatException('索引加载失败');
  }
}

class _Listing extends Fake implements StorePlugin {
  @override
  String get id => ink.id;
  @override
  String get name => ink.label;
  @override
  String get description => ink.description;
  @override
  String get version => ink.version;
  @override
  String get kind => ink.kind.id;
  @override
  int get size => 1024;
  @override
  bool newerThan(String installed) => installed != version;
}

class _Engine extends TestEngine {
  _Engine(this.updates);
  @override
  final _Updates updates;
}

class _DownloadEngine extends _Engine {
  _DownloadEngine() : super(_Updates([_Listing()]));
  final done = Completer<String>();

  @override
  Future<String> download(StorePlugin listing, void Function(double) progress) {
    progress(0.42);
    return done.future;
  }

  @override
  Future<List<OchaPlugin>> plugins() async => [ink];
}

class _Store extends OchaStore {
  _Store(super.engine);
  final pending = Completer<void>();
  int checks = 0;
  bool delay = false;
  @override
  Future<void> checkUpdates() async {
    checks++;
    if (delay) await pending.future;
  }
}

Finder tab(String name) =>
    find.descendant(of: find.byType(OchaDock), matching: find.text(name));

extension on WidgetTester {
  Future<void> open(Widget home) async {
    view.physicalSize = const Size(320, 660);
    view.devicePixelRatio = 1;
    platformDispatcher.textScaleFactorTestValue = 1.25;
    addTearDown(view.resetPhysicalSize);
    addTearDown(view.resetDevicePixelRatio);
    addTearDown(platformDispatcher.clearTextScaleFactorTestValue);
    await pumpWidget(home);
    await pumpAndSettle();
  }

  Future<void> tapAndSettle(Finder target) async {
    await tap(target);
    await pumpAndSettle();
  }

  Future<void> previous() async {
    await binding.handlePopRoute();
    await pumpAndSettle();
  }
}

void main() {
  testWidgets(
    'An outstanding startup check never blocks the local library or loads the index',
    (t) async {
      final updates = _Updates();
      final store = _Store(_Engine(updates))..delay = true;
      addTearDown(store.dispose);
      await t.open(
        MaterialApp(
          theme: buildOchaTheme(store.accent),
          home: OchaShell(store: store, checkOnLaunch: true),
        ),
      );
      expect(store.checks, 1);
      expect(find.text('暂无容器'), findsOneWidget);
      await t.tapAndSettle(tab('插件'));
      expect(find.text('还没有安装插件'), findsOneWidget);
      expect(updates.requests, 0);
      store.pending.complete();
      await t.pumpAndSettle();
      expect(store.checks, 1);
      expect(updates.requests, 0);
    },
  );

  setUp(() => SharedPreferences.setMockInitialValues({}));

  testWidgets(
    'Installed groups start closed. Search reveals matches without changing expansion',
    (t) async {
      final prefs = await SharedPreferences.getInstance();
      await t.open(
        OchaApp(
          store: OchaStore(
            TestEngine(),
            preferences: prefs,
            available: installed,
          ),
        ),
      );
      final dock = find.descendant(
        of: find.byType(OchaDock),
        matching: find.byType(Text),
      );
      expect(t.widgetList<Text>(dock).map((e) => e.data), [
        '容器',
        '插件',
        '工坊',
        '设置',
      ]);
      await t.tapAndSettle(tab('插件'));
      expect(find.text('引擎插件'), findsOneWidget);
      expect(find.text('功能插件'), findsOneWidget);
      expect(find.text(ink.label), findsNothing);
      expect(find.text(tool.label), findsNothing);
      await t.tapAndSettle(find.text('功能插件'));
      expect(find.text(tool.label), findsOneWidget);

      await t.tapAndSettle(find.byTooltip('搜索插件'));
      expect(find.byType(OchaDock), findsNothing);
      await t.enterText(find.byType(TextField), 'INk');
      await t.pumpAndSettle();
      expect(find.text(ink.label), findsOneWidget);
      expect(find.text(tool.label), findsNothing);
      await t.tapAndSettle(find.text(ink.label));
      expect(find.text('插件设置'), findsOneWidget);
      await t.tapAndSettle(find.byType(Switch).first);
      expect(find.text('全部容器'), findsNothing);
      expect(find.text('每个容器仅使用一个引擎，勾选后将切换该容器的引擎'), findsOneWidget);
      final saved = OchaStore(
        TestEngine(),
        preferences: prefs,
        available: installed,
      );
      expect(saved.enabled(ink), isFalse);
      expect(saved.appliesToAll(ink), isFalse);
      expect(saved.enabled(tool), isTrue);
      saved.dispose();
      await t.ensureVisible(find.text('卸载插件'));
      await t.pumpAndSettle();
      await t.tapAndSettle(find.text('卸载插件'));
      await t.tapAndSettle(find.text('取消'));
      await t.previous();
      expect(find.text(ink.label), findsOneWidget);
      await t.previous();
      expect(tab('插件'), findsOneWidget);
      expect(find.text(ink.label), findsNothing);
      expect(find.text(tool.label), findsOneWidget);
      await t.previous();
      expect(find.text('暂无容器'), findsOneWidget);
    },
  );

  testWidgets(
    'Empty library goes to the workshop only with a visible dock. Failed refresh retries',
    (t) async {
      final updates = _Updates();
      final store = _Store(_Engine(updates));
      addTearDown(store.dispose);
      await t.open(
        MaterialApp(
          theme: buildOchaTheme(store.accent),
          home: OchaShell(store: store),
        ),
      );
      await t.tapAndSettle(tab('插件'));
      await t.tapAndSettle(find.byTooltip('搜索插件'));
      expect(find.text('前往工坊'), findsNothing);
      await t.previous();
      expect(updates.requests, 0);
      await t.tapAndSettle(find.text('前往工坊'));
      expect(tab('容器'), findsOneWidget);
      expect(find.text('索引加载失败'), findsOneWidget);
      expect(updates.requests, 1);
      await t.tapAndSettle(find.text('重试'));
      expect(updates.requests, 2);
      expect(store.checks, 2);
      await t.tapAndSettle(find.text('功能插件  0'));
      expect(find.text('暂无功能插件'), findsOneWidget);
      await t.tapAndSettle(find.byTooltip('搜索工坊'));
      await t.enterText(find.byType(TextField), 'ink');
      await t.pumpAndSettle();
      expect(find.text('未找到匹配的插件'), findsOneWidget);
      await t.tapAndSettle(find.text('取消'));
      await t.tapAndSettle(find.byTooltip('搜索工坊'));
      expect(
        t.widget<TextField>(find.byType(TextField)).controller!.text,
        isEmpty,
      );
      await t.previous();
      expect(find.text('暂无功能插件'), findsOneWidget);
      await t.tapAndSettle(tab('设置'));
      expect(find.text('游戏封面'), findsOneWidget);
    },
  );

  testWidgets('Workshop progress survives tab switches and clears on install', (
    t,
  ) async {
    final engine = _DownloadEngine();
    final store = _Store(engine);
    addTearDown(store.dispose);
    await t.open(OchaApp(store: store));
    await t.tapAndSettle(tab('工坊'));
    await t.tapAndSettle(find.text('安装'));
    expect(find.text('42%'), findsOneWidget);
    await t.tapAndSettle(tab('插件'));
    await t.tapAndSettle(tab('工坊'));
    expect(find.text('42%'), findsOneWidget);
    expect(engine.updates.requests, 0);
    engine.done.complete(ink.id);
    await t.pumpAndSettle();
    expect(find.text('42%'), findsNothing);
    expect(find.text('已安装'), findsOneWidget);
    expect(store.enabled(ink), isTrue);
  });

  testWidgets(
    'Settings persist appearance, haptics and a validated custom or local image source',
    (t) async {
      final prefs = await SharedPreferences.getInstance();
      await t.open(OchaApp(store: OchaStore(TestEngine(), preferences: prefs)));
      await t.tapAndSettle(tab('设置'));
      await t.tapAndSettle(find.text('主题色'));
      await t.tapAndSettle(find.text('抹茶'));
      await t.tapAndSettle(find.text('游戏封面'));
      expect(find.text('随机插画来源'), findsOneWidget);
      final custom = find.text('自定义接口');
      await t.ensureVisible(custom);
      await t.pumpAndSettle();
      await t.tapAndSettle(custom);
      await t.enterText(find.byType(TextField), 'http://example.org/pic');
      await t.tapAndSettle(find.text('保存'));
      expect(find.text('请填写有效的 HTTPS 图片地址'), findsOneWidget);
      const url = 'https://example.org/pic?w=512';
      await t.enterText(find.byType(TextField), url);
      await t.tapAndSettle(find.text('保存'));
      expect(find.text('example.org'), findsOneWidget);
      final saved = OchaStore(TestEngine(), preferences: prefs);
      expect(saved.coverApi, CoverApi.custom);
      expect(saved.coverEndpoint.toString(), url);
      saved.dispose();

      final offline = find.text('仅使用本地图片');
      await t.ensureVisible(offline);
      await t.pumpAndSettle();
      await t.tapAndSettle(offline);
      await t.previous();
      expect(offline, findsOneWidget);
      await t.drag(find.text('容器方案'), const Offset(0, -230));
      await t.pumpAndSettle();
      await t.tapAndSettle(find.text('触感反馈'));
      final restored = OchaStore(TestEngine(), preferences: prefs);
      expect(restored.accent, OchaAccentPreset.matcha);
      expect(restored.haptics, isFalse);
      expect(restored.coverEndpoint, isNull);
      expect(restored.customCoverUrl, url);
      restored.dispose();
    },
  );
}
