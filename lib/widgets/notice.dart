import 'dart:async';
import 'dart:io';

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

void showNotice(BuildContext context, String message) {
  ScaffoldMessenger.of(context)
    ..hideCurrentSnackBar()
    ..showSnackBar(SnackBar(content: Text(message)));
}

String operationError(Object error, String action) => switch (error) {
  FormatException(:final message) => message,
  TimeoutException() => '连接超时，请检查网络后重试',
  SocketException() => '无法连接服务器，请检查网络',
  HandshakeException() => '无法建立安全连接，请检查网络和系统时间',
  HttpException() => '下载中断，请重试',
  FileSystemException() => '文件读写失败，请检查存储空间和权限',
  PlatformException(code: 'identity') => '安装包版本、包名或签名不匹配',
  PlatformException(code: 'installer') => '无法打开 Android 安装器',
  _ => '$action失败',
};
