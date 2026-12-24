import 'dart:io';

import 'package:flutter/services.dart';
import 'package:path_provider/path_provider.dart';

import 'models.dart';
import 'plugin_index.dart';
import 'release_client.dart';
import 'trust.dart';

class Updates {
  Updates(this.base, {this.client = const ReleaseClient()});

  final String base;
  final ReleaseClient client;
  static const repository = 'ProjectEio/OchanChan-Plugin';
  static const _installer = MethodChannel('dev.ocha/update');
  static final index = Uri.https(
    'github.com',
    '/$repository/releases/latest/download/manifest.json',
  );
  static final _origin = Uri.https(
    'raw.githubusercontent.com',
    '/$repository/main/channel.json',
  );
  static final _mirror = Uri.https(
    'cdn.jsdelivr.net',
    '/gh/$repository@main/channel.json',
  );

  Channel? channel;
  Channel? _lastVerified;
  Set<String> get revoked => (channel ?? _lastVerified)?.revoked ?? const {};

  // A stale signed list still denies known revocations. Only a current list
  // can authorize a new installation or an application update.
  Future<void> restore() async {
    _lastVerified = await _readCache();
    channel = await _usableOffline(_lastVerified) ? _lastVerified : null;
  }

  String? error;
  List<StorePlugin> _plugins = const [];
  List<StorePlugin> get plugins =>
      channel?.current == true ? _plugins : const [];
  Future<void>? _loading;
  Future<void>? _checking;
  bool get available {
    if (isPreview) return false;
    final latest = channel;
    return latest != null && latest.current && latest.build > appBuild;
  }

  File get _file => File('$base/channel.json');

  Future<void> refresh() =>
      _checking ??= _refresh().whenComplete(() => _checking = null);

  Future<Channel?> _readCache() async {
    try {
      if (!await _file.exists() ||
          await _file.length() > ReleaseClient.maxChannelSize)
        return null;
      return await Channel.decode(await _file.readAsBytes());
    } on FileSystemException {
      return null;
    } on FormatException {
      return null;
    }
  }

  String? preferredMirror;
  List<MirrorStatus> get mirrorStatuses => client.lastResults;

  Future<List<MirrorStatus>> testMirrors({bool force = true}) {
    final target = channel != null && available
        ? Uri.https(
            'github.com',
            '/ProjectEio/OchaChan/releases/download/v${channel!.app.version}/Ocha.apk',
          )
        : index;
    final size = channel != null && available ? channel!.app.size : null;
    return client.testMirrors(target, size: size, force: force);
  }

  Future<Uint8List> _fetch() async {
    // Retry transport failures across mirrors and jsDelivr. Invalid signatures
    // and stale data are never retried against a potentially older mirror.
    try {
      return await client.readChannelMirrored(
        _origin,
        const Duration(seconds: 4),
        preferredMirrorId: preferredMirror,
      );
    } on IOException {
      return client.readChannel(_mirror, const Duration(seconds: 3));
    }
  }

  Future<bool> _usableOffline(Channel? previous) async {
    if (previous == null || !previous.current || previous.build < appBuild)
      return false;
    final stat = await _file.stat();
    if (stat.type != FileSystemEntityType.file) return false;
    final age = DateTime.now().difference(stat.modified);
    return !age.isNegative && age < const Duration(days: 7);
  }

  Future<void> _refresh() async {
    final previous = channel ?? _lastVerified ?? await _readCache();
    final Uint8List raw;
    error = null;
    try {
      raw = await _fetch();
      final next = await Channel.decode(raw);
      next.validate(previous);
      requireTrust(next.build >= appBuild, '更新清单早于当前版本');
      if (channel?.fingerprint != next.fingerprint) _plugins = const [];
      _lastVerified = channel = next;
    } on Exception catch (e) {
      _lastVerified = previous;
      channel = await _usableOffline(previous) ? previous : null;
      if (channel == null) _plugins = const [];
      final reason = e is FormatException ? '更新清单无效' : '无法连接更新服务';
      error = channel == null ? '$reason，无法安装新插件' : '$reason（离线缓存）';
      return;
    }

    try {
      final tmp = File('${_file.path}.next');
      await tmp.writeAsBytes(raw, flush: true);
      await tmp.rename(_file.path);
    } on FileSystemException {
      error = '无法保存更新清单';
    }
  }

  Future<void> refreshStore() =>
      _loading ??= _loadStore().whenComplete(() => _loading = null);

  Future<void> _loadStore() async {
    final policy = channel;
    if (policy == null || !policy.current)
      throw const FormatException('需联网刷新更新清单');
    final verified = await client.readIndex(
      index,
      policy,
      preferredMirrorId: preferredMirror,
    );
    requireTrust(
      policy.current && policy.fingerprint == channel?.fingerprint,
      '更新清单已变化，请刷新工坊',
    );
    _plugins = verified;
  }

  void requireListed(StorePlugin plugin) {
    requireTrust(plugins.contains(plugin), '工坊索引已更新，请刷新');
  }

  Future<File> downloadPlugin(
    StorePlugin plugin,
    void Function(double) progress,
  ) async {
    requireListed(plugin);
    final dir = await getTemporaryDirectory();
    final extension = plugin.detached ? 'zip' : 'ocha';
    return client.download(
      plugin.url,
      plugin,
      File('${dir.path}/ocha-plugins/${plugin.id}.$extension'),
      progress,
      preferredMirrorId: preferredMirror,
    );
  }

  Future<bool> installUpdate(void Function(double) progress) async {
    final current = channel;
    if (!available || current == null) throw const FormatException('没有可安装的更新');
    final dir = await getTemporaryDirectory();
    final file = File('${dir.path}/ocha-updates/Ocha.apk');
    final app = current.app;
    if (!await ReleaseClient.matches(file, app)) {
      await client.download(
        Uri.https(
          'github.com',
          '/ProjectEio/OchaChan/releases/download/v${app.version}/Ocha.apk',
        ),
        app,
        file,
        progress,
        preferredMirrorId: preferredMirror,
      );
    }
    requireTrust(channel == current && current.current, '更新清单已变化，请重试');
    return await _installer.invokeMethod<bool>('install', current.build) ??
        false;
  }
}
