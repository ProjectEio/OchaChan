import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:crypto/crypto.dart' show sha256;
import 'package:cryptography/cryptography.dart';

import 'release_key.dart';

typedef Json = Map<String, dynamic>;
int get epoch => DateTime.now().toUtc().millisecondsSinceEpoch ~/ 1000;
final _id = RegExp(r'^[a-z][a-z0-9_-]{0,59}$');
final _version = RegExp(r'^[0-9]+\.[0-9]+\.[0-9]+$');
final _serial = RegExp(r'^[0-9a-f]{32}$');
final _hash = RegExp(r'^[0-9a-f]{64}$');

void requireTrust(bool ok, String reason) {
  if (!ok) throw FormatException(reason);
}

Future<Json> openEnvelope(String role, Json envelope, String key) async {
  final data = base64Decode(envelope['data']);
  final sig = base64Decode(envelope['signature']);
  final public = base64Decode(key);
  requireTrust(sig.length == 64 && public.length == 32, '签名格式错误');
  final valid = await Ed25519().verify(
    [...utf8.encode('OchaChan/v1/$role\x00'), ...data],
    signature: Signature(
      sig,
      publicKey: SimplePublicKey(public, type: KeyPairType.ed25519),
    ),
  );
  requireTrust(valid, '签名无效，已拒绝加载');
  return jsonDecode(utf8.decode(data)) as Json;
}

class ReleaseAsset {
  ReleaseAsset(Json data, int limit)
    : version = data['version'],
      size = data['size'],
      hash = data['sha256'] {
    requireTrust(
      version.isNotEmpty && size > 0 && size <= limit && _hash.hasMatch(hash),
      '文件清单无效',
    );
  }
  final String version, hash;
  final int size;
  void check(List<int> bytes) {
    requireTrust(
      bytes.length == size && sha256.convert(bytes).toString() == hash,
      '下载文件校验失败',
    );
  }
}

class Listing extends ReleaseAsset {
  Listing(Json data)
    : id = data['id'],
      kind = data['kind'],
      name = data['name'],
      serial = data['serial'],
      description = data['description'],
      super(data, 41 << 20) {
    requireTrust(
      _id.hasMatch(id) &&
          const ['engine', 'plugin'].contains(kind) &&
          data['abi'] == 8 &&
          _serial.hasMatch(serial),
      '不兼容的插件清单',
    );
  }
  final String id, kind, name, description, serial;
}

class Channel {
  Channel._(Json data, this.fingerprint)
    : issued = data['issued'],
      expires = data['expires'],
      revoked = Set<String>.from(data['revoked']),
      build = data['app']['build'],
      app = ReleaseAsset(data['app'], 256 << 20),
      tag = data['tag'],
      plugins = [for (final item in data['plugins']) Listing(item)] {
    requireTrust(
      data['app']['id'] == 'dev.ocha' &&
          _version.hasMatch(app.version) &&
          build > 0 &&
          RegExp(r'^v[0-9]+\.[0-9]+\.[0-9]+(?:-[a-z0-9.]+)?$').hasMatch(tag) &&
          revoked.every(_serial.hasMatch) &&
          plugins.map((e) => e.id).toSet().length == plugins.length &&
          expires > issued &&
          expires - issued <= 366 * 86400,
      '更新清单无效',
    );
  }
  final String tag, fingerprint;
  final ReleaseAsset app;
  final int issued, expires, build;
  final Set<String> revoked;
  final List<Listing> plugins;
  bool get current => epoch >= issued - 300 && epoch < expires;
  Iterable<Listing> get available =>
      plugins.where((p) => !revoked.contains(p.serial));

  static Future<Channel> decode(
    List<int> bytes, {
    String anchor = releasePublicKey,
  }) async {
    final envelope = jsonDecode(utf8.decode(bytes)) as Json;
    final data = await openEnvelope('channel', envelope, anchor);
    return Channel._(
      data,
      sha256.convert(base64Decode(envelope['data'])).toString(),
    );
  }

  void validate(Channel? previous) {
    requireTrust(current, '更新清单已过期或系统时间不正确');
    if (previous == null) return;
    requireTrust(
      issued >= previous.issued &&
          build >= previous.build &&
          (issued != previous.issued || fingerprint == previous.fingerprint) &&
          revoked.containsAll(previous.revoked),
      '拒绝回退更新清单或吊销记录',
    );
  }
}

