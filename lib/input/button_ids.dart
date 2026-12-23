import 'dart:math' as math;

/// Stable within a container. A source names a button, a target names what it
/// sends. Only the target's numeric action crosses the plugin boundary.
abstract final class ButtonId {
  static final _local = RegExp(r'^[A-Za-z0-9_.:-]{1,64}$');
  static bool validLocal(Object? id) => id is String && _local.hasMatch(id);

  static String plugin(String plugin, int id) => 'button:$plugin:$id';
  static String target(String plugin, int id) => 'action:$plugin:$id';
  static String layout(String id) => 'layout:$id';
  static String preset(String preset, String id) => 'preset:$preset:$id';
  static String keyboard(String code, {required bool compact}) =>
      compact ? 'shortcut:$code' : 'keyboard:$code';

  static final _qualified = RegExp(
    r'^(action|button):[a-z][a-z0-9_-]{0,59}:([1-9][0-9]{0,9})$',
  );

  static bool _valid(String value, String kind) {
    final m = _qualified.firstMatch(value);
    return m != null && m[1] == kind && int.parse(m[2]!) <= 0x7fffffff;
  }

  static bool isButton(String id) => _valid(id, 'button');
  static bool isTarget(String code) => _valid(code, 'action');

  static final _random = math.Random.secure();

  static String allocate(Iterable<String> used) {
    final taken = used.toSet();
    String id;
    do {
      final suffix = List.generate(
        3,
        (_) => _random.nextInt(1 << 32).toRadixString(16).padLeft(8, '0'),
      ).join();
      id = 'custom_$suffix';
    } while (taken.contains(id));
    return id;
  }
}
