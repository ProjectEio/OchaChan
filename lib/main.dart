import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'core/engine.dart';
import 'core/models.dart';
import 'core/store.dart';
import 'core/theme.dart';
import 'screens/catalog.dart';
import 'screens/library.dart';
import 'screens/plugins.dart';
import 'screens/runtime.dart';
import 'screens/settings.dart';
import 'screens/updates.dart';
import 'widgets/components.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
  final preferences = await SharedPreferences.getInstance();
  final engine = await Engine.open(
    developerMode: preferences.getBool('ocha.developer') ?? false,
  );
  runApp(
    const MaterialApp(
      debugShowCheckedModeBanner: false,
      home: Scaffold(
        body: Center(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              CircularProgressIndicator(),
              SizedBox(height: 20),
              Text('正在检查更新与插件证书…'),
            ],
          ),
        ),
      ),
    ),
  );
  await engine.updates.refresh();
  List<OchaPlugin> plugins = const [];
  try {
    plugins = await engine.plugins();
  } catch (error) {
    debugPrint('Plugin catalog load failed at startup: $error');
  }
  final store = OchaStore(engine, preferences: preferences, available: plugins);
  runApp(OchaApp(store: store));
}

class OchaApp extends StatelessWidget {
  const OchaApp({super.key, required this.store});
  final OchaStore store;

  @override
  Widget build(BuildContext context) => ValueListenableBuilder(
    valueListenable: store.accentChanges,
    builder: (_, accent, home) => MaterialApp(
      title: appName,
      debugShowCheckedModeBanner: false,
      supportedLocales: const [Locale('zh', 'CN')],
      localizationsDelegates: GlobalMaterialLocalizations.delegates,
      theme: buildOchaTheme(accent),
      home: home,
    ),
    child: ListenableBuilder(
      listenable: store,
      builder: (_, _) => OchaShell(store: store),
    ),
  );
}

class OchaShell extends StatefulWidget {
  const OchaShell({super.key, required this.store});
  final OchaStore store;

  @override
  State<OchaShell> createState() => _OchaShellState();
}

class _OchaShellState extends State<OchaShell> {
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      final updates = widget.store.engine.updates;
      if (updates.available) {
        showAppUpdate(context, updates);
      } else if (updates.error case final String message) {
        showNotice(context, message, aboveDock: true);
      }
    });
  }

  int _tab = 0;

  final _scroll = List.generate(
    OchaDock.tabs.length,
    (_) => ScrollController(),
  );

  @override
  void dispose() {
    for (final controller in _scroll) {
      controller.dispose();
    }
    super.dispose();
  }

  void _switch(int next) {
    FocusManager.instance.primaryFocus?.unfocus();
    widget.store.selectionHaptic();
    if (next == _tab) {
      final scroll = _scroll[next];
      if (scroll.hasClients) {
        scroll.animateTo(0, duration: shortMotion, curve: Curves.easeOut);
      }
      return;
    }
    setState(() => _tab = next);
  }

  void _open(OchaContainer item) {
    final store = widget.store;
    store.lightHaptic();
    store.markOpened(item);
    FocusManager.instance.primaryFocus?.unfocus();
    openContainerStage(context, store, item);
  }

  @override
  Widget build(BuildContext context) {
    final store = widget.store;
    final localMode = ModalRoute.of(context)!.willHandlePopInternally;
    final backToLibrary = _tab != 0 && !localMode;
    final pages = [
      LibraryScreen(store: store, onOpen: _open, active: _tab == 0),
      PluginsScreen(store: store),
      CatalogScreen(store: store),
      SettingsScreen(store: store),
    ];
    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: SystemUiOverlayStyle.dark.copyWith(
        statusBarColor: Colors.transparent,
        systemNavigationBarColor: Colors.transparent,
        systemNavigationBarContrastEnforced: false,
      ),
      child: PopScope(
        canPop: !backToLibrary,
        onPopInvokedWithResult: (popped, _) {
          if (!popped && backToLibrary) _switch(0);
        },
        child: Scaffold(
          body: SafeArea(
            bottom: false,
            child: Align(
              alignment: Alignment.topCenter,
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 680),
                child: Stack(
                  fit: StackFit.expand,
                  children: [
                    IndexedStack(
                      index: _tab,
                      sizing: StackFit.expand,
                      children: [
                        for (final (i, page) in pages.indexed)
                          TickerMode(
                            enabled: i == _tab,
                            child: PrimaryScrollController(
                              controller: _scroll[i],
                              child: page,
                            ),
                          ),
                      ],
                    ),
                    if (!localMode &&
                        MediaQuery.viewInsetsOf(context).bottom == 0)
                      Positioned(
                        left: 20,
                        right: 20,
                        bottom: MediaQuery.paddingOf(context).bottom + 6,
                        child: OchaDock(index: _tab, onSelect: _switch),
                      ),
                  ],
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
