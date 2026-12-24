import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/engine.dart';

Directory _home() {
  final dir = Directory.systemTemp.createTempSync('ocha-test-');
  addTearDown(() => dir.deleteSync(recursive: true));
  return dir;
}

class TestEngine extends Engine {
  TestEngine({Directory? home, this.select, super.developerMode})
    : super(home ?? _home());

  final Future<String?> Function(bool)? select;

  @override
  Future<String?> pick(bool plugin) => select!(plugin);
}
