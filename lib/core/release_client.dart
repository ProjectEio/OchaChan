import 'dart:async';
import 'dart:io';
import 'dart:isolate';
import 'dart:typed_data';

import 'package:crypto/crypto.dart' show sha256;

import 'plugin_index.dart';
import 'trust.dart';

/// Only public GitHub Release URLs are sent to download mirrors.
Iterable<Uri> releaseRoutes(Uri url) sync* {
  yield url;
  final path = url.pathSegments;
  if (url.scheme != 'https' ||
      url.authority != 'github.com' ||
      url.hasQuery ||
      url.hasFragment ||
      path.length != 6 ||
      path[2] != 'releases' ||
      !(path[3] == 'download' ||
          path[3] == 'latest' && path[4] == 'download')) {
    return;
  }
  for (final host in const [
    'gh-proxy.com',
    'gh-proxy.org',
    'ghproxy.monkeyray.net',
    'hk.gh-proxy.org',
  ]) {
    yield Uri.parse('https://$host/$url');
  }
}

/// Start the transfer as soon as the first route delivers a valid sample.
/// Other probes run concurrently so a broken route never blocks a fast one.
class ReleaseClient {
  const ReleaseClient();
  static const maxChannelSize = 2 << 20;
  static const maxIndexSize = 4 << 20;
  static const _sample = 16384;
  static const _idle = Duration(seconds: 45);

  Future<HttpClientResponse> _get(
    HttpClient client,
    Uri uri, {
    String? range,
  }) async {
    for (var hop = 0; hop <= 5; hop++) {
      requireTrust(uri.scheme == 'https' && uri.userInfo.isEmpty, '下载地址不安全');
      final request = await client.getUrl(uri);
      request.followRedirects = false;
      request.headers.set(HttpHeaders.acceptEncodingHeader, 'identity');
      if (range != null) request.headers.set(HttpHeaders.rangeHeader, range);
      final response = await request.close();
      if (response.statusCode == HttpStatus.ok ||
          range != null && response.statusCode == HttpStatus.partialContent)
        return response;
      final location = response.headers.value(HttpHeaders.locationHeader);
      if (!response.isRedirect || location == null) {
        throw HttpException('下载失败（HTTP ${response.statusCode}）');
      }
      await response.drain<void>();
      uri = uri.resolve(location);
    }
    throw const HttpException('下载重定向次数过多');
  }

  Future<bool> _probe(HttpClient client, Uri route, int? size) async {
    final response = await _get(client, route, range: 'bytes=0-${_sample - 1}');
    if (response.statusCode == HttpStatus.partialContent) {
      final range = response.headers.value(HttpHeaders.contentRangeHeader);
      if (range == null ||
          !range.startsWith('bytes 0-') ||
          size != null && !range.endsWith('/$size'))
        return false;
    } else if (size != null &&
        response.contentLength >= 0 &&
        response.contentLength != size) {
      return false;
    }
    final prefix = route.path.endsWith('.json')
        ? const [123]
        : route.path.endsWith('.ocha')
        ? PackageProof.magic
        : const [80, 75, 3, 4];
    var received = 0;
    await for (final part in response) {
      for (var i = 0; i < part.length && received + i < prefix.length; ++i) {
        if (part[i] != prefix[received + i]) return false;
      }
      received += part.length;
      if (received >= _sample) return true;
    }
    return received >= prefix.length;
  }

  Future<Uri?> _measure(Uri route, int? size) async {
    final client = HttpClient();
    try {
      final valid = await _probe(
        client,
        route,
        size,
      ).timeout(const Duration(seconds: 6));
      return valid ? route : null;
    } on Exception {
      return null;
    } finally {
      client.close(force: true);
    }
  }

