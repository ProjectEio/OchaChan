import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:crypto/crypto.dart' show sha256;
import 'package:cryptography/cryptography.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/storage.dart';
import 'package:ocha_engine/core/trust.dart';
import 'package:ocha_engine/core/updates.dart';

class _UnavailableClient extends Fake implements HttpClient {
  final hosts = <String>[];
  Object failure = const SocketException('offline');
  @override
  Duration? connectionTimeout;
  @override
  Future<HttpClientRequest> getUrl(Uri url) {
    hosts.add(url.host);
    return Future.error(failure);
  }

  @override
  void close({bool force = false}) {}
}

void main() {
  final algorithm = Ed25519();
  late SimpleKeyPair root, developer;
  late String anchor, key;
  const serial = '0123456789abcdef0123456789abcdef';
  final payload = Uint8List.fromList(utf8.encode('signed payload'));
  final digest = sha256.convert(payload).toString();
  final now = epoch;

  setUpAll(() async {
    root = await algorithm.newKeyPair();
    developer = await algorithm.newKeyPair();
    anchor = base64Encode((await root.extractPublicKey()).bytes);
    key = base64Encode((await developer.extractPublicKey()).bytes);
  });

  Future<Json> sign(String role, Json obj, SimpleKeyPair pair) async {
    final data = utf8.encode(jsonEncode(obj));
    final sig = await algorithm.sign([
      ...utf8.encode('OchaChan/v1/$role\x00'),
      ...data,
    ], keyPair: pair);
    return {'data': base64Encode(data), 'signature': base64Encode(sig.bytes)};
  }

  Future<Channel> channel(int issued, {bool revoked = false}) async {
    final data = await sign('channel', {
      'tag': 'v1.0.0',
      'app': {
        'id': 'dev.ocha',
        'version': '1.0.0',
        'build': 10000,
        'size': payload.length,
        'sha256': digest,
      },
      'plugins': [],
      'issued': issued,
      'expires': now + 3600,
      'revoked': [if (revoked) serial],
    }, root);
    return Channel.decode(utf8.encode(jsonEncode(data)), anchor: anchor);
  }

  Future<Uint8List> header({
    String kind = 'plugin',
    bool expired = false,
  }) async {
    final cert = await sign('certificate', {
      'key': key,
      'serial': serial,
      'ids': ['demo'],
      'kinds': ['plugin'],
      'notBefore': now - 60,
      'expires': expired ? now - 1 : now + 3600,
    }, root);
    final package = await sign('package', {
      'id': 'demo',
      'abi': 8,
      'serial': serial,
      'kind': kind,
      'version': '1.0.0',
      'size': payload.length,
      'sha256': digest,
    }, developer);
    return utf8.encode(jsonEncode({'certificate': cert, 'package': package}));
  }

  test(
    'Ed25519 chain, developer scope, expiration, revocation and rollback',
    () async {
      final live = await channel(now - 1);
      final revoked = await channel(now, revoked: true);
      final raw = await header();
      final proof = await PackageProof.verify(raw, live, anchor: anchor);
      proof.verifyPayload(payload);
      expect(
        () => proof.verifyPayload(Uint8List(payload.length)),
        throwsFormatException,
      );
      await expectLater(
        PackageProof.verify(raw, live, anchor: key),
        throwsFormatException,
      );
      await expectLater(
        PackageProof.verify(raw, revoked, anchor: anchor),
        throwsFormatException,
      );
      await expectLater(
        PackageProof.verify(await header(kind: 'engine'), live, anchor: anchor),
        throwsFormatException,
      );
      await expectLater(
        PackageProof.verify(await header(expired: true), live, anchor: anchor),
        throwsFormatException,
      );
      await expectLater(
        PackageProof.verify(raw, null, anchor: anchor),
        throwsFormatException,
      );
      expect(() => live.validate(revoked), throwsFormatException);
      final restored = await channel(now + 1);
      expect(() => restored.validate(revoked), throwsFormatException);
    },
  );

  test(
    'Unauthenticated local modules never reach the host in normal mode',
    () async {
      final tmp = Directory.systemTemp.createTempSync('ocha-untrusted-');
      addTearDown(() => tmp.deleteSync(recursive: true));
      final storage = Storage(tmp.path);
      final dir = Directory('${storage.plugins}/ink')
        ..createSync(recursive: true);
      File('${dir.path}/ocha.ini').writeAsStringSync('abi=8\nid=ink');
      storage.active.writeAsStringSync('ink');
      expect(await storage.catalog(), isEmpty);
      await expectLater(storage.sessionPlugins(['ink']), throwsFormatException);
      await expectLater(
        storage.sessionPlugins(['/tmp/test.so']),
        throwsFormatException,
      );
      expect(
        () => storage.install('test.so', direct: true),
        throwsFormatException,
      );
      expect(() => PackageProof.split(Uint8List(12)), throwsFormatException);
      final fake = File('${tmp.path}/raw.zip')..writeAsBytesSync(payload);
      final developer = Storage(tmp.path, developerMode: true);
      final listing = Listing({
        'kind': 'engine',
        'name': 'demo',
        'description': 'test',
        'id': 'demo',
        'version': '1',
        'abi': 8,
        'size': payload.length,
        'sha256': digest,
        'serial': serial,
      });
      await expectLater(
        developer.installFile(fake.path, download: listing),
        throwsFormatException,
      );
    },
  );

  test(
    'Only transport failures use the mirror and only fresh caches survive',
    () async {
      final tmp = Directory.systemTemp.createTempSync('ocha-updates-');
      addTearDown(() => tmp.deleteSync(recursive: true));
      final cache = File('${tmp.path}/channel.json')..createSync();
      final live = await channel(now);
      final service = Updates(tmp.path)..channel = live;
      final client = _UnavailableClient();
      await HttpOverrides.runZoned(() async {
        final first = service.refresh();
        expect(identical(first, service.refresh()), isTrue);
        await first;
        expect(client.hosts, ['raw.githubusercontent.com', 'cdn.jsdelivr.net']);
        expect(service.channel, same(live));
        expect(service.error, contains('7 天'));

        client.hosts.clear();
        client.failure = const FormatException('invalid metadata');
        cache.setLastModifiedSync(
          DateTime.now().subtract(const Duration(days: 8)),
        );
        await service.refresh();
        expect(client.hosts, ['raw.githubusercontent.com']);
        expect(service.channel, isNull);

        cache.deleteSync();
        service.channel = live;
        await service.refresh();
        expect(service.channel, isNull);
      }, createHttpClient: (_) => client);
    },
  );

  test('Streaming verifyDirectory checks multi-chunk files and detects tampering', () async {
    final tmp = Directory.systemTemp.createTempSync('ocha-stream-');
    addTearDown(() => tmp.deleteSync(recursive: true));
    final dir = Directory('${tmp.path}/demo')..createSync();
    const manifest =
        'id=demo\nkind=plugin\nname=Demo\nversion=1.0.0\nabi=8\nentry=demo.so\n';
    // Exceed the 64 KiB streaming chunk size so multiple readIntoSync passes run.
    final large = List<int>.generate(200 * 1024 + 17, (i) => i & 0xff);
    final ini = File('${dir.path}/ocha.ini')..writeAsStringSync(manifest);
    final so = File('${dir.path}/demo.so')..writeAsBytesSync(large);
    final files = {
      'ocha.ini': sha256.convert(ini.readAsBytesSync()).toString(),
      'demo.so': sha256.convert(large).toString(),
    };
    final cert = await sign('certificate', {
      'serial': serial,
      'key': key,
      'ids': ['demo'],
      'kinds': ['plugin'],
      'notBefore': now - 60,
      'expires': now + 3600,
    }, root);
    final pkg = await sign('package', {
      'serial': serial,
      'id': 'demo',
      'kind': 'plugin',
      'version': '1.0.0',
      'abi': 8,
      'size': 1,
      'sha256': '0' * 64,
      'files': files,
    }, developer);
    final raw = Uint8List.fromList(
      utf8.encode(jsonEncode({'certificate': cert, 'package': pkg})),
    );
    final proof = await PackageProof.verify(
      raw,
      await channel(now),
      anchor: anchor,
    );
    expect(proof.verifyDirectory(dir)['id'], 'demo');

    // Flip one byte in the tail chunk and verify tampering is caught.
    large[large.length - 1] ^= 1;
    so.writeAsBytesSync(large);
    expect(() => proof.verifyDirectory(dir), throwsFormatException);
  });

  test('Storage.cleanupTempDirs removes orphaned staging entries only', () {
    final tmp = Directory.systemTemp.createTempSync('ocha-cleanup-');
    addTearDown(() => tmp.deleteSync(recursive: true));
    final storage = Storage(tmp.path);
    final library = Directory('${tmp.path}/library')..createSync();
    final plugins = Directory(storage.plugins)..createSync(recursive: true);

    final keepGame = Directory('${library.path}/g-123')..createSync();
    final staleImport = Directory('${library.path}/.import-old')..createSync();
    final keepPlugin = Directory('${plugins.path}/sample')..createSync();
    final staleVerify = Directory('${plugins.path}/.verify-old')..createSync();
    final stalePlugin = Directory('${plugins.path}/.plugin-old')..createSync();
    final stalePrev = Directory('${plugins.path}/.plugin-old.previous')
      ..createSync();
    final staleActive = File('${plugins.path}/active.next')..createSync();
    final keepActive = storage.active..writeAsStringSync('sample\n');

    expect(storage.cleanupTempDirs(), 5);
    expect(keepGame.existsSync(), isTrue);
    expect(keepPlugin.existsSync(), isTrue);
    expect(keepActive.existsSync(), isTrue);
    expect(staleImport.existsSync(), isFalse);
    expect(staleVerify.existsSync(), isFalse);
    expect(stalePlugin.existsSync(), isFalse);
    expect(stalePrev.existsSync(), isFalse);
    expect(staleActive.existsSync(), isFalse);

    // maxAge protects active in-flight staging directories.
    final fresh = Directory('${library.path}/.import-fresh')..createSync();
    expect(storage.cleanupTempDirs(maxAge: const Duration(minutes: 10)), 0);
    expect(fresh.existsSync(), isTrue);
  });
}
