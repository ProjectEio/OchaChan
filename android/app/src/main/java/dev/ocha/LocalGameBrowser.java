package dev.ocha;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.webkit.*;
import java.io.*;
import java.net.URLConnection;
import java.util.*;
import java.util.function.Consumer;

/** One origin per installation. Only the exported document's directory is served. */
final class LocalGameBrowser extends WebView {
    private static final String POLICY =
        "default-src 'self' data: blob:; script-src 'self' 'unsafe-inline' 'unsafe-eval' blob:; "
        + "style-src 'self' 'unsafe-inline' data:; worker-src blob:; object-src 'none'; "
        + "base-uri 'self'; form-action 'none'; frame-src 'none'";
    // AliceSoft manuals use a frameset for the local table of contents and pages.
    // Keep scripts, storage and all external navigation disabled in this mode.
    private static final String MANUAL_POLICY =
        "default-src 'none'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; "
        + "frame-src 'self'; base-uri 'self'; form-action 'none'";
    private final String policy;
    private final File root;
    private final String origin;
    private final String startPage;
    Runnable onFirstFrame;
    private boolean failed;

    LocalGameBrowser(Context context, String game, String entry, Consumer<String> error) throws IOException {
        this(context, game, entry, error, false);
    }

    @SuppressLint("SetJavaScriptEnabled")
    LocalGameBrowser(Context context, String game, String entry, Consumer<String> error,
                     boolean manual) throws IOException {
        super(context);
        policy = manual ? MANUAL_POLICY : POLICY;
        File page = new GameFiles(context, game, entry).entry;
        String name = page.getName().toLowerCase(Locale.ROOT);
        if (name.lastIndexOf('.') <= 0 || !(name.endsWith(".html") || name.endsWith(".htm")))
            throw new IOException("无效的游戏入口");
        root = page.getParentFile();
        origin = game + (manual ? ".manual.invalid" : ".invalid");
        startPage = "https://" + origin + "/" + Uri.encode(page.getName());
        setBackgroundColor(Color.BLACK);
        WebSettings settings = getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setBlockNetworkLoads(true);
        settings.setJavaScriptEnabled(!manual);
        settings.setDomStorageEnabled(!manual);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setGeolocationEnabled(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        setWebChromeClient(new WebChromeClient());
        setWebViewClient(new WebViewClient() {
            @Override public void onPageCommitVisible(WebView view, String url) {
                if (onFirstFrame == null || failed || !local(Uri.parse(url))) return;
                view.postVisualStateCallback(1, new VisualStateCallback() {
                    @Override public void onComplete(long requestId) {
                        if (!failed && onFirstFrame != null) onFirstFrame.run();
                        onFirstFrame = null;
                    }
                });
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return !local(req.getUrl());
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                for (var header : req.getRequestHeaders().entrySet())
                    if (header.getKey().equalsIgnoreCase("Range"))
                        return serve(req.getUrl(), req.getMethod(), header.getValue());
                return serve(req.getUrl(), req.getMethod(), null);
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) {
                    failed = true;
                    error.accept("本地页面加载失败 " + err.getDescription());
                }
            }
            @Override public void onReceivedHttpError(WebView v, WebResourceRequest req, WebResourceResponse res) {
                if (req.isForMainFrame()) {
                    failed = true;
                    error.accept("本地页面加载失败 " + res.getStatusCode());
                }
            }
        });
    }

    void start() { loadUrl(startPage); }

    private boolean local(Uri uri) {
        return "https".equals(uri.getScheme()) && origin.equals(uri.getEncodedAuthority());
    }

    private static String mime(String name) {
        String suffix = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return switch (suffix) {
            case "html", "htm" -> "text/html";
            case "mjs", "js" -> "text/javascript";
            case "css" -> "text/css";
            case "json" -> "application/json";
            case "wasm" -> "application/wasm";
            case "svg" -> "image/svg+xml";
            case "ogg", "oga" -> "audio/ogg";
            case "webm" -> "video/webm";
            case "woff", "woff2", "ttf", "otf" -> "font/" + suffix;
            default -> Objects.requireNonNullElse(URLConnection.guessContentTypeFromName(name),
                                                   "application/octet-stream");
        };
    }

    private static WebResourceResponse failure(int code, String message) {
        return new WebResourceResponse("text/plain", "UTF-8", code, message, Collections.emptyMap(),
                                       InputStream.nullInputStream());
    }

    private static final class Chunk extends FilterInputStream {
        private long left;
        Chunk(FileInputStream stream, long count) { super(stream); left = count; }
        @Override public int read() throws IOException {
            if (left == 0) return -1;
            int value = in.read();
            if (value != -1) left--;
            return value;
        }
        @Override public int read(byte[] bytes, int offset, int length) throws IOException {
            if (left == 0) return -1;
            int n = in.read(bytes, offset, (int)Math.min(left, length));
            if (n > 0) left -= n;
            return n;
        }
        @Override public long skip(long amount) throws IOException {
            long n = in.skip(Math.min(left, amount));
            left -= n;
            return n;
        }
        @Override public int available() throws IOException { return (int)Math.min(left, in.available()); }
    }

    WebResourceResponse serve(Uri uri, String method, String range) {
        if (!local(uri) || (!method.equals("GET") && !method.equals("HEAD")))
            return failure(403, "Forbidden");
        try {
            String path = uri.getPath();
            if (path == null || !path.startsWith("/")) return failure(400, "Bad Request");
            if (path.endsWith("/")) path += "index.html";
            File file = GameFiles.below(root, path.substring(1));
            WebFile resource = WebFile.open(file, method.equals("HEAD"), range);
            if (resource == null) return failure(416, "Invalid Range");
            resource.headers().put("Content-Security-Policy", policy);
            resource.headers().put("Cache-Control", "no-store");
            return new WebResourceResponse(mime(resource.name()), null, resource.partial() ? 206 : 200,
                resource.partial() ? "Partial Content" : "OK", resource.headers(), resource.body());
        } catch (IOException ex) {
            return failure(404, "Not Found");
        }
    }
}
