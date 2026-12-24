import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:crypto/crypto.dart' show Digest, sha256;
import 'package:cryptography/cryptography.dart';

import 'manifest.dart';
import 'release_key.dart';

typedef Json = Map<String, dynamic>;
int get epoch => DateTime.now().toUtc().millisecondsSinceEpoch ~/ 1000;

List<int>? releaseVersion(String version) {
  final fields = version.split('.');
  if (fields.length != 3) return null;
  final parts = <int>[];
  for (final field in fields) {
    final n = int.tryParse(field);
    if (n == null || n < 0 || n > 999999999 || n.toString() != field)
      return null;
    parts.add(n);
  }
  return parts;
}

final _serial = RegExp(r'^[0-9a-f]{32}$');
final _hash = RegExp(r'^[0-9a-f]{64}$');

void requireTrust(bool ok, String reason) {
  if (!ok) throw FormatException(reason);
}

Json _object(List<int> data) {
  final decoded = jsonDecode(utf8.decode(data));
  if (decoded is! Json) throw const FormatException('签名数据格式错误');
  return decoded;
}

Future<Uint8List> _openEnvelope(
  String role,
  Object? envelope,
  String key,
) async {
  if (envelope is! Json ||
      envelope['data'] is! String ||
      envelope['signature'] is! String) {
    throw const FormatException('缺少签名或数据');
  }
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
  requireTrust(valid, '签名无效');
  return data;
}

