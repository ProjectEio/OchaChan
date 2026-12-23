import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';
import 'package:shared_preferences/shared_preferences.dart';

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
import 'widgets/notice.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
  final preferences = await SharedPreferences.getInstance();
  await Engine.initialize(null, preferences.getBool('ocha.developer') ?? false);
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
  await Engine.refresh();
  List<OchaPlugin> plugins = const [];
  try {
    plugins = await Engine.plugins();
  } catch (error) {
    debugPrint('Plugin catalog load failed at startup: $error');
  }
  runApp(OchaApp(preferences: preferences, plugins: plugins));
}

class OchaApp extends StatefulWidget {
  const OchaApp({super.key, this.preferences, this.plugins = const []});
  final List<OchaPlugin> plugins;
  final SharedPreferences? preferences;

  @override
  State<OchaApp> createState() => _OchaAppState();
}

class _OchaAppState extends State<OchaApp> {
  late final OchaStore _store = OchaStore(widget.preferences, widget.plugins);
  late OchaAccentPreset _accent;

  @override
  void initState() {
    super.initState();
    _accent = _store.accent;
    _store.addListener(_syncAccent);
  }

  void _syncAccent() {
    if (_accent != _store.accent) setState(() => _accent = _store.accent);
  }

  @override
  void dispose() {
    _store.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: appName,
      debugShowCheckedModeBanner: false,
      supportedLocales: const [Locale('zh', 'CN')],
      localizationsDelegates: GlobalMaterialLocalizations.delegates,
      theme: buildOchaTheme(_accent),
      home: ListenableBuilder(
        listenable: _store,
        builder: (_, _) => OchaShell(store: _store),
      ),
    );
  }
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
      final updates = Engine.updates;
      if (updates?.available == true) {
        showAppUpdate(context);
      } else if (updates?.error case final String message) {
        showNotice(context, message);
      }
    });
  }

  int _tab = 0;
  bool _hideDock = false;

  void _setDockHidden(bool value) {
    if (_hideDock != value) setState(() => _hideDock = value);
  }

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
    if (next == _tab && _scroll[next].hasClients) {
      _scroll[next].animateTo(0, duration: shortMotion, curve: Curves.easeOut);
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
    final pages = [
      LibraryScreen(
        store: store,
        onOpen: _open,
        active: _tab == 0,
        onHideDock: _setDockHidden,
      ),
      PluginsScreen(
        store: store,
        onHideDock: _setDockHidden,
        onWorkshop: () => _switch(2),
      ),
      WorkshopScreen(
        store: store,
        active: _tab == 2,
        onHideDock: _setDockHidden,
      ),
      SettingsScreen(store: store),
    ];
    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: SystemUiOverlayStyle.dark.copyWith(
        statusBarColor: Colors.transparent,
        systemNavigationBarColor: Colors.transparent,
        systemNavigationBarContrastEnforced: false,
      ),
      child: PopScope(
        canPop: _tab == 0,
        onPopInvokedWithResult: (popped, _) {
          if (!popped && !_hideDock && _tab != 0) _switch(0);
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
                    if (!_hideDock &&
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
