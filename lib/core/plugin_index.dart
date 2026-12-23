import 'dart:convert';
import 'dart:typed_data';

import 'package:crypto/crypto.dart' show sha256;

import 'plugin_manifest.dart';
import 'release_key.dart';
import 'trust.dart';

// The transport URL never authorizes code. Even with developer mode enabled,
// a download must match its listing and the current revocation policy.
Future<(PackageProof, Uint8List)> verifyPlugin(
  Uint8List bytes,
  Channel? channel, {
  StorePlugin? listing,
  String anchor = releasePublicKey,
}) async {
  listing?.check(bytes);
  final (header, payload) = listing != null && listing.detached
      ? (listing.proof.header, bytes)
      : PackageProof.split(bytes);
  final proof = await PackageProof.verify(header, channel, anchor: anchor);
  if (listing != null) {
    proof.checkManifest(listing.manifest);
    final expected = listing.proof.info;
    requireTrust(
      proof.info['serial'] == expected['serial'] &&
          proof.info['sha256'] == expected['sha256'],
      '下载的插件与商店签名不符',
    );
  }
  proof.verifyPayload(payload);
  return (proof, payload);
}

class StorePlugin extends ReleaseAsset {
  StorePlugin._(this.url, this.proof, this.manifest, Json row)
    : super(row, 41 << 20);

  final PluginManifest manifest;
  String get id => manifest.id;
  String get kind => manifest.kind;
  String get name => manifest.name;
  String get description => manifest.description;

  final Uri url;
  final PackageProof proof;
  bool get detached => url.path.endsWith('.zip');
  static const _hosts = {'github.com', 'gitee.com', 'codeberg.org'};

  static Future<StorePlugin> _read(
    Json row,
    Channel policy,
    String anchor,
  ) async {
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
    final header = utf8.encode(jsonEncode(row['proof']));
    final proof = await PackageProof.verify(header, policy, anchor: anchor);
    final String text = row['ini'];
    final raw = utf8.encode(text);
    requireTrust(
      raw.length <= 16384 &&
          sha256.convert(raw).toString() == proof.info['files']['ocha.ini'],
      '插件介绍与签名不符',
    );
    final ini = PluginManifest.parse(utf8.decode(raw));
    proof.checkManifest(ini);
    final plugin = StorePlugin._(url, proof, ini, row);
    requireTrust(
      plugin.id == row['id'] &&
          plugin.version == ini.version &&
          _versionParts(plugin.version) != null,
      '插件标识或版本与签名不符',
    );
    final archive = ReleaseAsset(proof.info, 40 << 20);
    final overhead = plugin.detached ? 0 : 12 + header.length;
    requireTrust(
      plugin.size == archive.size + overhead &&
          (!plugin.detached || plugin.hash == archive.hash),
      '插件包与签名不符',
    );
    return plugin;
  }

  static Future<List<StorePlugin>> decodeIndex(
    Uint8List bytes,
    Channel policy, {
    String anchor = releasePublicKey,
  }) async {
    requireTrust(policy.current, '证书状态已过期，请刷新');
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
        try {
          entries.add(await _read(row, policy, anchor));
        } on InactiveCertificate {
          // A revocation must take effect even if a mirror still lists the plugin.
          continue;
        }
      }
      return List.unmodifiable(entries);
    } on TypeError {
      throw const FormatException('插件索引字段无效');
    }
  }

  static List<int>? _versionParts(String version) {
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

  bool newerThan(String installed) {
    final other = _versionParts(installed);
    if (other == null) return false;
    final current = _versionParts(version)!;
    for (var i = 0; i < current.length; i++) {
      if (current[i] != other[i]) return current[i] > other[i];
    }
    return false;
  }
}
