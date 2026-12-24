import 'dart:io';

// Route public URLs to a loopback server without bypassing the production
// client's redirect checks or changing any machine-wide network settings.
class Loopback implements HttpClient {
  Loopback(this.client, this.port);
  final HttpClient client;
  final int port;

  @override
  Future<HttpClientRequest> getUrl(Uri url) => client.getUrl(
    Uri(
      scheme: 'http',
      host: '127.0.0.1',
      port: port,
      path: '/${url.host}${url.path}',
      query: url.hasQuery ? url.query : null,
    ),
  );

  @override
  set connectionTimeout(Duration? duration) =>
      client.connectionTimeout = duration;

  @override
  void close({bool force = false}) => client.close(force: force);

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}