  Future<T> _transfer<T>(
    Uri url,
    Future<T> Function(Uri) fetch, {
    int? size,
  }) async {
    final routes = releaseRoutes(url).toList();
    if (routes.length == 1) return fetch(url);
    final probes = routes.map((route) => _measure(route, size));
    Exception? failure;
    var triedOrigin = false;
    await for (final route in Stream.fromFutures(probes)) {
      if (route == null) continue;
      if (route == url) triedOrigin = true;
      try {
        return await fetch(route);
      } on FileSystemException {
        rethrow;
      } on Exception catch (error) {
        failure = error;
      }
    }
    // The origin may serve complete files without supporting Range.
    if (!triedOrigin) return fetch(url);
    throw failure!;
  }

  Future<List<StorePlugin>> readIndex(Uri url, Channel policy) {
    return _transfer(url, (route) async {
      final bytes = await _readDocument(
        route,
        const Duration(seconds: 20),
        maxIndexSize,
      );
      return Isolate.run(() => StorePlugin.decodeIndex(bytes, policy));
    });
  }

  Future<Uint8List> readChannel(Uri url, Duration limit) =>
      _readDocument(url, limit, maxChannelSize);

  Future<Uint8List> _readDocument(Uri url, Duration limit, int maxSize) async {
    final client = HttpClient();
    try {
      return await _read(
        client,
        url,
        maxSize,
      ).timeout(limit, onTimeout: () => throw const HttpException('更新服务响应超时'));
    } finally {
      client.close(force: true);
    }
  }

  Future<Uint8List> _read(HttpClient client, Uri url, int maxSize) async {
    final response = await _get(client, url);
    final bytes = BytesBuilder(copy: false);
    await for (final part in response) {
      requireTrust(bytes.length + part.length <= maxSize, '清单过大');
      bytes.add(part);
    }
    return bytes.takeBytes();
  }

  Future<File> download(
    Uri url,
    ReleaseAsset asset,
    File destination,
    void Function(double) progress,
  ) async {
    await destination.parent.create(recursive: true);
    return _transfer(
      url,
      (route) => _download(route, asset, destination, progress),
      size: asset.size,
    );
  }

  Future<File> _download(
    Uri url,
    ReleaseAsset asset,
    File destination,
    void Function(double) progress,
  ) async {
    // Never splice different releases together. Only move a complete, verified file.
    final part = File('${destination.path}.${asset.hash}.part');
    final offset = await part.exists() ? await part.length() : 0;
    final range = offset > 0 && offset < asset.size ? 'bytes=$offset-' : null;
    final client = HttpClient()
      ..connectionTimeout = const Duration(seconds: 15);
    try {
      final response = await _get(
        client,
        url,
        range: range,
      ).timeout(const Duration(seconds: 25));
      final partial = response.statusCode == HttpStatus.partialContent;
      var size = partial ? offset : 0;
      if (partial) {
        requireTrust(
          response.headers.value(HttpHeaders.contentRangeHeader) ==
              'bytes $offset-${asset.size - 1}/${asset.size}',
          '下载续传位置不符',
        );
      }
      final length = response.contentLength;
      requireTrust(length < 0 || size + length == asset.size, '下载文件大小与清单不符');
      final output = part.openWrite(
        mode: partial ? FileMode.append : FileMode.write,
      );
      try {
        await output.addStream(
          response.timeout(_idle).map((data) {
            size += data.length;
            requireTrust(size <= asset.size, '下载文件超过清单大小');
            progress(size / asset.size);
            return data;
          }),
        );
      } finally {
        await output.close();
      }
      if (size < asset.size) throw const HttpException('下载中断');
      if (!await matches(part, asset)) {
        await part.delete();
        throw const FormatException('下载文件校验失败，请重新下载');
      }
      return await part.rename(destination.path);
    } finally {
      client.close(force: true);
    }
  }

  static Future<bool> matches(File file, ReleaseAsset asset) async {
    if (!await file.exists() || await file.length() != asset.size) return false;
    final digest = await sha256.bind(file.openRead()).first;
    return digest.toString() == asset.hash;
  }
}
