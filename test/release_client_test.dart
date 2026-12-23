import 'dart:io';

import 'package:crypto/crypto.dart' show sha256;
import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/release_client.dart';
import 'package:ocha_engine/core/trust.dart';

// Route public URLs to a loopback server without bypassing the production
// client's redirect checks or changing any machine-wide network settings.
class _Loopback implements HttpClient {
  _Loopback(this.client, this.port);
  final HttpClient client;
  final int port;

  @override
  Future<HttpClientRequest> getUrl(Uri url) =>
      client.getUrl(Uri.http('127.0.0.1:$port', '/${url.host}${url.path}'));

  @override
  set connectionTimeout(Duration? duration) =>
      client.connectionTimeout = duration;

  @override
  void close({bool force = false}) => client.close(force: force);

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

void main() {
  const client = ReleaseClient();
  final data = [80, 75, 3, 4, ...List.generate(32768, (i) => i % 256)];
  final asset = ReleaseAsset({
    'version': '1.0.0',
    'size': data.length,
    'sha256': sha256.convert(data).toString(),
  }, 1 << 20);
  final file = Uri.parse(
    'https://gitee.com/test/project/releases/download/v1/demo.zip',
  );
  late HttpServer server;
  late File target;

  setUp(() async {
    final tmp = await Directory.systemTemp.createTemp('ocha-network-');
    target = File('${tmp.path}/demo.zip');
    server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    addTearDown(() async {
      await server.close(force: true);
      await tmp.delete(recursive: true);
    });
  });

  Future<File> download(Uri url) {
    final clients = List.generate(12, (_) => HttpClient());
    addTearDown(() {
      for (final c in clients) {
        c.close(force: true);
      }
    });
    return HttpOverrides.runZoned(
      () => client.download(url, asset, target, (_) {}),
      createHttpClient: (_) => _Loopback(clients.removeLast(), server.port),
    );
  }

  test(
    'Resumes only at the exact byte offset. A full response restarts safely',
    () async {
      const start = 1000;
      var attempt = 0;
      server.listen((request) async {
        final out = request.response;
        switch (attempt++) {
          case 0:
            expect(request.headers.value('range'), isNull);
            out.add(data.take(start).toList());
          case 1:
            expect(request.headers.value('range'), 'bytes=$start-');
            out.statusCode = 206;
            out.headers.set(
              'content-range',
              'bytes 999-${data.length - 1}/${data.length}',
            );
            out.add(data.sublist(start - 1));
          case 2:
            expect(request.headers.value('range'), 'bytes=$start-');
            out.statusCode = 206;
            out.headers.set(
              'content-range',
              'bytes $start-${data.length - 1}/${data.length}',
            );
            out.add(data.sublist(start));
          case 3:
            out.add(data);
        }
        await out.close();
      });
      await expectLater(download(file), throwsA(isA<HttpException>()));
      expect(target.existsSync(), isFalse);
      await expectLater(download(file), throwsFormatException);
      expect((await download(file)).readAsBytesSync(), data);
      File('${target.path}.${asset.hash}.part').writeAsBytesSync([1, 2, 3]);
      expect((await download(file)).readAsBytesSync(), data);
      expect(target.parent.listSync(), hasLength(1));
    },
  );

  test(
    'Mirrors with HTML or wrong hashes cannot supply the downloaded ZIP',
    () async {
      final routes = <String>{};
      final transfers = <String>[];
      server.listen((request) async {
        final out = request.response;
        final host = request.uri.pathSegments.first;
        routes.add(host);
        if (request.headers.value('range') != null) {
          if (host == 'github.com') {
            out.write('<html>redirect</html>');
          } else {
            out.statusCode = 206;
            out.headers.set('content-range', 'bytes 0-16383/${data.length}');
            out.add(data.sublist(0, 16384));
          }
        } else {
          transfers.add(host);
          out.add(transfers.length == 1 ? ([...data]..last = 0) : data);
        }
        await out.close();
      });
      final result = await download(file.replace(host: 'github.com'));
      expect(routes, contains('github.com'));
      expect(transfers, hasLength(2));
      expect(transfers, isNot(contains('github.com')));
      expect(transfers.toSet(), hasLength(2));
      expect(result.readAsBytesSync(), data);
    },
  );

  test('Downgrading a redirect to HTTP is forbidden', () async {
    server.listen((request) async {
      await request.response.redirect(Uri.parse('http://gitee.com/blocked'));
    });
    await expectLater(download(file), throwsFormatException);
    expect(target.existsSync(), isFalse);
  });
}
