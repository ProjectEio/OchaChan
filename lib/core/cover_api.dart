import 'dart:io';
import 'dart:typed_data';

enum CoverApi {
  portrait('栗次元 · 竖屏', 'https://t.alcy.cc/mp?w=720'),
  moe('栗次元 · 萌系', 'https://t.alcy.cc/moemp?w=720'),
  landscape('栗次元 · 风景', 'https://t.alcy.cc/fj?w=960'),
  sakura('樱花二次元', 'https://www.dmoe.cc/random.php'),
  custom('自定义接口'),
  disabled('仅使用本地图片');

  const CoverApi(this.label, [this.url]);
  final String label;
  final String? url;

  Uri? endpoint(String customUrl) => switch (this) {
    disabled => null,
    custom => parseCoverUrl(customUrl),
    _ => Uri.parse(url!),
  };
}

Uri? parseCoverUrl(String value) {
  if (value.isEmpty || value.length > 2048 || value.contains(r'\')) return null;
  if (value.codeUnits.any((c) => c <= 0x20 || c == 0x7f)) return null;
  final uri = Uri.tryParse(value);
  if (uri == null ||
      uri.scheme != 'https' ||
      uri.host.isEmpty ||
      uri.userInfo.isNotEmpty ||
      uri.hasFragment ||
      uri.host.contains('%') ||
      uri.port == 0 ||
      uri.port > 65535)
    return null;
  return uri;
}

/// Request only the configured URL. Never append a game ID, title or file path.
Future<Uint8List> fetchCover(Uri url) async {
  final client = HttpClient()..connectionTimeout = const Duration(seconds: 5);
  try {
    return await _readImage(client, url).timeout(const Duration(seconds: 10));
  } finally {
    client.close(force: true);
  }
}

Future<Uint8List> _readImage(HttpClient client, Uri url) async {
  const formats = {'image/jpeg', 'image/png', 'image/webp'};
  const limit = 8 << 20;
  for (var hop = 0; hop <= 3; hop++) {
    if (parseCoverUrl(url.toString()) == null) {
      throw const FormatException('请使用 HTTPS 图片地址');
    }
    final request = await client.getUrl(url);
    request.followRedirects = false;
    request.headers.set(HttpHeaders.acceptHeader, formats.join(', '));
    final response = await request.close();
    if (response.isRedirect) {
      final location = response.headers.value(HttpHeaders.locationHeader);
      if (location == null) break;
      url = url.resolve(location);
      continue;
    }
    if (response.statusCode != HttpStatus.ok ||
        !formats.contains(response.headers.contentType?.mimeType)) {
      throw const FormatException('接口未返回图片');
    }
    if (response.contentLength > limit) throw const FormatException('图片过大');
    final bytes = BytesBuilder(copy: false);
    await for (final block in response) {
      if (bytes.length + block.length > limit)
        throw const FormatException('图片过大');
      bytes.add(block);
    }
    return bytes.takeBytes();
  }
  throw const FormatException('图片重定向异常');
}
