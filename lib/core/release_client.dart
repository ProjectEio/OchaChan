import 'dart:async';
import 'dart:io';
import 'dart:isolate';
import 'dart:typed_data';

import 'package:crypto/crypto.dart' show sha256;

import 'plugin_index.dart';
import 'trust.dart';

/// Mirror definition inspired by SnowHalo and NapCatQQ.
class MirrorSource {
  const MirrorSource(this.id, this.name, {this.prefixUrl});

  final String id;
  final String name;
  final String? prefixUrl;

  bool get isOfficial => prefixUrl == null;

  Uri buildUri(Uri target) =>
      prefixUrl == null ? target : Uri.parse('$prefixUrl$target');
}

/// Curated prefix mirrors (from SnowHalo & NapCatQQ) plus official GitHub.
const List<MirrorSource> mirrorSources = [
  MirrorSource('official', 'GitHub 官方直连'),
  MirrorSource('gh-proxy', 'gh-proxy.com', prefixUrl: 'https://gh-proxy.com/'),
  MirrorSource(
    'edgeone-gh-proxy',
    'edgeone.gh-proxy.com',
    prefixUrl: 'https://edgeone.gh-proxy.com/',
  ),
  MirrorSource(
    'cdn-gh-proxy',
    'cdn.gh-proxy.com',
    prefixUrl: 'https://cdn.gh-proxy.com/',
  ),
  MirrorSource(
    'hk-gh-proxy-com',
    'hk.gh-proxy.com',
    prefixUrl: 'https://hk.gh-proxy.com/',
  ),
  MirrorSource(
    'gh-proxy-org',
    'gh-proxy.org',
    prefixUrl: 'https://gh-proxy.org/',
  ),
  MirrorSource(
    'hk-gh-proxy-org',
    'hk.gh-proxy.org',
    prefixUrl: 'https://hk.gh-proxy.org/',
  ),
  MirrorSource(
    'edgeone-gh-proxy-org',
    'edgeone.gh-proxy.org',
    prefixUrl: 'https://edgeone.gh-proxy.org/',
  ),
  MirrorSource(
    'cdn-gh-proxy-org',
    'cdn.gh-proxy.org',
    prefixUrl: 'https://cdn.gh-proxy.org/',
  ),
  MirrorSource(
    'ghproxy-monkeyray',
    'ghproxy.monkeyray.net',
    prefixUrl: 'https://ghproxy.monkeyray.net/',
  ),
  MirrorSource('ghproxy-cfd', 'ghproxy.cfd', prefixUrl: 'https://ghproxy.cfd/'),
  MirrorSource('ghproxy-cc', 'ghproxy.cc', prefixUrl: 'https://ghproxy.cc/'),
  MirrorSource(
    'github-chenc',
    'github.chenc.dev',
    prefixUrl: 'https://github.chenc.dev/',
  ),
  MirrorSource(
    'gh-inkchills',
    'gh.inkchills.cn',
    prefixUrl: 'https://gh.inkchills.cn/',
  ),
  MirrorSource(
    'gh-sixyin',
    'gh.sixyin.com',
    prefixUrl: 'https://gh.sixyin.com/',
  ),
  MirrorSource('tvv-tw', 'tvv.tw', prefixUrl: 'https://tvv.tw/'),
  MirrorSource(
    'fastfile-asfd',
    'fastfile.asfd.cn',
    prefixUrl: 'https://fastfile.asfd.cn/',
  ),
  MirrorSource('ghproxy-icu', 'ghproxy.icu', prefixUrl: 'https://ghproxy.icu/'),
  MirrorSource(
    'hub-glowp',
    'hub.glowp.xyz',
    prefixUrl: 'https://hub.glowp.xyz/',
  ),
  MirrorSource(
    'gitproxy-mrhjx',
    'gitproxy.mrhjx.cn',
    prefixUrl: 'https://gitproxy.mrhjx.cn/',
  ),
];

MirrorSource? findMirror(String? id) {
  if (id == null || id.isEmpty) return null;
  for (final source in mirrorSources) {
    if (source.id == id) return source;
  }
  return null;
}

class MirrorStatus {
  const MirrorStatus({
    required this.id,
    required this.name,
    required this.ok,
    required this.latencyMs,
    this.speedBytesPerSec = 0,
    this.error,
    this.recommended = false,
  });

