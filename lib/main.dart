import 'dart:async';

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'core/builtin_plugins.dart';
import 'core/engine.dart';
import 'core/models.dart';
import 'core/store.dart';
import 'core/theme.dart';
import 'screens/library.dart';
import 'screens/plugins.dart';
import 'screens/runtime.dart';
import 'screens/settings.dart';
import 'screens/updates.dart';
import 'screens/workshop.dart';
import 'widgets/components.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
  final preferences = await SharedPreferences.getInstance();
  final engine = await Engine.open(
    developerMode: preferences.getBool('ocha.developer') ?? false,
  );
  await engine.updates.restore();
  List<OchaPlugin> plugins = const [];
  try {
    plugins = await engine.plugins();
  } catch (error) {
    debugPrint('Plugin catalog load failed at startup: $error');
  }
  final store = OchaStore(engine, preferences: preferences, available: plugins);
  runApp(OchaApp(checkOnLaunch: true, store: store));
  // Let the first frame appear immediately. The signed bundle is installed
  // after startup and the catalog refresh makes the plugins available without
  // forcing users to wait on a blank launch screen.
  unawaited(_installBuiltinPlugins(engine, preferences, store));
}

Future<void> _installBuiltinPlugins(
  Engine engine,
  SharedPreferences preferences,
  OchaStore store,
) async {
  try {
    final installed = await installBundledPluginsIfNeeded(engine, preferences);
    if (installed > 0) await store.reloadPlugins();
  } catch (error) {
    debugPrint('Builtin plugin install failed at startup: $error');
  }
}

class OchaApp extends StatelessWidget {
  final bool checkOnLaunch;
  const OchaApp({super.key, this.checkOnLaunch = false, required this.store});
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
      builder: (_, _) => OchaShell(checkOnLaunch: checkOnLaunch, store: store),
    ),
  );
}

class OchaShell extends StatefulWidget {
  final bool checkOnLaunch;
  const OchaShell({super.key, this.checkOnLaunch = false, required this.store});
  final OchaStore store;

  @override
  State<OchaShell> createState() => _OchaShellState();
}

class _OchaShellState extends State<OchaShell> {
  @override
  void initState() {
    super.initState();
    if (!widget.checkOnLaunch) return;
    WidgetsBinding.instance.addPostFrameCallback((_) async {
      if (!mounted) return;
      try {
        await widget.store.checkUpdates();
      } on Exception catch (error) {
        debugPrint('Could not refresh the installed plugin list: $error');
        return;
      }
      if (!mounted) return;
      final updates = widget.store.engine.updates;
      if (updates.available) await showAppUpdate(context, updates);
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
      PluginsScreen(store: store, onWorkshop: () => _switch(2)),
      WorkshopScreen(store: store, active: _tab == 2),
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
          backgroundColor: Colors.transparent,
          body: BackdropGroup(
            child: LiquidBackdrop(
              backgroundPath: store.backgroundPath,
              backgroundType: store.backgroundType,
              backgroundOpacity: store.backgroundOpacity,
              child: SafeArea(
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
        ),
      ),
    );
  }
}
