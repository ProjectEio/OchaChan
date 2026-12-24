import 'dart:io';
import 'dart:isolate';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'engine.dart';

const _builtinChannel = MethodChannel('dev.ocha/builtin');
const _installedKey = 'ocha.builtin.installed';

/// Extracts signed plugins bundled inside the APK into the standard plugin
/// directory once on first launch, using the same verification and receipt
/// format as ordinary `.ocha` installs.
Future<int> installBundledPluginsIfNeeded(
  Engine engine,
  SharedPreferences preferences,
) async {
  if (!Platform.isAndroid || (preferences.getBool(_installedKey) ?? false)) {
    return 0;
  }
  String? bundlePath;
  try {
    bundlePath = await _builtinChannel.invokeMethod<String>('extract');
    if (bundlePath == null) return 0;
    final storage = engine.storage;
    final path = bundlePath;
    final count = await Isolate.run(
      () => storage.installBuiltinBundle(
        path,
        onError: (id, error) =>
            debugPrint('Builtin plugin $id skipped: $error'),
      ),
    );
    await preferences.setBool(_installedKey, true);
    return count;
  } on MissingPluginException {
    return 0;
  } on PlatformException catch (error) {
    debugPrint('Builtin plugin bundle unavailable: $error');
    return 0;
  } finally {
    if (bundlePath != null) {
      try {
        final file = File(bundlePath);
        if (await file.exists()) await file.delete();
      } on FileSystemException {
        // Best-effort cache cleanup.
      }
    }
  }
}