  final String id;
  final String name;
  final bool ok;
  final int latencyMs;
  final int speedBytesPerSec;
  final String? error;
  final bool recommended;

  double estimatedSeconds(int fileSize) {
    if (!ok) return double.infinity;
    if (speedBytesPerSec <= 0) return latencyMs / 1000.0;
    return (latencyMs / 1000.0) + (fileSize / speedBytesPerSec);
  }

  String get summary {
    if (!ok) return error ?? '不可用';
    if (speedBytesPerSec > 0) {
      return '$latencyMs ms · ${_formatSpeed(speedBytesPerSec)}';
    }
    return '$latencyMs ms';
  }

  MirrorStatus asRecommended(bool value) => MirrorStatus(
    id: id,
    name: name,
    ok: ok,
    latencyMs: latencyMs,
    speedBytesPerSec: speedBytesPerSec,
    error: error,
    recommended: value,
  );

  static String _formatSpeed(int bytesPerSec) {
    if (bytesPerSec >= 1024 * 1024) {
      return '${(bytesPerSec / (1024 * 1024)).toStringAsFixed(1)} MB/s';
    }
    if (bytesPerSec >= 1024) {
      return '${(bytesPerSec / 1024).round()} KB/s';
    }
    return '$bytesPerSec B/s';
  }
}

bool _supportsMirror(Uri url) {
  if (url.scheme != 'https' || url.hasQuery || url.hasFragment) return false;
  final path = url.pathSegments;
  if (url.authority == 'github.com') {
    return path.length == 6 &&
        path[2] == 'releases' &&
        (path[3] == 'download' ||
            (path[3] == 'latest' && path[4] == 'download'));
  }
  if (url.authority == 'raw.githubusercontent.com') {
    return path.length >= 4;
  }
  return false;
}

/// Only public GitHub Release and raw URLs are sent to download mirrors.
Iterable<Uri> releaseRoutes(Uri url, {String? preferredMirrorId}) sync* {
  if (!_supportsMirror(url)) {
    yield url;
    return;
  }
  final ordered = <MirrorSource>[
    if (findMirror(preferredMirrorId) case final preferred?) preferred,
    for (final source in mirrorSources)
      if (source.id != preferredMirrorId) source,
  ];
  for (final source in ordered) {
    yield source.buildUri(url);
  }
}

/// Concurrent mirror probing with lazy 30-minute caching (SnowHalo + NapCatQQ).
class _MirrorCache {
  static const ttl = Duration(minutes: 30);
  static List<MirrorStatus> results = const [];
  static DateTime? updatedAt;
  static Future<List<MirrorStatus>>? inFlight;

  static bool get fresh =>
      updatedAt != null &&
      results.isNotEmpty &&
      DateTime.now().difference(updatedAt!) < ttl;
}

/// Start the transfer as soon as the fastest verified route is available.
/// Mirrors only accelerate transport; every payload stays signature/SHA-256 verified.
class ReleaseClient {
  const ReleaseClient();
  static const maxChannelSize = 2 << 20;
  static const maxIndexSize = 4 << 20;
  static const _sample = 16384;
  static const _speedSample = 65536;
  static const _testConcurrency = 8;
  static const _testTimeout = Duration(seconds: 4);
  static const _idle = Duration(seconds: 45);