class PackageProof {
  PackageProof._(this.header, this.info, this.cert);
  final Uint8List header;
  final Json info, cert;
  String get id => info['id'];

  static const receipt = '.ocha-proof';
  static const magic = [79, 67, 72, 65, 1, 13, 10, 26];
  static const maxHeader = 256 << 10;

  static (Uint8List, Uint8List) split(Uint8List data) {
    requireTrust(
      data.length >= 12 &&
          List.generate(8, (i) => i).every((i) => data[i] == magic[i]),
      '需要 OCHA v1 签名插件',
    );
    final length = ByteData.sublistView(data).getUint32(8, Endian.little);
    requireTrust(
      length > 0 &&
          length <= maxHeader &&
          length + 12 < data.length &&
          data.length - length - 12 <= 40 << 20,
      '插件头或大小无效',
    );
    return (
      Uint8List.sublistView(data, 12, length + 12),
      Uint8List.sublistView(data, length + 12),
    );
  }

  static Future<PackageProof> verify(
    Uint8List header,
    Channel? channel, {
    String anchor = releasePublicKey,
    Listing? listing,
  }) async {
    if (channel == null || !channel.current)
      throw const FormatException('请联网更新证书吊销列表');
    requireTrust(header.length <= maxHeader, '插件头过大');
    final envelope = jsonDecode(utf8.decode(header)) as Json;
    final cert = await openEnvelope(
      'certificate',
      envelope['certificate'],
      anchor,
    );
    final String serial = cert['serial'];
    requireTrust(
      _serial.hasMatch(serial) && !channel.revoked.contains(serial),
      '证书已吊销或无效',
    );
    requireTrust(
      cert['notBefore'] <= epoch &&
          epoch < cert['expires'] &&
          cert['key'] != anchor,
      '开发者证书不在有效期内',
    );
    final info = await openEnvelope(
      'package',
      envelope['package'],
      cert['key'],
    );
    final String id = info['id'], kind = info['kind'];
    requireTrust(
      info['serial'] == serial &&
          _id.hasMatch(id) &&
          id != 'auto' &&
          id != 'direct' &&
          info['abi'] == 8 &&
          const ['engine', 'plugin'].contains(kind) &&
          (cert['ids'] as List).contains(id) &&
          (cert['kinds'] as List).contains(kind),
      '插件不在证书授权范围内',
    );
    if (listing != null) {
      requireTrust(
        id == listing.id &&
            serial == listing.serial &&
            kind == listing.kind &&
            info['version'] == listing.version,
        '插件与商店清单不符',
      );
    }
    return PackageProof._(header, info, cert);
  }

  void verifyPayload(Uint8List payload) {
    ReleaseAsset(info, 40 << 20).check(payload);
  }

  // Verify all executable and data files, including any extra runtime libraries,
  // before the native host can register the module.
  void verifyDirectory(Directory folder) {
    final expected = Map<String, String>.from(info['files']);
    requireTrust(
      expected.containsKey('ocha.ini') &&
          expected.containsKey('$id.so') &&
          expected.length <= 512 &&
          !expected.containsKey(receipt),
      '签名文件列表不完整',
    );
    var total = 0;
    for (final item in folder.listSync(recursive: true, followLinks: false)) {
      if (item is Directory) continue;
      final path = item.path
          .substring(folder.path.length + 1)
          .replaceAll('\\', '/');
      if (item is! File) throw const FormatException('插件包含链接');
      if (path == receipt) continue;
      total += item.lengthSync();
      requireTrust(
        total <= 32 << 20 &&
            expected.remove(path) ==
                sha256.convert(item.readAsBytesSync()).toString(),
        '插件文件已被更改',
      );
    }
    requireTrust(expected.isEmpty, '插件缺少文件');
    final fields = <String, String>{};
    for (final line in File('${folder.path}/ocha.ini').readAsLinesSync()) {
      if (line.isEmpty) continue;
      final split = line.indexOf('=');
      requireTrust(split > 0, '清单格式错误');
      final key = line.substring(0, split);
      requireTrust(
        !fields.containsKey(key) && key.trim() == key && key != 'path',
        '禁止重复字段或外部入口',
      );
      fields[key] = line.substring(split + 1);
    }
    requireTrust(
      fields['id'] == id &&
          fields['kind'] == info['kind'] &&
          fields['version'] == info['version'] &&
          fields['abi'] == '8' &&
          fields['entry'] == '$id.so',
      '插件身份与签名不一致',
    );
  }
}