class ReleaseAsset {
  ReleaseAsset(Json data, [int? limit])
    : version = data['version'],
      size = data['size'],
      hash = data['sha256'] {
    requireTrust(
      version.isNotEmpty &&
          size > 0 &&
          (limit == null || size <= limit) &&
          _hash.hasMatch(hash),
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

class Channel {
  Channel._(Json data, this.fingerprint)
    : issued = data['issued'],
      expires = data['expires'],
      revoked = Set<String>.from(data['revoked']),
      build = data['app']['build'],
      app = ReleaseAsset(data['app'], 256 << 20) {
    requireTrust(
      data['app']['id'] == 'dev.ocha' &&
          releaseVersion(app.version) != null &&
          build > 0 &&
          revoked.every(_serial.hasMatch) &&
          expires > issued &&
          expires - issued <= 366 * 86400,
      '更新清单无效',
    );
  }
  final String fingerprint;
  final ReleaseAsset app;
  final int issued, expires, build;
  final Set<String> revoked;
  bool get current => epoch >= issued - 300 && epoch < expires;
  static Future<Channel> decode(
    List<int> bytes, {
    String anchor = releasePublicKey,
  }) async {
    final data = await _openEnvelope('channel', _object(bytes), anchor);
    try {
      return Channel._(_object(data), sha256.convert(data).toString());
    } on TypeError {
      throw const FormatException('更新清单字段无效');
    }
  }

  void validate(Channel? previous) {
    requireTrust(current, '清单已过期');
    if (previous == null) return;
    requireTrust(
      issued >= previous.issued &&
          build >= previous.build &&
          (issued != previous.issued || fingerprint == previous.fingerprint) &&
          revoked.containsAll(previous.revoked),
      '清单版本过旧',
    );
  }
}

class InactiveCertificate extends FormatException {
  const InactiveCertificate() : super('开发者证书已吊销或不在有效期内');
}

class PackageProof {
  PackageProof._(this.header, this.info);
  final Uint8List header;
  final Json info;
  String get id => info['id'];

  static const receipt = '.ocha-proof';
  static const magic = [79, 67, 72, 65, 1, 13, 10, 26];
  static const maxHeader = 256 << 10;

  void writeReceipt(Directory folder) {
    final record = {
      for (final key in ['id', 'kind', 'version', 'serial']) key: info[key],
    };
    File('${folder.path}/$receipt')
        .writeAsStringSync(jsonEncode(record), flush: true);
  }

  // Versions 1.0.0 and 1.0.1 saved the entire header. Only read the package
  // identity and serial here. Certificate checks belong to installFile.
  static String installedSerial(File file, PluginManifest ini) {
    requireTrust(file.lengthSync() <= maxHeader, '安装记录过大');
    final record = _object(file.readAsBytesSync());
    final data = record['package'];
    final fields = data is Json && data['data'] is String
        ? _object(base64Decode(data['data']))
        : record;
    final serial = fields['serial'];
    if (serial is! String ||
        !_serial.hasMatch(serial) ||
        fields['id'] != ini.id ||
        fields['kind'] != ini.kind ||
        fields['version'] != ini.version ||
        ini.entry != '${ini.id}.so') {
      throw const FormatException('插件安装记录无效');
    }
    return serial;
  }

  static (Uint8List, Uint8List) split(Uint8List data) {
    requireTrust(data.length >= 12, '插件包不完整');
    for (var i = 0; i < magic.length; i++) {
      requireTrust(data[i] == magic[i], '请选择 .ocha 插件包');
    }
    final length = ByteData.sublistView(data).getUint32(8, Endian.little);
    requireTrust(
      length > 0 && length <= maxHeader && length + 12 < data.length,
      '插件头或大小无效',
    );
    return (
      Uint8List.sublistView(data, 12, length + 12),
      Uint8List.sublistView(data, length + 12),
    );
  }

  /// Reads only the framing prefix and signed header from [file], returning the
  /// raw header bytes and the byte offset where the ZIP payload begins.
  static (Uint8List, int) splitFile(File file) {
    final total = file.lengthSync();
    requireTrust(total >= 12, '插件包不完整');
    final handle = file.openSync();
    try {
      final prefix = handle.readSync(12);
      requireTrust(prefix.length == 12, '插件包不完整');
      for (var i = 0; i < magic.length; i++) {
        requireTrust(prefix[i] == magic[i], '请选择 .ocha 插件包');
      }
      final length = ByteData.sublistView(prefix).getUint32(8, Endian.little);
      requireTrust(
        length > 0 && length <= maxHeader && length + 12 < total,
        '插件头或大小无效',
      );
      final header = handle.readSync(length);
      requireTrust(header.length == length, '插件包不完整');
      return (header, 12 + length);
    } finally {
      handle.closeSync();
    }
  }

  static Future<PackageProof> verify(
    Uint8List header,
    Channel? channel, {
    String anchor = releasePublicKey,
    bool requireChannel = true,
  }) async {
    if (requireChannel && (channel == null || !channel.current)) {
      throw const FormatException('需联网更新校验信息');
    }
    requireTrust(header.length <= maxHeader, '插件头过大');
    final envelope = _object(header);
    final cert = _object(
      await _openEnvelope('certificate', envelope['certificate'], anchor),
    );
    final String serial = cert['serial'];
    requireTrust(_serial.hasMatch(serial) && cert['key'] != anchor, '开发者证书无效');
    if ((channel != null && channel.revoked.contains(serial)) ||
        epoch < cert['notBefore'] ||
        epoch >= cert['expires']) {
      throw const InactiveCertificate();
    }
    final info = _object(
      await _openEnvelope('package', envelope['package'], cert['key']),
    );
    final id = pluginId(info['id']);
    final String kind = info['kind'];
    requireTrust(
      info['serial'] == serial &&
          info['abi'] == pluginAbi &&
          pluginKinds.contains(kind) &&
          (cert['ids'] as List).contains(id) &&
          (cert['kinds'] as List).contains(kind),
      '插件不在证书授权范围内',
    );
    return PackageProof._(header, info);
  }

  void verifyPayload(Uint8List payload) {
    ReleaseAsset(info).check(payload);
  }

  void verifyPayloadFile(File file, int offset) {
    final asset = ReleaseAsset(info);
    final total = file.lengthSync() - offset;
    requireTrust(total == asset.size, '下载文件校验失败');
    final actual = sha256File(file, offset: offset);
    requireTrust(actual == asset.hash, '下载文件校验失败');
  }

  // Stream file contents in fixed chunks to keep memory usage constant.
  static String sha256File(File file, {int offset = 0, Uint8List? scratch}) {
    final buffer = scratch ?? Uint8List(64 * 1024);
    final result = _DigestSink();
    final input = sha256.startChunkedConversion(result);
    final handle = file.openSync();
    try {
      if (offset > 0) handle.setPositionSync(offset);
      for (;;) {
        final count = handle.readIntoSync(buffer);
        if (count == 0) break;
        input.add(
          count == buffer.length
              ? buffer
              : Uint8List.sublistView(buffer, 0, count),
        );
      }
    } finally {
      handle.closeSync();
    }
    input.close();
    return result.value.toString();
  }

  static String _sha256File(File file, Uint8List buffer) =>
      sha256File(file, scratch: buffer);

  // Verify all executable and data files, including any extra runtime libraries,
  // before the native host can register the module.
  PluginManifest verifyDirectory(Directory folder) {
    final expected = Map<String, String>.from(info['files']);
    requireTrust(
      expected.containsKey('ocha.ini') &&
          expected.containsKey('$id.so') &&
          !expected.containsKey(receipt),
      '签名文件列表不完整',
    );
    final buffer = Uint8List(64 * 1024);
    for (final item in folder.listSync(recursive: true, followLinks: false)) {
      if (item is Directory) continue;
      final path = item.path
          .substring(folder.path.length + 1)
          .replaceAll('\\', '/');
      if (item is! File) throw const FormatException('插件包含链接');
      requireTrust(path != receipt, '插件包包含安装记录');
      requireTrust(
        expected.remove(path) == _sha256File(item, buffer),
        '插件文件已被更改',
      );
    }
    requireTrust(expected.isEmpty, '插件缺少文件');
    final ini = PluginManifest.read(folder);
    checkManifest(ini);
    return ini;
  }

  void checkManifest(PluginManifest ini) {
    requireTrust(
      ini.id == id &&
          ini.kind == info['kind'] &&
          ini.version == info['version'] &&
          ini.entry == '$id.so',
      '插件信息与签名不符',
    );
  }
}

final class _DigestSink implements Sink<Digest> {
  Digest? _value;
  Digest get value => _value!;
  @override
  void add(Digest data) => _value = data;
  @override
  void close() {}
}