  List<MirrorStatus> get lastResults => _MirrorCache.results;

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
        throw HttpException('HTTP ${response.statusCode}');
      }
      await response.drain<void>();
      uri = uri.resolve(location);
    }
    throw const HttpException('重定向次数过多');
  }

  Future<MirrorStatus> _testSource(
    MirrorSource source,
    Uri target, {
    int? size,
    int sampleBytes = _sample,
  }) async {
    final route = source.buildUri(target);
    final client = HttpClient()..connectionTimeout = _testTimeout;
    final connectWatch = Stopwatch()..start();
    try {
      final rangeEnd = size != null && size > 0 && size < sampleBytes
          ? size - 1
          : sampleBytes - 1;
      final response = await _get(
        client,
        route,
        range: 'bytes=0-$rangeEnd',
      ).timeout(_testTimeout);
      final latencyMs = connectWatch.elapsedMilliseconds < 1
          ? 1
          : connectWatch.elapsedMilliseconds;

      if (response.statusCode == HttpStatus.partialContent) {
        final range = response.headers.value(HttpHeaders.contentRangeHeader);
        if (range == null ||
            !range.startsWith('bytes 0-') ||
            size != null && !range.endsWith('/$size')) {
          return MirrorStatus(
            id: source.id,
            name: source.name,
            ok: false,
            latencyMs: latencyMs,
            error: '大小不符',
          );
        }
      } else if (size != null &&
          response.contentLength >= 0 &&
          response.contentLength != size) {
        return MirrorStatus(
          id: source.id,
          name: source.name,
          ok: false,
          latencyMs: latencyMs,
          error: '大小不符',
        );
      }

      final prefix = route.path.endsWith('.json')
          ? const [123]
          : route.path.endsWith('.ocha')
          ? PackageProof.magic
          : const [80, 75, 3, 4];

      final transferWatch = Stopwatch()..start();
      var received = 0;
      var validMagic = true;
      await for (final part in response.timeout(_testTimeout)) {
        for (var i = 0; i < part.length && received + i < prefix.length; ++i) {
          if (part[i] != prefix[received + i]) {
            validMagic = false;
            break;
          }
        }
        if (!validMagic) break;
        received += part.length;
        if (received >= sampleBytes) break;
      }
      transferWatch.stop();

      if (!validMagic || received < prefix.length) {
        return MirrorStatus(
          id: source.id,
          name: source.name,
          ok: false,
          latencyMs: latencyMs,
          error: '响应异常',
        );
      }
      final seconds = transferWatch.elapsedMicroseconds / 1000000.0;
      final speed = seconds > 0.001 ? (received / seconds).round() : 0;
      return MirrorStatus(
        id: source.id,
        name: source.name,
        ok: true,
        latencyMs: latencyMs,
        speedBytesPerSec: speed,
      );
    } on TimeoutException {
      return MirrorStatus(
        id: source.id,
        name: source.name,
        ok: false,
        latencyMs: connectWatch.elapsedMilliseconds,
        error: '超时',
      );
    } on HttpException catch (e) {
      return MirrorStatus(
        id: source.id,
        name: source.name,
        ok: false,
        latencyMs: connectWatch.elapsedMilliseconds,
        error: e.message,
      );
    } on Exception {
      return MirrorStatus(
        id: source.id,
        name: source.name,
        ok: false,
        latencyMs: connectWatch.elapsedMilliseconds,
        error: '失败',
      );
    } finally {
      client.close(force: true);
    }
  }

  /// Concurrently tests all mirrors with bounded concurrency and 30-min cache.
  Future<List<MirrorStatus>> testMirrors(
    Uri target, {
    int? size,
    bool force = false,
  }) {
    if (!force && _MirrorCache.fresh) {
      return Future.value(_MirrorCache.results);
    }
    if (!force && _MirrorCache.inFlight != null) {
      return _MirrorCache.inFlight!;
    }
    final future = _runTests(
      target,
      size: size,
      sampleBytes: size != null && size > _speedSample ? _speedSample : _sample,
    );
    _MirrorCache.inFlight = future;
    return future.whenComplete(() {
      if (identical(_MirrorCache.inFlight, future)) {
        _MirrorCache.inFlight = null;
      }
    });
  }

  Future<List<MirrorStatus>> _runTests(
    Uri target, {
    int? size,
    required int sampleBytes,
  }) async {
    final queue = List<MirrorSource>.of(mirrorSources);
    final results = <MirrorStatus>[];
    Future<void> worker() async {
      while (queue.isNotEmpty) {
        final source = queue.removeAt(0);
        results.add(
          await _testSource(
            source,
            target,
            size: size,
            sampleBytes: sampleBytes,
          ),
        );
      }
    }

    final count = queue.length < _testConcurrency
        ? queue.length
        : _testConcurrency;
    await Future.wait([for (var i = 0; i < count; i++) worker()]);

    final refSize = size ?? _speedSample;
    results.sort((a, b) {
      if (a.ok != b.ok) return a.ok ? -1 : 1;
      if (!a.ok) return a.latencyMs.compareTo(b.latencyMs);
      final cmp = a
          .estimatedSeconds(refSize)
          .compareTo(b.estimatedSeconds(refSize));
      return cmp != 0 ? cmp : a.latencyMs.compareTo(b.latencyMs);
    });
    final bestId = results.where((r) => r.ok).firstOrNull?.id;
    final marked = List<MirrorStatus>.unmodifiable([
      for (final r in results)
        r.asRecommended(bestId != null && r.id == bestId),
    ]);
    _MirrorCache.results = marked;
    _MirrorCache.updatedAt = DateTime.now();
    return marked;
  }

  List<MirrorSource> _orderedSources(String? preferredMirrorId) {
    final preferred = findMirror(preferredMirrorId);
    final ranked = <MirrorSource>[];
    final seen = <String>{};
    if (preferred != null && seen.add(preferred.id)) {
      ranked.add(preferred);
    }
    if (_MirrorCache.fresh) {
      for (final result in _MirrorCache.results) {
        if (!result.ok) continue;
        if (findMirror(result.id) case final source? when seen.add(source.id)) {
          ranked.add(source);
        }
      }
    }
    for (final source in mirrorSources) {
      if (seen.add(source.id)) ranked.add(source);
    }
    return ranked;
  }

  Future<T> _transfer<T>(
    Uri url,
    Future<T> Function(Uri) fetch, {
    int? size,
    String? preferredMirrorId,
  }) async {
    if (!_supportsMirror(url)) return fetch(url);
    final sources = _orderedSources(preferredMirrorId);
    Exception? failure;
    var triedOrigin = false;

    // Try explicit user choice first before racing remaining mirrors.
    if (preferredMirrorId != null && findMirror(preferredMirrorId) != null) {
      final preferred = sources.first;
      if (preferred.isOfficial) triedOrigin = true;
      try {
        return await fetch(preferred.buildUri(url));
      } on FileSystemException {
        rethrow;
      } on Exception catch (error) {
        failure = error;
      }
    }

    // Use cached fast ranking directly when fresh to avoid re-probing.
    if (_MirrorCache.fresh) {
      for (final source in sources) {
        if (source.id == preferredMirrorId) continue;
        if (source.isOfficial) triedOrigin = true;
        try {
          return await fetch(source.buildUri(url));
        } on FileSystemException {
          rethrow;
        } on Exception catch (error) {
          failure = error;
        }
      }
    } else {
      final fallbacks = [
        for (final s in sources)
          if (s.id != preferredMirrorId) s,
      ];
      final checks = fallbacks.map(
        (s) => _testSource(s, url, size: size).then((r) => (s, r)),
      );
      await for (final (source, result) in Stream.fromFutures(checks)) {
        if (!result.ok) continue;
        if (source.isOfficial) triedOrigin = true;
        try {
          return await fetch(source.buildUri(url));
        } on FileSystemException {
          rethrow;
        } on Exception catch (error) {
          failure = error;
        }
      }
    }

    if (!triedOrigin) return fetch(url);
    throw failure!;
  }

  Future<List<StorePlugin>> readIndex(
    Uri url,
    Channel policy, {
    String? preferredMirrorId,
  }) {
    return _transfer(url, (route) async {
      final bytes = await _readDocument(
        route,
        const Duration(seconds: 20),
        maxIndexSize,
      );
      return Isolate.run(() => StorePlugin.decodeIndex(bytes, policy));
    }, preferredMirrorId: preferredMirrorId);
  }

  Future<Uint8List> readChannel(Uri url, Duration limit) =>
      _readDocument(url, limit, maxChannelSize);

  Future<Uint8List> readChannelMirrored(
    Uri url,
    Duration limit, {
    String? preferredMirrorId,
  }) async {
    if (!_supportsMirror(url)) return readChannel(url, limit);
    final ordered = _orderedSources(preferredMirrorId);
    // Try preferred/fastest first, then race a small fallback batch.
    Exception? lastError;
    for (final source in ordered.take(4)) {
      try {
        return await readChannel(source.buildUri(url), limit);
      } on FormatException {
        rethrow;
      } on IOException catch (e) {
        lastError = e;
      }
    }
    throw lastError ?? const HttpException('无法连接更新服务');
  }

  Future<Uint8List> _readDocument(Uri url, Duration limit, int maxSize) async {
    final client = HttpClient();
    try {
      return await _read(
        client,
        url,
        maxSize,
      ).timeout(limit, onTimeout: () => throw const HttpException('响应超时'));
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
    void Function(double) progress, {
    String? preferredMirrorId,
  }) async {
    await destination.parent.create(recursive: true);
    return _transfer(
      url,
      (route) => _download(route, asset, destination, progress),
      size: asset.size,
      preferredMirrorId: preferredMirrorId,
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
