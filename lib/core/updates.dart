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
  bool get available =>
      channel != null && channel!.current && channel!.build > appBuild;
  File get _file => File('$base/channel.json');

  // Both endpoints deliver the same root-signed bytes. No network response
  // can choose the repository, package ID or file path.
  Future<void> refresh() =>
      _checking ??= _refresh().whenComplete(() => _checking = null);

  Future<void> _refresh() async {
    Channel? previous = channel;
    if (previous == null && _file.existsSync()) {
      try {
        previous = await Channel.decode(await _file.readAsBytes());
      } catch (_) {
        // Ignore corrupt cache. Never use an unverified revocation list.
      }
    }
    error = null;
    final client = HttpClient()..connectionTimeout = const Duration(seconds: 4);
    try {
      Future<(Channel, Uint8List)> check(String url) async {
        final response = await _get(client, url);
        final bytes = BytesBuilder(copy: false);
        await for (final part in response) {
          requireTrust(bytes.length + part.length <= 2 << 20, '更新清单过大');
          bytes.add(part);
        }
        final raw = bytes.takeBytes();
        final next = await Channel.decode(raw);
        next.validate(previous);
        requireTrust(next.build >= appBuild, '更新源版本过旧');
        return (next, raw);
      }

      final sources = [
        'https://raw.githubusercontent.com/$repository/main/channel.json',
        'https://cdn.jsdelivr.net/gh/$repository@main/channel.json',
      ];
      // Prefer the origin over a potentially older cached mirror.
      Future<(Channel, Uint8List)> resolve() async {
        try {
          return await check(sources.first).timeout(const Duration(seconds: 4));
        } on FormatException {
          rethrow;
        } on Exception {
          return check(sources.last).timeout(const Duration(seconds: 3));
        }
      }

      final (next, raw) = await resolve();
      channel = next;
      final tmp = File('${_file.path}.next');
      await tmp.writeAsBytes(raw, flush: true);
      await tmp.rename(_file.path);
    } catch (_) {
      if (channel != null && channel != previous) {
        error = '已检查，但未能保存更新清单';
      } else {
        final fresh =
            previous != null &&
            previous.current &&
            previous.build >= appBuild &&
            _file.existsSync() &&
            DateTime.now().difference(_file.lastModifiedSync()).abs() <
                const Duration(days: 7);
        channel = fresh ? previous : null;
        error = fresh ? '本次检查失败，使用最近 7 天内验证的吊销列表' : '无法验证吊销列表，已暂停加载插件。请联网重试';
      }
    } finally {
      client.close(force: true);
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
    final client = HttpClient()
      ..connectionTimeout = const Duration(seconds: 12);
    final part = File('${file.path}.part');
    await file.parent.create(recursive: true);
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
    final current = channel;
    if (!available || current == null) throw const FormatException('没有可安装的更新');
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
