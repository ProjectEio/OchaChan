import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:crypto/crypto.dart' show sha256;
import 'package:cryptography/cryptography.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/models.dart' show appBuild;
import 'package:ocha_engine/core/plugin_index.dart';
import 'package:ocha_engine/core/release_client.dart';
import 'package:ocha_engine/core/storage.dart';
import 'package:ocha_engine/core/trust.dart';
import 'package:ocha_engine/core/updates.dart';

class _Offline extends ReleaseClient {
  const _Offline();
  @override
  Future<Uint8List> readChannel(Uri url, Duration limit) =>
      Future.error(const SocketException('offline'));
}

void main() {
  final algorithm = Ed25519();
  late SimpleKeyPair root, developer;
  late String anchor, key;
  const serial = '0123456789abcdef0123456789abcdef';
  final payload = Uint8List.fromList(utf8.encode('signed payload'));
  final digest = sha256.convert(payload).toString();
  final now = epoch;
  const ini =
      'id=demo\nkind=plugin\nversion=1.0.0\nabi=8\nname=Demo\nentry=demo.so\n';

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

  Future<Channel> channel(
    int issued, {
    bool revoked = false,
    int build = 10000,
  }) async {
    final data = await sign('channel', {
      'tag': 'v1.0.0',
      'app': {
        'id': 'dev.ocha',
        'version': '1.0.0',
        'build': build,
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
      'files': {
        'ocha.ini': sha256.convert(utf8.encode(ini)).toString(),
        'demo.so': digest,
      },
      'size': payload.length,
      'sha256': digest,
    }, developer);
    return utf8.encode(jsonEncode({'certificate': cert, 'package': package}));
  }

  test(
    'Signed production updates only target the production application',
    () async {
      final updates = Updates('fixture');
      updates.channel = await channel(now, build: appBuild);
      expect(updates.available, isFalse);
      updates.channel = await channel(now, build: appBuild + 1, revoked: true);
      expect(updates.channel!.revoked, contains(serial));
      if (const bool.fromEnvironment('OCHA_PREVIEW')) {
        expect(updates.available, isFalse);
        await expectLater(updates.installUpdate((_) {}), throwsFormatException);
      } else {
        expect(updates.available, isTrue);
      }
    },
  );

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

  test('Verify the selected ZIP and its metadata at installation', () async {
    final live = await channel(now - 1);
    const url =
        'https://github.com/example/plugins/releases/download/v1/demo.zip';
    final row = <String, dynamic>{
      'id': 'demo',
      'version': '1.0.0',
      'url': url,
      'size': payload.length,
      'sha256': digest,
      'ini': ini,
      'proof': jsonDecode(utf8.decode(await header())),
    };
    Future<List<StorePlugin>> parse(List<Json> rows, {Channel? policy}) async =>
        StorePlugin.decodeIndex(
          utf8.encode(jsonEncode({'schema': 1, 'plugins': rows})),
          policy ?? live,
        );
    final plugin = (await parse([row])).single;
    expect(plugin.name, 'Demo');
    expect(plugin.detached, isTrue);
    final (receipt, verified) = await verifyPlugin(
      payload,
      live,
      listing: plugin,
      anchor: anchor,
    );
    expect(receipt.id, 'demo');
    expect(verified, payload);
    await expectLater(
      verifyPlugin(
        payload,
        await channel(now, revoked: true),
        listing: plugin,
        anchor: anchor,
      ),
      throwsFormatException,
    );
    final tmp = Directory.systemTemp.createTempSync('ocha-market-');
    addTearDown(() => tmp.deleteSync(recursive: true));
    final file = File('${tmp.path}/demo.zip')..writeAsBytesSync(payload);
    final storage = Storage(tmp.path, developerMode: true, channel: live);
    // The app's trusted key must reject this test publisher in developer mode too.
    await expectLater(
      storage.installFile(file.path, download: plugin),
      throwsFormatException,
    );
    expect(plugin.newerThan('0.10.1'), isTrue);
    for (final version in ['1.0.0', '1.0.10', '2.0.0', 'local', '0.01.0']) {
      expect(plugin.newerThan(version), isFalse);
    }
    expect(
      await parse([row], policy: await channel(now, revoked: true)),
      isEmpty,
    );
    // Rendering an index must not validate each developer certificate.
    final expired = (await parse([
      {...row, 'proof': jsonDecode(utf8.decode(await header(expired: true)))},
    ])).single;
    await expectLater(
      verifyPlugin(payload, live, listing: expired, anchor: anchor),
      throwsA(isA<InactiveCertificate>()),
    );
    await expectLater(parse([row, row]), throwsFormatException);
    for (final change in <Json>[
      {'ini': '${ini}description=forged'},
      {'id': 'other'},
      {'version': '0.1.1'},
      {'sha256': '0' * 64},
      {'size': 1},
      {'proof': null},
      {'url': '$url?token=secret'},
      {'url': url.replaceFirst('github.com', 'other.example')},
      {'url': url.replaceAll('https:', 'http:')},
      {'url': url.replaceFirst('demo.zip', '../demo.zip')},
    ]) {
      await expectLater(
        parse([
          {...row, ...change},
        ]),
        throwsFormatException,
      );
    }
    final signed = utf8.encode(jsonEncode(row['proof']));
    final wrappedBytes = Uint8List.fromList([
      ...PackageProof.magic,
      ...(ByteData(
        4,
      )..setUint32(0, signed.length, Endian.little)).buffer.asUint8List(),
      ...signed,
      ...payload,
    ]);
    final wrapped = (await parse([
      {
        ...row,
        'url': url.replaceFirst('.zip', '.ocha'),
        'size': wrappedBytes.length,
        'sha256': sha256.convert(wrappedBytes).toString(),
      },
    ])).single;
    expect(wrapped.detached, isFalse);
    final (proof, data) = await verifyPlugin(
      wrappedBytes,
      live,
      listing: wrapped,
      anchor: anchor,
    );
    expect(proof.info['sha256'], digest);
    expect(data, payload);
  });

  test(
    'Installed plugins work offline without rechecking developer certificates',
    () async {
      final tmp = Directory.systemTemp.createTempSync('ocha-installed-');
      addTearDown(() => tmp.deleteSync(recursive: true));
      final store = Storage(tmp.path);
      final dir = Directory('${store.plugins}/demo')
        ..createSync(recursive: true);
      File('${dir.path}/ocha.ini').writeAsStringSync(ini);
      final binary = File('${dir.path}/demo.so')..writeAsBytesSync(payload);
      final proof = await PackageProof.verify(
        await header(),
        await channel(now),
        anchor: anchor,
      );
      expect(proof.verifyDirectory(dir).id, 'demo');
      binary.writeAsBytesSync([0]);
      expect(() => proof.verifyDirectory(dir), throwsFormatException);
      binary.writeAsBytesSync(payload);
      proof.writeReceipt(dir);
      final path = File('${dir.path}/${PackageProof.receipt}');
      expect(jsonDecode(path.readAsStringSync()), {
        'id': 'demo',
        'kind': 'plugin',
        'version': '1.0.0',
        'serial': serial,
      });
      final blocked = Storage(tmp.path, revoked: {serial});
      final revoked = Storage(
        tmp.path,
        channel: await channel(now, revoked: true),
        developerMode: true,
      );
      for (final legacy in [false, true]) {
        if (legacy) path.writeAsBytesSync(await header(expired: true));
        expect(await Storage(tmp.path).sessionPlugins(['demo']), 'demo');
        await expectLater(
          blocked.sessionPlugins(['demo']),
          throwsFormatException,
        );
        await expectLater(
          revoked.sessionPlugins(['demo']),
          throwsFormatException,
        );
      }
      for (final invalid in [
        '{}',
        'invalid',
        '{"serial":"$serial","id":"other"}',
      ]) {
        path.writeAsStringSync(invalid);
        await expectLater(
          store.sessionPlugins(['demo']),
          throwsFormatException,
        );
        await expectLater(
          revoked.sessionPlugins(['demo']),
          throwsFormatException,
        );
      }
      path.deleteSync();
      await expectLater(store.sessionPlugins(['demo']), throwsFormatException);
      expect(
        await Storage(tmp.path, developerMode: true).sessionPlugins(['demo']),
        'demo',
      );
    },
  );

  test(
    'An old update cache keeps revocations but cannot authorize installs',
    () async {
      final tmp = Directory.systemTemp.createTempSync('ocha-updates-');
      addTearDown(() => tmp.deleteSync(recursive: true));
      final cache = File('${tmp.path}/channel.json')..createSync();
      final live = await channel(now, revoked: true, build: appBuild);
      final service = Updates(tmp.path, client: const _Offline())
        ..channel = live;
      await service.refresh();
      expect(service.channel, same(live));
      cache.setLastModifiedSync(
        DateTime.now().subtract(const Duration(days: 8)),
      );
      await service.refresh();
      expect(service.channel, isNull);
      expect(service.revoked, contains(serial));
      expect(service.error, isNot(contains('暂停加载')));
      cache.deleteSync();
      await service.refresh();
      expect(service.channel, isNull);
      expect(service.revoked, contains(serial));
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
      await expectLater(storage.installFile(fake.path), throwsFormatException);
      final suffix = Platform.isWindows ? 'dll' : 'so';
      final library = File('${tmp.path}/dev.$suffix')
        ..writeAsBytesSync(payload);
      await expectLater(
        storage.sessionPlugins([library.path]),
        throwsFormatException,
      );
      final development = Storage(tmp.path, developerMode: true);
      expect(await development.sessionPlugins([library.path]), library.path);
      for (final invalid in [
        fake.path,
        'relative.$suffix',
        '${library.path},other',
        '${tmp.path}/missing.$suffix',
      ]) {
        await expectLater(
          development.sessionPlugins([invalid]),
          throwsFormatException,
        );
      }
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
    expect(proof.verifyDirectory(dir).id, 'demo');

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
