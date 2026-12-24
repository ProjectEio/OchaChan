import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:crypto/crypto.dart' show sha256;
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:ocha_engine/core/manifest.dart';
import 'package:ocha_engine/core/models.dart';
import 'package:ocha_engine/core/release_client.dart';
import 'package:ocha_engine/core/trust.dart';
import 'package:ocha_engine/core/updates.dart';
import 'package:ocha_engine/widgets/notice.dart';

class _Client extends ReleaseClient {
  final hosts = <String>[];
  bool offline = false;

  @override
  Future<Uint8List> readChannel(Uri url, Duration limit) async {
    hosts.add(url.host);
    if (offline) throw const SocketException('offline');
    return utf8.encode('{"data":"invalid"}');
  }
}

void main() {
  late Directory tmp;
  setUp(() {
    tmp = Directory.systemTemp.createTempSync('ocha-updates-');
    addTearDown(() => tmp.deleteSync(recursive: true));
  });

  test('GitHub index and assets share mirrors. Other URLs never leave their origin', () {
    const file = 'https://github.com/dev/demo/releases/download/v1/demo';
    final index = releaseRoutes(Updates.index).toList();
    expect(
      index.first.toString(),
      'https://github.com/ProjectEio/OchanChan-Plugin/releases/latest/download/manifest.json',
    );
    expect(index.length, greaterThan(1));
    for (final ext in ['.apk', '.ocha', '.zip']) {
      final url = Uri.parse('$file$ext');
      final mirrors = releaseRoutes(url);
      expect(mirrors.map((u) => u.host), index.map((u) => u.host));
      expect(
        mirrors.every((u) => u.toString().endsWith(url.toString())),
        isTrue,
      );
    }
    for (final url in [
      'https://github.com/dev/demo',
      '$file.zip?auth=1',
      file.replaceFirst('github.com', 'gitee.com'),
      file.replaceFirst('github.com', 'fake@github.com'),
    ]) {
      final original = Uri.parse(url);
      expect(releaseRoutes(original), [original]);
    }
  });

  test(
    'Concurrent checks share a request. Only transport failures try the mirror',
    () async {
      final client = _Client();
      final service = Updates(tmp.path, client: client);
      final cache = File('${tmp.path}/channel.json')..writeAsStringSync('[]');
      final first = service.refresh();
      expect(service.refresh(), same(first));
      await first;
      expect(client.hosts, ['raw.githubusercontent.com']);
      expect(service.channel, isNull);
      expect(service.error, contains('清单无效'));
      expect(cache.readAsStringSync(), '[]');

      client.offline = true;
      client.hosts.clear();
      await service.refresh();
      expect(client.hosts, [
        'raw.githubusercontent.com',
        'gh-proxy.com',
        'edgeone.gh-proxy.com',
        'cdn.gh-proxy.com',
        'cdn.jsdelivr.net',
      ]);
      final preferred = releaseRoutes(
        Uri.https(
          'github.com',
          '/ProjectEio/OchaChan/releases/download/v1.0.1/Ocha.apk',
        ),
        preferredMirrorId: 'ghproxy-monkeyray',
      ).toList();
      expect(preferred.first.host, 'ghproxy.monkeyray.net');
      expect(service.available, isFalse);
      expect(service.error, contains('无法连接'));
      await expectLater(service.installUpdate((_) {}), throwsFormatException);
    },
  );

  test(
    'A cached APK must match both size and digest before installation',
    () async {
      final file = File('${tmp.path}/release.apk');
      final asset = ReleaseAsset({
        'version': '1.0.1',
        'size': 3,
        'sha256': sha256.convert([1, 2, 3]).toString(),
      }, 10);
      expect(await ReleaseClient.matches(file, asset), isFalse);
      for (final bytes in [
        [1, 2],
        [1, 2, 4],
        [1, 2, 3],
      ]) {
        file.writeAsBytesSync(bytes);
        expect(await ReleaseClient.matches(file, asset), bytes.last == 3);
      }
    },
  );

  test('Package and catalog agree on ID and manifest boundaries', () {
    for (final invalid in ['auto', 'direct', 'Upper', 'a/b', 'a' * 61]) {
      expect(() => pluginId(invalid), throwsFormatException);
    }
    expect(pluginId('a' * 60), 'a' * 60);
    const ini =
        'id=ink\nname=Ink\nkind=engine\nabi=8\nversion=1\nentry=ink.so\n';
    final file = File('${tmp.path}/ocha.ini');
    for (final suffix in [
      'path=extra.so',
      'name=duplicate',
      'id =bad',
      'invalid',
    ]) {
      file.writeAsStringSync(ini + suffix);
      expect(() => PluginManifest.read(tmp), throwsFormatException);
    }
    file.writeAsStringSync(ini);
    expect(PluginManifest.read(tmp).id, 'ink');
  });

  test(
    'Plugin searches include IDs and ignore case in labels and descriptions',
    () {
      const ink = ('ink', 'Inkle', 'HTML5');
      const bink = ('bink', 'RAD Bink', 'video');
      const items = [bink, ink];
      for (final query in ['ink', ' INK ', 'inkle', 'html5']) {
        expect(searchPlugins(items, query, (row) => row).first, ink);
      }
      expect(searchPlugins(items, 'ink', (row) => row), [ink, bink]);
      expect(searchPlugins(items, 'other', (row) => row), isEmpty);
      expect(searchPlugins(items, '', (row) => row), items);
    },
  );

  test(
    'Update errors distinguish connectivity, storage, and the installer',
    () {
      expect(operationError(TimeoutException('late'), '更新应用'), contains('超时'));
      expect(
        operationError(const FileSystemException(), '更新应用'),
        contains('存储'),
      );
      expect(
        operationError(PlatformException(code: 'identity'), '更新应用'),
        contains('签名'),
      );
      expect(
        operationError(PlatformException(code: 'installer'), '更新应用'),
        contains('安装器'),
      );
    },
  );
}
