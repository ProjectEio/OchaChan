import 'dart:io';
import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/cover_api.dart';

import 'support/loopback.dart';

void main() {
  test('Built-in sources and custom addresses use HTTPS image URLs', () {
    final sources = CoverApi.values.where((source) => source.url != null);
    expect(sources.length, greaterThanOrEqualTo(2));
    for (final source in sources) {
      expect(parseCoverUrl(source.url!), source.endpoint(''));
    }
    for (final raw in [
      '',
      '/path',
      'https:///image.png',
      'http://example.org/image',
      'https://first:password@example.org/image',
      'https://example.org/#title',
      'https://example.org:0/image',
      'https://example.org:65536/image',
      'https://bad host/img',
      'https://example.org/a\nb',
      'https://example.org\\image',
      'https://example.org/${'x' * 2050}',
    ]) {
      expect(parseCoverUrl(raw), isNull, reason: raw);
    }
    expect(parseCoverUrl('https://example.org:8443/a%20b')?.port, 8443);
  });

  group('Online covers', () {
    late HttpServer server;
    setUp(() async {
      server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
      addTearDown(() => server.close(force: true));
    });

    Future<Uint8List> get(String path) {
      final client = HttpClient();
      return HttpOverrides.runZoned(
        () => fetchCover(Uri.parse('https://image.example/$path')),
        createHttpClient: (_) => Loopback(client, server.port),
      );
    }

    test(
      'Requests carry only configured parameters across HTTPS redirects',
      () async {
        final paths = <String>[];
        server.listen((request) async {
          paths.add(request.uri.toString());
          expect(request.headers.value('accept'), contains('image/webp'));
          final response = request.response;
          if (paths.length == 1) {
            await response.redirect(Uri.parse('https://cdn.example/art.webp'));
            return;
          }
          response.headers.contentType = ContentType('image', 'webp');
          response.add([1, 2, 3]);
          await response.close();
        });
        expect(await get('random?w=720'), [1, 2, 3]);
        expect(paths, ['/image.example/random?w=720', '/cdn.example/art.webp']);
      },
    );

    test('Rejects downgrade redirects, loops, HTTP errors and HTML', () async {
      final paths = <String>[];
      server.listen((request) async {
        final path = request.uri.pathSegments.last;
        paths.add(path);
        final response = request.response;
        switch (path) {
          case 'downgrade':
            await response.redirect(Uri.parse('http://example.org/never'));
            return;
          case 'loop':
            await response.redirect(Uri.parse('/loop'));
            return;
          case 'error':
            response.statusCode = HttpStatus.serviceUnavailable;
            response.headers.contentType = ContentType('image', 'png');
          default:
            response.headers.contentType = ContentType.html;
        }
        await response.close();
      });
      for (final path in ['downgrade', 'loop', 'error', 'html']) {
        await expectLater(get(path), throwsFormatException);
      }
      expect(paths, ['downgrade', ...List.filled(4, 'loop'), 'error', 'html']);
    });

    test('Enforces 8 MiB for both fixed-size and chunked images', () async {
      final block = Uint8List(1 << 20);
      server.listen((request) async {
        final out = request.response;
        out.headers.contentType = ContentType('image', 'jpeg');
        if (request.uri.path.endsWith('/fixed')) {
          out.contentLength = (8 << 20) + 1;
        } else {
          out.headers.chunkedTransferEncoding = true;
        }
        try {
          for (var i = 0; i < 8; i++) {
            out.add(block);
            await out.flush();
          }
          out.add([1]);
          await out.close();
        } on SocketException {
          // The client closes immediately on an excessive Content-Length.
        }
      });
      await expectLater(get('fixed'), throwsFormatException);
      await expectLater(get('chunked'), throwsFormatException);
    });
  });
}
