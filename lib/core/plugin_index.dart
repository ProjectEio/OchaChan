import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:crypto/crypto.dart' show sha256;

import 'manifest.dart';
import 'release_key.dart';
import 'trust.dart';

// The transport URL never authorizes code. Even with developer mode enabled,
// a download must match its listing and the current revocation policy.
Future<(PackageProof, Uint8List)> verifyPlugin(
  Uint8List bytes,
  Channel? channel, {
  StorePlugin? listing,
  String anchor = releasePublicKey,
  bool requireChannel = true,
}) async {
  listing?.check(bytes);
  final (header, payload) = listing != null && listing.detached
      ? (listing._header, bytes)
      : PackageProof.split(bytes);
  final proof = await PackageProof.verify(
    header,
    channel,
    anchor: anchor,
    requireChannel: requireChannel,
  );
  if (listing != null) {
    proof.checkManifest(listing.manifest);
    requireTrust(
      proof.info['files']['ocha.ini'] == listing._manifestHash &&
          (listing.detached ||
              sha256.convert(header) == sha256.convert(listing._header)),
      '下载的插件与工坊清单不符',
    );
  }
  proof.verifyPayload(payload);
  return (proof, payload);
}

/// Streaming variant of [verifyPlugin] that reads only the signed header into
/// memory and hashes the payload from disk in fixed chunks.
Future<(PackageProof, int)> verifyPluginFile(
  File file,
  Channel? channel, {
  StorePlugin? listing,
  String anchor = releasePublicKey,
  bool requireChannel = true,
}) async {
  if (listing != null) {
    requireTrust(
      file.lengthSync() == listing.size &&
          PackageProof.sha256File(file) == listing.hash,
      '下载文件校验失败',
    );
  }
  final (header, offset) = listing != null && listing.detached
      ? (listing._header, 0)
      : PackageProof.splitFile(file);
  final proof = await PackageProof.verify(
    header,
    channel,
    anchor: anchor,
    requireChannel: requireChannel,
  );
  if (listing != null) {
    proof.checkManifest(listing.manifest);
    requireTrust(
      proof.info['files']['ocha.ini'] == listing._manifestHash &&
          (listing.detached ||
              sha256.convert(header) == sha256.convert(listing._header)),
      '下载的插件与工坊清单不符',
    );
  }
  proof.verifyPayloadFile(file, offset);
  return (proof, offset);
}

class StorePlugin extends ReleaseAsset {
  StorePlugin._(
    this.url,
    this._header,
    this._manifestHash,
    this.manifest,
    Json row,
  ) : super(row);

  final PluginManifest manifest;
  String get id => manifest.id;
  String get kind => manifest.kind;
  String get name => manifest.name;
  String get description => manifest.description;

  final Uri url;
  final Uint8List _header;
  final String _manifestHash;
  bool get detached => url.path.endsWith('.zip');
  static const _hosts = {'github.com', 'gitee.com', 'codeberg.org'};

  // The index supplies display metadata, never an authorization to install.
  // Authenticate the selected package and its manifest together in verifyPlugin.
  static StorePlugin? _read(Json row, Channel policy) {
    final String location = row['url'];
    final url = Uri.parse(location);
    final path = url.pathSegments;
    requireTrust(
      location.length <= 500 &&
          location == url.toString() &&
          url.scheme == 'https' &&
          _hosts.contains(url.authority) &&
          !url.hasQuery &&
          !url.hasFragment &&
          path.length == 6 &&
          path.every(
            (segment) => segment.isNotEmpty && !segment.contains('/'),
          ) &&
          path[2] == 'releases' &&
          path[3] == 'download' &&
          (url.path.endsWith('.ocha') || url.path.endsWith('.zip')),
      '插件下载链接无效',
    );
    final Json envelope = row['proof'];
    final header = utf8.encode(jsonEncode(envelope));
    requireTrust(header.length <= PackageProof.maxHeader, '插件头过大');
    final Json package = envelope['package'];
    final Json info = jsonDecode(utf8.decode(base64Decode(package['data'])));
    if (policy.revoked.contains(info['serial'])) return null;
    final String text = row['ini'];
    final raw = utf8.encode(text);
    requireTrust(raw.length <= 16384, '插件清单过大');
    final manifestHash = sha256.convert(raw).toString();
    requireTrust(manifestHash == info['files']['ocha.ini'], '插件介绍与签名不符');
    final ini = PluginManifest.parse(utf8.decode(raw));
    final plugin = StorePlugin._(url, header, manifestHash, ini, row);
    requireTrust(
      plugin.id == row['id'] &&
          plugin.id == info['id'] &&
          plugin.kind == info['kind'] &&
          plugin.version == info['version'] &&
          ini.entry == '${ini.id}.so' &&
          plugin.version == ini.version &&
          releaseVersion(plugin.version) != null,
      '插件标识或版本与签名不符',
    );
    final archive = ReleaseAsset(info);
    final overhead = plugin.detached ? 0 : 12 + header.length;
    requireTrust(
      plugin.size == archive.size + overhead &&
          (!plugin.detached || plugin.hash == archive.hash),
      '插件包与签名不符',
    );
    return plugin;
  }

  static List<StorePlugin> decodeIndex(Uint8List bytes, Channel policy) {
    requireTrust(policy.current, '更新清单已过期，请刷新');
    try {
      final Json index = jsonDecode(utf8.decode(bytes));
      final List rows = index['plugins'];
      requireTrust(
        index['schema'] == 1 && rows.isNotEmpty && rows.length <= 2000,
        '不支持的插件索引',
      );
      final ids = <String>{};
      final entries = <StorePlugin>[];
      for (final row in rows) {
        requireTrust(ids.add(row['id']), '插件索引中有重复的 ID');
        final plugin = _read(row, policy);
        if (plugin != null) entries.add(plugin);
      }
      return List.unmodifiable(entries);
    } on TypeError {
      throw const FormatException('插件索引字段无效');
    }
  }

  bool newerThan(String installed) {
    final other = releaseVersion(installed);
    if (other == null) return false;
    final current = releaseVersion(version)!;
    for (var i = 0; i < current.length; i++) {
      if (current[i] != other[i]) return current[i] > other[i];
    }
    return false;
  }
}
