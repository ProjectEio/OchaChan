import 'dart:async';
import 'dart:io';
import 'dart:typed_data';

import 'package:crypto/crypto.dart' show sha256;
import 'package:flutter/services.dart';
import 'package:path_provider/path_provider.dart';

import 'models.dart';
import 'trust.dart';

class Updates {
  Updates(this.base);
  final String base;
  static const repository = 'ProjectEio/OchanChan-Plugin';
  static const _installer = MethodChannel('dev.ocha/update');
  Channel? channel;
  String? error;
  Future<void>? _checking;
  Channel? get _update {
    final current = channel;
    if (current == null || !current.current || current.build <= appBuild) {
      return null;
    }
    return current;
  }

  bool get available => _update != null;
  File get _file => File('$base/channel.json');

  Future<void> refresh() =>
      _checking ??= _refresh().whenComplete(() => _checking = null);

  Future<Channel?> _readCache() async {
    if (!await _file.exists()) return null;
    try {
      return await Channel.decode(await _file.readAsBytes());
    } catch (_) {
      // A corrupt or unsigned cache must never authorize plugins.
      return null;
    }
  }

  Future<bool> _canReuse(Channel? previous) async {
    if (previous == null || !previous.current || previous.build < appBuild) {
      return false;
    }
    final stat = await _file.stat();
    return stat.type == FileSystemEntityType.file &&
        DateTime.now().difference(stat.modified).abs() < const Duration(days: 7);
  }

  Future<Uint8List> _fetch(HttpClient client, String url) async {
    final response = await _get(client, url);
    final bytes = BytesBuilder(copy: false);
    await for (final part in response) {
      requireTrust(bytes.length + part.length <= 2 << 20, '更新清单过大');
      bytes.add(part);
    }
    return bytes.takeBytes();
  }

  // Retry transport failures only. Both endpoints must pass the same checks.
  Future<Uint8List> _readChannel() async {
    const origin = 'https://raw.githubusercontent.com/$repository/main/channel.json';
    const mirror = 'https://cdn.jsdelivr.net/gh/$repository@main/channel.json';
    const timeout = Duration(seconds: 4);
    final client = HttpClient()..connectionTimeout = timeout;
    try {
      return await _fetch(client, origin).timeout(timeout);
    } catch (error) {
      if (error is! IOException && error is! TimeoutException) rethrow;
      return await _fetch(client, mirror).timeout(const Duration(seconds: 3));
    } finally {
      client.close(force: true);
    }
  }

  Future<void> _refresh() async {
    final previous = channel ?? await _readCache();
    final Uint8List raw;
    try {
      raw = await _readChannel();
      final next = await Channel.decode(raw);
      next.validate(previous);
      requireTrust(next.build >= appBuild, '更新源版本过旧');
      channel = next;
    } catch (_) {
      final fresh = await _canReuse(previous);
      channel = fresh ? previous : null;
      error = fresh
          ? '检查失败，暂用最近 7 天内验证的吊销列表'
          : '无法验证吊销列表，已暂停加载签名插件。请联网重试。';
      return;
    }

    error = null;
    final tmp = File('${_file.path}.next');
    try {
      await tmp.writeAsBytes(raw, flush: true);
      await tmp.rename(_file.path);
    } on FileSystemException {
      error = '已检查更新，无法保存更新清单';
    }
  }

  Future<HttpClientResponse> _get(HttpClient client, String url) async {
    var uri = Uri.parse(url);
    for (var i = 0; i <= 5; i++) {
      requireTrust(uri.scheme == 'https' && uri.userInfo.isEmpty, '不安全的更新地址');
      final request = await client.getUrl(uri);
      request.followRedirects = false;
      final response = await request.close();
      if (response.statusCode == 200) return response;
      final location = response.headers.value(HttpHeaders.locationHeader);
      if (!response.isRedirect || location == null)
        throw HttpException('下载失败 (${response.statusCode})');
      uri = uri.resolve(location);
    }
    throw const HttpException('重定向次数过多');
  }

  Future<File> _download(
    String url,
    ReleaseAsset asset,
    File file,
    void Function(double) progress,
  ) async {
    await file.parent.create(recursive: true);
    final client = HttpClient()
      ..connectionTimeout = const Duration(seconds: 12);
    final part = File('${file.path}.part');
    try {
      final response = await _get(
        client,
        url,
      ).timeout(const Duration(seconds: 25));
      var size = 0;
      final output = part.openWrite();
      try {
        await for (final data in response.timeout(
          const Duration(seconds: 25),
        )) {
          size += data.length;
          requireTrust(size <= asset.size, '下载超过清单大小');
          output.add(data);
          progress(size / asset.size);
        }
      } finally {
        await output.close();
      }
      final hash = await sha256.bind(part.openRead()).first;
      requireTrust(
        size == asset.size && hash.toString() == asset.hash,
        '文件校验失败，已取消安装',
      );
      return await part.rename(file.path);
    } finally {
      client.close(force: true);
      if (await part.exists()) await part.delete();
    }
  }

  Future<File> downloadPlugin(
    Listing plugin,
    void Function(double) progress,
  ) async {
    final current = channel;
    if (current == null ||
        !current.current ||
        !current.available.contains(plugin)) {
      throw const FormatException('商店清单已变更，请刷新');
    }
    final dir = await getTemporaryDirectory();
    return _download(
      'https://github.com/$repository/releases/download/${current.tag}/${plugin.id}.ocha',
      plugin,
      File('${dir.path}/ocha-plugins/${plugin.id}.ocha'),
      progress,
    );
  }

  Future<bool> installUpdate(void Function(double) progress) async {
    final current = _update;
    if (current == null) throw const FormatException('没有可安装的更新');
    final dir = await getTemporaryDirectory();
    final file = File('${dir.path}/ocha-updates/Ocha.apk');
    final app = current.app;
    if (!await file.exists() ||
        await file.length() != app.size ||
        (await sha256.bind(file.openRead()).first).toString() != app.hash) {
      await _download(
        'https://github.com/ProjectEio/OchaChan/releases/download/v${app.version}/Ocha.apk',
        app,
        file,
        progress,
      );
    }
    requireTrust(channel == current && current.current, '更新清单已变化，请重试');
    return await _installer.invokeMethod<bool>('install', current.build) ??
        false;
  }
}
