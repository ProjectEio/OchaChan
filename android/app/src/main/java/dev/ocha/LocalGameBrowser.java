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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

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
                String range = null;
                for (Map.Entry<String, String> header : req.getRequestHeaders().entrySet())
                    if (header.getKey().equalsIgnoreCase("Range")) range = header.getValue();
                return serve(req.getUrl(), req.getMethod(), range);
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
                                       new ByteArrayInputStream(new byte[0]));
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

    record ByteRange(long start, long end) {
        private static final Pattern SINGLE = Pattern.compile("bytes=(\\d*)-(\\d*)");

        static ByteRange parse(String header, long size) {
            if (header == null) return new ByteRange(0, size - 1);
            Matcher match = SINGLE.matcher(header);
            if (!match.matches()) throw new IllegalArgumentException("Invalid range");
            String first = match.group(1), last = match.group(2);
            long start = first.isEmpty() ? Math.max(0, size - Long.parseLong(last)) : Long.parseLong(first);
            long end = first.isEmpty() || last.isEmpty() ? size - 1 : Math.min(size - 1, Long.parseLong(last));
            if (start > end) throw new IllegalArgumentException("Unsatisfiable range");
            return new ByteRange(start, end);
        }

        long count() { return end - start + 1; }
        String header(long size) { return "bytes " + start + "-" + end + "/" + size; }
    }

    private static InputStream openBody(File file, boolean head, ByteRange range) throws IOException {
        if (head) return new ByteArrayInputStream(new byte[0]);
        FileInputStream input = new FileInputStream(file);
        try {
            if (range == null) return new GZIPInputStream(input);
            input.getChannel().position(range.start());
            return new Chunk(input, range.count());
        } catch (IOException error) {
            input.close();
            throw error;
        }
    }

    private WebResourceResponse resource(File file, boolean head, String range) throws IOException {
        Map<String, String> headers = new HashMap<>();
        headers.put("Content-Security-Policy", policy);
        headers.put("Cache-Control", "no-store");
        String name = file.getName();
        if (name.endsWith(".wasm.gz") || name.endsWith(".data.gz") || name.endsWith(".js.gz")) {
            // A decoded Unity resource has no known byte ranges or compressed length.
            String type = mime(name.substring(0, name.length() - 3));
            return new WebResourceResponse(type, null, 200, "OK", headers, openBody(file, head, null));
        }

        long size = file.length();
        ByteRange bytes;
        try {
            bytes = ByteRange.parse(range, size);
        } catch (IllegalArgumentException error) {
            return failure(416, "Invalid Range");
        }
        headers.put("Accept-Ranges", "bytes");
        headers.put("Content-Length", Long.toString(bytes.count()));
        if (range != null) headers.put("Content-Range", bytes.header(size));
        return new WebResourceResponse(mime(name), null, range == null ? 200 : 206,
            range == null ? "OK" : "Partial Content", headers, openBody(file, head, bytes));
    }

    WebResourceResponse serve(Uri uri, String method, String range) {
        boolean head = "HEAD".equals(method);
        if (!local(uri) || (!head && !"GET".equals(method))) return failure(403, "Forbidden");
        String path = uri.getPath();
        if (path == null || !path.startsWith("/")) return failure(400, "Bad Request");
        if (path.endsWith("/")) path += "index.html";
        try {
            return resource(GameFiles.below(root, path.substring(1)), head, range);
        } catch (IOException error) {
            return failure(404, "Not Found");
        }
    }
}
