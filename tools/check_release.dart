// Verify Python-signed release assets with the application's verifier.
import 'dart:io';

import 'package:archive/archive.dart';
import 'package:ocha_engine/core/trust.dart';

Future<void> main(List<String> args) async {
  final root = args.single;
  final channel = await Channel.decode(
    await File('$root/plugins/channel.json').readAsBytes(),
  );
  channel.validate(null);
  channel.app.check(await File('$root/app/Ocha.apk').readAsBytes());
  if (channel.available.isEmpty) throw StateError('No plugins');
  for (final item in channel.available) {
    final bytes = await File('$root/plugins/${item.id}.ocha').readAsBytes();
    item.check(bytes);
    final (header, payload) = PackageProof.split(bytes);
    final proof = await PackageProof.verify(header, channel, listing: item);
    proof.verifyPayload(payload);
    final directory = Directory.systemTemp.createTempSync('ocha-audit-');
    try {
      for (final entry in ZipDecoder().decodeBytes(payload, verify: true)) {
        if (!entry.isFile) continue;
        if (entry.name.contains(RegExp(r'[:\\]')) ||
            entry.name
                .split('/')
                .any((p) => p.isEmpty || p == '.' || p == '..')) {
          throw FormatException('Unsafe entry ${entry.name}');
        }
        final file = File('${directory.path}/${entry.name}');
        file.parent.createSync(recursive: true);
        file.writeAsBytesSync(entry.content);
      }
      proof.verifyDirectory(directory);
      final binary = File('${directory.path}/${item.id}.so');
      binary.writeAsBytesSync([0]);
      var blocked = false;
      try {
        proof.verifyDirectory(directory);
      } on FormatException {
        blocked = true;
      }
      if (!blocked) throw StateError('Tampered library passed verification');
    } finally {
      directory.deleteSync(recursive: true);
    }
  }
  print(
    'Verified APK, signed channel, ${channel.available.length} signed packages and mutation checks',
  );
}
