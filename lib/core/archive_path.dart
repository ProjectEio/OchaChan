import 'dart:convert';

// Same relative path rules as ocha_valid_path_n, before writing any files.
bool validArchivePath(String path) {
  const limit = 1024, slash = 0x2f, backslash = 0x5c, colon = 0x3a;
  if (path.isEmpty || path.length > limit) return false;
  var start = 0;
  for (var i = 0; i <= path.length; i++) {
    if (i < path.length) {
      final c = path.codeUnitAt(i);
      if (c < 32 || c == backslash || c == colon) return false;
      if (c != slash) continue;
    }
    final length = i - start;
    if (length == 0 ||
        length == 1 && path.startsWith('.', start) ||
        length == 2 && path.startsWith('..', start)) {
      return false;
    }
    start = i + 1;
  }
  // A UTF-16 code unit needs at most three UTF-8 bytes.
  return path.length * 3 <= limit || utf8.encode(path).length <= limit;
}
